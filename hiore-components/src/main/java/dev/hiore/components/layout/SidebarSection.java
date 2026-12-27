package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Navigation entry for {@link SidebarPage}.
 */
public record SidebarSection(String id, IText label, Supplier<OreWidget> content) {
    public SidebarSection {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(content, "content");
    }

    public static SidebarSection of(String id, String label, Supplier<OreWidget> content) {
        return new SidebarSection(id, new LiteralText(label), content);
    }
}
