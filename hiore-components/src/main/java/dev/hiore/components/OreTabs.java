package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.anim.ScrollPhysics;
import dev.hiore.core.anim.Spring;
import dev.hiore.core.text.TextGeometry;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Motion;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntConsumer;

public final class OreTabs extends OreInteractive {
    public enum TabPlacement {
        TOP, BOTTOM, LEFT, RIGHT;

        public boolean vertical() {
            return this == LEFT || this == RIGHT;
        }
    }

    public enum TabSizing {
        EQUAL, AUTO, FIXED
    }

    public enum TabTextOrientation {
        HORIZONTAL, VERTICAL
    }

    public record Tab(IText label, IconKey icon, boolean closeable) {
        public Tab {
            Objects.requireNonNull(label, "label");
        }

        public static Tab of(IText label) {
            return new Tab(label, null, false);
        }

        public static Tab of(IText label, IconKey icon) {
            return new Tab(label, icon, false);
        }
    }

    public record TabMetrics(int width, int height, int iconSize, int gap) {
        public TabMetrics {
            if (width <= 0 || height <= 0) {
                throw new IllegalArgumentException("tab width and height must be positive");
            }
            if (iconSize <= 0 || gap < 0) {
                throw new IllegalArgumentException("icon size must be positive and gap non-negative");
            }
        }

        public static TabMetrics fixed(int width, int height) {
            return new TabMetrics(width, height, SizeToken.ICON_MD.value(), Space.XS.value());
        }

        public static TabMetrics fixed(SizeToken width, SizeToken height) {
            return fixed(width.value(), height.value());
        }

        public TabMetrics withIconSize(SizeToken size) {
            return new TabMetrics(width, height, size.value(), gap);
        }

        public TabMetrics withGap(Space space) {
            return new TabMetrics(width, height, iconSize, space.value());
        }
    }

    private static final int PAD_X = Space.SM.value();
    private static final int PAD_Y = Space.XS.value();
    private static final int CLOSE_SIZE = SizeToken.ICON_SM.value();
    private static final int ADD_SIZE = SizeToken.CONTROL_HEIGHT_MD.value();
    private static final int SCROLL_STEP = Space.XL.value();

    private static final class Glyph {
        private final LiteralText text;
        private final TextMetrics metrics;

        private Glyph(LiteralText text, TextMetrics metrics) {
            this.text = text;
            this.metrics = metrics;
        }
    }

    private static final class Visual {
        private String resolved = "\u0000";
        private int naturalWidth;
        private int naturalGlyphCount;
        private int cachedLength = -1;
        private int cachedBudget = Integer.MIN_VALUE;
        private boolean cachedCloseable;
        private TabTextOrientation cachedOrientation;
        private LiteralText display = new LiteralText("");
        private TextMetrics displayMetrics;
        private List<Glyph> glyphs = List.of();
        private int iconSize;
    }

    private final TabPlacement placement;
    private final List<Tab> tabs = new ArrayList<>();
    private final List<Visual> visuals = new ArrayList<>();
    private TabSizing sizing = TabSizing.EQUAL;
    private TabTextOrientation textOrientation = TabTextOrientation.HORIZONTAL;
    private TabMetrics metrics = new TabMetrics(SizeToken.TAB_WIDTH_MD.value(),
            SizeToken.TAB_HEIGHT.value(), SizeToken.ICON_MD.value(), Space.XS.value());
    private boolean scrollable = true;
    private boolean addButtonVisible;
    private int selected;
    private final ScrollPhysics scrollPhysics = new ScrollPhysics();
    private int hoveredTab = -1;
    private boolean addHover;
    private final Spring indicatorStart = new Spring();
    private final Spring indicatorLength = new Spring();
    private boolean indicatorReady;
    private IntConsumer onSelect;
    private IntConsumer onClose;
    private Runnable onAdd;

    public OreTabs(ComponentContext context, Orientation orientation, List<IText> labels) {
        this(context, orientation == Orientation.HORIZONTAL ? TabPlacement.TOP : TabPlacement.LEFT,
                toTabs(labels));
        scrollable = false;
        sizing = TabSizing.EQUAL;
    }

