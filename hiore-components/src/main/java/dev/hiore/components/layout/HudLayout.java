package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreWidget;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;

import java.util.EnumMap;
import java.util.Map;

/**
 * Official HudLayout template: pure layout-node corner/edge anchoring with NO opaque full-screen panel.
 */
public final class HudLayout {
    private final OreLayoutGroup root;
    private final Map<HudAnchor, OreLayoutGroup> anchors;

    private HudLayout(OreLayoutGroup root, Map<HudAnchor, OreLayoutGroup> anchors) {
        this.root = root;
        this.anchors = anchors;
    }

    public static HudLayout create(ComponentContext context, HudSpec spec) {
        int pad = spec.edgePadding().value();
        OreLayoutGroup root = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(spec.groupGap());
        root.style().padding(new Insets(pad, pad, pad, pad));

        Map<HudAnchor, OreLayoutGroup> anchors = new EnumMap<>(HudAnchor.class);
        for (HudAnchor anchor : HudAnchor.values()) {
            OreLayoutGroup group = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(spec.groupGap());
            LayoutStyle.Align align = switch (anchor) {
                case TOP_LEFT, BOTTOM_LEFT -> LayoutStyle.Align.START;
                case TOP_CENTER, BOTTOM_CENTER -> LayoutStyle.Align.CENTER;
                case TOP_RIGHT, BOTTOM_RIGHT -> LayoutStyle.Align.END;
            };
            group.style().alignItems(align).flexGrow(1f);
            anchors.put(anchor, group);
        }

        for (HudEntry entry : spec.entries()) {
            anchors.get(entry.anchor()).addChild(entry.widget());
        }

        OreLayoutGroup topRow = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(spec.groupGap());
        topRow.style().alignItems(LayoutStyle.Align.START).flexGrow(0f);
        topRow.addChild(anchors.get(HudAnchor.TOP_LEFT));
        topRow.addChild(anchors.get(HudAnchor.TOP_CENTER));
        topRow.addChild(anchors.get(HudAnchor.TOP_RIGHT));

        OreLayoutGroup middleSpacer = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN);
        middleSpacer.style().flexGrow(1f);

        OreLayoutGroup bottomRow = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(spec.groupGap());
        bottomRow.style().alignItems(LayoutStyle.Align.END).flexGrow(0f);
        bottomRow.addChild(anchors.get(HudAnchor.BOTTOM_LEFT));
        bottomRow.addChild(anchors.get(HudAnchor.BOTTOM_CENTER));
        bottomRow.addChild(anchors.get(HudAnchor.BOTTOM_RIGHT));

        root.addChild(topRow);
        root.addChild(middleSpacer);
        root.addChild(bottomRow);
        return new HudLayout(root, anchors);
    }

    public OreLayoutGroup anchorGroup(HudAnchor anchor) {
        return anchors.get(anchor);
    }

    /** Stretch across a scene column and give the spacer all remaining vertical space. */
    public HudLayout fillParent() {
        if (root.style().flexGrow() != 1f) {
            root.style().flexGrow(1f);
            root.markDirty();
        }
        return this;
    }

    public OreWidget root() {
        return root;
    }
}
