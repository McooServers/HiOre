package dev.hiore.testmod;

import dev.hiore.adapter262.Fabric26Clipboard;
import dev.hiore.adapter262.Fabric26EntityHandle;
import dev.hiore.adapter262.Fabric26FluidHandle;
import dev.hiore.adapter262.Fabric26GameObjectRenderer;
import dev.hiore.adapter262.Fabric26ItemHandle;
import dev.hiore.adapter262.Fabric26KeybindBridge;
import dev.hiore.adapter262.Fabric26SoundBridge;
import dev.hiore.adapter262.Fabric26TextMeasurer;
import dev.hiore.adapter262.Fabric26TextSource;
import dev.hiore.adapter262.Fabric26TextFieldHost;
import dev.hiore.adapter262.Fabric26TimeSource;
import dev.hiore.adapter262.OreFabricScreenHost;
import dev.hiore.adapter262.OreFonts;
import dev.hiore.adapter262.OreGuiScale;
import dev.hiore.adapter262.HiOreScreenRegistry;
import dev.hiore.components.AccordionMode;
import dev.hiore.components.BadgeSeverity;
import dev.hiore.components.ChoiceMode;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.ContextMenuEntry;
import dev.hiore.components.ControlSize;
import dev.hiore.components.DropdownSize;
import dev.hiore.components.IconKey;
import dev.hiore.components.IconRegistry;
import dev.hiore.components.IconSpec;
import dev.hiore.components.OreIcons;
import dev.hiore.components.InputValidation;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.KeyConflictPolicy;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.ModalSize;
import dev.hiore.components.ModelPreviewMode;
import dev.hiore.components.OreAccordion;
import dev.hiore.components.OreBadge;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreChoiceBox;
import dev.hiore.components.OreContextMenu;
import dev.hiore.components.OreDivider;
import dev.hiore.components.OreDropdown;
import dev.hiore.components.OreEntityPreview;
import dev.hiore.components.OreFluidSlot;
import dev.hiore.components.OreIcon;
import dev.hiore.components.OreIconButton;
import dev.hiore.components.OreItemGrid;
import dev.hiore.components.OreItemSlot;
import dev.hiore.components.OreKeybind;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreModelPreview;
import dev.hiore.components.OreModSwitcherDrawer;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.OrePanelFrame;
import dev.hiore.components.OreProgressBar;
import dev.hiore.components.OrePageTurn;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSegmentedControl;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreSpinner;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreTabs;
import dev.hiore.components.OreTabView;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToast;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreTooltip;
import dev.hiore.components.OreVirtualList;
import dev.hiore.components.OreWidget;
import dev.hiore.components.WidgetFailure;
import dev.hiore.components.Orientation;
import dev.hiore.components.ProgressStyle;
import dev.hiore.components.RowHeightPolicy;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SliderMode;
import dev.hiore.components.SlotStyle;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.TextAlign;
import dev.hiore.components.ToastSeverity;
import dev.hiore.components.TooltipPlacement;
import dev.hiore.components.platform.IGameObjectRenderer.IItemHandle;
import dev.hiore.components.layout.ColumnSpec;
import dev.hiore.components.layout.NavItem;
import dev.hiore.components.layout.NavSpec;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.layout.PageLayout;
import dev.hiore.components.layout.SidebarItem;
import dev.hiore.components.layout.SidebarSpec;
import dev.hiore.components.platform.IText;

