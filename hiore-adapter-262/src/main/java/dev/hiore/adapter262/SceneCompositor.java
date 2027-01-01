package dev.hiore.adapter262;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.hiore.core.geom.SceneProjection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Optional;
import java.util.function.Supplier;

/** Runs only for tagged GUI ranges. All vanilla glyph, item and PIP preparation has already finished. */
public final class SceneCompositor {
    @FunctionalInterface
    public interface DrawRange {
        void draw(Supplier<String> name, RenderTarget target, GpuBufferSlice transforms, int start, int end);
    }

    private enum Kind { BEGIN, END, BLUR }

    static final class Marker implements GuiElementRenderState {
        private static final ScreenRectangle UNIT = new ScreenRectangle(0, 0, 1, 1);
        private final Matrix4f inverse = new Matrix4f();
        private Kind kind;
        private float opacity;
        private int index;

        void begin(GuiGraphicsExtractor extractor, SceneProjection p, float alpha) {
            var pose = extractor.pose();
            float gui = OreGuiScale.minecraftScale();
            float scale = pose.m00() * gui;
            inverse.identity().m00(p.inverseXX()).m10(p.inverseXY()).m11(p.inverseYY())
                    .m20(p.depthX() / scale).m21(p.depthY() / scale)
                    .m02(p.centerX() * scale + pose.m20() * gui).m12(p.centerY() * scale + pose.m21() * gui)
                    .m30(p.targetX() * scale + pose.m20() * gui).m31(p.targetY() * scale + pose.m21() * gui);
            emit(extractor, Kind.BEGIN, alpha);
        }

        void end(GuiGraphicsExtractor extractor) { emit(extractor, Kind.END, 1f); }

        void blur(GuiGraphicsExtractor extractor, float progress) {
            if (progress > 0 && Minecraft.getInstance().options.getMenuBackgroundBlurriness() > 0) {
                emit(extractor, Kind.BLUR, Math.min(1, progress));
            }
        }

        private void emit(GuiGraphicsExtractor extractor, Kind type, float alpha) {
            var state = OreGuiRenderState.state(extractor);
            if (state == null) return;
            kind = type;
            opacity = alpha;
            state.nextStratum();
            state.addGuiElement(this);
            state.nextStratum();
        }

        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public ScreenRectangle bounds() { return UNIT; }
        @Override public void buildVertices(VertexConsumer consumer) { }
    }

    private static final Vector4f TRANSPARENT = new Vector4f(0f);
    private static final Matrix4f IDENTITY = new Matrix4f();
    private final ArrayList<Marker> markers = new ArrayList<>();
    private final ArrayList<Marker> stack = new ArrayList<>();
    private final ArrayList<TextureTarget> targets = new ArrayList<>();
    private final Vector4f options = new Vector4f();
    private final DrawRange draw;
    private Marker blur;
    private int cursor;
    private boolean executing;

    public SceneCompositor(DrawRange draw) { this.draw = draw; }

    public void reset() {
        markers.clear();
        stack.clear();
        cursor = 0;
        blur = null;
    }

    public boolean mark(GuiElementRenderState state, int index) {
        if (!(state instanceof Marker marker)) return false;
        marker.index = index;
        markers.add(marker);
        if (marker.kind == Kind.BLUR) blur = marker;
        return true;
    }

    public boolean execute(Supplier<String> name, RenderTarget main, GpuBufferSlice transforms,
                           int start, int end, boolean vanillaBlur) {
        if (executing || cursor >= markers.size()) return false;
        executing = true;
        try {
            int from = start;
            while (cursor < markers.size()) {
                Marker marker = markers.get(cursor);
                if (marker.index > end) break;
                cursor++;
                if (marker.kind == Kind.BLUR && (marker != blur || vanillaBlur)) continue;
                if (marker.index > from) draw.draw(name, current(main), transforms, from, marker.index);
                from = marker.index;
                switch (marker.kind) {
                    case BEGIN -> {
                        stack.add(marker);
                        clear(current(main));
                    }
                    case END -> {
                        if (!stack.isEmpty()) {
                            merge(main, stack.size());
                            stack.removeLast();
                        }
                    }
                    case BLUR -> blur(main, marker.opacity);
                }
            }
            if (end > from) draw.draw(name, current(main), transforms, from, end);
            return true;
        } finally {
            executing = false;
        }
    }

    private RenderTarget current(RenderTarget main) {
        return stack.isEmpty() ? main : target(main, stack.size());
    }

    private TextureTarget target(RenderTarget main, int index) {
        while (targets.size() <= index) targets.add(null);
        TextureTarget t = targets.get(index);
        if (t == null || t.getColorTexture().getFormat() != main.getColorTexture().getFormat()) {
            if (t != null) t.destroyBuffers();
            t = new TextureTarget("HiOre layer", main.width, main.height, index != 0, main.getColorTexture().getFormat());
            targets.set(index, t);
        } else if (t.width != main.width || t.height != main.height) {
            t.resize(main.width, main.height);
        }
        return t;
    }

    private static void clear(RenderTarget t) {
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(t.getColorTexture(),
                TRANSPARENT, t.getDepthTexture(), 0d);
    }

    private void merge(RenderTarget main, int depth) {
        Marker m = stack.get(depth - 1);
        if (m.opacity > 0) composite(target(main, depth), depth == 1 ? main : target(main, depth - 1),
                m.inverse, m.opacity, false);
    }

    private void blur(RenderTarget main, float progress) {
        // Flush all lower content through its transforms before the one post-chain pass.
        for (int i = stack.size(); i > 0; --i) merge(main, i);
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        if (progress < 1) {
            encoder.copyTextureToTexture(main.getColorTexture(), target(main, 0).getColorTexture(),
                    0, 0, 0, 0, 0, main.width, main.height);
        }
        Minecraft.getInstance().gameRenderer.processBlurEffect();
        if (progress < 1) composite(target(main, 0), main, IDENTITY, 1 - progress, true);
        for (int i = 1; i <= stack.size(); ++i) clear(target(main, i));
    }

    private void composite(RenderTarget source, RenderTarget dest, Matrix4f inverse, float alpha, boolean sharp) {
        var uniforms = RenderSystem.getDynamicUniforms().writeTransform(inverse,
                options.set(dest.width, dest.height, alpha, sharp ? 1 : 0));
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "HiOre composite", dest.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(Fabric26Pipelines.COMPOSITE);
            pass.setUniform("DynamicTransforms", uniforms);
            pass.bindTexture("InSampler", source.getColorTextureView(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }
    }

    public void close() {
        for (TextureTarget target : targets) if (target != null) target.destroyBuffers();
        targets.clear();
        reset();
    }
}
