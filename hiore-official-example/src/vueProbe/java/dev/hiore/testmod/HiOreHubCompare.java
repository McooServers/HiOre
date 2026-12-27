package dev.hiore.testmod;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.OreTabs;
import dev.hiore.components.OreToolCard;
import dev.hiore.components.OreWidget;
import dev.hiore.components.scene.ToolHubScene;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.testmod.generated.ModHubAotScene;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.TypeRole;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Head-to-head offline benchmark and diagnostic comparison: Java ToolHubScene vs Vue GraalJS vs Vue AOT. */
public final class HiOreHubCompare {
    private static final int WARMUP = 20;
    private static final int RUNS = 100;
    private static final Rect2f VIEW_S2 = new Rect2f(0f, 0f, 720f, 450f);
    private static final Rect2f VIEW_S3 = new Rect2f(0f, 0f, 480f, 300f);

    private HiOreHubCompare() {
    }

    public static void main(String[] args) throws Exception {
        Path vueDir = Path.of(System.getProperty("hiore.vueDir", "src/vueProbe"));
        Path nodeModules = Path.of(System.getProperty("hiore.vueNodeModules",
                Path.of("..").resolve(".gradle/vue-probe/node_modules").toString()));
        Path compiledHub = Path.of(System.getProperty("hiore.compiledHub",
                "build/vueProbe/generated/modhub.js"));

        int javaLines = countLines(Path.of("../hiore-components/src/main/java/dev/hiore/components/scene/ToolHubScene.java"))
                + countLines(Path.of("../hiore-adapter-262/src/main/java/dev/hiore/adapter262/HiOreModHubScreen.java"));
        int vueLines = countLines(vueDir.resolve("ModHub.vue"));

        String hubJs = Files.readString(compiledHub, StandardCharsets.UTF_8);
        Source bundle = HiOreValidateCli.bundle(hubJs, true, nodeModules, vueDir);

        try (Engine engine = Engine.create("js")) {
            Metrics java4 = benchJava(4);
            Metrics java32 = benchJava(32);
            Metrics vue4 = benchVue(4, engine, bundle);
            Metrics vue32 = benchVue(32, engine, bundle);
            Metrics aot4 = benchAot(4);
            Metrics aot32 = benchAot(32);

            System.out.println("{");
            System.out.printf(Locale.ROOT, "  \"protocol\":\"hiore.compare/1\",%n");
            System.out.printf(Locale.ROOT, "  \"sourceLines\":{\"javaToolHubScenePlusScreen\":%d,\"vueModHub\":%d},%n",
                    javaLines, vueLines);
            System.out.printf(Locale.ROOT, "  \"javaN4\":%s,%n", java4.toJson());
            System.out.printf(Locale.ROOT, "  \"vueN4\":%s,%n", vue4.toJson());
            System.out.printf(Locale.ROOT, "  \"aotN4\":%s,%n", aot4.toJson());
            System.out.printf(Locale.ROOT, "  \"javaN32\":%s,%n", java32.toJson());
            System.out.printf(Locale.ROOT, "  \"vueN32\":%s,%n", vue32.toJson());
            System.out.printf(Locale.ROOT, "  \"aotN32\":%s%n", aot32.toJson());
            System.out.println("}");

            System.out.println();
            System.out.println("| 指标 | Java `ToolHubScene` (N=4) | Vue GraalJS `ModHub.vue` (N=4) | Vue AOT `ModHubAotScene` (N=4) | Java `ToolHubScene` (N=32) | Vue GraalJS `ModHub.vue` (N=32) | Vue AOT `ModHubAotScene` (N=32) |");
            System.out.println("| --- | --- | --- | --- | --- | --- | --- |");
            System.out.printf(Locale.ROOT, "| 业务源码行数 | %d | %d | %d | %d | %d | %d |%n",
                    javaLines, vueLines, vueLines, javaLines, vueLines, vueLines);
            System.out.printf(Locale.ROOT, "| 收藏置顶重建卡片数 | %d | %d | %d | %d | %d | %d |%n",
                    java4.pinCreated, vue4.pinCreated, aot4.pinCreated, java32.pinCreated, vue32.pinCreated, aot32.pinCreated);
            System.out.printf(Locale.ROOT, "| 收藏置顶复用卡片数 | %d | %d | %d | %d | %d | %d |%n",
                    java4.pinReused, vue4.pinReused, aot4.pinReused, java32.pinReused, vue32.pinReused, aot32.pinReused);
            System.out.printf(Locale.ROOT, "| 初始挂载+布局 P50/P95 (ms) | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f |%n",
                    java4.mountP50, java4.mountP95, vue4.mountP50, vue4.mountP95, aot4.mountP50, aot4.mountP95,
                    java32.mountP50, java32.mountP95, vue32.mountP50, vue32.mountP95, aot32.mountP50, aot32.mountP95);
            System.out.printf(Locale.ROOT, "| 收藏置顶+布局 P50/P95 (ms) | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f |%n",
                    java4.pinP50, java4.pinP95, vue4.pinP50, vue4.pinP95, aot4.pinP50, aot4.pinP95,
                    java32.pinP50, java32.pinP95, vue32.pinP50, vue32.pinP95, aot32.pinP50, aot32.pinP95);
            System.out.printf(Locale.ROOT, "| 切Tab筛选循环 P50/P95 (ms) | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f | %.3f / %.3f |%n",
                    java4.tabP50, java4.tabP95, vue4.tabP50, vue4.tabP95, aot4.tabP50, aot4.tabP95,
                    java32.tabP50, java32.tabP95, vue32.tabP50, vue32.tabP95, aot32.tabP50, aot32.tabP95);
            System.out.printf(Locale.ROOT, "| 稳态1000帧布局均值 (ns) | %d | %d | %d | %d | %d | %d |%n",
                    java4.steadyNs, vue4.steadyNs, aot4.steadyNs, java32.steadyNs, vue32.steadyNs, aot32.steadyNs);
            System.out.printf(Locale.ROOT, "| 诊断 errors (s2 / s3) | %d / %d | %d / %d | %d / %d | %d / %d | %d / %d | %d / %d |%n",
                    java4.errS2, java4.errS3, vue4.errS2, vue4.errS3, aot4.errS2, aot4.errS3,
                    java32.errS2, java32.errS3, vue32.errS2, vue32.errS3, aot32.errS2, aot32.errS3);
            System.out.printf(Locale.ROOT, "| 诊断 warnings (s2 / s3) | %d / %d | %d / %d | %d / %d | %d / %d | %d / %d | %d / %d |%n",
                    java4.warnS2, java4.warnS3, vue4.warnS2, vue4.warnS3, aot4.warnS2, aot4.warnS3,
                    java32.warnS2, java32.warnS3, vue32.warnS2, vue32.warnS3, aot32.warnS2, aot32.warnS3);
        }
    }

