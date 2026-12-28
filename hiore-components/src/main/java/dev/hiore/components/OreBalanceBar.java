package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/** A [-1, 1] balance bar with a center zero marker and optional baseline cursor. */
public final class OreBalanceBar extends OreWidget {
    private float value;
    private float baseline = Float.NaN;
    private IText leftLabel;
    private IText rightLabel;

    public OreBalanceBar(ComponentContext context) {
        super(context);
        style().width(SizeToken.SCENE_WIDE.value()).height(SizeToken.CONTROL_HEIGHT_LG.value());
    }

    public OreBalanceBar setValue(float next) { value = clamp(next); return this; }
    public OreBalanceBar setBaseline(float next) { baseline = Float.isFinite(next) ? clamp(next) : Float.NaN; return this; }
    public OreBalanceBar setLabels(IText left, IText right) { leftLabel = left; rightLabel = right; return this; }
    public float value() { return value; }
    public float baseline() { return baseline; }

    @Override
    public void renderBackground(IRenderContext ctx) {
        FormAppearance form = context.theme().formAppearance();
        float x = bounds().x() + Space.LG.value();
        float y = bounds().y() + Space.MD.value();
        float w = Math.max(0f, bounds().width() - Space.LG.value() * 2f);
        float h = SizeToken.SLIDER_TRACK.value();
        fillForm(ctx, ColorRole.SLIDER_TRACK, x, y, w, h, form == FormAppearance.ROUNDED ? Radius.PILL : Radius.NONE);
        float center = x + w * 0.5f;
        fill(ctx, ColorRole.GAUGE_TICK, center, y - Space.XXS.value(), 1f, h + Space.XS.value());
        if (value != 0f) {
            float end = center + value * w * 0.5f;
            float start = Math.min(center, end);
            fillForm(ctx, value > 0f ? ColorRole.TOAST_SUCCESS_ACCENT : ColorRole.TOAST_ERROR_ACCENT,
                    start, y, Math.abs(end - center), h, form == FormAppearance.ROUNDED ? Radius.PILL : Radius.NONE);
        }
        if (Float.isFinite(baseline)) {
            float bx = center + baseline * w * 0.5f;
            fill(ctx, ColorRole.TEXT_SECONDARY, bx, y - Space.XS.value(), 1f, h + Space.MD.value());
        }
        super.renderBackground(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (leftLabel != null) text(ctx, leftLabel, bounds().x(), bounds().bottom() - Space.SM.value(), TypeRole.CAPTION, ColorRole.TEXT_SECONDARY);
        if (rightLabel != null) {
            var metrics = context.textMeasurer().measure(rightLabel, TypeRole.CAPTION, bounds().width());
            text(ctx, rightLabel, bounds().right() - metrics.width(), bounds().bottom() - Space.SM.value(), TypeRole.CAPTION, ColorRole.TEXT_SECONDARY);
        }
        super.renderForeground(ctx);
    }

    private static float clamp(float next) { return Float.isFinite(next) ? Math.max(-1f, Math.min(1f, next)) : 0f; }
}
