package dev.hiore.adapter262;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2fc;

/**
 * Lightweight {@link GuiElementRenderState} for arbitrary position+color quad meshes
 * (area-gradient trapezoids and filled polygons) rendered through {@code RenderPipelines.GUI}.
 * All emitted quads are wound screen-space CCW ({@code cross(v1 - v0, v2 - v0) <= 0}), matching
 * {@link net.minecraft.client.renderer.state.gui.ColoredRectangleRenderState}.
 */
final class ColoredMeshState implements GuiElementRenderState {
    private static final double EPSILON = 1e-6d;
    private static final double DUPLICATE_SQ = 1e-8d;

    private final RenderPipeline pipeline;
    private final Matrix3x2fc pose;
    private final float[] vx;
    private final float[] vy;
    private final int[] colors;
    private final int vertexCount;
    private final ScreenRectangle bounds;
    private final ScreenRectangle scissor;

    ColoredMeshState(RenderPipeline pipeline, Matrix3x2fc pose,
                     float[] vx, float[] vy, int[] colors, int vertexCount,
                     ScreenRectangle scissor) {
        this.pipeline = pipeline;
        this.pose = pose;
        this.vx = vx;
        this.vy = vy;
        this.colors = colors;
        this.vertexCount = vertexCount;
        this.scissor = scissor;
        this.bounds = computeBounds(pose, vx, vy, vertexCount, scissor);
    }

    static ColoredMeshState areaGradient(RenderPipeline pipeline, Matrix3x2fc pose,
                                         float[] xs, float[] ys, int count, float baselineY,
                                         int topArgb, int bottomArgb, ScreenRectangle scissor) {
        if (xs == null || ys == null || count < 2 || !Float.isFinite(baselineY)) {
            return null;
        }
        if ((topArgb >>> 24) == 0 && (bottomArgb >>> 24) == 0) {
            return null;
        }
        int maxQuads = 0;
        for (int i = 1; i < count; i++) {
            float x0 = xs[i - 1];
            float y0 = ys[i - 1];
            float x1 = xs[i];
            float y1 = ys[i];
            if (!(Math.abs(x1 - x0) > 0f)) {
                continue;
            }
            float d0 = y0 - baselineY;
            float d1 = y1 - baselineY;
            if (d0 == 0f && d1 == 0f) {
                continue;
            }
            maxQuads += (d0 * d1 < 0f) ? 2 : 1;
        }
        if (maxQuads == 0) {
            return null;
        }
        float[] vx = new float[maxQuads * 4];
        float[] vy = new float[maxQuads * 4];
        int[] vc = new int[maxQuads * 4];
        int pos = 0;
        for (int i = 1; i < count; i++) {
            float x0 = xs[i - 1];
            float y0 = ys[i - 1];
            float x1 = xs[i];
            float y1 = ys[i];
            if (!(Math.abs(x1 - x0) > 0f)) {
                continue;
            }
            float d0 = y0 - baselineY;
            float d1 = y1 - baselineY;
            if (d0 == 0f && d1 == 0f) {
                continue;
            }
            if (d0 * d1 < 0f) {
                float t = (baselineY - y0) / (y1 - y0);
                float xm = x0 + (x1 - x0) * t;
                pos = emitOrientedTriangle(vx, vy, vc, pos,
                        x0, y0, topArgb,
                        x0, baselineY, bottomArgb,
                        xm, baselineY, bottomArgb);
                pos = emitOrientedTriangle(vx, vy, vc, pos,
                        xm, baselineY, bottomArgb,
                        x1, baselineY, bottomArgb,
                        x1, y1, topArgb);
            } else {
                pos = emitOrientedQuad(vx, vy, vc, pos,
                        x0, y0, topArgb,
                        x0, baselineY, bottomArgb,
                        x1, baselineY, bottomArgb,
                        x1, y1, topArgb);
            }
        }
        if (pos == 0) {
            return null;
        }
        return new ColoredMeshState(pipeline, pose, vx, vy, vc, pos, scissor);
    }