    private static Metrics benchJava(int count) {
        ToolHubScene.Labels labels = new ToolHubScene.Labels("模组中心", "搜索模组...",
                "这里还没有模组");
        long[] mounts = new long[RUNS];
        long[] pins = new long[RUNS];
        long[] tabs = new long[RUNS];
        int pinCreated = 0;
        int pinReused = 0;

        for (int i = -WARMUP; i < RUNS; i++) {
            VueHubProbe.CatalogSource catalog = VueHubProbe.CatalogSource.inMemory(HiOreValidateCli.sampleMods(count));
            ComponentContext ui = HiOreValidateCli.offlineContext(OreTokens.DARK);
            long t0 = System.nanoTime();
            var model = ToolHubScene.create(() -> catalog.entries().stream()
                    .map(e -> new ToolHubScene.Tool(e.id(), e.name(), e.canOpen() ? "打开界面  >" : "未提供入口",
                            null, e.favorite(), e.canOpen() ? () -> { } : null,
                            () -> catalog.toggleFavorite(e.id())))
                    .toList(), labels, () -> { });
            ComponentTree tree = model.instantiate(ui).tree();
            tree.layout(VIEW_S2);
            long t1 = System.nanoTime();
            if (i >= 0) mounts[i] = t1 - t0;
        }

        VueHubProbe.CatalogSource catalog = VueHubProbe.CatalogSource.inMemory(HiOreValidateCli.sampleMods(count));
        ComponentContext ui = HiOreValidateCli.offlineContext(OreTokens.DARK);
        var model = ToolHubScene.create(() -> catalog.entries().stream()
                .map(e -> new ToolHubScene.Tool(e.id(), e.name(), e.canOpen() ? "打开界面  >" : "未提供入口",
                        null, e.favorite(), e.canOpen() ? () -> { } : null,
                        () -> catalog.toggleFavorite(e.id())))
                .toList(), labels, () -> { });
        ComponentTree tree = model.instantiate(ui).tree();
        tree.layout(VIEW_S2);
        String lastId = catalog.entries().getLast().id();

        for (int i = -WARMUP; i < RUNS; i++) {
            Set<OreToolCard> before = collectCards(tree.root());
            long t0 = System.nanoTime();
            clickStar(tree, lastId);
            tree.layout(VIEW_S2);
            long t1 = System.nanoTime();
            if (i == 0) {
                Set<OreToolCard> after = collectCards(tree.root());
                for (OreToolCard card : after) {
                    if (before.contains(card)) pinReused++;
                    else pinCreated++;
                }
            }
            if (i >= 0) pins[i] = t1 - t0;
        }

        OreTabs tabWidget = findTabs(tree.root());
        if (tabWidget != null) {
            for (int i = -WARMUP; i < RUNS; i++) {
                long t0 = System.nanoTime();
                tabWidget.select(1);
                tree.layout(VIEW_S2);
                tabWidget.select(2);
                tree.layout(VIEW_S2);
                tabWidget.select(0);
                tree.layout(VIEW_S2);
                long t1 = System.nanoTime();
                if (i >= 0) tabs[i] = t1 - t0;
            }
        }

        long steadyNs = benchSteadyLayout(tree, VIEW_S2);
        Rect2f effS2 = HiOreValidateCli.layoutViewport(model, VIEW_S2);
        tree.layout(effS2);
        var issuesS2 = VueLayoutInspector.inspect(tree, ui, null, null, null, "s2", true);
        tree.layout(HiOreValidateCli.layoutViewport(model, VIEW_S3));
        var issuesS3 = VueLayoutInspector.inspect(tree, ui, null, null, null, "s3", true);
        return Metrics.of(mounts, pins, tabs, steadyNs, pinCreated, pinReused, issuesS2, issuesS3);
    }

