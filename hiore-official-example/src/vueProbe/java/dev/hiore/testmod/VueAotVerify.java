package dev.hiore.testmod;

import dev.hiore.api.FitPolicy;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreChoiceBox;
import dev.hiore.components.OreDropdown;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreTabs;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreToolCard;
import dev.hiore.components.OreVirtualList;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IClipboard;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IKeybindBridge;
import dev.hiore.components.platform.ISoundPlayer;
import dev.hiore.components.platform.ITextMeasurer;
import dev.hiore.components.platform.ITextSource;
import dev.hiore.components.platform.ITimeSource;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.testmod.generated.AllControlsAotScene;
import dev.hiore.testmod.generated.ModHubAotScene;
import dev.hiore.testmod.generated.PresetAotScene;
import dev.hiore.theme.Border;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Verifies AOT-generated PresetAotScene and ModHubAotScene on a pure Java classpath with zero GraalJS and zero MC. */
public final class VueAotVerify {
    private static final int WARMUP = 20;
    private static final int RUNS = 100;
    private static final List<OreTheme> THEMES = List.of(OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT);
    private static final List<String> THEME_NAMES = List.of("ore", "modern", "soft");
    private static final List<Rect2f> VIEWPORTS = List.of(
            new Rect2f(0f, 0f, 720f, 450f),
            new Rect2f(0f, 0f, 480f, 300f));
    private static final List<String> VIEWPORT_NAMES = List.of("720x450", "480x300");

    private VueAotVerify() {
    }

    public static void main(String[] args) {
        assertNoGraalJs();
        verifyBehavior();
        verifyDiagnostics();
        reportBenchmarks();
        verifyHubBehavior();
        verifyHubRefresh();
        verifyIdleGridSync();
        verifyHubDiagnostics();
        reportHubBenchmarks();
        verifyAllControls();
    }

    private static void assertNoGraalJs() {
        try {
            Class.forName("org.graalvm.polyglot.Context");
            throw new AssertionError("GraalJS must not be present on the AOT pure-Java classpath");
        } catch (ClassNotFoundException expected) {
            // Expected: pure Java runtime with 0 JS dependencies.
        }
    }

