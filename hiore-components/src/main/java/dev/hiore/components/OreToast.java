package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Motion;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

public final class OreToast extends OreWidget {
    private static final float FADE_IN_SECONDS = Motion.SLOW.millis() / 1000f;
    private static final float FADE_OUT_SECONDS = Motion.FAST.millis() / 1000f;

    private final IText text;
    private final ToastSeverity severity;
    private float remaining;
    private float age;
    private dev.hiore.theme.PanelStyle panelStyle;
    private boolean aboveModal;

    public OreToast setPanelStyle(dev.hiore.theme.PanelStyle value) {
        if (value != null) value.validate(context.theme());
        panelStyle = value;
        return this;
    }

    public OreToast setAboveModal(boolean value) {
        aboveModal = value;
        return this;
    }

    boolean aboveModal() { return aboveModal; }

    public OreToast(ComponentContext context, IText text, ToastSeverity severity) {
        super(context);
        this.text = text;
        this.severity = severity;
        style().width(SizeToken.TOAST_WIDTH.value()).height(SizeToken.TOAST_MIN_HEIGHT.value());
    }

    public void show() {
        show(Motion.TOAST_DWELL.millis() / 1000f);
    }

    public void show(float seconds) {
        remaining = seconds;
        age = 0f;
    }

    public float remaining() {
        return remaining;
    }

    public String key() {
        return text.key();
    }

    public ToastSeverity severity() {
        return severity;
    }

    @Override
    public void update(float deltaSeconds) {
        if (remaining <= 0f) {
            return;
        }
        age += deltaSeconds;
        remaining = Math.max(0f, remaining - deltaSeconds);
    }

    private float alpha() {
        if (remaining <= 0f) {
            return 0f;
        }
        if (context.theme().reducedMotion()) return 1f;
        float fadeIn = Math.min(1f, age / FADE_IN_SECONDS);
        float fadeOut = Math.min(1f, remaining / FADE_OUT_SECONDS);
        return Math.min(fadeIn, fadeOut);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float alpha = alpha();
        if (alpha <= 0f) {
            return;
        }
        ctx.pushOpacity(alpha);
        try {
            FormAppearance form = context.theme().formAppearance();
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float h = bounds().height();
            float edge = Border.HAIRLINE.value();
            if (panelStyle != null) {
                panel(ctx, bounds(), panelStyle, dev.hiore.theme.MaterialKey.NONE);
            } else if (form == FormAppearance.ROUNDED) {
                fillForm(ctx, ColorRole.BORDER_OUTER, x, y, w, h, Radius.LG);
                fillForm(ctx, ColorRole.SURFACE_CARD, x + edge, y + edge, w - edge * 2f, h - edge * 2f, Radius.LG);
                fillForm(ctx, accent(), x + Space.XS.value(), y + Space.XS.value(),
                        Space.XS.value(), Math.max(edge, h - Space.XS.value() * 2f), Radius.SM);
            } else if (form == FormAppearance.FLAT) {
                fill(ctx, ColorRole.SURFACE_CARD, x, y, w, h);
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, edge);
                fill(ctx, accent(), x + edge, y + edge, Space.XS.value(), Math.max(edge, h - edge * 2f));
            } else {
                fill(ctx, ColorRole.SURFACE_CARD, x, y, w, h);
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, edge);
                fill(ctx, ColorRole.BEVEL_LIGHT, x + (Space.XS.value() + edge), y + edge,
                        w - (Space.XS.value() + Space.XXS.value()), edge);
                fill(ctx, ColorRole.BEVEL_DARK, x + (Space.XS.value() + edge), y + h - Border.THICK.value(),
                        w - (Space.XS.value() + Space.XXS.value()), edge);
                fill(ctx, accent(), x + edge, y + edge, Space.XS.value(), h - Border.THICK.value());
            }
        } finally {
            ctx.popOpacity();
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        float alpha = alpha();
        if (alpha <= 0f) {
            return;
        }
        TextMetrics metrics = context.textMeasurer().measure(text, TypeRole.LABEL, 0f);
        ctx.pushOpacity(alpha);
        try {
            text(ctx, text, bounds().x() + (Space.SM.value() + Space.XXS.value()),
                    textCenterY(bounds().y() + Border.HAIRLINE.value(), Math.max(Border.HAIRLINE.value(), bounds().height() - Border.THICK.value()), metrics),
                    TypeRole.LABEL, ColorRole.TEXT_PRIMARY);
        } finally {
            ctx.popOpacity();
        }
    }

    private ColorRole accent() {
        return switch (severity) {
            case NEUTRAL -> ColorRole.SURFACE_RAISED_DEFAULT;
            case INFO -> ColorRole.TOAST_INFO_ACCENT;
            case SUCCESS -> ColorRole.TOAST_SUCCESS_ACCENT;
            case WARNING -> ColorRole.TOAST_WARNING_ACCENT;
            case ERROR -> ColorRole.TOAST_ERROR_ACCENT;
        };
    }
}