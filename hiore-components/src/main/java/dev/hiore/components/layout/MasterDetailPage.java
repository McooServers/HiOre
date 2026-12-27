package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.Orientation;
import dev.hiore.components.OreButton;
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
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.List;

/**
 * Official MasterDetailPage template (scrollable master list + vertical divider + scrollable detail pane).
 */
public final class MasterDetailPage {
    private final ComponentContext context;
    private final MasterDetailSpec spec;
    private final OreSurface root;
    private final OreScrollPane masterScrollPane;
    private final OreScrollPane detailScrollPane;
    private final OreLayoutGroup detailContainer;
    private final List<OreButton> masterButtons;
    private int selectedIndex = -1;

    private MasterDetailPage(ComponentContext context, MasterDetailSpec spec, OreSurface root,
                             OreScrollPane masterScrollPane, OreScrollPane detailScrollPane,
                             OreLayoutGroup detailContainer, List<OreButton> masterButtons) {
        this.context = context;
        this.spec = spec;
        this.root = root;
        this.masterScrollPane = masterScrollPane;
        this.detailScrollPane = detailScrollPane;
        this.detailContainer = detailContainer;
        this.masterButtons = masterButtons;
    }

    public static MasterDetailPage create(ComponentContext context, MasterDetailSpec spec) {
        int padMd = Space.MD.value();
        int padSm = Space.SM.value();
        int padXs = Space.XS.value();
        int listW = SizeToken.TAB_STRIP_WIDTH.value();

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

        // Split body: master list | divider | detail card
        OreLayoutGroup body = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
        body.style().padding(new Insets(padSm, padMd, padSm, padMd)).flexGrow(1f).height(0f);

        OreSurface masterCard = new OreSurface(context, SurfaceVariant.CARD);
        masterCard.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .width(listW).flexGrow(0f).flexShrink(0f)
                .padding(new Insets(padXs, padXs, padXs, padXs));
        OreLayoutGroup masterList = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.XXS);
        OreScrollPane masterScroll = new OreScrollPane(context, masterList, ScrollBarPolicy.AUTO);
        masterScroll.style().height(0f).flexGrow(1f);
        masterCard.addChild(masterScroll);
        body.addChild(masterCard);

        OreDivider divider = new OreDivider(context, Orientation.VERTICAL);
        divider.style().flexGrow(0f).flexShrink(0f);
        body.addChild(divider);

        OreSurface detailCard = new OreSurface(context, SurfaceVariant.CARD);
        detailCard.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .width(0f).flexGrow(1f).padding(new Insets(padXs, padXs, padXs, padXs));
        OreLayoutGroup detailContainer = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        detailContainer.style().padding(new Insets(padSm, padSm, padSm, padSm));
        OreScrollPane detailScroll = new OreScrollPane(context, detailContainer, ScrollBarPolicy.AUTO);
        detailScroll.style().height(0f).flexGrow(1f);
        detailCard.addChild(detailScroll);
        body.addChild(detailCard);
        root.addChild(body);

        List<OreButton> masterButtons = new ArrayList<>(spec.items().size());
        MasterDetailPage page = new MasterDetailPage(
                context, spec, root, masterScroll, detailScroll, detailContainer, masterButtons);
        int innerBtnWidth = Math.max(SizeToken.MODAL_OK_W.value(), listW - padXs * 4);
        if (spec.items().isEmpty()) {
            masterList.addChild(new OreLabel(context, spec.emptyMessage(), TypeRole.CAPTION, LabelOverflow.WRAP,
                    innerBtnWidth, 3, TextAlign.CENTER));
            page.showEmptyDetail();
        } else {
            for (int i = 0; i < spec.items().size(); i++) {
                final int index = i;
                MasterDetailItem item = spec.items().get(i);
                OreButton btn = new OreButton(context, ButtonVariant.GHOST, ControlSize.MD,
                        item.title(), () -> page.select(index));
                btn.style().width(innerBtnWidth).flexGrow(0f);
                masterButtons.add(btn);
                masterList.addChild(btn);
            }
            page.select(0);
        }
        return page;
    }

    public void select(int index) {
        if (spec.items().isEmpty()) {
            selectedIndex = -1;
            showEmptyDetail();
            return;
        }
        int clamped = Math.clamp(index, 0, spec.items().size() - 1);
        if (clamped == selectedIndex) {
            return;
        }
        selectedIndex = clamped;
        for (int i = 0; i < masterButtons.size(); i++) {
            masterButtons.get(i).setVariant(i == clamped ? ButtonVariant.PRIMARY : ButtonVariant.GHOST);
        }
        clearChildren(detailContainer);
        MasterDetailItem item = spec.items().get(clamped);
        detailContainer.addChild(new OreLabel(context, item.title(), TypeRole.HEADING, LabelOverflow.ELLIPSIS,
                SizeToken.MODAL_W_MD.value()));
        if (item.subtitle() != null) {
            detailContainer.addChild(new OreLabel(context, item.subtitle(), TypeRole.CAPTION, LabelOverflow.WRAP,
                    SizeToken.SCENE_WIDE.value()));
        }
        detailContainer.addChild(new OreDivider(context, Orientation.HORIZONTAL));
        OreWidget detail = item.detail().get();
        if (detail != null) {
            detailContainer.addChild(detail);
        } else {
            detailContainer.addChild(new OreLabel(context, spec.emptyDetailMessage(), TypeRole.BODY,
                    LabelOverflow.WRAP, SizeToken.MODAL_W_MD.value()));
        }
        detailScrollPane.scrollTo(0f);
        root.markDirty();
    }

    private void showEmptyDetail() {
        clearChildren(detailContainer);
        detailContainer.addChild(new OreLabel(context, spec.emptyDetailMessage(), TypeRole.BODY, LabelOverflow.WRAP,
                SizeToken.MODAL_W_MD.value(), 3, TextAlign.CENTER));
    }

    private static void clearChildren(OreWidget parent) {
        List<OreWidget> copy = List.copyOf(parent.children());
        for (OreWidget child : copy) {
            parent.removeChild(child);
        }
    }

    public int selectedIndex() {
        return selectedIndex;
    }

    public OreWidget root() {
        return root;
    }

    public OreScrollPane masterScrollPane() {
        return masterScrollPane;
    }

    public OreScrollPane detailScrollPane() {
        return detailScrollPane;
    }
}
