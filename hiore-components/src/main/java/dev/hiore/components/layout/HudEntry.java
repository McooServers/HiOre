package dev.hiore.components.layout;

import dev.hiore.components.OreWidget;

import java.util.Objects;

/**
 * Widget placement entry for {@link HudLayout}.
 */
public record HudEntry(HudAnchor anchor, OreWidget widget) {
    public HudEntry {
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(widget, "widget");
    }

    public static HudEntry of(HudAnchor anchor, OreWidget widget) {
        return new HudEntry(anchor, widget);
    }
}
