package dev.hiore.theme;

import java.util.Objects;

/** Phase is measured in dash periods. The miter limit is a multiple of half the stroke width. */
public record StrokeStyle(Border width, Join join, Cap cap, float miterLimit, Space dash, Space gap, float phase) {
    public enum Join { ROUND, MITER }
    public enum Cap { ROUND, FLAT }

    public StrokeStyle {
        Objects.requireNonNull(width);
        Objects.requireNonNull(join);
        Objects.requireNonNull(cap);
        Objects.requireNonNull(dash);
        Objects.requireNonNull(gap);
        if (!(miterLimit >= 1 && miterLimit <= 16) || !Float.isFinite(phase)) {
            throw new IllegalArgumentException("Invalid miter limit or phase");
        }
    }

    public static StrokeStyle solid(Border width) {
        return new StrokeStyle(width, Join.ROUND, Cap.ROUND, 4f, Space.NONE, Space.NONE, 0f);
    }
}
