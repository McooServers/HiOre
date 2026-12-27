package dev.hiore.components;

import dev.hiore.core.anim.ScrollPhysics;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScrollPhysicsComponentsTest {

    private static ComponentContext reducedMotionContext() {
        ComponentContext base = TestFixtures.context();
        OreTheme reduced = OreTokens.DARK.derive().reducedMotion(true).build();
        return new ComponentContext(reduced, base.textSource(), base.textMeasurer(),
                base.clipboard(), base.sound(), base.keybind(),
                base.time(), base.gameObjectRenderer());
    }

    private static OreScrollPane createScrollPane(ComponentContext ctx, float height, float contentHeight) {
        OreSurface content = new OreSurface(ctx, SurfaceVariant.CARD);
        content.style().width(200f).height(contentHeight);
        OreScrollPane pane = new OreScrollPane(ctx, content, ScrollBarPolicy.ALWAYS);
        pane.style().width(200f).height(height);
        ComponentTree tree = new ComponentTree(pane);
        tree.layout(new Rect2f(0f, 0f, 200f, height));
        return pane;
    }

    private static OreVirtualList<String> createVirtualList(ComponentContext ctx, float height, int count) {
        List<String> items = IntStream.range(0, count).mapToObj(i -> "Row " + i).toList();
        OreVirtualList<String> list = new OreVirtualList<>(ctx, RowHeightPolicy.FIXED, 20f, items,
                (rowCtx, value) -> new OreLabel(rowCtx, new LiteralText(value),
                        TypeRole.CAPTION, LabelOverflow.CLIP, 180));
        list.style().width(200f).height(height);
        ComponentTree tree = new ComponentTree(list);
        tree.layout(new Rect2f(0f, 0f, 200f, height));
        return list;
    }

    private static OreTabs createTabs(ComponentContext ctx, OreTabs.TabPlacement placement, float extent) {
        List<OreTabs.Tab> tabs = IntStream.range(0, 6)
                .mapToObj(i -> OreTabs.Tab.of(new LiteralText("Tab " + i)))
                .toList();
        OreTabs strip = new OreTabs(ctx, placement, tabs);
        strip.setSizing(OreTabs.TabSizing.FIXED);
        if (placement.vertical()) {
            strip.setMetrics(OreTabs.TabMetrics.fixed(100, 40));
            strip.style().width(100f).height(extent);
            new ComponentTree(strip).layout(new Rect2f(0f, 0f, 100f, extent));
        } else {
            strip.setMetrics(OreTabs.TabMetrics.fixed(90, 24));
            strip.style().width(extent).height(24f);
            new ComponentTree(strip).layout(new Rect2f(0f, 0f, extent, 24f));
        }
        return strip;
    }

    private static Rect2f findThumbRect(OreWidget widget, ColorRole role) {
        int targetArgb = widget.context.theme().color(role);
        List<Rect2f> hits = new ArrayList<>();
        TestRenderContext ctx = new TestRenderContext() {
            @Override
            public void submitPixelRect(Rect2f rect, int argb) {
                if (argb == targetArgb && Math.abs(rect.width() - SizeToken.SCROLLBAR_W.value()) < 0.01f) {
                    hits.add(new Rect2f(rect.x(), rect.y(), rect.width(), rect.height()));
                }
            }
        };
        widget.renderBackground(ctx);
        assertFalse(hits.isEmpty(), "expected scrollbar thumb rect for " + role);
        return hits.get(hits.size() - 1);
    }

    @Test
    void scrollPaneMomentumAccelerationReversalAndSettle() {
        OreScrollPane pane = createScrollPane(TestFixtures.context(), 100f, 500f);
        assertTrue(pane.wheel(-1));
        assertEquals(0f, pane.scrollY(), 0.001f);

        pane.update(0.016f);
        float afterOneFrame = pane.scrollY();
        assertTrue(afterOneFrame > 0f && afterOneFrame < 48f);

        for (int i = 0; i < 120; i++) {
            pane.update(0.016f);
        }
        assertEquals(48f, pane.scrollY(), 0.05f);

        // Consecutive rapid wheel ticks glide further than two single notches
        pane.scrollTo(0f);
        pane.wheel(-1);
        pane.wheel(-1);
        for (int i = 0; i < 120; i++) {
            pane.update(0.016f);
        }
        assertTrue(pane.scrollY() > 96f, "rapid same-direction wheel should accelerate: " + pane.scrollY());

        // Reverse wheel immediately brakes & reverses
        pane.scrollTo(200f);
        pane.wheel(-2);
        pane.update(0.016f);
        float forward = pane.scrollY();
        assertTrue(forward > 200f);
        pane.wheel(1);
        pane.update(0.016f);
        assertTrue(pane.scrollY() < forward, "reverse wheel should interrupt forward momentum");
    }

    @Test
    void scrollPaneOverscrollCompressesThumbAndReboundsWithoutRenderMutation() {
        OreScrollPane pane = createScrollPane(TestFixtures.context(), 100f, 300f);
        float maxScroll = 200f;
        float limit = ScrollPhysics.defaultOverscrollLimit(100f);
        Rect2f normalThumb = findThumbRect(pane, ColorRole.SCROLL_THUMB_HOVER);

        // Top overscroll
        for (int i = 0; i < 8; i++) {
            pane.wheel(1);
            pane.update(0.016f);
        }
        float topStretch = pane.scrollY();
        assertTrue(topStretch < 0f && topStretch >= -limit);
        Rect2f topThumb = findThumbRect(pane, ColorRole.SCROLL_THUMB_HOVER);
        assertTrue(topThumb.height() < normalThumb.height(), "top overscroll must compress thumb");
        assertEquals(pane.bounds().y() + 1f, topThumb.y(), 0.05f, "top thumb must stay pinned to track top");
        // Verify renderBackground does not mutate scroll state
        assertEquals(topStretch, pane.scrollY(), 0.0001f);
        pane.renderForeground(new TestRenderContext());
        assertEquals(topStretch, pane.scrollY(), 0.0001f);

        // SyncFrames during active overscroll must not snap back early
        pane.syncFrames();
        assertEquals(topStretch, pane.scrollY(), 0.0001f);

        for (int i = 0; i < 120; i++) {
            pane.update(0.016f);
        }
        assertEquals(0f, pane.scrollY(), 0.01f);

        // Bottom overscroll
        pane.scrollTo(maxScroll);
        for (int i = 0; i < 8; i++) {
            pane.wheel(-1);
            pane.update(0.016f);
        }
        float bottomStretch = pane.scrollY();
        assertTrue(bottomStretch > maxScroll && bottomStretch <= maxScroll + limit);
        Rect2f bottomThumb = findThumbRect(pane, ColorRole.SCROLL_THUMB_HOVER);
        assertTrue(bottomThumb.height() < normalThumb.height(), "bottom overscroll must compress thumb");
        assertEquals(pane.bounds().bottom() - 1f, bottomThumb.bottom(), 0.05f,
                "bottom thumb must stay pinned to track bottom");

        for (int i = 0; i < 120; i++) {
            pane.update(0.016f);
        }
        assertEquals(maxScroll, pane.scrollY(), 0.01f);
    }

    @Test
    void scrollPaneReducedMotionScrollToAndThumbDragClearMomentum() {
        OreScrollPane reduced = createScrollPane(reducedMotionContext(), 100f, 300f);
        assertFalse(reduced.wheel(5));
        assertEquals(0f, reduced.scrollY(), 0.01f);
        assertTrue(reduced.wheel(-1));
        assertEquals(48f, reduced.scrollY(), 0.01f);
        assertTrue(reduced.wheel(5));
        assertEquals(0f, reduced.scrollY(), 0.01f);

        OreScrollPane pane = createScrollPane(TestFixtures.context(), 100f, 300f);
        pane.wheel(-2);
        pane.update(0.016f);
        pane.scrollTo(50f);
        pane.update(0.05f);
        assertEquals(50f, pane.scrollY(), 0.001f);

        // Dragging scrollbar cancels active overscroll and momentum
        pane.wheel(5);
        pane.update(0.016f);
        assertTrue(pane.scrollY() < 0f || pane.scrollY() != 50f);
        float trackX = pane.bounds().right() - SizeToken.SCROLLBAR_W.value() * 0.5f;
        assertTrue(pane.pointerDown(trackX, pane.bounds().y() + 50f));
        float dragged = pane.scrollY();
        assertTrue(dragged >= 0f && dragged <= 200f);
        assertTrue(pane.pointerUp(trackX, pane.bounds().y() + 50f));
        pane.update(0.05f);
        assertEquals(dragged, pane.scrollY(), 0.001f);
    }

    @Test
    void virtualListMomentumOverscrollThumbCompressionAndGuards() {
        OreVirtualList<String> list = createVirtualList(TestFixtures.context(), 100f, 20);
        float maxScroll = 300f;
        Rect2f normalThumb = findThumbRect(list, ColorRole.SCROLL_THUMB);

        assertTrue(list.wheel(-1));
        list.update(0.016f);
        float moving = list.scroll();
        assertTrue(moving > 0f && moving < 20f);
        for (int i = 0; i < 120; i++) {
            list.update(0.016f);
        }
        assertEquals(20f, list.scroll(), 0.05f);

        // Top overscroll + thumb compression + rebound
        list.setScroll(0f);
        for (int i = 0; i < 6; i++) {
            list.wheel(1);
            list.update(0.016f);
        }
        assertTrue(list.scroll() < 0f);
        Rect2f topThumb = findThumbRect(list, ColorRole.SCROLL_THUMB);
        assertTrue(topThumb.height() < normalThumb.height());
        for (int i = 0; i < 120; i++) {
            list.update(0.016f);
        }
        assertEquals(0f, list.scroll(), 0.01f);

        // Bottom overscroll + rebound
        list.setScroll(maxScroll);
        for (int i = 0; i < 6; i++) {
            list.wheel(-1);
            list.update(0.016f);
        }
        assertTrue(list.scroll() > maxScroll);
        Rect2f bottomThumb = findThumbRect(list, ColorRole.SCROLL_THUMB);
        assertTrue(bottomThumb.height() < normalThumb.height());
        for (int i = 0; i < 120; i++) {
            list.update(0.016f);
        }
        assertEquals(maxScroll, list.scroll(), 0.01f);

        // setScroll and thumb drag clear momentum
        list.wheel(3);
        list.update(0.016f);
        list.setScroll(40f);
        list.update(0.05f);
        assertEquals(40f, list.scroll(), 0.001f);

        list.wheel(-3);
        list.update(0.016f);
        float trackX = list.bounds().right() - SizeToken.SCROLLBAR_W.value() * 0.5f;
        assertTrue(list.pointerDown(trackX, list.bounds().y() + 50f));
        float dragged = list.scroll();
        assertTrue(list.pointerUp(trackX, list.bounds().y() + 50f));
        list.update(0.05f);
        assertEquals(dragged, list.scroll(), 0.001f);

        // Reduced motion snaps immediately without overscroll
        OreVirtualList<String> reduced = createVirtualList(reducedMotionContext(), 100f, 20);
        assertFalse(reduced.wheel(10));
        assertEquals(0f, reduced.scroll(), 0.01f);
        assertTrue(reduced.wheel(-1));
        assertEquals(20f, reduced.scroll(), 0.01f);
        assertTrue(reduced.wheel(10));
        assertEquals(0f, reduced.scroll(), 0.01f);
    }

    @Test
    void tabsHorizontalAndVerticalMomentumOverscrollAndClip() {
        for (OreTabs.TabPlacement placement : List.of(OreTabs.TabPlacement.TOP, OreTabs.TabPlacement.LEFT)) {
            float extent = placement.vertical() ? 120f : 220f;
            OreTabs strip = createTabs(TestFixtures.context(), placement, extent);

            // Start overscroll + clip during negative offset + no render mutation
            for (int i = 0; i < 4; i++) {
                assertTrue(strip.wheel(1));
                strip.update(0.016f);
            }
            float negOffset = strip.scrollOffset();
            assertTrue(negOffset < 0f, "expected negative overscroll for " + placement);
            int[] clipCalls = {0};
            TestRenderContext ctx = new TestRenderContext() {
                @Override
                public void pushClip(Rect2f rect) {
                    clipCalls[0]++;
                }
            };
            strip.renderBackground(ctx);
            strip.renderForeground(ctx);
            assertEquals(2, clipCalls[0], "negative overscroll must clip both background and foreground");
            assertEquals(negOffset, strip.scrollOffset(), 0.0001f);

            for (int i = 0; i < 120; i++) {
                strip.update(0.016f);
            }
            assertEquals(0f, strip.scrollOffset(), 0.01f);

            // Forward momentum & reversal
            assertTrue(strip.wheel(-1));
            strip.update(0.016f);
            float mid = strip.scrollOffset();
            assertTrue(mid > 0f && mid < 24f);
            assertTrue(strip.wheel(1));
            strip.update(0.016f);
            assertTrue(strip.scrollOffset() < mid);

            // End overscroll & rebound
            float maxScroll = placement.vertical() ? (6 * 40f - extent) : (6 * 90f - extent);
            for (int i = 0; i < 40; i++) {
                strip.wheel(-1);
                strip.update(0.016f);
            }
            assertTrue(strip.scrollOffset() > maxScroll,
                    "expected end overscroll for " + placement + ": " + strip.scrollOffset() + " vs " + maxScroll);
            for (int i = 0; i < 120; i++) {
                strip.update(0.016f);
            }
            assertEquals(maxScroll, strip.scrollOffset(), 0.01f);

            // Reduced motion snaps immediately with zero overscroll
            OreTabs reduced = createTabs(reducedMotionContext(), placement, extent);
            assertFalse(reduced.wheel(10));
            assertEquals(0f, reduced.scrollOffset(), 0.01f);
            assertTrue(reduced.wheel(-1));
            assertEquals(24f, reduced.scrollOffset(), 0.01f);
            assertTrue(reduced.wheel(10));
            assertEquals(0f, reduced.scrollOffset(), 0.01f);
        }
    }

    @Test
    void steadyScrollDoesNotTriggerSyncFrames() {
        ComponentContext ctx = TestFixtures.context();
        int[] syncCalls = {0};
        OreWidget content = new OreWidget(ctx) {
            @Override
            public void syncFrames() {
                syncCalls[0]++;
                super.syncFrames();
            }
        };
        content.style().width(200f).height(500f);
        OreScrollPane pane = new OreScrollPane(ctx, content, ScrollBarPolicy.ALWAYS);
        pane.style().width(200f).height(100f);
        ComponentTree tree = new ComponentTree(pane);
        Rect2f viewport = new Rect2f(0f, 0f, 200f, 100f);
        tree.layout(viewport);
        int afterInitialLayout = syncCalls[0];
        assertTrue(afterInitialLayout >= 1);

        assertTrue(pane.wheel(-2));
        for (int i = 0; i < 10; i++) {
            tree.update(0.016f);
            tree.layout(viewport);
        }
        assertTrue(pane.scrollY() > 0f);
        assertEquals(afterInitialLayout, syncCalls[0],
                "steady scroll frames must not re-run syncFrames or content measurement");
    }

    @Test
    void virtualListUsesSubpixelTransformWithPairedPopDuringGlide() {
        OreVirtualList<String> list = createVirtualList(TestFixtures.context(), 100f, 20);
        assertTrue(list.wheel(-1));
        list.update(0.004f);
        float scroll = list.scroll();
        float expectedFrac = scroll - (float) Math.floor(scroll);
        assertTrue(expectedFrac > 0.01f && expectedFrac < 0.99f,
                "expected fractional scroll during early glide: " + scroll);

        int[] pushes = {0};
        int[] pops = {0};
        float[] capturedDy = {0f};
        TestRenderContext ctx = new TestRenderContext() {
            @Override
            public void pushTransform(float translateX, float translateY, float scale) {
                pushes[0]++;
                capturedDy[0] = translateY;
            }

            @Override
            public void popTransform() {
                pops[0]++;
            }
        };
        list.renderBackground(ctx);
        list.renderForeground(ctx);
        assertEquals(2, pushes[0], "background and foreground must apply subpixel transform");
        assertEquals(2, pops[0], "every pushTransform must have a paired popTransform");
        assertEquals(-expectedFrac, capturedDy[0], 0.001f);
    }
}
