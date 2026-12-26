package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.Orientation;
import dev.hiore.components.OreDivider;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.TextAlign;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/**
 * Official SettingsPage template (shared by Java and Vue 2.0 AOT).
 * Structure: TOOLBAR header -> AUTO ScrollPane of grouped key/value cards (or empty state) -> optional footer bar.
 */
public final class SettingsPage {
    private final OreSurface root;
    private final OreScrollPane scrollPane;
    private final OreLayoutGroup content;

    private SettingsPage(OreSurface root, OreScrollPane scrollPane, OreLayoutGroup content) {
        this.root = root;
        this.scrollPane = scrollPane;
        this.content = content;
    }

    public static SettingsPage create(ComponentContext context, SettingsSpec spec) {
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

        // Scrollable content area
        OreLayoutGroup content = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.MD);
        content.style().padding(new Insets(padMd, padMd, padMd, padMd));
        if (spec.groups().isEmpty()) {
            OreSurface emptyCard = new OreSurface(context, SurfaceVariant.CARD);
            emptyCard.style().direction(LayoutStyle.Direction.COLUMN).gap(padXs)
                    .padding(new Insets(Space.LG.value(), Space.LG.value(), Space.LG.value(), Space.LG.value()))
                    .alignItems(LayoutStyle.Align.CENTER);
            OreLabel emptyLabel = new OreLabel(context, spec.emptyMessage(), TypeRole.BODY, LabelOverflow.WRAP,
                    SizeToken.MODAL_W_MD.value(), 3, TextAlign.CENTER);
            emptyCard.addChild(emptyLabel);
            content.addChild(emptyCard);
        } else {
            for (SettingsGroup group : spec.groups()) {
                OreSurface card = new OreSurface(context, SurfaceVariant.CARD);
                card.style().direction(LayoutStyle.Direction.COLUMN).gap(padSm)
                        .padding(new Insets(padSm, padMd, padSm, padMd));
                card.addChild(new OreLabel(context, group.title(), TypeRole.HEADING, LabelOverflow.ELLIPSIS,
                        SizeToken.MODAL_W_MD.value()));
                if (group.description() != null) {
                    card.addChild(new OreLabel(context, group.description(), TypeRole.CAPTION, LabelOverflow.WRAP,
                            SizeToken.SCENE_WIDE.value()));
                }
                if (group.rows().isEmpty()) {
                    card.addChild(new OreLabel(context, spec.emptyMessage(), TypeRole.CAPTION, LabelOverflow.ELLIPSIS,
                            SizeToken.MODAL_W_MD.value()));
                } else {
                    for (int i = 0; i < group.rows().size(); i++) {
                        if (i > 0) {
                            card.addChild(new OreDivider(context, Orientation.HORIZONTAL));
                        }
                        SettingsRow rowSpec = group.rows().get(i);
                        OreLayoutGroup row = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
                        row.style().alignItems(LayoutStyle.Align.CENTER);
                        OreLayoutGroup textCol = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN)
                                .gap(Space.XXS);
                        textCol.style().flexGrow(1f);
                        textCol.addChild(new OreLabel(context, rowSpec.label(), TypeRole.LABEL,
                                LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_SM.value()));
                        if (rowSpec.description() != null) {
                            textCol.addChild(new OreLabel(context, rowSpec.description(), TypeRole.CAPTION,
                                    LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_SM.value()));
                        }
                        rowSpec.control().style().flexGrow(0f);
                        row.addChild(textCol);
                        row.addChild(rowSpec.control());
                        card.addChild(row);
                    }
                }
                content.addChild(card);
            }
        }
        OreScrollPane scroll = new OreScrollPane(context, content, ScrollBarPolicy.AUTO);
        scroll.style().height(0f).flexGrow(1f);
        root.addChild(scroll);

        // Optional footer bar
        if (!spec.footerActions().isEmpty()) {
            OreSurface footer = new OreSurface(context, SurfaceVariant.TOOLBAR);
            footer.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                    .padding(new Insets(padXs, padMd, padXs, padMd))
                    .alignItems(LayoutStyle.Align.CENTER);
            OreLayoutGroup spacer = new OreLayoutGroup(context, LayoutStyle.Direction.ROW);
            spacer.style().flexGrow(1f);
            footer.addChild(spacer);
            for (OreWidget action : spec.footerActions()) {
                if (Float.isNaN(action.style().width())) {
                    action.style().width(SizeToken.TAB_WIDTH_SM.value());
                }
                action.style().flexGrow(0f);
                footer.addChild(action);
            }
            root.addChild(footer);
        }
        return new SettingsPage(root, scroll, content);
    }

    public OreWidget root() {
        return root;
    }

    public OreScrollPane scrollPane() {
        return scrollPane;
    }

    public OreLayoutGroup content() {
        return content;
    }
}
