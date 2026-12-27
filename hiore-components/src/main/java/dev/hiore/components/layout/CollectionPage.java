package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.TextAlign;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.List;

/**
 * Official CollectionPage template (responsive multi-column card grid inside an AUTO ScrollPane).
 */
public final class CollectionPage {
    private final ComponentContext context;
    private final CollectionSpec spec;
    private final OreSurface root;
    private final OreScrollPane scrollPane;
    private final OreLayoutGroup gridContainer;
    private final OreLabel statusLabel;

    private CollectionPage(ComponentContext context, CollectionSpec spec, OreSurface root,
                           OreScrollPane scrollPane, OreLayoutGroup gridContainer, OreLabel statusLabel) {
        this.context = context;
        this.spec = spec;
        this.root = root;
        this.scrollPane = scrollPane;
        this.gridContainer = gridContainer;
        this.statusLabel = statusLabel;
    }

    public static CollectionPage create(ComponentContext context, CollectionSpec spec) {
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

        // Scrollable card collection
        OreLayoutGroup gridContainer = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        gridContainer.style().padding(new Insets(padMd, padMd, padMd, padMd));
        OreScrollPane scroll = new OreScrollPane(context, gridContainer, ScrollBarPolicy.AUTO);
        scroll.style().height(0f).flexGrow(1f);
        root.addChild(scroll);

        // Optional status bar
        OreLabel statusLabel = null;
        if (spec.status() != null) {
            OreSurface footer = new OreSurface(context, SurfaceVariant.TOOLBAR);
            footer.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                    .padding(new Insets(padXs, padMd, padXs, padMd))
                    .alignItems(LayoutStyle.Align.CENTER);
            statusLabel = new OreLabel(context, spec.status(), TypeRole.CAPTION, LabelOverflow.ELLIPSIS,
                    SizeToken.SCENE_EXTRA_WIDE.value());
            statusLabel.style().flexGrow(1f);
            footer.addChild(statusLabel);
            root.addChild(footer);
        }

        CollectionPage page = new CollectionPage(context, spec, root, scroll, gridContainer, statusLabel);
        page.setItems(spec.items());
        return page;
    }

    public void setItems(List<OreWidget> items) {
        List<OreWidget> existing = List.copyOf(gridContainer.children());
        for (OreWidget child : existing) {
            gridContainer.removeChild(child);
        }
        if (items == null || items.isEmpty()) {
            OreSurface emptyCard = new OreSurface(context, SurfaceVariant.CARD);
            emptyCard.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XS.value())
                    .padding(new Insets(Space.LG.value(), Space.LG.value(), Space.LG.value(), Space.LG.value()))
                    .alignItems(LayoutStyle.Align.CENTER);
            emptyCard.addChild(new OreLabel(context, spec.emptyMessage(), TypeRole.BODY, LabelOverflow.WRAP,
                    SizeToken.MODAL_W_MD.value(), 3, TextAlign.CENTER));
            gridContainer.addChild(emptyCard);
            scrollPane.scrollTo(0f);
            root.markDirty();
            return;
        }
        int cols = spec.columns();
        for (int i = 0; i < items.size(); i += cols) {
            OreLayoutGroup row = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                if (idx < items.size()) {
                    OreWidget item = items.get(idx);
                    item.style().width(0f).flexGrow(1f);
                    row.addChild(item);
                } else {
                    OreLayoutGroup spacer = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN);
                    spacer.style().width(0f).flexGrow(1f);
                    row.addChild(spacer);
                }
            }
            gridContainer.addChild(row);
        }
        scrollPane.scrollTo(0f);
        root.markDirty();
    }

    public void setStatus(IText status) {
        if (statusLabel != null && status != null) {
            statusLabel.setText(status);
        }
    }

    public int columns() {
        return spec.columns();
    }

    public OreWidget root() {
        return root;
    }

    public OreScrollPane scrollPane() {
        return scrollPane;
    }
}
