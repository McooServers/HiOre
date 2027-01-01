package dev.hiore.components;

import dev.hiore.core.anim.Easings;
import dev.hiore.theme.LayerTransition;
import dev.hiore.theme.OreTheme;

/** Shared reversible time line for hosts and modals. Reversals keep the exact current sample. */
public final class LayerProgress {
    private float fraction;
    private float wait;
    private boolean visible;

    public LayerProgress(boolean initial) {
        snap(initial);
    }

    public void snap(boolean show) {
        visible = show;
        fraction = show ? 1 : 0;
        wait = 0;
    }

    public void target(boolean show, LayerTransition style, OreTheme theme) {
        if (style == null || theme.reducedMotion() || theme.motion(style.duration()) <= 0) {
            snap(show);
        } else if (visible != show) {
            visible = show;
            wait = fraction == 0 || fraction == 1 ? theme.motion(style.delay()) / 1000f : 0;
        }
    }

    public void advance(float delta, LayerTransition style, OreTheme theme) {
        if (style == null || theme.reducedMotion() || theme.motion(style.duration()) <= 0) {
            snap(visible);
            return;
        }
        if (!Float.isFinite(delta) || delta <= 0) return;
        float dt = Math.max(0, delta - wait);
        wait = Math.max(0, wait - delta);
        float step = dt * 1000f / theme.motion(style.duration());
        fraction = Math.clamp(fraction + (visible ? step : -step), 0f, 1f);
    }

    public float value() {
        return fraction == 0 || fraction == 1 ? fraction : Easings.ORE_ENTER.apply(fraction);
    }

    float fraction() { return fraction; }

    public boolean visible() { return visible; }
    public boolean hidden() { return !visible && fraction == 0; }

    public static float unit(float value) { return Float.isFinite(value) ? Math.clamp(value, 0, 1) : 0; }
}
