package dev.hiore.testmod;

import dev.hiore.components.ComponentTree;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.IWidgetFactory;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.OreTheme;
import java.util.ArrayList;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IInputEvent.Kind;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.theme.Border;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;
import org.graalvm.polyglot.Value;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/** Nested form probe. Vue owns values, the native text field retains caret and IME state. */
final class VueFormProbe {
    private static final String LONG_SAMPLE = "长文本裁剪与滚动跟随测试-HiOreTextField-0123456789ABCDEF";
    private final Value app;
    private ComponentContext context;
    private final Value[] fields;
    private final String[] last;
    private List<OreWidget> nodes;
    private int ticks;
    private int waiting;
    private boolean longTextReady;

    VueFormProbe(Value app) {
        this.app = app;
        Value array = app.getMember("fields");
        fields = new Value[Math.toIntExact(array.getArraySize())];
        last = new String[fields.length];
        for (int i = 0; i < fields.length; i++) fields[i] = array.getArrayElement(i);
    }

    OreTheme theme() {
        return switch (app.getMember("theme").asString()) {
            case "ore" -> OreTokens.DARK;
            case "modern" -> OreTokens.MODERN;
            case "soft" -> OreTokens.SOFT;
            default -> throw new IllegalArgumentException("invalid form theme");
        };
    }

    SceneModel scene() {
        SceneModel content = content();
        // Use the host's text-input factory for later rebuilds without exposing adapter internals.
        IWidgetFactory<OreWidget> factory = new IWidgetFactory<>() {
            private OreWidget staging;

            @Override
            public OreWidget create(ComponentContext ctx) {
                if (staging == null || staging.children().isEmpty()) {
                    context = ctx;
                    staging = content.instantiate(ctx).root();
                }
                OreWidget child = staging.children().getFirst();
                staging.removeChild(child);
                return child;
            }
        };
        return new SceneModel(SizeToken.TABVIEW_DEFAULT_WIDTH, SizeToken.PANEL_MIN_WIDTH,
                theme(), Space.MD, Space.SM, java.util.Collections.nCopies(fields.length, factory));
    }

    private SceneModel content() {
        var builder = SceneBuilder.create(SizeToken.TABVIEW_DEFAULT_WIDTH, SizeToken.PANEL_MIN_WIDTH)
                .padding(Space.MD).gap(Space.SM);
        for (int i = 0; i < fields.length; i++) {
            int slot = i;
            Value node = fields[i];
            last[i] = node.getMember("text").asString();
            switch (node.getMember("type").asString()) {
                case "label" -> builder.label(last[i], node.hasMember("role") ? TypeRole.TITLE : TypeRole.BODY,
                        LabelOverflow.ELLIPSIS);
                case "input" -> {
                    last[i] = node.getMember("value").asString();
                    builder.textField(last[i]);
                }
                case "toggle" -> builder.toggle(node.getMember("value").asBoolean(),
                        on -> app.invokeMember("event", slot, on));
                case "button" -> builder.button(last[i], node.hasMember("variant"), () -> {
                    flushText();
                    app.invokeMember("event", slot, true);
                });
                default -> throw new IllegalStateException("Unknown form node");
            }
        }
        return builder.build();
    }

