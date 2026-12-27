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
import dev.hiore.components.OreTabs;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Border;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.List;

/**
 * Page-level layout templates (P27). These are composition factories over the existing components,
 * not new widgets: they never add a render path, never use a full-screen transparent container and
 * do not count towards the 29-widget roster.
 */
public final class PageLayout {
    private PageLayout() {
    }

    /**
     * Top bar (brand / nav / actions) above a content area. Nav items reuse {@link OreTabs} so
     * keyboard focus and overflow scrolling stay consistent with the tab strip.
     */
    public static OreWidget topNav(ComponentContext context, NavSpec spec, OreWidget content) {
        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .padding(new Insets(0f, 0f, 0f, 0f));

        OreSurface bar = new OreSurface(context, SurfaceVariant.TOOLBAR);
        int pad = Space.XS.value();
        bar.style().direction(LayoutStyle.Direction.ROW).gap(Space.SM.value())
                .height(spec.barHeight().value()).flexGrow(0f)
                .padding(new Insets(pad, pad, pad, pad))
                .alignItems(LayoutStyle.Align.CENTER);
        if (spec.brand() != null) {
            bar.addChild(label(context, spec.brand(), TypeRole.TITLE, SizeToken.TAB_WIDTH_LG.value()));
        }
        if (!spec.items().isEmpty()) {
            List<IText> labels = new ArrayList<>(spec.items().size());
            for (NavItem item : spec.items()) {
                labels.add(item.label());
            }
            OreTabs tabs = new OreTabs(context, Orientation.HORIZONTAL, labels);
            tabs.setScrollable(true);
            tabs.style().flexGrow(1f)
                    .height(Math.max(Border.HAIRLINE.value(), spec.barHeight().value() - pad * 2));
            tabs.setOnSelect(index -> {
                if (index >= 0 && index < spec.items().size()) {
                    spec.items().get(index).action().run();
                }
            });
            bar.addChild(tabs);
        }
        for (OreWidget action : spec.actions()) {
            bar.addChild(action);
        }

        root.addChild(bar);
        if (content != null) {
            content.style().flexGrow(1f);
            root.addChild(content);
        }
        return root;
    }

    /**
     * Flat sidebar plus a content surface; width and padding come from tokens (P27).
     */
    public static OreWidget sidebar(ComponentContext context, SidebarSpec spec, OreWidget content) {
        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.ROW).gap(0f)
                .padding(new Insets(0f, 0f, 0f, 0f));

