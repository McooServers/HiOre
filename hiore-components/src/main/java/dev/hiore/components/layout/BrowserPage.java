package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.InputValidation;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.Orientation;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreTabs;
import dev.hiore.components.OreTextField;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Official BrowserPage template (searchable directory / catalog, shared by Java and Vue 2.0 AOT).
 * Structure: TOOLBAR header -> filter bar (OreTabs + SEARCH OreTextField) -> AUTO ScrollPane items/empty -> status bar.
 */
public final class BrowserPage {
    private static final int SEARCH_MAX_LENGTH = 64;

    private final ComponentContext context;
    private final OreSurface root;
    private final OreTabs filterTabs;
    private final OreTextField searchField;
    private final OreScrollPane scrollPane;
    private final OreLayoutGroup listContent;
    private final OreLabel statusLabel;
    private final IText emptyMessage;

    private BrowserPage(ComponentContext context, OreSurface root, OreTabs filterTabs,
                        OreTextField searchField, OreScrollPane scrollPane,
                        OreLayoutGroup listContent, OreLabel statusLabel, IText emptyMessage) {
        this.context = context;
        this.root = root;
        this.filterTabs = filterTabs;
        this.searchField = searchField;
        this.scrollPane = scrollPane;
        this.listContent = listContent;
        this.statusLabel = statusLabel;
        this.emptyMessage = emptyMessage;
    }

    public static BrowserPage create(ComponentContext context, BrowserSpec spec) {
        int padMd = Space.MD.value();
        int padSm = Space.SM.value();
        int padXs = Space.XS.value();

        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .padding(new Insets(0f, 0f, 0f, 0f));

        // Header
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

        // Filter bar: OreTabs + Search field (flexible widths for narrow screens)
        OreLayoutGroup filterBar = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
        filterBar.style().flexGrow(0f)
                .padding(new Insets(padSm, padMd, padXs, padMd))
                .alignItems(LayoutStyle.Align.CENTER);
        OreTabs tabs = null;
        if (!spec.categories().isEmpty()) {
            tabs = new OreTabs(context, Orientation.HORIZONTAL, spec.categories());
            tabs.setSizing(OreTabs.TabSizing.EQUAL);
            tabs.style().width(SizeToken.MODAL_W_SM.value()).height(SizeToken.TAB_HEIGHT_MD.value()).flexGrow(0f);
            filterBar.addChild(tabs);
        }
        OreTextField search = new OreTextField(context, InputValidation.SEARCH, SEARCH_MAX_LENGTH);
        search.style().width(0f).flexGrow(1f);
        filterBar.addChild(search);
        root.addChild(filterBar);

        // Scrollable catalog content
        OreLayoutGroup listContent = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        listContent.style().padding(new Insets(padXs, padMd, padMd, padMd));
        OreScrollPane scroll = new OreScrollPane(context, listContent, ScrollBarPolicy.AUTO);
        scroll.style().height(0f).flexGrow(1f);
        root.addChild(scroll);

        // Footer status bar
        OreSurface footer = new OreSurface(context, SurfaceVariant.TOOLBAR);
        footer.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                .padding(new Insets(padXs, padMd, padXs, padMd))
                .alignItems(LayoutStyle.Align.CENTER);
        OreLabel status = new OreLabel(context, spec.initialStatus(), TypeRole.CAPTION, LabelOverflow.ELLIPSIS,
                SizeToken.SCENE_WIDE.value());
        footer.addChild(status);
        root.addChild(footer);

        BrowserPage page = new BrowserPage(context, root, tabs, search, scroll, listContent, status,
                spec.emptyMessage());
        page.setItems(spec.items());
        return page;
    }

    /** Replaces the catalog items in the scrollable area, showing the empty state card when empty. */
    public void setItems(List<OreWidget> items) {
        List<OreWidget> existing = new ArrayList<>(listContent.children());
        for (OreWidget child : existing) {
            listContent.removeChild(child);
        }
        if (items == null || items.isEmpty()) {
            OreSurface emptyCard = new OreSurface(context, SurfaceVariant.CARD);
            emptyCard.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XS.value())
                    .padding(new Insets(Space.LG.value(), Space.LG.value(), Space.LG.value(), Space.LG.value()))
                    .alignItems(LayoutStyle.Align.CENTER);
            OreLabel label = new OreLabel(context, emptyMessage, TypeRole.BODY, LabelOverflow.WRAP,
                    SizeToken.MODAL_W_MD.value(), 3, TextAlign.CENTER);
            emptyCard.addChild(label);
            listContent.addChild(emptyCard);
        } else {
            for (OreWidget item : items) {
                listContent.addChild(item);
            }
        }
        listContent.markDirty();
    }

    public void setStatus(IText text) {
        statusLabel.setText(text);
    }

    public OreWidget root() {
        return root;
    }

    public OreTabs filterTabs() {
        return filterTabs;
    }

    public OreTextField searchField() {
        return searchField;
    }

    public OreScrollPane scrollPane() {
        return scrollPane;
    }

    public OreLabel statusLabel() {
        return statusLabel;
    }
}
