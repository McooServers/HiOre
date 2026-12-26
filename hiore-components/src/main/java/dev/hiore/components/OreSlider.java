package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.theme.Motion;
import dev.hiore.theme.Space;
import dev.hiore.theme.Border;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.SizeToken;

import java.util.function.Consumer;

public final class OreSlider extends OreInteractive {
    private final SliderMode mode;
    private final Spring thumbSpring = new Spring();
    private float value;
    private boolean dragging;
    private Consumer<Float> onChanged;

    public OreSlider(ComponentContext context, SliderMode mode) {
        super(context);
        this.mode = mode;
        style().width(SizeToken.SLIDER_WIDTH.value()).height(SizeToken.CONTROL_HEIGHT_MD.value());
    }

    public float value() {
        return value;
    }

    /** Silent setter (no callback) for programmatic/initial state. */
    public void setValue(float value) {
        this.value = clamp(value);
        thumbSpring.snap(this.value);
    }

    /** Registers a callback fired with the new value after the user changes the control (P47). */
    public void setOnChanged(Consumer<Float> onChanged) {
        this.onChanged = onChanged;
    }

    private boolean animated() {
        return context.theme().formAppearance() == FormAppearance.ROUNDED && !context.theme().reducedMotion();
    }

    @Override
    public void update(float deltaSeconds) {
        super.update(deltaSeconds);
        if (animated() && !dragging) {
            thumbSpring.advance(deltaSeconds, context.theme().motion(Motion.SPRING));
        } else {
            thumbSpring.snap(value);
        }
    }

    private void changeValue(float value) {
        float next = clamp(value);
        if (next != this.value) {
            this.value = next;
            if (animated() && !dragging) {
                thumbSpring.setTarget(next);
            } else {
                thumbSpring.snap(next);
            }
            if (onChanged != null) {
                onChanged.accept(next);
            }
        }
    }

    private float clamp(float value) {
        float clamped = Math.max(0f, Math.min(Border.HAIRLINE.value(), value));
        return mode == SliderMode.DISCRETE_TICKS ? Math.round(clamped * 10f) / 10f : clamped;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!isEnabled() || !contains(x, y)) {
            return false;
        }
        dragging = true;
        updateValue(x);
        return true;
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!dragging) {
            return false;
        }
        updateValue(x);
        return true;
    }

    @Override
    void cancelPress() {
        super.cancelPress();
        dragging = false;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (!dragging) {
            return false;
        }
        dragging = false;
        updateValue(x);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!isEnabled()) {
            return false;
        }
        if (key == KeyCodes.LEFT) {
            changeValue(value - (mode == SliderMode.DISCRETE_TICKS ? 0.1f : 0.05f));
            return true;
        }
        if (key == KeyCodes.RIGHT) {
            changeValue(value + (mode == SliderMode.DISCRETE_TICKS ? 0.1f : 0.05f));
            return true;
        }
        return false;
    }

    private void updateValue(float mouseX) {
        float ratio = (mouseX - bounds().x()) / Math.max(Border.HAIRLINE.value(), bounds().width());
        changeValue(ratio);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float track = SizeToken.SLIDER_TRACK.value();
        float knobW = SizeToken.SLIDER_KNOB_W.value();
        float knobH = SizeToken.SLIDER_KNOB_H.value();
        float trackY = y + (bounds().height() - track) * 0.5f;
        FormAppearance form = context.theme().formAppearance();
        if (form != FormAppearance.ORE) {
            float visual = animated() ? Math.clamp(thumbSpring.value(), 0f, 1f) : value;
            Radius radius = form == FormAppearance.ROUNDED ? Radius.PILL : Radius.NONE;
            float thumbX = x + (w - knobW) * visual;
            float thumbY = y + (bounds().height() - knobH) * 0.5f;
            fillForm(ctx, ColorRole.SLIDER_TRACK, x, trackY, w, track, radius);
            fillForm(ctx, isEnabled() ? ColorRole.ACCENT_DEFAULT : ColorRole.ACCENT_DISABLED,
                    x, trackY, thumbX - x + knobW * 0.5f, track, radius);
            fillForm(ctx, isEnabled() ? ColorRole.SLIDER_KNOB : ColorRole.TEXT_DISABLED,
                    thumbX, thumbY, knobW, knobH, radius);
            drawFocus(ctx);
            return;
        }
        float fillWidth = Math.max(0f, (w - Border.THICK.value()) * value);

        fill(ctx, ColorRole.BORDER_OUTER, x, trackY, w, track);
        fill(ctx, ColorRole.SLIDER_TRACK_HIGHLIGHT, x + Border.HAIRLINE.value(), trackY + Border.HAIRLINE.value(), w - Border.THICK.value(), Border.THICK.value());
        fill(ctx, ColorRole.SLIDER_TRACK, x + Border.HAIRLINE.value(), trackY + (Border.THICK.value() + Border.HAIRLINE.value()), w - Border.THICK.value(), Border.THICK.value());
        fill(ctx, ColorRole.ACCENT_HIGHLIGHT, x + Border.HAIRLINE.value(), trackY + Border.HAIRLINE.value(), fillWidth, Border.THICK.value());
        fill(ctx, ColorRole.ACCENT_DEFAULT, x + Border.HAIRLINE.value(), trackY + (Border.THICK.value() + Border.HAIRLINE.value()), fillWidth, Border.THICK.value());


        float thumbX = x + (w - knobW) * value;
        float thumbY = y + (bounds().height() - knobH) * 0.5f;
        fill(ctx, ColorRole.BORDER_OUTER, thumbX, thumbY, knobW, knobH);
        fill(ctx, ColorRole.SLIDER_THUMB_HIGHLIGHT, thumbX + Border.HAIRLINE.value(), thumbY + Border.HAIRLINE.value(), knobW - Border.THICK.value(), knobH - Border.THICK.value());
        fill(ctx, ColorRole.SLIDER_KNOB, thumbX + Border.THICK.value(), thumbY + Border.THICK.value(), knobW - Space.XS.value(), knobH - (Border.THICK.value() + Border.HAIRLINE.value()));
        fill(ctx, ColorRole.SLIDER_THUMB_SHADOW, thumbX + Border.HAIRLINE.value(), thumbY + knobH - (Border.THICK.value() + Border.HAIRLINE.value()), knobW - Border.THICK.value(), Border.THICK.value());
        drawFocus(ctx);
    }
}
