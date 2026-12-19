package dev.hiore.components;

import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VueTreeTest {
    private final ComponentContext context = TestFixtures.context();
    private final OreWidget root = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN);
    private final ComponentTree tree = new ComponentTree(root);
    private final Rect2f viewport = new Rect2f(0, 0, 512, 288);

    @Test
    void removingAnAncestorDropsPendingInputBeforeRelayout() {
        var group = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN);
        var toggle = new OreToggle(context);
        root.addChild(group);
        group.addChild(toggle);
        tree.layout(viewport);
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 1, 1, 0, 0, (char) 0)));
        assertSame(toggle, tree.focused());
        root.removeChild(group);
        tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 1, 1, 0, 0, (char) 0));
        assertFalse(toggle.isOn());
        assertNull(tree.focused());
        assertTrue(tree.failures().isEmpty());
    }

    @Test
    void keyedListFromVueRuntimeCore() throws IOException {
        var nodes = new HashMap<String, OreToggle>();
        try (var input = getClass().getResourceAsStream("/vue-tree.trace")) {
            assertNotNull(input);
            for (String line : new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                String[] args = line.split(" ");
                var node = nodes.get(args[1]);
                switch (args[0]) {
                    case "create" -> {
                        var toggle = new OreToggle(context);
                        toggle.setOnChanged(value -> fail("programmatic write triggered user action"));
                        assertNull(nodes.put(args[1], toggle));
                    }
                    case "set" -> node.setOn(Boolean.parseBoolean(args[2]));
                    case "insert" -> root.insertBefore(node, nodes.get(args[2]));
                    case "remove" -> assertTrue(root.removeChild(node));
                    case "check" -> {
                        tree.layout(viewport);
                        assertTrue(tree.failures().isEmpty());
                        var a = nodes.get("1");
                        var b = nodes.get("2");
                        var c = nodes.get("3");
                        switch (args[1]) {
                            case "initial" -> {
                                assertEquals(List.of(a, b, c), root.children());
                                assertFalse(c.isOn());
                                assertSame(a, tree.focused());
                            }
                            case "pinned" -> {
                                assertEquals(List.of(c, a, b), root.children());
                                assertTrue(c.isOn());
                                assertSame(a, tree.focused());
                                assertTrue(c.bounds().y() < a.bounds().y());
                            }
                            case "filtered" -> {
                                assertEquals(List.of(c), root.children());
                                assertSame(c, tree.focused());
                            }
                            case "empty" -> {
                                assertTrue(root.children().isEmpty());
                                assertNull(tree.focused());
                            }
                            default -> fail(line);
                        }
                    }
                    default -> fail(line);
                }
            }
        }
        assertEquals(3, nodes.size());
        assertTrue(root.layoutNode().children().isEmpty());
    }

    @Test
    void movesPreserveOrderAndRejectInvalidEditsBeforeDetaching() {
        var a = new OreToggle(context);
        var b = new OreToggle(context);
        var c = new OreToggle(context);
        root.addChild(a).addChild(b).addChild(c);
        tree.layout(viewport);
        long stamp = root.layoutNode().structureStamp();
        root.insertBefore(a, b).insertBefore(b, b).insertBefore(c, null).addChild(a);
        assertEquals(stamp, root.layoutNode().structureStamp());
        assertFalse(root.layoutNode().isDirty());
        root.insertBefore(a, c);
        assertEquals(List.of(b, a, c), root.children());
        root.insertBefore(b, null);
        assertEquals(List.of(a, c, b), root.children());
        assertEquals(List.of(a.layoutNode(), c.layoutNode(), b.layoutNode()), root.layoutNode().children());
        OreWidget other = new OreLayoutGroup(context, LayoutStyle.Direction.ROW);
        assertThrows(IllegalArgumentException.class, () -> other.insertBefore(a, b));
        assertThrows(IllegalArgumentException.class, () -> a.insertBefore(root, null));
        assertSame(root, a.parent());
        assertSame(root.layoutNode(), a.layoutNode().parent());
        other.insertBefore(a, null);
        assertEquals(List.of(c, b), root.children());
        assertSame(other, a.parent());
        assertSame(other.layoutNode(), a.layoutNode().parent());
        assertNull(a.overlayManager());
    }
}
