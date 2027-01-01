package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.color.ColorMath;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.Arrays;
import java.util.List;

/** Cached 3–8 axis radar chart for comparing normalized capability series. */
public final class OreRadarChart extends OreWidget {
    public record Series(IText label, float[] values, int argb, boolean dashed, boolean areaFill) {
        public Series {
            if (label == null || values == null || values.length == 0) throw new NullPointerException("series");
        }
    }

    private static final int AREA_FILL_ALPHA = 56;
    private static final float AXIS_CENTER_THRESHOLD = 0.25f;
    private static final float AXIS_VERTICAL_THRESHOLD = 0.5f;

    private IText[] axes = new IText[0];
    private List<Series> series = List.of();
    private int levels = 4;
    private int hoverAxis = -1;
    private final float[] gridX = new float[8];
    private final float[] gridY = new float[8];
    private final float[] dataX = new float[9];
    private final float[] dataY = new float[9];
    private final float[] spokeX = new float[2];
    private final float[] spokeY = new float[2];

    public OreRadarChart(ComponentContext context) {
        super(context);
        style().width(SizeToken.TAB_WIDTH_LG.value()).height(SizeToken.TAB_WIDTH_LG.value());
    }

    public OreRadarChart setAxes(IText[] next) {
        axes = next == null ? new IText[0] : Arrays.copyOf(next, Math.min(8, next.length));
        return this;
    }

    public OreRadarChart setSeries(List<Series> next) {
        series = next == null ? List.of() : List.copyOf(next.subList(0, Math.min(2, next.size())));
        return this;
    }

    public OreRadarChart setLevels(int next) {
        levels = Math.max(1, Math.min(6, next));
        return this;
    }

    public int hoverAxis() { return hoverAxis; }

    @Override
    public boolean pointerMove(float x, float y) {
        float cx = bounds().x() + bounds().width() * 0.5f;
        float cy = bounds().y() + bounds().height() * 0.5f;
        float dx = x - cx;
        float dy = y - cy;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        float radius = Math.max(1f, Math.min(bounds().width(), bounds().height()) * 0.38f);
        if (distance > radius + Space.LG.value() || axes.length < 3) {
            hoverAxis = -1;
            return false;
        }
        float angle = (float) Math.atan2(dy, dx) + (float) Math.PI * 0.5f;
        if (angle < 0f) angle += (float) (Math.PI * 2f);
        hoverAxis = Math.max(0, Math.min(axes.length - 1,
                Math.round(angle / ((float) (Math.PI * 2f) / axes.length)) % axes.length));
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
        int count = axes.length;
        if (count < 3) { super.renderForeground(ctx); return; }
        float cx = bounds().x() + bounds().width() * 0.5f;
        float cy = bounds().y() + bounds().height() * 0.5f;
        float radius = Math.max(1f, Math.min(bounds().width(), bounds().height()) * 0.34f);
        for (int level = 1; level <= levels; level++) {
            float scale = radius * level / levels;
            points(cx, cy, scale, count, gridX, gridY);
            ctx.submitPolygon(gridX, gridY, count, 0, color(ColorRole.GAUGE_TICK), 1f);
        }
        float labelRadius = radius + Space.SM.value() + Space.XXS.value();
        int spokeColor = color(ColorRole.GAUGE_TICK);
        for (int i = 0; i < count; i++) {
            float angle = -((float) Math.PI * 0.5f) + (float) (Math.PI * 2d) * i / count;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            float x = cx + cos * radius;
            float y = cy + sin * radius;
            spokeX[0] = cx;
            spokeY[0] = cy;
            spokeX[1] = x;
            spokeY[1] = y;
            ctx.submitPolyline(spokeX, spokeY, 2, spokeColor, 1f, 0f, 0f);
            if (axes[i] != null) {
                TextMetrics metrics = context.textMeasurer().measure(axes[i], TypeRole.CAPTION, bounds().width());
                float lx = cx + cos * labelRadius;
                float ly = cy + sin * labelRadius;
                float drawX;
                if (Math.abs(cos) < AXIS_CENTER_THRESHOLD) {
                    drawX = lx - metrics.width() * 0.5f;
                } else if (cos > 0f) {
                    drawX = lx;
                } else {
                    drawX = lx - metrics.width();
                }
                float drawY;
                if (sin < -AXIS_VERTICAL_THRESHOLD) {
                    drawY = cy + sin * (radius + Space.XS.value()) - metrics.height();
                } else if (sin > AXIS_VERTICAL_THRESHOLD) {
                    drawY = cy + sin * (radius + Space.XS.value());
                } else {
                    drawY = textCenterY(ly - metrics.height() * 0.5f, metrics.height(), metrics);
                }
                text(ctx, axes[i], drawX, drawY, TypeRole.CAPTION, ColorRole.TEXT_SECONDARY);
            }
        }
        for (Series item : series) {
            pointsForSeries(cx, cy, radius, count, item.values(), dataX, dataY);
            int fillArgb = item.areaFill()
                    ? ColorMath.withAlpha(item.argb(), Math.min(ColorMath.alpha(item.argb()), AREA_FILL_ALPHA))
                    : 0;
            if (item.dashed()) {
                if (fillArgb != 0) {
                    ctx.submitPolygon(dataX, dataY, count, fillArgb, 0, 0f);
                }
                dataX[count] = dataX[0];
                dataY[count] = dataY[0];
                ctx.submitPolyline(dataX, dataY, count + 1, item.argb(), 1f, Space.SM.value(), Space.XS.value());
            } else {
                ctx.submitPolygon(dataX, dataY, count, fillArgb, item.argb(), 1f);
            }
            for (int i = 0; i < count; i++) ctx.submitCircle(dataX[i], dataY[i], Space.XXS.value(),
                    item.argb(), color(ColorRole.TEXT_PRIMARY), 1f);
        }
        if (hoverAxis >= 0 && hoverAxis < count) {
            float x = cx + (float) Math.cos(-Math.PI * 0.5d + Math.PI * 2d * hoverAxis / count) * radius;
            float y = cy + (float) Math.sin(-Math.PI * 0.5d + Math.PI * 2d * hoverAxis / count) * radius;
            ctx.submitCircle(x, y, Space.SM.value(), color(ColorRole.TEXT_PRIMARY), color(ColorRole.FOCUS_RING), 1f);
        }
        super.renderForeground(ctx);
    }

    private static void points(float cx, float cy, float radius, int count, float[] xs, float[] ys) {
        for (int i = 0; i < count; i++) {
            double angle = -Math.PI * 0.5d + Math.PI * 2d * i / count;
            xs[i] = cx + (float) Math.cos(angle) * radius;
            ys[i] = cy + (float) Math.sin(angle) * radius;
        }
    }

    private static void pointsForSeries(float cx, float cy, float radius, int count, float[] values,
                                        float[] xs, float[] ys) {
        for (int i = 0; i < count; i++) {
            float value = i < values.length && Float.isFinite(values[i]) ? Math.max(0f, Math.min(1f, values[i])) : 0f;
            double angle = -Math.PI * 0.5d + Math.PI * 2d * i / count;
            xs[i] = cx + (float) Math.cos(angle) * radius * value;
            ys[i] = cy + (float) Math.sin(angle) * radius * value;
        }
    }
}