        int pad = Space.SM.value();
        int width = spec.width().value();
        OreSurface side = new OreSurface(context, SurfaceVariant.CARD);
        side.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XS.value())
                .width(width).flexGrow(0f)
                .padding(new Insets(pad, pad, pad, pad));
        if (spec.title() != null) {
            side.addChild(label(context, spec.title(), TypeRole.TITLE, width - pad * 2));
        }
        for (SidebarItem item : spec.items()) {
            OreButton button = new OreButton(context, ButtonVariant.GHOST, ControlSize.MD,
                    item.label(), item.action());
            button.style().width(width - pad * 2).flexGrow(0f);
            side.addChild(button);
        }
        root.addChild(side);

        OreSurface area = new OreSurface(context, spec.contentVariant());
        int contentPad = spec.contentPadding().value();
        area.style().padding(new Insets(contentPad, contentPad, contentPad, contentPad))
                .flexGrow(1f);
        if (content != null) {
            area.addChild(content);
        }
        root.addChild(area);
        return root;
    }

    /**
     * Vertical sections inside a scrolling page; section gaps and headings follow the design tokens.
     */
    public static OreWidget singlePage(ComponentContext context, List<Section> sections) {
        OreSurface page = new OreSurface(context, SurfaceVariant.CARD);
        page.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.LG.value());
        for (Section section : sections) {
            OreSurface block = new OreSurface(context, SurfaceVariant.CARD);
            block.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.SM.value());
            block.addChild(label(context, section.title(), TypeRole.HEADING,
                    SizeToken.MODAL_W_MD.value()));
            if (section.content() != null) {
                block.addChild(section.content());
            }
            page.addChild(block);
            page.addChild(new OreDivider(context, Orientation.HORIZONTAL));
        }
        OreScrollPane scroll = new OreScrollPane(context, page, ScrollBarPolicy.AUTO);
        scroll.style().flexGrow(1f);
        return scroll;
    }

    /**
     * Row of columns: fixed token widths or positive flex weights (P27). Percent widths and media
     * queries are out of scope.
     */
    public static OreWidget columns(ComponentContext context, List<ColumnSpec> columns) {
        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.ROW).gap(Space.MD.value())
                .padding(new Insets(0f, 0f, 0f, 0f));
        for (ColumnSpec column : columns) {
            OreSurface cell = new OreSurface(context, SurfaceVariant.CARD);
            if (column.fixedWidth() != null) {
                cell.style().width(column.fixedWidth().value()).flexGrow(0f);
            } else {
                cell.style().flexGrow(column.weight());
            }
            if (column.content() != null) {
                cell.addChild(column.content());
            }
            root.addChild(cell);
        }
        return root;
    }

    private static OreLabel label(ComponentContext context, IText text, TypeRole role, int maxWidth) {
        return new OreLabel(context, text, role, LabelOverflow.ELLIPSIS, maxWidth);
    }

    /** Official SettingsPage factory (Stage 2, shared by Java and Vue 2.0 AOT). */
    public static SettingsPage settings(ComponentContext context, SettingsSpec spec) {
        return SettingsPage.create(context, spec);
    }

    /** Official BrowserPage factory (Stage 2, searchable directory / catalog). */
    public static BrowserPage browser(ComponentContext context, BrowserSpec spec) {
        return BrowserPage.create(context, spec);
    }

    /** Official DialogPage factory (Stage 2, scrollable token-width dialog). */
    public static DialogPage dialog(ComponentContext context, DialogSpec spec) {
        return DialogPage.create(context, spec);
    }

    /** Official SidebarPage factory (B3-b, scrollable sidebar navigation + content pane). */
    public static SidebarPage sidebarPage(ComponentContext context, SidebarPageSpec spec) {
        return SidebarPage.create(context, spec);
    }

    /** Official CollectionPage factory (B3-b, responsive multi-column card grid). */
    public static CollectionPage collection(ComponentContext context, CollectionSpec spec) {
        return CollectionPage.create(context, spec);
    }

    /** Official MasterDetailPage factory (B3-b, split master list and scrollable detail pane). */
    public static MasterDetailPage masterDetail(ComponentContext context, MasterDetailSpec spec) {
        return MasterDetailPage.create(context, spec);
    }

    /** Official WizardPage factory (B3-b, multi-step wizard with progress and footer controls). */
    public static WizardPage wizard(ComponentContext context, WizardSpec spec) {
        return WizardPage.create(context, spec);
    }

    /** Official DashboardPage factory (B3-c, KPI metric cards and scrollable sections). */
    public static DashboardPage dashboard(ComponentContext context, DashboardSpec spec) {
        return DashboardPage.create(context, spec);
    }

    /** Official InventoryPage factory (B3-c, machine panel + container/player item grids). */
    public static InventoryPage inventory(ComponentContext context, InventorySpec spec) {
        return InventoryPage.create(context, spec);
    }

    /** Official ModelEditorPage factory (B3-c, 3D model preview + scrollable inspector). */
    public static ModelEditorPage modelEditor(ComponentContext context, ModelEditorSpec spec) {
        return ModelEditorPage.create(context, spec);
    }

    /** Official HudLayout factory (B3-c, corner/edge anchored HUD without opaque background). */
    public static HudLayout hud(ComponentContext context, HudSpec spec) {
        return HudLayout.create(context, spec);
    }

    /** Official DocumentPage factory (B3-c, TOC sidebar and scrollable wrapped document pane). */
    public static DocumentPage document(ComponentContext context, DocumentSpec spec) {
        return DocumentPage.create(context, spec);
    }

}