package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/** Typed configuration for {@link BrowserPage} (searchable directory / catalog page). */
public record BrowserSpec(IText title, IText subtitle, List<IText> categories,
                          List<OreWidget> items, List<OreWidget> headerActions,
                          IText emptyMessage, IText initialStatus) {
    public BrowserSpec {
        Objects.requireNonNull(title, "title");
        categories = categories == null ? List.of() : List.copyOf(categories);
        items = items == null ? List.of() : List.copyOf(items);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
        emptyMessage = emptyMessage == null ? new LiteralText("没有匹配的条目") : emptyMessage;
        initialStatus = initialStatus == null ? new LiteralText("就绪") : initialStatus;
    }

    public static BrowserSpec of(String title, List<IText> categories, List<OreWidget> items) {
        return new BrowserSpec(new LiteralText(title), null, categories, items, List.of(), null, null);
    }
}
