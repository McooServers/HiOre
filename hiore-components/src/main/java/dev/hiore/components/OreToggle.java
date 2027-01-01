package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.PanelStates;
import dev.hiore.theme.PanelStyle;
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

    private PanelStates trackStates;
    private PanelStates onTrackStates;
    private boolean initialized;
    private PanelStates thumbStates;

    public OreToggle setTrackStyle(PanelStyle style) {
        return setTrackStates(PanelStates.of(style));
    }

    public OreToggle setTrackStates(PanelStates styles) {
        if (styles != null) styles.validate(context.theme());
        trackStates = styles;
        onTrackStates = null;
        return this;
    }

    /** Blend the two track materials with the actual thumb position, including reversals. */
    public OreToggle setTrackStates(PanelStates off, PanelStates on) {
        java.util.Objects.requireNonNull(off, "off").validate(context.theme());
        java.util.Objects.requireNonNull(on, "on").validate(context.theme());
        java.util.Objects.requireNonNull(off.normal(), "off.normal");
        java.util.Objects.requireNonNull(on.normal(), "on.normal");
        trackStates = off;
        onTrackStates = on;
        return this;
    }

    public OreToggle setTrackStyles(PanelStyle off, PanelStyle on) {
        return setTrackStates(PanelStates.of(off), PanelStates.of(on));
    }

    public OreToggle setThumbStyle(PanelStyle style) {
        return setThumbStates(PanelStates.of(style));
    }

    public OreToggle setThumbStates(PanelStates styles) {
        if (styles != null) styles.validate(context.theme());
        thumbStates = styles;
        return this;
    }

    public OreToggle(ComponentContext context) {
        super(context);
        style().width(SizeToken.TOAST_MIN_HEIGHT.value()).height(Space.LG.value());
    }

    public boolean isOn() {
        return on;
    }

    /** Silent setter (no callback) for programmatic/initial state. */
    public void setOn(boolean on) {
        if (this.on == on) return;
        this.on = on;
        if (initialized && animated()) slide.setTarget(on ? 1 : 0);
        else slide.snap(on ? 1 : 0);
    }

    /** Registers a callback fired with the new state after the user toggles the control (P47). */
    public void setOnChanged(Consumer<Boolean> onChanged) {
        this.onChanged = onChanged;
    }

    private boolean animated() {
        return (onTrackStates != null || context.theme().toggleAppearance() == ToggleAppearance.ROUNDED)
                && !context.theme().reducedMotion();
    }

    @Override
    public void update(float deltaSeconds) {
        super.update(deltaSeconds);
        initialized = true;
        if (animated()) {
            slide.advance(deltaSeconds, context.theme().motion(Motion.SPRING));
        } else {
            slide.snap(on ? 1 : 0);
        }
    }

    @Override
    protected void activate() {
        initialized = true;
        setOn(!on);
        if (onChanged != null) {
            onChanged.accept(on);
        }
        context.sound().play(on ? SoundRole.TOGGLE_ON : SoundRole.TOGGLE_OFF, Border.HAIRLINE.value(), Border.HAIRLINE.value());
    }

    public float thumbProgress() {
        return animated() ? Math.clamp(slide.value(), 0f, 1f) : (on ? 1f : 0f);
    }

    private boolean drawTrack(IRenderContext ctx, float x, float y, float width, float height) {
        if (trackStates == null) return false;
        PanelStyle off = trackStates.resolve(state());
        if (onTrackStates == null) return panelPart(ctx, off, x, y, width, height);
        PanelStyle active = onTrackStates.resolve(state());
        float progress = thumbProgress();
        if (progress <= 0 || off.equals(active)) return panelPart(ctx, off, x, y, width, height);
        if (progress >= 1) return panelPart(ctx, active, x, y, width, height);
        ctx.pushPanelBlend();
        try {
            weightedPanel(ctx, off, 1 - progress, x, y, width, height);
            weightedPanel(ctx, active, progress, x, y, width, height);
        } finally {
            ctx.popPanelBlend();
        }
        return true;
    }

    private float thumbInset() {
        return context.theme().toggleAppearance() == ToggleAppearance.ORE ? 0 : Border.HAIRLINE.value();
    }

    public dev.hiore.core.geom.Rect2f thumbBounds(dev.hiore.core.geom.Rect2f out) {
        float thumb = SizeToken.TOGGLE_THUMB.value();
        float track = SizeToken.TOGGLE_TRACK.value();
        float inset = thumbInset();
        return out.set(bounds().x() + (bounds().width() - thumb - track) * 0.5f + track * thumbProgress() + inset,
                bounds().y() + (bounds().height() - thumb) * 0.5f + inset, thumb - 2 * inset, thumb - 2 * inset);
    }

    private final dev.hiore.core.geom.Rect2f thumbRect = new dev.hiore.core.geom.Rect2f();

    @Override
    public void renderBackground(IRenderContext ctx) {
        float thumb = SizeToken.TOGGLE_THUMB.value();
        float track = SizeToken.TOGGLE_TRACK.value();
        float width = thumb + track;
        float x = bounds().x() + (bounds().width() - width) * 0.5f;
        float y = bounds().y() + (bounds().height() - thumb) * 0.5f;
        thumbBounds(thumbRect);
        ToggleAppearance appearance = context.theme().toggleAppearance();
        ColorRole rail = appearance.track(on, state());
        ColorRole knob = appearance.thumb(state());
        if (!drawTrack(ctx, x, y, width, thumb)) {
            switch (appearance) {
                case ORE -> drawRail(ctx, x, y, thumb, track, rail);
                case FLAT -> fill(ctx, rail, x, y, width, thumb);
                case ROUNDED -> fillRounded(ctx, rail, x, y, width, thumb, thumb * 0.5f);
            }
        }
        float tx = thumbRect.x(), ty = thumbRect.y();
        if (thumbStates == null || !panelPart(ctx, thumbStates.resolve(state()), tx, ty,
                thumbRect.width(), thumbRect.height())) {
            switch (appearance) {
                case ORE -> drawThumb(ctx, tx, ty, thumb, track, knob);
                case FLAT -> fill(ctx, knob, tx, ty, track, track);
                case ROUNDED -> fillRounded(ctx, knob, tx, ty, track, track, track * 0.5f);
            }
        }
        drawFocus(ctx);
    }

    private void drawRail(IRenderContext ctx, float x, float y, float thumb, float track, ColorRole rail) {
        float tx = on ? x : x + thumb;
        float edge = Border.HAIRLINE.value();
        float thick = Border.THICK.value();
        float ty = y + edge;
        fill(ctx, ColorRole.BORDER_OUTER, tx, ty, track, track);
        fill(ctx, on ? ColorRole.ACCENT_HIGHLIGHT : ColorRole.SWITCH_TRACK_HIGHLIGHT,
                tx + edge, ty + edge, track - thick, track - thick);
        float inner = track - Space.XS.value();
        fill(ctx, rail, tx + thick, ty + thick, inner, inner);
    }

    private void drawThumb(IRenderContext ctx, float thumbX, float y, float thumb, float track, ColorRole knob) {
        float edge = Border.HAIRLINE.value();
        float thick = Border.THICK.value();
        fill(ctx, ColorRole.BORDER_OUTER, thumbX, y, thumb, thumb);
        fill(ctx, ColorRole.SWITCH_THUMB_HIGHLIGHT, thumbX + edge, y + edge, track, track);
        fill(ctx, knob, thumbX + thick, y + thick, track - thick, thumb - Space.XS.value() - edge);
        fill(ctx, ColorRole.SWITCH_THUMB_SHADOW, thumbX + edge, y + Space.MD.value(), track, thick);
    }
}
