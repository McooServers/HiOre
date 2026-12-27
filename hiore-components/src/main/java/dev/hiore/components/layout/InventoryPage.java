package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreItemGrid;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SlotStyle;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.platform.IGameObjectRenderer.IItemHandle;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.List;

/**
 * Official InventoryPage template (optional machine panel + container item grid + player inventory grid).
 */
public final class InventoryPage {
    private final OreSurface root;
    private final OreItemGrid containerGrid;
    private final OreItemGrid playerGrid;

    private InventoryPage(OreSurface root, OreItemGrid containerGrid, OreItemGrid playerGrid) {
        this.root = root;
        this.containerGrid = containerGrid;
        this.playerGrid = playerGrid;
    }

    public static InventoryPage create(ComponentContext context, InventorySpec spec) {
        int padMd = Space.MD.value();
        int padSm = Space.SM.value();
        int padXs = Space.XS.value();

        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .padding(new Insets(0f, 0f, 0f, 0f));

        // Header bar
        OreSurface header = new OreSurface(context, SurfaceVariant.TOOLBAR);
        header.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                .padding(new Insets(padXs, padMd, padXs, padMd))
                .alignItems(LayoutStyle.Align.CENTER);
        OreLayoutGroup titleCol = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.XXS);
        titleCol.style().flexGrow(1f);
        titleCol.addChild(new OreLabel(context, spec.title(), TypeRole.TITLE, LabelOverflow.ELLIPSIS,
                SizeToken.SCENE_WIDE.value()));
        if (spec.subtitle() != null) {
            titleCol.addChild(new OreLabel(context, spec.subtitle(), TypeRole.CAPTION, LabelOverflow.ELLIPSIS,
                    SizeToken.SCENE_WIDE.value()));
        }
        header.addChild(titleCol);
        for (OreWidget action : spec.headerActions()) {
            if (Float.isNaN(action.style().width())) {
                action.style().width(SizeToken.MODAL_OK_W.value());
            }
            action.style().flexGrow(0f);
            header.addChild(action);
        }
        root.addChild(header);

        // Scrollable inventory body
        OreLayoutGroup body = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        body.style().padding(new Insets(padSm, padMd, padSm, padMd))
                .alignItems(LayoutStyle.Align.CENTER);

        if (spec.machinePanel() != null) {
            OreSurface machineCard = new OreSurface(context, SurfaceVariant.CARD);
            machineCard.style().direction(LayoutStyle.Direction.COLUMN).gap(padXs)
                    .padding(new Insets(padSm, padMd, padSm, padMd));
            machineCard.addChild(spec.machinePanel());
            body.addChild(machineCard);
        }

        OreSurface containerCard = new OreSurface(context, SurfaceVariant.CARD);
        containerCard.style().direction(LayoutStyle.Direction.COLUMN).gap(padXs)
                .padding(new Insets(padSm, padMd, padSm, padMd));
        containerCard.addChild(new OreLabel(context, new LiteralText("容器"), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_SM.value()));
        OreItemGrid containerGrid = new OreItemGrid(context, spec.containerColumns(), SlotStyle.STANDARD_18);
        containerGrid.setItems(spec.containerItems());
        containerCard.addChild(containerGrid);
        body.addChild(containerCard);

        OreSurface playerCard = new OreSurface(context, SurfaceVariant.CARD);
        playerCard.style().direction(LayoutStyle.Direction.COLUMN).gap(padXs)
                .padding(new Insets(padSm, padMd, padSm, padMd));
        playerCard.addChild(new OreLabel(context, new LiteralText("背包"), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_SM.value()));
        OreItemGrid playerGrid = new OreItemGrid(context, spec.playerColumns(), SlotStyle.STANDARD_18);
        playerGrid.setItems(spec.playerItems());
        playerCard.addChild(playerGrid);
        body.addChild(playerCard);

        OreScrollPane scroll = new OreScrollPane(context, body, ScrollBarPolicy.AUTO);
        scroll.style().height(0f).flexGrow(1f);
        root.addChild(scroll);

        if (spec.footerText() != null) {
            OreSurface footer = new OreSurface(context, SurfaceVariant.TOOLBAR);
            footer.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                    .padding(new Insets(padXs, padMd, padXs, padMd))
                    .alignItems(LayoutStyle.Align.CENTER);
            OreLabel footerLabel = new OreLabel(context, spec.footerText(), TypeRole.CAPTION,
                    LabelOverflow.ELLIPSIS, SizeToken.SCENE_EXTRA_WIDE.value());
            footerLabel.style().flexGrow(1f);
            footer.addChild(footerLabel);
            root.addChild(footer);
        }
        return new InventoryPage(root, containerGrid, playerGrid);
    }

    public void setContainerItems(List<IItemHandle> items) {
        containerGrid.setItems(items);
    }

    public void setPlayerItems(List<IItemHandle> items) {
        playerGrid.setItems(items);
    }

    public OreItemGrid containerGrid() {
        return containerGrid;
    }

    public OreItemGrid playerGrid() {
        return playerGrid;
    }

    public OreWidget root() {
        return root;
    }
}
