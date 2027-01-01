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
    private final Rect2f viewport = new Rect2f(0, 0, 744, 465);
    private final Rect2f ultrawideViewport = new Rect2f(0, 0, 980, 465);

    private static final class MutableTool {
        final String id;
        String name;
        String detail;
        boolean favorite;
        boolean canOpen;

        MutableTool(String id, String name, String detail, boolean favorite, boolean canOpen) {
            this.id = id;
            this.name = name;
            this.detail = detail;
            this.favorite = favorite;
            this.canOpen = canOpen;
        }
    }

    private ComponentTree hub(List<MutableTool> data) {
        return hub(data, ToolHubScene.LayoutMode.STANDARD, viewport, 16f / 10f);
    }

    private ComponentTree hub(List<MutableTool> data, ToolHubScene.LayoutMode mode,
                              Rect2f area, float expectedAspect) {
        var model = ToolHubScene.create(() -> data.stream()
                        .map(t -> new ToolHubScene.Tool(t.id, t.name, t.detail,
                                null, t.favorite, t.canOpen ? opened::incrementAndGet : null,
                                () -> t.favorite = !t.favorite))
                        .toList(),
                new ToolHubScene.Labels("Mods", "Search...", "Empty"),
                OreTokens.SOFT, () -> { }, () -> { }, mode);
        assertTrue(model.transparentRoot());
        assertEquals(expectedAspect, model.width() / model.height(), 0.001f);
        var tree = model.instantiate(TestFixtures.context()).tree();
        tree.layout(area);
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

    private static void collectHeaders(OreWidget node, List<String> out) {
        if (node instanceof OreLabel label && !(node.parent() instanceof OreToolCard)
                && label.lines().size() == 1) {
            String text = label.lines().get(0);
            if (text.length() == 1 || text.equals("已收藏")) {
                out.add(text);
            }
        }
        for (OreWidget child : node.children()) {
            collectHeaders(child, out);
        }
    }

    private static boolean hasDivider(OreWidget node) {
        if (node instanceof OreDivider) {
            return true;
        }
        for (OreWidget child : node.children()) {
            if (hasDivider(child)) {
                return true;
            }
        }
        return false;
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
    void groupsByInitialHidesEmptyLettersSeparatesPinnedWithDividerAndReusesCards() {
        List<MutableTool> data = new ArrayList<>(List.of(
                new MutableTool("zeta", "Zeta Mod", "Zeta desc", false, true),
                new MutableTool("alpha", "Alpha Mod", "Alpha desc", false, false),
                new MutableTool("jixu", "极序", "Jixu desc", false, true),
                new MutableTool("jishi", "即时设计", "Jishi desc", false, false)));
        var tree = hub(data);

        // No favorites yet -> no divider, only A, J, Z letter headers (empty letters hidden!)
        assertFalse(hasDivider(tree.root()));
        List<String> headers = new ArrayList<>();
        collectHeaders(tree.root(), headers);
        assertEquals(List.of("A", "J", "Z"), headers);

        List<OreToolCard> cards = new ArrayList<>();
        collectCards(tree.root(), cards);
        assertEquals(List.of("alpha", "jishi", "jixu", "zeta"),
                cards.stream().map(OreToolCard::toolId).toList());

        // Pin "zeta" in group Z (fits directly on 720x450) -> moves into "已收藏" section
        // separated by OreDivider, reusing the exact same OreToolCard instance.
        OreToolCard zetaBefore = cards.get(3);
        Rect2f star = findStar(zetaBefore).bounds();
        click(tree, star.x() + star.width() * 0.5f, star.y() + star.height() * 0.5f);
        tree.layout(viewport);
        assertEquals(0, opened.get());

        assertTrue(hasDivider(tree.root()));
        headers.clear();
        collectHeaders(tree.root(), headers);
        assertEquals(List.of("已收藏", "A", "J"), headers);

        cards.clear();
        collectCards(tree.root(), cards);
        assertEquals(List.of("zeta", "alpha", "jishi", "jixu"),
                cards.stream().map(OreToolCard::toolId).toList());
        assertSame(zetaBefore, cards.get(0));
        assertTrue(zetaBefore.isPinned());

        // Clicking card body opens without toggling pin
        Rect2f body = zetaBefore.bounds();
        click(tree, body.x() + body.width() * 0.5f, body.y() + body.height() * 0.5f);
        assertEquals(1, opened.get());
        assertTrue(zetaBefore.isPinned());

        // Real-time search matches description as well as name/id
        OreTextField search = findSearch(tree.root());
        assertNotNull(search);
        search.setFocused(true);
        for (char c : "jixu".toCharArray()) {
            search.charTyped(c);
        }
        tree.update(0.016f);
        tree.layout(viewport);
        cards.clear();
        collectCards(tree.root(), cards);
        assertEquals(List.of("jixu"), cards.stream().map(OreToolCard::toolId).toList());
        assertFalse(zetaBefore.keyPressed(KeyCodes.ENTER, 0));
        assertEquals(1, opened.get());
    }

    @Test
    void removedCardCannotLaunchOrChangeFavoritesAfterRefresh() {
        var entry = new MutableTool("gone", "Missing detail", null, false, true);
        List<MutableTool> data = new ArrayList<>(List.of(entry));
        var tree = hub(data);
        List<OreToolCard> cards = new ArrayList<>();
        collectCards(tree.root(), cards);
        OreToolCard tile = cards.getFirst();
        OreIconButton star = findStar(tile);
        data.clear();
        assertTrue(star.keyPressed(KeyCodes.SPACE, 0));
        assertTrue(entry.favorite);
        cards.clear();
        collectCards(tree.root(), cards);
        assertTrue(cards.isEmpty());
        assertFalse(tile.keyPressed(KeyCodes.ENTER, 0));
        star.keyPressed(KeyCodes.SPACE, 0);
        assertTrue(entry.favorite);
        assertEquals(0, opened.get());
    }

    @Test
    void pinRefreshesContentAndRevokesThePreviousLauncherWithoutReplacingTheTile() {
        MutableTool entry = new MutableTool("alpha", "Alpha", "Old", false, true);
        var tree = hub(List.of(entry));
        List<OreToolCard> cards = new ArrayList<>();
        collectCards(tree.root(), cards);
        OreToolCard tile = cards.getFirst();
        OreIconButton star = findStar(tile);
        entry.name = "Beta";
        entry.detail = "New";
        entry.canOpen = false;
        assertTrue(star.keyPressed(KeyCodes.SPACE, 0));
        tree.layout(viewport);
        cards.clear();
        collectCards(tree.root(), cards);
        assertSame(tile, cards.getFirst());
        assertSame(star, findStar(tile));
        assertTrue(tile.isPinned());
        assertEquals(List.of("Beta", "New"), tile.children().stream().filter(OreLabel.class::isInstance)
                .map(child -> ((OreLabel) child).lines().getFirst()).toList());
        assertFalse(tile.keyPressed(KeyCodes.ENTER, 0));
        assertEquals(0, opened.get());
        entry.canOpen = true;
        assertTrue(star.keyPressed(KeyCodes.SPACE, 0));
        assertTrue(tile.keyPressed(KeyCodes.ENTER, 0));
        assertEquals(1, opened.get());
    }

    @Test
    void rendersArrowOnlyOnClickableCardsAndSvgIconsEverywhere() {
        List<MutableTool> data = List.of(
                new MutableTool("alpha", "Alpha Mod", "Read only", false, false),
                new MutableTool("beta", "Beta Mod", "Launchable", true, true));
        var tree = hub(data);
        Set<SvgDocument> svgs = new HashSet<>();
        SvgDocument starFilledSvg = IconRegistry.getSvg(OreToolCard.SVG_STAR_FILLED);
        SvgDocument arrowSvg = IconRegistry.getSvg(OreToolCard.SVG_ARROW_UP_RIGHT);
        var render = new TestRenderContext() {
            int svgCalls;

            @Override
            public void submitSvg(SvgDocument svg, Rect2f rect, int tintArgb) {
                svgCalls++;
                svgs.add(svg);
            }
        };
        renderAll(tree.root(), render);
        assertTrue(render.svgCalls >= 6);
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_HUB_LOGO)));
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_SEARCH)));
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_STAR)));
        assertTrue(svgs.contains(starFilledSvg));
        assertTrue(svgs.contains(arrowSvg));
        assertTrue(svgs.contains(IconRegistry.getSvg(OreToolCard.SVG_CLOSE)));

        List<OreToolCard> cards = new ArrayList<>();
        collectCards(tree.root(), cards);
        OreToolCard betaCard = cards.stream().filter(c -> c.toolId().equals("beta")).findFirst().orElseThrow();
        Rect2f[] starRect = new Rect2f[1];
        Rect2f[] arrowRect = new Rect2f[1];
        renderAll(betaCard, new TestRenderContext() {
            @Override
            public void submitSvg(SvgDocument svg, Rect2f rect, int tintArgb) {
                if (svg == starFilledSvg) {
                    starRect[0] = new Rect2f(rect.x(), rect.y(), rect.width(), rect.height());
                } else if (svg == arrowSvg) {
                    arrowRect[0] = new Rect2f(rect.x(), rect.y(), rect.width(), rect.height());
                }
            }
        });
        assertNotNull(starRect[0]);
        assertNotNull(arrowRect[0]);
        float starCenterX = starRect[0].x() + starRect[0].width() * 0.5f;
        float arrowCenterX = arrowRect[0].x() + arrowRect[0].width() * 0.5f;
        assertEquals(starCenterX, arrowCenterX, 0.01f);

        // Non-clickable card must NOT submit launch arrow SVG or carry "可点击打开"/"仅展示" text
        var readOnlyCard = new OreToolCard(TestFixtures.context(), "ro",
                new LiteralText("Read Only"), new LiteralText("Desc"), null, false, null, () -> { },
                OreToolCard.CardStyle.TILE);
        readOnlyCard.layoutNode().frame().set(0, 0, 228, 62);
        readOnlyCard.syncFrames();
        for (OreWidget child : readOnlyCard.children()) {
            if (child instanceof OreLabel label && !label.lines().isEmpty()) {
                assertFalse(label.lines().get(0).contains("可点击打开"));
                assertFalse(label.lines().get(0).contains("仅展示"));
            }
        }
        Set<SvgDocument> roSvgs = new HashSet<>();
        readOnlyCard.renderBackground(new TestRenderContext() {
            @Override
            public void submitSvg(SvgDocument svg, Rect2f rect, int tintArgb) {
                roSvgs.add(svg);
            }
        });
        assertFalse(roSvgs.contains(IconRegistry.getSvg(OreToolCard.SVG_ARROW_UP_RIGHT)));
    }

    @Test
    void steadyLayoutBudgetAndScroll() {
        List<MutableTool> data = IntStream.range(0, 32)
                .mapToObj(i -> new MutableTool("tool" + i, ((char) ('A' + (i % 10))) + " Tool " + i,
                        "Mod description " + i, i == 31, i % 2 == 0))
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
        System.out.println("32 horizontal cards steady layout ns " + mean);
        assertTrue(mean < 200000);
    }

    @Test
    void standardModePlacesThreeCardsPerRowAndWrapsFourth() {
        List<MutableTool> data = List.of(
                new MutableTool("a1", "Alpha 1", "d1", false, true),
                new MutableTool("a2", "Alpha 2", "d2", false, false),
                new MutableTool("a3", "Alpha 3", "d3", false, true),
                new MutableTool("a4", "Alpha 4", "d4", false, false));
        var tree = hub(data);
        List<OreToolCard> cards = new ArrayList<>();
        collectCards(tree.root(), cards);
        assertEquals(4, cards.size());
        float firstY = cards.get(0).bounds().y();
        assertEquals(firstY, cards.get(1).bounds().y(), 0.01f);
        assertEquals(firstY, cards.get(2).bounds().y(), 0.01f);
        assertTrue(cards.get(3).bounds().y() > firstY);
    }

    @Test
    void ultrawideModePlacesFourCardsPerRow() {
        List<MutableTool> data = List.of(
                new MutableTool("a1", "Alpha 1", "d1", false, true),
                new MutableTool("a2", "Alpha 2", "d2", false, false),
                new MutableTool("a3", "Alpha 3", "d3", false, true),
                new MutableTool("a4", "Alpha 4", "d4", false, false));
        var tree = hub(data, ToolHubScene.LayoutMode.ULTRAWIDE, ultrawideViewport, 980f / 465f);
        List<OreToolCard> cards = new ArrayList<>();
        collectCards(tree.root(), cards);
        assertEquals(4, cards.size());
        float firstY = cards.get(0).bounds().y();
        for (OreToolCard card : cards) {
            assertEquals(firstY, card.bounds().y(), 0.01f);
        }
    }

    @Test
    void longDescriptionWrapsToTwoLinesWithEllipsis() {
        String longDesc = "HiOre Phase 65 automated mod catalog description that definitely spans "
                + "more than two full lines inside the wide horizontal tile card viewport";
        var card = new OreToolCard(TestFixtures.context(), "long",
                new LiteralText("Long Description Mod"), new LiteralText(longDesc), null,
                false, null, () -> { }, OreToolCard.CardStyle.TILE);
        OreLabel detail = card.children().stream()
                .filter(OreLabel.class::isInstance)
                .map(OreLabel.class::cast)
                .skip(1)
                .findFirst()
                .orElseThrow();
        assertEquals(2, detail.lines().size());
        assertTrue(detail.lines().get(1).endsWith("…"));
    }

    @Test
    void prefersCustomRegisteredSvgThenTextureIconBeforeFallbackGlyph() {
        IconKey customKey = IconKey.of("testmod:svg/custom_logo");
        IconRegistry.registerSvg(customKey,
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<circle cx='12' cy='12' r='10' fill='#38BDF8'/></svg>");
        SvgDocument customSvg = IconRegistry.getSvg(customKey);

        List<ToolHubScene.Tool> tools = List.of(
                new ToolHubScene.Tool("svgmod", "Svg Mod", "Has SVG", customKey, "svgmod:icon.png",
                        false, () -> { }, () -> { }),
                new ToolHubScene.Tool("pngmod", "Png Mod", "Has PNG", null, "pngmod:icon.png",
                        false, () -> { }, () -> { }),
                new ToolHubScene.Tool("ro_png", "RO Png", "Read-only PNG", null, "ro_png:icon.png",
                        false, null, () -> { })
        );
        var model = ToolHubScene.create(() -> tools,
                new ToolHubScene.Labels("Mods", "Search...", "Empty"),
                OreTokens.DARK, () -> { }, () -> { }, ToolHubScene.LayoutMode.STANDARD);
        var tree = model.instantiate(TestFixtures.context()).tree();
        tree.layout(viewport);

        List<OreToolCard> cards = new ArrayList<>();
        collectCards(tree.root(), cards);
        OreToolCard svgCard = cards.stream().filter(c -> c.toolId().equals("svgmod")).findFirst().orElseThrow();
        OreToolCard pngCard = cards.stream().filter(c -> c.toolId().equals("pngmod")).findFirst().orElseThrow();
        OreToolCard roPngCard = cards.stream().filter(c -> c.toolId().equals("ro_png")).findFirst().orElseThrow();

        // 1. Registered custom SVG wins over textureIconId
        List<SvgDocument> svgCardSvgs = new ArrayList<>();
        List<String> svgCardTextures = new ArrayList<>();
        svgCard.renderBackground(new TestRenderContext() {
            @Override
            public void submitSvg(SvgDocument svg, Rect2f rect, int tintArgb) {
                svgCardSvgs.add(svg);
            }

            @Override
            public void submitTexture(String textureId, Rect2f rect, int tintArgb) {
                svgCardTextures.add(textureId);
            }
        });
        assertTrue(svgCardSvgs.contains(customSvg));
        assertTrue(svgCardTextures.isEmpty());

        // 2. Texture icon renders when custom IconKey is absent (full white on launchable, dimmed on read-only)
        List<String> pngTextures = new ArrayList<>();
        List<Integer> pngTints = new ArrayList<>();
        pngCard.renderBackground(new TestRenderContext() {
            @Override
            public void submitTexture(String textureId, Rect2f rect, int tintArgb) {
                pngTextures.add(textureId);
                pngTints.add(tintArgb);
            }
        });
        assertEquals(List.of("pngmod:icon.png"), pngTextures);
        assertEquals(List.of(0xFFFFFFFF), pngTints);

        List<String> roTextures = new ArrayList<>();
        List<Integer> roTints = new ArrayList<>();
        roPngCard.renderBackground(new TestRenderContext() {
            @Override
            public void submitTexture(String textureId, Rect2f rect, int tintArgb) {
                roTextures.add(textureId);
                roTints.add(tintArgb);
            }
        });
        assertEquals(List.of("ro_png:icon.png"), roTextures);
        assertEquals(List.of(0xA0FFFFFF), roTints);
    }
}
