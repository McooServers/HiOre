package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.scene.ToolHubScene;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.OreTokens;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class OreToolCardTest {
    private final AtomicInteger opened = new AtomicInteger();
    private final Rect2f viewport = new Rect2f(0, 0, 640, 360);

    private static final class MutableTool {
        final String id;
        final String name;
        boolean favorite;
        final boolean canOpen;

        MutableTool(String id, String name, boolean favorite, boolean canOpen) {
            this.id = id;
            this.name = name;
            this.favorite = favorite;
            this.canOpen = canOpen;
        }
    }

    private ComponentTree hub(List<MutableTool> data) {
        var model = ToolHubScene.create(() -> data.stream()
                        .map(t -> new ToolHubScene.Tool(t.id, t.name, t.canOpen ? "点击打开" : "已安装",
                                null, t.favorite, t.canOpen ? opened::incrementAndGet : null,
                                () -> t.favorite = !t.favorite))
                        .toList(),
                new ToolHubScene.Labels("Mods", "Search...", "Empty"),
                OreTokens.SOFT, () -> { }, () -> { });
        assertTrue(model.transparentRoot());
        assertEquals(16f / 9f, model.width() / model.height(), 0.001f);
        var tree = model.instantiate(TestFixtures.context()).tree();
        tree.layout(viewport);
        return tree;
    }

    private static void click(ComponentTree tree, float x, float y) {
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, x, y, 0, 0, (char) 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, x, y, 0, 0, (char) 0)));
    }

    private static void collectCards(OreWidget node, List<OreToolCard> out) {
        if (node instanceof OreToolCard card) {
            out.add(card);
        }
        for (OreWidget child : node.children()) {
            collectCards(child, out);
        }
    }

    private static OreTextField findSearch(OreWidget node) {
        if (node instanceof OreTextField field) {
            return field;
        }
        for (OreWidget child : node.children()) {
            OreTextField found = findSearch(child);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static OreIconButton findStar(OreToolCard card) {
        for (OreWidget child : card.children()) {
            if (child instanceof OreIconButton button) {
                return button;
            }
        }
        throw new AssertionError("Missing star button on card " + card.toolId());
    }

    private static void renderAll(OreWidget node, TestRenderContext ctx) {
        node.renderBackground(ctx);
        for (OreWidget child : node.children()) {
            renderAll(child, ctx);
        }
    }

    @Test
    void appDrawerHasNoTabsPinsFirstAlphabeticallyAndReusesCards() {
        List<MutableTool> data = new ArrayList<>(List.of(
                new MutableTool("zeta", "Zeta Mod", false, true),
                new MutableTool("alpha", "Alpha Mod", false, false),
                new MutableTool("gamma", "Gamma Mod", false, true),
                new MutableTool("beta", "Beta Mod", false, true)));
        var tree = hub(data);
        List<OreToolCard> cards = new ArrayList<>();
        collectCards(tree.root(), cards);
        assertEquals(List.of("alpha", "beta", "gamma", "zeta"),
                cards.stream().map(OreToolCard::toolId).toList());

        // Pin the last card ("zeta") -> floats to index 0 and reuses the exact same instance
        OreToolCard zetaBefore = cards.get(3);
        Rect2f star = findStar(zetaBefore).bounds();
        click(tree, star.x() + star.width() * 0.5f, star.y() + star.height() * 0.5f);
        tree.layout(viewport);
        assertEquals(0, opened.get());

        cards.clear();
        collectCards(tree.root(), cards);
        assertEquals(List.of("zeta", "alpha", "beta", "gamma"),
                cards.stream().map(OreToolCard::toolId).toList());
        assertSame(zetaBefore, cards.get(0));
        assertTrue(zetaBefore.isPinned());

        // Clicking card body opens without toggling pin
        Rect2f body = zetaBefore.bounds();
        click(tree, body.x() + body.width() * 0.5f, body.y() + body.height() * 0.5f);
        assertEquals(1, opened.get());
        assertTrue(zetaBefore.isPinned());

        // Real-time search filters cards cleanly
        OreTextField search = findSearch(tree.root());
        assertNotNull(search);
        search.setFocused(true);
        for (char c : "gam".toCharArray()) {
            search.charTyped(c);
        }
        tree.update(0.016f);
        tree.layout(viewport);
        cards.clear();
        collectCards(tree.root(), cards);
        assertEquals(List.of("gamma"), cards.stream().map(OreToolCard::toolId).toList());
    }

    @Test
    void rendersVectorSvgIconsForHubAndCards() {
        List<MutableTool> data = List.of(
                new MutableTool("alpha", "Alpha Mod", false, true),
                new MutableTool("beta", "Beta Mod", true, true));
        var tree = hub(data);
        Set<SvgDocument> svgs = new HashSet<>();
        var render = new TestRenderContext() {
            int svgCalls;

            @Override
            public void submitSvg(SvgDocument svg, Rect2f rect, int tintArgb) {
                svgCalls++;
                svgs.add(svg);
            }
        };
        renderAll(tree.root(), render);
        assertTrue(render.svgCalls >= 5, "Expected SVG calls for logo/close/theme/stars/mod icons");
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_HUB_LOGO)));
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_SEARCH)));
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_STAR)));
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_STAR_FILLED)));
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_CLOSE)));
    }

    @Test
    void setPinnedUpdatesStateWithoutRecreatingCard() {
        var card = new OreToolCard(TestFixtures.context(), "alpha-toolkit",
                new LiteralText("Alpha"), new LiteralText("Detail"), null, false, () -> { }, () -> { },
                OreToolCard.CardStyle.TILE);
        assertEquals("alpha-toolkit", card.toolId());
        assertEquals(OreToolCard.CardStyle.TILE, card.cardStyle());
        assertFalse(card.isPinned());
        var tree = new ComponentTree(card);
        tree.layout(new Rect2f(0, 0, 144, 100));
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
    void steadyLayoutBudgetAndScroll() {
        List<MutableTool> data = IntStream.range(0, 32)
                .mapToObj(i -> new MutableTool("tool" + i, "Tool " + i, i == 31, i % 2 == 0))
                .toList();
        var tree = hub(data);
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.WHEEL, 320, 200, -5, 0, (char) 0)));
        for (int i = 0; i < 1000; i++) {
            tree.layout(viewport);
        }
        long start = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            tree.layout(viewport);
        }
        long mean = (System.nanoTime() - start) / 1000;
        System.out.println("32 tile cards steady layout ns " + mean);
        assertTrue(mean < 200000);
    }
}
