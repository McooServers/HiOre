package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.OreButton;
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
 * Official SidebarPage template (multi-section navigation + scrollable content area).
 */
public final class SidebarPage {
    private final ComponentContext context;
    private final SidebarPageSpec spec;
    private final OreSurface root;
    private final OreScrollPane contentScrollPane;
    private final OreLayoutGroup contentContainer;
    private final List<OreButton> navButtons;
    private int selectedIndex = -1;

    private SidebarPage(ComponentContext context, SidebarPageSpec spec, OreSurface root,
                        OreScrollPane contentScrollPane, OreLayoutGroup contentContainer,
                        List<OreButton> navButtons) {
        this.context = context;
        this.spec = spec;
        this.root = root;
        this.contentScrollPane = contentScrollPane;
        this.contentContainer = contentContainer;
        this.navButtons = navButtons;
    }

    public static SidebarPage create(ComponentContext context, SidebarPageSpec spec) {
        int padMd = Space.MD.value();
        int padSm = Space.SM.value();
        int padXs = Space.XS.value();
        int sideW = SizeToken.TAB_STRIP_WIDTH.value();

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

        // Split body: scrollable sidebar + scrollable content
        OreLayoutGroup body = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
        body.style().padding(new Insets(padSm, padMd, padSm, padMd)).flexGrow(1f).height(0f);

        OreSurface sideCard = new OreSurface(context, SurfaceVariant.CARD);
        sideCard.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .width(sideW).flexGrow(0f).flexShrink(0f)
                .padding(new Insets(padXs, padXs, padXs, padXs));
        OreLayoutGroup navList = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.XXS);
        List<OreButton> navButtons = new ArrayList<>(spec.sections().size());
        OreScrollPane sideScroll = new OreScrollPane(context, navList, ScrollBarPolicy.AUTO);
        sideScroll.style().height(0f).flexGrow(1f);
        sideCard.addChild(sideScroll);
        body.addChild(sideCard);

        OreLayoutGroup contentPane = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN);
        contentPane.style().width(0f).flexGrow(1f);
        OreLayoutGroup contentContainer = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        contentContainer.style().padding(new Insets(padXs, padXs, padXs, padXs));
        OreScrollPane contentScroll = new OreScrollPane(context, contentContainer, ScrollBarPolicy.AUTO);
        contentScroll.style().height(0f).flexGrow(1f);
        contentPane.addChild(contentScroll);
        body.addChild(contentPane);
        root.addChild(body);

        SidebarPage page = new SidebarPage(context, spec, root, contentScroll, contentContainer, navButtons);
        int innerBtnWidth = Math.max(SizeToken.MODAL_OK_W.value(), sideW - padXs * 4);
        for (int i = 0; i < spec.sections().size(); i++) {
            final int index = i;
            SidebarSection section = spec.sections().get(i);
            OreButton btn = new OreButton(context, ButtonVariant.GHOST, ControlSize.MD,
                    section.label(), () -> page.select(index));
            btn.style().width(innerBtnWidth).flexGrow(0f);
            navButtons.add(btn);
            navList.addChild(btn);
        }
        if (spec.sections().isEmpty()) {
            page.showEmpty();
        } else {
            page.select(0);
        }
        return page;
    }

    public void select(int index) {
        if (spec.sections().isEmpty()) {
            selectedIndex = -1;
            showEmpty();
            return;
        }
        int clamped = Math.clamp(index, 0, spec.sections().size() - 1);
        if (clamped == selectedIndex) {
            return;
        }
        selectedIndex = clamped;
        for (int i = 0; i < navButtons.size(); i++) {
            navButtons.get(i).setVariant(i == clamped ? ButtonVariant.PRIMARY : ButtonVariant.GHOST);
        }
        clearChildren(contentContainer);
        OreWidget built = spec.sections().get(clamped).content().get();
        if (built != null) {
            contentContainer.addChild(built);
        } else {
            showEmpty();
        }
        contentScrollPane.scrollTo(0f);
        root.markDirty();
    }

    private void showEmpty() {
        clearChildren(contentContainer);
        OreSurface emptyCard = new OreSurface(context, SurfaceVariant.CARD);
        emptyCard.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XS.value())
                .padding(new Insets(Space.LG.value(), Space.LG.value(), Space.LG.value(), Space.LG.value()))
                .alignItems(LayoutStyle.Align.CENTER);
        emptyCard.addChild(new OreLabel(context, spec.emptyMessage(), TypeRole.BODY, LabelOverflow.WRAP,
                SizeToken.MODAL_W_MD.value(), 3, TextAlign.CENTER));
        contentContainer.addChild(emptyCard);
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

    public OreScrollPane contentScrollPane() {
        return contentScrollPane;
    }
}