    static ColoredMeshState polygonFill(RenderPipeline pipeline, Matrix3x2fc pose,
                                        float[] xs, float[] ys, int count, int fillArgb,
                                        ScreenRectangle scissor) {
        if (xs == null || ys == null || count < 3 || (fillArgb >>> 24) == 0) {
            return null;
        }
        int[] ring = new int[count];
        int m = 0;
        for (int i = 0; i < count; i++) {
            if (m > 0 && samePoint(xs[ring[m - 1]], ys[ring[m - 1]], xs[i], ys[i])) {
                continue;
            }
            ring[m++] = i;
        }
        while (m > 1 && samePoint(xs[ring[0]], ys[ring[0]], xs[ring[m - 1]], ys[ring[m - 1]])) {
            m--;
        }
        if (m < 3) {
            return null;
        }
        double signedArea2 = 0.0;
        for (int i = 0; i < m; i++) {
            int a = ring[i];
            int b = ring[(i + 1) % m];
            signedArea2 += (double) xs[a] * ys[b] - (double) xs[b] * ys[a];
        }
        if (Math.abs(signedArea2) <= EPSILON) {
            return null;
        }
        double winding = signedArea2 < 0.0 ? -1.0 : 1.0;

        float[] vx = new float[(m - 2) * 4];
        float[] vy = new float[(m - 2) * 4];
        int[] vc = new int[(m - 2) * 4];
        int pos = 0;
        int remaining = m;
        int[] work = ring.clone();
        boolean fallback = false;
        while (remaining > 3) {
            int earPos = -1;
            boolean collinearClip = false;
            for (int i = 0; i < remaining; i++) {
                int prev = work[(i + remaining - 1) % remaining];
                int curr = work[i];
                int next = work[(i + 1) % remaining];
                double cross = cross(xs[prev], ys[prev], xs[curr], ys[curr], xs[next], ys[next]);
                if (Math.abs(cross) <= EPSILON) {
                    earPos = i;
                    collinearClip = true;
                    break;
                }
                if (cross * winding < 0.0) {
                    continue;
                }
                if (isEar(xs, ys, work, remaining, prev, curr, next, winding)) {
                    earPos = i;
                    break;
                }
            }
            if (earPos < 0) {
                fallback = true;
                break;
            }
            if (!collinearClip) {
                int prev = work[(earPos + remaining - 1) % remaining];
                int curr = work[earPos];
                int next = work[(earPos + 1) % remaining];
                pos = emitOrientedTriangle(vx, vy, vc, pos,
                        xs[prev], ys[prev], fillArgb,
                        xs[curr], ys[curr], fillArgb,
                        xs[next], ys[next], fillArgb);
            }
            System.arraycopy(work, earPos + 1, work, earPos, remaining - earPos - 1);
            remaining--;
        }
        if (!fallback && remaining == 3) {
            int a = work[0];
            int b = work[1];
            int c = work[2];
            pos = emitOrientedTriangle(vx, vy, vc, pos,
                    xs[a], ys[a], fillArgb,
                    xs[b], ys[b], fillArgb,
                    xs[c], ys[c], fillArgb);
        } else if (fallback) {
            float sumX = 0f;
            float sumY = 0f;
            for (int i = 0; i < m; i++) {
                sumX += xs[ring[i]];
                sumY += ys[ring[i]];
            }
            float cx = sumX / m;
            float cy = sumY / m;
            vx = new float[m * 4];
            vy = new float[m * 4];
            vc = new int[m * 4];
            pos = 0;
            for (int i = 0; i < m; i++) {
                int a = ring[i];
                int b = ring[(i + 1) % m];
                pos = emitOrientedTriangle(vx, vy, vc, pos,
                        cx, cy, fillArgb,
                        xs[a], ys[a], fillArgb,
                        xs[b], ys[b], fillArgb);
            }
        }
        if (pos == 0) {
            return null;
        }
        return new ColoredMeshState(pipeline, pose, vx, vy, vc, pos, scissor);
    }

    private static boolean isEar(float[] xs, float[] ys, int[] ring, int remaining,
                                 int prev, int curr, int next, double winding) {
        float ax = xs[prev];
        float ay = ys[prev];
        float bx = xs[curr];
        float by = ys[curr];
        float cx = xs[next];
        float cy = ys[next];
        for (int i = 0; i < remaining; i++) {
            int p = ring[i];
            if (p == prev || p == curr || p == next) {
                continue;
            }
            float px = xs[p];
            float py = ys[p];
            if (samePoint(px, py, ax, ay) || samePoint(px, py, bx, by) || samePoint(px, py, cx, cy)) {
                continue;
            }
            if (pointInTriangle(px, py, ax, ay, bx, by, cx, cy, winding)) {
                return false;
            }
        }
        return true;
    }