    private static Metrics benchVue(int count, Engine engine, Source bundle) {
        long[] mounts = new long[RUNS];
        long[] pins = new long[RUNS];
        long[] tabs = new long[RUNS];
        int pinCreated = 0;
        int pinReused = 0;

        try (Context ctx = HiOreValidateCli.newContext(engine)) {
            Value mount = ctx.eval(bundle);
            for (int i = -WARMUP; i < RUNS; i++) {
                VueHubProbe probe = new VueHubProbe(VueHubProbe.CatalogSource.inMemory(HiOreValidateCli.sampleMods(count)),
                        false, () -> { });
                ComponentContext ui = HiOreValidateCli.offlineContext(OreTokens.DARK);
                long t0 = System.nanoTime();
                var instance = probe.scene().instantiate(ui);
                probe.bind(instance.root());
                Value app = mount.execute(probe.initialJson(), probe);
                probe.afterMount(app);
                instance.tree().layout(VIEW_S2);
                long t1 = System.nanoTime();
                app.invokeMember("close");
                if (i >= 0) mounts[i] = t1 - t0;
            }

            VueHubProbe.CatalogSource catalog = VueHubProbe.CatalogSource.inMemory(HiOreValidateCli.sampleMods(count));
            VueHubProbe probe = new VueHubProbe(catalog, false, () -> { });
            ComponentContext ui = HiOreValidateCli.offlineContext(OreTokens.DARK);
            var instance = probe.scene().instantiate(ui);
            probe.bind(instance.root());
            Value app = mount.execute(probe.initialJson(), probe);
            probe.afterMount(app);
            ComponentTree tree = instance.tree();
            tree.layout(VIEW_S2);
            String lastId = catalog.entries().getLast().id();

            for (int i = -WARMUP; i < RUNS; i++) {
                OreToolCard targetBefore = probe.cardFor(lastId);
                probe.resetCounters();
                long t0 = System.nanoTime();
                probe.toggleCard(lastId);
                probe.sync(tree);
                tree.layout(VIEW_S2);
                long t1 = System.nanoTime();
                if (i == 0) {
                    pinCreated = probe.toolCardsCreated();
                    pinReused = probe.cardFor(lastId) == targetBefore ? probe.visibleCardCount() : 0;
                }
                if (i >= 0) pins[i] = t1 - t0;
            }

            OreTabs tabWidget = probe.filterTabs();
            for (int i = -WARMUP; i < RUNS; i++) {
                long t0 = System.nanoTime();
                tabWidget.select(1);
                probe.sync(tree);
                tree.layout(VIEW_S2);
                tabWidget.select(2);
                probe.sync(tree);
                tree.layout(VIEW_S2);
                tabWidget.select(0);
                probe.sync(tree);
                tree.layout(VIEW_S2);
                long t1 = System.nanoTime();
                if (i >= 0) tabs[i] = t1 - t0;
            }

            long steadyNs = benchSteadyLayout(tree, VIEW_S2);
            var model = probe.scene();
            tree.layout(HiOreValidateCli.layoutViewport(model, VIEW_S2));
            var issuesS2 = probe.inspect(tree, "s2", true);
            tree.layout(HiOreValidateCli.layoutViewport(model, VIEW_S3));
            var issuesS3 = probe.inspect(tree, "s3", true);
            app.invokeMember("close");
            return Metrics.of(mounts, pins, tabs, steadyNs, pinCreated, pinReused, issuesS2, issuesS3);
        }
    }

