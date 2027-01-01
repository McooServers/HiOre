package dev.hiore.adapter262;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.hiore.core.color.ColorMath;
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

    private enum Kind { BEGIN, SCENE, WINDOW, WINDOW_END, BLEND, END, BLUR, BACKDROP }

    static final class Marker implements GuiElementRenderState {
        private static final ScreenRectangle UNIT = new ScreenRectangle(0, 0, 1, 1);
        private final Matrix4f inverse = new Matrix4f();
        private Kind kind = Kind.BEGIN;
        private float opacity;
        private int index;
        private int left, top, right, bottom, color;
        private boolean consumed;
        private boolean clipped;

        boolean consumed() { return consumed; }

        void blend(GuiGraphicsExtractor extractor) {
            inverse.identity();
            left = top = Integer.MAX_VALUE;
            right = bottom = Integer.MIN_VALUE;
            emit(extractor, Kind.BLEND, 1f);
        }

        void include(ScreenRectangle bounds) {
            left = Math.min(left, bounds.left());
            right = Math.max(right, bounds.right());
            bottom = Math.max(bottom, bounds.bottom());
            top = Math.min(top, bounds.top());
        }

        void backdrop(GuiGraphicsExtractor extractor, int argb) {
            color = argb;
            emit(extractor, Kind.BACKDROP, 1f);
        }

        void begin(GuiGraphicsExtractor extractor, SceneProjection p, float alpha, boolean scene) {
            var pose = extractor.pose();
            float gui = OreGuiScale.minecraftScale();
            float scale = pose.m00() * gui;
            inverse.identity().m00(p.inverseXX()).m10(p.inverseXY()).m11(p.inverseYY())
                    .m20(p.depthX() / scale).m21(p.depthY() / scale)
                    .m02(p.centerX() * scale + pose.m20() * gui).m12(p.centerY() * scale + pose.m21() * gui)
                    .m30(p.targetX() * scale + pose.m20() * gui).m31(p.targetY() * scale + pose.m21() * gui);
            beginLayer(extractor, scene && !p.identity() ? Kind.SCENE : Kind.BEGIN, alpha);
        }

        void window(GuiGraphicsExtractor extractor, SceneProjection p) {
            // The fitted pose is already in the source texture.
            snapshotWindow(inverse, p);
            beginLayer(extractor, Kind.WINDOW, 1f);
        }

        void endWindow(GuiGraphicsExtractor extractor) { emit(extractor, Kind.WINDOW_END, 1f); }

        private void beginLayer(GuiGraphicsExtractor extractor, Kind type, float alpha) {
            // The original scissor applies to the destination even after moving the layer.
            ScreenRectangle clip = extractor.scissorStack.peek();
            clipped = clip != null;
            if (clipped) {
                left = clip.left();
                top = clip.top();
                right = clip.right();
                bottom = clip.bottom();
            }
            emit(extractor, type, alpha);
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
            consumed = false;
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
    // DynamicUniformStorage retains its last record by reference. A vector must stay immutable
    // for the whole frame, including a sequence of equal matrices with different opacity.
    private final ArrayList<Vector4f> parameters = new ArrayList<>();
    private int nextUniform;
    private final DrawRange draw;
    private Marker blur;
    private final Marker sceneFade = new Marker();
    private int cursor;
    private boolean executing;

    public SceneCompositor(DrawRange draw) { this.draw = draw; }

    public void reset() {
        markers.clear();
        stack.clear();
        nextUniform = 0;
        cursor = 0;
        blur = null;
    }

    private Vector4f options() {
        if (nextUniform == parameters.size()) parameters.add(new Vector4f());
        return parameters.get(nextUniform++);
    }

    public boolean mark(GuiElementRenderState state, int index) {
        if (!(state instanceof Marker marker)) return false;
        marker.consumed = true;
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
                    case BEGIN, BLEND -> open(main, marker);
                    case SCENE -> {
                        // A window turn can split the host into siblings. Keep its fade on the group.
                        if (marker.opacity < 1 && stack.isEmpty() && hasWindowPage()) {
                            sceneFade.opacity = marker.opacity;
                            marker.opacity = 1f;
                            open(main, sceneFade);
                        }
                        open(main, marker);
                    }
                    case WINDOW -> {
                        resolveWindow(marker.inverse, main.width, main.height);
                        if (!stack.isEmpty() && stack.getLast().kind == Kind.SCENE) {
                            // Project the fitted source first. Otherwise host parallax moves the window edge.
                            Marker scene = closeLayer(main);
                            open(main, marker);
                            open(main, scene);
                        } else open(main, marker);
                    }
                    case WINDOW_END -> {
                        if (!stack.isEmpty() && stack.getLast().kind == Kind.SCENE) {
                            Marker scene = closeLayer(main);
                            closeLayer(main);
                            open(main, scene);
                        } else closeLayer(main);
                    }
                    case END -> {
                        if (!stack.isEmpty()) closeLayer(main);
                        if (!stack.isEmpty() && stack.getLast() == sceneFade) closeLayer(main);
                    }
                    case BLUR -> blur(main, marker.opacity);
                    case BACKDROP -> backdrop(main, marker.color);
                }
            }
            if (end > from) draw.draw(name, current(main), transforms, from, end);
            return true;
        } finally {
            executing = false;
        }
    }

    private boolean hasWindowPage() {
        int depth = 0;
        for (int i = cursor; i < markers.size(); ++i) {
            switch (markers.get(i).kind) {
                case BEGIN, BLEND, SCENE -> depth++;
                case WINDOW -> {
                    if (depth == 0) return true;
                    depth++;
                }
                case END, WINDOW_END -> {
                    if (depth == 0) return false;
                    depth--;
                }
                default -> { }
            }
        }
        return false;
    }

    static void snapshotWindow(Matrix4f m, SceneProjection p) {
        m.identity().m00(p.inverseXX()).m10(p.inverseXY()).m11(p.inverseYY())
                .m20(p.depthX()).m21(p.depthY()).m02(p.centerX()).m12(p.centerY())
                .m30(p.targetX()).m31(p.targetY());
    }

    /** Convert exactly once, before any merges (including blur / backdrop flushes). */
    static void resolveWindow(Matrix4f m, float width, float height) {
        m.m10(m.m10() * width / height).m20(m.m20() / width).m21(m.m21() / height)
                .m02(m.m02() * width).m12(m.m12() * height)
                .m30(m.m30() * width).m31(m.m31() * height);
    }

    private void open(RenderTarget main, Marker marker) {
        stack.add(marker);
        clear(current(main));
    }

    private Marker closeLayer(RenderTarget main) {
        merge(main, stack.size());
        return stack.removeLast();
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
                m.inverse, m.opacity, false, m.kind == Kind.BLEND || m.clipped ? m : null);
    }

    private void backdrop(RenderTarget main, int color) {
        float alpha = ColorMath.alpha(color) / 255f;
        for (int i = stack.size(); i > 0; --i) {
            merge(main, i);
            alpha *= stack.get(i - 1).opacity;
        }
        var uniforms = RenderSystem.getDynamicUniforms().writeTransform(IDENTITY, options().set(
                ColorMath.red(color) / 255f, ColorMath.green(color) / 255f, ColorMath.blue(color) / 255f, alpha));
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "HiOre window backdrop", main.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(Fabric26Pipelines.BACKDROP);
            pass.setUniform("DynamicTransforms", uniforms);
            pass.draw(3, 1, 0, 0);
        }
        for (int i = 1; i <= stack.size(); ++i) clear(target(main, i));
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
        if (progress < 1) composite(target(main, 0), main, IDENTITY, 1 - progress, true, null);
        for (int i = 1; i <= stack.size(); ++i) clear(target(main, i));
    }

    private void composite(RenderTarget source, RenderTarget dest, Matrix4f inverse, float alpha, boolean sharp,
                           Marker bounds) {
        if (bounds != null && bounds.left >= bounds.right) return;
        var uniforms = RenderSystem.getDynamicUniforms().writeTransform(inverse,
                options().set(dest.width, dest.height, alpha, sharp ? 1 : 0));
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "HiOre composite", dest.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(Fabric26Pipelines.COMPOSITE);
            if (bounds != null) {
                int scale = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.guiScale;
                int left = Math.max(0, bounds.left * scale);
                int right = Math.min(dest.width, bounds.right * scale);
                int bottom = Math.max(0, dest.height - bounds.bottom * scale);
                int top = Math.min(dest.height, dest.height - bounds.top * scale);
                if (right <= left || top <= bottom) return;
                pass.enableScissor(left, bottom, right - left, top - bottom);
            }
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
