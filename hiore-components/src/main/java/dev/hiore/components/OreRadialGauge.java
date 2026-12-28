package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/** Configurable arc gauge for progress and threshold-driven telemetry values. */
public final class OreRadialGauge extends OreWidget {
    private float value;
    private float startDeg = 180f;
    private float sweepDeg = 180f;
    private IText text;
    private IText unit;
    private float warningThreshold = 0.75f;
    private float dangerThreshold = 0.9f;

    public OreRadialGauge(ComponentContext context) {
        super(context);
        style().width(SizeToken.TAB_WIDTH_LG.value()).height(SizeToken.TAB_WIDTH_LG.value());
    }

    public OreRadialGauge setValue(float next) { value = clamp(next); return this; }
    public OreRadialGauge setAngles(float start, float sweep) { startDeg = start; sweepDeg = sweep; return this; }
    public OreRadialGauge setText(IText value, IText unit) { text = value; this.unit = unit; return this; }
    public OreRadialGauge setThresholds(float warning, float danger) { warningThreshold = clamp01(warning); dangerThreshold = clamp01(danger); return this; }
    public float value() { return value; }

    @Override
    public void renderBackground(IRenderContext ctx) {
        FormAppearance form = context.theme().formAppearance();
        fillForm(ctx, ColorRole.SURFACE_CARD, bounds().x(), bounds().y(), bounds().width(), bounds().height(),
                form == FormAppearance.ROUNDED ? Radius.LG : Radius.NONE);
        super.renderBackground(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        float radius = Math.max(1f, Math.min(bounds().width(), bounds().height()) * 0.34f);
        float cx = bounds().x() + bounds().width() * 0.5f;
        float cy = bounds().y() + bounds().height() * 0.5f;
        ctx.submitArc(cx, cy, radius, startDeg, sweepDeg, color(ColorRole.GAUGE_TICK), Space.XS.value(), true);
        ColorRole accent = value >= dangerThreshold ? ColorRole.TOAST_ERROR_ACCENT
                : value >= warningThreshold ? ColorRole.TOAST_WARNING_ACCENT : ColorRole.ACCENT_DEFAULT;
        ctx.submitArc(cx, cy, radius, startDeg, sweepDeg * value, color(accent), Space.SM.value(), true);
        if (text != null) {
            var metrics = context.textMeasurer().measure(text, TypeRole.HEADING, bounds().width());
            text(ctx, text, cx - metrics.width() * 0.5f, cy - metrics.glyphHeight() * 0.5f, TypeRole.HEADING, ColorRole.TEXT_PRIMARY);
        }
        if (unit != null) text(ctx, unit, cx, cy + Space.MD.value(), TypeRole.CAPTION, ColorRole.TEXT_SECONDARY);
        super.renderForeground(ctx);
    }

    private static float clamp(float next) { return Float.isFinite(next) ? clamp01(next) : 0f; }
    private static float clamp01(float next) { return Math.max(0f, Math.min(1f, next)); }
}
