package dev.hiore.theme;

import java.util.Objects;

/** A box shadow, with positive X pointing right and positive Y pointing down. */
public record PanelShadow(boolean inset, Offset x, Offset y, Space blur, Offset spread,
                          ColorRole color, float opacity) {
    public static final int MAX_SHADOWS = 4;

    public PanelShadow {
        Objects.requireNonNull(x);
        Objects.requireNonNull(y);
        Objects.requireNonNull(blur);
        Objects.requireNonNull(spread);
        Objects.requireNonNull(color);
        PanelStyle.checkOpacity(opacity);
    }

    public record Offset(Space space, boolean negative) {
        public static final Offset ZERO = of(Space.NONE);

        public Offset {
            Objects.requireNonNull(space);
        }

        public static Offset of(Space space) {
            return new Offset(space, false);
        }

        public static Offset minus(Space space) {
            return new Offset(space, true);
        }

        public float resolve(OreTheme theme) {
            float value = theme.space(space);
            return negative ? -value : value;
        }
    }
}
