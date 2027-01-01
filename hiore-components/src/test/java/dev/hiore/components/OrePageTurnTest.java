package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.anim.Easings;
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
        int count, depth, clips, clipCalls, windows;
        boolean axisX;
        @Override public boolean supportsLayerComposition() { return true; }
        @Override public void pushLayer(SceneProjection projection, float opacity) {
            assertEquals(1, opacity);
            depth++;
            pos[count++] = axisX ? projection.y(180, 12) : projection.x(12, 120);
        }
        @Override public void pushWindowPage(SceneProjection projection) {
            assertEquals(0.5f, projection.centerX());
            assertEquals(0.5f, projection.centerY());
            windows++;
            depth++;
            pos[count++] = axisX ? projection.y(0.5f, 0.1f) : projection.x(0.1f, 0.5f);
        }
        @Override public void popLayer() { depth--; }
        @Override public void pushClip(Rect2f clip) { clips++; clipCalls++; }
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
                assertEquals(1, trace.clipCalls);
                assertEquals(0, trace.windows);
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
    void windowIsIndependentOfFitResizeAndAncestorClipAndReversesAtTheSameSample() {
        for (var axis : PageTransition.Axis.values()) {
            for (var direction : OrePageTurn.Direction.values()) {
                var ctx = TestFixtures.context();
                var samples = new AtomicInteger();
                var pages = new OrePageTurn(ctx, new PageTransition(axis, 35, 1.5f, Motion.PAGE_TURN))
                        .setViewportMode(OrePageTurn.ViewportMode.WINDOW)
                        .setEasing(time -> {
                            samples.incrementAndGet();
                            return Easings.EASE_IN_OUT_CUBIC.apply(time);
                        });
                var a = new OreSurface(ctx, SurfaceVariant.WELL);
                var b = new OreSurface(ctx, SurfaceVariant.PANEL);
                pages.show(a, direction);
                var tree = new ComponentTree(pages);
                tree.layout(VIEW);
                pages.show(b, direction);
                tree.layout(VIEW);
                assertEquals(0, pages.progress());
                tree.update(0.075f);
                var trace = new Layers();
                trace.axisX = axis == PageTransition.Axis.X;
                trace.pushClip(VIEW);
                tree.renderBackground(trace);
                assertEquals(2, trace.windows);
                assertEquals(1, trace.clipCalls);
                assertEquals(1, trace.clips);
                trace.popClip();
                assertEquals(0, trace.depth);
                assertEquals(0.0625f, pages.progress(), 0.000001f);
                assertTrue(direction == OrePageTurn.Direction.FORWARD ? trace.pos[1] > 1 : trace.pos[1] < 0);
                assertTrue(pages.reverse());
                assertEquals(0.9375f, pages.progress(), 0.000001f);
                tree.layout(new Rect2f(135, 60, 540, 200));
                var reversed = new Layers();
                reversed.axisX = trace.axisX;
                tree.renderBackground(reversed);
                assertArrayEquals(trace.pos, reversed.pos);
                assertEquals(1, samples.get());
                assertTrue(pages.reverse());
                tree.update(0.075f);
                assertEquals(0.5f, pages.progress(), 0.000001f);
                tree.update(0.15f);
                assertFalse(pages.turning());
                assertSame(b, pages.current());
                assertTrue(tree.failures().isEmpty());
            }
        }
    }

    @Test
    void rapidRequestsKeepVisibleFacesAndOnlyAttachLatestDestination() {
        var ctx = TestFixtures.context();
        ctx.setTheme(ctx.theme().derive().override(Motion.PAGE_TURN, 320).build());
        var pages = new OrePageTurn(ctx, new PageTransition(PageTransition.Axis.Y, 22, 2, Motion.PAGE_TURN))
                .setViewportMode(OrePageTurn.ViewportMode.WINDOW).setEasing(Easings.EASE_IN_OUT_QUINT);
        var a = new OreSurface(ctx, SurfaceVariant.PANEL);
        var b = new OreSurface(ctx, SurfaceVariant.WELL);
        var c = new OreSurface(ctx, SurfaceVariant.PANEL);
        var forward = OrePageTurn.Direction.FORWARD;
        var tree = new ComponentTree(pages.show(a, forward));
        tree.layout(VIEW);
        pages.show(b, forward);
        tree.layout(VIEW);
        tree.update(0.08f);
        assertEquals(0.015625f, pages.progress());
        var before = new Layers();
        tree.renderBackground(before);
        pages.show(c, forward).show(c, forward);
        assertSame(c, pages.current());
        assertNull(a.parent());
        assertNull(b.parent());
        assertEquals(0, pages.progress());
        tree.layout(VIEW);
        var after = new Layers();
        tree.renderBackground(after);
        assertArrayEquals(before.pos, after.pos);
        assertTrue(pages.reverse());
        assertSame(b, pages.current());
        assertEquals(0.015625f, pages.progress());
        assertTrue(pages.reverse());
        assertSame(c, pages.current());
        tree.update(0.40f);
        assertEquals(0.5f, pages.progress(), 0.000001f);
        tree.update(0.17f);
        assertFalse(pages.turning());
        assertFalse(pages.reverse());
        assertSame(c, pages.current());
        pages.show(a, forward).show(b, forward);
        tree.update(0.32f);
        assertSame(b, pages.current());
        assertFalse(pages.turning());
        assertTrue(tree.failures().isEmpty());
    }

    @Test
    void failedFaceDoesNotLeakWindowStateOrPreventReducedMotionFromReleasingAllPages() {
        var ctx = TestFixtures.context();
        var broken = new OreWidget(ctx) {
            @Override public void renderForeground(dev.hiore.components.platform.IRenderContext render) {
                throw new IllegalStateException("test");
            }
        };
        var pages = new OrePageTurn(ctx).setViewportMode(OrePageTurn.ViewportMode.WINDOW)
                .setEasing(t -> Float.NaN);
        var next = new OreSurface(ctx, SurfaceVariant.PANEL);
        var last = new OreSurface(ctx, SurfaceVariant.WELL);
        var forward = OrePageTurn.Direction.FORWARD;
        var tree = new ComponentTree(pages.show(broken, forward));
        tree.layout(VIEW);
        pages.show(next, forward);
        tree.layout(VIEW);
        tree.update(0.05f);
        assertEquals(0.25f, pages.progress());
        var trace = new Layers();
        tree.renderBackground(trace);
        assertTrue(broken.isQuarantined());
        assertEquals(2, trace.count);
        assertEquals(0, trace.depth);
        assertEquals(0, trace.clips);
        pages.show(last, forward);
        ctx.setTheme(ctx.theme().derive().reducedMotion(true).build());
        tree.update(0);
        assertFalse(pages.turning());
        assertFalse(pages.reverse());
        assertSame(last, pages.current());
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
