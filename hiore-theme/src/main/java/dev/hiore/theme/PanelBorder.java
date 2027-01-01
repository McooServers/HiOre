package dev.hiore.theme;

import java.util.Objects;

/** A stroke entirely inside the panel silhouette. */
public record PanelBorder(Border width, ColorRole color, float opacity) {
    public PanelBorder {
        Objects.requireNonNull(width);
        Objects.requireNonNull(color);
        PanelStyle.checkOpacity(opacity);
    }
}
