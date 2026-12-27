package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link SidebarPage}.
 */
public record SidebarPageSpec(
        IText title,
        IText subtitle,
        List<SidebarSection> sections,
        List<OreWidget> headerActions,
        IText emptyMessage
) {
    public SidebarPageSpec {
        Objects.requireNonNull(title, "title");
        sections = sections == null ? List.of() : List.copyOf(sections);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
        emptyMessage = emptyMessage == null ? new LiteralText("暂无分组") : emptyMessage;
    }

    public static SidebarPageSpec of(String title, List<SidebarSection> sections) {
        return new SidebarPageSpec(new LiteralText(title), null, sections, List.of(), null);
    }
}
