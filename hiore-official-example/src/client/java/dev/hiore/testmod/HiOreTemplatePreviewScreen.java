package dev.hiore.testmod;

import dev.hiore.adapter262.HiOreHost;
import dev.hiore.api.FitPolicy;
import dev.hiore.components.AccordionMode;
import dev.hiore.components.BadgeSeverity;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.InputValidation;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreAccordion;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreFluidSlot;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreProgressBar;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToast;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ProgressStyle;
import dev.hiore.components.SliderMode;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.ToastSeverity;
import dev.hiore.components.layout.BrowserPage;
import dev.hiore.components.layout.BrowserSpec;
import dev.hiore.components.layout.CollectionPage;
import dev.hiore.components.layout.CollectionSpec;
import dev.hiore.components.layout.DashboardPage;
import dev.hiore.components.layout.DashboardSpec;
import dev.hiore.components.layout.DialogPage;
import dev.hiore.components.layout.DialogSize;
import dev.hiore.components.layout.DialogSpec;
import dev.hiore.components.layout.DocSection;
import dev.hiore.components.layout.DocumentPage;
import dev.hiore.components.layout.DocumentSpec;
import dev.hiore.components.layout.HudAnchor;
import dev.hiore.components.layout.HudEntry;
import dev.hiore.components.layout.HudLayout;
import dev.hiore.components.layout.HudSpec;
import dev.hiore.components.layout.InventoryPage;
import dev.hiore.components.layout.InventorySpec;
import dev.hiore.components.layout.MasterDetailItem;
import dev.hiore.components.layout.MasterDetailPage;
import dev.hiore.components.layout.MasterDetailSpec;
import dev.hiore.components.layout.MetricCard;
import dev.hiore.components.layout.ModelEditorPage;
import dev.hiore.components.layout.ModelEditorSpec;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.layout.PageLayout;
import dev.hiore.components.layout.Section;
import dev.hiore.components.layout.SettingsGroup;
import dev.hiore.components.layout.SettingsPage;
import dev.hiore.components.layout.SettingsRow;
import dev.hiore.components.layout.SettingsSpec;
import dev.hiore.components.layout.SidebarPage;
import dev.hiore.components.layout.SidebarPageSpec;
import dev.hiore.components.layout.SidebarSection;
import dev.hiore.components.layout.WizardPage;
import dev.hiore.components.layout.WizardSpec;
import dev.hiore.components.layout.WizardStep;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Collections;
import java.util.List;

/**
 * Automated visual QA screen cycling official page templates (SettingsPage / BrowserPage / DialogPage)
 * and auxiliary controls (TextField / ProgressBar / Accordion / Toast) across Ore / Modern / Soft.
 */
public final class HiOreTemplatePreviewScreen extends Screen {
    private static final String[] SLIDE_NAMES = {
        "settings-ore", "settings-modern", "settings-soft",
        "browser-ore", "browser-modern", "browser-soft",
        "dialog-ore", "dialog-modern", "dialog-soft",
        "aux-ore", "aux-modern", "aux-soft"
    };
    private static final String[] B3_SLIDE_NAMES = {
        "sidebar-ore", "sidebar-modern", "sidebar-soft",
        "collection-ore", "collection-modern", "collection-soft",
        "master-ore", "master-modern", "master-soft",
        "wizard-ore", "wizard-modern", "wizard-soft",
        "dashboard-ore", "dashboard-modern", "dashboard-soft",
        "inventory-ore", "inventory-modern", "inventory-soft",
        "modeleditor-ore", "modeleditor-modern", "modeleditor-soft",
        "hud-ore", "hud-modern", "hud-soft",
        "document-ore", "document-modern", "document-soft"
    };
    private static final boolean B3_BATCH = "b3".equalsIgnoreCase(System.getProperty("hiore.templateBatch", ""));
    private static final String[] ACTIVE_SLIDES = B3_BATCH ? B3_SLIDE_NAMES : SLIDE_NAMES;
    private static final OreTheme[] THEMES = { OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT };

    private final String prefix;
    private HiOreHost host;
    private int slideIndex;
    private int waitTicks;
    private boolean shotInFlight;

    public HiOreTemplatePreviewScreen() {
        super(Component.literal("HiOre Template Preview"));
        this.prefix = System.getProperty("hiore.shot", "stage2-tpl");
    }