import dev.hiore.core.geom.Insets;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.Border;
import dev.hiore.theme.StrokeStyle;
import dev.hiore.theme.AssetKey;
import dev.hiore.theme.BorderKey;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.PanelMaterial;
import dev.hiore.theme.PanelMaterial.Stop;
import dev.hiore.theme.PanelStyle;
import dev.hiore.theme.Radius;
import dev.hiore.theme.ShadowKey;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public final class HiOreComponentShowcaseScreen extends Screen {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-official-example");
    private static final float PANEL_W = 420f;
    private static final float PANEL_H = 232f;
    private static final float PAD = 4f;
    private static final float GAP = 2f;
    private static final float CARD_PAD = 2f;
    private static final float CARD_GAP = 1f;
    private static final float CONTENT_W = PANEL_W - PAD * 2f;
    private static final float CARD_W = CONTENT_W;
    private static final float CARD_INNER_W = CARD_W - 8f;
    private static final String[] PAGE_NAMES = {
            "基础原子", "表单控件", "反馈与文本", "导航控件", "滚动与浮层入口",
            "复合容器", "游戏物品", "游戏实体与面板", "模态宿主",
            "标签页（水平）", "标签页（垂直）", "页面布局模板", "图标点阵", "3D 模型预览",
            "P47 交互回调", "中文标题字体", "长表单整页滚动", "无绘制分组",
            "E1 定位与容器", "E2 等比自适应", "E3 自定义弹窗", "E4 物品槽增强",
            "E5 图标按钮", "E6 跨模组切换器", "面板材质", "连续笔画与圆弧", "控件材质与弹窗", "分段弹簧与混排", "文字对比与双页切换"
    };
    private static final MaterialKey HORIZON = new MaterialKey("showcase-horizon");
    private static final MaterialKey TITANIUM = new MaterialKey("showcase-titanium");
    private static final MaterialKey ICE = new MaterialKey("showcase-ice");
    private static final OreTheme SHOWCASE_THEME = OreTokens.DARK.derive()
            .override(AssetKey.PANEL_TEXTURE, "minecraft:textures/block/blue_ice.png")
            .material(TITANIUM, PanelMaterial.of(new PanelMaterial.Solid(ColorRole.TEXT_PRIMARY, 1f)))
            .material(HORIZON, PanelMaterial.of(new PanelMaterial.Linear(115f, List.of(
                    new Stop(0f, ColorRole.GLASS_BASE, 1f), new Stop(0.5f, ColorRole.TOAST_INFO_ACCENT, 1f),
                    new Stop(1f, ColorRole.GLASS_TINT, 1f)))))
            .material(ICE, PanelMaterial.of(new PanelMaterial.Solid(ColorRole.GLASS_BASE, 0.84f),
                    new PanelMaterial.Texture(AssetKey.PANEL_TEXTURE, 0.34f),
                    new PanelMaterial.Linear(180f, List.of(new Stop(0f, ColorRole.GLASS_BASE, 0f),
                            new Stop(1f, ColorRole.GLASS_BASE, 0.62f)))))
            .build();
    private static final int INITIAL_PAGE = Integer.getInteger("hiore.page", 0);

    private final Rect2f viewport = new Rect2f();
    private final List<OreWidget> pages = new ArrayList<>();
    private ComponentTree tree;
    private OreFabricScreenHost host;
    private Fabric26TimeSource timeSource;
    private OreSurface root;
    private OreWidget stage;
    private OreLabel pageLabel;
    private OreModal modal;
    private OreContextMenu contextMenu;
    private OreDropdown dropdown;

    private OreToast toast;
    private OreItemGrid grid;
    private OreItemSlot slot;
    private OreItemSlot standardSlot;
    private OreItemSlot outputSlot;
    private OreItemSlot ghostSlot;
    private OreItemSlot bareSlot;
    private OreEntityPreview preview;
    private OrePanelFrame panel;
    private boolean panelOpen;
    private boolean loggedFailures;
    private boolean popupsOpened;
    private float panelHeight;
    private int pageIndex;

    private boolean itemsWired;
    private boolean pendingLogged;
    private boolean dumped;



    private final Screen parent;

    public HiOreComponentShowcaseScreen() {
        this(null);
    }

    HiOreComponentShowcaseScreen(Screen parent) {
        super(Component.literal("HiOre Component Showcase"));
        this.parent = parent;
    }

    @Override
    public void onClose() {
        if (parent == null) {
            super.onClose();
        } else {
            Minecraft.getInstance().gui.setScreen(parent);
        }
    }

    @Override
    protected void init() {
        ScreenEvents.beforeExtract(this).register((s, extractor, mouseX, mouseY, tickDelta) -> advanceFrame());
        if (tree != null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        Fabric26TextSource textSource = new Fabric26TextSource();
        Fabric26TextMeasurer measurer = new Fabric26TextMeasurer(textSource, SHOWCASE_THEME);
        Fabric26GameObjectRenderer gameObjects = new Fabric26GameObjectRenderer();
        timeSource = new Fabric26TimeSource();
        ComponentContext context = new ComponentContext(SHOWCASE_THEME, textSource, measurer,
                new Fabric26Clipboard(), new Fabric26SoundBridge(), new Fabric26KeybindBridge(),
                timeSource, gameObjects);

        panelHeight = Math.max(200f, Math.min(PANEL_H, OreGuiScale.height() - 8f));
        root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().width(PANEL_W).height(panelHeight).padding(new Insets(PAD, PAD, PAD, PAD))
                .gap(GAP).direction(LayoutStyle.Direction.COLUMN);

        buildHeader(context);
        stage = new Box(context, LayoutStyle.Direction.COLUMN, GAP);
        stage.style().width(CONTENT_W).flexGrow(1f);
        root.addChild(stage);
        buildFooter(context);

        pages.add(buildBasics(context));
        pages.add(buildForms(context));
        pages.add(buildFeedback(context));
        pages.add(buildNavigation(context));
        pages.add(buildScrollAndOverlays(context));
        pages.add(buildComposites(context));
        pages.add(buildGameItems(context));
        pages.add(buildGameEntity(context));
        pages.add(buildModal(context));
        pages.add(buildTabHorizontal(context));
        pages.add(buildTabVertical(context));
        pages.add(buildLayoutTemplates(context));
        pages.add(buildIconGrids(context));
        pages.add(buildModelPreview(context));
        pages.add(buildInteractionCallbacks(context));
        pages.add(buildChineseTypography(context));
        pages.add(buildScrollableForm(context));
        pages.add(buildBareGroups(context));
        pages.add(buildE1Positioning(context));
        pages.add(buildE2Fit(context));
        pages.add(buildE3CustomModal(context));
        pages.add(buildE4ItemSlot(context));
        pages.add(buildE5IconButton(context));
        pages.add(buildE6ModSwitcher(context));
        pages.add(buildMaterials(context));
        pages.add(buildStrokes(context));
        pages.add(buildStyledControls(context));
        pages.add(buildMotionControls(context));
        pages.add(buildPageTurn(context));
        stage.addChild(pages.get(0));
        updatePageLabel();
        if (INITIAL_PAGE > 0) {
            showPage(Math.floorMod(INITIAL_PAGE, pages.size()));
        }

        tree = new ComponentTree(root);
        contextMenu.setOverlayManager(tree.overlayManager());
        float plotScale = Float.parseFloat(System.getProperty("hiore.plotScale", "1"));
        host = new OreFabricScreenHost(this, SHOWCASE_THEME, textSource,
                (ctx, layer, tickDelta) -> {
                    if (layer == OreFabricScreenHost.RenderLayer.FOREGROUND) {

                        boolean scalePlot = pageIndex == 25 && plotScale != 1f;
                        if (scalePlot) ctx.pushTransform(viewport.x() * (1f - plotScale),
                                viewport.y() * (1f - plotScale), plotScale);
                        try {
                            tree.renderBackground(ctx);
                            tree.renderForeground(ctx);
                        } finally {
                            if (scalePlot) ctx.popTransform();
                        }
                        if (Boolean.getBoolean("hiore.dump") && !loggedFailures
                                && !tree.failures().isEmpty()) {
                            loggedFailures = true;
                            for (WidgetFailure failure : tree.failures()) {
                                LOG.info("[hiore] render failure {} {} {}",
                                        failure.widget().getClass().getSimpleName(),
                                        failure.phase(), failure.cause().toString());
                            }
                        }
                    }
                }, event -> tree.dispatch(event), gameObjects);
        host.attach();

        LOG.info("[hiore] showcase screen opened");
    }

    private void buildHeader(ComponentContext context) {
        Box header = new Box(context, LayoutStyle.Direction.ROW, 6f);
        header.style().width(CONTENT_W).height(20f).alignItems(LayoutStyle.Align.CENTER);
        OreLabel title = new OreLabel(context, new LiteralText("HiOre Component Showcase"),
                TypeRole.BODY, LabelOverflow.ELLIPSIS, 178);
        title.style().width(178f);
        OreLabel hint = new OreLabel(context, new LiteralText("Esc 返回 · F8 重开"),
                TypeRole.CAPTION, LabelOverflow.CLIP, 120);
        hint.style().width(120f);
        OreBadge badge = new OreBadge(context, new LiteralText("32 widgets"), BadgeSeverity.INFO);
        badge.style().width(78f).height(12f);
        header.addChild(title);
        header.addChild(hint);
        header.addChild(badge);
        root.addChild(header);
    }

    private void buildFooter(ComponentContext context) {
        Box footer = new Box(context, LayoutStyle.Direction.ROW, 6f);
        footer.style().width(CONTENT_W).height(20f).alignItems(LayoutStyle.Align.CENTER);
        OreButton previous = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.SM,
                new LiteralText("上一页"), () -> turn(-1));
        previous.style().width(64f);
        pageLabel = new OreLabel(context, new LiteralText(""), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, 260);
        pageLabel.style().width(260f);
        OreButton next = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.SM,
                new LiteralText("下一页"), () -> turn(1));
        next.style().width(64f);
        footer.addChild(previous);
        footer.addChild(pageLabel);
        footer.addChild(next);
        root.addChild(footer);
    }

    private void turn(int delta) {
        showPage(Math.floorMod(pageIndex + delta, pages.size()));
    }

    public int pageCount() {
        return pages.size();
    }

    /**
     * Selects a page by index for automated screenshot runs (P30-22).
     */
    public void selectPage(int index) {
        if (index < 0 || index >= pages.size()) {
            return;
        }
        showPage(index);
    }

    private void showPage(int index) {
        pageIndex = index;
        while (!stage.children().isEmpty()) {
            stage.removeChild(stage.children().get(0));
        }
        stage.addChild(pages.get(index));
        updatePageLabel();
        root.markDirty();
    }

    private void updatePageLabel() {
        String name = pageIndex >= 0 && pageIndex < PAGE_NAMES.length ? PAGE_NAMES[pageIndex] : "未命名页";
        pageLabel.setText(new LiteralText("第 " + (pageIndex + 1) + " / " + pages.size()
                + " 页 · " + name));
    }

    private void advanceFrame() {
        if (tree == null || timeSource == null) {
            return;
        }
        viewport.set((OreGuiScale.width() - PANEL_W) * 0.5f,
                (OreGuiScale.height() - panelHeight) * 0.5f, PANEL_W, panelHeight);
        tree.update(timeSource.deltaSeconds());
        tree.layout(viewport);
        syncPanelOverlay();
    }

    public void tickFrame() {
        if (tree == null) {
            return;
        }
        if (!itemsWired && wireRealItems()) {
            itemsWired = true;
            LOG.info("[hiore] showcase items wired to ItemStack");
        }
        if (viewport.isEmpty()) {
            viewport.set((OreGuiScale.width() - PANEL_W) * 0.5f,
                    (OreGuiScale.height() - panelHeight) * 0.5f, PANEL_W, panelHeight);
            tree.layout(viewport);
            syncPanelOverlay();
        }
        if (Boolean.getBoolean("hiore.popups") && !popupsOpened
                && dropdown != null && contextMenu != null) {
            popupsOpened = true;
            dropdown.setOpen(true);
            contextMenu.open(viewport.x() + 300f, viewport.y() + 190f);
            LOG.info("[hiore] demo popups opened");
        }

        if (!dumped && Boolean.getBoolean("hiore.dump")) {
            dumped = true;
            dump(root, 0);
            for (WidgetFailure failure : tree.failures()) {
                LOG.info("[hiore] failure {} {} {}", failure.widget().getClass().getSimpleName(),
                        failure.phase(), failure.cause().toString());
            }
        }

        Minecraft client = Minecraft.getInstance();
        if (preview != null && preview.entity() == null && client.player != null) {
            preview.setEntity(new Fabric26EntityHandle(client.player));
            LOG.info("[hiore] showcase entity bound");
        }
    }

    private void syncPanelOverlay() {
        if (panel == null) {
            return;
        }
        boolean shouldOpen = pageIndex == 7 && tree.overlayManager() != null;
        if (shouldOpen && !panelOpen) {
            panel.setOverlayManager(tree.overlayManager());
            panel.layoutNode().frame().set(viewport.x() + 24f, viewport.y() + 150f, 395f, 96f);
            panel.syncFrames();
            panel.open();
            panelOpen = true;
            LOG.info("[hiore] floating panel opened as POPUP overlay");
        } else if (!shouldOpen && panelOpen) {
            panel.close();
            panelOpen = false;
        }
    }

    private void dump(OreWidget widget, int depth) {
        LOG.info("[layout] {}{} {} {} {} {}", "  ".repeat(depth),
                widget.getClass().getSimpleName(), widget.bounds().x(), widget.bounds().y(),
                widget.bounds().width(), widget.bounds().height());
        for (OreWidget child : widget.children()) {
            dump(child, depth + 1);
        }
    }

    private boolean wireRealItems() {
        try {
            grid.setItems(List.of(
                    realItem(Items.APPLE, 5), realItem(Items.STICK, 12), realItem(Items.STONE, 32),
                    realItem(Items.COAL, 8), realItem(Items.IRON_INGOT, 3),
                    realItem(Items.GOLD_INGOT, 1), realItem(Items.REDSTONE, 16),
                    realItem(Items.EMERALD, 2), realItem(Items.DIAMOND, 4)));
            ItemStack worn = new ItemStack(Items.DIAMOND_SWORD);
            worn.setDamageValue(120);
            slot.setItem(new Fabric26ItemHandle(worn));
            standardSlot.setItem(realItem(Items.APPLE, 5));
            outputSlot.setItem(realItem(Items.DIAMOND, 64));
            ghostSlot.setItem(realItem(Items.STICK, 1));
            bareSlot.setItem(realItem(Items.DIAMOND, 1));
            return true;
        } catch (RuntimeException exception) {
            if (!pendingLogged) {
                pendingLogged = true;
                LOG.info("[hiore] showcase items pending: {}", exception.getMessage());
            }
            return false;
        }
    }

    private static Fabric26ItemHandle realItem(ItemLike item, int count) {
        return new Fabric26ItemHandle(new ItemStack(item, count));
    }

    @Override
    public void removed() {
        if (host != null) {
            host.detach();
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }


    private Box buildBasics(ComponentContext context) {
        Box page = newPage(context);

        Box labelRow = card(context, page, "OreLabel", "CLIP / ELLIPSIS / WRAP", 20f);
        addLabel(labelRow, context, "CLIP 裁掉超长文本且不显示省略号",
                LabelOverflow.CLIP, 125f, 1);
        addLabel(labelRow, context, "ELLIPSIS 超长时追加省略号",
                LabelOverflow.ELLIPSIS, 125f, 1);
        OreLabel wrap = new OreLabel(context, new LiteralText("WRAP 两行自动换行，中文断行"),
                TypeRole.CAPTION, LabelOverflow.WRAP, 125, 2, TextAlign.START);
        wrap.style().width(125f);
        labelRow.addChild(wrap);

        Box dividerRow = card(context, page, "OreDivider", "HORIZONTAL / VERTICAL", 34f);
        dividerRow.style().direction(LayoutStyle.Direction.COLUMN)
                .alignItems(LayoutStyle.Align.CENTER)
                .justifyContent(LayoutStyle.Justify.CENTER);
        OreDivider horizontal = new OreDivider(context, Orientation.HORIZONTAL);
        horizontal.style().width(CARD_INNER_W);
        OreDivider vertical = new OreDivider(context, Orientation.VERTICAL);
        vertical.style().height(12f);
        dividerRow.addChild(horizontal);
        dividerRow.addChild(vertical);

        Box iconRow = card(context, page, "OreIcon", "CHECK / CHEVRON_DOWN / CLOSE / SEARCH / DOT / PLUS", 16f);
        for (IconKey kind : OreIcons.all()) {
            iconRow.addChild(new OreIcon(context, kind, 12));
        }

        Box surfaceRow = card(context, page, "OreSurface", "PANEL / CARD / WELL / TOOLBAR", 28f);
        for (SurfaceVariant variant : SurfaceVariant.values()) {
            OreSurface surface = new OreSurface(context, variant);
            surface.style().width(94f).height(28f).padding(new Insets(0f, 0f, 0f, 0f)).gap(0f);
            surfaceRow.addChild(surface);
        }
        return page;
    }

    private Box buildForms(ComponentContext context) {
        Box page = newPage(context);

        Box buttonRow = card(context, page, "OreButton", "PRIMARY / SECONDARY / DANGER / HERO / GHOST", 20f);
        addButton(buttonRow, context, ButtonVariant.PRIMARY, "PRIMARY");
        addButton(buttonRow, context, ButtonVariant.SECONDARY, "SECONDARY");
        addButton(buttonRow, context, ButtonVariant.DANGER, "DANGER");
        addButton(buttonRow, context, ButtonVariant.HERO, "HERO");
        addButton(buttonRow, context, ButtonVariant.GHOST, "GHOST");

        Box toggleRow = card(context, page, "OreToggle", "开 / 关", 16f);
        OreToggle on = new OreToggle(context);
        on.setOn(true);
        toggleRow.addChild(on);
        toggleRow.addChild(new OreToggle(context));

        Box choiceRow = card(context, page, "OreChoiceBox", "CHECKBOX_MULTI / RADIO_SINGLE", 16f);
        OreChoiceBox checked = new OreChoiceBox(context, ChoiceMode.CHECKBOX_MULTI);
        checked.setSelected(true);
        OreChoiceBox radioOn = new OreChoiceBox(context, ChoiceMode.RADIO_SINGLE);
        radioOn.setSelected(true);
        choiceRow.addChild(checked);
        choiceRow.addChild(new OreChoiceBox(context, ChoiceMode.CHECKBOX_MULTI));
        choiceRow.addChild(radioOn);
        choiceRow.addChild(new OreChoiceBox(context, ChoiceMode.RADIO_SINGLE));

        Box sliderRow = card(context, page, "OreSlider", "CONTINUOUS / DISCRETE_TICKS", 20f);
        OreSlider continuous = new OreSlider(context, SliderMode.CONTINUOUS);
        continuous.style().width(190f);
        continuous.setValue(0.35f);
        OreSlider discrete = new OreSlider(context, SliderMode.DISCRETE_TICKS);
        discrete.style().width(190f);
        discrete.setValue(0.6f);
        sliderRow.addChild(continuous);
        sliderRow.addChild(discrete);
        return page;
    }

    private Box buildFeedback(ComponentContext context) {
        Box page = newPage(context);

        Box progressRow = card(context, page, "OreProgressBar", "CONTINUOUS / SEGMENTED / INDETERMINATE", 20f);
        addProgress(progressRow, context, ProgressStyle.CONTINUOUS, 0.6f, "60%");
        addProgress(progressRow, context, ProgressStyle.SEGMENTED, 0.45f, null);
        addProgress(progressRow, context, ProgressStyle.INDETERMINATE, 0f, null);

        Box fieldRow = card(context, page, "OreTextField", "TEXT / INT", 20f);
        OreTextField text = new OreTextField(context, InputValidation.TEXT, 32,
                new Fabric26TextFieldHost(32));
        text.style().width(190f);
        text.setText("HiOre text field");
        OreTextField integer = new OreTextField(context, InputValidation.INT, 8);
        integer.style().width(190f);
        integer.setText("12345");
        fieldRow.addChild(text);
        fieldRow.addChild(integer);

        Box spinnerRow = card(context, page, "OreSpinner", "循环旋转", 16f);
        spinnerRow.addChild(new OreSpinner(context));
        spinnerRow.addChild(new OreSpinner(context));

        Box badgeRow = card(context, page, "OreBadge", "NEUTRAL / INFO / SUCCESS / WARNING / ERROR", 14f);
        for (BadgeSeverity severity : BadgeSeverity.values()) {
            OreBadge badge = new OreBadge(context, new LiteralText(severity.name()), severity);
            badge.style().width(74f).height(14f);
            badgeRow.addChild(badge);
        }
        return page;
    }

    private Box buildNavigation(ComponentContext context) {
        Box page = newPage(context);

        Box keybindRow = card(context, page, "OreKeybind", "WARN 冲突态 / 正常态", 20f);
        OreKeybind normal = new OreKeybind(context, KeyConflictPolicy.WARN);
        normal.style().width(190f);
        normal.setKeyCode(KeyCodes.ENTER);
        OreKeybind conflict = new OreKeybind(context, KeyConflictPolicy.WARN);
        conflict.style().width(190f);
        conflict.setKeyCode(KeyCodes.ENTER);
        conflict.setConflict(true);
        keybindRow.addChild(normal);
        keybindRow.addChild(conflict);

        Box tabsRow = card(context, page, "OreTabs", "HORIZONTAL，指示条 + 选中态", 22f);
        OreTabs tabs = new OreTabs(context, Orientation.HORIZONTAL,
                List.of(new LiteralText("Basics"), new LiteralText("Forms"),
                        new LiteralText("Overlays")));
        tabs.style().width(390f).height(22f);
        tabs.select(1);
        tabsRow.addChild(tabs);

        Box segmentedRow = card(context, page, "OreSegmentedControl", "HORIZONTAL，井槽 + 选中凸起", 22f);
        OreSegmentedControl segments = new OreSegmentedControl(context, Orientation.HORIZONTAL,
                List.of(new LiteralText("Day"), new LiteralText("Week"), new LiteralText("Month")));
        segments.style().width(390f).height(22f);
        segments.select(1);
        segmentedRow.addChild(segments);

        Box dropdownRow = card(context, page, "OreDropdown", "STANDARD，点击展开 Overlay 弹层", 20f);
        OreDropdown dropdown = new OreDropdown(context, DropdownSize.STANDARD,
                List.of(new LiteralText("Alpha"), new LiteralText("Beta"), new LiteralText("Gamma")));

        dropdown.style().width(390f).height(20f);
        dropdown.select(0);
        dropdownRow.addChild(dropdown);
        this.dropdown = dropdown;

        return page;
    }

    private Box buildScrollAndOverlays(ComponentContext context) {
        Box page = newPage(context);

        Box scrollRow = card(context, page, "OreScrollPane", "ALWAYS，滚轮滚动 / 裁剪", 40f);
        OreSurface scrollContent = new OreSurface(context, SurfaceVariant.CARD);
        scrollContent.style().width(390f).height(90f).padding(new Insets(4f, 4f, 4f, 4f)).gap(2f);
        for (int row = 1; row <= 8; row++) {
            OreLabel line = new OreLabel(context, new LiteralText("Scroll row " + row),
                    TypeRole.CAPTION, LabelOverflow.CLIP, 350);
            line.style().width(350f);
            scrollContent.addChild(line);
        }
        OreScrollPane scroll = new OreScrollPane(context, scrollContent, ScrollBarPolicy.ALWAYS);
        scroll.style().width(390f).height(40f);

        scrollRow.addChild(scroll);

        Box menuRow = card(context, page, "OreContextMenu", "Overlay 弹层，含危险条目", 20f);
        contextMenu = new OreContextMenu(context, List.of(
                new ContextMenuEntry(new LiteralText("Rename"), false, () -> {
                }),
                new ContextMenuEntry(new LiteralText("Duplicate"), false, () -> {
                }),
                new ContextMenuEntry(new LiteralText("Delete"), true, () -> {
                })));
        OreButton openMenu = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.SM,
                new LiteralText("打开右键菜单"),
                () -> contextMenu.open(viewport.x() + 24f, viewport.y() + 72f));
        openMenu.style().width(160f);
        menuRow.addChild(openMenu);

        Box tooltipRow = card(context, page, "OreTooltip", "BOTTOM，内联展示", 30f);
        OreTooltip tooltip = new OreTooltip(context, new LiteralText("OreTooltip：这是提示文本"),
                TooltipPlacement.BOTTOM);
        tooltip.style().width(200f).height(26f);
        tooltip.setShown(true);
        tooltipRow.addChild(tooltip);

        Box toastRow = card(context, page, "OreToast", "SUCCESS，队列内联展示", 30f);
        toast = new OreToast(context, new LiteralText("OreToast：保存成功"), ToastSeverity.SUCCESS);
        toast.style().width(380f).height(30f);
        toast.show(3600f);
        toastRow.addChild(toast);
        return page;
    }

    private Box buildComposites(ComponentContext context) {
        Box page = newPage(context);

        Box accordionRow = card(context, page, "OreAccordion", "SINGLE，展开触发增量布局", 84f);
        OreAccordion accordion = new OreAccordion(context, AccordionMode.SINGLE);
        accordion.style().width(385f);
        accordion.addSection(new LiteralText("General"), cardSurface(context, "General content", 24f));
        accordion.addSection(new LiteralText("Advanced"), cardSurface(context, "Advanced content", 24f));
        accordion.setExpanded(0, true);
        accordionRow.addChild(accordion);

        Box listRow = card(context, page, "OreVirtualList", "FIXED，仅实例化可视窗口", 52f);
        String[] rows = new String[16];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = "Virtual row " + i;
        }
        OreVirtualList<String> list = new OreVirtualList<>(context, RowHeightPolicy.FIXED, 13f,
                List.of(rows), (rowContext, value) -> new OreLabel(rowContext, new LiteralText(value),
                        TypeRole.CAPTION, LabelOverflow.CLIP, 350));
        list.style().width(385f).height(52f);
        list.setScroll(13f);
        listRow.addChild(list);
        return page;
    }

    private Box buildGameItems(ComponentContext context) {
        Box page = newPage(context);

        Box slotRow = card(context, page, "OreItemSlot", "STANDARD_18 / LARGE_26 / OUTPUT_ONLY / GHOST_FILTER", 26f);
        OreItemSlot standard = new OreItemSlot(context, SlotStyle.STANDARD_18);
        standard.setItem(new PreviewItem(5, false, 0, 0));
        OreItemSlot large = new OreItemSlot(context, SlotStyle.LARGE_26);
        large.setItem(new PreviewItem(1, true, 30, 100));
        OreItemSlot output = new OreItemSlot(context, SlotStyle.OUTPUT_ONLY);
        output.setItem(new PreviewItem(64, false, 0, 0));
        OreItemSlot ghost = new OreItemSlot(context, SlotStyle.GHOST_FILTER);
        ghost.setItem(new PreviewItem(1, false, 0, 0));
        slot = large;
        standardSlot = standard;
        outputSlot = output;
        ghostSlot = ghost;
        slotRow.addChild(standard);
        slotRow.addChild(large);
        slotRow.addChild(output);
        slotRow.addChild(ghost);

        Box gridRow = card(context, page, "OreItemGrid", "3 列 / 9 项，行重建", 54f);
        grid = new OreItemGrid(context, 3);
        grid.style().width(54f).height(54f);
        grid.setItems(fallbackItems());
        gridRow.addChild(grid);

        Box fluidRow = card(context, page, "OreFluidSlot", "液面 + 刻度，level 0.35 / 0.85", 26f);
        addFluid(fluidRow, context, 0.35f);
        addFluid(fluidRow, context, 0.85f);
        return page;
    }

    private Box buildGameEntity(ComponentContext context) {
        Box page = newPage(context);

        Box entityRow = card(context, page, "OreEntityPreview", "DRAG_ROTATE，左键拖拽", 44f);
        OreEntityPreview entityPreview = new OreEntityPreview(context);
        entityPreview.style().width(44f).height(44f);
        entityPreview.setView(30f, 0f);
        preview = entityPreview;
        entityRow.addChild(entityPreview);

        Box panelRow = card(context, page, "OrePanelFrame", "FLOATING，以 overlay 打开，标题可拖动", 96f);
        OreLabel panelHint = new OreLabel(context,
                new LiteralText("面板在页面加载后以 Overlay(POPUP) 打开，可拖动标题栏"),
                TypeRole.CAPTION, LabelOverflow.CLIP, 350);
        panelHint.style().width(350f);
        panelRow.addChild(panelHint);
        panel = new OrePanelFrame(context, new LiteralText("OrePanelFrame"));
        panel.style().width(395f).height(96f);
        panel.setContent(new OreLabel(context, new LiteralText("标题栏可拖动，内容区自动跟随"),
                TypeRole.CAPTION, LabelOverflow.CLIP, 300));
        return page;
    }

    private Box buildModal(ComponentContext context) {
        Box page = newPage(context);

        Box modalRow = card(context, page, "OreModal", "DIALOG_MD，内联宿主演示，点击遮罩关闭", 96f);
        OreButton openModal = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.SM,
                new LiteralText("打开模态框"), () -> modal.setOpen(true));
        openModal.style().width(110f);
        modal = new OreModal(context, new LiteralText("OreModal"),
                new LiteralText("内联 viewport 演示"), ModalSize.DIALOG_MD);
        modal.style().width(250f).height(96f);
        modal.setOpen(true);
        modalRow.addChild(openModal);
        modalRow.addChild(modal);

        Box fontRow = card(context, page, "OreFont", "内置 HarmonyOS Sans，运行时热切换", 20f);
        OreDropdown fontDropdown = new OreDropdown(context, DropdownSize.STANDARD,
                List.of(new LiteralText("默认字体"), new LiteralText("HarmonyOS Sans")));
        fontDropdown.style().width(240f).height(20f);
        fontDropdown.select(OreFonts.bodyFamily() == OreFonts.Family.HARMONY ? 1 : 0);
        fontDropdown.setOnSelect(index -> {
            OreFonts.setBodyFamily(index == 1 ? OreFonts.Family.HARMONY : OreFonts.Family.DEFAULT);
            showPage(pageIndex);
        });
        fontRow.addChild(fontDropdown);

        Box scaleRow = card(context, page, "OreGuiScale", "独立 GUI 尺寸，默认跟随原版", 20f);
        int[] scales = OreGuiScale.availableScales();
        List<IText> scaleOptions = new ArrayList<>();
        scaleOptions.add(new LiteralText("自动（跟随原版）"));
        for (int value : scales) {
            scaleOptions.add(new LiteralText(Integer.toString(value)));
        }
        int selectedScale = 0;
        for (int i = 0; i < scales.length; i++) {
            if (scales[i] == OreGuiScale.override()) {
                selectedScale = i + 1;
                break;
            }
        }
        OreDropdown scaleDropdown = new OreDropdown(context, DropdownSize.STANDARD, scaleOptions);
        scaleDropdown.style().width(240f).height(20f);
        scaleDropdown.select(selectedScale);
        scaleDropdown.setOnSelect(index -> {
            OreGuiScale.setOverride(index == 0 ? OreGuiScale.SYNC : scales[index - 1]);
            panelHeight = Math.max(200f, Math.min(PANEL_H, OreGuiScale.height() - 8f));
            root.style().height(panelHeight);
            showPage(pageIndex);
        });
        scaleRow.addChild(scaleDropdown);
        return page;
    }

    private Box buildTabHorizontal(ComponentContext context) {
        Box page = newPage(context);
        Box row = card(context, page, "OreTabView", "TOP，水平标签 + 页面嵌套 + 点击切换", 150f);
        OreTabView view = new OreTabView(context, OreTabs.TabPlacement.TOP);
        view.style().width(390f).height(150f);
        view.setMetrics(OreTabs.TabMetrics.fixed(120, 24));
        view.addPage(new OreTabs.Tab(new LiteralText("常规"), OreIcons.SEARCH, false),
                tabPage(context, "常规页面：可继续嵌套组件", 350f));
        view.addPage(new OreTabs.Tab(new LiteralText("高级"), OreIcons.DOT, false),
                tabPage(context, "高级页面：切换保留页面状态", 350f));
        view.setCloseable(true);
        view.setAddButtonVisible(true);
        view.setOnAdd(() -> view.addPage(new OreTabs.Tab(new LiteralText("新增"), OreIcons.PLUS, true),
                tabPage(context, "新增页面", 350f)));
        row.addChild(view);
        return page;
    }


    private OreWidget buildLayoutTemplates(ComponentContext context) {
        Box page = new Box(context, LayoutStyle.Direction.COLUMN, GAP);
        page.addChild(new OreLabel(context, new LiteralText("TOP NAV / SIDEBAR / COLUMNS"),
                TypeRole.CAPTION, LabelOverflow.CLIP, Math.round(CONTENT_W)));

        OreWidget navContent = new OreLabel(context, new LiteralText("top-nav content"),
                TypeRole.LABEL, LabelOverflow.CLIP, 200);
        OreWidget nav = PageLayout.topNav(context, NavSpec.of("Brand",
                List.of(NavItem.of("Home", () -> {
                }), NavItem.of("Docs", () -> {
                }))), navContent);
        nav.style().width(CONTENT_W).flexGrow(0f);
        page.addChild(nav);

        OreWidget sidebar = PageLayout.sidebar(context, SidebarSpec.of("Menu",
                List.of(SidebarItem.of("Item A", () -> {
                }), SidebarItem.of("Item B", () -> {
                }))), new OreLabel(context, new LiteralText("sidebar content"),
                TypeRole.LABEL, LabelOverflow.CLIP, 200));
        sidebar.style().width(CONTENT_W).height(80f).flexGrow(0f);
        page.addChild(sidebar);

        OreWidget columns = PageLayout.columns(context, List.of(
                ColumnSpec.fixed(new OreLabel(context, new LiteralText("96"),
                        TypeRole.LABEL, LabelOverflow.CLIP, 60), SizeToken.TAB_WIDTH_SM),
                ColumnSpec.flex(new OreLabel(context, new LiteralText("flex 1"),
                        TypeRole.LABEL, LabelOverflow.CLIP, 80), 1),
                ColumnSpec.flex(new OreLabel(context, new LiteralText("flex 2"),
                        TypeRole.LABEL, LabelOverflow.CLIP, 80), 2)));
        columns.style().width(CONTENT_W).height(48f).flexGrow(0f);
        page.addChild(columns);
        return page;
    }

    private OreWidget buildIconGrids(ComponentContext context) {
        Box page = new Box(context, LayoutStyle.Direction.COLUMN, GAP);
        page.addChild(new OreLabel(context, new LiteralText("ICON 8 / 16 / 32"),
                TypeRole.CAPTION, LabelOverflow.CLIP, Math.round(CONTENT_W)));
        IconKey icon16 = IconKey.of("showcase:grid16");
        IconRegistry.register(icon16, IconSpec.ofGrid(16, borderRows(16)));
        IconKey icon32 = IconKey.of("showcase:grid32");
        IconRegistry.register(icon32, IconSpec.ofGrid(32, borderRows(32)));

        Box row = new Box(context, LayoutStyle.Direction.ROW, 8f);
        row.addChild(new OreIcon(context, OreIcons.CHECK, SizeToken.ICON_LG));
        row.addChild(new OreIcon(context, icon16, 16));
        row.addChild(new OreIcon(context, icon32, 32));
        page.addChild(row);
        page.addChild(new OreLabel(context, new LiteralText("8x8 / 16x16 / 32x32"),
                TypeRole.CAPTION, LabelOverflow.CLIP, Math.round(CONTENT_W)));
        return page;
    }

    private Box buildModelPreview(ComponentContext context) {
        Box page = newPage(context);
        Box row = card(context, page, "OreModelPreview",
                "FREE_ORBIT / AUTO_ORBIT / FIXED（orthographic），未接入模型显示占位", 96f);
        row.addChild(modelPreview(context, ModelPreviewMode.FREE_ORBIT, 30f, "自由拖拽"));
        row.addChild(modelPreview(context, ModelPreviewMode.AUTO_ORBIT, 0f, "自动环绕"));
        row.addChild(modelPreview(context, ModelPreviewMode.FIXED, 45f, "固定 / 正交"));
        OreLabel hint = new OreLabel(context,
                new LiteralText("模型由使用方 IModelPreviewRenderer 注入；HiOre 只负责控件、布局、输入与 PIP 提交点"),
                TypeRole.CAPTION, LabelOverflow.CLIP, Math.round(CONTENT_W));
        hint.style().width(CONTENT_W);
        page.addChild(hint);
        return page;
    }

    private Box buildInteractionCallbacks(ComponentContext context) {
        Box page = newPage(context);

        Box toggleRow = card(context, page, "OreToggle.onChanged", "点击开关，状态文本实时更新", 20f);
        OreLabel toggleState = label(context, "状态：关", 170f, TypeRole.LABEL);
        OreToggle toggle = new OreToggle(context);
        toggle.style().width(48f);
        toggle.setOnChanged(on -> toggleState.setText(new LiteralText("状态：" + (on ? "开" : "关"))));
        toggleRow.addChild(toggleState);
        toggleRow.addChild(toggle);

        Box sliderRow = card(context, page, "OreSlider.onChanged", "拖动滑块，百分比实时更新", 20f);
        OreLabel sliderValue = label(context, "数值：35%", 170f, TypeRole.LABEL);
        OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS);
        slider.style().width(190f);
        slider.setValue(0.35f);
        slider.setOnChanged(v -> sliderValue.setText(new LiteralText("数值：" + Math.round(v * 100f) + "%")));
        sliderRow.addChild(sliderValue);
        sliderRow.addChild(slider);

        Box keybindRow = card(context, page, "OreKeybind.onChanged", "点击后按任意键；Esc 取消并保留原键", 20f);
        OreLabel keyValue = label(context, "当前键码：" + KeyCodes.ENTER, 170f, TypeRole.LABEL);
        OreKeybind keybind = new OreKeybind(context, KeyConflictPolicy.WARN);
        keybind.style().width(190f);
        keybind.setKeyCode(KeyCodes.ENTER);
        keybind.setOnChanged(code -> keyValue.setText(new LiteralText("当前键码：" + code)));
        keybindRow.addChild(keyValue);
        keybindRow.addChild(keybind);

        page.addChild(hint(context, "说明：回调仅在用户交互时触发；程序化 setOn/setValue/setKeyCode 不触发。"));
        return page;
    }

    private Box buildChineseTypography(ComponentContext context) {
        Box page = newPage(context);

        Box titleRow = card(context, page, "TypeRole.TITLE 中文",
                "标题含中文：回退正文默认字体，应正常显示而非方框", 24f);
        titleRow.addChild(fullWidthLabel(context, "中文标题：安全设置（TITLE）", TypeRole.TITLE));

        Box headingRow = card(context, page, "TypeRole.HEADING 中文", "对照组：分组标题", 20f);
        headingRow.addChild(fullWidthLabel(context, "中文分组标题（HEADING）", TypeRole.HEADING));

        Box bodyRow = card(context, page, "TypeRole.BODY 中文", "正文中文", 16f);
        bodyRow.addChild(fullWidthLabel(context, "正文示例：高度呼号 / 安全功能（BODY）", TypeRole.BODY));

        Box asciiRow = card(context, page, "TypeRole.TITLE ASCII", "纯英文标题仍使用 Minecraft Ten", 24f);
        asciiRow.addChild(fullWidthLabel(context, "ASCII Title (Minecraft Ten)", TypeRole.TITLE));

        page.addChild(hint(context, "若中文标题显示为方框，说明字体回退失效，请反馈。"));
        return page;
    }

    private Box buildScrollableForm(ComponentContext context) {
        Box page = newPage(context);
        page.style().flexGrow(1f);

        OreSurface content = new OreSurface(context, SurfaceVariant.CARD);
        content.style().width(CONTENT_W).direction(LayoutStyle.Direction.COLUMN).gap(2f)
                .padding(new Insets(4f, 4f, 4f, 4f));
        float rowWidth = CONTENT_W - 16f;
        for (int i = 1; i <= 14; i++) {
            Box row = new Box(context, LayoutStyle.Direction.ROW, 6f);
            row.style().width(rowWidth).height(20f).alignItems(LayoutStyle.Align.CENTER);
            row.addChild(label(context, "设置项 " + i + "：", 110f, TypeRole.LABEL));
            if (i % 3 == 1) {
                OreLabel state = label(context, "关", 60f, TypeRole.LABEL);
                OreToggle toggle = new OreToggle(context);
                toggle.style().width(48f);
                toggle.setOnChanged(on -> state.setText(new LiteralText(on ? "开" : "关")));
                row.addChild(state);
                row.addChild(toggle);
            } else if (i % 3 == 2) {
                OreLabel value = label(context, "30%", 60f, TypeRole.LABEL);
                OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS);
                slider.style().width(150f);
                slider.setValue(0.3f);
                slider.setOnChanged(v -> value.setText(new LiteralText(Math.round(v * 100f) + "%")));
                row.addChild(value);
                row.addChild(slider);
            } else {
                OreKeybind keybind = new OreKeybind(context, KeyConflictPolicy.WARN);
                keybind.style().width(150f);
                keybind.setKeyCode(KeyCodes.ENTER);
                row.addChild(keybind);
            }
            content.addChild(row);
        }
        OreScrollPane scroll = new OreScrollPane(context, content, ScrollBarPolicy.ALWAYS);
        scroll.style().width(CONTENT_W).height(Float.NaN).flexGrow(1f);

        page.addChild(hint(context, "整页填满 + 可滚动：滚到底部后点击最后几行控件应生效（P46 命中 + P47 回调）。"));
        page.addChild(scroll);
        return page;
    }

    private Box buildBareGroups(ComponentContext context) {
        Box page = newPage(context);
        Box demo = card(context, page, "OreLayoutGroup / SceneBuilder.group()",
                "一个底板内 3 组横向 label+slider，无每行内层边框", 96f);
        demo.style().direction(LayoutStyle.Direction.COLUMN).alignItems(LayoutStyle.Align.START);

        OreLayoutGroup stack = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN);
        stack.gap(Space.MD);
        for (int i = 1; i <= 3; i++) {
            OreLayoutGroup row = new OreLayoutGroup(context, LayoutStyle.Direction.ROW);
            row.gap(Space.MD);
            row.addChild(label(context, "分组 " + i + "：", 140f, TypeRole.LABEL));
            OreLabel value = label(context, "20%", 60f, TypeRole.LABEL);
            OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS);
            slider.style().width(180f);
            slider.setValue(i * 0.2f);
            slider.setOnChanged(v -> value.setText(new LiteralText(Math.round(v * 100f) + "%")));
            row.addChild(slider);
            row.addChild(value);
            stack.addChild(row);
        }
        demo.addChild(stack);
        page.addChild(hint(context,
                "SceneBuilder 等价：group(LayoutStyle.Direction.ROW, Space.MD, "
                        + "SceneBuilder.column().label(...).slider(...))"));
        return page;
    }

    private Box buildE1Positioning(ComponentContext context) {
        Box page = newPage(context);
        Box demo = card(context, page, "E1 OreBox / wrap / 绝对定位",
                "OreBox 无绘制容器：flex-wrap 折行 + ABSOLUTE 精确定位", 104f);
        demo.style().direction(LayoutStyle.Direction.COLUMN).alignItems(LayoutStyle.Align.START);

        OreBox wrap = new OreBox(context);
        wrap.style().width(360f).height(62f)
                .direction(LayoutStyle.Direction.ROW)
                .wrap(LayoutStyle.Wrap.WRAP).gap(4f);
        for (int i = 1; i <= 6; i++) {
            OreSurface chip = new OreSurface(context, SurfaceVariant.CARD);
            chip.style().width(110f).height(28f).padding(new Insets(2f, 4f, 2f, 4f));
            chip.addChild(label(context, "chip " + i, 102f, TypeRole.CAPTION));
            wrap.addChild(chip);
        }
        demo.addChild(wrap);

        // ABSOLUTE demo lives in its own row so the absolutely-positioned chip sits in the empty
        // right half of that row instead of overlapping the wrapping chips above.
        OreBox absHost = new OreBox(context);
        absHost.style().width(360f).height(28f)
                .direction(LayoutStyle.Direction.ROW).gap(4f);
        OreSurface normalChip = new OreSurface(context, SurfaceVariant.CARD);
        normalChip.style().width(110f).height(26f).padding(new Insets(2f, 4f, 2f, 4f));
        normalChip.addChild(label(context, "常规流式", 102f, TypeRole.CAPTION));
        absHost.addChild(normalChip);
        OreBox absolute = new OreBox(context);
        absolute.style().width(110f).height(26f)
                .position(LayoutStyle.Position.ABSOLUTE).left(240f).top(1f);
        OreSurface absChip = new OreSurface(context, SurfaceVariant.WELL);
        absChip.style().width(110f).height(26f).padding(new Insets(2f, 4f, 2f, 4f));
        absChip.addChild(label(context, "ABS 定位", 102f, TypeRole.CAPTION));
        absolute.addChild(absChip);
        absHost.addChild(absolute);
        demo.addChild(absHost);

        page.addChild(hint(context,
                "wrap 折行与 ABSOLUTE 定位由 LayoutStyle 暴露；OreBox 自身不提交任何像素。"));
        return page;
    }

    private Box buildE2Fit(ComponentContext context) {
        Box page = newPage(context);
        Box demo = card(context, page, "E2 FitPolicy.CONTAIN",
                "基准画布 448×480 等比缩放到视口并居中留边", 40f);
        OreButton open = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText("打开等比适配场景"), () ->
                        Minecraft.getInstance().gui.setScreen(new HiOreFitDemoScreen()));
        open.style().width(220f);
        demo.addChild(open);
        page.addChild(hint(context,
                "进入后调整窗口大小或切换 GUI scale：整页应等比缩放、居中、按钮命中位置正确。"));
        return page;
    }

    private Box buildE3CustomModal(ComponentContext context) {
        Box page = newPage(context);
        Box demo = card(context, page, "E3 OreModal 自定义内容",
                "内嵌任意控件；点内部不关闭，遮罩/×/ESC 关闭", 40f);
        OreButton open = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText("打开自定义内容弹窗"), () -> openCustomModal(context));
        open.style().width(220f);
        demo.addChild(open);
        page.addChild(hint(context,
                "弹窗内按钮/文本框可交互且不自动关闭；点遮罩、右上 × 或按 ESC 关闭并触发 onClose。"));
        return page;
    }

    private void openCustomModal(ComponentContext context) {
        if (tree == null) {
            return;
        }
        Box content = new Box(context, LayoutStyle.Direction.COLUMN, 6f);
        content.style().width(300f).height(140f).padding(new Insets(8f, 8f, 8f, 8f))
                .alignItems(LayoutStyle.Align.START);
        OreLabel status = label(context, "点击次数：0", 280f, TypeRole.LABEL);
        int[] clicks = {0};
        OreButton click = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText("点我 +1"), () -> {
                    clicks[0]++;
                    status.setText(new LiteralText("点击次数：" + clicks[0]));
                });
        click.style().width(160f);
        OreTextField field = new OreTextField(context, InputValidation.TEXT, 32);
        field.setText("输入文本…");
        field.style().width(280f);
        content.addChild(status);
        content.addChild(click);
        content.addChild(field);
        OreModal modal = new OreModal(context, new LiteralText("自定义内容弹窗"), content, 320f, 180f);
        modal.setOnClose(() -> LOG.info("[hiore] custom modal closed"));
        tree.overlayManager().push(modal, OverlayManager.Layer.MODAL);
        modal.setOpen(true);
    }

    private Box buildE4ItemSlot(ComponentContext context) {
        Box page = newPage(context);
        Box demo = card(context, page, "E4 OreItemSlot",
                "单数显示 + 动态红/绿 ARGB + bounds 居中", 40f);
        OreItemSlot single = new OreItemSlot(context, SlotStyle.STANDARD_18);
        single.setItem(new PreviewItem(1, false, 0, 0));
        single.setShowSingleCount(true);
        OreItemSlot normal = new OreItemSlot(context, SlotStyle.STANDARD_18);
        normal.setItem(new PreviewItem(5, false, 0, 0));
        OreItemSlot red = new OreItemSlot(context, SlotStyle.STANDARD_18);
        red.setItem(new PreviewItem(3, false, 0, 0));
        red.setCountArgb(-54999);
        OreItemSlot green = new OreItemSlot(context, SlotStyle.STANDARD_18);
        green.setItem(new PreviewItem(8, false, 0, 0));
        green.setCountArgb(-11740828);
        OreItemSlot large = new OreItemSlot(context, SlotStyle.LARGE_26);
        large.setItem(new PreviewItem(2, false, 0, 0));
        large.style().width(22f).height(22f);
        demo.addChild(single);
        demo.addChild(normal);
        demo.addChild(red);
        demo.addChild(green);
        demo.addChild(large);
        page.addChild(hint(context,
                "1（单数仍显示）· 5（默认）· 3（红 ARGB）· 8（绿 ARGB）· 22×22 自定义尺寸居中。"));
        return page;
    }

    private Box buildE5IconButton(ComponentContext context) {
        Box page = newPage(context);
        Box demo = card(context, page, "E5 OreIconButton / OreIcons.MENU",
                "IconKey 与外部纹理、active 高亮、hitPadding 扩大命中", 52f);
        int[] clicks = {0};
        OreLabel status = label(context, "MENU 点击：0", 150f, TypeRole.LABEL);
        OreIconButton menu = new OreIconButton(context, OreIcons.MENU, 16, () -> {
            clicks[0]++;
            status.setText(new LiteralText("MENU 点击：" + clicks[0]));
        });
        menu.style().width(24f).height(24f);
        OreIconButton close = new OreIconButton(context, OreIcons.CLOSE, 16, () -> {
        }).setActive(true);
        close.style().width(24f).height(24f);
        OreIconButton plus = new OreIconButton(context, OreIcons.PLUS, 16, () -> {
        });
        plus.style().width(24f).height(24f);
        OreIconButton texture = new OreIconButton(context,
                "minecraft:textures/item/apple.png", 16, () -> {
        });
        texture.style().width(24f).height(24f);
        demo.addChild(menu);
        demo.addChild(close);
        demo.addChild(plus);
        demo.addChild(texture);
        demo.addChild(status);
        page.addChild(hint(context,
                "MENU(16×16 汉堡) · CLOSE(active=ACCENT) · PLUS · 外部纹理 apple；点击 MENU 计数。"));
        return page;
    }

    private Box buildE6ModSwitcher(ComponentContext context) {
        Box page = newPage(context);
        registerDemoScreens();
        Box demo = card(context, page, "E6 跨模组切换器",
                "HiOreScreenRegistry + 左侧抽屉（图标/当前项高亮/遮罩关闭）", 40f);
        OreButton open = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText("打开切换抽屉"), () -> openSwitcher(context));
        open.style().width(200f);
        demo.addChild(open);
        page.addChild(hint(context,
                "左侧标记表示当前界面。点击条目切换界面，点击遮罩或按 Esc 关闭抽屉。"));
        return page;
    }

    private void registerDemoScreens() {
        HiOreScreenRegistry.register(new HiOreScreenRegistry.Entry("hiore-official-example:showcase",
                new LiteralText("组件总览 Showcase"), OreIcons.DOT, null, 0, null,
                () -> Minecraft.getInstance().gui.setScreen(new HiOreComponentShowcaseScreen())));
        HiOreScreenRegistry.register(new HiOreScreenRegistry.Entry("hiore-official-example:fit",
                new LiteralText("等比适配演示"), OreIcons.DOT, null, 1, null,
                () -> Minecraft.getInstance().gui.setScreen(new HiOreFitDemoScreen())));
        HiOreScreenRegistry.register(new HiOreScreenRegistry.Entry("hiore-official-example:scene",
                new LiteralText("Scene DSL 演示"), OreIcons.DOT, null, 2, null,
                () -> Minecraft.getInstance().gui.setScreen(new HiOreSceneDemoScreen())));
    }

    private void openSwitcher(ComponentContext context) {
        if (tree == null) {
            return;
        }
        String current = "hiore-official-example:showcase";
        List<OreModSwitcherDrawer.Item> items = new ArrayList<>();
        for (HiOreScreenRegistry.Entry entry : HiOreScreenRegistry.availableEntries()) {
            items.add(new OreModSwitcherDrawer.Item(entry.id(), entry.title(), entry.icon(),
                    entry.textureIconId(), entry.id().equals(current)));
        }
        OreModSwitcherDrawer drawer = new OreModSwitcherDrawer(context, items,
                id -> HiOreScreenRegistry.open(id), () -> LOG.info("[hiore] switcher closed"));
        tree.overlayManager().push(drawer, OverlayManager.Layer.MODAL);
        drawer.setOpen(true);
    }

    private OreLabel label(ComponentContext context, String text, float width, TypeRole role) {
        OreLabel result = new OreLabel(context, new LiteralText(text), role, LabelOverflow.CLIP,
                Math.round(width));
        result.style().width(width);
        return result;
    }

    private OreLabel fullWidthLabel(ComponentContext context, String text, TypeRole role) {
        OreLabel result = new OreLabel(context, new LiteralText(text), role, LabelOverflow.ELLIPSIS,
                Math.round(CARD_INNER_W));
        result.style().width(CARD_INNER_W);
        return result;
    }

    private OreLabel hint(ComponentContext context, String text) {
        OreLabel result = new OreLabel(context, new LiteralText(text), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, Math.round(CONTENT_W));
        result.style().width(CONTENT_W);
        return result;
    }

    private static OreModelPreview modelPreview(ComponentContext context, ModelPreviewMode mode,
                                                 float yaw, String placeholder) {
        OreModelPreview preview = new OreModelPreview(context);
        preview.style().width(96f).height(96f);
        preview.setMode(mode);
        preview.setView(yaw, mode == ModelPreviewMode.AUTO_ORBIT ? 25f : 15f);
        preview.setPlaceholderText(new LiteralText(placeholder));
        if (mode == ModelPreviewMode.FIXED) {
            preview.setOrthographic(true);
        }
        return preview;
    }

    private static int[] borderRows(int grid) {
        int[] rows = new int[grid];
        int mask = grid == 32 ? -1 : (1 << grid) - 1;
        rows[0] = mask;
        rows[grid - 1] = mask;
        for (int i = 1; i < grid - 1; i++) {
            rows[i] = (1 << (grid - 1)) | 1;
        }
        return rows;
    }

    private Box buildTabVertical(ComponentContext context) {
        Box page = newPage(context);
        Box row = card(context, page, "OreTabView", "LEFT，垂直标签栏 + 页面嵌套", 150f);
        OreTabView view = new OreTabView(context, OreTabs.TabPlacement.LEFT);
        view.style().width(390f).height(150f);
        view.setMetrics(OreTabs.TabMetrics.fixed(140, 24));
        view.addPage(new OreTabs.Tab(new LiteralText("常规"), OreIcons.SEARCH, false),
                tabPage(context, "垂直页面一", 220f));
        view.addPage(new OreTabs.Tab(new LiteralText("高级"), OreIcons.DOT, false),
                tabPage(context, "垂直页面二", 220f));
        view.setCloseable(true);
        view.setAddButtonVisible(true);
        view.setOnAdd(() -> view.addPage(new OreTabs.Tab(new LiteralText("新增"), OreIcons.PLUS, true),
                tabPage(context, "新增页面", 220f)));
        row.addChild(view);
        return page;
    }

    private OreSurface tabPage(ComponentContext context, String title, float width) {
        OreSurface page = new OreSurface(context, SurfaceVariant.PANEL);
        page.style().width(width).padding(new Insets(6f, 6f, 6f, 6f)).gap(4f);
        OreLabel label = new OreLabel(context, new LiteralText(title), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, (int) (width - 12f));
        label.style().width(width - 12f);
        OreButton button = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.SM,
                new LiteralText("页面内按钮"), () -> {
                });
        button.style().width(width - 12f);
        page.addChild(label);
        page.addChild(button);
        page.addChild(new OreToggle(context));
        return page;
    }

    private static OreSurface cardSurface(ComponentContext context, String text, float height) {
        OreSurface surface = new OreSurface(context, SurfaceVariant.CARD);
        surface.style().width(360f).height(height).padding(new Insets(4f, 4f, 4f, 4f)).gap(2f);
        OreLabel label = new OreLabel(context, new LiteralText(text),
                TypeRole.CAPTION, LabelOverflow.CLIP, 340);
        label.style().width(340f);
        surface.addChild(label);
        return surface;
    }

    private static void addFluid(Box row, ComponentContext context, float level) {
        OreFluidSlot fluid = new OreFluidSlot(context);
        fluid.style().width(26f).height(26f);
        fluid.setLevel(level);
        fluid.setFluid(new Fabric26FluidHandle(
                Identifier.fromNamespaceAndPath("minecraft", "block/water_still"), -1));
        row.addChild(fluid);
    }

    private static void addButton(Box row, ComponentContext context, ButtonVariant variant, String label) {
        OreButton button = new OreButton(context, variant, ControlSize.MD,
                new LiteralText(label), () -> {
                });
        button.style().width(74f);
        row.addChild(button);
    }

    private static void addProgress(Box row, ComponentContext context, ProgressStyle style,
                                     float value, String text) {
        OreProgressBar progress = new OreProgressBar(context, style);
        progress.style().width(126f);
        progress.setValue(value);
        if (text != null) {
            progress.setText(new LiteralText(text));
        }
        row.addChild(progress);
    }

    private static void addLabel(Box row, ComponentContext context, String text,
                                 LabelOverflow overflow, float width, int maxLines) {
        OreLabel label = new OreLabel(context, new LiteralText(text), TypeRole.CAPTION,
                overflow, (int) width, maxLines, TextAlign.START);
        label.style().width(width);
        row.addChild(label);
    }

    private Box buildPageTurn(ComponentContext context) {
        Box page = newPage(context);
        Box contrast = card(context, page, "分段文字", "快速连点，观察白色胶囊经过文字时的颜色", 32f);
        var picker = new OreSegmentedControl(context, Orientation.HORIZONTAL, List.of())
                .setItems(List.of("概览", "外观", "声音", "操作", "高级"))
                .setBaseStyle(new PanelStyle(Radius.PILL, MaterialKey.WELL, null, null))
                .setSelectionStyle(new PanelStyle(Radius.PILL, TITANIUM, null, null))
                .setLabelColors(ColorRole.TEXT_PRIMARY, ColorRole.TEXT_ON_LIGHT,
                        ColorRole.TEXT_MUTED, ColorRole.TEXT_DISABLED)
                .setItemMuted(2, true).setItemEnabled(4, false);
        picker.style().width(360f);
        contrast.addChild(picker);

        Box stage = card(context, page, "双页切换", "第一页可滚动，翻页中点击另一页可反转", 56f);
        var list = new OreSurface(context, SurfaceVariant.WELL);
        list.style().width(360f).height(120f).gap(context.theme().space(Space.SM))
                .padding(Insets.uniform(context.theme().space(Space.XS)));
        for (String line : List.of("第一行   滚动列表", "第二行   平滑滚动", "第三行   固定裁剪框",
                "第四行   滚动条独立绘制", "第五行   保留小数位移", "第六行   已到达列表末尾")) {
            list.addChild(new OreLabel(context, new LiteralText(line), TypeRole.BODY, LabelOverflow.CLIP, 300));
        }
        var scroll = new OreScrollPane(context, list, ScrollBarPolicy.ALWAYS).setSmoothCompositing(true);
        scroll.style().width(360f).height(56f);
        var detail = new OreSurface(context, SurfaceVariant.CARD)
                .setPanelStyle(new PanelStyle(Radius.LG, HORIZON, BorderKey.GLASS, null));
        detail.style().width(360f).height(56f);
        detail.addChild(new OreLabel(context, new LiteralText("DETAILS"), TypeRole.DISPLAY, LabelOverflow.CLIP, 300));
        detail.addChild(new OreLabel(context, new LiteralText("按列表返回第一页"), TypeRole.BODY, LabelOverflow.CLIP, 300));
        var turn = new OrePageTurn(context).show(scroll, OrePageTurn.Direction.FORWARD);
        turn.style().width(360f).height(56f);
        stage.addChild(turn);
        Box navigation = card(context, page, "导航", "连续切换列表和详情", 32f);
        var back = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                new LiteralText("列表"), () -> turn.show(scroll, OrePageTurn.Direction.BACKWARD));
        var next = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText("详情"), () -> turn.show(detail, OrePageTurn.Direction.FORWARD));
        back.style().width(120f);
        next.style().width(120f);
        navigation.addChild(back);
        navigation.addChild(next);
        return page;
    }

    private Box buildMotionControls(ComponentContext context) {
        Box page = newPage(context);
        PanelStyle glass = new PanelStyle(Radius.PILL, MaterialKey.GLASS, BorderKey.GLASS, null);
        PanelStyle bright = new PanelStyle(Radius.PILL, HORIZON, BorderKey.GLASS, ShadowKey.FLOATING);
        PanelStyle ice = new PanelStyle(Radius.PILL, ICE, BorderKey.GLASS, null);
        Box labels = card(context, page, "混排标题", "ASCII 使用 Minecraft Ten，中文沿用正文字体", 32f);
        labels.addChild(new OreLabel(context, new LiteralText("MOTION"), TypeRole.DISPLAY,
                LabelOverflow.ELLIPSIS, 120, 1, TextAlign.CENTER));
        labels.addChild(new OreLabel(context, new LiteralText("动效预览"), TypeRole.DISPLAY,
                LabelOverflow.ELLIPSIS, 120, 1, TextAlign.CENTER));
        Box nav = card(context, page, "分段器", "试试连点第一、第四、第二项，最后一项已禁用", 32f);
        var full = List.of("概览", "外观", "声音", "操作", "高级");
        var compact = List.of("概览", "外观", "声音");
        var picker = new OreSegmentedControl(context, Orientation.HORIZONTAL, List.of())
                .setItems(full).setItemMuted(2, true).setItemEnabled(4, false)
                .setBaseStyle(glass).setSelectionStyle(bright);
        picker.style().width(360f);
        nav.addChild(picker);
        Box controls = card(context, page, "开关和按钮", "快速反转轨道，或拖出按下的按钮", 32f);
        controls.addChild(new OreToggle(context).setTrackStyles(glass, bright).setThumbStyle(ice));
        var active = new OreToggle(context).setTrackStyles(glass, bright).setThumbStyle(ice);
        active.setOn(true);
        controls.addChild(active);
        var resize = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText("切换 3 / 5 项"), () -> {
                    boolean expand = picker.labels().size() == compact.size();
                    picker.setItems(expand ? full : compact);
                    if (expand) picker.setItemEnabled(4, false);
                }).setPanelStates(new dev.hiore.theme.PanelStates(glass, bright, ice, null, null));
        resize.style().width(120f);
        controls.addChild(resize);
        return page;
    }

    private Box buildStyledControls(ComponentContext context) {
        Box page = newPage(context);
        PanelStyle glass = new PanelStyle(Radius.PILL, MaterialKey.GLASS, BorderKey.GLASS, null);
        PanelStyle light = new PanelStyle(Radius.PILL, HORIZON, BorderKey.GLASS, null);
        PanelStyle ice = new PanelStyle(Radius.PILL, ICE, null, null);
        Box row = card(context, page, "交互状态", "移动鼠标查看悬浮材质，点击打开可逆弹窗", 32f);
        OreButton button = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                new LiteralText("打开弹窗"), () -> {
                    OreTextField field = new OreTextField(context, InputValidation.TEXT, 32,
                            new Fabric26TextFieldHost(32));
                    field.style().width(280f);
                    field.setText("焦点与输入");
                    OreModal popup = new OreModal(context, new LiteralText("玻璃面板"), field, 320f, 180f)
                            .setTransition(dev.hiore.theme.LayerTransition.FLOATING).setBlurProgress(1f)
                            .setPanelStyle(new PanelStyle(Radius.LG, MaterialKey.GLASS, BorderKey.GLASS, ShadowKey.FLOATING));
                    tree.overlayManager().push(popup, OverlayManager.Layer.MODAL);
                    popup.setOpen(true);
                }).setPanelStates(new dev.hiore.theme.PanelStates(glass, light, ice, null, null));
        button.style().width(120f);
        row.addChild(button);
        row.addChild(new OreToggle(context).setTrackStyle(glass).setThumbStyle(ice));
        OreToggle on = new OreToggle(context).setTrackStyle(light).setThumbStyle(glass);
        on.setOn(true);
        row.addChild(on);
        Box progress = card(context, page, "滑条与分段器", "独立轨道、进度、旋钮和选中胶囊", 32f);
        OreSlider slider = new OreSlider(context, SliderMode.CONTINUOUS)
                .setTrackStyle(glass).setFillStyle(light).setKnobStyle(ice);
        slider.setValue(0.5f);
        progress.addChild(slider);
        progress.addChild(new OreSegmentedControl(context, Orientation.HORIZONTAL,
                List.of(new LiteralText("一"), new LiteralText("二"), new LiteralText("三")))
                .setBaseStyle(glass).setSelectionStyle(light));
        Box items = card(context, page, "物品槽", "关闭槽底后保留物品、单数和缺料颜色", 32f);
        bareSlot = new OreItemSlot(context, SlotStyle.STANDARD_18)
                .setChromeVisible(false).setShowSingleCount(true).setCountColor(ColorRole.GLASS_TINT);
        bareSlot.setItem(new PreviewItem(1, false, 0, 0));
        items.addChild(bareSlot);
        return page;
    }

    private Box buildStrokes(ComponentContext context) {
        Box page = newPage(context);
        OreSurface plot = new OreSurface(context, SurfaceVariant.WELL);
        plot.style().width(CONTENT_W).height(160f);
        float[] x = new float[64], slope = new float[64], spikes = new float[64], flat = new float[64];
        for (int i = 0; i < x.length; i++) {
            float u = i / (x.length - 1f);
            x[i] = 12f + u * 260f;
            slope[i] = 32f + (float) Math.cos(u * Math.TAU) * Space.MD.value();
            spikes[i] = 82f + (i % 16 == 0 ? -Space.LG.value() : Space.SM.value());
            flat[i] = 132f;
        }
        x[30] = x[29];
        slope[30] = slope[29];
        StrokeStyle solid = StrokeStyle.solid(Border.THICK);
        StrokeStyle miter = new StrokeStyle(Border.THICK, StrokeStyle.Join.MITER, StrokeStyle.Cap.FLAT,
                4f, Space.NONE, Space.NONE, 0f);
        StrokeStyle dashed = new StrokeStyle(Border.THICK, StrokeStyle.Join.ROUND, StrokeStyle.Cap.FLAT,
                4f, Space.SM, Space.XS, 0f);
        plot.setCustomRender(view -> {
            // The plot uses the same captured data for all GUI scales.
            view.polyline(x, slope, x.length, ColorRole.GAUGE_TICK, solid);
            view.polyline(x, spikes, x.length, ColorRole.GLASS_TINT, miter);
            view.polyline(x, flat, x.length, ColorRole.GLASS_LIGHT, dashed);
            view.arc(346f, 74f, 32f, 135f, 270f, ColorRole.GLASS_TINT, Border.LIP_PANEL, StrokeStyle.Cap.ROUND);
            view.arc(346f, 74f, 24f, 45f, -270f, ColorRole.GAUGE_TICK, Border.THICK, StrokeStyle.Cap.FLAT);
        });
        page.addChild(plot);
        page.addChild(fullWidthLabel(context, "64 点缓坡  /  限幅斜接  /  连续虚线  /  正反向圆弧", TypeRole.BODY));
        return page;
    }

    private Box buildMaterials(ComponentContext context) {
        Box page = newPage(context);
        OreSurface horizon = new OreSurface(context, SurfaceVariant.PANEL)
                .setPanelStyle(new PanelStyle(Radius.XL, HORIZON, null, null));
        horizon.style().width(CONTENT_W).height(148f).direction(LayoutStyle.Direction.ROW)
                .gap(context.theme().space(Space.XL)).alignItems(LayoutStyle.Align.CENTER)
                .justifyContent(LayoutStyle.Justify.CENTER);
        horizon.addChild(materialCard(context, MaterialKey.GLASS, "载具展厅", "玻璃 · 椭圆高光", "内外阴影"));
        horizon.addChild(materialCard(context, ICE, "冰原基地", "纹理 · 透明渐变", "圆角裁剪"));
        page.addChild(horizon);
        page.addChild(fullWidthLabel(context, "PanelStyle    三色渐变底板  /  半透明描边  /  纯描边胶囊", TypeRole.BODY));
        return page;
    }

    private static OreSurface materialCard(ComponentContext context, MaterialKey material, String title,
                                           String detail, String tag) {
        OreSurface card = new OreSurface(context, SurfaceVariant.CARD)
                .setPanelStyle(new PanelStyle(Radius.XL, material, BorderKey.GLASS, ShadowKey.FLOATING));
        int width = 170;
        int padding = context.theme().space(Space.MD);
        int inner = width - 2 * padding;
        card.style().width(width).height(96f).padding(Insets.uniform(padding)).gap(context.theme().space(Space.SM))
                .justifyContent(LayoutStyle.Justify.CENTER);
        card.addChild(new OreLabel(context, new LiteralText(title), TypeRole.TITLE, LabelOverflow.ELLIPSIS, inner));
        card.addChild(new OreLabel(context, new LiteralText(detail), TypeRole.BODY, LabelOverflow.ELLIPSIS, inner));
        OreSurface pill = new OreSurface(context, SurfaceVariant.CARD)
                .setPanelStyle(new PanelStyle(Radius.PILL, MaterialKey.NONE, BorderKey.GLASS, null));
        pill.style().height(context.theme().size(SizeToken.CONTROL_HEIGHT_LG))
                .padding(Insets.uniform(context.theme().space(Space.NONE)))
                .alignItems(LayoutStyle.Align.CENTER).justifyContent(LayoutStyle.Justify.CENTER);
        pill.addChild(new OreLabel(context, new LiteralText(tag), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, inner, 1, TextAlign.CENTER));
        card.addChild(pill);
        return card;
    }

    private Box newPage(ComponentContext context) {
        Box page = new Box(context, LayoutStyle.Direction.COLUMN, GAP);
        page.style().width(CONTENT_W);
        return page;
    }

    private Box card(ComponentContext context, Box page, String name, String note, float demoHeight) {
        float nameLine = context.theme().type(TypeRole.CAPTION).lineHeight();
        float height = CARD_PAD * 2f + nameLine + CARD_GAP + demoHeight;
        OreSurface surface = new OreSurface(context, SurfaceVariant.CARD);
        surface.style().width(CARD_W).height(height)
                .padding(new Insets(CARD_PAD, 4f, CARD_PAD, 4f)).gap(CARD_GAP);
        OreLabel label = new OreLabel(context,
                new LiteralText(name + "   " + note), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, (int) CARD_INNER_W);
        label.style().width(CARD_INNER_W);
        Box demo = new Box(context, LayoutStyle.Direction.ROW, 4f);
        demo.style().width(CARD_INNER_W).height(demoHeight)
                .alignItems(LayoutStyle.Align.CENTER);
        surface.addChild(label);
        surface.addChild(demo);
        page.addChild(surface);
        return demo;
    }

    private static List<IItemHandle> fallbackItems() {
        return List.of(
                new PreviewItem(5, false, 0, 0), new PreviewItem(12, false, 0, 0),
                new PreviewItem(32, false, 0, 0), new PreviewItem(8, false, 0, 0),
                new PreviewItem(3, false, 0, 0), new PreviewItem(1, false, 0, 0),
                new PreviewItem(16, false, 0, 0), new PreviewItem(2, false, 0, 0),
                new PreviewItem(4, false, 0, 0));
    }

    private static final class Box extends OreWidget {
        private Box(ComponentContext context, LayoutStyle.Direction direction, float gap) {
            super(context);
            style().direction(direction);
            style().gap(gap);
        }
    }

    private static final class PreviewItem implements IItemHandle {
        private final int count;
        private final boolean damageable;
        private final int durability;
        private final int durabilityMax;

        private PreviewItem(int count, boolean damageable, int durability, int durabilityMax) {
            this.count = count;
            this.damageable = damageable;
            this.durability = durability;
            this.durabilityMax = durabilityMax;
        }

        @Override
        public boolean isEmpty() {
            return count <= 0;
        }

        @Override
        public int count() {
            return count;
        }

        @Override
        public boolean isDamageable() {
            return damageable;
        }

        @Override
        public int durability() {
            return durability;
        }

        @Override
        public int durabilityMax() {
            return durabilityMax;
        }
    }
}
