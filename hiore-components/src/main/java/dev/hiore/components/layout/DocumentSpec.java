package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link DocumentPage}.
 */
public record DocumentSpec(
        IText title,
        IText subtitle,
        List<DocSection> sections,
        List<OreWidget> headerActions,
        IText emptyMessage
) {
    public DocumentSpec {
        Objects.requireNonNull(title, "title");
        sections = sections == null ? List.of() : List.copyOf(sections);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
        emptyMessage = emptyMessage == null ? new LiteralText("暂无文档内容") : emptyMessage;
    }

    public static DocumentSpec of(String title, List<DocSection> sections) {
        return new DocumentSpec(new LiteralText(title), null, sections, List.of(), null);
    }
}
