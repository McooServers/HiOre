package dev.hiore.adapter262;

import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.geom.SceneProjection;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WindowPageProjectionTest {
    @Test
    void unitProjectionMatchesPixelPlaneAfterFitAndOddResizeOnEitherAxis() {
        for (boolean horizontal : new boolean[] { true, false }) {
            for (int sign : new int[] { -1, 1 }) {
                for (float perspective : new float[] { 0, 1, 2 }) {
                    for (float progress : new float[] { 0, 0.15f, 0.5f, 0.85f, 1 }) {
                        check(horizontal, sign, perspective, progress, 1680, 720);
                        check(horizontal, sign, perspective, progress, 1203, 815);
                        check(horizontal, sign, perspective, progress, 800, 1201);
                    }
                }
            }
        }
    }

    private static void check(boolean horizontal, int sign, float perspective, float p, int width, int height) {
        var unit = new SceneProjection();
        float edge = sign * (0.5f - p);
        unit.setPageTurn(new Rect2f(0, 0, 1, 1), !horizontal, edge, sign, p, 45f, perspective);
        var inverse = new Matrix4f();
        SceneCompositor.snapshotWindow(inverse, unit);
        float span = horizontal ? width : height;
        // Reuse the mutable component projection before render. The submitted matrix must stand alone.
        unit.setPageTurn(new Rect2f(0, 0, width, height), !horizontal, edge * span, sign, p, 45f, perspective);
        SceneCompositor.resolveWindow(inverse, width, height);
        for (float x : new float[] { 0, width * 0.2f, width * 0.8f, width }) {
            for (float y : new float[] { 0, height * 0.2f, height * 0.8f, height }) {
                float px = unit.x(x, y), py = unit.y(x, y);
                if (p == 1) {
                    float axis = horizontal ? px : py;
                    assertTrue(sign > 0 ? axis <= 0.001f : axis >= span - 0.001f);
                }
                float u = (px - inverse.m30()) * inverse.m00() + (py - inverse.m31()) * inverse.m10();
                float v = (py - inverse.m31()) * inverse.m11();
                float w = 1 - inverse.m20() * u - inverse.m21() * v;
                assertTrue(w > 0);
                assertEquals(x, inverse.m02() + u / w, 0.002f);
                assertEquals(y, inverse.m12() + v / w, 0.002f);
            }
        }
    }
}
