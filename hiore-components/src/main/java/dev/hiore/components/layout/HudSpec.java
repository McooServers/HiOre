package dev.hiore.components.layout;

import dev.hiore.theme.Space;

import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link HudLayout}.
 */
public record HudSpec(Space edgePadding, Space groupGap, List<HudEntry> entries) {
    public HudSpec {
        edgePadding = Objects.requireNonNullElse(edgePadding, Space.SM);
        groupGap = Objects.requireNonNullElse(groupGap, Space.XS);
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    public static HudSpec of(List<HudEntry> entries) {
        return new HudSpec(Space.SM, Space.XS, entries);
    }
}