    private static Metrics benchAot(int count) {
        long[] mounts = new long[RUNS];
        long[] pins = new long[RUNS];
        long[] tabs = new long[RUNS];
        int pinCreated = 0;
        int pinReused = 0;

        for (int i = -WARMUP; i < RUNS; i++) {
            VueHubProbe.CatalogSource catalog = VueHubProbe.CatalogSource.inMemory(HiOreValidateCli.sampleMods(count));
            ComponentContext ui = HiOreValidateCli.offlineContext(OreTokens.DARK);
            long t0 = System.nanoTime();
            ModHubAotScene aot = new ModHubAotScene(snapshotJson(catalog), aotHost(catalog));
            ComponentTree tree = aot.scene().instantiate(ui).tree();
            tree.layout(VIEW_S2);
            long t1 = System.nanoTime();
            if (i >= 0) mounts[i] = t1 - t0;
        }

        VueHubProbe.CatalogSource catalog = VueHubProbe.CatalogSource.inMemory(HiOreValidateCli.sampleMods(count));
        ComponentContext ui = HiOreValidateCli.offlineContext(OreTokens.DARK);
        ModHubAotScene aot = new ModHubAotScene(snapshotJson(catalog), aotHost(catalog));
        var model = aot.scene();
        ComponentTree tree = model.instantiate(ui).tree();
        tree.layout(VIEW_S2);
        String lastId = catalog.entries().getLast().id();

        for (int i = -WARMUP; i < RUNS; i++) {
            OreToolCard targetBefore = aot.cardFor(lastId);
            aot.resetCounters();
            long t0 = System.nanoTime();
            aot.toggleCard(lastId);
            aot.sync(tree);
            tree.layout(VIEW_S2);
            long t1 = System.nanoTime();
            if (i == 0) {
                pinCreated = aot.toolCardsCreated();
                pinReused = aot.cardFor(lastId) == targetBefore ? aot.visibleCardCount() : 0;
            }
            if (i >= 0) pins[i] = t1 - t0;
        }

        OreTabs tabWidget = aot.filterTabs();
        for (int i = -WARMUP; i < RUNS; i++) {
            long t0 = System.nanoTime();
            tabWidget.select(1);
            aot.sync(tree);
            tree.layout(VIEW_S2);
            tabWidget.select(2);
            aot.sync(tree);
            tree.layout(VIEW_S2);
            tabWidget.select(0);
            aot.sync(tree);
            tree.layout(VIEW_S2);
            long t1 = System.nanoTime();
            if (i >= 0) tabs[i] = t1 - t0;
        }

        long steadyNs = benchSteadyLayout(tree, VIEW_S2);
        Map<OreWidget, VueLayoutInspector.SourceRef> refs = new IdentityHashMap<>();
        for (var entry : aot.sourceLocations().entrySet()) {
            var m = entry.getValue();
            refs.put(entry.getKey(), new VueLayoutInspector.SourceRef(
                    m.file(), m.line(), m.column(), m.tag(), m.id(), m.path()));
        }
        Map<OreWidget, String> rawTexts = aot.rawTexts();
        Map<OreWidget, TypeRole> roles = aot.roles();
        tree.layout(HiOreValidateCli.layoutViewport(model, VIEW_S2));
        var issuesS2 = VueLayoutInspector.inspect(tree, ui, refs, rawTexts, roles, "s2", true);
        tree.layout(HiOreValidateCli.layoutViewport(model, VIEW_S3));
        var issuesS3 = VueLayoutInspector.inspect(tree, ui, refs, rawTexts, roles, "s3", true);
        return Metrics.of(mounts, pins, tabs, steadyNs, pinCreated, pinReused, issuesS2, issuesS3);
    }

