package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.geom.SceneProjection;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.Motion;
import dev.hiore.theme.PageTransition;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class OrePageTurnTest {
    private static final Rect2f VIEW = new Rect2f(0, 0, 360, 240);

    private static class Layers extends TestRenderContext {
        final float[] pos = new float[2];
        int count, depth, clips;
        boolean axisX;
        @Override public boolean supportsLayerComposition() { return true; }
        @Override public void pushLayer(SceneProjection projection, float opacity) {
            assertEquals(1, opacity);
            depth++;
            pos[count++] = axisX ? projection.y(180, 12) : projection.x(12, 120);
        }
        @Override public void popLayer() { depth--; }
        @Override public void pushClip(Rect2f clip) { clips++; }
        @Override public void popClip() { clips--; }
    }

    @Test
    void bothAxesReverseInPlaceAndReleaseTheDepartedPage() {
        for (var axis : PageTransition.Axis.values()) {
            for (var direction : OrePageTurn.Direction.values()) {
                var ctx = TestFixtures.context();
                var pages = new OrePageTurn(ctx, new PageTransition(axis, 24, 2, Motion.SLOW));
                var a = new OreSurface(ctx, SurfaceVariant.WELL);
                var b = new OreSurface(ctx, SurfaceVariant.PANEL);
                pages.show(a, direction);
                var tree = new ComponentTree(pages);
                tree.layout(VIEW);
                pages.show(b, direction);
                tree.layout(VIEW);
                tree.update(0.064f);
                var trace = new Layers();
                trace.axisX = axis == PageTransition.Axis.X;
                tree.renderBackground(trace);
                assertEquals(2, trace.count);
                assertEquals(0, trace.depth);
                assertEquals(0, trace.clips);
                float p = pages.progress();
                assertTrue(p > 0 && p < 1);
                pages.show(a, direction);
                assertEquals(1 - p, pages.progress(), 0.0001f);
                assertSame(a, pages.current());
                assertNull(b.parent());
                var reversed = new Layers();
                reversed.axisX = trace.axisX;
                tree.renderBackground(reversed);
                assertArrayEquals(trace.pos, reversed.pos);
                assertTrue(pages.reverse());
                tree.update(1);
                assertFalse(pages.turning());
                assertFalse(pages.reverse());
                assertSame(b, pages.current());
                assertNull(a.parent());
                assertNull(a.overlayManager());
                assertEquals(1, pages.children().size());
                assertTrue(tree.failures().isEmpty());
            }
        }
    }

    @Test
    void detachedPageCannotCaptureInputOrKeepFocusAndReducedMotionSnaps() {
        var ctx = TestFixtures.context();
        var counter = new AtomicInteger();
        var button = new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.MD,
                TestFixtures.text("old"), counter::incrementAndGet);
        button.style().width(120);
        var pages = new OrePageTurn(ctx).show(button, OrePageTurn.Direction.FORWARD);
        var tree = new ComponentTree(pages);
        tree.layout(VIEW);
        float x = button.bounds().x() + 2, y = button.bounds().y() + 2;
        assertSame(button, pages.hitTest(x, y));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, x, y, 0, 0, 0)));
        assertSame(button, tree.focused());
        var next = new OreSurface(ctx, SurfaceVariant.PANEL);
        pages.show(next, OrePageTurn.Direction.FORWARD);
        assertNull(tree.focused());
        tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, x, y, 0, 0, 0));
        tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.TAB, 0, 0));
        tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.ENTER, 0, 0));
        assertEquals(0, counter.get());
        ctx.setTheme(ctx.theme().derive().reducedMotion(true).build());
        tree.update(0);
        assertFalse(pages.turning());
        pages.show(button, OrePageTurn.Direction.BACKWARD);
        assertFalse(pages.turning());
        assertEquals(1, pages.progress());
        assertThrows(IllegalArgumentException.class, () -> new PageTransition(PageTransition.Axis.X, 90, 0, Motion.BASE));
        assertThrows(IllegalArgumentException.class, () -> new PageTransition(PageTransition.Axis.Y, 20, -1, Motion.BASE));
    }

    @Test
    void steadyPageReusesCleanLayoutAndStaysWithinOneNodeBudget() {
        var ctx = TestFixtures.context();
        var pages = new OrePageTurn(ctx).show(new OreSurface(ctx, SurfaceVariant.PANEL), OrePageTurn.Direction.FORWARD);
        var tree = new ComponentTree(pages);
        var trace = new TestRenderContext();
        tree.layout(VIEW);
        for (int i = 0; i < 2000; i++) tree.update(0.016f);
        long start = System.nanoTime();
        for (int i = 0; i < 10000; i++) {
            tree.update(0.016f);
            tree.layout(VIEW);
            tree.renderBackground(trace);
            tree.renderForeground(trace);
        }
        double average = (System.nanoTime() - start) / 10000.0;
        System.out.println("page.steady.ns=" + average);
        assertTrue(average < 200000);
        assertFalse(pages.layoutNode().isDirty());
        assertTrue(tree.failures().isEmpty());
    }
}
