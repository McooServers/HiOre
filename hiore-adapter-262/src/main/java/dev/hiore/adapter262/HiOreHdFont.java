package dev.hiore.adapter262;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.TypeRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.CodepointMap;
import net.minecraft.client.gui.font.providers.FreeTypeUtil;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fc;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.freetype.FT_Bitmap;
import org.lwjgl.util.freetype.FT_Face;
import org.lwjgl.util.freetype.FT_GlyphSlot;
import org.lwjgl.util.freetype.FT_Size_Metrics;
import org.lwjgl.util.freetype.FreeType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Multi-face native FreeType HD font loader for HiOre. Rasterizes the active built-in
 * ({@code harmony_sans.ttf}) or custom mod-registered TTF/OTF font directly at exact physical pixel
 * size ({@code logicalSize * guiScale * poseScale}) into per-face {@code 1024×1024} shelf-packed
 * {@link DynamicTexture} atlases with {@link FilterMode#NEAREST} and pixel-snapped quads.
 *
 * <p>No GPU uploads run during {@code extract}: missing glyphs are queued into a bounded ring
 * buffer and uploaded in {@link #flushUploads()} (called from {@code beforeExtract} and client tick).
 */
final class HiOreHdFont {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-hd-font");
    private static final String BUILTIN_ID = "hiore:harmony";
    private static final String BUILTIN_RESOURCE = "/assets/hiore/font/harmony_sans.ttf";
    static final int ATLAS_SIZE = 1024;
    static final int GLYPH_PAD = 1;
    private static final int MAX_PAGES = 8;
    private static final int MIN_PHYS_PX = 8;
    private static final int MAX_PHYS_PX = 96;
    private static final int PENDING_CAP = 512;
    private static final int BYTE_MASK = 255;
    private static final float SHADOW_DARKEN = 0.25f;
    private static final Glyph MISSING_GLYPH = new Glyph(-1, 0f, 0f, 0f, 0f, 0, 0, 0, 0, 0f, false);

    private static final Map<String, FontFace> FACES = new HashMap<>(4);
    private static boolean builtinAttempted;
    private static CompletableFuture<FontFace> loading;

    private static final float[][] SCRATCH_QUADS = new float[MAX_PAGES][];
    private static final int[] SCRATCH_COUNTS = new int[MAX_PAGES];
    private static final float[] SCRATCH_MIN_X = new float[MAX_PAGES];
    private static final float[] SCRATCH_MIN_Y = new float[MAX_PAGES];
    private static final float[] SCRATCH_MAX_X = new float[MAX_PAGES];
    private static final float[] SCRATCH_MAX_Y = new float[MAX_PAGES];

    private HiOreHdFont() {
    }

    static float logicalSize(TypeRole role) {
        if (role == null) {
            return 9.5f;
        }
        return switch (role) {
            case TITLE, DISPLAY -> 13.0f;
            case HEADING -> 10.0f;
            case BODY -> 9.5f;
            case LABEL -> 9.0f;
            case CAPTION -> 7.0f;
            case MONO -> 9.0f;
        };
    }

    static int physicalPixels(TypeRole role, float physScale) {
        float safeScale = Float.isFinite(physScale) && physScale > 0f ? physScale : 1f;
        return Math.clamp(Math.round(logicalSize(role) * safeScale), MIN_PHYS_PX, MAX_PHYS_PX);
    }

    static float snapPhysical(float value) {
        return Math.round(value);
    }

    static boolean tryPackShelf(int[] state, int glyphW, int glyphH, int atlasSize, int pad, int[] outXY) {
        int shelfX = state[0];
        int shelfY = state[1];
        int shelfH = state[2];
        int needW = glyphW + pad * 2;
        int needH = glyphH + pad * 2;
        if (needW > atlasSize || needH > atlasSize) {
            return false;
        }
        if (shelfX + needW > atlasSize) {
            shelfX = 0;
            shelfY += shelfH;
            shelfH = 0;
        }
        if (shelfY + needH > atlasSize) {
            return false;
        }
        outXY[0] = shelfX + pad;
        outXY[1] = shelfY + pad;
        state[0] = shelfX + needW;
        state[1] = shelfY;
        state[2] = Math.max(shelfH, needH);
        return true;
    }

    static boolean loaded(String id) {
        return FACES.containsKey(id);
    }

    static boolean registerCustom(String id, byte[] ttfBytes) {
        if (id == null || id.isBlank() || ttfBytes == null || ttfBytes.length == 0) {
            return false;
        }
        int contentHash = Arrays.hashCode(ttfBytes);
        FontFace existing = FACES.get(id);
        if (existing != null && existing.contentLength == ttfBytes.length && existing.contentHash == contentHash) {
            return true;
        }
        FontFace created = loadFaceFromBytes(id, ttfBytes, contentHash);
        if (created == null) {
            return false;
        }
        if (existing != null) {
            existing.close();
        }
        FACES.put(id, created);
        return true;
    }

    private static FontFace face() {
        if (!OreFonts.isHdFontActive()) return null;
        String customId = OreFonts.customFontId();
        return customId == null ? ensureBuiltIn() : FACES.get(customId);
    }

    static boolean isAvailable() { return face() != null; }

    /** Only the private classpath file and a new FreeType face are touched off-thread. */
    static boolean prepareBuiltIn() {
        if (FACES.containsKey(BUILTIN_ID) || builtinAttempted) return true;
        if (loading == null) loading = CompletableFuture.supplyAsync(HiOreHdFont::loadBuiltIn);
        return loading.isDone();
    }

    private static FontFace ensureBuiltIn() {
        FontFace cached = FACES.get(BUILTIN_ID);
        if (cached != null) {
            return cached;
        }
        if (builtinAttempted) {
            return null;
        }
        builtinAttempted = true;
        FontFace loaded = loading == null ? loadBuiltIn() : loading.join();
        loading = null;
        if (loaded != null) FACES.put(BUILTIN_ID, loaded);
        return loaded;
    }

    private static FontFace loadBuiltIn() {
        try (InputStream stream = HiOreHdFont.class.getResourceAsStream(BUILTIN_RESOURCE)) {
            if (stream == null) {
                LOG.warn("[hiore] HD font resource not found: {}", BUILTIN_RESOURCE);
                return null;
            }
            byte[] bytes = stream.readAllBytes();
            return loadFaceFromBytes(BUILTIN_ID, bytes, Arrays.hashCode(bytes));
        } catch (IOException | RuntimeException | LinkageError error) {
            LOG.warn("[hiore] HD font init failed; falling back to vanilla font: {}", error.toString());
            return null;
        }
    }

    private static FontFace loadFaceFromBytes(String id, byte[] bytes, int contentHash) {
        ByteBuffer buffer = null;
        try {
            buffer = MemoryUtil.memAlloc(bytes.length);
            buffer.put(bytes).flip();
            FT_Face face;
            synchronized (FreeTypeUtil.LIBRARY_LOCK) {
                long lib = FreeTypeUtil.getLibrary();
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    PointerBuffer facePtr = stack.mallocPointer(1);
                    int err = FreeType.FT_New_Memory_Face(lib, buffer, 0L, facePtr);
                    if (err != 0) {
                        LOG.warn("[hiore] FreeType FT_New_Memory_Face failed for {} (err={})", id, err);
                        MemoryUtil.memFree(buffer);
                        return null;
                    }
                    face = FT_Face.create(facePtr.get(0));
                }
            }
            String familyName = face.family_nameString();
            LOG.info("[hiore] HD font loaded (id={}, {} bytes, family={})", id, bytes.length, familyName);
            return new FontFace(id, buffer, face, bytes.length, contentHash);
        } catch (RuntimeException | LinkageError error) {
            LOG.warn("[hiore] HD font load failed for {}; falling back: {}", id, error.toString());
            if (buffer != null) {
                MemoryUtil.memFree(buffer);
            }
            return null;
        }
    }

    static RunMetrics measure(String text, TypeRole role, float physScale) {
        FontFace activeFace = face();
        if (activeFace == null) {
            return null;
        }
        return activeFace.measure(text, role, physScale);
    }

    static float width(String text, TypeRole role, float physScale) {
        FontFace activeFace = face();
        if (activeFace == null || text == null || text.isEmpty()) {
            return 0f;
        }
        return activeFace.width(text, role, physScale);
    }

    static void invalidate() {
        for (FontFace font : FACES.values()) {
            font.resetAtlasPages();
            font.pendingCount = 0;
            font.metricsMap.clear();
        }
        builtinAttempted = false;
    }

    static void flushUploads() {
        flushUploads(Minecraft.getInstance());
    }

    static void flushUploads(Minecraft client) {
        FontFace faceObj = face();
        if (faceObj == null || client == null) {
            return;
        }
        faceObj.flushUploads(client.getTextureManager());
    }

    static boolean submitText(GuiRenderState state, Matrix3x2fc pose, String text,
                              float x, float y, TypeRole role, int argb, boolean shadow,
                              ScreenRectangle scissor, Rect2f logicalClip, TextEffectState effects) {
        FontFace activeFace = face();
        if (activeFace == null || state == null || text == null || text.isEmpty()) {
            return false;
        }
        return activeFace.submitText(state, pose, text, x, y, role, argb, shadow, scissor, logicalClip, effects);
    }

    private static void appendQuad(int pageIdx, float x0, float y0, float x1, float y1,
                                   float u0, float v0, float u1, float v1) {
        int count = SCRATCH_COUNTS[pageIdx];
        int needed = (count + 1) * HdTextRenderState.FLOATS_PER_QUAD;
        float[] buf = SCRATCH_QUADS[pageIdx];
        if (buf == null) {
            buf = new float[Math.max(needed, 64 * HdTextRenderState.FLOATS_PER_QUAD)];
            SCRATCH_QUADS[pageIdx] = buf;
        } else if (buf.length < needed) {
            buf = Arrays.copyOf(buf, buf.length * 2);
            SCRATCH_QUADS[pageIdx] = buf;
        }
        int o = count * HdTextRenderState.FLOATS_PER_QUAD;
        buf[o] = x0;
        buf[o + 1] = y0;
        buf[o + 2] = x1;
        buf[o + 3] = y1;
        buf[o + 4] = u0;
        buf[o + 5] = v0;
        buf[o + 6] = u1;
        buf[o + 7] = v1;
        if (count == 0) {
            SCRATCH_MIN_X[pageIdx] = x0;
            SCRATCH_MIN_Y[pageIdx] = y0;
            SCRATCH_MAX_X[pageIdx] = x1;
            SCRATCH_MAX_Y[pageIdx] = y1;
        } else {
            if (x0 < SCRATCH_MIN_X[pageIdx]) {
                SCRATCH_MIN_X[pageIdx] = x0;
            }
            if (y0 < SCRATCH_MIN_Y[pageIdx]) {
                SCRATCH_MIN_Y[pageIdx] = y0;
            }
            if (x1 > SCRATCH_MAX_X[pageIdx]) {
                SCRATCH_MAX_X[pageIdx] = x1;
            }
            if (y1 > SCRATCH_MAX_Y[pageIdx]) {
                SCRATCH_MAX_Y[pageIdx] = y1;
            }
        }
        SCRATCH_COUNTS[pageIdx] = count + 1;
    }

    private static ScreenRectangle intersectLogicalClip(Matrix3x2fc pose, Rect2f logicalClip,
                                                        ScreenRectangle scissor) {
        if (logicalClip == null) {
            return scissor;
        }
        float x0 = pose.m00() * logicalClip.x() + pose.m01() * logicalClip.y() + pose.m20();
        float y0 = pose.m10() * logicalClip.x() + pose.m11() * logicalClip.y() + pose.m21();
        float x1 = pose.m00() * logicalClip.right() + pose.m01() * logicalClip.bottom() + pose.m20();
        float y1 = pose.m10() * logicalClip.right() + pose.m11() * logicalClip.bottom() + pose.m21();
        return HdTextRenderState.computeBounds(Math.min(x0, x1), Math.min(y0, y1),
                Math.max(x0, x1), Math.max(y0, y1), scissor);
    }

    private static int darkenRgb(int argb, float factor) {
        int a = ColorMath.alpha(argb);
        int r = Math.round(ColorMath.red(argb) * factor);
        int g = Math.round(ColorMath.green(argb) * factor);
        int b = Math.round(ColorMath.blue(argb) * factor);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    record RunMetrics(float widthLogical, int glyphHeight, int inkTop, int inkHeight) {
    }

    private record FontMetrics(int ascenderPx, int descenderPx, int heightPx) {
    }

    private record Glyph(int pageIdx, float u0, float v0, float u1, float v1,
                         int width, int height, int bearingX, int bearingY,
                         float emAdvance, boolean valid) {
    }

    private static final class FontFace {
        private final String id;
        private final String atlasPrefix;
        private final ByteBuffer fontBuffer;
        private final FT_Face face;
        private final int contentLength;
        private final int contentHash;
        private int currentPx = -1;

        private final AtlasPage[] pages = new AtlasPage[MAX_PAGES];
        private int pageCount;
        // Sizes are cached Integers (8..96). CodepointMap avoids boxing a long for every character.
        private final Map<Integer, CodepointMap<Glyph>> glyphs = new HashMap<>();
        private final Map<Integer, FontMetrics> metricsMap = new HashMap<>(16);
        private final int[] pendingCp = new int[PENDING_CAP];
        private final int[] pendingPx = new int[PENDING_CAP];
        private int pendingCount;
        private boolean firstSubmitLogged;

        FontFace(String id, ByteBuffer fontBuffer, FT_Face face, int contentLength, int contentHash) {
            this.id = id;
            this.atlasPrefix = "hd_font/f_" + Integer.toUnsignedString(id.hashCode(), 16) + "_";
            this.fontBuffer = fontBuffer;
            this.face = face;
            this.contentLength = contentLength;
            this.contentHash = contentHash;
        }

        private FontMetrics metrics(int physPx) {
            FontMetrics cached = metricsMap.get(physPx);
            if (cached != null) {
                return cached;
            }
            synchronized (FreeTypeUtil.LIBRARY_LOCK) {
                selectSizeLocked(physPx);
                FT_Size_Metrics m = face.size().metrics();
                int asc = Math.round(m.ascender() / 64.0f);
                int desc = Math.round(m.descender() / 64.0f);
                int height = Math.max(physPx, Math.round(m.height() / 64.0f));
                FontMetrics computed = new FontMetrics(asc, desc, height);
                metricsMap.put(physPx, computed);
                return computed;
            }
        }

        private void selectSizeLocked(int physPx) {
            if (currentPx != physPx) {
                FreeType.FT_Set_Pixel_Sizes(face, 0, physPx);
                currentPx = physPx;
            }
        }

        RunMetrics measure(String text, TypeRole role, float physScale) {
            float safeScale = Float.isFinite(physScale) && physScale > 0f ? physScale : 1f;
            int physPx = physicalPixels(role, safeScale);
            FontMetrics fm = metrics(physPx);
            if (text == null || text.isEmpty()) {
                int gh = Math.max(1, Math.round(fm.heightPx / safeScale));
                return new RunMetrics(0f, gh, 0, 0);
            }
            float penLogical = 0f;
            float logicalEm = logicalSize(role);
            int minInkTop = Integer.MAX_VALUE;
            int maxInkBottom = Integer.MIN_VALUE;
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                Glyph g = getOrRasterize(cp, physPx);
                if (!g.valid) {
                    return null;
                }
                if (g.height > 0) {
                    int top = fm.ascenderPx - g.bearingY;
                    int bottom = top + g.height;
                    if (top < minInkTop) {
                        minInkTop = top;
                    }
                    if (bottom > maxInkBottom) {
                        maxInkBottom = bottom;
                    }
                }
                penLogical += g.emAdvance * logicalEm;
            }
            int glyphHeight = Math.max(1, Math.round(fm.heightPx / safeScale));
            int inkTop = 0;
            int inkHeight = 0;
            if (minInkTop <= maxInkBottom) {
                float midLogical = (minInkTop + maxInkBottom) * 0.5f / safeScale;
                inkHeight = Math.max(1, Math.round((maxInkBottom - minInkTop) / safeScale));
                inkTop = Math.max(0, Math.round(midLogical - inkHeight * 0.5f));
            }
            return new RunMetrics(penLogical, glyphHeight, inkTop, inkHeight);
        }

        float width(String text, TypeRole role, float physScale) {
            float safeScale = Float.isFinite(physScale) && physScale > 0f ? physScale : 1f;
            int physPx = physicalPixels(role, safeScale);
            float logicalEm = logicalSize(role);
            float penLogical = 0f;
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                Glyph g = getOrRasterize(cp, physPx);
                if (!g.valid) {
                    return Float.NaN;
                }
                penLogical += g.emAdvance * logicalEm;
            }
            return penLogical;
        }

        private Glyph getOrRasterize(int codePoint, int physPx) {
            CodepointMap<Glyph> byCodepoint = glyphs.get(physPx);
            Glyph cached = byCodepoint == null ? null : byCodepoint.get(codePoint);
            if (cached != null) {
                return cached;
            }
            Glyph rasterized = rasterizeGlyph(codePoint, physPx);
            // Rasterization can roll over the atlas, invalidating every previous size map.
            glyphs.computeIfAbsent(physPx, size -> new CodepointMap<>(Glyph[]::new, Glyph[][]::new))
                    .put(codePoint, rasterized);
            return rasterized;
        }

        private Glyph rasterizeGlyph(int codePoint, int physPx) {
            synchronized (FreeTypeUtil.LIBRARY_LOCK) {
                selectSizeLocked(physPx);
                if (FreeType.FT_Get_Char_Index(face, codePoint) == 0) {
                    return MISSING_GLYPH;
                }
                int err = FreeType.FT_Load_Char(face, codePoint,
                        FreeType.FT_LOAD_RENDER | FreeType.FT_FT_LOAD_TARGET_LIGHT);
                if (err != 0) {
                    return MISSING_GLYPH;
                }
                FT_GlyphSlot slot = face.glyph();
                FT_Bitmap bitmap = slot.bitmap();
                int bw = bitmap.width();
                int bh = bitmap.rows();
                int pitch = bitmap.pitch();
                int bearingX = slot.bitmap_left();
                int bearingY = slot.bitmap_top();
                long linear = slot.linearHoriAdvance();
                float advancePx = linear > 0 ? linear / 65536.0f : slot.advance().x() / 64.0f;
                float emAdvance = advancePx / physPx;
                if (bw <= 0 || bh <= 0) {
                    return new Glyph(-1, 0f, 0f, 0f, 0f, 0, 0, bearingX, bearingY, emAdvance, true);
                }
                int[] xy = new int[2];
                int pageIdx = allocateAtlasSlot(bw, bh, xy);
                if (pageIdx < 0) {
                    return MISSING_GLYPH;
                }
                AtlasPage page = pages[pageIdx];
                int absPitch = Math.abs(pitch);
                ByteBuffer buf = bitmap.buffer(absPitch * bh);
                if (buf != null) {
                    for (int row = 0; row < bh; row++) {
                        int rowOffset = pitch >= 0 ? row * pitch : (bh - 1 - row) * absPitch;
                        for (int col = 0; col < bw; col++) {
                            int coverage = buf.get(rowOffset + col) & BYTE_MASK;
                            if (coverage > 0) {
                                page.image.setPixel(xy[0] + col, xy[1] + row,
                                        ColorMath.withAlpha(-1, coverage));
                            }
                        }
                    }
                }
                page.dirty = true;
                float inv = 1.0f / ATLAS_SIZE;
                return new Glyph(pageIdx, xy[0] * inv, xy[1] * inv,
                        (xy[0] + bw) * inv, (xy[1] + bh) * inv,
                        bw, bh, bearingX, bearingY, emAdvance, true);
            }
        }

        private int allocateAtlasSlot(int glyphW, int glyphH, int[] outXY) {
            if (pageCount > 0) {
                AtlasPage current = pages[pageCount - 1];
                if (tryPackShelf(current.shelf, glyphW, glyphH, ATLAS_SIZE, GLYPH_PAD, outXY)) {
                    return pageCount - 1;
                }
            }
            if (pageCount >= MAX_PAGES) {
                LOG.info("[hiore] HD font atlas reset for {} (all {} pages filled)", id, MAX_PAGES);
                resetAtlasPages();
            }
            AtlasPage next = new AtlasPage(atlasPrefix + pageCount);
            pages[pageCount] = next;
            int idx = pageCount;
            pageCount++;
            if (tryPackShelf(next.shelf, glyphW, glyphH, ATLAS_SIZE, GLYPH_PAD, outXY)) {
                return idx;
            }
            return -1;
        }

        private void resetAtlasPages() {
            Minecraft client = Minecraft.getInstance();
            TextureManager manager = client != null ? client.getTextureManager() : null;
            for (int i = 0; i < pageCount; i++) {
                AtlasPage page = pages[i];
                if (page != null) {
                    page.close(manager);
                    pages[i] = null;
                }
            }
            pageCount = 0;
            glyphs.clear();
        }

        void flushUploads(TextureManager manager) {
            int count = pendingCount;
            pendingCount = 0;
            for (int i = 0; i < count; i++) {
                metrics(pendingPx[i]);
                getOrRasterize(pendingCp[i], pendingPx[i]);
            }
            for (int i = 0; i < pageCount; i++) {
                AtlasPage page = pages[i];
                if (page != null && page.dirty) {
                    page.upload(manager);
                }
            }
        }

        private void enqueuePending(int codePoint, int physPx) {
            if (pendingCount < PENDING_CAP) {
                pendingCp[pendingCount] = codePoint;
                pendingPx[pendingCount] = physPx;
                pendingCount++;
            }
        }

        boolean submitText(GuiRenderState state, Matrix3x2fc pose, String text,
                           float x, float y, TypeRole role, int argb, boolean shadow,
                           ScreenRectangle scissor, Rect2f logicalClip, TextEffectState effects) {
            int guiScale = OreGuiScale.minecraftScale();
            float poseScale = (float) Math.hypot(pose.m00(), pose.m01());
            if (!(poseScale > 0f)) {
                return false;
            }
            float physScale = Math.max(1f, guiScale * poseScale);
            int physPx = physicalPixels(role, physScale);
            FontMetrics fm = metricsMap.get(physPx);
            CodepointMap<Glyph> ready = glyphs.get(physPx);
            if (fm == null || ready == null) {
                for (int i = 0; i < text.length(); ) {
                    int cp = text.codePointAt(i);
                    i += Character.charCount(cp);
                    enqueuePending(cp, physPx);
                }
                return false;
            }

            boolean allReady = true;
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                Glyph g = ready.get(cp);
                if (g == null) {
                    enqueuePending(cp, physPx);
                    allReady = false;
                } else if (!g.valid) {
                    return false;
                } else if (g.pageIdx >= 0) {
                    AtlasPage page = pages[g.pageIdx];
                    if (page == null || !page.registered) {
                        allReady = false;
                    }
                }
            }
            if (!allReady) {
                return false;
            }

            ScreenRectangle effectiveScissor = intersectLogicalClip(pose, logicalClip, scissor);
            if (logicalClip != null && effectiveScissor == null) {
                return true;
            }

            float logicalAdvanceScale = logicalSize(role) * physScale;
            if (shadow) {
                emitRun(state, pose, text, x + 1f, y + 1f, guiScale, ready, fm.ascenderPx,
                        logicalAdvanceScale, darkenRgb(argb, SHADOW_DARKEN), effectiveScissor, null);
            }
            emitRun(state, pose, text, x, y, guiScale, ready, fm.ascenderPx,
                    logicalAdvanceScale, argb, effectiveScissor, effects);
            if (!firstSubmitLogged) {
                firstSubmitLogged = true;
                LOG.info("[hiore] HD font first submit accepted (id={}, physPx={}, physScale={})",
                        id, physPx, physScale);
            }
            return true;
        }

        private void emitRun(GuiRenderState state, Matrix3x2fc pose, String text,
                             float x, float y, int guiScale, CodepointMap<Glyph> ready, int ascenderPx,
                             float logicalAdvanceScale, int argb, ScreenRectangle scissor, TextEffectState effects) {
            if (effects == null) Arrays.fill(SCRATCH_COUNTS, 0);
            float invGui = 1.0f / guiScale;
            float physPenX = snapPhysical((pose.m00() * x + pose.m01() * y + pose.m20()) * guiScale);
            float physOriginY = snapPhysical((pose.m10() * x + pose.m11() * y + pose.m21()) * guiScale);
            float physBaselineY = physOriginY + ascenderPx;

            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                Glyph g = ready.get(cp);
                if (g.pageIdx >= 0 && g.width > 0 && g.height > 0) {
                    float gx0 = (snapPhysical(physPenX) + g.bearingX) * invGui;
                    float gy0 = (physBaselineY - g.bearingY) * invGui;
                    float gx1 = gx0 + g.width * invGui;
                    float gy1 = gy0 + g.height * invGui;
                    if (effects == null) {
                        appendQuad(g.pageIdx, gx0, gy0, gx1, gy1, g.u0, g.v0, g.u1, g.v1);
                    } else {
                        effects.hd(pages[g.pageIdx].texture.getTextureView(), argb,
                                gx0, gy0, gx1, gy1, g.u0, g.v0, g.u1, g.v1);
                    }
                }
                physPenX += g.emAdvance * logicalAdvanceScale;
            }

            if (effects != null) return;
            for (int p = 0; p < pageCount; p++) {
                int count = SCRATCH_COUNTS[p];
                if (count == 0) {
                    continue;
                }
                AtlasPage page = pages[p];
                if (page == null || !page.registered) {
                    continue;
                }
                ScreenRectangle bounds = HdTextRenderState.computeBounds(
                        SCRATCH_MIN_X[p], SCRATCH_MIN_Y[p], SCRATCH_MAX_X[p], SCRATCH_MAX_Y[p], scissor);
                if (bounds == null) {
                    continue;
                }
                float[] copy = Arrays.copyOf(SCRATCH_QUADS[p], count * HdTextRenderState.FLOATS_PER_QUAD);
                TextureSetup setup = TextureSetup.singleTexture(
                        page.texture.getTextureView(),
                        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                state.addGuiElement(new HdTextRenderState(
                        RenderPipelines.GUI_TEXTURED, setup, copy, count, argb, bounds, scissor));
            }
        }

        void close() {
            Minecraft client = Minecraft.getInstance();
            TextureManager manager = client != null ? client.getTextureManager() : null;
            for (int i = 0; i < pageCount; i++) {
                AtlasPage page = pages[i];
                if (page != null) {
                    page.close(manager);
                    pages[i] = null;
                }
            }
            pageCount = 0;
            glyphs.clear();
            metricsMap.clear();
            synchronized (FreeTypeUtil.LIBRARY_LOCK) {
                FreeType.FT_Done_Face(face);
            }
            MemoryUtil.memFree(fontBuffer);
        }
    }

    private static final class AtlasPage {
        private final Identifier id;
        private final NativeImage image;
        private final int[] shelf = new int[3];
        private DynamicTexture texture;
        private boolean registered;
        private boolean dirty;

        AtlasPage(String path) {
            this.id = Identifier.fromNamespaceAndPath("hiore", path);
            this.image = new NativeImage(ATLAS_SIZE, ATLAS_SIZE, true);
        }

        void upload(TextureManager manager) {
            if (!registered) {
                texture = new DynamicTexture(id::toString, image);
                texture.upload();
                manager.register(id, texture);
                registered = true;
            } else {
                texture.upload();
            }
            dirty = false;
        }

        void close(TextureManager manager) {
            if (registered && manager != null) {
                manager.release(id);
            } else if (!registered) {
                image.close();
            }
            registered = false;
            dirty = false;
            texture = null;
        }
    }
}
