package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/** Typed configuration for {@link SettingsPage}. */
public record SettingsSpec(IText title, IText subtitle, List<SettingsGroup> groups,
                           List<OreWidget> headerActions, List<OreWidget> footerActions,
                           IText emptyMessage) {
    public SettingsSpec {
        Objects.requireNonNull(title, "title");
        groups = groups == null ? List.of() : List.copyOf(groups);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
        footerActions = footerActions == null ? List.of() : List.copyOf(footerActions);
        emptyMessage = emptyMessage == null ? new LiteralText("暂无可配置项") : emptyMessage;
    }

    public static SettingsSpec of(String title, List<SettingsGroup> groups) {
        return new SettingsSpec(new LiteralText(title), null, groups, List.of(), List.of(), null);
    }
}
