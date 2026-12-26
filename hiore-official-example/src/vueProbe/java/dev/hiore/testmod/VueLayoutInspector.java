package dev.hiore.testmod;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreInteractive;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToolCard;
import dev.hiore.components.OreWidget;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.text.TextGeometry;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Border;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.Space;
import dev.hiore.theme.StateStyle;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Shared static-source + runtime layout diagnostics for Vue probes, offline CLI and comparisons. */
final class VueLayoutInspector {
    static final String LAYOUT_PROTOCOL = "hiore.layout/1";
    static final String VALIDATE_PROTOCOL = "hiore.validate/1";

    record SourceRef(String file, int line, int column, String tag, String id, String path) {
    }

    record Issue(String code, String severity, String file, int line, int column,
                 String tag, String id, String path, String scene, String detail, String fix) {
    }

    record TargetResult(String file, boolean ok, int errorCount, int warningCount, List<Issue> issues) {
    }

    private VueLayoutInspector() {
    }

    static List<Issue> inspect(ComponentTree tree, ComponentContext context,
                               Map<OreWidget, SourceRef> refs,
                               Map<OreWidget, String> rawTexts,
                               Map<OreWidget, TypeRole> roles,
                               String scene, boolean interactiveProbes) {
        List<Issue> issues = new ArrayList<>();
        if (tree == null || tree.root() == null) {
            return issues;
        }
        Map<OreWidget, SourceRef> safeRefs = refs == null ? Map.of() : refs;
        Map<OreWidget, String> safeTexts = rawTexts == null ? Map.of() : rawTexts;
        Map<OreWidget, TypeRole> safeRoles = roles == null ? Map.of() : roles;
        OreTheme theme = context.theme();
        Rect2f rootBox = tree.root().bounds();

        visit(tree.root(), tree, context, theme, rootBox, null, safeRefs, safeTexts, safeRoles, scene, issues);

        if (interactiveProbes) {
            checkFocusReachability(tree, safeRefs, scene, issues);
            checkScrollDeadZones(tree.root(), safeRefs, scene, issues);
        }
        return issues;
    }

