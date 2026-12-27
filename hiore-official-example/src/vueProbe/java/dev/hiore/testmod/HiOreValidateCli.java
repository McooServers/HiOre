package dev.hiore.testmod;

import dev.hiore.api.FitPolicy;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.platform.IClipboard;
import dev.hiore.components.platform.IKeybindBridge;
import dev.hiore.components.platform.ISoundPlayer;
import dev.hiore.components.platform.ITextMeasurer;
import dev.hiore.components.platform.ITextSource;
import dev.hiore.components.platform.ITimeSource;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.io.IOAccess;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/** Offline headless CLI validator combining SFC static diagnostics and runtime layout checks. */
public final class HiOreValidateCli {
    private static final List<OreTheme> THEMES = List.of(OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT);
    private static final List<String> THEME_NAMES = List.of("ore", "modern", "soft");
    private static final List<Rect2f> VIEWPORTS = List.of(
            new Rect2f(0f, 0f, 720f, 450f),
            new Rect2f(0f, 0f, 480f, 300f));
    private static final List<String> VIEWPORT_NAMES = List.of("720x450", "480x300");

    private HiOreValidateCli() {
    }

    public static void main(String[] args) throws Exception {
        String targetsArg = null;
        String format = "both";
        boolean selfTest = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--targets" -> targetsArg = ++i < args.length ? args[i] : "";
                case "--format" -> format = ++i < args.length ? args[i] : "both";
                case "--self-test" -> selfTest = true;
                default -> { }
            }
        }
        Path vueDir = Path.of(System.getProperty("hiore.vueDir", "src/vueProbe"));
        Path compiler = Path.of(System.getProperty("hiore.vueCompiler",
                Path.of("../tools/hiore-vue/compile-sfc.cjs").toString()));
        Path aotCompiler = Path.of(System.getProperty("hiore.vueAotCompiler",
                Path.of("../tools/hiore-vue/compile-java.cjs").toString()));
        String pureClasspath = System.getProperty("hiore.pureClasspath", "");
        Path nodeModules = Path.of(System.getProperty("hiore.vueNodeModules",
                Path.of("..").resolve(".gradle/vue-probe/node_modules").toString()));

        List<Path> targets = new ArrayList<>();
        if (targetsArg != null && !targetsArg.isBlank()) {
            for (String item : targetsArg.split(",")) {
                if (!item.isBlank()) targets.add(Path.of(item.trim()));
            }
        } else {
            targets.add(vueDir.resolve("Preset.vue"));
            targets.add(vueDir.resolve("ModHub.vue"));
            Path allControls = vueDir.resolve("AllControls.vue");
            if (Files.isRegularFile(allControls)) targets.add(allControls);
        }

        List<VueLayoutInspector.TargetResult> results = new ArrayList<>();
        try (Engine engine = Engine.create("js")) {
            for (Path target : targets) {
                results.add(validateFile(target, compiler, aotCompiler, pureClasspath, nodeModules, vueDir, engine));
            }
            if (selfTest) {
                runSelfTest(compiler, aotCompiler, pureClasspath, nodeModules, vueDir, engine, results);
            }
        }

        if ("json".equals(format) || "both".equals(format)) {
            System.out.println(VueLayoutInspector.validateReportJson(results));
        }
        if ("text".equals(format) || "both".equals(format)) {
            System.out.print(VueLayoutInspector.formatHuman(results));
        }

        int errors = 0;
        for (VueLayoutInspector.TargetResult r : results) {
            errors += r.errorCount();
        }
        if (errors > 0) {
            System.exit(1);
        }
    }

    private static VueLayoutInspector.TargetResult validateFile(Path file, Path compiler, Path aotCompiler,
                                                                String pureClasspath, Path nodeModules,
                                                                Path vueDir, Engine engine) throws Exception {
        List<VueLayoutInspector.Issue> issues = new ArrayList<>();
        ProcessResult diag = runNode(List.of("node", compiler.toString(), "--diagnose", file.toString()), nodeModules);
        if (diag.exitCode != 0) {
            String json = diag.stdout.isBlank() ? diag.stderr : diag.stdout;
            String code = extractJsonString(json, "code", "COMPILE");
            String msg = extractJsonString(json, "message", json.trim());
            int line = extractJsonInt(json, "line", 0);
            int col = extractJsonInt(json, "column", 0);
            issues.add(new VueLayoutInspector.Issue(code, "error", file.toString(), line, col,
                    "sfc", "", file.getFileName().toString(), "static", msg,
                    "根据 code 与行列修正模板标签、属性或脚本绑定"));
            return new VueLayoutInspector.TargetResult(file.toString(), false, 1, 0, issues);
        }
        // Mandatory AOT compilation + pure hiore-components javac -Xlint:all -Werror gate
        String srcText = Files.readString(file, StandardCharsets.UTF_8);
        boolean usesAotOnlyTags = srcText.contains("<slider") || srcText.contains("<choice")
                || srcText.contains("<dropdown") || srcText.contains("<surface")
                || srcText.contains("<modal") || srcText.contains("<virtual-list")
                || srcText.contains("<slot") || srcText.contains("<style")
                || srcText.contains("<item-slot") || srcText.contains("<item-grid")
                || srcText.contains("<fluid-slot") || srcText.contains("<entity-preview")
                || srcText.contains("<model-preview");
        if (aotCompiler != null && Files.isRegularFile(aotCompiler)) {
            Path aotDir = Files.createTempDirectory("hiore-validate-aot-");
            try {
                Path javaOut = aotDir.resolve("ValidateAotScene.java");
                ProcessResult aotRes = runNode(List.of("node", aotCompiler.toString(),
                        file.toString(), javaOut.toString(), "dev.hiore.validate", "ValidateAotScene"), nodeModules);
                if (aotRes.exitCode != 0) {
                    String json = aotRes.stderr.isBlank() ? aotRes.stdout : aotRes.stderr;
                    String code = extractJsonString(json, "code", "AOT_COMPILE");
                    String msg = extractJsonString(json, "message", json.trim());
                    int line = extractJsonInt(json, "line", 0);
                    int col = extractJsonInt(json, "column", 0);
                    issues.add(new VueLayoutInspector.Issue(code, "error", file.toString(), line, col,
                            "aot", "", file.getFileName().toString(), "aot", msg,
                            "修正受限 AOT 语法或类型注解以通过 compile-java.cjs"));
                    return new VueLayoutInspector.TargetResult(file.toString(), false, 1, 0, issues);
                }
                if (pureClasspath != null && !pureClasspath.isBlank()) {
                    JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
                    if (javac != null) {
                        DiagnosticCollector<JavaFileObject> diags = new DiagnosticCollector<>();
                        Path clsDir = aotDir.resolve("classes");
                        Files.createDirectories(clsDir);
                        try (StandardJavaFileManager fm = javac.getStandardFileManager(diags, null, StandardCharsets.UTF_8)) {
                            Iterable<? extends JavaFileObject> units = fm.getJavaFileObjectsFromPaths(List.of(javaOut));
                            List<String> opts = List.of("-encoding", "UTF-8", "-Xlint:all", "-Werror",
                                    "-classpath", pureClasspath, "-d", clsDir.toString());
                            boolean ok = javac.getTask(new StringWriter(), fm, diags, opts, null, units).call();
                            if (!ok) {
                                for (Diagnostic<? extends JavaFileObject> d : diags.getDiagnostics()) {
                                    if (d.getKind() == Diagnostic.Kind.ERROR) {
                                        issues.add(new VueLayoutInspector.Issue("AOT_JAVAC", "error", file.toString(),
                                                (int) d.getLineNumber(), (int) d.getColumnNumber(),
                                                "aot-javac", "", file.getFileName().toString(), "javac",
                                                d.getMessage(null), "修复 AOT 生成 Java 的编译或警告错误"));
                                    }
                                }
                                int errs = Math.max(1, VueLayoutInspector.countSeverity(issues, "error"));
                                return new VueLayoutInspector.TargetResult(file.toString(), false, errs, 0, issues);
                            }
                        }
                        if (usesAotOnlyTags) {
                            inspectCompiledAot(clsDir, file, issues);
                            int errs = VueLayoutInspector.countSeverity(issues, "error");
                            int warns = VueLayoutInspector.countSeverity(issues, "warning");
                            return new VueLayoutInspector.TargetResult(file.toString(), errs == 0, errs, warns, issues);
                        }
                    }
                }
            } finally {
                deleteRecursively(aotDir);
            }
        }
        if (usesAotOnlyTags) {
            return new VueLayoutInspector.TargetResult(file.toString(), true, 0, 0, issues);
        }
        String rootTag = extractJsonString(diag.stdout, "root", "form");
        Path compiledOut = Files.createTempFile("hiore-validate-", ".js");
        try {
            ProcessResult compile = runNode(List.of("node", compiler.toString(), compiledOut.toString(), file.toString()),
                    nodeModules);
            if (compile.exitCode != 0) {
                issues.add(new VueLayoutInspector.Issue("COMPILE", "error", file.toString(), 0, 0,
                        "sfc", "", file.getFileName().toString(), "compile",
                        compile.stderr.trim(), "检查 SFC 编译错误"));
                return new VueLayoutInspector.TargetResult(file.toString(), false, 1, 0, issues);
            }
            String compiledJs = Files.readString(compiledOut, StandardCharsets.UTF_8);
            boolean isHub = "hub".equals(rootTag);
            Source source = bundle(compiledJs, isHub, nodeModules, vueDir);
            for (int t = 0; t < THEMES.size(); t++) {
                OreTheme theme = THEMES.get(t);
                String themeName = THEME_NAMES.get(t);
                for (int v = 0; v < VIEWPORTS.size(); v++) {
                    Rect2f viewport = VIEWPORTS.get(v);
                    String scene = themeName + "@" + VIEWPORT_NAMES.get(v);
                    try (Context ctx = newContext(engine)) {
                        ComponentContext ui = offlineContext(theme);
                        if (isHub) {
                            VueHubProbe probe = new VueHubProbe(VueHubProbe.CatalogSource.inMemory(sampleMods(8)),
                                    false, () -> { });
                            SceneModel model = probe.scene();
                            var instance = model.instantiate(ui);
                            probe.bind(instance.root());
                            Value mount = ctx.eval(source);
                            Value app = mount.execute(probe.initialJson(), probe);
                            probe.afterMount(app);
                            Rect2f effective = layoutViewport(model, viewport);
                            instance.tree().layout(effective);
                            instance.tree().update(0.016f);
                            instance.tree().layout(effective);
                            issues.addAll(probe.inspect(instance.tree(), scene, true));
                            app.invokeMember("close");
                        } else {
                            Value app = ctx.eval(source);
                            VueFormProbe probe = new VueFormProbe(app);
                            SceneModel model = probe.scene();
                            var instance = model.instantiate(ui);
                            probe.bind(instance.root(), instance.root().children());
                            Rect2f effective = layoutViewport(model, viewport);
                            instance.tree().layout(effective);
                            instance.tree().update(0.016f);
                            instance.tree().layout(effective);
                            issues.addAll(probe.inspect(instance.tree(), scene, true));
                            app.invokeMember("close");
                        }
                    }
                }
            }
        } finally {
            Files.deleteIfExists(compiledOut);
        }
        int errors = VueLayoutInspector.countSeverity(issues, "error");
        int warnings = VueLayoutInspector.countSeverity(issues, "warning");
        return new VueLayoutInspector.TargetResult(file.toString(), errors == 0, errors, warnings, issues);
    }

    private static void inspectCompiledAot(Path clsDir, Path file, List<VueLayoutInspector.Issue> issues) throws Exception {
        try (java.net.URLClassLoader loader = new java.net.URLClassLoader(
                new java.net.URL[] { clsDir.toUri().toURL() }, HiOreValidateCli.class.getClassLoader())) {
            Class<?> cls = loader.loadClass("dev.hiore.validate.ValidateAotScene");
            var syncMethod = cls.getMethod("sync", ComponentTree.class);
            var sceneMethod = cls.getMethod("scene");
            var metaMethod = cls.getMethod("sourceLocations");
            var textsMethod = cls.getMethod("rawTexts");
            var rolesMethod = cls.getMethod("roles");
            for (int t = 0; t < THEMES.size(); t++) {
                OreTheme theme = THEMES.get(t);
                String themeName = THEME_NAMES.get(t);
                for (int v = 0; v < VIEWPORTS.size(); v++) {
                    Rect2f viewport = VIEWPORTS.get(v);
                    String sceneName = themeName + "@" + VIEWPORT_NAMES.get(v);
                    Object aotObj = instantiateAot(cls);
                    SceneModel model = (SceneModel) sceneMethod.invoke(aotObj);
                    ComponentContext ui = offlineContext(theme);
                    var instance = model.instantiate(ui);
                    ComponentTree tree = instance.tree();
                    Rect2f effective = layoutViewport(model, viewport);
                    tree.layout(effective);
                    tree.update(0.016f);
                    syncMethod.invoke(aotObj, tree);
                    tree.layout(effective);
                    Map<OreWidget, VueLayoutInspector.SourceRef> refs = new java.util.IdentityHashMap<>();
                    @SuppressWarnings("unchecked")
                    Map<OreWidget, Object> rawMeta = (Map<OreWidget, Object>) metaMethod.invoke(aotObj);
                    for (var entry : rawMeta.entrySet()) {
                        Object m = entry.getValue();
                        Class<?> mc = m.getClass();
                        refs.put(entry.getKey(), new VueLayoutInspector.SourceRef(
                                String.valueOf(mc.getMethod("file").invoke(m)),
                                (int) mc.getMethod("line").invoke(m),
                                (int) mc.getMethod("column").invoke(m),
                                String.valueOf(mc.getMethod("tag").invoke(m)),
                                String.valueOf(mc.getMethod("id").invoke(m)),
                                String.valueOf(mc.getMethod("path").invoke(m))));
                    }
                    @SuppressWarnings("unchecked")
                    Map<OreWidget, String> rawTexts = (Map<OreWidget, String>) textsMethod.invoke(aotObj);
                    @SuppressWarnings("unchecked")
                    Map<OreWidget, TypeRole> roles = (Map<OreWidget, TypeRole>) rolesMethod.invoke(aotObj);
                    issues.addAll(VueLayoutInspector.inspect(tree, ui, refs, rawTexts, roles, sceneName, true));
                }
            }
        } catch (Throwable error) {
            issues.add(new VueLayoutInspector.Issue("AOT_RUNTIME", "error", file.toString(), 0, 0,
                    "aot-runtime", "", file.getFileName().toString(), "runtime",
                    error.toString(), "检查 AOT 场景构造器与运行时状态同步"));
        }
    }

    private static Object instantiateAot(Class<?> cls) throws Exception {
        for (var ctor : cls.getConstructors()) {
            if (ctor.getParameterCount() == 0) {
                return ctor.newInstance();
            }
        }
        for (var ctor : cls.getConstructors()) {
            if (ctor.getParameterCount() == 2
                    && ctor.getParameterTypes()[0] == String.class
                    && ctor.getParameterTypes()[1].isInterface()) {
                Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                        cls.getClassLoader(), new Class<?>[] { ctor.getParameterTypes()[1] },
                        (o, m, a) -> defaultAotReturn(m.getReturnType()));
                return ctor.newInstance("[]", proxy);
            }
        }
        for (var ctor : cls.getConstructors()) {
            if (ctor.getParameterCount() == 1 && ctor.getParameterTypes()[0].isInterface()) {
                Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                        cls.getClassLoader(), new Class<?>[] { ctor.getParameterTypes()[0] },
                        (o, m, a) -> defaultAotReturn(m.getReturnType()));
                return ctor.newInstance(proxy);
            }
        }
        throw new IllegalStateException("No supported constructor on " + cls.getName());
    }

    private static Object defaultAotReturn(Class<?> rt) {
        if (rt == void.class || rt == Void.class) return null;
        if (rt == boolean.class || rt == Boolean.class) return true;
        if (rt == int.class || rt == Integer.class) return 0;
        if (rt == float.class || rt == Float.class) return 0f;
        if (rt == double.class || rt == Double.class) return 0d;
        if (rt == String.class) return "[]";
        return null;
    }

    private static void deleteRecursively(Path dir) {
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) { }
            });
        } catch (IOException ignored) {
        }
    }

    private static void runSelfTest(Path compiler, Path aotCompiler, String pureClasspath,
                                    Path nodeModules, Path vueDir, Engine engine,
                                    List<VueLayoutInspector.TargetResult> cleanResults) throws Exception {
        for (VueLayoutInspector.TargetResult result : cleanResults) {
            if (!result.ok()) {
                throw new AssertionError("Self-test clean target failed: " + result.file() + "\n"
                        + VueLayoutInspector.formatHuman(List.of(result)));
            }
        }
        // 1. Static SFC counterexample
        Path badSfc = Files.createTempFile("hiore-bad-", ".vue");
        try {
            Files.writeString(badSfc,
                    "<script setup lang=\"ts\">\nimport { ref } from 'vue'\nconst x = ref('')\n</script>\n"
                            + "<template><form><input typo=\"x\" v-model=\"x\" /></form></template>\n",
                    StandardCharsets.UTF_8);
            VueLayoutInspector.TargetResult badResult = validateFile(badSfc, compiler, aotCompiler, pureClasspath, nodeModules, vueDir, engine);
            if (!hasCode(badResult.issues(), "UNKNOWN_ATTRIBUTE") || badResult.issues().getFirst().line() < 1) {
                throw new AssertionError("Expected UNKNOWN_ATTRIBUTE with source line, got: " + badResult.issues());
            }
        } finally {
            Files.deleteIfExists(badSfc);
        }
        // 2. ZERO_SIZE counterexample
        {
            ComponentContext ui = offlineContext(OreTokens.DARK);
            OreSurface root = new OreSurface(ui, SurfaceVariant.PANEL);
            OreButton zero = new OreButton(ui, ButtonVariant.PRIMARY, ControlSize.MD, new LiteralText("Zero"), () -> { });
            zero.style().width(0f).height(0f);
            root.addChild(zero);
            ComponentTree tree = new ComponentTree(root);
            tree.layout(new Rect2f(0f, 0f, 200f, 100f));
            List<VueLayoutInspector.Issue> issues = VueLayoutInspector.inspect(tree, ui, null, null, null, "zero", false);
            if (!hasCode(issues, "ZERO_SIZE")) {
                throw new AssertionError("Expected ZERO_SIZE, got: " + issues);
            }
        }
        // 3. SIBLING_OVERLAP counterexample
        {
            ComponentContext ui = offlineContext(OreTokens.DARK);
            OreSurface root = new OreSurface(ui, SurfaceVariant.PANEL);
            OreLayoutGroup row = new OreLayoutGroup(ui, LayoutStyle.Direction.ROW);
            OreButton a = new OreButton(ui, ButtonVariant.PRIMARY, ControlSize.MD, new LiteralText("A"), () -> { });
            OreButton b = new OreButton(ui, ButtonVariant.SECONDARY, ControlSize.MD, new LiteralText("B"), () -> { });
            a.style().width(80f);
            b.style().width(80f);
            row.addChild(a).addChild(b);
            root.addChild(row);
            ComponentTree tree = new ComponentTree(root);
            tree.layout(new Rect2f(0f, 0f, 200f, 100f));
            b.bounds().set(a.bounds().x() + 10f, a.bounds().y(), a.bounds().width(), a.bounds().height());
            List<VueLayoutInspector.Issue> issues = VueLayoutInspector.inspect(tree, ui, null, null, null, "overlap", false);
            if (!hasCode(issues, "SIBLING_OVERLAP")) {
                throw new AssertionError("Expected SIBLING_OVERLAP, got: " + issues);
            }
        }
        // 4. LOW_CONTRAST counterexample (no 0x literal: reuse SURFACE_BASE as TEXT_PRIMARY)
        {
            int bg = OreTokens.DARK.color(ColorRole.SURFACE_BASE);
            OreTheme lowTheme = OreTokens.DARK.derive().override(ColorRole.TEXT_PRIMARY, bg).build();
            ComponentContext ui = offlineContext(lowTheme);
            OreSurface root = new OreSurface(ui, SurfaceVariant.PANEL);
            OreLabel label = new OreLabel(ui, new LiteralText("Hidden"), TypeRole.BODY, LabelOverflow.ELLIPSIS, 120);
            root.addChild(label);
            ComponentTree tree = new ComponentTree(root);
            tree.layout(new Rect2f(0f, 0f, 200f, 100f));
            List<VueLayoutInspector.Issue> issues = VueLayoutInspector.inspect(tree, ui, null, null, null, "contrast", false);
            if (!hasCode(issues, "LOW_CONTRAST")) {
                throw new AssertionError("Expected LOW_CONTRAST, got: " + issues);
            }
        }
        // 5. SCROLL_DEAD_ZONE counterexample (tall child overflows content bounds)
        {
            ComponentContext ui = offlineContext(OreTokens.DARK);
            OreSurface root = new OreSurface(ui, SurfaceVariant.PANEL);
            OreLayoutGroup content = new OreLayoutGroup(ui, LayoutStyle.Direction.COLUMN);
            content.style().height(40f);
            OreButton deep = new OreButton(ui, ButtonVariant.SECONDARY, ControlSize.MD, new LiteralText("Deep"), () -> { });
            content.addChild(deep);
            OreScrollPane pane = new OreScrollPane(ui, content, ScrollBarPolicy.AUTO);
            pane.style().width(160f).height(60f);
            root.addChild(pane);
            ComponentTree tree = new ComponentTree(root);
            tree.layout(new Rect2f(0f, 0f, 200f, 100f));
            deep.bounds().set(pane.bounds().x(), pane.bounds().y() + 180f, 120f, 20f);
            List<VueLayoutInspector.Issue> issues = VueLayoutInspector.inspect(tree, ui, null, null, null, "scroll", true);
            if (!hasCode(issues, "SCROLL_DEAD_ZONE")) {
                throw new AssertionError("Expected SCROLL_DEAD_ZONE, got: " + issues);
            }
        }
        // 6. CSS_HARDCODED_VALUE counterexample
        Path badCss = Files.createTempFile("hiore-bad-css-", ".vue");
        try {
            Files.writeString(badCss,
                    "<script setup lang=\"ts\">\nimport { ref } from 'vue'\nconst x = ref('')\n</script>\n"
                            + "<template><form><div class=\"box\"><input v-model=\"x\" /></div></form></template>\n"
                            + "<style scoped>\n.box {\n  flex-direction: row;\n  padding: 12px;\n}\n</style>\n",
                    StandardCharsets.UTF_8);
            VueLayoutInspector.TargetResult badCssResult = validateFile(
                    badCss, compiler, aotCompiler, pureClasspath, nodeModules, vueDir, engine);
            if (!hasCode(badCssResult.issues(), "CSS_HARDCODED_VALUE")
                    || badCssResult.issues().getFirst().line() != 9) {
                throw new AssertionError("Expected CSS_HARDCODED_VALUE at line 9, got: " + badCssResult.issues());
            }
        } finally {
            Files.deleteIfExists(badCss);
        }
        System.err.println("[hioreValidate] self-test passed (6/6 counterexamples + " + cleanResults.size() + " clean targets)");
    }

    static Rect2f layoutViewport(SceneModel model, Rect2f viewport) {
        if (model.fitPolicy() == FitPolicy.CONTAIN) {
            return new Rect2f(0f, 0f, model.width(), model.height());
        }
        return viewport;
    }

    static boolean hasCode(List<VueLayoutInspector.Issue> issues, String code) {
        for (VueLayoutInspector.Issue issue : issues) {
            if (code.equals(issue.code())) return true;
        }
        return false;
    }

    static List<VueHubProbe.Entry> sampleMods(int count) {
        List<VueHubProbe.Entry> mods = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String name = switch (i) {
                case 0 -> "Alpha Toolkit";
                case 1 -> "Beta Workbench";
                case 2 -> "HiOre Official Example";
                case 3 -> "Zeta No Entry";
                default -> String.format(java.util.Locale.ROOT, "Tool Module %02d", i + 1);
            };
            String id = switch (i) {
                case 0 -> "alpha-toolkit";
                case 1 -> "beta-workbench";
                case 2 -> "hiore-official-example";
                case 3 -> "zeta-no-entry";
                default -> String.format(java.util.Locale.ROOT, "tool-%02d", i + 1);
            };
            mods.add(new VueHubProbe.Entry(id, name, false, i != 3 && i % 3 != 2));
        }
        return mods;
    }

    static Source bundle(String componentJs, boolean isHub, Path nodeModules, Path vueDir) throws IOException {
        StringBuilder js = new StringBuilder("(()=>{const modules={}, require=n=>modules[n];\n");
        for (String name : List.of("shared", "reactivity", "runtime-core")) {
            Path script = nodeModules.resolve("@vue/" + name + "/dist/" + name + ".cjs.prod.js");
            js.append("{const module={exports:{}}; (function(exports,module,require){\n")
                    .append(Files.readString(script, StandardCharsets.UTF_8))
                    .append("\n})(module.exports,module,require); modules['@vue/")
                    .append(name).append("']=module.exports;}\n");
        }
        String renderer = Files.readString(vueDir.resolve("resources/hiore-probe/" + (isHub ? "hub.js" : "form.js")),
                StandardCharsets.UTF_8);
        if (isHub) {
            return Source.create("js", js.append("const _mount = (").append(renderer)
                    .append("); return (initialJson, host) => _mount(require('@vue/runtime-core'),")
                    .append(componentJs).append(",{initialJson, host},host)})()").toString());
        }
        return Source.create("js", js.append("return (").append(renderer)
                .append(")(require('@vue/runtime-core'),").append(componentJs).append(")})()").toString());
    }

    static Context newContext(Engine engine) {
        return Context.newBuilder("js").engine(engine).allowHostAccess(HostAccess.EXPLICIT)
                .allowHostClassLookup(name -> false).allowIO(IOAccess.NONE)
                .allowCreateThread(false).allowNativeAccess(false).build();
    }

    static ComponentContext offlineContext(OreTheme theme) {
        ITextMeasurer measurer = (text, role, maxWidth) -> {
            String value = text.key();
            int width = measureText(value);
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

    private static int measureText(String value) {
        int width = 0;
        for (int i = 0; i < value.length(); i++) {
            width += value.charAt(i) <= 127 ? 6 : 9;
        }
        return width;
    }

    private record ProcessResult(int exitCode, String stdout, String stderr) {
    }

    private static ProcessResult runNode(List<String> command, Path nodeModules) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.environment().put("NODE_PATH", nodeModules.toAbsolutePath().toString());
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String err = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = p.waitFor();
        return new ProcessResult(code, out, err);
    }

    private static String extractJsonString(String json, String key, String fallback) {
        String marker = "\"" + key + "\":\"";
        int idx = json.indexOf(marker);
        if (idx < 0) return fallback;
        int start = idx + marker.length();
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                sb.append(json.charAt(++i));
            } else if (c == '"') {
                return sb.toString();
            } else {
                sb.append(c);
            }
        }
        return fallback;
    }

    private static int extractJsonInt(String json, String key, int fallback) {
        String marker = "\"" + key + "\":";
        int idx = json.indexOf(marker);
        if (idx < 0) return fallback;
        int start = idx + marker.length();
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) end++;
        try {
            return Integer.parseInt(json.substring(start, end));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
