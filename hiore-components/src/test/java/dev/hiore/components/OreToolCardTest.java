package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.scene.ToolHubScene;
import dev.hiore.core.geom.Rect2f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class OreToolCardTest {
    private final AtomicInteger opened = new AtomicInteger();
    private final AtomicInteger pinned = new AtomicInteger();
    private final Rect2f viewport = new Rect2f(0, 0, 512, 288);

    private ComponentTree hub(int count) {
        var tools = IntStream.range(0, count).mapToObj(i -> new ToolHubScene.Tool("tool" + i,
                "Tool " + i, "Detail", null, false, i == 0 ? null : opened::incrementAndGet,
                pinned::incrementAndGet)).toList();
        var model = ToolHubScene.create(() -> tools, new ToolHubScene.Labels("Mods", "All", "Pinned",
                "Ready", "Empty", "Hint", "Back"), () -> {});
        assertEquals(16f / 9, model.width() / model.height());
        var tree = model.instantiate(TestFixtures.context()).tree();
        tree.layout(viewport);
        return tree;
    }

    private static void click(ComponentTree tree, float x, float y) {
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, x, y, 0, 0, (char) 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, x, y, 0, 0, (char) 0)));
    }

    @Test
    void separateActionsAndScroll() {
        var tree = hub(12);
        click(tree, 230, 120);
        assertEquals(1, pinned.get());
        tree.layout(viewport);
        click(tree, 350, 125);
        assertEquals(1, opened.get());
        click(tree, 475, 120);
        assertEquals(2, pinned.get());
        assertEquals(1, opened.get());
        tree.layout(viewport);
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.WHEEL, 350, 120, -5, 0, (char) 0)));
        click(tree, 350, 224);
        assertEquals(2, opened.get());
    }

    @Test
    void setPinnedUpdatesStateWithoutRecreatingCard() {
        var card = new OreToolCard(TestFixtures.context(), "alpha-toolkit",
                new LiteralText("Alpha"), new LiteralText("Detail"), null, false, () -> {}, () -> {});
        assertEquals("alpha-toolkit", card.toolId());
        assertFalse(card.isPinned());
        var tree = new ComponentTree(card);
        tree.layout(new Rect2f(0, 0, 220, 48));
        var render = new TestRenderContext();
        card.setPinned(true);
        assertTrue(card.isPinned());
        card.renderBackground(render);
        card.setPinned(false);
        assertFalse(card.isPinned());
        card.renderBackground(render);
        assertTrue(render.rectCount() > 0);
    }

    @Test
    void steadyLayoutBudget() {
        var tree = hub(32);
        for (int i = 0; i < 1000; i++) {
            tree.layout(viewport);
        }
        long start = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            tree.layout(viewport);
        }
        long mean = (System.nanoTime() - start) / 1000;
        System.out.println("32 cards steady layout ns " + mean);
        assertTrue(mean < 200000);
    }
}
