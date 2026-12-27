package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * List entry for {@link MasterDetailPage}.
 */
public record MasterDetailItem(String id, IText title, IText subtitle, Supplier<OreWidget> detail) {
    public MasterDetailItem {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(detail, "detail");
    }

    public static MasterDetailItem of(String id, String title, String subtitle, Supplier<OreWidget> detail) {
        return new MasterDetailItem(id, new LiteralText(title),
                subtitle == null ? null : new LiteralText(subtitle), detail);
    }
}
