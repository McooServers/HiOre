package dev.hiore.adapter262;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.hiore.core.geom.StrokePath;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import java.util.ArrayList;

/** A complete path or analytical arc. Parameter images are resolved only during mesh preparation. */
final class StrokeState implements GuiElementRenderState {
    static final class Pool {
        private final ArrayList<StrokeState> states = new ArrayList<>();
        private int next;
        private StrokePath scratch = new StrokePath();

        void begin() {
            if (next > 0 && states.get(0).consumed) next = 0;
        }

        private StrokeState take() {
            if (next == states.size()) states.add(new StrokeState());
            StrokeState state = states.get(next++);
            state.consumed = false;
            return state;
        }

        StrokeState path(Matrix3x2fc pose, ScreenRectangle clip, float[] xs, float[] ys, int count,
                         int color, float width, float dash, float gap, float phase, boolean round,
                         float limit, boolean closed, float aa) {
            if (!scratch.build(xs, ys, count, closed, dash, gap, phase, round, limit > 0f)) return null;
            float pad = width * 0.5f * Math.max(1f, limit) + aa;
            StrokeState state = take();
            if (!state.path.same(scratch)) {
                StrokePath old = state.path;
                state.path = scratch;
                scratch = old;
                state.dirty = true;
            }
            StrokePath path = state.path;
            state.arc = false;
            state.p0 = fixed(width);
            state.p1 = Math.round(limit * 128f);
            state.p2 = path.size();
            state.p3 = 0;
            state.set(pose, clip, color, path.left() - pad, path.top() - pad,
                    path.right() + pad, path.bottom() + pad, 0, 0);
            if (state.bounds == null) next--;
            return state;
        }

        StrokeState arc(Matrix3x2fc pose, ScreenRectangle clip, float x, float y, float radius,
                        float start, float sweep, int color, float width, boolean round, float aa) {
            float r = radius + width * 0.5f + aa;
            StrokeState state = take();
            state.arc = true;
            state.p0 = fixed(radius);
            state.p1 = round ? fixed(width) : -fixed(width);
            state.p2 = Math.round(start % 360f * 64f);
            state.p3 = Math.round(Math.clamp(sweep, -360f, 360f) * 64f);
            state.set(pose, clip, color, x - r, y - r, x + r, y + r, x, y);
            if (state.bounds == null) next--;
            return state;
        }

        void close() {
            for (StrokeState state : states) {
                if (state.texture != null) state.texture.close();
            }
            states.clear();
            next = 0;
        }
    }

    private final Matrix3x2f pose = new Matrix3x2f();
    private StrokePath path = new StrokePath();
    private DynamicTexture texture;
    private TextureSetup setup;
    private ScreenRectangle bounds, scissor;
    private float left, top, right, bottom, cx, cy;
    private int color, p0, p1, p2, p3;
    private boolean arc, dirty, consumed;

    private static int fixed(float value) {
        return Math.clamp(Math.round(value * SdfRectState.FIXED_SCALE), 1, Short.MAX_VALUE);
    }

    private void set(Matrix3x2fc transform, ScreenRectangle clip, int argb, float x0, float y0,
                     float x1, float y1, float centerX, float centerY) {
        if (bounds == null || x0 != left || y0 != top || x1 != right || y1 != bottom
                || !pose.equals(transform, 0f) || !java.util.Objects.equals(clip, scissor)) {
            bounds = SdfRectState.computeBounds(transform, x0, y0, x1, y1, clip);
        }
        pose.set(transform);
        scissor = clip;
        color = argb;
        left = x0;
        top = y0;
        right = x1;
        bottom = y1;
        cx = centerX;
        cy = centerY;
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        vertex(consumer, left, top);
        vertex(consumer, left, bottom);
        vertex(consumer, right, bottom);
        vertex(consumer, right, top);
        consumed = true;
    }

    private void vertex(VertexConsumer consumer, float x, float y) {
        consumer.addVertexWith2DPose(pose, x, y).setColor(color).setUv(x - cx, y - cy)
                .setUv1(p0, p1).setUv2(p2, p3);
    }

    @Override
    public TextureSetup textureSetup() {
        if (arc) return TextureSetup.noTexture();
        if (dirty) {
            if (texture == null || texture.getPixels().getHeight() < path.size()) {
                if (texture != null) texture.close();
                texture = new DynamicTexture("HiOre stroke", StrokePath.STRIDE, path.size(), false);
                setup = TextureSetup.singleTexture(texture.getTextureView(), texture.getSampler());
            }
            var image = texture.getPixels();
            for (int i = 0; i < path.size(); ++i) {
                for (int j = 0; j < StrokePath.STRIDE; ++j) {
                    image.setPixel(j, i, Float.floatToRawIntBits(path.get(i, j)));
                }
            }
            texture.upload();
            dirty = false;
        }
        return setup;
    }

    @Override public RenderPipeline pipeline() { return arc ? Fabric26Pipelines.ARC : Fabric26Pipelines.STROKE; }
    @Override public ScreenRectangle scissorArea() { return scissor; }
    @Override public ScreenRectangle bounds() { return bounds; }
}
