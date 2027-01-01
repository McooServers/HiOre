package dev.hiore.theme;

import java.util.Objects;

/** Reversible group fade and centre zoom. Delay applies only at the beginning of a direction. */
public record LayerTransition(Motion duration, Motion delay, float fromScale, Space fromY) {
    public static final LayerTransition FLOATING = new LayerTransition(Motion.SLOW, Motion.INSTANT, 0.92f, Space.SM);

    public LayerTransition {
        Objects.requireNonNull(duration);
        Objects.requireNonNull(delay);
        Objects.requireNonNull(fromY);
        if (!(fromScale > 0) || !Float.isFinite(fromScale)) throw new IllegalArgumentException("fromScale");
    }

    public float scale(float progress) { return 1f + (fromScale - 1f) * (1f - progress); }
    public float offset(OreTheme theme, float progress) { return theme.space(fromY) * (1f - progress); }
}