    @Override
    protected void init() {
        if (host == null) {
            mountSlide(0);
        }
    }

    private void mountSlide(int index) {
        if (host != null) {
            host.unmount();
            host = null;
        }
        int kind = index / 3;
        OreTheme theme = THEMES[index % 3];
        SceneModel model;
        if (B3_BATCH) {
            model = switch (kind) {
                case 0 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildSidebar))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 1 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildCollection))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 2 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildMasterDetail))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 3 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildWizard))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 4 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildDashboard))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 5 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildInventory))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 6 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildModelEditor))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 7 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildHud))
                        .withFit(FitPolicy.CONTAIN, Space.SM)
                        .withTransparentRoot();
                default -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildDocument))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
            };
        } else {
            model = switch (kind) {
                case 0 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildSettings))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 1 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildBrowser))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                case 2 -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildDialog))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
                default -> new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, theme,
                        Space.NONE, Space.NONE, List.of(HiOreTemplatePreviewScreen::buildAux))
                        .withFit(FitPolicy.CONTAIN, Space.SM);
            };
        }
        host = HiOreHost.mount(this, model, theme);
        waitTicks = 0;
    }

    private static OreWidget buildSettings(ComponentContext ctx) {
        OreToggle rounded = new OreToggle(ctx);
        rounded.setOn(true);
        OreSlider vol = new OreSlider(ctx, SliderMode.DISCRETE_TICKS);
        vol.setValue(0.6f);
        OreTextField name = new OreTextField(ctx, InputValidation.TEXT, 48);
        name.setText("HiOre 示例预设");
        name.style().width(SizeToken.SLIDER_WIDTH.value());
        SettingsSpec spec = new SettingsSpec(
                new LiteralText("系统设置"),
                new LiteralText("三主题共享页面模板 · 长文本自动截断不挤压控件"),
                List.of(
                        SettingsGroup.of("界面与主题", "基础外观与交互偏好设置", List.of(
                                SettingsRow.of("启用柔和动效", "在圆角主题下启用可中断弹簧过渡", rounded),
                                SettingsRow.of("界面音效强度", "调节点击、开关与弹窗提示音量", vol),
                                SettingsRow.of("当前配置名称", "输入并保存当前预设名称（用于核对 Soft 对比度）", name)))),
                List.of(new OreButton(ctx, ButtonVariant.GHOST, ControlSize.MD, new LiteralText("重置"), () -> { })),
                List.of(
                        new OreButton(ctx, ButtonVariant.SECONDARY, ControlSize.MD, new LiteralText("取消"), () -> { }),
                        new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.MD, new LiteralText("应用设置"), () -> { })),
                new LiteralText("暂无可配置项"));
        SettingsPage page = PageLayout.settings(ctx, spec);
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildBrowser(ComponentContext ctx) {
        OreSurface row1 = new OreSurface(ctx, SurfaceVariant.CARD);
        row1.style().direction(LayoutStyle.Direction.ROW).gap(Space.SM.value())
                .padding(new Insets(Space.SM.value(), Space.MD.value(), Space.SM.value(), Space.MD.value()))
                .alignItems(LayoutStyle.Align.CENTER);
        OreLabel title1 = new OreLabel(ctx, new LiteralText("HiOre 暗色材质包 (1.2x)"), TypeRole.HEADING,
                LabelOverflow.ELLIPSIS, SizeToken.TOOL_WIDTH.value());
        title1.style().flexGrow(1f);
        OreButton enable1 = new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.SM, new LiteralText("启用"), () -> { });
        enable1.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        row1.addChild(title1);
        row1.addChild(enable1);

        OreSurface row2 = new OreSurface(ctx, SurfaceVariant.CARD);
        row2.style().direction(LayoutStyle.Direction.ROW).gap(Space.SM.value())
                .padding(new Insets(Space.SM.value(), Space.MD.value(), Space.SM.value(), Space.MD.value()))
                .alignItems(LayoutStyle.Align.CENTER);
        OreLabel title2 = new OreLabel(ctx, new LiteralText("超长名称资源包测试用于验证窄屏省略号与滚动条行为"), TypeRole.HEADING,
                LabelOverflow.ELLIPSIS, SizeToken.TOOL_WIDTH.value());
        title2.style().flexGrow(1f);
        OreButton detail2 = new OreButton(ctx, ButtonVariant.SECONDARY, ControlSize.SM, new LiteralText("详情"), () -> { });
        detail2.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        row2.addChild(title2);
        row2.addChild(detail2);

        BrowserSpec spec = new BrowserSpec(
                new LiteralText("资源包浏览器"),
                new LiteralText("BrowserPage 官方目录模板"),
                List.of(new LiteralText("全部"), new LiteralText("已启用"), new LiteralText("收藏")),
                List.of(row1, row2),
                List.of(new OreButton(ctx, ButtonVariant.SECONDARY, ControlSize.MD, new LiteralText("返回"), () -> { })),
                new LiteralText("没有匹配的条目"),
                new LiteralText("共 2 个条目 · 点击右侧按钮操作"));
        BrowserPage page = PageLayout.browser(ctx, spec);
        page.searchField().setText("HiOre");
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildDialog(ComponentContext ctx) {
        OreLayoutGroup body = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        body.addChild(new OreLabel(ctx,
                new LiteralText("此操作将更新当前工作区的主题与动效预设。您可以随时在设置页切换回 Ore 经典风格。"),
                TypeRole.BODY, LabelOverflow.WRAP, SizeToken.MODAL_W_MD.value() - Space.LG.value()));
        OreTextField confirmInput = new OreTextField(ctx, InputValidation.TEXT, 32);
        confirmInput.setText("确认名称");
        body.addChild(confirmInput);
        DialogSpec spec = DialogSpec.of("确认应用配置", DialogSize.STANDARD, body, List.of(
                new OreButton(ctx, ButtonVariant.SECONDARY, ControlSize.MD, new LiteralText("取消"), () -> { }),
                new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.MD, new LiteralText("确认"), () -> { })));
        DialogPage page = PageLayout.dialog(ctx, spec);
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildAux(ComponentContext ctx) {
        OreSurface root = new OreSurface(ctx, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.MD.value())
                .padding(new Insets(Space.LG.value(), Space.LG.value(), Space.LG.value(), Space.LG.value()))
                .flexGrow(1f);
        root.addChild(new OreLabel(ctx, new LiteralText("辅助控件主题核验"), TypeRole.TITLE,
                LabelOverflow.ELLIPSIS, SizeToken.SCENE_WIDE.value()));

        OreProgressBar cont = new OreProgressBar(ctx, ProgressStyle.CONTINUOUS);
        cont.setValue(0.65f);
        OreProgressBar seg = new OreProgressBar(ctx, ProgressStyle.SEGMENTED);
        seg.setValue(0.45f);
        seg.setText(new LiteralText("45%"));
        root.addChild(cont);
        root.addChild(seg);

        OreAccordion acc = new OreAccordion(ctx, AccordionMode.SINGLE);
        OreLayoutGroup accBody1 = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).padding(Space.SM);
        accBody1.addChild(new OreLabel(ctx, new LiteralText("展开后的内容区域应无双层边框与斜边残留"),
                TypeRole.BODY, LabelOverflow.WRAP, SizeToken.SCENE_WIDE.value() - Space.LG.value()));
        OreLayoutGroup accBody2 = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).padding(Space.SM);
        accBody2.addChild(new OreLabel(ctx, new LiteralText("第二个折叠节内容"),
                TypeRole.BODY, LabelOverflow.ELLIPSIS, SizeToken.SCENE_WIDE.value() - Space.LG.value()));
        acc.addSection(new LiteralText("折叠面板标题一"), accBody1);
        acc.addSection(new LiteralText("折叠面板标题二"), accBody2);
        acc.setExpanded(0, true);
        root.addChild(acc);

        OreToast toast = new OreToast(ctx, new LiteralText("操作已保存（OreToast 语义色条核验）"), ToastSeverity.SUCCESS);
        toast.show(10f);
        toast.update(1f);
        root.addChild(toast);

        OreTextField field = new OreTextField(ctx, InputValidation.TEXT, 64);
        field.setText("Soft 输入框对比度测试文字 0123456789");
        field.style().width(SizeToken.MODAL_W_MD.value());
        root.addChild(field);

        return root;
    }

    private static OreWidget buildSidebar(ComponentContext ctx) {
        SidebarPage page = PageLayout.sidebarPage(ctx, new SidebarPageSpec(
                new LiteralText("侧栏导航模板"),
                new LiteralText("SidebarPage · 三主题与窄屏滚动核验"),
                List.of(
                        SidebarSection.of("general", "常规设置", () -> demoCardWide(ctx, "常规选项", "左侧选中项自动高亮为 PRIMARY 按钮。")),
                        SidebarSection.of("graphics", "画面渲染", () -> demoCardWide(ctx, "渲染选项", "可随时切换主题而不丢失布局。")),
                        SidebarSection.of("audio", "音效提示", () -> demoCardWide(ctx, "音频选项", "支持超长内容自动滚动。"))),
                List.of(new OreButton(ctx, ButtonVariant.SECONDARY, ControlSize.MD, new LiteralText("返回"), () -> { })),
                null));
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildCollection(ComponentContext ctx) {
        CollectionPage page = PageLayout.collection(ctx, new CollectionSpec(
                new LiteralText("卡片集合模板"),
                new LiteralText("CollectionPage · 三列等宽卡片网格"),
                3,
                List.of(
                        demoCard(ctx, "红石工程", "自动化农场与分拣装置"),
                        demoCard(ctx, "炼金合成", "流体储罐与药水酿造"),
                        demoCard(ctx, "装备附魔", "自定义属性预览面板"),
                        demoCard(ctx, "世界探索", "超长描述自动换行并保持卡片高度协调")),
                List.of(),
                new LiteralText("共 4 项 · 支持 1-4 列"),
                null));
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildMasterDetail(ComponentContext ctx) {
        MasterDetailPage page = PageLayout.masterDetail(ctx, MasterDetailSpec.of("主从详情模板", List.of(
                MasterDetailItem.of("c1", "第一章 · 入门", "了解 HiOre 2.0 基础概念",
                        () -> demoCard(ctx, "快速上手", "使用 Java API 或 Vue 3 SFC 均可构建原生界面。")),
                MasterDetailItem.of("c2", "第二章 · 主题", "Ore / Modern / Soft",
                        () -> demoCard(ctx, "设计系统", "零硬编码颜色与尺寸，全部基于 Token。")))));
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildWizard(ComponentContext ctx) {
        WizardPage page = PageLayout.wizard(ctx, WizardSpec.of("创建项目向导", List.of(
                WizardStep.of("步骤一 · 基础信息", "填写项目名称与目标平台", () -> {
                    OreTextField name = new OreTextField(ctx, InputValidation.TEXT, 32);
                    name.setText("示例模组");
                    name.style().width(SizeToken.MODAL_W_SM.value());
                    return name;
                }),
                WizardStep.of("步骤二 · 确认提交", "检查参数并完成创建", () -> demoCard(ctx, "就绪", "点击完成即可生成。"))),
                () -> { }, () -> { }));
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildDashboard(ComponentContext ctx) {
        DashboardPage page = PageLayout.dashboard(ctx, new DashboardSpec(
                new LiteralText("运行状态仪表盘"),
                new LiteralText("DashboardPage · KPI 指标卡与分区"),
                List.of(
                        MetricCard.of("TPS", "20.0", "稳定", BadgeSeverity.SUCCESS),
                        MetricCard.of("内存", "42%", "正常", BadgeSeverity.INFO),
                        MetricCard.of("区块", "1,284", "已加载")),
                List.of(Section.of("近期事件", demoCard(ctx, "系统就绪", "所有模块运行正常，无异常告警。"))),
                List.of(),
                new LiteralText("已连接本地客户端"),
                null));
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildInventory(ComponentContext ctx) {
        OreLayoutGroup machine = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.SM);
        machine.style().alignItems(LayoutStyle.Align.CENTER);
        OreFluidSlot tank = new OreFluidSlot(ctx);
        tank.setLevel(0.7f);
        OreProgressBar arrow = new OreProgressBar(ctx, ProgressStyle.CONTINUOUS);
        arrow.setValue(0.6f);
        arrow.style().width(SizeToken.TAB_WIDTH_SM.value());
        machine.addChild(tank);
        machine.addChild(arrow);
        InventoryPage page = PageLayout.inventory(ctx, new InventorySpec(
                new LiteralText("机器容器模板"),
                new LiteralText("InventoryPage · 机器槽位与背包网格"),
                machine,
                5, Collections.nCopies(5, null),
                9, Collections.nCopies(27, null),
                List.of(),
                new LiteralText("槽位使用离线空句柄预览")));
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildModelEditor(ComponentContext ctx) {
        ModelEditorPage page = PageLayout.modelEditor(ctx, ModelEditorSpec.of(
                "3D 模型编辑器", null, List.of(
                        new OreLabel(ctx, new LiteralText("显示阴影"), TypeRole.LABEL, LabelOverflow.ELLIPSIS,
                                SizeToken.MODAL_W_SM.value() - Space.LG.value()),
                        new OreToggle(ctx),
                        new OreLabel(ctx, new LiteralText("缩放倍率"), TypeRole.LABEL, LabelOverflow.ELLIPSIS,
                                SizeToken.MODAL_W_SM.value() - Space.LG.value()),
                        new OreSlider(ctx, SliderMode.CONTINUOUS))));
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreWidget buildHud(ComponentContext ctx) {
        HudLayout hud = PageLayout.hud(ctx, HudSpec.of(List.of(
                HudEntry.of(HudAnchor.TOP_LEFT, demoCard(ctx, "左上 HUD", "FPS 120 · Ping 12ms")),
                HudEntry.of(HudAnchor.TOP_RIGHT, demoCard(ctx, "右上 HUD", "主世界 · 12:30")),
                HudEntry.of(HudAnchor.BOTTOM_CENTER, demoCard(ctx, "底部中心", "生命 20 / 20 · 饱食 20 / 20")))));
        hud.root().style().flexGrow(1f);
        return hud.root();
    }

    private static OreWidget buildDocument(ComponentContext ctx) {
        DocumentPage page = PageLayout.document(ctx, DocumentSpec.of("帮助文档模板", List.of(
                DocSection.of("intro", "快速开始", List.of(
                        "HiOre 2.0 提供 Java SceneBuilder 与构建期 AOT Vue 3 SFC 双入口，底层共用一套布局与渲染引擎。")),
                DocSection.of("theme", "主题切换", List.of(
                        "内置 Ore、Modern 与 Soft 三套主题，支持运行中零状态丢失热切换与自动对比度保障。")))));
        page.root().style().flexGrow(1f);
        return page.root();
    }

    private static OreSurface demoCard(ComponentContext ctx, String title, String body) {
        return demoCard(ctx, title, body, SizeToken.TAB_WIDTH_MD.value());
    }

    private static OreSurface demoCardWide(ComponentContext ctx, String title, String body) {
        return demoCard(ctx, title, body, SizeToken.MODAL_W_MD.value());
    }

    private static OreSurface demoCard(ComponentContext ctx, String title, String body, int maxLabelWidth) {
        OreSurface card = new OreSurface(ctx, SurfaceVariant.CARD);
        card.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XXS.value())
                .padding(new Insets(Space.SM.value(), Space.MD.value(), Space.SM.value(), Space.MD.value()));
        card.addChild(new OreLabel(ctx, new LiteralText(title), TypeRole.HEADING, LabelOverflow.ELLIPSIS,
                maxLabelWidth));
        card.addChild(new OreLabel(ctx, new LiteralText(body), TypeRole.BODY, LabelOverflow.WRAP,
                maxLabelWidth));
        return card;
    }

    public void tickPreview(Minecraft client) {
        if (shotInFlight || host == null) {
            return;
        }
        waitTicks++;
        if (waitTicks < 6) {
            return;
        }
        shotInFlight = true;
        String name = prefix + "-" + ACTIVE_SLIDES[slideIndex];
        Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1, msg -> {
            System.out.println("[Templates] shot=" + name);
            client.execute(() -> {
                slideIndex++;
                if (slideIndex >= ACTIVE_SLIDES.length) {
                    System.out.println("[Templates] completed " + ACTIVE_SLIDES.length + " shots");
                    client.stop();
                } else {
                    mountSlide(slideIndex);
                    shotInFlight = false;
                }
            });
        });
    }

    @Override
    public void removed() {
        try {
            if (host != null) {
                host.unmount();
                host = null;
            }
        } finally {
            super.removed();
        }
    }
}
