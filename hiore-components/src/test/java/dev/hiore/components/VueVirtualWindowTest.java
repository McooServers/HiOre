package dev.hiore.components;

import dev.hiore.core.geom.Rect2f;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.platform.IInputEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

class VueVirtualWindowTest {
    @Test
    void compoundRowsNavigateAcrossWindowsAndCancelStalePress() {
        var toggles = new OreToggle[10][2];
        var list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.FIXED, 20,
                java.util.stream.IntStream.range(0, toggles.length).boxed().toList(), (ctx, id) -> {
                    var row = new OreBox(ctx);
                    row.style().direction(dev.hiore.layout.LayoutStyle.Direction.ROW);
                    for (int col = 0; col < 2; col++) {
                        var toggle = new OreToggle(ctx);
                        toggle.style().width(60).height(20);
                        toggles[id][col] = toggle;
                        row.addChild(toggle);
                    }
                    return row;
                });
        var tree = new ComponentTree(list);
        tree.layout(VIEW);
        assertEquals(toggles[0][0], tree.focused());
        key(tree, KeyCodes.RIGHT, 0);
        assertEquals(toggles[0][1], tree.focused());
        for (int i = 1; i < toggles.length; i++) {
            key(tree, KeyCodes.DOWN, 0);
            assertEquals(toggles[i][1], tree.focused());
        }
        assertEquals(120, list.scroll());
        for (int i = 8; i >= 6; i--) key(tree, KeyCodes.UP, 0);
        key(tree, KeyCodes.TAB, 1);
        assertEquals(toggles[6][0], tree.focused());
        key(tree, KeyCodes.TAB, 1);
        assertEquals(toggles[5][1], tree.focused());
        assertEquals(100, list.scroll());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 80, 25, 0, 0, 0)));
        assertEquals(toggles[6][1], tree.focused());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 80, 25, 0, 0, 0)));
        assertTrue(toggles[6][1].isOn());
        assertFalse(toggles[6][0].isOn());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 10, 25, 0, 0, 0)));
        list.wheel(-1);
        assertFalse(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 10, 5, 0, 0, 0)));
        assertFalse(toggles[6][0].isOn());
        tree.layout(new Rect2f(0, 0, 180, 20));
        list.setScroll(0);
        tree.clearFocus();
        key(tree, KeyCodes.TAB, 0);
        key(tree, KeyCodes.RIGHT, 0);
        key(tree, KeyCodes.DOWN, 0);
        assertEquals(toggles[1][1], tree.focused());
        key(tree, KeyCodes.TAB, 0);
        assertEquals(toggles[2][0], tree.focused());
        assertTrue(tree.failures().isEmpty());
    }

    private static void key(ComponentTree tree, int code, int modifiers) {
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, code, modifiers, 0)));
    }

    @Test
    void draggingAcrossRowsKeepsOriginalSliderUntilWheelCancelsCapture() {
        var rows = new java.util.ArrayList<OreSlider>();
        var list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.FIXED, 20,
                List.of(0, 1, 2, 3, 4, 5), (ctx, id) -> {
                    var slider = new OreSlider(ctx, SliderMode.CONTINUOUS);
                    rows.add(slider);
                    return slider;
                });
        var tree = new ComponentTree(list);
        tree.layout(VIEW);
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 10, 25, 0, 0, 0)));
        assertEquals(rows.get(1), tree.focused());
        float initial = rows.get(1).value();
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_MOVE, 90, 45, 0, 0, 0)));
        float dragged = rows.get(1).value();
        assertTrue(dragged > initial);
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.WHEEL, 90, 45, -1, 0, 0)));
        assertFalse(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_MOVE, 140, 5, 0, 0, 0)));
        assertFalse(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 140, 5, 0, 0, 0)));
        assertEquals(dragged, rows.get(1).value());
    }

    @Test
    void nestedColumnMeasuresAndPublishesChildFrames() {
        var rows = new java.util.ArrayList<OreBox>();
        var list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.ESTIMATED, 20,
                List.of(0, 1, 2, 3), (ctx, id) -> {
                    var row = new OreBox(ctx);
                    row.style().direction(dev.hiore.layout.LayoutStyle.Direction.COLUMN).height(Float.NaN);
                    for (int height : List.of(12, 18)) {
                        var child = new OreBox(ctx);
                        child.style().height(height);
                        row.addChild(child);
                    }
                    rows.add(row);
                    return row;
                });
        list.layoutNode().frame().set(0, 0, 180, 80);
        list.syncFrames();
        assertEquals(30, rows.get(0).bounds().height());
        assertEquals(42, rows.get(1).children().getLast().bounds().y());
        rows.get(0).children().getFirst().style().height(22);
        list.syncFrames();
        assertEquals(52, rows.get(1).children().getLast().bounds().y());
    }

    @Test
    void keyboardSkipsBrokenAndBufferedRowsAndFocusExpiresOnReplacement() {
        var rows = new java.util.HashMap<Integer, OreToggle>();
        var list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.FIXED, 20,
                List.of(0, 1, 2, 3, 4, 5, 6), (ctx, id) -> {
                    if (id == 1) throw new IllegalStateException("bad row");
                    var toggle = new OreToggle(ctx);
                    rows.put(id, toggle);
                    return toggle;
                });
        var tree = new ComponentTree(list);
        tree.layout(VIEW);
        var first = rows.get(0);
        assertEquals(first, tree.focused());
        tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.DOWN, 0, 0));
        assertEquals(rows.get(2), tree.focused());
        list.setScroll(50);
        assertEquals(rows.get(2), tree.focused());
        list.setScroll(60);
        assertNull(tree.focused());
        tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.TAB, 1, 0));
        assertEquals(rows.get(6), tree.focused());
        list.setItems(List.of(0));
        assertNull(tree.focused());
    }
    @Test
    void measuredRowsPreservePartialScrollAndFillViewport() {
        var rows = new java.util.HashMap<Integer, OreBox>();
        var list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.ESTIMATED, 20,
                java.util.stream.IntStream.range(0, 100).boxed().toList(), (ctx, id) -> {
                    var row = new OreBox(ctx);
                    row.style().height(10);
                    rows.put(id, row);
                    return row;
                });
        list.layoutNode().frame().set(0, 0, 180, 80);
        list.syncFrames();
        assertEquals(10, rows.get(0).bounds().height());
        assertEquals(70, rows.get(7).bounds().y());
        list.setScroll(35);
        rows.get(2).style().height(30);
        list.syncFrames();
        assertEquals(55, list.scroll());
        assertEquals(-5, rows.get(3).bounds().y());
        list.setMeasuredHeight(0, 25);
        assertEquals(70, list.scroll());
        list.setScroll(list.contentHeight());
        assertEquals(80, rows.get(99).bounds().bottom());
    }

    @Test
    void scrollingCancelsPressEvenWhenRowRemainsCached() {
        var list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.FIXED, 20,
                List.of(0, 1, 2, 3, 4, 5), (ctx, id) -> new OreToggle(ctx));
        list.layoutNode().frame().set(0, 0, 180, 80);
        list.syncFrames();
        assertTrue(list.pointerDown(5, 25));
        list.wheel(-1);
        assertFalse(list.pointerUp(5, 5));
    }
    private static final Rect2f VIEW = new Rect2f(0, 0, 180, 80);

    @Test
    void virtualListKeepsOnlyVisibleRowsAndRebindsAfterScroll() {
        var values = java.util.stream.IntStream.range(0, 1000).boxed().toList();
        var created = new AtomicInteger();
        var list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.FIXED, 20,
                values, (context, value) -> {
                    created.incrementAndGet();
                    return new OreLabel(context, new LiteralText("Row " + value),
                            dev.hiore.theme.TypeRole.CAPTION, LabelOverflow.CLIP, 150);
                });
        list.layoutNode().frame().set(0, 0, 180, 80);
        var tree = new ComponentTree(list);
        tree.layout(VIEW);
        int initial = list.instantiatedRows();
        assertTrue(initial < values.size());
        assertEquals(0, list.firstVisibleIndex());

        list.setScroll(20 * 700);
        assertTrue(list.firstVisibleIndex() > 600);
        assertTrue(list.instantiatedRows() <= initial + 2);
        assertTrue(created.get() < values.size() / 5);

        list.setScroll(0);
        assertEquals(0, list.firstVisibleIndex());
        assertTrue(list.instantiatedRows() <= initial + 2);
    }

    @Test
    void failedVirtualRowRetainsSlotAndDoesNotBreakSiblingRows() {
        var values = List.of(0, 1, 2, 3, 4, 5, 6, 7);
        var list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.FIXED, 20,
                values, (context, value) -> {
                    if (value == 2) {
                        throw new IllegalStateException("synthetic row failure");
                    }
                    return new OreLabel(context, new LiteralText("Row " + value),
                            dev.hiore.theme.TypeRole.CAPTION, LabelOverflow.CLIP, 150);
                });
        var tree = new ComponentTree(list);
        tree.layout(VIEW);
        assertFalse(list.isQuarantined());
        assertEquals(1, tree.failures().size());
        list.setScroll(0);
        assertEquals(1, tree.failures().size());
        list.setItems(List.of(0, 1, 2));
        tree.layout(VIEW);
        assertEquals(1, tree.failures().size());
    }
}