    public OreTabs(ComponentContext context, TabPlacement placement, List<Tab> tabs) {
        super(context);
        this.placement = Objects.requireNonNull(placement, "placement");
        this.tabs.addAll(Objects.requireNonNull(tabs, "tabs"));
        style().direction(placement.vertical() ? LayoutStyle.Direction.ROW : LayoutStyle.Direction.COLUMN);
        style().width(placement.vertical() ? metrics.width() : SizeToken.SLIDER_WIDTH.value())
                .height(placement.vertical() ? SizeToken.VERTICAL_STRIP_HEIGHT.value() : metrics.height());
    }

    private static List<Tab> toTabs(List<IText> labels) {
        List<Tab> result = new ArrayList<>(labels.size());
        for (IText label : labels) {
            result.add(Tab.of(label));
        }
        return result;
    }

    public TabPlacement placement() {
        return placement;
    }

    public int selected() {
        return selected;
    }

    public int tabCount() {
        return tabs.size();
    }

    public Tab tab(int index) {
        return tabs.get(index);
    }

    public List<Tab> tabs() {
        return List.copyOf(tabs);
    }

    public TabSizing sizing() {
        return sizing;
    }

    public TabTextOrientation textOrientation() {
        return textOrientation;
    }

    public TabMetrics metrics() {
        return metrics;
    }

    public void addTab(Tab tab) {
        tabs.add(Objects.requireNonNull(tab, "tab"));
        if (tabs.size() == 1) {
            selected = 0;
        }
        markDirty();
    }

