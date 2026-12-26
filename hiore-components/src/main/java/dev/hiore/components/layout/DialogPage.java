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
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/**
 * Official DialogPage template (shared by Java and Vue 2.0 AOT).
 * Structure: centered token-width dialog CARD with title header -> divider -> AUTO ScrollPane body -> right-aligned actions.
 */
public final class DialogPage {
    private final OreSurface root;
    private final OreSurface dialogCard;
    private final OreScrollPane scrollPane;

    private DialogPage(OreSurface root, OreSurface dialogCard, OreScrollPane scrollPane) {
        this.root = root;
        this.dialogCard = dialogCard;
        this.scrollPane = scrollPane;
    }

    public static DialogPage create(ComponentContext context, DialogSpec spec) {
        int padMd = Space.MD.value();
        int padSm = Space.SM.value();
        int padXs = Space.XS.value();

        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .padding(new Insets(padMd, padMd, padMd, padMd))
                .alignItems(LayoutStyle.Align.CENTER);

        OreSurface card = new OreSurface(context, SurfaceVariant.CARD);
        card.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .width(spec.size().width().value()).flexGrow(1f)
                .padding(new Insets(0f, 0f, 0f, 0f));

        // Title bar
        OreSurface header = new OreSurface(context, SurfaceVariant.TOOLBAR);
        header.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                .padding(new Insets(padXs, padMd, padXs, padMd))
                .alignItems(LayoutStyle.Align.CENTER);
        header.addChild(new OreLabel(context, spec.title(), TypeRole.TITLE, LabelOverflow.ELLIPSIS,
                spec.size().width().value() - padMd * 2));
        card.addChild(header);
        card.addChild(new OreDivider(context, Orientation.HORIZONTAL));

        // Scrollable body
        OreLayoutGroup bodyWrap = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        bodyWrap.style().padding(new Insets(padMd, padMd, padMd, padMd));
        if (spec.body() != null) {
            bodyWrap.addChild(spec.body());
        } else {
            bodyWrap.addChild(new OreLabel(context, spec.emptyBodyMessage(), TypeRole.BODY, LabelOverflow.WRAP,
                    Math.max(SizeToken.MODAL_OK_W.value(), spec.size().width().value() - padMd * 2)));
        }
        OreScrollPane scroll = new OreScrollPane(context, bodyWrap, ScrollBarPolicy.AUTO);
        scroll.style().height(0f).flexGrow(1f);
        card.addChild(scroll);

        // Action bar
        if (!spec.actions().isEmpty()) {
            card.addChild(new OreDivider(context, Orientation.HORIZONTAL));
            OreSurface footer = new OreSurface(context, SurfaceVariant.TOOLBAR);
            footer.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                    .padding(new Insets(padXs, padMd, padXs, padMd))
                    .alignItems(LayoutStyle.Align.CENTER);
            OreLayoutGroup spacer = new OreLayoutGroup(context, LayoutStyle.Direction.ROW);
            spacer.style().flexGrow(1f);
            footer.addChild(spacer);
            for (OreWidget action : spec.actions()) {
                if (Float.isNaN(action.style().width())) {
                    action.style().width(SizeToken.MODAL_OK_W.value());
                }
                action.style().flexGrow(0f);
                footer.addChild(action);
            }
            card.addChild(footer);
        }
        root.addChild(card);
        return new DialogPage(root, card, scroll);
    }

    public OreWidget root() {
        return root;
    }

    public OreSurface dialogCard() {
        return dialogCard;
    }

    public OreScrollPane scrollPane() {
        return scrollPane;
    }
}
