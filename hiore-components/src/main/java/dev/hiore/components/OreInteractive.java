package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Easing;
import dev.hiore.core.anim.Easings;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Motion;
import dev.hiore.theme.Space;
import dev.hiore.theme.ControlState;

public abstract class OreInteractive extends OreWidget {
    private boolean enabled = true;
    private boolean hovered;
    private boolean pressed;
    private boolean outside;
    private boolean focused;
    private boolean focusRingVisible;
    private boolean updated;
    private ControlState transitionFrom = ControlState.DEFAULT;
    private ControlState lastState = ControlState.DEFAULT;
    private float transitionElapsed;
    private float transitionDuration;
    private Easing transitionEasing = Easings.ORE_STANDARD;

    protected OreInteractive(ComponentContext context) {
        super(context);
    }

    public ControlState state() {
        if (!enabled) {
            return ControlState.DISABLED;
        }
        if (pressed && !outside) {
            return ControlState.PRESSED;
        }
        if (hovered) {
            return ControlState.HOVER;
        }
        if (focused) {
            return ControlState.FOCUSED;
        }
        return ControlState.DEFAULT;
    }

    protected boolean animateMaterial() { return false; }

    @Override
    public void update(float deltaSeconds) {
        ControlState now = state();
        if (now != lastState) {
            transitionFrom = lastState;
            lastState = now;
            transitionElapsed = 0f;
            if (animateMaterial()) {
                boolean instant = now == ControlState.DISABLED || transitionFrom == ControlState.DISABLED;
                Motion timing = now == ControlState.PRESSED || now == ControlState.FOCUSED
                        || transitionFrom == ControlState.PRESSED || transitionFrom == ControlState.FOCUSED
                        ? Motion.FAST : Motion.BASE;
                transitionDuration = instant ? 0f : context.theme().motion(timing) / 1000f;
                transitionEasing = transitionFrom == ControlState.PRESSED ? Easings.ORE_EXIT : Easings.ORE_STANDARD;
            } else if (now == ControlState.PRESSED || now == ControlState.FOCUSED
                    || transitionFrom == ControlState.FOCUSED) {
                transitionDuration = 0f;
                transitionEasing = Easings.ORE_STANDARD;
            } else if (transitionFrom == ControlState.PRESSED && now == ControlState.HOVER) {
                transitionDuration = Motion.FAST.millis() / 1000f;
                transitionEasing = Easings.ORE_EXIT;
            } else if (now == ControlState.DISABLED) {
                transitionDuration = Motion.FAST.millis() / 1000f;
                transitionEasing = Easings.ORE_EXIT;
            } else {
                transitionDuration = Motion.BASE.millis() / 1000f;
                transitionEasing = Easings.ORE_STANDARD;
            }
        }
        if (context.theme().reducedMotion()) {
            transitionDuration = 0f;
        }
        if (transitionDuration > 0f) {
            transitionElapsed = Math.min(transitionDuration, transitionElapsed + deltaSeconds);
        }
        super.update(deltaSeconds);
        updated = true;
    }

    /**
     * Eased progress from the previous state to the current state. Returns 1 for instant
     * transitions and after the timed transition settles.
     */
    public float transition() {
        if (transitionDuration <= 0f) {
            return 1f;
        }
        return transitionEasing.apply(Math.min(1f, transitionElapsed / transitionDuration));
    }

    public ControlState transitionFrom() {
        return transitionFrom;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            hovered = false;
            pressed = false;
        }
        // A control configured before its first update must start settled in its real state,
        // otherwise an initially disabled control flashes DEFAULT for Motion.FAST (issue 7).
        if (!updated) {
            lastState = state();
            transitionFrom = lastState;
            transitionDuration = 0f;
            transitionElapsed = 0f;
        }
    }

    @Override
    void cancelPress() {
        pressed = false;
        outside = false;
    }

    @Override
    public boolean isFocused() {
        return focused;
    }

    public boolean isFocusRingVisible() {
        return focusRingVisible;
    }

    public void setFocusRingVisible(boolean visible) {
        this.focusRingVisible = visible;
    }

    @Override
    public void setFocused(boolean focused) {
        this.focused = focused;
    }

    @Override
    public void setHovered(boolean hovered) {
        this.hovered = enabled && hovered;
    }

    @Override
    public boolean isFocusable() {
        return enabled && !isQuarantined();
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!enabled || !contains(x, y)) {
            return false;
        }
        outside = false;
        pressed = true;
        return true;
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!pressed || !animateMaterial()) return super.pointerMove(x, y);
        outside = !contains(x, y);
        setHovered(!outside);
        return true;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (!pressed) {
            return false;
        }
        pressed = false;
        if (animateMaterial()) setHovered(contains(x, y));
        if (enabled && contains(x, y)) {
            activate();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!enabled) {
            return false;
        }
        if (key == KeyCodes.ENTER || key == KeyCodes.SPACE) {
            activate();
            return true;
        }
        return false;
    }

    protected void activate() {
    }

    protected void drawFocus(IRenderContext ctx) {
        if (focusRingVisible && focused && enabled) {
            outline(ctx, ColorRole.FOCUS_RING, bounds().x() - Border.THICK.value(), bounds().y() - Border.THICK.value(),
                    bounds().width() + Space.XS.value(), bounds().height() + Space.XS.value(), Border.THICK.value());
        }
    }
}