    public void removeTab(int index) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        tabs.remove(index);
        hoveredTab = -1;
        addHover = false;
        if (tabs.isEmpty()) {
            selected = 0;
        } else if (selected >= tabs.size()) {
            selected = tabs.size() - 1;
        }
        scrollPhysics.stopAt(0f);
        markDirty();
    }

    private boolean animatedIndicator() {
        return context.theme().formAppearance() == FormAppearance.ROUNDED && !context.theme().reducedMotion();
    }

    private int selectedTargetStart() {
        int count = tabs.size();
        int start = 0;
        for (int i = 0; i < count && i < selected; i++) {
            start += tabLength(i, count);
        }
        return start - Math.round(scrollPhysics.position());
    }

    private int selectedTargetLength() {
        int count = tabs.size();
        return selected >= 0 && selected < count ? tabLength(selected, count) : 0;
    }

    private void syncIndicatorTarget(boolean snap) {
        if (bounds().isEmpty() || tabs.isEmpty()) {
            return;
        }
        float start = selectedTargetStart();
        float length = selectedTargetLength();
        if (snap || !indicatorReady || !animatedIndicator()) {
            indicatorStart.snap(start);
            indicatorLength.snap(length);
            indicatorReady = true;
        } else {
            indicatorStart.setTarget(start);
            indicatorLength.setTarget(length);
        }
    }

    @Override
    public void update(float deltaSeconds) {
        super.update(deltaSeconds);
        if (bounds().isEmpty() || tabs.isEmpty()) {
            return;
        }
        int max = maxScroll(totalTabLength());
        if (!scrollable || max <= 0 || context.theme().reducedMotion()) {
            if (scrollPhysics.isActive(max)) {
                scrollPhysics.stopAt(Math.max(0f, Math.min(max, scrollPhysics.position())));
            }
        } else if (scrollPhysics.isActive(max)) {
            scrollPhysics.advance(deltaSeconds, max, ScrollPhysics.defaultOverscrollLimit(availableLength()));
        }
        if (animatedIndicator()) {
            if (!indicatorReady) {
                syncIndicatorTarget(true);
            } else {
                indicatorStart.setTarget(selectedTargetStart());
                indicatorLength.setTarget(selectedTargetLength());
                int springMs = context.theme().motion(Motion.SPRING);
                indicatorStart.advance(deltaSeconds, springMs);
                indicatorLength.advance(deltaSeconds, springMs);
            }
        } else {
            syncIndicatorTarget(true);
        }
    }

    public void select(int index) {
        if (index < 0 || index >= tabs.size() || index == selected) {
            return;
        }
        selected = index;
        hoveredTab = -1;
        addHover = false;
        syncIndicatorTarget(false);
        markDirty();
        if (onSelect != null) {
            onSelect.accept(index);
        }
    }

    public void setOnSelect(IntConsumer onSelect) {
        this.onSelect = onSelect;
    }

    public void setOnClose(IntConsumer onClose) {
        this.onClose = onClose;
    }

    public void setOnAdd(Runnable onAdd) {
        this.onAdd = onAdd;
    }

    public void setCloseableAll(boolean closeable) {
        for (int i = 0; i < tabs.size(); i++) {
            Tab tab = tabs.get(i);
            tabs.set(i, new Tab(tab.label(), tab.icon(), closeable));
        }
        markDirty();
    }

    public void setAddButtonVisible(boolean visible) {
        this.addButtonVisible = visible;
        markDirty();
    }

    public void setSizing(TabSizing sizing) {
        this.sizing = Objects.requireNonNull(sizing, "sizing");
        markDirty();
    }

    public void setTextOrientation(TabTextOrientation orientation) {
        this.textOrientation = Objects.requireNonNull(orientation, "orientation");
        markDirty();
    }

    public void setMetrics(TabMetrics metrics) {
        this.metrics = Objects.requireNonNull(metrics, "metrics");
        markDirty();
    }

    public void setTabWidth(SizeToken width) {
        metrics = new TabMetrics(width.value(), metrics.height(), metrics.iconSize(), metrics.gap());
        markDirty();
    }

    public void setTabHeight(SizeToken height) {
        metrics = new TabMetrics(metrics.width(), height.value(), metrics.iconSize(), metrics.gap());
        markDirty();
    }

    public void setScrollable(boolean scrollable) {
        this.scrollable = scrollable;
        markDirty();
    }

    public boolean scrollable() {
        return scrollable;
    }

    public float scrollOffset() {
        return scrollPhysics.position();
    }

    public int hoveredTab() {
        return hoveredTab;
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        rebuild();
        syncIndicatorTarget(!indicatorReady);
    }

    private int mainAxisLength() {
        return Math.round(placement.vertical() ? bounds().height() : bounds().width());
    }


    private int addButtonLength() {
        return addButtonVisible ? ADD_SIZE : 0;
    }

    private int availableLength() {
        return Math.max(0, mainAxisLength() - addButtonLength());
    }

    private int tabLength(int index, int count) {
        if (sizing == TabSizing.EQUAL) {
            return count == 0 ? 0 : availableLength() / count;
        }
        if (sizing == TabSizing.FIXED) {
            return placement.vertical() ? metrics.height() : metrics.width();
        }
        return autoLength(index);
    }

    private int autoLength(int index) {
        Tab tab = tabs.get(index);
        Visual visual = visuals.get(index);
        int icon = tab.icon() == null ? 0 : metrics.iconSize();
        int close = tab.closeable() ? CLOSE_SIZE + metrics.gap() : 0;
        int line = TypeRole.LABEL.lineHeight();
        if (textOrientation == TabTextOrientation.HORIZONTAL) {
            return placement.vertical()
                    ? line + PAD_Y * 2 + close
                    : icon + (icon == 0 ? 0 : metrics.gap()) + visual.naturalWidth + PAD_X * 2 + close;
        }
        return placement.vertical()
                ? visual.naturalGlyphCount * line + PAD_Y * 2 + close
                : Math.max(icon, line) + PAD_X * 2 + close;
    }

    private int totalTabLength() {
        int count = tabs.size();
        int total = 0;
        for (int i = 0; i < count; i++) {
            total += tabLength(i, count);
        }
        return total;
    }

    private int maxScroll(int total) {
        return scrollable ? Math.max(0, total - availableLength()) : 0;
    }

    private void rebuild() {
        int count = tabs.size();
        while (visuals.size() < count) {
            visuals.add(new Visual());
        }
        while (visuals.size() > count) {
            visuals.remove(visuals.size() - 1);
        }
        for (int i = 0; i < count; i++) {
            updateNatural(i);
        }
        int total = 0;
        for (int i = 0; i < count; i++) {
            int length = tabLength(i, count);
            prepareVisual(i, length);
            total += length;
        }
        int max = maxScroll(total);
        if (count == 0 || !scrollable || max <= 0) {
            scrollPhysics.stopAt(0f);
        } else if (!scrollPhysics.isActive(max)) {
            scrollPhysics.clampBounds(max);
        }
    }

    private void updateNatural(int index) {
        Tab tab = tabs.get(index);
        Visual visual = visuals.get(index);
        String resolved = context.textSource().resolve(tab.label());
        if (!resolved.equals(visual.resolved) || visual.cachedOrientation != textOrientation) {
            visual.resolved = resolved;
            visual.cachedOrientation = textOrientation;
            visual.cachedLength = -1;
            visual.naturalWidth = measureWidth(resolved);
            visual.naturalGlyphCount = resolved.isEmpty() ? 0 : resolved.codePointCount(0, resolved.length());
        }
    }

    private void prepareVisual(int index, int length) {
        Tab tab = tabs.get(index);
        Visual visual = visuals.get(index);
        int close = tab.closeable() ? CLOSE_SIZE + metrics.gap() : 0;
        int budget = textBudget(length);
        if (visual.cachedLength == length && visual.cachedCloseable == tab.closeable()
                && visual.cachedBudget == budget) {
            return;
        }
        visual.cachedLength = length;
        visual.cachedCloseable = tab.closeable();
        visual.cachedBudget = budget;
        visual.iconSize = tab.icon() == null ? 0 : metrics.iconSize();
        if (textOrientation == TabTextOrientation.HORIZONTAL) {
            int inline = visual.iconSize + (visual.iconSize == 0 ? 0 : metrics.gap());
            int maxText = Math.max(0, budget - PAD_X * 2 - inline - close);
            String display = TextGeometry.ellipsize(visual.resolved, maxText, this::measureWidth);
            visual.display = new LiteralText(display);
            visual.displayMetrics = context.textMeasurer().measure(visual.display, TypeRole.LABEL, 0f);
            visual.glyphs = List.of();
        } else {
            int line = TypeRole.LABEL.lineHeight();
            int pad = placement.vertical() ? PAD_Y : PAD_X;
            int maxGlyphs = Math.max(0, (budget - pad * 2 - close) / line);
            List<Glyph> glyphs = new ArrayList<>();
            String text = visual.resolved;
            for (int i = 0; i < text.length() && glyphs.size() < maxGlyphs; ) {
                int cp = text.codePointAt(i);
                int size = Character.charCount(cp);
                LiteralText glyph = new LiteralText(text.substring(i, i + size));
                glyphs.add(new Glyph(glyph, context.textMeasurer().measure(glyph, TypeRole.LABEL, 0f)));
                i += size;
            }
            if (glyphs.size() < visual.naturalGlyphCount && !glyphs.isEmpty()) {
                LiteralText ellipsis = new LiteralText(TextGeometry.ELLIPSIS);
                glyphs.set(glyphs.size() - 1,
                        new Glyph(ellipsis, context.textMeasurer().measure(ellipsis, TypeRole.LABEL, 0f)));
            }
            visual.glyphs = glyphs;
            visual.displayMetrics = null;
        }
    }

    /**
     * Length (logical pixels) available to the tab's text along the axis it actually runs.
     * Horizontal text advances along the cross axis on a vertical strip (so the strip width bounds
     * it, not the tab height); vertical text stacks along the main axis. Using the wrong axis
     * collapsed vertical-tab labels to an ellipsis even when there was plenty of room.
     */
    private int textBudget(int length) {
        if (textOrientation == TabTextOrientation.HORIZONTAL) {
            return placement.vertical() ? Math.round(bounds().width()) : length;
        }
        return placement.vertical() ? length : Math.round(bounds().height());
    }

    private int measureWidth(CharSequence text) {
        return context.textMeasurer().measure(new LiteralText(text.toString()), TypeRole.LABEL, 0f).width();
    }

    @Override
    public void setHovered(boolean hovered) {
        super.setHovered(hovered);
        if (!hovered) {
            hoveredTab = -1;
            addHover = false;
        }
    }

    @Override
    public boolean pointerMove(float x, float y) {
        hoveredTab = indexAt(x, y);
        addHover = isAddHovered(x, y);
        return false;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!isEnabled() || !contains(x, y)) {
            return false;
        }
        if (addButtonVisible && isAddHovered(x, y)) {
            addHover = true;
            if (onAdd != null) {
                onAdd.run();
            }
            return true;
        }
        int index = indexAt(x, y);
        if (index < 0) {
            hoveredTab = -1;
            return false;
        }
        hoveredTab = index;
        if (tabs.get(index).closeable() && overClose(x, y, index)) {
            if (onClose != null) {
                onClose.accept(index);
            }
            return true;
        }
        select(index);
        hoveredTab = index;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (tabs.isEmpty() || !isEnabled()) {
            return false;
        }
        int next = switch (key) {
            case KeyCodes.LEFT, KeyCodes.UP -> selected - 1;
            case KeyCodes.RIGHT, KeyCodes.DOWN -> selected + 1;
            case KeyCodes.HOME -> 0;
            case KeyCodes.END -> tabs.size() - 1;
            default -> Integer.MIN_VALUE;
        };
        if (next == Integer.MIN_VALUE) {
            return super.keyPressed(key, modifiers);
        }
        boolean horizontalKey = key == KeyCodes.LEFT || key == KeyCodes.RIGHT;
        if (horizontalKey == placement.vertical()) {
            return false;
        }
        select(Math.floorMod(next, tabs.size()));
        return true;
    }

    @Override
    public boolean wheel(int delta) {
        if (delta == 0 || !isEnabled() || tabs.isEmpty() || !scrollable) {
            return false;
        }
        int max = maxScroll(totalTabLength());
        if (max <= 0) {
            return false;
        }
        float step = -delta * SCROLL_STEP;
        if (context.theme().reducedMotion()) {
            float before = scrollPhysics.position();
            float next = Math.max(0f, Math.min(max, before + step));
            scrollPhysics.stopAt(next);
            return next != before;
        }
        scrollPhysics.impulse(step, max, ScrollPhysics.defaultOverscrollLimit(availableLength()));
        return true;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        if (bounds().isEmpty() || visuals.size() < tabs.size()) {
            return;
        }

        int count = tabs.size();
        int total = totalTabLength();
        float offset = scrollPhysics.position();
        int roundedOffset = Math.round(offset);

        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        FormAppearance form = context.theme().formAppearance();
        if (form == FormAppearance.ORE) {
            fill(ctx, ColorRole.SURFACE_CARD, x, y, w, h);
            outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, Border.HAIRLINE.value());
            fill(ctx, ColorRole.BEVEL_LIGHT, x + Border.HAIRLINE.value(), y + Border.HAIRLINE.value(), w - Border.THICK.value(), Border.HAIRLINE.value());
            fill(ctx, ColorRole.BEVEL_DARK, x + Border.HAIRLINE.value(), y + h - Border.THICK.value(), w - Border.THICK.value(), Border.HAIRLINE.value());
        } else if (form == FormAppearance.FLAT) {
            fill(ctx, ColorRole.SURFACE_CARD, x, y, w, h);
            float line = Border.HAIRLINE.value();
            if (placement == TabPlacement.TOP) {
                fill(ctx, ColorRole.BORDER_OUTER, x, y + h - line, w, line);
            } else if (placement == TabPlacement.BOTTOM) {
                fill(ctx, ColorRole.BORDER_OUTER, x, y, w, line);
            } else if (placement == TabPlacement.LEFT) {
                fill(ctx, ColorRole.BORDER_OUTER, x + w - line, y, line, h);
            } else {
                fill(ctx, ColorRole.BORDER_OUTER, x, y, line, h);
            }
        } else {
            fillForm(ctx, ColorRole.SURFACE_CARD, x, y, w, h, Radius.LG);
        }

        boolean clipped = scrollable && (offset != 0f || maxScroll(total) > 0);
        if (clipped) {
            ctx.pushClip(bounds());
        }
        try {
            int start = 0;
            for (int i = 0; i < count; i++) {
                int length = tabLength(i, count);
                int viewStart = start - roundedOffset;
                if (i == selected) {
                    fillSelected(ctx, viewStart, length);
                } else if (i == hoveredTab) {
                    fillTabHover(ctx, viewStart, length);
                }
                start += length;
            }
            if (addButtonVisible) {
                fillAddHover(ctx);
            }
            if (form == FormAppearance.ROUNDED && count > 0) {
                float startPos = indicatorReady ? indicatorStart.value() : selectedTargetStart();
                float lenPos = indicatorReady ? indicatorLength.value() : selectedTargetLength();
                if (lenPos > 0f) {
                    float thick = Border.THICK.value();
                    float inset = Math.min(Space.SM.value(), Math.max(0f, (lenPos - thick) * 0.5f));
                    float barLen = Math.max(thick, lenPos - inset * 2f);
                    if (placement == TabPlacement.TOP) {
                        fillForm(ctx, ColorRole.ACCENT_DEFAULT, bounds().x() + startPos + inset,
                                bounds().y() + bounds().height() - thick, barLen, thick, Radius.SM);
                    } else if (placement == TabPlacement.BOTTOM) {
                        fillForm(ctx, ColorRole.ACCENT_DEFAULT, bounds().x() + startPos + inset,
                                bounds().y(), barLen, thick, Radius.SM);
                    } else if (placement == TabPlacement.LEFT) {
                        fillForm(ctx, ColorRole.ACCENT_DEFAULT, bounds().x(),
                                bounds().y() + startPos + inset, thick, barLen, Radius.SM);
                    } else {
                        fillForm(ctx, ColorRole.ACCENT_DEFAULT, bounds().x() + bounds().width() - thick,
                                bounds().y() + startPos + inset, thick, barLen, Radius.SM);
                    }
                }
            }
        } finally {
            if (clipped) {
                ctx.popClip();
            }
        }
        drawFocus(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (bounds().isEmpty() || visuals.size() < tabs.size()) {
            return;
        }

        int total = totalTabLength();
        float offset = scrollPhysics.position();
        int roundedOffset = Math.round(offset);
        boolean clipped = scrollable && (offset != 0f || maxScroll(total) > 0);
        if (clipped) {
            ctx.pushClip(bounds());
        }
        try {
            int start = 0;
            for (int i = 0; i < tabs.size(); i++) {
                int length = tabLength(i, tabs.size());
                int viewStart = start - roundedOffset;
                drawTab(ctx, i, viewStart, length);
                start += length;
            }
            if (addButtonVisible) {
                drawAddButton(ctx);
            }
        } finally {
            if (clipped) {
                ctx.popClip();
            }
        }
    }

    private void fillSelected(IRenderContext ctx, int start, int length) {
        FormAppearance form = context.theme().formAppearance();
        float thick = Border.THICK.value();
        if (form != FormAppearance.ORE) {
            if (placement.vertical()) {
                float sx = bounds().x() + thick;
                float sy = bounds().y() + start + thick;
                float sw = bounds().width() - thick * 2f;
                float sh = length - thick * 2f;
                if (form == FormAppearance.ROUNDED) {
                    fillForm(ctx, ColorRole.SURFACE_RAISED_DEFAULT, sx, sy, sw, sh, Radius.MD);
                } else {
                    fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, bounds().x(), bounds().y() + start,
                            bounds().width(), length);
                }
            } else {
                float sx = bounds().x() + start + thick;
                float sy = bounds().y() + thick;
                float sw = length - thick * 2f;
                float sh = bounds().height() - thick * 2f;
                if (form == FormAppearance.ROUNDED) {
                    fillForm(ctx, ColorRole.SURFACE_RAISED_DEFAULT, sx, sy, sw, sh, Radius.MD);
                } else {
                    fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, bounds().x() + start, bounds().y(),
                            length, bounds().height());
                }
            }
        }
        if (form == FormAppearance.ROUNDED) {
            // Active indicator bar is drawn with Spring interpolation in renderBackground.
            return;
        }
        if (placement == TabPlacement.TOP) {
            fill(ctx, ColorRole.ACCENT_DEFAULT, bounds().x() + start,
                    bounds().y() + bounds().height() - thick, length, thick);
        } else if (placement == TabPlacement.BOTTOM) {
            fill(ctx, ColorRole.ACCENT_DEFAULT, bounds().x() + start, bounds().y(), length, thick);
        } else if (placement == TabPlacement.LEFT) {
            fill(ctx, ColorRole.ACCENT_DEFAULT, bounds().x(), bounds().y() + start, thick, length);
        } else {
            fill(ctx, ColorRole.ACCENT_DEFAULT, bounds().x() + bounds().width() - thick,
                    bounds().y() + start, thick, length);
        }
    }

    private void fillTabHover(IRenderContext ctx, int start, int length) {
        FormAppearance form = context.theme().formAppearance();
        float thick = Border.THICK.value();
        if (form == FormAppearance.ROUNDED) {
            if (placement.vertical()) {
                fillForm(ctx, ColorRole.SURFACE_RAISED_HOVER, bounds().x() + thick, bounds().y() + start + thick,
                        bounds().width() - thick * 2f, length - thick * 2f, Radius.MD);
            } else {
                fillForm(ctx, ColorRole.SURFACE_RAISED_HOVER, bounds().x() + start + thick, bounds().y() + thick,
                        length - thick * 2f, bounds().height() - thick * 2f, Radius.MD);
            }
            return;
        }
        if (placement.vertical()) {
            fill(ctx, ColorRole.SURFACE_RAISED_HOVER, bounds().x() + thick, bounds().y() + start,
                    bounds().width() - Space.XS.value(), length);
        } else {
            fill(ctx, ColorRole.SURFACE_RAISED_HOVER, bounds().x() + start, bounds().y() + thick,
                    length, bounds().height() - Space.XS.value());
        }
    }

    private void fillAddHover(IRenderContext ctx) {
        if (!addHover) {
            return;
        }
        if (context.theme().formAppearance() == FormAppearance.ROUNDED) {
            float thick = Border.THICK.value();
            fillForm(ctx, ColorRole.SURFACE_RAISED_HOVER, addSide() + thick, addCrossStart() + thick,
                    addWidth() - thick * 2f, addCrossLength() - thick * 2f, Radius.MD);
        } else {
            fill(ctx, ColorRole.SURFACE_RAISED_HOVER, addSide(), addCrossStart(),
                    addWidth(), addCrossLength());
        }
    }

    private void drawTab(IRenderContext ctx, int index, int start, int length) {
        Tab tab = tabs.get(index);
        Visual visual = visuals.get(index);
        ColorRole textColor = index == selected ? ColorRole.TEXT_PRIMARY : ColorRole.TEXT_MUTED;
        ColorRole iconColor = index == selected ? ColorRole.ICON_PRIMARY : ColorRole.ICON_MUTED;
        if (placement.vertical()) {
            float x = bounds().x();
            float y = bounds().y() + start;
            float w = bounds().width();
            float h = length;
            if (visual.iconSize > 0) {
                icon(ctx, tab.icon(), x + PAD_X, y + (h - visual.iconSize) * 0.5f,
                        visual.iconSize, iconColor);
            }
            float textX = x + PAD_X + (visual.iconSize == 0 ? 0 : visual.iconSize + metrics.gap());
            if (textOrientation == TabTextOrientation.HORIZONTAL) {
                text(ctx, visual.display, textX, textCenterY(y, h, visual.displayMetrics),
                        TypeRole.LABEL, textColor);
            } else {
                drawVertical(ctx, visual, x, w, y, h, textColor);
            }
            if (tab.closeable()) {
                icon(ctx, OreIcons.CLOSE, x + w - PAD_X - CLOSE_SIZE,
                        y + (h - CLOSE_SIZE) * 0.5f, CLOSE_SIZE, iconColor);
            }
        } else {
            float x = bounds().x() + start;
            float y = bounds().y();
            float w = length;
            float h = bounds().height();
            float textX = x + PAD_X;
            if (visual.iconSize > 0) {
                icon(ctx, tab.icon(), textX, y + (h - visual.iconSize) * 0.5f,
                        visual.iconSize, iconColor);
                textX += visual.iconSize + metrics.gap();
            }
            if (textOrientation == TabTextOrientation.HORIZONTAL) {
                text(ctx, visual.display, textX, textCenterY(y, h, visual.displayMetrics),
                        TypeRole.LABEL, textColor);
            } else {
                drawVertical(ctx, visual, x, w, y, h, textColor);
            }
            if (tab.closeable()) {
                icon(ctx, OreIcons.CLOSE, x + w - PAD_X - CLOSE_SIZE,
                        y + (h - CLOSE_SIZE) * 0.5f, CLOSE_SIZE, iconColor);
            }
        }
    }

    private void drawVertical(IRenderContext ctx, Visual visual, float x, float width,
                              float y, float height, ColorRole color) {
        int line = TypeRole.LABEL.lineHeight();
        int count = visual.glyphs.size();
        float start = y + (height - count * line) * 0.5f;
        for (int i = 0; i < count; i++) {
            Glyph glyph = visual.glyphs.get(i);
            float gx = x + (width - glyph.metrics.width()) * 0.5f;
            text(ctx, glyph.text, gx, start + i * line, TypeRole.LABEL, color);
        }
    }

    private void drawAddButton(IRenderContext ctx) {
        icon(ctx, OreIcons.PLUS, addSide() + (addWidth() - CLOSE_SIZE) * 0.5f,
                addCrossStart() + (addCrossLength() - CLOSE_SIZE) * 0.5f,
                CLOSE_SIZE, ColorRole.ICON_MUTED);
    }

    private float addSide() {
        return placement.vertical() ? bounds().x() : bounds().x() + availableLength();
    }

    private float addCrossStart() {
        return placement.vertical() ? bounds().y() + availableLength() : bounds().y();
    }

    private float addWidth() {
        return placement.vertical() ? bounds().width() : ADD_SIZE;
    }

    private float addCrossLength() {
        return placement.vertical() ? ADD_SIZE : bounds().height();
    }

    private boolean isAddHovered(float x, float y) {
        if (!addButtonVisible) {
            return false;
        }
        if (placement.vertical()) {
            return x >= bounds().x() && x <= bounds().x() + bounds().width()
                    && y >= bounds().y() + availableLength()
                    && y <= bounds().y() + availableLength() + ADD_SIZE;
        }
        return x >= bounds().x() + availableLength()
                && x <= bounds().x() + availableLength() + ADD_SIZE
                && y >= bounds().y() && y <= bounds().y() + bounds().height();
    }

    private boolean overClose(float x, float y, int index) {
        Tab tab = tabs.get(index);
        if (!tab.closeable()) {
            return false;
        }
        int count = tabs.size();
        int start = 0;
        for (int i = 0; i < index; i++) {
            start += tabLength(i, count);
        }
        int length = tabLength(index, count);
        int viewStart = start - Math.round(scrollPhysics.position());
        // Mirror drawTab's close-icon rectangle exactly. The old hit test spanned the whole cross
        // axis and an offset slab of the main axis, so clicking the tab body (or blank space next to
        // the icon) could close the tab. Only the glyph area (with a 1px tolerance) should close.
        float iconX;
        float iconY;
        if (placement.vertical()) {
            iconX = bounds().x() + bounds().width() - PAD_X - CLOSE_SIZE;
            iconY = bounds().y() + viewStart + (length - CLOSE_SIZE) * 0.5f;
        } else {
            iconX = bounds().x() + viewStart + length - PAD_X - CLOSE_SIZE;
            iconY = bounds().y() + (bounds().height() - CLOSE_SIZE) * 0.5f;
        }
        float tolerance = 1f;
        return x >= iconX - tolerance && x <= iconX + CLOSE_SIZE + tolerance
                && y >= iconY - tolerance && y <= iconY + CLOSE_SIZE + tolerance;
    }

    private int indexAt(float x, float y) {
        if (!contains(x, y) || (addButtonVisible && isAddHovered(x, y))) {
            return -1;
        }
        float main = (placement.vertical() ? y - bounds().y() : x - bounds().x()) + scrollPhysics.position();
        int count = tabs.size();
        int start = 0;
        for (int i = 0; i < count; i++) {
            int length = tabLength(i, count);
            if (main >= start && main < start + length) {
                return i;
            }
            start += length;
        }
        return -1;
    }
}