    private static void visit(OreWidget widget, ComponentTree tree, ComponentContext context, OreTheme theme,
                              Rect2f rootBox, Rect2f scrollClip,
                              Map<OreWidget, SourceRef> refs, Map<OreWidget, String> rawTexts,
                              Map<OreWidget, TypeRole> roles, String scene, List<Issue> issues) {
        if (widget == null) {
            return;
        }
        boolean isContainer = widget instanceof OreLayoutGroup || widget instanceof OreSurface
                || widget instanceof OreScrollPane;
        SourceRef ref = refs.get(widget);
        Rect2f box = widget.bounds();

        if (widget != tree.root() && (ref != null || widget instanceof OreInteractive
                || widget instanceof OreLabel)) {
            if (box.width() <= 0f || box.height() <= 0f) {
                issues.add(issue("ZERO_SIZE", "error", ref, widget, scene,
                        "size=" + fmt(box.width()) + "x" + fmt(box.height()),
                        "检查 flexGrow/width/height 或父容器最小尺寸，确保控件获得正宽高"));
                return;
            }
            if (scrollClip == null && (box.x() < rootBox.x() - 0.5f || box.y() < rootBox.y() - 0.5f
                    || box.right() > rootBox.right() + 0.5f || box.bottom() > rootBox.bottom() + 0.5f)) {
                issues.add(issue("OUT_OF_BOUNDS", "error", ref, widget, scene,
                        "box=" + fmtRect(box) + " root=" + fmtRect(rootBox),
                        "缩小控件宽度/内边距，或启用 FitPolicy.CONTAIN / OreScrollPane"));
            }
        }

        if (isContainer && !(widget instanceof OreScrollPane) && widget.children().size() > 1) {
            checkSiblingOverlap(widget, refs, scene, issues);
        }

        if (widget instanceof OreInteractive interactive && interactive.isEnabled() && box.width() > 0f && box.height() > 0f) {
            float cx = box.x() + box.width() * 0.5f;
            float cy = box.y() + box.height() * 0.5f;
            boolean inVisibleScroll = scrollClip == null || scrollClip.contains(cx, cy);
            if (inVisibleScroll && !(widget instanceof OreScrollPane)) {
                OreWidget hit = tree.root().hitTest(cx, cy);
                if (hit != widget && !isDescendant(hit, widget)) {
                    issues.add(issue("HIT_OCCLUDED", "error", ref, widget, scene,
                            "center=" + fmt(cx) + "," + fmt(cy) + " hit="
                                    + (hit == null ? "null" : hit.getClass().getSimpleName()),
                            "检查遮挡兄弟节点或绝对定位层，确保交互中心未被覆盖"));
                }
            }
        }

        if (widget instanceof OreLabel label) {
            TypeRole role = safeRole(roles, widget, TypeRole.BODY);
            String raw = rawTexts.get(widget);
            if (raw != null && !raw.isEmpty()) {
                float measured = context.textMeasurer().measure(new LiteralText(raw), role, 0f).width();
                if (measured > box.width() + 0.5f) {
                    issues.add(issue("TEXT_TRUNCATED", "warning", ref, widget, scene,
                            "measured=" + fmt(measured) + " available=" + fmt(box.width()),
                            "增大可用宽度、缩短文案或改用 LabelOverflow.WRAP"));
                }
            } else if (!label.lines().isEmpty() && label.lines().getLast().endsWith(TextGeometry.ELLIPSIS)) {
                issues.add(issue("TEXT_TRUNCATED", "warning", ref, widget, scene,
                        "ellipsized=\"" + label.lines().getLast() + "\" available=" + fmt(box.width()),
                        "增大可用宽度、缩短文案或改用 LabelOverflow.WRAP"));
            }
            if (raw == null || !raw.isBlank()) {
                ColorRole bgRole = widget.parent() instanceof OreToolCard ? ColorRole.SURFACE_CARD : ColorRole.SURFACE_BASE;
                checkContrast(ref, widget, scene, theme.color(theme.type(role).color()), theme.color(bgRole), true, issues);
            }
        } else if (widget instanceof OreButton button) {
            String raw = rawTexts.get(widget);
            if (raw != null && !raw.isEmpty()) {
                float avail = box.width() - theme.space(Space.XS) * Border.THICK.value();
                float measured = context.textMeasurer().measure(new LiteralText(raw), TypeRole.LABEL, 0f).width();
                if (measured > avail + 0.5f) {
                    issues.add(issue("TEXT_TRUNCATED", "warning", ref, widget, scene,
                            "measured=" + fmt(measured) + " available=" + fmt(avail),
                            "增大按钮宽度或缩短按钮文案"));
                }
            }
            if (button.isEnabled()) {
                StateStyle st = theme.state(button.variant(), ControlState.DEFAULT);
                ColorRole bgRole = button.variant() == ButtonVariant.GHOST
                        && !theme.buttonAppearance().drawsSurface(ButtonVariant.GHOST, ControlState.DEFAULT)
                        ? ColorRole.SURFACE_BASE : st.background();
                checkContrast(ref, widget, scene, theme.color(st.text()), theme.color(bgRole), true, issues);
            }
        } else if (widget instanceof OreTextField input) {
            float tw = input.textWidth();
            float cw = input.contentWidth();
            if (tw > cw + 0.5f) {
                float caretX = input.caretVisibleX();
                float maxCaret = cw - Border.HAIRLINE.value();
                if (caretX < -0.5f || caretX > maxCaret + 0.5f) {
                    issues.add(issue("CARET_OUT_OF_VIEW", "error", ref, widget, scene,
                            "caretX=" + fmt(caretX) + " contentWidth=" + fmt(cw),
                            "确保 update() 在布局后调用 refreshDisplay() 更新 scrollX"));
                } else {
                    issues.add(issue("TEXT_SCROLLED", "info", ref, widget, scene,
                            "textWidth=" + fmt(tw) + " contentWidth=" + fmt(cw) + " scrollX=" + fmt(input.scrollOffset()),
                            "长文本已在内容区内水平裁剪滚动，可按需放宽输入框宽度"));
                }
            }
            if (input.isEnabled()) {
                checkContrast(ref, widget, scene, theme.color(ColorRole.TEXT_PRIMARY),
                        theme.color(ColorRole.SURFACE_SUNKEN), true, issues);
            }
        }

        if (widget instanceof OreToolCard) {
            // Do not flag internal absolute-positioned card children as overlapping or out-of-bounds siblings.
            return;
        }
        Rect2f nextScrollClip = widget instanceof OreScrollPane pane ? pane.bounds() : scrollClip;
        for (OreWidget child : widget.children()) {
            visit(child, tree, context, theme, rootBox, nextScrollClip, refs, rawTexts, roles, scene, issues);
        }
    }

