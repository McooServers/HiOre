package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Motion;
import dev.hiore.theme.PanelStates;
import dev.hiore.theme.PanelStyle;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.SoundRole;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class OreSegmentedControl extends OreInteractive {
    private static final float BORDER = Border.HAIRLINE.value();
    private static final float LIP = Border.THICK.value();

    private final Orientation orientation;
    private List<IText> labels = List.of();
    private TextMetrics[] labelMetrics = new TextMetrics[0];
    private int textGeneration;
    private boolean[] disabled = new boolean[0];
    private boolean[] muted = new boolean[0];
    private final Spring position = new Spring();
    private final Rect2f capsule = new Rect2f();
    private final Rect2f inkClip = new Rect2f();
    private ColorRole normalLabel = ColorRole.TEXT_MUTED;
    private ColorRole selectedLabel = ColorRole.TEXT_PRIMARY;
    private ColorRole mutedLabel = ColorRole.TEXT_DISABLED;
    private ColorRole disabledLabel = ColorRole.TEXT_DISABLED;
    private boolean customLabels;
    private boolean initialized;
    private Boolean animation;
    private int selected = -1;
    private boolean clickSoundEnabled = true;
    private java.util.function.IntConsumer onSelect;

    public void setOnSelect(java.util.function.IntConsumer listener) { onSelect = listener; }

    /** Disable when the consumer already plays its own selection feedback. */
    public OreSegmentedControl setClickSoundEnabled(boolean enabled) {
        clickSoundEnabled = enabled;
        return this;
    }

    private void choose(int index) {
        if (!isItemEnabled(index)) return;
        int before = selected;
        initialized = true;
        select(index);
        if (selected == before) return;
        if (clickSoundEnabled) context.sound().play(SoundRole.CLICK, 1f, 1f);
        if (onSelect != null) onSelect.accept(selected);
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!isEnabled() || labels.isEmpty()) return false;
        boolean horizontal = orientation == Orientation.HORIZONTAL;
        int step;
        if (key == (horizontal ? KeyCodes.LEFT : KeyCodes.UP)) step = -1;
        else if (key == (horizontal ? KeyCodes.RIGHT : KeyCodes.DOWN)) step = 1;
        else return super.keyPressed(key, modifiers);
        for (int i = selected + step; i >= 0 && i < labels.size(); i += step) {
            if (isItemEnabled(i)) {
                choose(i);
                break;
            }
        }
        return true;
    }

    private PanelStates baseStates;
    private PanelStates selectionStates;

    public OreSegmentedControl setBaseStyle(PanelStyle style) {
        return setBaseStates(PanelStates.of(style));
    }

    public OreSegmentedControl setBaseStates(PanelStates styles) {
        if (styles != null) styles.validate(context.theme());
        baseStates = styles;
        return this;
    }

    public OreSegmentedControl setSelectionStyle(PanelStyle style) {
        return setSelectionStates(PanelStates.of(style));
    }

    public OreSegmentedControl setSelectionStates(PanelStates styles) {
        if (styles != null) styles.validate(context.theme());
        selectionStates = styles;
        return this;
    }

    public OreSegmentedControl(ComponentContext context, Orientation orientation, List<IText> labels) {
        super(context);
        this.orientation = orientation;
        setLabels(labels);
        if (orientation == Orientation.HORIZONTAL) {
            style().width(SizeToken.SLIDER_WIDTH.value()).height(SizeToken.PANEL_TITLE_H.value());
        } else {
            style().width(SizeToken.PANEL_TITLE_H.value()).height(SizeToken.VERTICAL_STRIP_HEIGHT.value());
        }
    }

    /** Custom text follows the moving capsule, including when it crosses only half a glyph. */
    public OreSegmentedControl setLabelColors(ColorRole normal, ColorRole selected,
                                               ColorRole muted, ColorRole disabled) {
        if (normal == null || selected == null || muted == null || disabled == null) {
            throw new NullPointerException("label colors");
        }
        normalLabel = normal;
        selectedLabel = selected;
        mutedLabel = muted;
        disabledLabel = disabled;
        customLabels = true;
        return this;
    }

    public int selected() { return selected; }
    public List<IText> labels() { return labels; }

    /** Silent synchronization. Equal labels and equal selections keep all spring state. */
    public OreSegmentedControl setLabels(List<? extends IText> next) {
        if (labels.equals(next)) return this;
        int oldSize = labels.size();
        labels = List.copyOf(next);
        int size = labels.size();
        if (oldSize != size) {
            labelMetrics = new TextMetrics[size];
            disabled = Arrays.copyOf(disabled, size);
            muted = Arrays.copyOf(muted, size);
            selected = size == 0 ? -1 : Math.clamp(selected, 0, size - 1);
            if (size == 0 || oldSize == 0 || position.value() > size - 1) {
                position.snap(Math.max(0, selected));
            } else {
                position.setTarget(selected);
            }
        }
        refreshMetrics();
        markDirty();
        return this;
    }

    private void refreshMetrics() {
        textGeneration = context.textSource().generation();
        for (int i = 0; i < labels.size(); i++) {
            labelMetrics[i] = context.textMeasurer().measure(labels.get(i), TypeRole.LABEL, 0f);
        }
    }

    /** String binding used by Vue. Compare content before constructing any labels. */
    public OreSegmentedControl setItems(List<String> items) {
        int size = items.size();
        int index = 0;
        if (size == labels.size()) {
            while (index < size && labels.get(index) instanceof LiteralText text
                    && text.text().equals(items.get(index))) index++;
            if (index == size) return this;
        }
        List<IText> next = new ArrayList<>(size);
        for (int i = 0; i < size; ++i) next.add(new LiteralText(items.get(i)));
        return setLabels(next);
    }

    public OreSegmentedControl setItemEnabled(int index, boolean enabled) {
        disabled[index] = !enabled;
        return this;
    }

    public boolean isItemEnabled(int index) {
        return index >= 0 && index < labels.size() && !disabled[index];
    }

    public OreSegmentedControl setItemMuted(int index, boolean value) {
        muted[index] = value;
        return this;
    }

    public boolean isItemMuted(int index) { return muted[index]; }

    public OreSegmentedControl setDisabledItems(List<Integer> indices) {
        setFlags(disabled, indices);
        return this;
    }

    public OreSegmentedControl setMutedItems(List<Integer> indices) {
        setFlags(muted, indices);
        return this;
    }

    private static void setFlags(boolean[] flags, List<Integer> indices) {
        Arrays.fill(flags, false);
        for (int i = 0; i < indices.size(); ++i) {
            int index = indices.get(i);
            if (index >= 0 && index < flags.length) flags[index] = true;
        }
    }

    public OreSegmentedControl setAnimated(boolean enabled) {
        animation = enabled;
        if (!animated()) position.snap(Math.max(0, selected));
        return this;
    }

    private boolean animated() {
        return (animation == null ? selectionStates != null : animation) && !context.theme().reducedMotion();
    }

    public void select(int index) {
        if (index < 0 || index >= labels.size() || selected == index) return;
        selected = index;
        if (initialized && animated()) position.setTarget(index);
        else position.snap(index);
    }

    @Override
    public void update(float deltaSeconds) {
        super.update(deltaSeconds);
        if (textGeneration != context.textSource().generation()) refreshMetrics();
        initialized = true;
        if (animated()) position.advance(deltaSeconds, context.theme().motion(Motion.SPRING));
        else position.snap(Math.max(0, selected));
    }

    public float selectionPosition() {
        return !animated() || selected < 0 ? selected : Math.clamp(position.value(), 0, labels.size() - 1f);
    }

    public float selectionVelocity() { return animated() ? position.velocity() : 0f; }

    /** Actual inner capsule after velocity stretch and edge clamping. */
    public Rect2f selectionBounds(Rect2f out) {
        if (labels.isEmpty()) return out.set(0, 0, 0, 0);
        boolean horizontal = orientation == Orientation.HORIZONTAL;
        float length = horizontal ? bounds().width() : bounds().height();
        float segment = length / labels.size();
        float middle = (selectionPosition() + 0.5f) * segment;
        float half = segment * 0.5f * (1f + Math.min(0.12f, Math.abs(selectionVelocity()) * 0.006f));
        float start = Math.max(0, middle - half);
        float end = Math.min(length, middle + half);
        float w = horizontal ? end - start : bounds().width();
        float h = horizontal ? bounds().height() : end - start;
        return out.set(bounds().x() + (horizontal ? start : 0) + BORDER,
                bounds().y() + (horizontal ? 0 : start) + BORDER,
                Math.max(0, w - 2 * BORDER), Math.max(0, h - 2 * BORDER));
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!isEnabled() || !contains(x, y) || labels.isEmpty()) {
            return false;
        }
        int index = orientation == Orientation.HORIZONTAL
                ? (int) ((x - bounds().x()) / Math.max(Border.HAIRLINE.value(), bounds().width() / labels.size()))
                : (int) ((y - bounds().y()) / Math.max(Border.HAIRLINE.value(), bounds().height() / labels.size()));
        choose(Math.max(0, Math.min(labels.size() - 1, index)));
        return true;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        return contains(x, y);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        boolean styledBase = baseStates != null && panelPart(ctx, baseStates.resolve(state()), x, y, w, h);
        if (!styledBase) {
            fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h);
            fill(ctx, ColorRole.WELL_SHADOW, x, y, w, Border.THICK.value());
            fill(ctx, ColorRole.WELL_RIM, x, y + h - BORDER, w, BORDER);
            outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, BORDER);
        }
        if (labels.isEmpty()) {
            drawFocus(ctx);
            return;
        }
        boolean horizontal = orientation == Orientation.HORIZONTAL;
        float segment = (horizontal ? w : h) / labels.size();
        if (!styledBase) {
            for (int i = 1; i < labels.size(); i++) {
                float lineX = horizontal ? x + i * segment : x + BORDER;
                float lineY = horizontal ? y + BORDER : y + i * segment;
                fill(ctx, ColorRole.BORDER_OUTER, lineX, lineY,
                        horizontal ? BORDER : w - 2 * BORDER, horizontal ? h - 2 * BORDER : BORDER);
            }
        }
        selectionBounds(capsule);
        float sx = capsule.x(), sy = capsule.y(), sw = capsule.width(), sh = capsule.height();
        if (selectionStates == null || !panelPart(ctx, selectionStates.resolve(state()), sx, sy, sw, sh)) {
            fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, sx, sy, sw, sh - LIP);
            fill(ctx, ColorRole.BEVEL_LIGHT, sx, sy, sw, BORDER);
            fill(ctx, ColorRole.BEVEL_LIGHT, sx, sy, BORDER, sh);
            fill(ctx, ColorRole.BEVEL_DARK, sx, sy + sh - LIP, sw, BORDER);
            fill(ctx, ColorRole.ACCENT_LIP, sx, sy + sh - LIP, sw, LIP);
        }
        drawFocus(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (labels.isEmpty()) {
            return;
        }
        if (customLabels) selectionBounds(capsule);
        float segment = orientation == Orientation.HORIZONTAL
                ? bounds().width() / labels.size() : bounds().height() / labels.size();
        for (int i = 0; i < labels.size(); i++) {
            TextMetrics metrics = labelMetrics[i];
            float x;
            float y;
            if (orientation == Orientation.HORIZONTAL) {
                x = bounds().x() + i * segment + (segment - metrics.width()) * 0.5f;
                y = textCenterY(bounds().y() + Border.HAIRLINE.value(), Math.max(Border.HAIRLINE.value(), bounds().height() - Border.THICK.value()), metrics);
            } else {
                x = bounds().x() + (bounds().width() - metrics.width()) * 0.5f;
                y = textCenterY(bounds().y() + i * segment + Border.HAIRLINE.value(),
                        Math.max(Border.HAIRLINE.value(), segment - Border.THICK.value()), metrics);
            }
            float amount = Math.max(0, 1 - Math.abs(selectionPosition() - i));
            ColorRole off = muted[i] ? mutedLabel : normalLabel;
            ColorRole on = muted[i] && !customLabels ? ColorRole.TEXT_MUTED : selectedLabel;
            if (!isEnabled() || disabled[i]) {
                text(ctx, labels.get(i), x, y, TypeRole.LABEL, disabledLabel);
            } else if (customLabels && amount > 0 && amount < 1) {
                // A uniform grey interpolation loses contrast on a light capsule over a dark rail.
                // Clip the same run at the moving edge without changing its origin or glyph advances.
                boolean horizontal = orientation == Orientation.HORIZONTAL;
                float begin = horizontal ? bounds().x() : bounds().y();
                float end = horizontal ? bounds().right() : bounds().bottom();
                float low = horizontal ? capsule.x() : capsule.y();
                float high = horizontal ? capsule.right() : capsule.bottom();
                float start = horizontal ? x : y;
                float finish = start + (horizontal ? metrics.width() : metrics.height());
                if (start < low) ink(ctx, i, x, y, off, begin, low);
                if (finish > low && start < high) ink(ctx, i, x, y, on, low, high);
                if (finish > high) ink(ctx, i, x, y, off, high, end);
            } else if (amount <= 0 || amount >= 1) {
                text(ctx, labels.get(i), x, y, TypeRole.LABEL, amount >= 1 ? on : off);
            } else {
                ctx.submitTextArgb(labels.get(i), x, y, TypeRole.LABEL, ColorMath.lerp(color(off), color(on), amount));
            }
        }
    }

    private void ink(IRenderContext ctx, int index, float x, float y, ColorRole role, float from, float to) {
        if (to <= from) return;
        if (orientation == Orientation.HORIZONTAL) inkClip.set(from, bounds().y(), to - from, bounds().height());
        else inkClip.set(bounds().x(), from, bounds().width(), to - from);
        ctx.pushClip(inkClip);
        try {
            text(ctx, labels.get(index), x, y, TypeRole.LABEL, role);
        } finally {
            ctx.popClip();
        }
    }
}