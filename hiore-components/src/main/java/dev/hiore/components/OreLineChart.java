package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.StrokePath;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.List;
import java.util.Objects;

/** Multi-series line and area chart with cached coordinate buffers and hover lookup. */
public final class OreLineChart extends OreWidget {
    public record Series(String id, IText label, float[] values, int argb, Float thickness,
                         boolean dashed, boolean areaFill) {
        public Series {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(values, "values");
            if (values.length == 0) throw new IllegalArgumentException("values must not be empty");
            if (thickness == null || !Float.isFinite(thickness) || thickness <= 0f) {
                throw new IllegalArgumentException("thickness must be positive");
            }
        }
        public Series(String id, String label, float[] values, int argb, Float thickness,
                      boolean dashed, boolean areaFill) {
            this(id, new LiteralText(label == null ? id : label), values, argb, thickness, dashed, areaFill);
        }
    }

    private static final int AREA_TOP_ALPHA = 64;

    private List<Series> series = List.of();
    private float[] xValues;
    private float yMin = Float.NaN;
    private float yMax = Float.NaN;
    private boolean autoRange = true;
    private boolean grid = true;
    private boolean hoverTooltip = true;
    private int baselineSeriesIndex = -1;
    private int hoverIndex = -1;
    private float[] xs = new float[0];
    private float[][] ys = new float[0][];

    private boolean monotone;
    private float[] smoothX;
    private float[] smoothY;

    public OreLineChart setMonotone(boolean enabled) {
        monotone = enabled;
        resizeSamples();
        return this;
    }

    private void resizeSamples() {
        if (monotone && xs.length > 1 && xs.length - 1 <= StrokePath.LIMIT / StrokePath.STEPS) {
            int capacity = (xs.length - 1) * StrokePath.STEPS + 1;
            smoothX = new float[capacity];
            smoothY = new float[capacity];
        } else {
            smoothX = smoothY = null;
        }
    }

    public OreLineChart(ComponentContext context) {
        super(context);
        style().width(SizeToken.SCENE_WIDE.value()).height(SizeToken.TAB_WIDTH_LG.value());
    }

    public OreLineChart setSeries(List<Series> next) {
        if (next == null) next = List.of();
        series = List.copyOf(next.subList(0, Math.min(6, next.size())));
        int count = 0;
        for (Series item : series) count = Math.max(count, item.values().length);
        xs = new float[count];
        ys = new float[series.size()][count];
        resizeSamples();
        return this;
    }

    public OreLineChart setXValues(float[] values) { xValues = values == null ? null : values.clone(); return this; }
    public OreLineChart yRange(float min, float max) { yMin = min; yMax = max; autoRange = false; return this; }
    public OreLineChart autoRange(boolean enabled) { autoRange = enabled; return this; }
    public OreLineChart setGrid(boolean enabled) { grid = enabled; return this; }
    public OreLineChart setHoverTooltip(boolean enabled) { hoverTooltip = enabled; return this; }
    public OreLineChart setBaselineSeriesIndex(int index) { baselineSeriesIndex = index; return this; }
    public int hoverIndex() { return hoverIndex; }
    public List<Series> series() { return series; }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!contains(x, y)) { hoverIndex = -1; return false; }
        if (!hoverTooltip || xs.length == 0) return true;
        float left = bounds().x() + Space.XL.value();
        float right = bounds().right() - Space.SM.value();
        if (x < left || x > right) { hoverIndex = -1; return true; }
        hoverIndex = Math.max(0, Math.min(xs.length - 1,
                Math.round((x - left) / Math.max(1f, right - left) * (xs.length - 1))));
        return true;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        FormAppearance form = context.theme().formAppearance();
        fillForm(ctx, ColorRole.SURFACE_CARD, bounds().x(), bounds().y(), bounds().width(), bounds().height(),
                form == FormAppearance.ROUNDED ? Radius.LG : Radius.NONE);
        super.renderBackground(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (series.isEmpty() || xs.length == 0) { super.renderForeground(ctx); return; }
        float left = bounds().x() + Space.XL.value();
        float right = bounds().right() - Space.SM.value();
        float top = bounds().y() + Space.SM.value();
        float bottom = bounds().bottom() - Space.LG.value();
        float min = yMin;
        float max = yMax;
        if (autoRange || !Float.isFinite(min) || !Float.isFinite(max) || max <= min) {
            min = Float.POSITIVE_INFINITY; max = Float.NEGATIVE_INFINITY;
            for (int index = 0; index < series.size(); ++index) {
                for (float value : series.get(index).values()) if (Float.isFinite(value)) {
                    min = Math.min(min, value); max = Math.max(max, value);
                }
            }
            if (!Float.isFinite(min)) { min = 0f; max = 1f; }
            if (max <= min) { min -= 1f; max += 1f; }
            float pad = (max - min) * 0.05f; min -= pad; max += pad;
        }
        for (int i = 0; i < xs.length; i++) xs[i] = left + (right - left) * i / Math.max(1, xs.length - 1);
        if (grid) {
            for (int i = 1; i < 4; i++) {
                float y = top + (bottom - top) * i / 4f;
                fill(ctx, ColorRole.DIVIDER_DARK, left, y, right - left, 1f);
            }
        }
        for (int s = 0; s < series.size(); s++) {
            Series item = series.get(s);
            float[] values = item.values();
            int count = Math.min(values.length, xs.length);
            for (int i = 0; i < count; i++) {
                float value = Float.isFinite(values[i]) ? values[i] : min;
                ys[s][i] = bottom - (value - min) / (max - min) * (bottom - top);
            }
            float[] pathX = xs, pathY = ys[s];
            if (smoothX != null && count > 1) {
                count = StrokePath.monotone(xs, ys[s], count, smoothX, smoothY);
                pathX = smoothX;
                pathY = smoothY;
            }
            if (item.areaFill()) {
                int topArgb = ColorMath.withAlpha(item.argb(),
                        Math.min(ColorMath.alpha(item.argb()), AREA_TOP_ALPHA));
                int bottomArgb = ColorMath.withAlpha(item.argb(), 0);
                ctx.submitAreaGradient(pathX, pathY, count, bottom, topArgb, bottomArgb);
            }
            ctx.submitPolyline(pathX, pathY, count, item.argb(), Math.max(0.5f, item.thickness()),
                    item.dashed() ? Space.SM.value() : 0f, item.dashed() ? Space.XS.value() : 0f);
        }
        if (hoverIndex >= 0 && hoverIndex < xs.length) {
            fill(ctx, ColorRole.FOCUS_RING, xs[hoverIndex], top, 1f, bottom - top);
            for (int s = 0; s < series.size(); s++) {
                if (hoverIndex < ys[s].length) ctx.submitCircle(xs[hoverIndex], ys[s][hoverIndex], Space.XS.value(),
                        series.get(s).argb(), color(ColorRole.TEXT_PRIMARY), 1f);
            }
        }
        super.renderForeground(ctx);
    }
}
