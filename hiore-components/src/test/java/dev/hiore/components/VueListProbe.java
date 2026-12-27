package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Live Vue test through native list focus and input routing. */
final class VueListProbe {
    private final BufferedReader in;
    private final PrintWriter out;
    private final HashMap<Integer, OreBox> active = new HashMap<>();
    private final List<Integer> originalKeys = IntStream.range(0, 1000).boxed().toList();
    private List<Integer> keys = originalKeys;
    private List<Integer> window = List.of();
    private final OreVirtualList<Integer> list;
    private final ComponentTree tree;
    private int epoch;

    VueListProbe(BufferedReader in, PrintWriter out) {
        this.in = in;
        this.out = out;
        list = new OreVirtualList<>(TestFixtures.context(), RowHeightPolicy.ESTIMATED, 20,
                keys, (ctx, id) -> {
                    if (id == 2) throw new IllegalStateException("fault slot");
                    var row = new OreBox(ctx);
                    row.style().direction(LayoutStyle.Direction.ROW).height(20);
                    for (int col = 0; col < 2; col++) {
                        var cell = new OreToggle(ctx);
                        cell.style().width(60).height(20);
                        row.addChild(cell);
                    }
                    active.put(id, row);
                    return row;
                });
        list.style().height(120).minHeight(120);
        var pane = new OreScrollPane(TestFixtures.context(), list, ScrollBarPolicy.ALWAYS);
        tree = new ComponentTree(pane);
    }

    private OreToggle cell(int id, int column) {
        return (OreToggle) active.get(id).children().get(column);
    }

    private void unbind(OreBox row) {
        for (var child : row.children()) ((OreToggle) child).setOnChanged(null);
    }

    private void replace(List<Integer> next) throws IOException {
        active.values().forEach(this::unbind);
        active.clear();
        keys = next;
        list.setItems(keys);
        list.setScroll(0);
        sync();
    }

    private void sync() throws IOException {
        int first = list.firstVisibleIndex();
        int end = first + list.instantiatedRows();
        window = keys.subList(first, end).stream().filter(active::containsKey).toList();
        active.entrySet().removeIf(entry -> {
            boolean removed = !window.contains(entry.getKey());
            if (removed) unbind(entry.getValue());
            return removed;
        });
        int token = ++epoch;
        StringBuilder request = new StringBuilder("window");
        for (int id : window) {
            request.append(' ').append(id);
            for (int col = 0; col < 2; col++) {
                String prefix = "input " + token + " " + id + " " + col + " ";
                cell(id, col).setOnChanged(on -> out.println(prefix + (on ? 1 : 0)));
            }
        }
        out.println(request);
        receive();
    }

    private void receive() throws IOException {
        String[] reply = in.readLine().split(" ");
        assertEquals(epoch, Integer.parseInt(reply[0]));
        assertEquals(active.size() * 2 + 1, reply.length);
        int index = 1;
        for (int id : window) {
            assertEquals(id, Integer.parseInt(reply[index++]));
            int bits = Integer.parseInt(reply[index++]);
            assertTrue(bits >= 0 && bits < 4);
            cell(id, 0).setOn((bits & 1) != 0);
            cell(id, 1).setOn((bits & 2) != 0);
        }
    }

    void run() throws IOException {
        tree.layout(new Rect2f(0, 0, 180, 80));
        sync();
        assertEquals(1, tree.failures().size());
        assertFalse(active.containsKey(2));
        var original = cell(1, 0);
        tree.clearFocus();
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 5, 5, 0, 0, 0)));
        assertSame(cell(0, 0), tree.focused());
        tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 80, 5, 0, 0, 0));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.TAB, 0, 0)));
        assertSame(cell(0, 1), tree.focused());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.TAB, 0, 0)));
        assertSame(original, tree.focused());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.SPACE, 0, 0)));
        receive();
        assertTrue(original.isOn());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 5, 25, 0, 0, 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.WHEEL, 5, 25, -1, 0, 0)));
        for (int i = 0; i < 60; i++) {
            tree.update(0.02f);
        }
        sync();
        assertSame(original, tree.focused());
        assertFalse(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 5, 5, 0, 0, 0)));
        active.get(0).style().height(30);
        list.syncFrames();
        assertEquals(30, list.scroll());
        assertEquals(0, original.bounds().y());
        list.setScroll(14000);
        sync();
        assertNull(tree.focused());
        assertFalse(original.isFocused());
        list.setScroll(0);
        sync();
        out.println("input 1 1 0 0");
        assertEquals("stale", in.readLine());
        assertNotSame(original, cell(1, 0));
        assertTrue(cell(1, 0).isOn());
        assertFalse(cell(1, 0).isFocused());
        assertEquals(1, tree.failures().size());
        var pane = (OreScrollPane) tree.root();
        pane.scrollBy(20);
        assertEquals(20, pane.scrollY());
        list.setScroll(20);
        sync();
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 80, 25, 0, 0, 0)));
        assertSame(cell(3, 1), tree.focused());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 80, 25, 0, 0, 0)));
        receive();
        assertTrue(cell(3, 1).isOn());
        assertFalse(cell(3, 0).isOn());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 5, 25, 0, 0, 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 5, 25, 0, 0, 0)));
        receive();
        assertTrue(cell(3, 0).isOn());
        assertTrue(cell(3, 1).isOn());
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.SPACE, 0, 0)));
        receive();
        assertFalse(cell(3, 0).isOn());
        assertTrue(cell(3, 1).isOn());
        int stale = epoch;
        replace(List.of(3, 0, 1, 2));
        assertNull(tree.focused());
        assertTrue(cell(3, 1).isOn());
        assertFalse(cell(0, 1).isOn());
        assertTrue(cell(1, 0).isOn());
        out.println("input " + stale + " 3 1 0");
        assertEquals("stale", in.readLine());
        replace(List.of(1, 0));
        assertFalse(active.containsKey(3));
        replace(originalKeys);
        assertTrue(cell(3, 1).isOn());
        assertFalse(cell(1, 1).isOn());
        assertTrue(cell(1, 0).isOn());
        replace(List.of());
        assertTrue(active.isEmpty());
        System.out.println("Vue virtual windows passed: keyed pairs, reorder, filter, nested scroll");
    }
}
