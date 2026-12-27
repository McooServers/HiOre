package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link MasterDetailPage}.
 */
public record MasterDetailSpec(
        IText title,
        IText subtitle,
        List<MasterDetailItem> items,
        List<OreWidget> headerActions,
        IText emptyMessage,
        IText emptyDetailMessage
) {
    public MasterDetailSpec {
        Objects.requireNonNull(title, "title");
        items = items == null ? List.of() : List.copyOf(items);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
        emptyMessage = emptyMessage == null ? new LiteralText("暂无条目") : emptyMessage;
        emptyDetailMessage = emptyDetailMessage == null ? new LiteralText("请选择左侧条目查看详情") : emptyDetailMessage;
    }

    public static MasterDetailSpec of(String title, List<MasterDetailItem> items) {
        return new MasterDetailSpec(new LiteralText(title), null, items, List.of(), null, null);
    }
}
