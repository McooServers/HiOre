package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.PanelStates;
import dev.hiore.theme.PanelStyle;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.text.TextGeometry;
import dev.hiore.core.text.TextMeasure;
import dev.hiore.theme.ButtonAppearance;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Radius;
import dev.hiore.theme.Space;
import dev.hiore.theme.StateStyle;
import dev.hiore.theme.TypeRole;

public final class OreButton extends OreInteractive {
    private static final float HAIRLINE = Border.HAIRLINE.value();
    private static final float THICK = Border.THICK.value();

    private ButtonVariant variant;
    private final ControlSize size;
    private IText text;
    private final Runnable action;
    private TypeRole fontRole;
    private LiteralText display;
    private TextMetrics metrics;
    private float measuredWidth = Float.NaN;
    private int generation;

    private PanelStates panelStates;
    private static final ControlState[] STATES = ControlState.values();
    private MaterialTransition material;

    /** A new transition starts at the last displayed mixture, even after several interruptions. */
    private static final class MaterialTransition {
        private final float[] from = new float[STATES.length];
        private final float[] weights = new float[STATES.length];
        private ControlState target;

        MaterialTransition(ControlState state) {
            from[state.ordinal()] = weights[state.ordinal()] = 1;
            target = state;
        }

        void update(ControlState state, float progress) {
            if (target != state) {
                System.arraycopy(weights, 0, from, 0, weights.length);
                target = state;
            } else if (progress == 1 && weights[state.ordinal()] == 1) {
                return;
            }
            for (int i = 0; i < weights.length; i++) {
                weights[i] = from[i] * (1 - progress) + (i == state.ordinal() ? progress : 0);
            }
        }
    }

    @Override
    protected boolean animateMaterial() { return material != null; }

    @Override
    public void update(float deltaSeconds) {
        super.update(deltaSeconds);
        if (material != null) material.update(state(), transition());
    }

    private boolean drawMaterial(IRenderContext ctx, float x, float y, float width, float height) {
        if (panelStates == null) return false;
        PanelStyle finalStyle = panelStates.resolve(state());
        if (material == null || !isEnabled() || context.theme().reducedMotion()) {
            return panelPart(ctx, finalStyle, x, y, width, height);
        }
        PanelStyle first = null;
        boolean mixed = false;
        for (int i = 0; i < STATES.length; i++) {
            if (material.weights[i] <= 0) continue;
            PanelStyle style = panelStates.resolve(STATES[i]);
            if (first == null) first = style;
            else if (!first.equals(style)) mixed = true;
        }
        if (!mixed) return panelPart(ctx, first, x, y, width, height);
        ctx.pushPanelBlend();
        try {
            for (int i = 0; i < STATES.length; i++) {
                weightedPanel(ctx, panelStates.resolve(STATES[i]), material.weights[i], x, y, width, height);
            }
        } finally {
            ctx.popPanelBlend();
        }
        return true;
    }

    public OreButton setPanelStyle(PanelStyle style) {
        return setPanelStates(PanelStates.of(style));
    }

    public OreButton setPanelStates(PanelStates styles) {
        if (styles != null) styles.validate(context.theme());
        if (java.util.Objects.equals(panelStates, styles)) return this;
        panelStates = styles;
        material = styles != null && styles.normal() != null ? new MaterialTransition(state()) : null;
        return this;
    }

    public OreButton(ComponentContext context, ButtonVariant variant, ControlSize size,
                     IText text, Runnable action) {
        super(context);
        this.variant = variant;
        fontRole = variant == ButtonVariant.HERO ? TypeRole.TITLE : TypeRole.LABEL;
        this.size = size;
        this.text = text;
        this.action = action == null ? () -> {
        } : action;
        style().height(size.height());
    }

    public void setText(IText text) {
        this.text = text;
        measuredWidth = Float.NaN;
    }

    public void setVariant(ButtonVariant next) {
        if (next == null || this.variant == next) {
            return;
        }
        this.variant = next;
        this.fontRole = next == ButtonVariant.HERO ? TypeRole.TITLE : TypeRole.LABEL;
        measuredWidth = Float.NaN;
        markDirty();
    }

    @Override
    protected int color(ColorRole role) {
        float progress = transition();
        if (progress >= 1f) {
            return super.color(role);
        }
        StateStyle current = context.theme().state(variant, state());
        StateStyle previous = context.theme().state(variant, transitionFrom());
        ColorRole from = previousRole(role, current, previous);
        if (from == null) {
            return super.color(role);
        }
        return ColorMath.lerp(super.color(from), super.color(role), progress);
    }

