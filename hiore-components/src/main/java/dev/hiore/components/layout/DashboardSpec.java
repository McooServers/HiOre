package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link DashboardPage}.
 */
public record DashboardSpec(
        IText title,
        IText subtitle,
        List<MetricCard> metrics,
        List<Section> sections,
        List<OreWidget> headerActions,
        IText status,
        IText emptyMessage
) {
    public DashboardSpec {
        Objects.requireNonNull(title, "title");
        metrics = metrics == null ? List.of() : List.copyOf(metrics);
        sections = sections == null ? List.of() : List.copyOf(sections);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
        emptyMessage = emptyMessage == null ? new LiteralText("暂无仪表盘数据") : emptyMessage;
    }

    public static DashboardSpec of(String title, List<MetricCard> metrics, List<Section> sections) {
        return new DashboardSpec(new LiteralText(title), null, metrics, sections, List.of(), null, null);
    }
}
