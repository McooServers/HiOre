package dev.hiore.components;

import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;

import java.io.PrintWriter;
import java.util.HashMap;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Opt-in development probe. The normal test suite uses the offline fixture. */
public final class VueHostProbe {
    private VueHostProbe() {
    }

    public static void main(String[] args) throws Exception {
        var ctx = TestFixtures.context();
        OreWidget root = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN);
        var tree = new ComponentTree(root);
        var nodes = new HashMap<String, OreToggle>();
        var viewport = new Rect2f(0, 0, 512, 288);
        var client = new ProcessBuilder("node", "src/test/vue/trace.cjs", "--live")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        int stages = 0;
        long start = System.nanoTime();
        try (var in = client.inputReader(); var out = new PrintWriter(client.outputWriter(), true)) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] op = line.split(" ");
                var node = nodes.get(op[1]);
                switch (op[0]) {
                    case "create" -> {
                        var toggle = new OreToggle(ctx);
                        toggle.setOnChanged(value -> out.println("change " + op[1] + " " + value));
                        assertNull(nodes.put(op[1], toggle));
                    }
                    case "set" -> node.setOn(Boolean.parseBoolean(op[2]));
                    case "insert" -> {
                        assertTrue(op[2].equals("0") || nodes.containsKey(op[2]));
                        root.insertBefore(node, nodes.get(op[2]));
                    }
                    case "remove" -> {
                        node.setOnChanged(null);
                        assertTrue(root.removeChild(nodes.remove(op[1])));
                    }
                    case "check" -> {
                        System.out.println("Vue checkpoint " + op[1]);
                        tree.layout(viewport);
                        assertTrue(tree.failures().isEmpty());
                        var last = nodes.get("1000");
                        assertEquals(java.util.List.of("initial", "pinned", "filtered", "empty").get(stages++), op[1]);
                        switch (op[1]) {
                            case "initial" -> {
                                assertEquals(1000, root.children().size());
                                assertSame(last, root.children().getLast());
                                assertFalse(last.isOn());
                                System.out.println("Cold host + Vue + 1000 nodes + layout (ms) "
                                        + (System.nanoTime() - start) / 1_000_000);
                                assertTrue(last.keyPressed(KeyCodes.SPACE, 0));
                                continue;
                            }
                            case "pinned" -> {
                                assertEquals(1000, nodes.size());
                                assertSame(last, root.children().getFirst());
                                assertTrue(last.isOn());
                                assertSame(nodes.get("1"), tree.focused());
                            }
                            case "filtered" -> {
                                assertEquals(1, nodes.size());
                                assertSame(last, tree.focused());
                            }
                            case "empty" -> {
                                assertTrue(nodes.isEmpty());
                                assertTrue(root.children().isEmpty());
                                assertNull(tree.focused());
                            }
                            default -> fail(line);
                        }
                        out.println("continue");
                        if (op[1].equals("empty")) {
                            new VueListProbe(in, out).run();
                            out.println("close");
                            client.getOutputStream().close();
                        }
                    }
                    default -> fail(line);
                }
            }
            assertEquals(4, stages);
            assertTrue(client.waitFor(5, TimeUnit.SECONDS));
            assertEquals(0, client.exitValue());
        } finally {
            client.destroyForcibly();
        }
    }
}
