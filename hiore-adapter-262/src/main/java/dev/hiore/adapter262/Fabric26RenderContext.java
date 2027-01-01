package dev.hiore.adapter262;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.ITextSource;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.text.TextGeometry;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.BorderKey;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.ShadowKey;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.TypeRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Fabric26RenderContext implements IRenderContext {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-adapter");
    private static final AtomicBoolean SDF_LOGGED = new AtomicBoolean();
    private static final Set<String> WARNED_TEXTURES = ConcurrentHashMap.newKeySet();

    private GuiGraphicsExtractor extractor;
    private OreTheme theme;
    private final ITextSource textSource;
    private final RenderStack stack = new RenderStack();
    private final List<SdfRectState> panelStates = new ArrayList<>();
    private PanelAtlas panels;
    private int panelIndex;
    private final Rect2f vectorScratch = new Rect2f();
    private final Fabric26GameObjectRenderer gameObjectRenderer;
    private boolean begun;
    private float partialTick;

    public Fabric26RenderContext(GuiGraphicsExtractor extractor, OreTheme theme, ITextSource textSource,
                                 Fabric26GameObjectRenderer gameObjectRenderer) {
        this.extractor = extractor;
        this.theme = theme;
        this.textSource = textSource;
        this.gameObjectRenderer = gameObjectRenderer;
    }

    void setTheme(OreTheme next) {
        if (panels != null && next != theme) {
            PanelAtlas replacement = PanelAtlas.acquire(next);
            closePanels();
            panels = replacement;
        }
        theme = next;
    }

    void openPanels() {
        if (panels == null) panels = PanelAtlas.acquire(theme);
    }

    void closePanels() {
        if (panels != null) {
            panels.release();
            panels = null;
            panelStates.clear();
        }
    }

    void bind(GuiGraphicsExtractor extractor, float partialTick) {
        if (begun) {
            throw new IllegalStateException("render context already begun");
        }
        this.extractor = extractor;
        this.partialTick = partialTick;
    }

    @Override
    public void begin() {
        if (begun) {
            throw new IllegalStateException("render context already begun");
        }
        extractor.pose().pushMatrix();
        begun = true;
        panelIndex = 0;
        stack.begin();
        if (gameObjectRenderer != null) {
            gameObjectRenderer.bind(extractor, partialTick);
        }
        float oreScale = OreGuiScale.renderScale();
        if (oreScale != 1f) {
            extractor.pose().scale(oreScale, oreScale);
        }
    }

    @Override
    public void end() {
        if (!begun) {
            return;
        }
        while (stack.transformDepth() > 1) {
            extractor.pose().popMatrix();
            stack.popTransform();
        }
        if (stack.transformDepth() == 1) {
            extractor.pose().popMatrix();
        }
        stack.end(extractor.scissorStack);
        if (gameObjectRenderer != null) {
            gameObjectRenderer.unbind();
        }
        begun = false;
    }

    @Override
    public void submitPixelRect(Rect2f rect, int argb) {
        requireBegun();
        extractor.fill(Math.round(rect.x()), Math.round(rect.y()),
                Math.round(rect.right()), Math.round(rect.bottom()), applyOpacity(argb));
    }

    @Override
    public void submitSdfRect(Rect2f rect, int argb, float radius, float border) {
        requireBegun();
        if (rect == null || rect.width() <= 0f || rect.height() <= 0f) {
            return;
        }
        ScreenRectangle scissor = extractor.scissorStack.peek();
        if (isEmptyScissor(scissor)) {
            return;
        }
        GuiRenderState state = OreGuiRenderState.state(extractor);
        if (state == null) {
            throw new IllegalStateException("GuiRenderState access unavailable");
        }
        SdfRectState sdf = new SdfRectState(Fabric26Pipelines.SDF, new Matrix3x2f(extractor.pose()),
                rect.x(), rect.y(), rect.right(), rect.bottom(), applyOpacity(argb),
                radius, border, scissor);
        if (sdf.bounds() == null) {
            return;
        }
        state.addGuiElement(sdf);
        if (SDF_LOGGED.compareAndSet(false, true)) {
            LOG.info("[hiore] sdf submit accepted");
        }
    }

    @Override
    public void submitPanel(Rect2f rect, float radius, MaterialKey material, BorderKey border, ShadowKey shadow) {
        requireBegun();
        ScreenRectangle clip = extractor.scissorStack.peek();
        if (rect == null || rect.isEmpty() || stack.opacity() <= 0f || isEmptyScissor(clip)) return;
        GuiRenderState state = OreGuiRenderState.state(extractor);
        if (state == null || panels == null) throw new IllegalStateException("Panel renderer unavailable");
        int rows = panels.table.indices(material, border, shadow);
        int packed = ColorMath.withAlpha(rows, Math.round(stack.opacity() * 255f));
        int row = ColorMath.red(rows);
        var setup = panels.setup(row);
        float textureFlag = panels.hasTexture(row) ? 1f : 0f;
        var pose = extractor.pose();
        // Cache immutable snapshots by submission order. Never overwrite a state still in the GUI queue.
        SdfRectState cached = panelIndex < panelStates.size() ? panelStates.get(panelIndex) : null;
        if (cached == null || !cached.matchesPanel(pose, rect, packed, radius, textureFlag, clip, setup)) {
            cached = new SdfRectState(Fabric26Pipelines.PANEL, new Matrix3x2f(pose),
                    rect.x(), rect.y(), rect.right(), rect.bottom(), packed, radius, textureFlag,
                    clip, panels.table.outsets[ColorMath.blue(rows)], setup);
            if (panelIndex == panelStates.size()) panelStates.add(cached);
            else panelStates.set(panelIndex, cached);
        }
        panelIndex++;
        if (cached.bounds() != null) state.addGuiElement(cached);
    }

    @Override
    public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
        submitText(text, x, y, role, color, false);
    }

    @Override
    public void submitText(IText text, float x, float y, TypeRole role, ColorRole color, boolean shadow) {
        requireBegun();
        String resolved = textSource.resolve(text);
        int argb = applyOpacity(theme.color(color));
        if (OreFonts.isHdFontActive() && HiOreHdFont.isAvailable()) {
            GuiRenderState state = OreGuiRenderState.state(extractor);
            if (state != null && HiOreHdFont.submitText(state, extractor.pose(), resolved, x, y,
                    role, argb, shadow, extractor.scissorStack.peek(), null)) {
                return;
            }
        }
        try {
            var font = FontRole.useDisplay(role, resolved) ? MinecraftFonts.display() : MinecraftFonts.body();
            extractor.text(font, resolved, Math.round(x), Math.round(y), argb, shadow);
        } catch (IllegalStateException exception) {
            // Font providers are being reloaded; skip this frame instead of crashing.
        }
    }

    @Override
    public void submitTextArgb(IText text, float x, float y, TypeRole role, int argb) {
        requireBegun();
        String resolved = textSource.resolve(text);
        int finalArgb = applyOpacity(argb);
        if (OreFonts.isHdFontActive() && HiOreHdFont.isAvailable()) {
            GuiRenderState state = OreGuiRenderState.state(extractor);
            if (state != null && HiOreHdFont.submitText(state, extractor.pose(), resolved, x, y,
                    role, finalArgb, false, extractor.scissorStack.peek(), null)) {
                return;
            }
        }
        try {
            var font = FontRole.useDisplay(role, resolved) ? MinecraftFonts.display() : MinecraftFonts.body();
            extractor.text(font, resolved, Math.round(x), Math.round(y), finalArgb, false);
        } catch (IllegalStateException exception) {
            // Font providers are being reloaded; skip this frame instead of crashing.
        }
    }

    @Override
    public void submitSvg(dev.hiore.components.SvgDocument svg, Rect2f rect, int tintArgb) {
        requireBegun();
        var pose = extractor.pose();
        int scale = OreGuiScale.minecraftScale();
        int width = Math.clamp(Math.round(rect.width() * scale * Math.hypot(pose.m00(), pose.m01())), 1, 4096);
        int height = Math.clamp(Math.round(rect.height() * scale * Math.hypot(pose.m10(), pose.m11())), 1, 4096);
        Identifier id = SvgTextureCache.request(svg, width, height, svg.usesCurrentColor() ? tintArgb : -1);
        if (id != null) {
            int w = Math.max(1, Math.round(rect.width()));
            int h = Math.max(1, Math.round(rect.height()));
            extractor.blit(RenderPipelines.GUI_TEXTURED, id, Math.round(rect.x()), Math.round(rect.y()),
                    0f, 0f, w, h, w, h, applyOpacity(-1));
        }
    }

    @Override
    public void submitTexture(String textureId, Rect2f rect, int tintArgb) {
        requireBegun();
        if (textureId == null || rect == null || rect.width() <= 0f || rect.height() <= 0f) {
            return;
        }
        Identifier id = Identifier.tryParse(textureId);
        if (id == null) {
            warnTexture(textureId);
            return;
        }
        try {
            int x = Math.round(rect.x());
            int y = Math.round(rect.y());
            int w = Math.max(1, Math.round(rect.width()));
            int h = Math.max(1, Math.round(rect.height()));
            // Sampling the full 0..1 UV range (texW/texH == dest size) stretches the whole texture
            // into rect without needing the real pixel dimensions; pose carries the fit transform.
            extractor.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, w, h,
                    applyOpacity(tintArgb));
        } catch (RuntimeException exception) {
            warnTexture(textureId);
        }
    }

    @Override
    public void submitPolyline(float[] xs, float[] ys, int count, int argb, float thickness,
                               float dashLen, float gapLen) {
        requireBegun();
        if (!validPoints(xs, ys, count) || thickness <= 0f || (argb >>> 24) == 0) return;
        int n = Math.min(count, Math.min(xs.length, ys.length));
        boolean dashed = dashLen > 0f && gapLen > 0f;
        for (int i = 1; i < n; i++) {
            float x0 = xs[i - 1], y0 = ys[i - 1], x1 = xs[i], y1 = ys[i];
            float dx = x1 - x0, dy = y1 - y0;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (!(length > 0f)) continue;
            if (!dashed) {
                submitLineSegment(x0, y0, x1, y1, argb, thickness);
                continue;
            }
            float offset = 0f;
            while (offset < length) {
                float period = dashLen + gapLen;
                float phase = offset % period;
                float step = phase < dashLen ? Math.min(dashLen - phase, length - offset) : Math.min(period - phase, length - offset);
                if (phase < dashLen) {
                    float ax = x0 + dx * offset / length;
                    float ay = y0 + dy * offset / length;
                    float end = offset + step;
                    submitLineSegment(ax, ay, x0 + dx * end / length, y0 + dy * end / length, argb, thickness);
                }
                offset += step;
            }
        }
    }

    @Override
    public void submitAreaGradient(float[] xs, float[] ys, int count, float baselineY,
                                   int topArgb, int bottomArgb) {
        requireBegun();
        if (!validPoints(xs, ys, count) || !Float.isFinite(baselineY)) {
            return;
        }
        int top = applyOpacity(topArgb);
        int bottom = applyOpacity(bottomArgb);
        if ((top >>> 24) == 0 && (bottom >>> 24) == 0) {
            return;
        }
        ScreenRectangle scissor = extractor.scissorStack.peek();
        if (isEmptyScissor(scissor)) {
            return;
        }
        GuiRenderState state = OreGuiRenderState.state(extractor);
        if (state == null) {
            throw new IllegalStateException("GuiRenderState access unavailable");
        }
        int n = Math.min(count, Math.min(xs.length, ys.length));
        ColoredMeshState mesh = ColoredMeshState.areaGradient(RenderPipelines.GUI,
                new Matrix3x2f(extractor.pose()), xs, ys, n, baselineY, top, bottom, scissor);
        if (mesh != null && mesh.bounds() != null) {
            state.addGuiElement(mesh);
        }
    }

    @Override
    public void submitPolygon(float[] xs, float[] ys, int count, int fillArgb, int strokeArgb,
                              float strokeWidth) {
        requireBegun();
        if (!validPoints(xs, ys, count)) {
            return;
        }
        int n = Math.min(count, Math.min(xs.length, ys.length));
        int fill = applyOpacity(fillArgb);
        if (n >= 3 && (fill >>> 24) != 0) {
            ScreenRectangle scissor = extractor.scissorStack.peek();
            if (!isEmptyScissor(scissor)) {
                GuiRenderState state = OreGuiRenderState.state(extractor);
                if (state == null) {
                    throw new IllegalStateException("GuiRenderState access unavailable");
                }
                ColoredMeshState mesh = ColoredMeshState.polygonFill(RenderPipelines.GUI,
                        new Matrix3x2f(extractor.pose()), xs, ys, n, fill, scissor);
                if (mesh != null && mesh.bounds() != null) {
                    state.addGuiElement(mesh);
                }
            }
        }
        if (strokeWidth > 0f && (strokeArgb >>> 24) != 0) {
            submitPolyline(xs, ys, n, strokeArgb, strokeWidth, 0f, 0f);
            submitLineSegment(xs[n - 1], ys[n - 1], xs[0], ys[0], strokeArgb, strokeWidth);
        }
    }

    @Override
    public void submitCircle(float cx, float cy, float radius, int fillArgb, int strokeArgb,
                             float strokeWidth) {
        requireBegun();
        if (!(radius > 0f)) return;
        if ((fillArgb >>> 24) != 0) {
            vectorScratch.set(cx - radius, cy - radius, radius * 2f, radius * 2f);
            submitSdfRect(vectorScratch, fillArgb, radius, 0f);
        }
        if (strokeWidth > 0f && (strokeArgb >>> 24) != 0) {
            vectorScratch.set(cx - radius, cy - radius, radius * 2f, radius * 2f);
            submitSdfRect(vectorScratch, strokeArgb, radius, strokeWidth);
        }
    }

    @Override
    public void submitArc(float cx, float cy, float radius, float startDeg, float sweepDeg,
                          int argb, float thickness, boolean roundedCaps) {
        requireBegun();
        if (!(radius > 0f) || !(thickness > 0f) || !Float.isFinite(startDeg) || !Float.isFinite(sweepDeg)) return;
        int steps = Math.max(2, Math.min(256, (int) Math.ceil(Math.abs(sweepDeg) / 8f)));
        float previousX = cx + (float) Math.cos(Math.toRadians(startDeg)) * radius;
        float previousY = cy + (float) Math.sin(Math.toRadians(startDeg)) * radius;
        for (int i = 1; i <= steps; i++) {
            float angle = startDeg + sweepDeg * i / steps;
            float nextX = cx + (float) Math.cos(Math.toRadians(angle)) * radius;
            float nextY = cy + (float) Math.sin(Math.toRadians(angle)) * radius;
            submitLineSegment(previousX, previousY, nextX, nextY, argb, thickness);
            previousX = nextX;
            previousY = nextY;
        }
        if (roundedCaps) {
            submitCircle(cx + (float) Math.cos(Math.toRadians(startDeg)) * radius,
                    cy + (float) Math.sin(Math.toRadians(startDeg)) * radius, thickness * 0.5f, argb, 0, 0f);
            float end = startDeg + sweepDeg;
            submitCircle(cx + (float) Math.cos(Math.toRadians(end)) * radius,
                    cy + (float) Math.sin(Math.toRadians(end)) * radius, thickness * 0.5f, argb, 0, 0f);
        }
    }

    private void submitLineSegment(float x0, float y0, float x1, float y1, int argb, float thickness) {
        float dx = x1 - x0, dy = y1 - y0;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (!(length > 0f)) return;
        float capsuleLength = lineCapsuleLength(length, thickness);
        extractor.pose().pushMatrix();
        extractor.pose().translate((x0 + x1) * 0.5f, (y0 + y1) * 0.5f);
        extractor.pose().rotate((float) Math.atan2(dy, dx));
        vectorScratch.set(-capsuleLength * 0.5f, -thickness * 0.5f, capsuleLength, thickness);
        submitSdfRect(vectorScratch, argb, thickness * 0.5f, 0f);
        extractor.pose().popMatrix();
    }

    static float lineCapsuleLength(float segmentLength, float thickness) {
        return segmentLength + thickness;
    }

    private static boolean isEmptyScissor(ScreenRectangle scissor) {
        return scissor != null && (scissor.width() <= 0 || scissor.height() <= 0
                || scissor.right() <= 0 || scissor.bottom() <= 0);
    }

    private static boolean validPoints(float[] xs, float[] ys, int count) {
        if (xs == null || ys == null || count < 2 || xs.length < count || ys.length < count) return false;
        for (int i = 0; i < count; i++) if (!Float.isFinite(xs[i]) || !Float.isFinite(ys[i])) return false;
        return true;
    }

    static void warnTexture(String textureId) {
        if (WARNED_TEXTURES.add(textureId)) {
            LOG.warn("[hiore] missing/invalid texture, skipping: {}", textureId);
        }
    }

    @Override
    public void submitTextClipped(IText text, float x, float y, TypeRole role, ColorRole color,
                                  Rect2f clip) {
        requireBegun();
        if (clip == null || clip.isEmpty()) {
            return;
        }
        String resolved = textSource.resolve(text);
        int argb = applyOpacity(theme.color(color));
        if (OreFonts.isHdFontActive() && HiOreHdFont.isAvailable()) {
            GuiRenderState state = OreGuiRenderState.state(extractor);
            if (state != null) {
                float poseScale = (float) Math.hypot(extractor.pose().m00(), extractor.pose().m01());
                float physScale = Math.max(1f, OreGuiScale.minecraftScale() * poseScale);
                float lineHeight = theme.type(role).lineHeight();
                if (y + lineHeight <= clip.y() || y >= clip.bottom()) {
                    return;
                }
                float maxWidth = clip.right() - Math.max(x, clip.x());
                if (maxWidth <= 0f) {
                    return;
                }
                float fullWidth = HiOreHdFont.width(resolved, role, physScale);
                if (!Float.isNaN(fullWidth)) {
                    String clipped = fullWidth <= maxWidth ? resolved
                            : TextGeometry.clipToWidth(resolved, maxWidth, value -> {
                                float w = HiOreHdFont.width(value.toString(), role, physScale);
                                return Float.isNaN(w) ? 0 : (int) Math.ceil(w);
                            });
                    if (clipped.isEmpty()) {
                        return;
                    }
                    if (HiOreHdFont.submitText(state, extractor.pose(), clipped, Math.max(x, clip.x()), y,
                            role, argb, false, extractor.scissorStack.peek(), clip)) {
                        return;
                    }
                }
            }
        }
        try {
            var font = FontRole.useDisplay(role, resolved) ? MinecraftFonts.display() : MinecraftFonts.body();
            if (y + font.lineHeight <= clip.y() || y >= clip.bottom()) {
                return;
            }
            float maxWidth = clip.right() - Math.max(x, clip.x());
            if (maxWidth <= 0f) {
                return;
            }
            String clipped = font.width(resolved) <= maxWidth ? resolved
                    : TextGeometry.clipToWidth(resolved, maxWidth, value -> font.width(value.toString()));
            if (clipped.isEmpty()) {
                return;
            }
            extractor.text(font, clipped, Math.round(Math.max(x, clip.x())), Math.round(y),
                    argb, false);
        } catch (IllegalStateException exception) {
            // Font providers are being reloaded; skip this frame instead of crashing.
        }
    }

    @Override
    public void pushClip(Rect2f rect) {
        requireBegun();
        stack.pushClip(extractor.scissorStack, extractor.pose(), rect);
    }

    @Override
    public void popClip() {
        requireBegun();
        stack.popClip(extractor.scissorStack);
    }

    @Override
    public void pushTransform(float translateX, float translateY, float scale) {
        requireBegun();
        extractor.pose().pushMatrix();
        extractor.pose().translate(translateX, translateY);
        extractor.pose().scale(scale, scale);
        stack.pushTransform();
    }

    @Override
    public void popTransform() {
        requireBegun();
        stack.popTransform();
        extractor.pose().popMatrix();
    }

    @Override
    public void pushOpacity(float alpha) {
        requireBegun();
        stack.pushOpacity(alpha);
    }

    @Override
    public void popOpacity() {
        requireBegun();
        stack.popOpacity();
    }

    private void requireBegun() {
        if (!begun) {
            throw new IllegalStateException("render context not begun");
        }
    }

    private int applyOpacity(int argb) {
        int sourceAlpha = (argb >>> 24) & 0xFF;
        int alpha = Math.round(sourceAlpha * stack.opacity());
        return ColorMath.withAlpha(argb, alpha);
    }

}
