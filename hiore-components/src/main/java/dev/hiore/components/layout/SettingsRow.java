package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.Objects;

/** Typed row inside a {@link SettingsGroup}: label + optional description on the left, control on the right. */
public record SettingsRow(IText label, IText description, OreWidget control) {
    public SettingsRow {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(control, "control");
    }

    public static SettingsRow of(String label, OreWidget control) {
        return new SettingsRow(new LiteralText(label), null, control);
    }

    public static SettingsRow of(String label, String description, OreWidget control) {
        return new SettingsRow(new LiteralText(label), new LiteralText(description), control);
    }
}
