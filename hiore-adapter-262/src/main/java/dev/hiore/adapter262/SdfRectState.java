package dev.hiore.adapter262;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.hiore.core.geom.Insets;
import dev.hiore.core.geom.Rect2f;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2fc;

import java.util.Objects;

final class SdfRectState implements GuiElementRenderState {
    static final float FIXED_SCALE = 8f;
    private static final Insets NO_OUTSET = new Insets();

    private final RenderPipeline pipeline;
    private final Matrix3x2fc pose;
    private final float x0;
    private final float y0;
    private final float x1;
    private final float y1;
    private final int color;
    private final float radius;
    private final float border;
    private final Insets outset;
    private final TextureSetup textures;
    private final ScreenRectangle bounds;
    private final ScreenRectangle scissor;

    SdfRectState(RenderPipeline pipeline, Matrix3x2fc pose,
                 float x0, float y0, float x1, float y1,
                 int color, float radius, float border, ScreenRectangle scissor) {
        this(pipeline, pose, x0, y0, x1, y1, color, radius, border, scissor,
                NO_OUTSET, TextureSetup.noTexture());
    }

    SdfRectState(RenderPipeline pipeline, Matrix3x2fc pose, float x0, float y0, float x1, float y1,
                 int color, float radius, float border, ScreenRectangle scissor,
                 Insets outset, TextureSetup textures) {
        this.pipeline = pipeline;
        this.pose = pose;
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.color = color;
        this.radius = radius;
        this.border = border;
        this.outset = outset;
        this.textures = textures;
        this.bounds = computeBounds(pose, x0 - outset.left(), y0 - outset.top(),
                x1 + outset.right(), y1 + outset.bottom(), scissor);
        this.scissor = scissor;
    }

    boolean matchesPanel(Matrix3x2fc transform, Rect2f rect, int packed, float r, float textureFlag,
                         ScreenRectangle clip, TextureSetup setup) {
        return color == packed && radius == r && border == textureFlag && textures == setup
                && x0 == rect.x() && y0 == rect.y() && x1 == rect.right() && y1 == rect.bottom()
                && pose.equals(transform, 0f) && Objects.equals(scissor, clip);
    }

    private static ScreenRectangle computeBounds(Matrix3x2fc pose, float x0, float y0,
                                                 float x1, float y1, ScreenRectangle scissor) {
        if (!(x1 > x0) || !(y1 > y0)) {
            return null;
        }
        int left = (int) Math.floor(x0);
        int top = (int) Math.floor(y0);
        int width = (int) Math.ceil(x1) - left;
        int height = (int) Math.ceil(y1) - top;
        if (width <= 0 || height <= 0) {
            return null;
        }
        ScreenRectangle raw = new ScreenRectangle(left, top, width, height).transformMaxBounds(pose);
        if (scissor == null) {
            return raw.width() > 0 && raw.height() > 0 ? raw : null;
        }
        if (scissor.width() <= 0 || scissor.height() <= 0) {
            return null;
        }
        ScreenRectangle clipped = raw.intersection(scissor);
        return (clipped != null && clipped.width() > 0 && clipped.height() > 0) ? clipped : null;
    }

    private static int toFixed(float value) {
        if (!(value > 0f) || !Float.isFinite(value)) {
            return 0;
        }
        return Math.clamp(Math.round(value * FIXED_SCALE), 0, Short.MAX_VALUE);
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        float width = x1 - x0;
        float height = y1 - y0;
        int scaledRadius = toFixed(radius);
        int scaledBorder = toFixed(border);
        int scaledWidth = toFixed(width);
        int scaledHeight = toFixed(height);
        // Extend the quad and its local coordinates, keeping the SDF centred on the original box.
        float l = -outset.left();
        float t = -outset.top();
        float r = width + outset.right();
        float b = height + outset.bottom();
        consumer.addVertexWith2DPose(pose, x0 + l, y0 + t).setColor(color)
                .setUv(l, t).setUv1(scaledRadius, scaledBorder).setUv2(scaledWidth, scaledHeight);
        consumer.addVertexWith2DPose(pose, x0 + l, y1 + outset.bottom()).setColor(color)
                .setUv(l, b).setUv1(scaledRadius, scaledBorder).setUv2(scaledWidth, scaledHeight);
        consumer.addVertexWith2DPose(pose, x1 + outset.right(), y1 + outset.bottom()).setColor(color)
                .setUv(r, b).setUv1(scaledRadius, scaledBorder).setUv2(scaledWidth, scaledHeight);
        consumer.addVertexWith2DPose(pose, x1 + outset.right(), y0 + t).setColor(color)
                .setUv(r, t).setUv1(scaledRadius, scaledBorder).setUv2(scaledWidth, scaledHeight);
    }

    @Override
    public RenderPipeline pipeline() {
        return pipeline;
    }

    @Override
    public TextureSetup textureSetup() {
        return textures;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return scissor;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}