    private static void checkSiblingOverlap(OreWidget parent, Map<OreWidget, SourceRef> refs,
                                            String scene, List<Issue> issues) {
        List<OreWidget> children = parent.children();
        for (int i = 0; i < children.size(); i++) {
            OreWidget a = children.get(i);
            if (a.style().position() == LayoutStyle.Position.ABSOLUTE) continue;
            Rect2f ba = a.bounds();
            if (ba.width() <= 0f || ba.height() <= 0f) continue;
            for (int j = i + 1; j < children.size(); j++) {
                OreWidget b = children.get(j);
                if (b.style().position() == LayoutStyle.Position.ABSOLUTE) continue;
                Rect2f bb = b.bounds();
                if (bb.width() <= 0f || bb.height() <= 0f) continue;
                float ox = Math.min(ba.right(), bb.right()) - Math.max(ba.x(), bb.x());
                float oy = Math.min(ba.bottom(), bb.bottom()) - Math.max(ba.y(), bb.y());
                if (ox > 0.5f && oy > 0.5f) {
                    SourceRef ref = refs.get(b) != null ? refs.get(b) : refs.get(a);
                    issues.add(issue("SIBLING_OVERLAP", "error", ref, b, scene,
                            "overlap=" + fmt(ox) + "x" + fmt(oy) + " a=" + fmtRect(ba) + " b=" + fmtRect(bb),
                            "检查兄弟节点的宽高/负边距/gap，避免非绝对定位元素重叠"));
                }
            }
        }
    }

    private static void checkContrast(SourceRef ref, OreWidget widget, String scene,
                                      int fg, int bg, boolean normalText, List<Issue> issues) {
        float ratio = ColorMath.contrastRatio(fg, bg);
        if (ratio < 3.0f) {
            issues.add(issue("LOW_CONTRAST", "error", ref, widget, scene,
                    "ratio=" + fmt(ratio) + " fg=#" + String.format(Locale.ROOT, "%08X", fg)
                            + " bg=#" + String.format(Locale.ROOT, "%08X", bg),
                    "提高前景色与背景色对比度（至少 >= 3.0，正文推荐 >= 4.5）"));
        } else if (normalText && ratio < 4.5f) {
            issues.add(issue("LOW_CONTRAST", "warning", ref, widget, scene,
                    "ratio=" + fmt(ratio) + " fg=#" + String.format(Locale.ROOT, "%08X", fg)
                            + " bg=#" + String.format(Locale.ROOT, "%08X", bg),
                    "正文/标签对比度建议提升至 >= 4.5"));
        }
    }

