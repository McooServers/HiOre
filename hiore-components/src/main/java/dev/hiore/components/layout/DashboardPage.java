package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.Orientation;
import dev.hiore.components.OreBadge;
import dev.hiore.components.OreDivider;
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

/**
 * Official DashboardPage template (header + KPI metric strip + scrollable section cards + optional status bar).
 */
public final class DashboardPage {
    private final OreSurface root;
    private final OreScrollPane scrollPane;
    private final OreLabel statusLabel;

    private DashboardPage(OreSurface root, OreScrollPane scrollPane, OreLabel statusLabel) {
        this.root = root;
        this.scrollPane = scrollPane;
        this.statusLabel = statusLabel;
    }

    public static DashboardPage create(ComponentContext context, DashboardSpec spec) {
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

        // Scrollable content
        OreLayoutGroup content = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.MD);
        content.style().padding(new Insets(padMd, padMd, padMd, padMd));
        if (spec.metrics().isEmpty() && spec.sections().isEmpty()) {
            OreSurface emptyCard = new OreSurface(context, SurfaceVariant.CARD);
            emptyCard.style().direction(LayoutStyle.Direction.COLUMN).gap(padXs)
                    .padding(new Insets(Space.LG.value(), Space.LG.value(), Space.LG.value(), Space.LG.value()))
                    .alignItems(LayoutStyle.Align.CENTER);
            emptyCard.addChild(new OreLabel(context, spec.emptyMessage(), TypeRole.BODY, LabelOverflow.WRAP,
                    SizeToken.MODAL_W_MD.value(), 3, TextAlign.CENTER));
            content.addChild(emptyCard);
        } else {
            if (!spec.metrics().isEmpty()) {
                OreLayoutGroup metricRow = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
                for (MetricCard metric : spec.metrics()) {
                    OreSurface card = new OreSurface(context, SurfaceVariant.CARD);
                    card.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XXS.value())
                            .flexGrow(1f)
                            .padding(new Insets(padSm, padMd, padSm, padMd));
                    OreLayoutGroup topRow = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.XS);
                    topRow.style().alignItems(LayoutStyle.Align.CENTER);
                    OreLabel label = new OreLabel(context, metric.label(), TypeRole.CAPTION, LabelOverflow.ELLIPSIS,
                            SizeToken.TAB_WIDTH_MD.value());
                    label.style().flexGrow(1f);
                    topRow.addChild(label);
                    if (metric.severity() != null && metric.detail() != null) {
                        topRow.addChild(new OreBadge(context, metric.detail(), metric.severity()));
                    }
                    card.addChild(topRow);
                    card.addChild(new OreLabel(context, metric.value(), TypeRole.TITLE, LabelOverflow.ELLIPSIS,
                            SizeToken.TAB_WIDTH_LG.value()));
                    if (metric.severity() == null && metric.detail() != null) {
                        card.addChild(new OreLabel(context, metric.detail(), TypeRole.CAPTION, LabelOverflow.ELLIPSIS,
                                SizeToken.TAB_WIDTH_LG.value()));
                    }
                    metricRow.addChild(card);
                }
                content.addChild(metricRow);
            }
            for (Section section : spec.sections()) {
                OreSurface card = new OreSurface(context, SurfaceVariant.CARD);
                card.style().direction(LayoutStyle.Direction.COLUMN).gap(padSm)
                        .padding(new Insets(padSm, padMd, padSm, padMd));
                card.addChild(new OreLabel(context, section.title(), TypeRole.HEADING, LabelOverflow.ELLIPSIS,
                        SizeToken.MODAL_W_MD.value()));
                card.addChild(new OreDivider(context, Orientation.HORIZONTAL));
                if (section.content() != null) {
                    card.addChild(section.content());
                }
                content.addChild(card);
            }
        }
        OreScrollPane scroll = new OreScrollPane(context, content, ScrollBarPolicy.AUTO);
        scroll.style().height(0f).flexGrow(1f);
        root.addChild(scroll);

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
        return new DashboardPage(root, scroll, statusLabel);
    }

    public void setStatus(IText status) {
        if (statusLabel != null && status != null) {
            statusLabel.setText(status);
        }
    }

    public OreWidget root() {
        return root;
    }

    public OreScrollPane scrollPane() {
        return scrollPane;
    }
}
