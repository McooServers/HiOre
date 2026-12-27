package dev.hiore.adapter262;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

/**
 * Batched GUI render state for a run of crisp FreeType-rasterized glyphs sharing one atlas page.
 * All quad coordinates are already in screen GUI space snapped to physical pixel boundaries.
 */
final class HdTextRenderState implements GuiElementRenderState {
    private static final Matrix3x2f IDENTITY = new Matrix3x2f();
    static final int FLOATS_PER_QUAD = 8;

    private final RenderPipeline pipeline;
    private final TextureSetup textureSetup;
    private final float[] quads;
    private final int quadCount;
    private final int color;
    private final ScreenRectangle bounds;
    private final ScreenRectangle scissor;

    HdTextRenderState(RenderPipeline pipeline, TextureSetup textureSetup,
                      float[] quads, int quadCount, int color,
                      ScreenRectangle bounds, ScreenRectangle scissor) {
        this.pipeline = pipeline;
        this.textureSetup = textureSetup;
        this.quads = quads;
        this.quadCount = quadCount;
        this.color = color;
        this.bounds = bounds;
        this.scissor = scissor;
    }

    static ScreenRectangle computeBounds(float minX, float minY, float maxX, float maxY,
                                         ScreenRectangle scissor) {
        if (!(maxX > minX) || !(maxY > minY)) {
            return null;
        }
        int ix0 = (int) Math.floor(minX);
        int iy0 = (int) Math.floor(minY);
        int iw = Math.max(1, (int) Math.ceil(maxX) - ix0);
        int ih = Math.max(1, (int) Math.ceil(maxY) - iy0);
        ScreenRectangle raw = new ScreenRectangle(ix0, iy0, iw, ih);
        if (scissor == null) {
            return raw;
        }
        if (scissor.width() <= 0 || scissor.height() <= 0) {
            return null;
        }
        ScreenRectangle clipped = raw.intersection(scissor);
        return (clipped != null && clipped.width() > 0 && clipped.height() > 0) ? clipped : null;
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i < quadCount; i++) {
            int o = i * FLOATS_PER_QUAD;
            float x0 = quads[o];
            float y0 = quads[o + 1];
            float x1 = quads[o + 2];
            float y1 = quads[o + 3];
            float u0 = quads[o + 4];
            float v0 = quads[o + 5];
            float u1 = quads[o + 6];
            float v1 = quads[o + 7];
            consumer.addVertexWith2DPose(IDENTITY, x0, y0).setUv(u0, v0).setColor(color);
            consumer.addVertexWith2DPose(IDENTITY, x0, y1).setUv(u0, v1).setColor(color);
            consumer.addVertexWith2DPose(IDENTITY, x1, y1).setUv(u1, v1).setColor(color);
            consumer.addVertexWith2DPose(IDENTITY, x1, y0).setUv(u1, v0).setColor(color);
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return pipeline;
    }

    @Override
    public TextureSetup textureSetup() {
        return textureSetup;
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
