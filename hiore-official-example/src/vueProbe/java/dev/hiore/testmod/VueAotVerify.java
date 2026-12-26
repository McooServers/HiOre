package dev.hiore.testmod;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToggle;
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
import dev.hiore.testmod.generated.PresetAotScene;
import dev.hiore.theme.Border;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Verifies AOT-generated PresetAotScene on a pure Java classpath with zero GraalJS and zero MC. */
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
