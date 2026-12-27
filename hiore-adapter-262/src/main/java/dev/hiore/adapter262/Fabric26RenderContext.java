package dev.hiore.adapter262;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.ITextSource;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.text.TextGeometry;
import dev.hiore.theme.ColorRole;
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
        theme = next;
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
        if (scissor != null && (scissor.width() <= 0 || scissor.height() <= 0
                || scissor.right() <= 0 || scissor.bottom() <= 0)) {
            return;
        }
        GuiRenderState state = OreGuiRenderState.state(extractor);
        if (state == null) {
            throw new IllegalStateException("GuiRenderState access unavailable");
        }
        SdfRectState sdf = new SdfRectState(Fabric26Pipelines.SDF, new Matrix3x2f(extractor.pose()),
                rect.x(), rect.y(), rect.right(), rect.bottom(), applyOpacity(argb),
                Math.round(radius), Math.round(border), scissor);
        if (sdf.bounds() == null) {
            return;
        }
        state.addGuiElement(sdf);
        if (SDF_LOGGED.compareAndSet(false, true)) {
            LOG.info("[hiore] sdf submit accepted");
        }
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
        if (OreFonts.bodyFamily() == OreFonts.Family.HARMONY && HiOreHdFont.isAvailable()) {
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
        if (OreFonts.bodyFamily() == OreFonts.Family.HARMONY && HiOreHdFont.isAvailable()) {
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

    private static void warnTexture(String textureId) {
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
        if (OreFonts.bodyFamily() == OreFonts.Family.HARMONY && HiOreHdFont.isAvailable()) {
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