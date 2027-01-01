package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.PanelStates;
import dev.hiore.theme.PanelStyle;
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

    private PanelStates trackStates;
    private PanelStates fillStates;
    private PanelStates knobStates;

    public OreSlider setTrackStyle(PanelStyle style) {
        return setTrackStates(PanelStates.of(style));
    }

    public OreSlider setTrackStates(PanelStates styles) {
        if (styles != null) styles.validate(context.theme());
        trackStates = styles;
        return this;
    }

    public OreSlider setFillStyle(PanelStyle style) {
        return setFillStates(PanelStates.of(style));
    }

    public OreSlider setFillStates(PanelStates styles) {
        if (styles != null) styles.validate(context.theme());
        fillStates = styles;
        return this;
    }

    public OreSlider setKnobStyle(PanelStyle style) {
        return setKnobStates(PanelStates.of(style));
    }

    public OreSlider setKnobStates(PanelStates styles) {
        if (styles != null) styles.validate(context.theme());
        knobStates = styles;
        return this;
    }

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

    public float knobProgress() {
        return animated() ? Math.clamp(thumbSpring.value(), 0f, 1f) : value;
    }

    public dev.hiore.core.geom.Rect2f knobBounds(dev.hiore.core.geom.Rect2f out) {
        float w = SizeToken.SLIDER_KNOB_W.value(), h = SizeToken.SLIDER_KNOB_H.value();
        return out.set(bounds().x() + (bounds().width() - w) * knobProgress(),
                bounds().y() + (bounds().height() - h) * 0.5f, w, h);
    }

    private final dev.hiore.core.geom.Rect2f knobRect = new dev.hiore.core.geom.Rect2f();

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x(), w = bounds().width();
        float track = SizeToken.SLIDER_TRACK.value();
        float trackY = bounds().y() + (bounds().height() - track) * 0.5f;
        knobBounds(knobRect);
        float thumbX = knobRect.x(), thumbY = knobRect.y(), knobW = knobRect.width(), knobH = knobRect.height();
        FormAppearance form = context.theme().formAppearance();
        Radius radius = form == FormAppearance.ROUNDED ? Radius.PILL : Radius.NONE;
        float edge = Border.HAIRLINE.value(), thick = Border.THICK.value();
        if (trackStates == null || !panelPart(ctx, trackStates.resolve(state()), x, trackY, w, track)) {
            if (form == FormAppearance.ORE) {
                fill(ctx, ColorRole.BORDER_OUTER, x, trackY, w, track);
                fill(ctx, ColorRole.SLIDER_TRACK_HIGHLIGHT, x + edge, trackY + edge, w - thick, thick);
                fill(ctx, ColorRole.SLIDER_TRACK, x + edge, trackY + thick + edge, w - thick, thick);
            } else {
                fillForm(ctx, ColorRole.SLIDER_TRACK, x, trackY, w, track, radius);
            }
        }
        float toCenter = thumbX - x + knobW * 0.5f;
        if (fillStates == null || !panelPart(ctx, fillStates.resolve(state()), x, trackY, toCenter, track)) {
            if (form == FormAppearance.ORE) {
                float filled = Math.max(0f, (w - thick) * value);
                fill(ctx, ColorRole.ACCENT_HIGHLIGHT, x + edge, trackY + edge, filled, thick);
                fill(ctx, ColorRole.ACCENT_DEFAULT, x + edge, trackY + thick + edge, filled, thick);
            } else {
                fillForm(ctx, isEnabled() ? ColorRole.ACCENT_DEFAULT : ColorRole.ACCENT_DISABLED,
                        x, trackY, toCenter, track, radius);
            }
        }
        if (knobStates == null || !panelPart(ctx, knobStates.resolve(state()), thumbX, thumbY, knobW, knobH)) {
            if (form == FormAppearance.ORE) {
                fill(ctx, ColorRole.BORDER_OUTER, thumbX, thumbY, knobW, knobH);
                fill(ctx, ColorRole.SLIDER_THUMB_HIGHLIGHT, thumbX + edge, thumbY + edge, knobW - thick, knobH - thick);
                fill(ctx, ColorRole.SLIDER_KNOB, thumbX + thick, thumbY + thick, knobW - Space.XS.value(), knobH - thick - edge);
                fill(ctx, ColorRole.SLIDER_THUMB_SHADOW, thumbX + edge, thumbY + knobH - thick - edge, knobW - thick, thick);
            } else {
                fillForm(ctx, isEnabled() ? ColorRole.SLIDER_KNOB : ColorRole.TEXT_DISABLED,
                        thumbX, thumbY, knobW, knobH, radius);
            }
        }
        drawFocus(ctx);
    }
}