    private static void checkFocusReachability(ComponentTree tree, Map<OreWidget, SourceRef> refs,
                                               String scene, List<Issue> issues) {
        List<OreWidget> expected = new ArrayList<>();
        collectFocusable(tree.root(), null, expected);
        if (expected.isEmpty()) {
            return;
        }
        OreWidget previous = tree.focused();
        Set<OreWidget> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        tree.clearFocus();
        int maxSteps = expected.size() + 12;
        for (int i = 0; i < maxSteps; i++) {
            tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0f, 0f, KeyCodes.TAB, 0, 0));
            OreWidget current = tree.focused();
            if (current != null) {
                visited.add(current);
            }
            if (visited.containsAll(expected)) {
                break;
            }
        }
        for (OreWidget widget : expected) {
            if (!visited.contains(widget)) {
                SourceRef ref = refs.get(widget);
                issues.add(issue("FOCUS_UNREACHABLE", "error", ref, widget, scene,
                        "widget=" + widget.getClass().getSimpleName(),
                        "检查控件是否被禁用/隔离或父容器拦截了焦点遍历"));
            }
        }
        tree.clearFocus();
        if (previous != null) {
            for (int i = 0; i < maxSteps; i++) {
                tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0f, 0f, KeyCodes.TAB, 0, 0));
                if (tree.focused() == previous) {
                    break;
                }
            }
        }
    }

    private static void collectFocusable(OreWidget widget, Rect2f scrollClip, List<OreWidget> out) {
        if (widget == null || widget.isQuarantined()) {
            return;
        }
        if (widget instanceof OreScrollPane pane) {
            for (OreWidget child : pane.children()) {
                collectFocusable(child, pane.bounds(), out);
            }
            return;
        }
        if (widget.isFocusable()) {
            Rect2f box = widget.bounds();
            boolean visible = box.width() > 0f && box.height() > 0f
                    && (scrollClip == null || scrollClip.intersects(box));
            if (visible) {
                out.add(widget);
            }
        }
        for (OreWidget child : widget.children()) {
            collectFocusable(child, scrollClip, out);
        }
    }

    private static void checkScrollDeadZones(OreWidget widget, Map<OreWidget, SourceRef> refs,
                                             String scene, List<Issue> issues) {
        if (widget == null) {
            return;
        }
        if (widget instanceof OreScrollPane pane) {
            OreWidget content = pane.content();
            if (content != null) {
                float childBottom = maxChildBottom(content);
                float contentH = Math.max(content.bounds().height(), childBottom - content.bounds().y());
                float viewH = pane.bounds().height();
                if (contentH > viewH + 0.5f) {
                    float expectedMax = contentH - viewH;
                    float prev = pane.scrollY();
                    pane.scrollBy(expectedMax + 100f);
                    float reached = pane.scrollY();
                    pane.scrollBy(prev - reached);
                    if (reached + 1.0f < expectedMax) {
                        issues.add(issue("SCROLL_DEAD_ZONE", "error", refs.get(pane), pane, scene,
                                "reached=" + fmt(reached) + " expectedMax=" + fmt(expectedMax),
                                "检查 OreScrollPane 内容高度测量与 minHeight 同步，确保底部可达"));
                    }
                }
            }
        }
        for (OreWidget child : widget.children()) {
            checkScrollDeadZones(child, refs, scene, issues);
        }
    }

    private static float maxChildBottom(OreWidget widget) {
        float max = widget.bounds().bottom();
        for (OreWidget child : widget.children()) {
            if (child.bounds().height() > 0f) {
                max = Math.max(max, maxChildBottom(child));
            }
        }
        return max;
    }

    private static boolean isDescendant(OreWidget node, OreWidget ancestor) {
        OreWidget current = node;
        while (current != null) {
            if (current == ancestor) return true;
            current = current.parent();
        }
        return false;
    }

    private static TypeRole safeRole(Map<OreWidget, TypeRole> roles, OreWidget widget, TypeRole fallback) {
        TypeRole role = roles.get(widget);
        return role == null ? fallback : role;
    }

    private static Issue issue(String code, String severity, SourceRef ref, OreWidget widget,
                               String scene, String detail, String fix) {
        String file = ref == null ? "" : ref.file();
        int line = ref == null ? 0 : ref.line();
        int column = ref == null ? 0 : ref.column();
        String tag = ref == null ? widget.getClass().getSimpleName() : ref.tag();
        String id = ref == null ? "" : ref.id();
        String path = ref == null ? widget.getClass().getSimpleName() : ref.path();
        return new Issue(code, severity, file, line, column, tag, id, path, scene, detail, fix);
    }

    static int countSeverity(List<Issue> issues, String severity) {
        int count = 0;
        for (Issue issue : issues) {
            if (severity.equals(issue.severity())) count++;
        }
        return count;
    }

    static String layoutReportJson(List<Issue> issues, int revision, int scale) {
        int errors = countSeverity(issues, "error");
        StringBuilder sb = new StringBuilder(256);
        sb.append("{\"protocol\":").append(json(LAYOUT_PROTOCOL))
                .append(",\"revision\":").append(revision)
                .append(",\"scale\":").append(scale)
                .append(",\"errorCount\":").append(errors)
                .append(",\"issues\":[");
        appendIssues(sb, issues);
        return sb.append("]}").toString();
    }

    static String validateReportJson(List<TargetResult> targets) {
        int totalErrors = 0;
        int totalWarnings = 0;
        for (TargetResult t : targets) {
            totalErrors += t.errorCount();
            totalWarnings += t.warningCount();
        }
        StringBuilder sb = new StringBuilder(512);
        sb.append("{\"protocol\":").append(json(VALIDATE_PROTOCOL))
                .append(",\"ok\":").append(totalErrors == 0)
                .append(",\"errorCount\":").append(totalErrors)
                .append(",\"warningCount\":").append(totalWarnings)
                .append(",\"targets\":[");
        for (int i = 0; i < targets.size(); i++) {
            if (i > 0) sb.append(',');
            TargetResult t = targets.get(i);
            sb.append("{\"file\":").append(json(t.file()))
                    .append(",\"ok\":").append(t.ok())
                    .append(",\"errorCount\":").append(t.errorCount())
                    .append(",\"warningCount\":").append(t.warningCount())
                    .append(",\"issues\":[");
            appendIssues(sb, t.issues());
            sb.append("]}");
        }
        return sb.append("]}").toString();
    }

    static String formatHuman(List<TargetResult> targets) {
        StringBuilder sb = new StringBuilder();
        for (TargetResult t : targets) {
            sb.append(t.ok() ? "[OK] " : "[FAIL] ").append(t.file())
                    .append(" (errors=").append(t.errorCount())
                    .append(", warnings=").append(t.warningCount()).append(")\n");
            for (Issue issue : t.issues()) {
                sb.append("  ").append(issue.severity().toUpperCase(Locale.ROOT)).append(' ')
                        .append(issue.code()).append(" [").append(issue.scene()).append("] ")
                        .append(issue.file()).append(':').append(issue.line()).append(':').append(issue.column())
                        .append(' ').append(issue.path()).append(" | ").append(issue.detail())
                        .append(" -> ").append(issue.fix()).append('\n');
            }
        }
        return sb.toString();
    }

    private static void appendIssues(StringBuilder sb, List<Issue> issues) {
        for (int i = 0; i < issues.size(); i++) {
            if (i > 0) sb.append(',');
            Issue issue = issues.get(i);
            sb.append("{\"code\":").append(json(issue.code()))
                    .append(",\"severity\":").append(json(issue.severity()))
                    .append(",\"file\":").append(json(issue.file()))
                    .append(",\"line\":").append(issue.line())
                    .append(",\"column\":").append(issue.column())
                    .append(",\"tag\":").append(json(issue.tag()))
                    .append(",\"id\":").append(json(issue.id()))
                    .append(",\"path\":").append(json(issue.path()))
                    .append(",\"scene\":").append(json(issue.scene()))
                    .append(",\"detail\":").append(json(issue.detail()))
                    .append(",\"fix\":").append(json(issue.fix()))
                    .append('}');
        }
    }

    static String fmt(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String fmtRect(Rect2f r) {
        return fmt(r.x()) + "," + fmt(r.y()) + "," + fmt(r.width()) + "," + fmt(r.height());
    }

    static String json(String value) {
        if (value == null) return "\"\"";
        StringBuilder sb = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }
}
