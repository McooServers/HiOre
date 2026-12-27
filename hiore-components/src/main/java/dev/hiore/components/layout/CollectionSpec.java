package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link CollectionPage}.
 */
public record CollectionSpec(
        IText title,
        IText subtitle,
        int columns,
        List<OreWidget> items,
        List<OreWidget> headerActions,
        IText status,
        IText emptyMessage
) {
    public CollectionSpec {
        Objects.requireNonNull(title, "title");
        columns = Math.clamp(columns, 1, 4);
        items = items == null ? List.of() : List.copyOf(items);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
        emptyMessage = emptyMessage == null ? new LiteralText("暂无内容") : emptyMessage;
    }

    public static CollectionSpec of(String title, List<OreWidget> items) {
        return new CollectionSpec(new LiteralText(title), null, 2, items, List.of(), null, null);
    }
}
