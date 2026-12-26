package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.Space;
import dev.hiore.theme.Motion;
import dev.hiore.theme.TypeRole;

public final class OreProgressBar extends OreWidget {
    private final ProgressStyle progressStyle;
    private float value;
    private float elapsed;
    private IText text;

    public OreProgressBar(ComponentContext context, ProgressStyle progressStyle) {
        super(context);
        this.progressStyle = progressStyle;
        style().width(SizeToken.SLIDER_WIDTH.value()).height(SizeToken.CONTROL_HEIGHT_MD.value());
    }

    public void setValue(float value) {
        this.value = Math.max(0f, Math.min(Border.HAIRLINE.value(), value));
    }

    public float value() {
        return value;
    }

    public void setText(IText text) {
        this.text = text;
    }

    @Override
    public void update(float deltaSeconds) {
        elapsed += deltaSeconds;
        super.update(deltaSeconds);
    }

    private float trackWidth(float totalW, FormAppearance form) {
        if (form != FormAppearance.ORE && text != null && progressStyle != ProgressStyle.CONTINUOUS) {
            TextMetrics metrics = context.textMeasurer().measure(text, TypeRole.CAPTION, 0f);
            return Math.max(Space.LG.value(), totalW - metrics.width() - Space.SM.value());
        }
        return totalW;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y() + (Space.XS.value() + Border.LIP_PANEL.value());
        float w = bounds().width();
        float trackH = SizeToken.SLIDER_TRACK.value();
        FormAppearance form = context.theme().formAppearance();
        if (form != FormAppearance.ORE) {
            float barW = trackWidth(w, form);
            Radius radius = form == FormAppearance.ROUNDED ? Radius.PILL : Radius.NONE;
            fillForm(ctx, ColorRole.SLIDER_TRACK, x, y, barW, trackH, radius);
            if (progressStyle == ProgressStyle.INDETERMINATE) {
                float period = Motion.INDETERMINATE_PERIOD.millis() / 1000f;
                float sweep = (elapsed % period) / period;
                float segment = Space.XL.value();
                float segmentX = x + Math.max(0f, barW - segment) * sweep;
                fillForm(ctx, ColorRole.ACCENT_DEFAULT, segmentX, y, segment, trackH, radius);
            } else {
                float fillW = Math.max(0f, barW * value);
                if (fillW > 0f) {
                    fillForm(ctx, ColorRole.ACCENT_DEFAULT, x, y, fillW, trackH, radius);
                }
                if (progressStyle == ProgressStyle.SEGMENTED) {
                    float step = Space.SM.value();
                    for (float sx = x + step; sx <= x + barW - step; sx += step) {
                        fill(ctx, ColorRole.SURFACE_SUNKEN, sx, y, Border.HAIRLINE.value(), trackH);
                    }
                }
            }
            return;
        }
        float fillWidth = Math.max(0f, (w - Border.THICK.value()) * value);

        fill(ctx, ColorRole.BORDER_OUTER, x, y, w, Space.XS.value() + Space.XXS.value());
        fill(ctx, ColorRole.SLIDER_TRACK_HIGHLIGHT, x + Border.HAIRLINE.value(), y + Border.HAIRLINE.value(), w - Border.THICK.value(), Border.THICK.value());
        fill(ctx, ColorRole.SLIDER_TRACK, x + Border.HAIRLINE.value(), y + (Border.THICK.value() + Border.HAIRLINE.value()), w - Border.THICK.value(), Border.THICK.value());
        if (progressStyle == ProgressStyle.INDETERMINATE) {
            float period = Motion.INDETERMINATE_PERIOD.millis() / 1000f;
            float sweep = (elapsed % period) / period;
            float segment = Space.XL.value();
            float segmentX = x + Border.HAIRLINE.value() + (w - segment - Border.THICK.value()) * sweep;
            fill(ctx, ColorRole.ACCENT_HIGHLIGHT, segmentX, y + Border.HAIRLINE.value(), segment, Border.THICK.value());
            fill(ctx, ColorRole.ACCENT_DEFAULT, segmentX, y + (Border.THICK.value() + Border.HAIRLINE.value()), segment, Border.THICK.value());
        } else {
            fill(ctx, ColorRole.ACCENT_HIGHLIGHT, x + Border.HAIRLINE.value(), y + Border.HAIRLINE.value(), fillWidth, Border.THICK.value());
            fill(ctx, ColorRole.ACCENT_DEFAULT, x + Border.HAIRLINE.value(), y + (Border.THICK.value() + Border.HAIRLINE.value()), fillWidth, Border.THICK.value());
            if (progressStyle == ProgressStyle.SEGMENTED) {
                for (float sx = x + Space.SM.value(); sx < x + w - Border.THICK.value(); sx += Space.SM.value()) {
                    fill(ctx, ColorRole.SURFACE_SUNKEN, sx, y + Border.HAIRLINE.value(), Border.HAIRLINE.value(), Space.XS.value());
                }
            }
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (text == null || progressStyle == ProgressStyle.CONTINUOUS) {
            return;
        }
        FormAppearance form = context.theme().formAppearance();
        TextMetrics metrics = context.textMeasurer().measure(text, TypeRole.CAPTION, 0f);
        float textX = form != FormAppearance.ORE
                ? bounds().x() + bounds().width() - metrics.width()
                : bounds().x() + (bounds().width() - metrics.width()) * 0.5f;
        text(ctx, text, textX, textCenterY(bounds().y(), bounds().height(), metrics),
                TypeRole.CAPTION, ColorRole.TEXT_PRIMARY);
    }
}