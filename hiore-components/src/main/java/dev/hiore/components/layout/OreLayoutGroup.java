package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreWidget;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Space;

/**
 * A layout-only grouping node. It participates in layout (direction / gap / padding of its children)
 * but intentionally overrides neither {@link OreWidget#renderBackground} nor
 * {@link OreWidget#renderForeground}, so it submits no pixels and forms no visual layer. Use it for
 * flat form groups where {@code SceneBuilder.row/column} would wrap each group in a {@code CARD}
 * surface and add unwanted inner borders (P48).
 */
public final class OreLayoutGroup extends OreWidget {
    public OreLayoutGroup(ComponentContext context, LayoutStyle.Direction direction) {
        super(context);
        style().direction(direction);
    }

    public OreLayoutGroup gap(Space gap) {
        style().gap(context.theme().space(gap));
        return this;
    }

    public OreLayoutGroup padding(Space padding) {
        style().padding(Insets.uniform(context.theme().space(padding)));
        return this;
    }
}
