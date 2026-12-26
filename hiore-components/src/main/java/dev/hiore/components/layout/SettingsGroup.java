package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/** Typed group card inside a {@link SettingsPage}. */
public record SettingsGroup(IText title, IText description, List<SettingsRow> rows) {
    public SettingsGroup {
        Objects.requireNonNull(title, "title");
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    public static SettingsGroup of(String title, List<SettingsRow> rows) {
        return new SettingsGroup(new LiteralText(title), null, rows);
    }

    public static SettingsGroup of(String title, String description, List<SettingsRow> rows) {
        return new SettingsGroup(new LiteralText(title), new LiteralText(description), rows);
    }
}
