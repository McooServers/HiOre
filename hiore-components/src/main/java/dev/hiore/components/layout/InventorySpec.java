package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IGameObjectRenderer.IItemHandle;
import dev.hiore.components.platform.IText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link InventoryPage}.
 */
public record InventorySpec(
        IText title,
        IText subtitle,
        OreWidget machinePanel,
        int containerColumns,
        List<IItemHandle> containerItems,
        int playerColumns,
        List<IItemHandle> playerItems,
        List<OreWidget> headerActions,
        IText footerText
) {
    public InventorySpec {
        Objects.requireNonNull(title, "title");
        containerColumns = Math.clamp(containerColumns, 1, 9);
        playerColumns = Math.clamp(playerColumns, 1, 9);
        containerItems = copyNullable(containerItems);
        playerItems = copyNullable(playerItems);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
    }

    private static List<IItemHandle> copyNullable(List<IItemHandle> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return Collections.unmodifiableList(new ArrayList<>(source));
    }

    public static InventorySpec of(String title, int containerColumns,
                                   List<IItemHandle> containerItems, List<IItemHandle> playerItems) {
        return new InventorySpec(new LiteralText(title), null, null,
                containerColumns, containerItems, 9, playerItems, List.of(), null);
    }
}
