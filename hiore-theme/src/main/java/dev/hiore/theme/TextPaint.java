package dev.hiore.theme;

import java.util.Objects;

/** Explicit foreground and optional glyph decoration for a custom readout. */
public record TextPaint(int argb, TextEffects effects) {
    public TextPaint {
        Objects.requireNonNull(effects, "effects");
    }
}
