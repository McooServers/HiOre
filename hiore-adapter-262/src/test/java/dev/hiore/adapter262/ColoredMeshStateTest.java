package dev.hiore.adapter262;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColoredMeshStateTest {
    @Test
    void areaGradientEmitsCcwTrapezoidsAboveBelowAndAcrossBaseline() {
        Matrix3x2f identity = new Matrix3x2f();
        int top = 0x4038BDF8;
        int bottom = 0x0038BDF8;

        // Above baseline: exact trapezoid
        ColoredMeshState above = ColoredMeshState.areaGradient(null, identity,
                new float[]{10f, 50f}, new float[]{20f, 40f}, 2, 80f, top, bottom, null);
        assertNotNull(above);
        assertEquals(4, above.vertexCount());
        List<Vertex> vAbove = capture(above);
        assertAllQuadsScreenCcw(vAbove);
        assertEquals(2000.0, totalQuadArea(vAbove), 0.01);
        assertEquals(top, vAbove.get(0).color);
        assertEquals(bottom, vAbove.get(1).color);
        assertEquals(bottom, vAbove.get(2).color);
        assertEquals(top, vAbove.get(3).color);

        // Below baseline: still wound screen-CCW
        ColoredMeshState below = ColoredMeshState.areaGradient(null, identity,
                new float[]{10f, 50f}, new float[]{100f, 120f}, 2, 80f, top, bottom, null);
        assertNotNull(below);
        List<Vertex> vBelow = capture(below);
        assertAllQuadsScreenCcw(vBelow);
        assertEquals(1200.0, totalQuadArea(vBelow), 0.01);

        // Crossing baseline at x=20: split cleanly into 2 non-overlapping CCW triangles
        ColoredMeshState crossing = ColoredMeshState.areaGradient(null, identity,
                new float[]{0f, 40f}, new float[]{60f, 100f}, 2, 80f, top, bottom, null);
        assertNotNull(crossing);
        assertEquals(8, crossing.vertexCount());
        List<Vertex> vCross = capture(crossing);
        assertAllQuadsScreenCcw(vCross);
        assertEquals(400.0, totalQuadArea(vCross), 0.01);

        // Reversed X direction: still wound screen-CCW
        ColoredMeshState reversed = ColoredMeshState.areaGradient(null, identity,
                new float[]{50f, 10f}, new float[]{40f, 20f}, 2, 80f, top, bottom, null);
        assertNotNull(reversed);
        List<Vertex> vRev = capture(reversed);
        assertAllQuadsScreenCcw(vRev);
        assertEquals(2000.0, totalQuadArea(vRev), 0.01);
    }

    @Test
    void polygonFillTriangulatesConvexConcaveAndZeroValueRadarPolygons() {
        Matrix3x2f identity = new Matrix3x2f();
        int fill = 0x3838BDF8;

        // Convex pentagon
        float[] px = new float[5];
        float[] py = new float[5];
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI * 0.5d + Math.PI * 2d * i / 5d;
            px[i] = 100f + (float) Math.cos(a) * 60f;
            py[i] = 100f + (float) Math.sin(a) * 60f;
        }
        ColoredMeshState pentagon = ColoredMeshState.polygonFill(null, identity, px, py, 5, fill, null);
        assertNotNull(pentagon);
        List<Vertex> vPent = capture(pentagon);
        assertEquals(12, vPent.size());
        assertAllQuadsScreenCcw(vPent);
        assertEquals(polygonArea(px, py, 5), totalQuadArea(vPent), 0.1);
        for (Vertex v : vPent) {
            assertEquals(fill, v.color);
        }

        // Deeply concave 6-axis radar chart where centroid lies outside the notch
        float[] values = new float[]{1.0f, 0.1f, 1.0f, 0.1f, 0.1f, 0.1f};
        float[] cx = new float[6];
        float[] cy = new float[6];
        for (int i = 0; i < 6; i++) {
            double a = -Math.PI * 0.5d + Math.PI * 2d * i / 6d;
            cx[i] = 100f + (float) Math.cos(a) * 60f * values[i];
            cy[i] = 100f + (float) Math.sin(a) * 60f * values[i];
        }
        ColoredMeshState concave = ColoredMeshState.polygonFill(null, identity, cx, cy, 6, fill, null);
        assertNotNull(concave);
        List<Vertex> vConcave = capture(concave);
        assertEquals(16, vConcave.size());
        assertAllQuadsScreenCcw(vConcave);
        assertEquals(polygonArea(cx, cy, 6), totalQuadArea(vConcave), 0.1);

        // Radar chart with consecutive zero values collapsed at center
        float[] zValues = new float[]{1.0f, 0.0f, 0.0f, 0.0f, 1.0f};
        float[] zx = new float[5];
        float[] zy = new float[5];
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI * 0.5d + Math.PI * 2d * i / 5d;
            zx[i] = 100f + (float) Math.cos(a) * 60f * zValues[i];
            zy[i] = 100f + (float) Math.sin(a) * 60f * zValues[i];
        }
        ColoredMeshState zeroRadar = ColoredMeshState.polygonFill(null, identity, zx, zy, 5, fill, null);
        assertNotNull(zeroRadar);
        List<Vertex> vZero = capture(zeroRadar);
        assertEquals(4, vZero.size());
        assertAllQuadsScreenCcw(vZero);
        assertEquals(polygonArea(zx, zy, 5), totalQuadArea(vZero), 0.1);
    }

    @Test
    void boundsTransformByPoseAndClipToScissor() {
        Matrix3x2f pose = new Matrix3x2f().translate(10f, 20f).scale(2f);
        ScreenRectangle scissor = new ScreenRectangle(50, 60, 100, 100);
        ColoredMeshState mesh = ColoredMeshState.areaGradient(null, pose,
                new float[]{10f, 50f}, new float[]{20f, 30f}, 2, 60f, 0x40FFFFFF, 0x00FFFFFF, scissor);
        assertNotNull(mesh);
        assertSame(scissor, mesh.scissorArea());
        // Raw: [10..50, 20..60] -> pose: [30..110, 60..140] -> intersect [50..150, 60..160] = [50..110, 60..140]
        assertEquals(new ScreenRectangle(50, 60, 60, 80), mesh.bounds());

        // Disjoint scissor -> null bounds
        ColoredMeshState clippedOut = ColoredMeshState.areaGradient(null, new Matrix3x2f(),
                new float[]{10f, 50f}, new float[]{20f, 30f}, 2, 60f, 0x40FFFFFF, 0x00FFFFFF,
                new ScreenRectangle(200, 200, 20, 20));
        assertNotNull(clippedOut);
        assertNull(clippedOut.bounds());

        // Fully transparent -> null mesh
        assertNull(ColoredMeshState.areaGradient(null, new Matrix3x2f(),
                new float[]{10f, 50f}, new float[]{20f, 30f}, 2, 60f, 0x00FFFFFF, 0x00FFFFFF, null));
        assertNull(ColoredMeshState.polygonFill(null, new Matrix3x2f(),
                new float[]{0f, 10f, 0f}, new float[]{0f, 0f, 10f}, 3, 0x00FFFFFF, null));
    }

    private record Vertex(float x, float y, int color) { }

    private static List<Vertex> capture(ColoredMeshState state) {
        List<Vertex> out = new ArrayList<>();
        float[] pending = new float[2];
        VertexConsumer consumer = (VertexConsumer) Proxy.newProxyInstance(
                VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "addVertexWith2DPose" -> {
                        pending[0] = (Float) args[1];
                        pending[1] = (Float) args[2];
                        yield proxy;
                    }
                    case "setColor" -> {
                        out.add(new Vertex(pending[0], pending[1], (Integer) args[0]));
                        yield proxy;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        state.buildVertices(consumer);
        return out;
    }

    private static void assertAllQuadsScreenCcw(List<Vertex> vertices) {
        assertEquals(0, vertices.size() % 4);
        assertTrue(vertices.size() >= 4);
        for (int i = 0; i < vertices.size(); i += 4) {
            Vertex v0 = vertices.get(i);
            Vertex v1 = vertices.get(i + 1);
            Vertex v2 = vertices.get(i + 2);
            Vertex v3 = vertices.get(i + 3);
            double c1 = cross(v0, v1, v2);
            double c2 = cross(v0, v2, v3);
            assertTrue(c1 <= 1e-5, "tri1 not screen-CCW: " + c1);
            assertTrue(c2 <= 1e-5, "tri2 not screen-CCW: " + c2);
            assertTrue(c1 + c2 < -1e-5, "quad has zero or positive area: " + (c1 + c2));
        }
    }

    private static double totalQuadArea(List<Vertex> vertices) {
        double sum = 0.0;
        for (int i = 0; i < vertices.size(); i += 4) {
            Vertex v0 = vertices.get(i);
            Vertex v1 = vertices.get(i + 1);
            Vertex v2 = vertices.get(i + 2);
            Vertex v3 = vertices.get(i + 3);
            sum += (-cross(v0, v1, v2) - cross(v0, v2, v3)) * 0.5;
        }
        return sum;
    }

    private static double polygonArea(float[] xs, float[] ys, int n) {
        double sum = 0.0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            sum += (double) xs[i] * ys[j] - (double) xs[j] * ys[i];
        }
        return Math.abs(sum) * 0.5;
    }

    private static double cross(Vertex a, Vertex b, Vertex c) {
        return (double) (b.x - a.x) * (c.y - a.y) - (double) (b.y - a.y) * (c.x - a.x);
    }
}
