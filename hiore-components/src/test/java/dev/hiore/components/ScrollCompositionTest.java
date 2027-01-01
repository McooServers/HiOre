package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.geom.SceneProjection;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScrollCompositionTest {
    private static class Trace extends TestRenderContext {
        int clip, transform, layer, pushes;
        float translation, correction;
        @Override public boolean supportsLayerComposition() { return true; }
        @Override public float pixelSize() { return 0.5f; }
        @Override public void pushLayer(SceneProjection p, float opacity) {
            assertEquals(1, clip);
            correction = p.targetY() - p.centerY();
            layer++;
            pushes++;
        }
        @Override public void popLayer() { layer--; }
        @Override public void pushClip(Rect2f rect) { clip++; }
        @Override public void popClip() { clip--; }
        @Override public void pushTransform(float x, float y, float scale) {
            translation = y;
            transform++;
        }
        @Override public void popTransform() { transform--; }
        void balanced() {
            assertEquals(0, clip);
            assertEquals(0, transform);
            assertEquals(0, layer);
        }
    }

    @Test
    void bothPassesShareOneLayerWhileHitTestingRetainsTheFraction() {
        var ctx = TestFixtures.context();
        int[] counts = new int[2];
        var content = new OreWidget(ctx) {
            @Override public void renderBackground(IRenderContext render) { counts[0]++; }
            @Override public void renderForeground(IRenderContext render) { counts[1]++; }
        };
        content.style().width(100).height(200);
        var pane = new OreScrollPane(ctx, content, ScrollBarPolicy.ALWAYS);
        var tree = new ComponentTree(pane);
        tree.layout(new Rect2f(0, 0, 100, 80));
        pane.scrollTo(10.375f);
        var trace = new Trace();
        tree.renderBackground(trace);
        assertEquals(0, trace.pushes);
        assertEquals(-10.375f, trace.translation);
        tree.renderForeground(trace);
        pane.setSmoothCompositing(true);
        tree.renderBackground(trace);
        assertEquals(1, trace.pushes);
        assertEquals(-10.5f, trace.translation);
        assertEquals(0.125f, trace.correction);
        assertEquals(10.375f, content.inputOffsetY());
        assertEquals(10.375f, pane.scrollY());
        assertArrayEquals(new int[]{2, 2}, counts);
        tree.renderForeground(trace);
        assertArrayEquals(new int[]{2, 2}, counts);
        trace.balanced();
        pane.scrollTo(10);
        tree.renderBackground(trace);
        tree.renderForeground(trace);
        assertEquals(1, trace.pushes, "No offscreen pass at a whole pixel");
        assertArrayEquals(new int[]{3, 3}, counts);
        trace.balanced();
        assertTrue(tree.failures().isEmpty());
    }

    @Test
    void contentFailureRestoresTransformClipAndLayer() {
        var ctx = TestFixtures.context();
        var bad = new OreWidget(ctx) {
            @Override public void renderForeground(IRenderContext render) { throw new IllegalStateException("fail"); }
        };
        bad.style().width(100).height(200);
        var pane = new OreScrollPane(ctx, bad, ScrollBarPolicy.ALWAYS).setSmoothCompositing(true);
        var tree = new ComponentTree(pane);
        tree.layout(new Rect2f(0, 0, 100, 80));
        pane.scrollTo(3.25f);
        var trace = new Trace();
        tree.renderBackground(trace);
        assertEquals(1, trace.pushes);
        trace.balanced();
        assertFalse(tree.failures().isEmpty());
    }
}
