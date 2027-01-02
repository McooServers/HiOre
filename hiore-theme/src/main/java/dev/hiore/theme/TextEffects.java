package dev.hiore.theme;

import dev.hiore.core.color.ColorMath;

/**
 * Reusable glyph decoration, measured in physical pixels after GUI and local scaling.
 * A transparent layer is disabled. A zero width also disables the outline.
 * Positive shadow offsets move right and down. Neither layer changes text metrics.
 */
public record TextEffects(int outlineArgb, float outlineWidthPx,
                          int shadowArgb, float shadowDxPx, float shadowDyPx) {
    public static final TextEffects NONE = new TextEffects(0, 0, 0, 0, 0);

    public TextEffects {
        if (!(outlineWidthPx >= 0 && outlineWidthPx <= 4)) {
            throw new IllegalArgumentException("Outline width must be in [0, 4] physical pixels");
        }
        if (!(Math.abs(shadowDxPx) <= Short.MAX_VALUE && Math.abs(shadowDyPx) <= Short.MAX_VALUE)) {
            throw new IllegalArgumentException("Expected finite shadow offsets within ±32767 physical pixels");
        }
    }

    public boolean hasOutline() {
        return outlineWidthPx > 0 && ColorMath.alpha(outlineArgb) != 0;
    }

    public boolean hasShadow() {
        return ColorMath.alpha(shadowArgb) != 0;
    }
}
