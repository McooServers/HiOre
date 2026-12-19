package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Spring;
import dev.hiore.theme.Motion;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;
import dev.hiore.theme.SoundRole;
import dev.hiore.theme.ToggleAppearance;

import java.util.function.Consumer;

public final class OreToggle extends OreInteractive {
    private final Spring slide = new Spring();
    private boolean on;
    private Consumer<Boolean> onChanged;

    public OreToggle(ComponentContext context) {
        super(context);
        style().width(SizeToken.TOAST_MIN_HEIGHT.value()).height(Space.LG.value());
    }

    public boolean isOn() {
        return on;
    }

    /** Silent setter (no callback) for programmatic/initial state. */
    public void setOn(boolean on) {
        this.on = on;
        slide.snap(on ? 1 : 0);
    }

    /** Registers a callback fired with the new state after the user toggles the control (P47). */
    public void setOnChanged(Consumer<Boolean> onChanged) {
        this.onChanged = onChanged;
    }

    private boolean animated() {
        return context.theme().toggleAppearance() == ToggleAppearance.ROUNDED && !context.theme().reducedMotion();
    }

    @Override
    public void update(float deltaSeconds) {
        super.update(deltaSeconds);
        if (animated()) {
            slide.advance(deltaSeconds, context.theme().motion(Motion.SPRING));
        } else {
            slide.snap(on ? 1 : 0);
        }
    }

    @Override
    protected void activate() {
        on = !on;
        if (animated()) {
            slide.setTarget(on ? 1 : 0);
        } else {
            slide.snap(on ? 1 : 0);
        }
        if (onChanged != null) {
            onChanged.accept(on);
        }
        context.sound().play(on ? SoundRole.TOGGLE_ON : SoundRole.TOGGLE_OFF, Border.HAIRLINE.value(), Border.HAIRLINE.value());
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float thumb = SizeToken.TOGGLE_THUMB.value();
        float track = SizeToken.TOGGLE_TRACK.value();
        float width = thumb + track;
        float x = bounds().x() + (bounds().width() - width) * 0.5f;
        float y = bounds().y() + (bounds().height() - thumb) * 0.5f;
        float progress = animated() ? Math.clamp(slide.value(), 0f, 1f) : (on ? 1f : 0f);
        float thumbX = x + track * progress;
        ToggleAppearance appearance = context.theme().toggleAppearance();
        ColorRole rail = appearance.track(on, state());
        ColorRole knob = appearance.thumb(state());
        float inset = Border.HAIRLINE.value();
        switch (appearance) {
            case ORE -> drawOre(ctx, x, y, thumbX, thumb, track, rail, knob);
            case FLAT -> {
                fill(ctx, rail, x, y, width, thumb);
                fill(ctx, knob, thumbX + inset, y + inset, track, track);
            }
            case ROUNDED -> {
                fillRounded(ctx, rail, x, y, width, thumb, thumb * 0.5f);
                fillRounded(ctx, knob, thumbX + inset, y + inset, track, track, track * 0.5f);
            }
        }
        drawFocus(ctx);
    }

    private void drawOre(IRenderContext ctx, float x, float y, float thumbX, float thumb, float track,
                         ColorRole rail, ColorRole knob) {
        float tx = on ? x : x + thumb;
        float edge = Border.HAIRLINE.value();
        float thick = Border.THICK.value();
        float ty = y + edge;
        fill(ctx, ColorRole.BORDER_OUTER, tx, ty, track, track);
        fill(ctx, on ? ColorRole.ACCENT_HIGHLIGHT : ColorRole.SWITCH_TRACK_HIGHLIGHT,
                tx + edge, ty + edge, track - thick, track - thick);
        float inner = track - Space.XS.value();
        fill(ctx, rail, tx + thick, ty + thick, inner, inner);
        fill(ctx, ColorRole.BORDER_OUTER, thumbX, y, thumb, thumb);
        fill(ctx, ColorRole.SWITCH_THUMB_HIGHLIGHT, thumbX + edge, y + edge, track, track);
        fill(ctx, knob, thumbX + thick, y + thick, track - thick, thumb - Space.XS.value() - edge);
        fill(ctx, ColorRole.SWITCH_THUMB_SHADOW, thumbX + edge, y + Space.MD.value(), track, thick);
    }
}