    private static void verifyBehavior() {
        PresetAotScene aot = new PresetAotScene();
        if (aot.theme() != OreTokens.DARK) {
            throw new AssertionError("Expected OreTokens.DARK theme");
        }
        ComponentContext ctx = offlineContext(aot.theme());
        var instance = aot.scene().instantiate(ctx);
        ComponentTree tree = instance.tree();
        Rect2f viewport = new Rect2f(0f, 0f, 720f, 450f);
        tree.layout(viewport);
        tree.update(0.016f);
        aot.sync(tree);

        OreTextField input = (OreTextField) aot.control("name");
        OreToggle toggle = (OreToggle) aot.control("enabled");
        OreButton save = aot.button(true);
        OreButton reset = aot.button(false);

        // Initial disabled state & Tab order skips save
        tree.clearFocus();
        if (save.isEnabled() || save.isFocusable() || save.keyPressed(KeyCodes.SPACE, 0)) {
            throw new AssertionError("Initial save button must be disabled");
        }
        for (OreWidget expected : List.of(input, toggle, reset)) {
            tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0f, 0f, KeyCodes.TAB, 0, 0));
            if (tree.focused() != expected) {
                throw new AssertionError("Unexpected Tab focus: " + tree.focused() + " expected " + expected);
            }
        }

        // Whitespace keeps save disabled
        input.setText("   ");
        tree.update(0.016f);
        aot.sync(tree);
        if (save.isEnabled()) {
            throw new AssertionError("Whitespace-only name must keep save disabled");
        }

        // Valid input enables save & updates preview
        input.setText("星河 Alpha");
        tree.update(0.016f);
        aot.sync(tree);
        if (!save.isEnabled() || !hasRawText(aot, "预览 星河 Alpha · 已启用")) {
            throw new AssertionError("Valid name did not enable save or update preview: " + aot.rawTexts().values());
        }

        // Toggle updates preview
        toggle.keyPressed(KeyCodes.SPACE, 0);
        tree.update(0.016f);
        aot.sync(tree);
        if (toggle.isOn() || !hasRawText(aot, "预览 星河 Alpha · 已停用")) {
            throw new AssertionError("Toggle did not update preview");
        }

        // Save updates bottom label (preserving double space from JS string literal)
        if (!save.keyPressed(KeyCodes.SPACE, 0)) {
            throw new AssertionError("Enabled save rejected Space");
        }
        tree.update(0.016f);
        aot.sync(tree);
        if (!hasRawText(aot, "已保存  星河 Alpha · 已停用")) {
            throw new AssertionError("Save did not update status label: " + aot.rawTexts().values());
        }

        // Long text clips & keeps caret visible
        String longName = "长文本裁剪与滚动跟随测试-HiOreTextField-0123456789ABCDEF";
        input.setText(longName);
        tree.update(0.016f);
        aot.sync(tree);
        if (input.scrollOffset() <= 0f
                || input.caretVisibleX() < -0.5f
                || input.caretVisibleX() > input.contentWidth() - Border.HAIRLINE.value() + 0.5f) {
            throw new AssertionError("Long text scroll/caret failed: scroll=" + input.scrollOffset()
                    + " caret=" + input.caretVisibleX());
        }

        // Reset restores initial state
        reset.keyPressed(KeyCodes.SPACE, 0);
        tree.update(0.016f);
        aot.sync(tree);
        if (!input.text().isEmpty() || !toggle.isOn() || save.isEnabled() || !hasRawText(aot, "尚未保存")) {
            throw new AssertionError("Reset did not restore initial state");
        }
        if (!tree.failures().isEmpty()) {
            throw new AssertionError("Widget failures: " + tree.failures());
        }
    }

    private static void verifyDiagnostics() {
        for (int t = 0; t < THEMES.size(); t++) {
            for (int v = 0; v < VIEWPORTS.size(); v++) {
                String scene = THEME_NAMES.get(t) + "@" + VIEWPORT_NAMES.get(v);
                PresetAotScene aot = new PresetAotScene();
                ComponentContext ctx = offlineContext(THEMES.get(t));
                var instance = aot.scene().instantiate(ctx);
                ComponentTree tree = instance.tree();
                tree.layout(VIEWPORTS.get(v));
                tree.update(0.016f);
                aot.sync(tree);
                Map<OreWidget, VueLayoutInspector.SourceRef> refs = new IdentityHashMap<>();
                for (var entry : aot.sourceLocations().entrySet()) {
                    var m = entry.getValue();
                    refs.put(entry.getKey(), new VueLayoutInspector.SourceRef(
                            m.file(), m.line(), m.column(), m.tag(), m.id(), m.path()));
                }
                List<VueLayoutInspector.Issue> issues = VueLayoutInspector.inspect(
                        tree, ctx, refs, aot.rawTexts(), aot.roles(), scene, true);
                int errors = VueLayoutInspector.countSeverity(issues, "error");
                int warnings = VueLayoutInspector.countSeverity(issues, "warning");
                if (errors > 0 || warnings > 0) {
                    throw new AssertionError("Unexpected diagnostics in " + scene + ": " + issues);
                }
            }
        }
    }

    private static void reportBenchmarks() {
        long[] mountSamples = new long[RUNS];
        long[] cycleSamples = new long[RUNS];
        Rect2f viewport = new Rect2f(0f, 0f, 720f, 450f);

        for (int i = -WARMUP; i < RUNS; i++) {
            long t0 = System.nanoTime();
            PresetAotScene aot = new PresetAotScene();
            ComponentContext ctx = offlineContext(aot.theme());
            ComponentTree tree = aot.scene().instantiate(ctx).tree();
            tree.layout(viewport);
            tree.update(0.016f);
            aot.sync(tree);
            long t1 = System.nanoTime();
            if (i >= 0) mountSamples[i] = t1 - t0;
        }

        PresetAotScene aot = new PresetAotScene();
        ComponentContext ctx = offlineContext(aot.theme());
        ComponentTree tree = aot.scene().instantiate(ctx).tree();
        tree.layout(viewport);
        tree.update(0.016f);
        aot.sync(tree);
        OreTextField input = (OreTextField) aot.control("name");
        OreToggle toggle = (OreToggle) aot.control("enabled");
        OreButton save = aot.button(true);
        OreButton reset = aot.button(false);

        for (int i = -WARMUP; i < RUNS; i++) {
            long t0 = System.nanoTime();
            input.setText("星河 Alpha");
            aot.sync(tree);
            toggle.keyPressed(KeyCodes.SPACE, 0);
            save.keyPressed(KeyCodes.SPACE, 0);
            reset.keyPressed(KeyCodes.SPACE, 0);
            tree.layout(viewport);
            long t1 = System.nanoTime();
            if (i >= 0) cycleSamples[i] = t1 - t0;
        }

        for (int i = 0; i < 200; i++) tree.layout(viewport);
        long s0 = System.nanoTime();
        for (int i = 0; i < 1000; i++) tree.layout(viewport);
        long steadyNs = (System.nanoTime() - s0) / 1000L;

        Arrays.sort(mountSamples);
        Arrays.sort(cycleSamples);
        System.out.printf(Locale.ROOT,
                "{\"protocol\":\"hiore.aot/1\",\"ok\":true,\"graalJsPresent\":false,"
                        + "\"mountP50Ms\":%.3f,\"mountP95Ms\":%.3f,"
                        + "\"cycleP50Ms\":%.3f,\"cycleP95Ms\":%.3f,"
                        + "\"steadyLayoutNs\":%d,\"scenesChecked\":6,\"errors\":0,\"warnings\":0}%n",
                mountSamples[49] / 1e6, mountSamples[94] / 1e6,
                cycleSamples[49] / 1e6, cycleSamples[94] / 1e6, steadyNs);
    }

    private static boolean hasRawText(PresetAotScene aot, String expected) {
        for (OreLabel label : aot.labels()) {
            if (expected.equals(aot.rawTexts().get(label))) return true;
        }
        return false;
    }

    private static boolean hasHubRawText(ModHubAotScene aot, String expected) {
        for (OreLabel label : aot.labels()) {
            String raw = aot.rawTexts().get(label);
            if (raw != null && raw.contains(expected)) return true;
        }
        return false;
    }

    private record ModItem(String id, String name, boolean favorite, boolean canOpen) {
    }

    private static final class MemoryCatalog {
        private final List<ModItem> items;
        private final Set<String> favorites = new HashSet<>();

        MemoryCatalog(int count) {
            this.items = new ArrayList<>(count);
            if (count == 4) {
                items.add(new ModItem("alpha-toolkit", "Alpha Toolkit", false, true));
                items.add(new ModItem("beta-workbench", "Beta Workbench", false, true));
                items.add(new ModItem("hiore-official-example", "HiOre Example", false, true));
                items.add(new ModItem("zeta-no-entry", "Zeta No Entry", false, false));
            } else {
                for (int i = 0; i < count; i++) {
                    String idx = String.format(Locale.ROOT, "%02d", i);
                    items.add(new ModItem("mod-" + idx, "Mod " + idx, false, i % 4 != 3));
                }
            }
        }

        List<ModItem> entries() {
            List<ModItem> list = new ArrayList<>(items.size());
            for (ModItem item : items) {
                list.add(new ModItem(item.id(), item.name(), favorites.contains(item.id()), item.canOpen()));
            }
            list.sort(Comparator.comparing(ModItem::favorite).reversed()
                    .thenComparing(ModItem::name, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(ModItem::id));
            return list;
        }

        void toggleFavorite(String id) {
            if (!favorites.remove(id)) favorites.add(id);
        }

        boolean open(String id) {
            for (ModItem item : items) {
                if (item.id().equals(id)) return item.canOpen();
            }
            return false;
        }

        String toJson() {
            List<ModItem> list = entries();
            StringBuilder sb = new StringBuilder(256).append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(',');
                ModItem item = list.get(i);
                String detail = item.canOpen() ? "打开界面  >" : "未提供入口";
                sb.append("{\"id\":").append(VueLayoutInspector.json(item.id()))
                        .append(",\"name\":").append(VueLayoutInspector.json(item.name()))
                        .append(",\"detail\":").append(VueLayoutInspector.json(detail))
                        .append(",\"favorite\":").append(item.favorite())
                        .append(",\"canOpen\":").append(item.canOpen())
                        .append('}');
            }
            return sb.append(']').toString();
        }
    }

    private static ModHubAotScene.HubHost hostFor(MemoryCatalog catalog, boolean[] closedFlag) {
        return new ModHubAotScene.HubHost() {
            @Override
            public String toggleFavorite(String id) {
                catalog.toggleFavorite(id);
                return catalog.toJson();
            }

            @Override
            public boolean openMod(String id) {
                return catalog.open(id);
            }

            @Override
            public void closeHub() {
                if (closedFlag != null) closedFlag[0] = true;
            }
        };
    }

    private static void verifyHubBehavior() {
        MemoryCatalog catalog = new MemoryCatalog(4);
        boolean[] closed = {false};
        ModHubAotScene aot = new ModHubAotScene(catalog.toJson(), hostFor(catalog, closed));
        if (aot.theme() != OreTokens.DARK) {
            throw new AssertionError("Expected OreTokens.DARK theme for ModHubAotScene");
        }
        ComponentContext ctx = offlineContext(aot.theme());
        var model = aot.scene();
        ComponentTree tree = model.instantiate(ctx).tree();
        Rect2f viewport = new Rect2f(0f, 0f, 720f, 450f);
        tree.layout(layoutViewport(model.fitPolicy(), model.width(), model.height(), viewport));
        tree.update(0.016f);
        aot.sync(tree);

        if (aot.visibleCardCount() != 4 || aot.cardFor("zeta-no-entry") == null) {
            throw new AssertionError("Expected 4 initial hub cards, got " + aot.visibleCardCount());
        }

        // Pin zeta-no-entry: must reuse same instance and move to top with 0 created cards
        OreToolCard beforeCard = aot.cardFor("zeta-no-entry");
        aot.resetCounters();
        aot.toggleCard("zeta-no-entry");
        tree.layout(layoutViewport(model.fitPolicy(), model.width(), model.height(), viewport));
        if (!"zeta-no-entry".equals(aot.cardOrder().getFirst())
                || aot.cardFor("zeta-no-entry") != beforeCard
                || !beforeCard.isPinned()
                || aot.toolCardsCreated() != 0) {
            throw new AssertionError("Pin reuse failed: order=" + aot.cardOrder()
                    + " created=" + aot.toolCardsCreated() + " pinned=" + beforeCard.isPinned());
        }

        // Tab filtering: 1 = favorites, 2 = canOpen, 0 = all
        OreTabs tabs = aot.filterTabs();
        tabs.select(1);
        aot.sync(tree);
        if (aot.visibleCardCount() != 1 || aot.cardFor("zeta-no-entry") == null) {
            throw new AssertionError("Favorites tab mismatch: " + aot.cardOrder());
        }
        tabs.select(2);
        aot.sync(tree);
        if (aot.visibleCardCount() != 3 || aot.cardFor("zeta-no-entry") != null
                || aot.cardFor("hiore-official-example") == null) {
            throw new AssertionError("CanOpen tab mismatch: " + aot.cardOrder());
        }
        tabs.select(0);
        aot.sync(tree);
        if (aot.visibleCardCount() != 4) {
            throw new AssertionError("All tab mismatch: " + aot.cardOrder());
        }

        // Search filter + long query overflow + empty state + clear
        OreTextField search = aot.searchInput();
        search.setText("alpha");
        aot.sync(tree);
        if (aot.visibleCardCount() != 1 || aot.cardFor("alpha-toolkit") == null) {
            throw new AssertionError("Search 'alpha' mismatch: " + aot.cardOrder());
        }
        search.setText("不存在的模组-HiOreSearchOverflowCheck-0123456789");
        tree.update(0.016f);
        aot.sync(tree);
        if (aot.visibleCardCount() != 0 || search.scrollOffset() <= 0f || !hasHubRawText(aot, "没有匹配的模组")) {
            throw new AssertionError("Empty search failed: cards=" + aot.visibleCardCount()
                    + " scroll=" + search.scrollOffset() + " texts=" + aot.rawTexts().values());
        }
        search.setText("");
        tree.update(0.016f);
        aot.sync(tree);
        if (aot.visibleCardCount() != 4 || search.scrollOffset() != 0f) {
            throw new AssertionError("Search restore failed: cards=" + aot.visibleCardCount()
                    + " scroll=" + search.scrollOffset());
        }

        // A disabled launch must not consume the pending query. Reattach the empty label on every visit.
        search.setText("no-such-mod");
        aot.openCard("zeta-no-entry");
        aot.sync(tree);
        if (aot.visibleCardCount() != 0 || !hasHubRawText(aot, "没有匹配的模组")) {
            throw new AssertionError("Second empty search lost the pending query or empty label");
        }
        search.setText("");
        aot.sync(tree);
        if (aot.visibleCardCount() != 4 || hasHubRawText(aot, "没有匹配的模组")) {
            throw new AssertionError("Empty search label remained after clearing");
        }

        // Open card & close button
        aot.openCard("hiore-official-example");
        if (!hasHubRawText(aot, "已打开 hiore-official-example")) {
            throw new AssertionError("Open card did not update status: " + aot.rawTexts().values());
        }
        if (!aot.button(false).keyPressed(KeyCodes.SPACE, 0) || !closed[0]) {
            throw new AssertionError("Close button did not invoke closeHub");
        }
        if (!tree.failures().isEmpty()) {
            throw new AssertionError("Hub widget failures: " + tree.failures());
        }
    }

    private static void verifyHubRefresh() {
        String open = """
                [{"id":"stable","name":"Alpha","detail":"Old","favorite":false,"canOpen":true}]
                """;
        String closed = """
                [{"id":"stable","name":"Beta","detail":"New","favorite":true,"canOpen":false}]
                """;
        var host = new ModHubAotScene.HubHost() {
            private boolean pinned;
            private int launches;

            public String toggleFavorite(String id) {
                pinned = !pinned;
                return pinned ? closed : open;
            }

            public boolean openMod(String id) {
                launches++;
                return true;
            }

            public void closeHub() {
            }
        };
        ModHubAotScene page = new ModHubAotScene(open, host);
        var model = page.scene();
        ComponentTree tree = model.instantiate(offlineContext(page.theme())).tree();
        Rect2f viewport = layoutViewport(model.fitPolicy(), model.width(), model.height(), VIEWPORTS.getFirst());
        page.sync(tree);
        tree.layout(viewport);
        OreToolCard card = page.cardFor("stable");
        page.toggleCard("stable");
        page.sync(tree);
        tree.layout(viewport);
        List<String> labels = card.children().stream().filter(OreLabel.class::isInstance)
                .map(child -> ((OreLabel) child).lines().getFirst()).toList();
        page.openCard("stable");
        if (card != page.cardFor("stable") || !card.isPinned() || !labels.equals(List.of("Beta", "New"))
                || card.isEnabled() || card.keyPressed(KeyCodes.ENTER, 0) || host.launches != 0) {
            throw new AssertionError("Stale keyed card after permission change: " + labels);
        }
        page.toggleCard("stable");
        if (card.isPinned() || !card.keyPressed(KeyCodes.ENTER, 0) || host.launches != 1) {
            throw new AssertionError("Re-enabled card lost its launcher");
        }
    }

    private static void verifyIdleGridSync() {
        if (!(java.lang.management.ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean)
                || !bean.isThreadAllocatedMemoryEnabled()) {
            throw new AssertionError("AOT allocation check requires thread allocation measurement");
        }
        for (int count : new int[]{4, 32, 256}) {
            MemoryCatalog catalog = new MemoryCatalog(count);
            ModHubAotScene page = new ModHubAotScene(catalog.toJson(), hostFor(catalog, null));
            ComponentTree tree = page.scene().instantiate(offlineContext(page.theme())).tree();
            page.sync(tree);
            if (page.visibleCardCount() != count) throw new AssertionError("Missing grid rows");
            for (String query : List.of("", "Mod")) {
                page.searchInput().setText(query);
                for (int i = 0; i < 1000; i++) page.sync(tree);
                long best = Long.MAX_VALUE;
                for (int sample = 0; sample < 3; sample++) {
                    long start = bean.getCurrentThreadAllocatedBytes();
                    for (int i = 0; i < 1000; i++) page.sync(tree);
                    best = Math.min(best, bean.getCurrentThreadAllocatedBytes() - start);
                }
                System.out.println("AOT idle cards=" + count + " query=" + query + " bytes/1000 sync=" + best);
                if (best != 0) throw new AssertionError("Steady grid sync allocated " + best + " bytes");
            }
        }
    }

    private static void verifyHubDiagnostics() {
        for (int t = 0; t < THEMES.size(); t++) {
            for (int v = 0; v < VIEWPORTS.size(); v++) {
                String scene = "hub-" + THEME_NAMES.get(t) + "@" + VIEWPORT_NAMES.get(v);
                MemoryCatalog catalog = new MemoryCatalog(4);
                ModHubAotScene aot = new ModHubAotScene(catalog.toJson(), hostFor(catalog, null));
                ComponentContext ctx = offlineContext(THEMES.get(t));
                var model = aot.scene();
                ComponentTree tree = model.instantiate(ctx).tree();
                tree.layout(layoutViewport(model.fitPolicy(), model.width(), model.height(), VIEWPORTS.get(v)));
                tree.update(0.016f);
                aot.sync(tree);
                Map<OreWidget, VueLayoutInspector.SourceRef> refs = new IdentityHashMap<>();
                for (var entry : aot.sourceLocations().entrySet()) {
                    var m = entry.getValue();
                    refs.put(entry.getKey(), new VueLayoutInspector.SourceRef(
                            m.file(), m.line(), m.column(), m.tag(), m.id(), m.path()));
                }
                List<VueLayoutInspector.Issue> issues = VueLayoutInspector.inspect(
                        tree, ctx, refs, aot.rawTexts(), aot.roles(), scene, true);
                int errors = VueLayoutInspector.countSeverity(issues, "error");
                int warnings = VueLayoutInspector.countSeverity(issues, "warning");
                if (errors > 0 || warnings > 0) {
                    throw new AssertionError("Unexpected diagnostics in " + scene + ": " + issues);
                }
            }
        }
    }

    private static void reportHubBenchmarks() {
        String n4 = benchHub(4);
        String n32 = benchHub(32);
        System.out.printf(Locale.ROOT,
                "{\"protocol\":\"hiore.aot.hub/1\",\"ok\":true,\"graalJsPresent\":false,"
                        + "\"n4\":%s,\"n32\":%s,\"scenesChecked\":6,\"errors\":0,\"warnings\":0}%n",
                n4, n32);
    }

    private static String benchHub(int count) {
        Rect2f viewport = new Rect2f(0f, 0f, 720f, 450f);
        long[] mounts = new long[RUNS];
        long[] pins = new long[RUNS];
        long[] tabs = new long[RUNS];
        int pinCreated = 0;
        int pinReused = 0;

        for (int i = -WARMUP; i < RUNS; i++) {
            MemoryCatalog catalog = new MemoryCatalog(count);
            ComponentContext ctx = offlineContext(OreTokens.DARK);
            long t0 = System.nanoTime();
            ModHubAotScene aot = new ModHubAotScene(catalog.toJson(), hostFor(catalog, null));
            ComponentTree tree = aot.scene().instantiate(ctx).tree();
            tree.layout(viewport);
            long t1 = System.nanoTime();
            if (i >= 0) mounts[i] = t1 - t0;
        }

        MemoryCatalog catalog = new MemoryCatalog(count);
        ComponentContext ctx = offlineContext(OreTokens.DARK);
        ModHubAotScene aot = new ModHubAotScene(catalog.toJson(), hostFor(catalog, null));
        ComponentTree tree = aot.scene().instantiate(ctx).tree();
        tree.layout(viewport);
        String lastId = catalog.entries().getLast().id();

        for (int i = -WARMUP; i < RUNS; i++) {
            OreToolCard before = aot.cardFor(lastId);
            aot.resetCounters();
            long t0 = System.nanoTime();
            aot.toggleCard(lastId);
            aot.sync(tree);
            tree.layout(viewport);
            long t1 = System.nanoTime();
            if (i == 0) {
                pinCreated = aot.toolCardsCreated();
                pinReused = aot.cardFor(lastId) == before ? aot.visibleCardCount() : 0;
            }
            if (i >= 0) pins[i] = t1 - t0;
        }

        OreTabs tabWidget = aot.filterTabs();
        for (int i = -WARMUP; i < RUNS; i++) {
            long t0 = System.nanoTime();
            tabWidget.select(1);
            aot.sync(tree);
            tree.layout(viewport);
            tabWidget.select(2);
            aot.sync(tree);
            tree.layout(viewport);
            tabWidget.select(0);
            aot.sync(tree);
            tree.layout(viewport);
            long t1 = System.nanoTime();
            if (i >= 0) tabs[i] = t1 - t0;
        }

        for (int i = 0; i < 200; i++) tree.layout(viewport);
        long s0 = System.nanoTime();
        for (int i = 0; i < 1000; i++) tree.layout(viewport);
        long steadyNs = (System.nanoTime() - s0) / 1000L;

        Arrays.sort(mounts);
        Arrays.sort(pins);
        Arrays.sort(tabs);
        return String.format(Locale.ROOT,
                "{\"mountP50Ms\":%.3f,\"mountP95Ms\":%.3f,\"pinP50Ms\":%.3f,\"pinP95Ms\":%.3f,"
                        + "\"tabP50Ms\":%.3f,\"tabP95Ms\":%.3f,\"steadyLayoutNs\":%d,"
                        + "\"pinCreated\":%d,\"pinReused\":%d}",
                mounts[49] / 1e6, mounts[94] / 1e6, pins[49] / 1e6, pins[94] / 1e6,
                tabs[49] / 1e6, tabs[94] / 1e6, steadyNs, pinCreated, pinReused);
    }

    private static void verifyAllControls() {
        AllControlsAotScene aot = new AllControlsAotScene();
        if (aot.theme() != OreTokens.MODERN) {
            throw new AssertionError("Expected OreTokens.MODERN for AllControls.vue");
        }
        boolean[] slotUsed = {false};
        aot.slot("header", ctx -> {
            slotUsed[0] = true;
            return new OreLabel(ctx, new dev.hiore.components.LiteralText("自定义插槽标题"),
                    TypeRole.TITLE, dev.hiore.components.LabelOverflow.ELLIPSIS, 220);
        });
        ComponentContext ctx = offlineContext(aot.theme());
        ComponentTree tree = aot.scene().instantiate(ctx).tree();
        Rect2f viewport = new Rect2f(0f, 0f, 720f, 450f);
        tree.layout(viewport);
        tree.update(0.016f);
        aot.sync(tree);

        if (!slotUsed[0]) throw new AssertionError("Expected custom slot factory to be invoked");
        if (!(aot.control("panel") instanceof OreSurface)) throw new AssertionError("Expected OreSurface");
        OreSlider slider = (OreSlider) aot.control("vol");
        OreChoiceBox choice = (OreChoiceBox) aot.control("agree");
        OreDropdown dropdown = (OreDropdown) aot.control("qual");
        OreVirtualList<?> vlist = (OreVirtualList<?>) aot.control("vlist");
        OreModal modal = (OreModal) aot.control("confirm");
        if (vlist == null || dropdown.selected() != 1 || choice.isSelected() || Math.abs(slider.value() - 0.5f) > 0.01f) {
            throw new AssertionError("Unexpected initial state in AllControlsAotScene");
        }
        var picker = (dev.hiore.components.OreSegmentedControl) aot.control("modePicker");
        var serverToggle = (OreToggle) aot.control("serverToggle");
        if (picker.labels().size() != 5 || picker.isItemEnabled(0) || !picker.isItemMuted(1)
                || serverToggle.isOn() || !serverToggle.isEnabled()) {
            throw new AssertionError("Dynamic controls did not bind their initial values");
        }
        picker.keyPressed(KeyCodes.LEFT, 0);
        if (picker.selected() != 1) throw new AssertionError("Keyboard selected a disabled segment");
        picker.keyPressed(KeyCodes.RIGHT, 0);
        tree.update(0.016f);
        float position = picker.selectionPosition();
        float velocity = picker.selectionVelocity();
        aot.sync(tree);
        aot.sync(tree);
        if (picker.selected() != 2 || velocity <= 0 || picker.selectionPosition() != position
                || picker.selectionVelocity() != velocity) {
            throw new AssertionError("Vue sync interrupted a moving selection");
        }
        choice.keyPressed(KeyCodes.SPACE, 0);
        aot.sync(tree);
        if (!choice.isSelected() || picker.labels().size() != 3 || !serverToggle.isOn()
                || serverToggle.isEnabled() || serverToggle.keyPressed(KeyCodes.SPACE, 0)) {
            throw new AssertionError("Updated items or explicit toggle value/disabled binding drifted");
        }
        slider.keyPressed(KeyCodes.RIGHT, 0);
        if (slider.value() <= 0.5f) throw new AssertionError("Slider step failed");
        dropdown.select(2);
        aot.sync(tree);
        aot.button(true).keyPressed(KeyCodes.SPACE, 0);
        aot.sync(tree);
        if (!modal.isOpen() || tree.overlayManager().topModal() != modal) {
            throw new AssertionError("Modal did not open via OverlayManager");
        }
        tree.update(1f);
        modal.setOpen(false);
        aot.sync(tree);
        if (!modal.isClosing() || tree.overlayManager().topModal() != modal) {
            throw new AssertionError("Modal must retain input during exit");
        }
        tree.update(1f);
        aot.sync(tree);
        if (((dev.hiore.components.OreItemSlot) aot.control("bareItem")).isChromeVisible()) {
            throw new AssertionError("Vue chrome binding did not apply");
        }
        picker.keyPressed(KeyCodes.LEFT, 0);
        aot.sync(tree);
        if (picker.selected() != dropdown.selected()) throw new AssertionError("Selection binding drift");
        if (tree.overlayManager().topModal() != null) {
            throw new AssertionError("Modal did not detach from OverlayManager on close");
        }
        System.out.println("{\"protocol\":\"hiore.aot.controls/1\",\"ok\":true,\"graalJsPresent\":false}");
    }

    private static Rect2f layoutViewport(FitPolicy policy, float width, float height, Rect2f viewport) {
        return policy == FitPolicy.CONTAIN ? new Rect2f(0f, 0f, width, height) : viewport;
    }

    private static ComponentContext offlineContext(OreTheme theme) {
        ITextMeasurer measurer = (text, role, maxWidth) -> {
            String value = text.key();
            int width = 0;
            for (int i = 0; i < value.length(); i++) {
                width += value.charAt(i) <= 127 ? 6 : 9;
            }
            int lineHeight = theme.type(role).lineHeight();
            if (maxWidth > 0f && width > maxWidth) {
                List<String> lines = new ArrayList<>();
                StringBuilder cur = new StringBuilder();
                int curW = 0;
                for (int i = 0; i < value.length(); i++) {
                    char c = value.charAt(i);
                    int cw = c <= 127 ? 6 : 9;
                    if (curW + cw > maxWidth && !cur.isEmpty()) {
                        lines.add(cur.toString());
                        cur.setLength(0);
                        curW = 0;
                    }
                    cur.append(c);
                    curW += cw;
                }
                if (!cur.isEmpty()) lines.add(cur.toString());
                return new TextMetrics(Math.min(width, (int) maxWidth), lineHeight * lines.size(),
                        lineHeight, 1, Math.max(1, lineHeight - 2), lines);
            }
            return new TextMetrics(width, lineHeight, lineHeight, 1,
                    Math.max(1, lineHeight - 2), List.of(value));
        };
        ITextSource source = text -> text.key();
        IClipboard clipboard = new IClipboard() {
            private String value = "";
            public String get() { return value; }
            public void set(String text) { value = text == null ? "" : text; }
        };
        ISoundPlayer sound = (role, v, p) -> { };
        IKeybindBridge keybind = new IKeybindBridge() {
            public String displayName(int keyCode) { return Integer.toString(keyCode); }
            public boolean conflicts(int a, int b) { return a == b; }
        };
        ITimeSource time = () -> 0.016f;
        return new ComponentContext(theme, source, measurer, clipboard, sound, keybind, time, null);
    }
}