    private static ModHubAotScene.HubHost aotHost(VueHubProbe.CatalogSource catalog) {
        return new ModHubAotScene.HubHost() {
            @Override
            public String toggleFavorite(String id) {
                catalog.toggleFavorite(id);
                return snapshotJson(catalog);
            }

            @Override
            public boolean openMod(String id) {
                return catalog.open(id);
            }

            @Override
            public void closeHub() {
            }
        };
    }

    private static String snapshotJson(VueHubProbe.CatalogSource catalog) {
        List<VueHubProbe.Entry> items = catalog.entries();
        StringBuilder sb = new StringBuilder(256).append('[');
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            VueHubProbe.Entry item = items.get(i);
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

    private static long benchSteadyLayout(ComponentTree tree, Rect2f viewport) {
        for (int i = 0; i < 200; i++) tree.layout(viewport);
        long start = System.nanoTime();
        for (int i = 0; i < 1000; i++) tree.layout(viewport);
        return (System.nanoTime() - start) / 1000L;
    }

    private static void clickStar(ComponentTree tree, String toolId) {
        for (OreToolCard card : collectCards(tree.root())) {
            if (toolId.equals(card.toolId())) {
                card.children().getLast().keyPressed(dev.hiore.components.KeyCodes.SPACE, 0);
                return;
            }
        }
        throw new IllegalStateException("missing Java card " + toolId);
    }

    private static Set<OreToolCard> collectCards(OreWidget node) {
        Set<OreToolCard> out = Collections.newSetFromMap(new IdentityHashMap<>());
        collectCardsRec(node, out);
        return out;
    }

    private static void collectCardsRec(OreWidget node, Set<OreToolCard> out) {
        if (node instanceof OreToolCard card) {
            out.add(card);
            return;
        }
        for (OreWidget child : node.children()) {
            collectCardsRec(child, out);
        }
    }

    private static OreTabs findTabs(OreWidget node) {
        if (node instanceof OreTabs tabs) return tabs;
        for (OreWidget child : node.children()) {
            OreTabs found = findTabs(child);
            if (found != null) return found;
        }
        return null;
    }

    private static int countLines(Path path) throws Exception {
        if (!Files.exists(path)) return -1;
        return Files.readAllLines(path, StandardCharsets.UTF_8).size();
    }

    private record Metrics(double mountP50, double mountP95, double pinP50, double pinP95,
                           double tabP50, double tabP95, long steadyNs, int pinCreated, int pinReused,
                           int errS2, int warnS2, int errS3, int warnS3) {
        static Metrics of(long[] m, long[] p, long[] t, long steadyNs, int created, int reused,
                          List<VueLayoutInspector.Issue> s2, List<VueLayoutInspector.Issue> s3) {
            Arrays.sort(m);
            Arrays.sort(p);
            Arrays.sort(t);
            return new Metrics(m[49] / 1e6, m[94] / 1e6, p[49] / 1e6, p[94] / 1e6,
                    t[49] / 1e6, t[94] / 1e6, steadyNs, created, reused,
                    VueLayoutInspector.countSeverity(s2, "error"), VueLayoutInspector.countSeverity(s2, "warning"),
                    VueLayoutInspector.countSeverity(s3, "error"), VueLayoutInspector.countSeverity(s3, "warning"));
        }

        String toJson() {
            return String.format(Locale.ROOT,
                    "{\"mountP50Ms\":%.3f,\"mountP95Ms\":%.3f,\"pinP50Ms\":%.3f,\"pinP95Ms\":%.3f,"
                            + "\"tabP50Ms\":%.3f,\"tabP95Ms\":%.3f,\"steadyLayoutNs\":%d,"
                            + "\"pinCreated\":%d,\"pinReused\":%d,"
                            + "\"errorsS2\":%d,\"warningsS2\":%d,\"errorsS3\":%d,\"warningsS3\":%d}",
                    mountP50, mountP95, pinP50, pinP95, tabP50, tabP95, steadyNs,
                    pinCreated, pinReused, errS2, warnS2, errS3, warnS3);
        }
    }
}
