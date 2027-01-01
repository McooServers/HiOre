package dev.hiore.theme;

import java.util.Objects;

/** Camera distance is measured in page spans. Zero selects orthographic projection. */
public record PageTransition(Axis axis, float degrees, float perspective, Motion duration) {
    public enum Axis { X, Y }

    public static final PageTransition DEFAULT = new PageTransition(Axis.Y, 22f, 2f, Motion.SLOW);

    public PageTransition {
        Objects.requireNonNull(axis, "axis");
        Objects.requireNonNull(duration, "duration");
        if (!(degrees >= 0 && degrees < 90)) throw new IllegalArgumentException("degrees");
        if (perspective != 0 && (!(perspective >= 1) || !Float.isFinite(perspective))) {
            throw new IllegalArgumentException("perspective");
        }
    }
}
