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
import dev.hiore.theme.TextEffects;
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
    private final List<SceneCompositor.Marker> markers = new ArrayList<>();
    private int markerIndex;
    private SceneCompositor.Marker blending;
    private final StrokeState.Pool strokes = new StrokeState.Pool();
    private final TextEffectState.Pool textEffects = new TextEffectState.Pool();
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
        strokes.close();
        textEffects.clear();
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
        if (markerIndex > 0 && markers.getFirst().consumed()) markerIndex = 0;
        strokes.begin();
        textEffects.begin();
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
        var pipeline = blending == null ? Fabric26Pipelines.PANEL : Fabric26Pipelines.PANEL_BLEND;
        if (cached == null || cached.pipeline() != pipeline || !cached.matchesPanel(pose, rect, packed, radius, textureFlag, clip, setup)) {
            cached = new SdfRectState(pipeline, new Matrix3x2f(pose),
                    rect.x(), rect.y(), rect.right(), rect.bottom(), packed, radius, textureFlag,
                    clip, panels.table.outsets[ColorMath.blue(rows)], setup);
            if (panelIndex == panelStates.size()) panelStates.add(cached);
            else panelStates.set(panelIndex, cached);
        }
        panelIndex++;
        if (cached.bounds() != null) {
            if (blending != null) blending.include(cached.bounds());
            state.addGuiElement(cached);
        }
    }

    @Override
    public void pushPanelBlend() {
        if (blending != null) throw new IllegalStateException("Nested panel blend");
        var next = marker();
        next.blend(extractor);
        blending = next;
    }

    @Override
    public void popPanelBlend() {
        if (blending == null) throw new IllegalStateException("Unbalanced panel blend");
        blending = null;
        marker().end(extractor);
    }

    @Override
    public boolean submitWindowBackdrop(int argb) {
        int color = applyOpacity(argb);
        if (ColorMath.alpha(color) != 0) marker().backdrop(extractor, color);
        return true;
    }

    @Override
    public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
        submitText(text, x, y, role, color, false);
    }

    @Override
    public void submitText(IText text, float x, float y, TypeRole role, ColorRole color, boolean shadow) {
        requireBegun();
        drawText(text, x, y, role, theme.color(color), shadow, TextEffects.NONE);
    }

    @Override
    public void submitTextArgb(IText text, float x, float y, TypeRole role, int argb) {
        submitTextArgb(text, x, y, role, argb, TextEffects.NONE);
    }

    @Override
    public void submitText(IText text, float x, float y, TypeRole role, ColorRole color, TextEffects effects) {
        requireBegun();
        drawText(text, x, y, role, theme.color(color), false, effects);
    }

    @Override
    public void submitTextArgb(IText text, float x, float y, TypeRole role, int argb, TextEffects effects) {
        requireBegun();
        drawText(text, x, y, role, argb, false, effects);
    }

    private void drawText(IText text, float x, float y, TypeRole role, int argb, boolean shadow, TextEffects effects) {
        ScreenRectangle clip = extractor.scissorStack.peek();
        if (stack.opacity() <= 0 || isEmptyScissor(clip)) return;
        int finalArgb = applyOpacity(argb);
        int edge = effects.hasOutline() ? applyOpacity(effects.outlineArgb()) : 0;
        int shade = effects.hasShadow() ? applyOpacity(effects.shadowArgb()) : 0;
        boolean decorated = ColorMath.alpha(edge) != 0 || ColorMath.alpha(shade) != 0;
        if (!decorated && ColorMath.alpha(finalArgb) == 0) return;
        String resolved = textSource.resolve(text);
        boolean hd = FontRole.useHd(role, resolved);
        GuiRenderState state = hd || decorated ? OreGuiRenderState.state(extractor) : null;
        TextEffectState run = decorated && state != null
                ? textEffects.take(effects, edge, shade, OreGuiScale.minecraftScale(), clip) : null;
        if (hd && state != null && HiOreHdFont.submitText(state, extractor.pose(), resolved, x, y,
                role, finalArgb, shadow, clip, null, run)) {
            if (run != null) run.submit(state);
            return;
        }
        try {
            var font = FontRole.useDisplay(role, resolved) ? MinecraftFonts.display() : MinecraftFonts.body();
            if (run != null) {
                run.vanilla(font, resolved, Math.round(x), Math.round(y), finalArgb, extractor.pose());
            } else {
                extractor.text(font, resolved, Math.round(x), Math.round(y), finalArgb, shadow);
            }
        } catch (IllegalStateException exception) {
            // Font providers are being reloaded; skip this frame instead of crashing.
            return;
        }
        if (run != null) run.submit(state);
    }

    @Override
    public void submitSvg(dev.hiore.components.SvgDocument svg, Rect2f rect, int tintArgb) {
        requireBegun();
        var pose = extractor.pose();
        int scale = OreGuiScale.minecraftScale();
        int width = SvgTextureCache.physicalSize(rect.width(), scale, Math.hypot(pose.m00(), pose.m01()));
        int height = SvgTextureCache.physicalSize(rect.height(), scale, Math.hypot(pose.m10(), pose.m11()));
        Identifier id = SvgTextureCache.request(svg, width, height, svg.usesCurrentColor() ? tintArgb : -1, null);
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
        submitStroke(xs, ys, count, argb, thickness, dashLen, gapLen, 0f, true, 0f, false);
    }

    @Override
    public void submitStroke(float[] xs, float[] ys, int count, int argb, float width,
                             float dash, float gap, float phase, boolean round, float miterLimit, boolean closed) {
        requireBegun();
        int color = applyOpacity(argb);
        ScreenRectangle clip = extractor.scissorStack.peek();
        if (!(width > 0f) || !Float.isFinite(width) || ColorMath.alpha(color) == 0
                || !Float.isFinite(miterLimit) || isEmptyScissor(clip)) return;
        submitStrokeState(strokes.path(extractor.pose(), clip, xs, ys, count, color, width, dash, gap,
                phase, round, Math.clamp(miterLimit, 0f, 16f), closed, pixelSize()));
    }

    @Override
    public float pixelSize() {
        var pose = extractor.pose();
        return 1f / Math.max(0.0001f, (float) Math.hypot(pose.m00(), pose.m01()) * OreGuiScale.minecraftScale());
    }

    private void submitStrokeState(StrokeState stroke) {
        if (stroke == null || stroke.bounds() == null) return;
        GuiRenderState state = OreGuiRenderState.state(extractor);
        if (state == null) throw new IllegalStateException("GuiRenderState access unavailable");
        state.addGuiElement(stroke);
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
            submitStroke(xs, ys, n, strokeArgb, strokeWidth, 0f, 0f, 0f, true, 0f, true);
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
        int color = applyOpacity(argb);
        ScreenRectangle clip = extractor.scissorStack.peek();
        if (!(radius > 0f) || !(thickness > 0f) || !Float.isFinite(radius) || !Float.isFinite(thickness)
                || !Float.isFinite(cx) || !Float.isFinite(cy) || !Float.isFinite(startDeg)
                || !Float.isFinite(sweepDeg) || Math.round(sweepDeg * 64f) == 0
                || ColorMath.alpha(color) == 0 || isEmptyScissor(clip)) return;
        submitStrokeState(strokes.arc(extractor.pose(), clip, cx, cy, radius, startDeg, sweepDeg,
                color, thickness, roundedCaps, pixelSize()));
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
        if (FontRole.useHd(role, resolved)) {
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
                            role, argb, false, extractor.scissorStack.peek(), clip, null)) {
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

    private SceneCompositor.Marker marker() {
        requireBegun();
        if (markerIndex == markers.size()) markers.add(new SceneCompositor.Marker());
        return markers.get(markerIndex++);
    }

    @Override
    public boolean supportsLayerComposition() { return true; }

    @Override
    public void pushLayer(dev.hiore.core.geom.SceneProjection projection, float alpha) {
        marker().begin(extractor, projection, alpha, false);
    }

    @Override
    public void pushSceneLayer(dev.hiore.core.geom.SceneProjection projection, float alpha) {
        marker().begin(extractor, projection, alpha, true);
    }

    @Override
    public void pushWindowPage(dev.hiore.core.geom.SceneProjection projection) {
        marker().window(extractor, projection);
    }

    @Override
    public void popWindowPage() {
        marker().endWindow(extractor);
    }

    @Override
    public void popLayer() {
        marker().end(extractor);
    }

    @Override
    public void blurBackdrop(float progress) {
        if (progress > 0) marker().blur(extractor, progress);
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
        int alpha = Math.round(ColorMath.alpha(argb) * stack.opacity());
        return ColorMath.withAlpha(argb, alpha);
    }

}