    private static boolean pointInTriangle(float px, float py,
                                           float ax, float ay, float bx, float by, float cx, float cy,
                                           double winding) {
        double c1 = cross(ax, ay, bx, by, px, py) * winding;
        double c2 = cross(bx, by, cx, cy, px, py) * winding;
        double c3 = cross(cx, cy, ax, ay, px, py) * winding;
        return c1 >= -EPSILON && c2 >= -EPSILON && c3 >= -EPSILON;
    }

    private static double cross(float ax, float ay, float bx, float by, float cx, float cy) {
        return (double) (bx - ax) * (cy - ay) - (double) (by - ay) * (cx - ax);
    }

    private static boolean samePoint(float ax, float ay, float bx, float by) {
        double dx = ax - bx;
        double dy = ay - by;
        return dx * dx + dy * dy <= DUPLICATE_SQ;
    }

    private static int emitOrientedQuad(float[] vx, float[] vy, int[] vc, int pos,
                                        float ax, float ay, int ac,
                                        float bx, float by, int bc,
                                        float cx, float cy, int cc,
                                        float dx, float dy, int dc) {
        double area2 = cross(ax, ay, bx, by, cx, cy) + cross(ax, ay, cx, cy, dx, dy);
        if (Math.abs(area2) <= EPSILON) {
            return pos;
        }
        if (area2 < 0.0) {
            vx[pos] = ax; vy[pos] = ay; vc[pos] = ac;
            vx[pos + 1] = bx; vy[pos + 1] = by; vc[pos + 1] = bc;
            vx[pos + 2] = cx; vy[pos + 2] = cy; vc[pos + 2] = cc;
            vx[pos + 3] = dx; vy[pos + 3] = dy; vc[pos + 3] = dc;
        } else {
            vx[pos] = ax; vy[pos] = ay; vc[pos] = ac;
            vx[pos + 1] = dx; vy[pos + 1] = dy; vc[pos + 1] = dc;
            vx[pos + 2] = cx; vy[pos + 2] = cy; vc[pos + 2] = cc;
            vx[pos + 3] = bx; vy[pos + 3] = by; vc[pos + 3] = bc;
        }
        return pos + 4;
    }

    private static int emitOrientedTriangle(float[] vx, float[] vy, int[] vc, int pos,
                                            float ax, float ay, int ac,
                                            float bx, float by, int bc,
                                            float cx, float cy, int cc) {
        double area2 = cross(ax, ay, bx, by, cx, cy);
        if (Math.abs(area2) <= EPSILON) {
            return pos;
        }
        if (area2 < 0.0) {
            vx[pos] = ax; vy[pos] = ay; vc[pos] = ac;
            vx[pos + 1] = bx; vy[pos + 1] = by; vc[pos + 1] = bc;
            vx[pos + 2] = cx; vy[pos + 2] = cy; vc[pos + 2] = cc;
            vx[pos + 3] = ax; vy[pos + 3] = ay; vc[pos + 3] = ac;
        } else {
            vx[pos] = ax; vy[pos] = ay; vc[pos] = ac;
            vx[pos + 1] = cx; vy[pos + 1] = cy; vc[pos + 1] = cc;
            vx[pos + 2] = bx; vy[pos + 2] = by; vc[pos + 2] = bc;
            vx[pos + 3] = ax; vy[pos + 3] = ay; vc[pos + 3] = ac;
        }
        return pos + 4;
    }

    private static ScreenRectangle computeBounds(Matrix3x2fc pose, float[] vx, float[] vy,
                                                 int vertexCount, ScreenRectangle scissor) {
        if (vertexCount < 4) {
            return null;
        }
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < vertexCount; i++) {
            float x = vx[i];
            float y = vy[i];
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
        }
        int left = (int) Math.floor(minX);
        int top = (int) Math.floor(minY);
        int width = (int) Math.ceil(maxX) - left;
        int height = (int) Math.ceil(maxY) - top;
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

    int vertexCount() {
        return vertexCount;
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i < vertexCount; i++) {
            consumer.addVertexWith2DPose(pose, vx[i], vy[i]).setColor(colors[i]);
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return pipeline;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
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