    private static ColorRole previousRole(ColorRole role, StateStyle current, StateStyle previous) {
        if (role == current.background()) {
            return previous.background();
        }
        if (role == current.bevelLight()) {
            return previous.bevelLight();
        }
        if (role == current.bevelDark()) {
            return previous.bevelDark();
        }
        if (role == current.lip()) {
            return previous.lip();
        }
        if (role == current.text()) {
            return previous.text();
        }
        if (role == current.focusRing()) {
            return previous.focusRing();
        }
        return null;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        StateStyle state = context.theme().state(variant, state());
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        ButtonAppearance appearance = context.theme().buttonAppearance();
        if (drawMaterial(ctx, x, y, w, h)) {
            drawFocus(ctx);
            return;
        }
        if (appearance.beveled(variant)) {
            drawBevel(ctx, state, x, y, w, h);
        } else if (appearance.drawsSurface(variant, state())) {
            float radius = appearance == ButtonAppearance.ROUNDED
                    ? Math.min(context.theme().radius(Radius.LG), Math.min(w, h) * 0.5f) : 0f;
            if (radius >= Radius.SM.value()) {
                fillRounded(ctx, state.background(), x, y, w, h, radius);
            } else {
                fill(ctx, state.background(), x, y, w, h);
            }
        }
        drawFocus(ctx);
    }

    private void drawBevel(IRenderContext ctx, StateStyle state, float x, float y, float w, float h) {
        int offset = state.offsetY();
        float faceTop = y + offset;
        float faceHeight = h - offset;
        fill(ctx, state.background(), x + HAIRLINE, faceTop + HAIRLINE, w - THICK, faceHeight - THICK);
        fill(ctx, state.bevelLight(), x + HAIRLINE, faceTop + HAIRLINE, w - THICK, HAIRLINE);
        float bottomHighlight = y + h - THICK - HAIRLINE + offset;
        float railTop = faceTop + THICK;
        float railBottom = Math.min(y + h - HAIRLINE, bottomHighlight);
        fill(ctx, state.bevelLight(), x + HAIRLINE, railTop, HAIRLINE, railBottom - railTop);
        fill(ctx, state.bevelLight(), x + w - THICK, railTop, HAIRLINE, railBottom - railTop);
        if (bottomHighlight < y + h - HAIRLINE) {
            fill(ctx, state.bevelLight(), x + HAIRLINE, bottomHighlight, w - THICK, HAIRLINE);
        }
        if (offset == 0 && state.lipHeight() > 0) {
            fill(ctx, state.lip(), x + HAIRLINE, y + h - state.lipHeight(), w - THICK, state.lipHeight());
        }
        fill(ctx, ColorRole.BORDER_OUTER, x, faceTop, w, HAIRLINE);
        fill(ctx, ColorRole.BORDER_OUTER, x, y + h - HAIRLINE, w, HAIRLINE);
        fill(ctx, ColorRole.BORDER_OUTER, x, faceTop + HAIRLINE, HAIRLINE, faceHeight - THICK);
        fill(ctx, ColorRole.BORDER_OUTER, x + w - HAIRLINE, faceTop + HAIRLINE, HAIRLINE, faceHeight - THICK);
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        int current = context.textSource().generation();
        if (bounds().width() == measuredWidth && generation == current) {
            return;
        }
        generation = current;
        measuredWidth = bounds().width();
        float padding = context.theme().space(Space.XS);
        float maxWidth = Math.max(Border.HAIRLINE.value(), bounds().width() - padding * Border.THICK.value());
        TextMeasure measure = value -> context.textMeasurer()
                .measure(new LiteralText(value.toString()), fontRole, 0f).width();
        String clipped = TextGeometry.ellipsize(context.textSource().resolve(text), maxWidth, measure);
        if (variant == ButtonVariant.HERO) {
            clipped = asciiOnly(clipped);
        }
        display = new LiteralText(clipped);
        metrics = context.textMeasurer().measure(display, fontRole, 0f);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (metrics == null) {
            return;
        }
        StateStyle state = context.theme().state(variant, state());
        float x = bounds().x() + (bounds().width() - metrics.width()) * 0.5f;
        ButtonAppearance appearance = context.theme().buttonAppearance();
        float y = appearance == ButtonAppearance.ORE
                ? oreLabelY(state.offsetY()) : textCenterY(bounds().y(), bounds().height(), metrics);
        if (appearance.labelShadow(variant)) {
            textClipped(ctx, display, x + Border.THICK.value(), y + Border.THICK.value(), fontRole,
                    ColorRole.TEXT_SHADOW, bounds());
        }
        textClipped(ctx, display, x, y, fontRole, state.text(), bounds());
    }

    private float oreLabelY(int offset) {
        float top = bounds().y() + offset + THICK;
        float bottom = bounds().y() + bounds().height();
        float innerBottom = Math.min(bottom - HAIRLINE, bottom - (THICK + HAIRLINE) + offset);
        return textCenterY(top, Math.max(HAIRLINE, innerBottom - top), metrics);
    }

    private static String asciiOnly(String value) {
        boolean ascii = true;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 0x7E) {
                ascii = false;
                break;
            }
        }
        if (ascii) {
            return value;
        }
        StringBuilder filtered = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            filtered.append(c >= 0x20 && c <= 0x7E ? c : '?');
        }
        return filtered.toString();
    }

    @Override
    protected void activate() {
        action.run();
        context.sound().play(dev.hiore.theme.SoundRole.CLICK, Border.HAIRLINE.value(), Border.HAIRLINE.value());
    }

    public ButtonVariant variant() {
        return variant;
    }

    public ControlSize size() {
        return size;
    }
}