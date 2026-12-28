package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.Objects;

/** A reusable KPI card with an optional semantic delta and sparkline. */
public final class OreMetricCard extends OreWidget {
    private IText title;
    private IText value;
    private IText delta;
    private DeltaTone tone = DeltaTone.NEUTRAL;
    private float[] sparkline;
    private int sparklineArgb;
    private final float[] sparkXs = new float[32];
    private final float[] sparkYs = new float[32];

    public OreMetricCard(ComponentContext context, IText title, IText value) {
        super(context);
        this.title = Objects.requireNonNull(title, "title");
        this.value = Objects.requireNonNull(value, "value");
        style().width(SizeToken.TAB_WIDTH_LG.value()).height(SizeToken.TAB_HEIGHT_LG.value());
    }

    public OreMetricCard update(IText value, IText delta, DeltaTone tone) {
        this.value = Objects.requireNonNull(value, "value");
        this.delta = delta;
        this.tone = tone == null ? DeltaTone.NEUTRAL : tone;
        return this;
    }

    public OreMetricCard setTitle(IText title) {
        this.title = Objects.requireNonNull(title, "title");
        return this;
    }

    public OreMetricCard setSparkline(float[] values, int argb) {
        if (values == null || values.length < 2) {
            sparkline = null;
        } else {
            int length = Math.min(values.length, sparkXs.length);
            sparkline = new float[length];
            System.arraycopy(values, 0, sparkline, 0, length);
        }
        sparklineArgb = argb;
        return this;
    }

    public IText title() { return title; }
    public IText value() { return value; }
    public IText delta() { return delta; }
    public DeltaTone tone() { return tone; }

    @Override
    public void renderBackground(IRenderContext ctx) {
        FormAppearance form = context.theme().formAppearance();
        fillForm(ctx, ColorRole.SURFACE_CARD, bounds().x(), bounds().y(), bounds().width(), bounds().height(),
                form == FormAppearance.ROUNDED ? Radius.LG : Radius.NONE);
        super.renderBackground(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        float x = bounds().x() + Space.MD.value();
        float y = bounds().y() + Space.SM.value();
        float w = Math.max(0f, bounds().width() - Space.MD.value() * 2f);
        TextMetrics titleMetrics = context.textMeasurer().measure(title, TypeRole.CAPTION, w);
        textClipped(ctx, title, x, textCenterY(y, titleMetrics.glyphHeight(), titleMetrics),
                TypeRole.CAPTION, ColorRole.TEXT_MUTED, bounds());
        TextMetrics valueMetrics = context.textMeasurer().measure(value, TypeRole.HEADING, w);
        float valueY = y + titleMetrics.glyphHeight() + Space.XXS.value();
        textClipped(ctx, value, x, textCenterY(valueY, valueMetrics.glyphHeight(), valueMetrics),
                TypeRole.HEADING, ColorRole.TEXT_PRIMARY, bounds());
        if (delta != null) {
            ColorRole deltaColor = switch (tone) {
                case POSITIVE -> ColorRole.TOAST_SUCCESS_ACCENT;
                case NEGATIVE -> ColorRole.TOAST_ERROR_ACCENT;
                case NEUTRAL -> ColorRole.TEXT_SECONDARY;
            };
            TextMetrics deltaMetrics = context.textMeasurer().measure(delta, TypeRole.CAPTION, w);
            float deltaY = valueY + valueMetrics.glyphHeight() + Space.XXS.value();
            textClipped(ctx, delta, x, textCenterY(deltaY, deltaMetrics.glyphHeight(), deltaMetrics),
                    TypeRole.CAPTION, deltaColor, bounds());
        }
        drawSparkline(ctx);
        super.renderForeground(ctx);
    }

    private void drawSparkline(IRenderContext ctx) {
        if (sparkline == null || sparkline.length < 2 || bounds().width() <= 0f) return;
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        for (float value : sparkline) {
            if (Float.isFinite(value)) { min = Math.min(min, value); max = Math.max(max, value); }
        }
        if (!Float.isFinite(min) || !Float.isFinite(max)) return;
        float span = max - min;
        if (span <= 0f) span = 1f;
        float left = bounds().x() + Space.MD.value();
        float right = bounds().right() - Space.MD.value();
        float top = bounds().bottom() - Space.LG.value();
        float bottom = bounds().bottom() - Space.SM.value();
        for (int i = 0; i < sparkline.length; i++) {
            sparkXs[i] = left + (right - left) * i / (sparkline.length - 1);
            sparkYs[i] = bottom - (sparkline[i] - min) / span * (bottom - top);
        }
        ctx.submitPolyline(sparkXs, sparkYs, sparkline.length, sparklineArgb, 1f, 0f, 0f);
    }
}