    VueFormProbe replace(Value candidate, ComponentTree tree) {
        var next = new VueFormProbe(candidate);
        next.theme();
        next.context = context;
        var staging = next.content().instantiate(context).root();
        var children = new ArrayList<>(staging.children());
        for (int i = 0; i < next.fields.length; i++) {
            Value field = next.fields[i];
            if (!field.hasMember("id")) continue;
            String id = field.getMember("id").asString();
            for (int k = 0; k < fields.length; k++) {
                if (!fields[k].hasMember("id") || !fields[k].getMember("id").asString().equals(id)) continue;
                if (nodes.get(k) instanceof OreTextField input && children.get(i) instanceof OreTextField) {
                    candidate.invokeMember("event", i, input.text());
                    children.set(i, input);
                } else if (nodes.get(k) instanceof OreToggle toggle && children.get(i) instanceof OreToggle) {
                    candidate.invokeMember("event", i, toggle.isOn());
                }
                break;
            }
        }
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i) instanceof OreTextField input) next.last[i] = input.text();
            if (children.get(i) instanceof OreToggle) next.fields[i].getMember("value").asBoolean();
        }
        var root = tree.root();
        if (!children.contains(tree.focused())) tree.clearFocus();
        next.bind(root, children);
        tree.invalidate();
        return next;
    }

    int controlCount() {
        return fields.length;
    }

    boolean longTextReady() {
        return longTextReady;
    }

    List<VueLayoutInspector.Issue> inspect(ComponentTree tree, String scene, boolean interactiveProbes) {
        Map<OreWidget, VueLayoutInspector.SourceRef> refs = new IdentityHashMap<>();
        Map<OreWidget, String> rawTexts = new IdentityHashMap<>();
        Map<OreWidget, TypeRole> roles = new IdentityHashMap<>();
        String file = app.hasMember("file") ? app.getMember("file").asString() : "";
        Value locs = app.hasMember("locations") ? app.getMember("locations") : null;
        boolean hasLocs = locs != null && locs.hasArrayElements() && locs.getArraySize() == fields.length;
        for (int i = 0; i < fields.length; i++) {
            Value field = fields[i];
            Value loc = hasLocs ? locs.getArrayElement(i) : null;
            int line = loc != null ? loc.getMember("line").asInt() : 0;
            int column = loc != null ? loc.getMember("column").asInt() : 0;
            String tag = loc != null ? loc.getMember("tag").asString() : field.getMember("type").asString();
            String id = field.hasMember("id") ? field.getMember("id").asString() : "";
            String path = controlPath(loc, tag, id, i);
            var widget = nodes.get(i);
            refs.put(widget, new VueLayoutInspector.SourceRef(file, line, column, tag, id, path));
            if (widget instanceof OreLabel) {
                rawTexts.put(widget, last[i]);
                roles.put(widget, field.hasMember("role") ? TypeRole.TITLE : TypeRole.BODY);
            } else if (widget instanceof OreButton) {
                rawTexts.put(widget, last[i]);
                roles.put(widget, TypeRole.LABEL);
            }
        }
        return VueLayoutInspector.inspect(tree, context, refs, rawTexts, roles, scene, interactiveProbes);
    }

    String layoutReportJson(ComponentTree tree, int revision, int scale) {
        return VueLayoutInspector.layoutReportJson(inspect(tree, "runtime", false), revision, scale);
    }

    private static String controlPath(Value loc, String tag, String id, int index) {
        StringBuilder sb = new StringBuilder("form");
        if (loc != null && loc.hasMember("groups")) {
            Value groups = loc.getMember("groups");
            for (int g = 0; g < groups.getArraySize(); g++) {
                sb.append(" > ").append(groups.getArrayElement(g).asString());
            }
        }
        sb.append(" > ").append(tag).append('#').append(id.isEmpty() ? index : id);
        return sb.toString();
    }

    void bind(OreWidget root, List<OreWidget> children) {
        if (children.size() != fields.length) throw new IllegalStateException("form shape mismatch");
        nodes = List.copyOf(children);
        for (var child : List.copyOf(root.children())) root.removeChild(child);
        attach(root, app.getMember("layout"), false);
        System.out.println("[Vue] Preset.vue ready fields=" + fields.length);
    }

    private void attach(OreWidget parent, Value layout, boolean row) {
        for (int i = 0; i < layout.getArraySize(); i++) {
            Value item = layout.getArrayElement(i);
            OreWidget child;
            if (item.isNumber()) {
                child = nodes.get(item.asInt());
                if (child instanceof OreButton button) button.setEnabled(enabled(fields[item.asInt()]));
                if (child.parent() != null) child.parent().removeChild(child);
            } else {
                boolean horizontal = item.getMember("direction").asString().equals("row");
                var direction = horizontal ? LayoutStyle.Direction.ROW : LayoutStyle.Direction.COLUMN;
                child = new OreLayoutGroup(context, direction).gap(Space.SM);
                attach(child, item.getMember("children"), horizontal);
            }
            if (row && (child instanceof OreButton || child instanceof OreLayoutGroup)) child.style().flexGrow(1);
            parent.addChild(child);
        }
    }

    private void flushText() {
        for (int i = 0; i < fields.length; i++) {
            if (nodes.get(i) instanceof OreTextField input) {
                String value = input.text();
                if (!value.equals(last[i])) {
                    app.invokeMember("event", i, value);
                    last[i] = value;
                }
            }
        }
    }

    private static boolean enabled(Value node) {
        return !node.hasMember("disabled") || (node.getMember("disabled").isBoolean()
                && !node.getMember("disabled").asBoolean());
    }

    void sync(ComponentTree tree) {
        flushText();
        for (int i = 0; i < fields.length; i++) {
            var widget = nodes.get(i);
            if (widget instanceof OreButton button) {
                boolean active = enabled(fields[i]);
                if (!active && tree.focused() == button) tree.clearFocus();
                if (button.isEnabled() != active) button.setEnabled(active);
            }
            if (widget instanceof OreToggle toggle) {
                boolean value = fields[i].getMember("value").asBoolean();
                if (toggle.isOn() != value) toggle.setOn(value);
                continue;
            }
            String next = fields[i].getMember(widget instanceof OreTextField ? "value" : "text").asString();
            if (next.equals(last[i])) continue;
            last[i] = next;
            if (widget instanceof OreTextField field) field.setText(next);
            if (widget instanceof OreLabel label) label.setText(new LiteralText(next));
            if (widget instanceof OreButton button) button.setText(new LiteralText(next));
        }
    }

    private OreWidget control(String id) {
        for (int i = 0; i < fields.length; i++) {
            if (fields[i].hasMember("id") && fields[i].getMember("id").asString().equals(id)) return nodes.get(i);
        }
        throw new IllegalStateException("Missing control " + id);
    }

    private OreWidget button(boolean primary) {
        for (int i = 0; i < fields.length; i++) {
            if (nodes.get(i) instanceof OreButton && fields[i].hasMember("variant") == primary) return nodes.get(i);
        }
        throw new IllegalStateException("Missing button primary=" + primary);
    }

    private boolean hasLabel(String text) {
        for (int i = 0; i < fields.length; i++) {
            if (nodes.get(i) instanceof OreLabel && last[i].equals(text)) return true;
        }
        return false;
    }

    void verifyRemoved(ComponentTree tree) {
        if (hasLabel("Extra") || tree.focused() != control("name")
                || !hasLabel("预览 星河 Alpha · 已停用")) throw new IllegalStateException("removal lost state");
    }

    private int refreshedTicks;

    boolean verifyRefresh(ComponentTree tree) {
        if (refreshedTicks >= 8) {
            if (refreshedTicks++ == 8) button(false).keyPressed(KeyCodes.SPACE, 0);
            if (refreshedTicks < 20) return false;
            if (button(true).isFocusable() || !hasLabel("尚未保存")) throw new IllegalStateException("reset save state");
            return true;
        }
        if (!hasLabel("实时预览") || !hasLabel("预览 星河 Alpha · 已停用")
                || tree.focused() != control("name")) throw new IllegalStateException("preview state lost");
        if (++refreshedTicks == 1) button(true).keyPressed(KeyCodes.SPACE, 0);
        if (refreshedTicks < 8) return false;
        if (!hasLabel("已保存  星河 Alpha · 已停用")) throw new IllegalStateException("stale handler");
        for (var action : List.of(button(true), button(false))) {
            var box = action.bounds();
            if (box.width() <= 0 || tree.root().hitTest(box.x() + box.width() / 2, box.y() + box.height() / 2) != action) {
                throw new IllegalStateException("button hit test");
            }
        }
        return false;
    }

    boolean verify(ComponentTree tree, IntPredicate type) {
        var input = (OreTextField) control("name");
        var toggle = (OreToggle) control("enabled");
        // Cold startup can run several screen ticks before the first native field update.
        if ((ticks == 7 || ticks == 22) && input.text().isEmpty() && waiting++ < 60) return false;
        switch (++ticks) {
            case 4 -> {
                tree.clearFocus();
                var save = (OreButton) button(true);
                var bounds = save.bounds();
                if (save.isEnabled() || save.isFocusable() || save.keyPressed(KeyCodes.SPACE, 0)
                        || save.pointerDown(bounds.x() + Space.XS.value(), bounds.y() + Space.XS.value())) {
                    throw new IllegalStateException("disabled save accepted input");
                }
                for (var expected : List.of(input, toggle, button(false))) {
                    tree.dispatch(new InputEvent(Kind.KEY_DOWN, 0, 0, KeyCodes.TAB, 0, 0));
                    if (tree.focused() != expected) throw new IllegalStateException("Tab order " + expected);
                }
                tree.dispatch(new InputEvent(Kind.KEY_DOWN, 0, 0, KeyCodes.TAB, 1, 0));
                if (tree.focused() != toggle) throw new IllegalStateException("reverse Tab");
                tree.clearFocus();
            }
            case 5, 20 -> {
                waiting = 0;
                var b = input.bounds();
                float x = b.x() + Space.XS.value();
                float y = b.y() + Space.XS.value();
                tree.dispatch(new InputEvent(Kind.POINTER_DOWN, x, y, 0, 0, 0));
                tree.dispatch(new InputEvent(Kind.POINTER_UP, x, y, 0, 0, 0));
                "星河 Alpha".codePoints().forEach(cp -> {
                    if (!type.test(cp)) throw new IllegalStateException("Screen rejected character " + cp);
                });
            }
            case 8, 23 -> {
                if (!input.text().equals("星河 Alpha") || tree.focused() != input) throw new IllegalStateException("typing length=" + input.text().length() + " focused=" + (tree.focused() == input));
                toggle.keyPressed(KeyCodes.SPACE, 0);
            }
            case 10, 25 -> {
                if (!button(true).keyPressed(KeyCodes.SPACE, 0)) throw new IllegalStateException("save still disabled");
            }
            case 12, 27 -> {
                if (toggle.isOn() || !hasLabel("预览 星河 Alpha · 已停用")
                        || !hasLabel("已保存  星河 Alpha · 已停用")) throw new IllegalStateException("save");
            }
            case 14 -> button(false).keyPressed(KeyCodes.SPACE, 0);
            case 17 -> {
                if (button(true).isFocusable() || !toggle.isOn() || !input.text().isEmpty() || !hasLabel("尚未保存")) {
                    throw new IllegalStateException("reset");
                }
            }
            case 28 -> {
                var b = input.bounds();
                float x = b.x() + Space.XS.value();
                float y = b.y() + Space.XS.value();
                tree.dispatch(new InputEvent(Kind.POINTER_DOWN, x, y, 0, 0, 0));
                tree.dispatch(new InputEvent(Kind.POINTER_UP, x, y, 0, 0, 0));
                input.setText(LONG_SAMPLE);
            }
            case 31 -> {
                if (!input.text().equals(LONG_SAMPLE) || input.scrollOffset() <= 0f) {
                    throw new IllegalStateException("long text scroll offset=" + input.scrollOffset()
                            + " textWidth=" + input.textWidth() + " contentWidth=" + input.contentWidth());
                }
                float caretX = input.caretVisibleX();
                if (caretX < -0.5f || caretX > input.contentWidth() - Border.HAIRLINE.value() + 0.5f) {
                    throw new IllegalStateException("caret out of view " + caretX);
                }
                var b = input.bounds();
                float y = b.y() + b.height() * 0.5f;
                tree.dispatch(new InputEvent(Kind.POINTER_DOWN, b.x() + b.width() * 0.2f, y, 0, 0, 0));
                tree.dispatch(new InputEvent(Kind.POINTER_MOVE, b.x() + b.width() * 0.7f, y, 0, 0, 0));
                tree.dispatch(new InputEvent(Kind.POINTER_UP, b.x() + b.width() * 0.7f, y, 0, 0, 0));
            }
            case 33 -> {
                if (!input.hasSelection()) {
                    throw new IllegalStateException("expected native selection after drag");
                }
                List<VueLayoutInspector.Issue> issues = inspect(tree, "long-text", false);
                boolean hasScrolled = false;
                for (VueLayoutInspector.Issue issue : issues) {
                    if ("error".equals(issue.severity())) {
                        throw new IllegalStateException("layout error " + issue);
                    }
                    if ("TEXT_SCROLLED".equals(issue.code()) && "name".equals(issue.id())) {
                        hasScrolled = true;
                    }
                }
                if (!hasScrolled) {
                    throw new IllegalStateException("expected TEXT_SCROLLED diagnostic for input#name");
                }
                longTextReady = true;
            }
            case 35 -> {
                longTextReady = false;
                input.setText("星河 Alpha");
            }
            case 38 -> {
                if (!input.text().equals("星河 Alpha") || input.scrollOffset() != 0f
                        || input.hasSelection() || !hasLabel("预览 星河 Alpha · 已停用")) {
                    throw new IllegalStateException("restore short text");
                }
                if (!button(true).keyPressed(KeyCodes.SPACE, 0)) {
                    throw new IllegalStateException("restore save disabled");
                }
            }
            case 40 -> {
                if (!hasLabel("已保存  星河 Alpha · 已停用")) {
                    throw new IllegalStateException("restore save label");
                }
                for (VueLayoutInspector.Issue issue : inspect(tree, "restore", false)) {
                    if ("error".equals(issue.severity())) {
                        throw new IllegalStateException("layout error after restore " + issue);
                    }
                }
            }
            default -> { }
        }
        if (!tree.failures().isEmpty()) throw new IllegalStateException("native form failure " + tree.failures());
        return ticks >= 42;
    }
}
