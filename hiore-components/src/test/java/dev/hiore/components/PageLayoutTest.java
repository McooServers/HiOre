package dev.hiore.components;

import dev.hiore.components.layout.BrowserPage;
import dev.hiore.components.layout.BrowserSpec;
import dev.hiore.components.layout.ColumnSpec;
import dev.hiore.components.layout.DialogPage;
import dev.hiore.components.layout.DialogSize;
import dev.hiore.components.layout.DialogSpec;
import dev.hiore.components.layout.NavItem;
import dev.hiore.components.layout.NavSpec;
import dev.hiore.components.layout.PageLayout;
import dev.hiore.components.layout.Section;
import dev.hiore.components.layout.SettingsGroup;
import dev.hiore.components.layout.SettingsPage;
import dev.hiore.components.layout.SettingsRow;
import dev.hiore.components.layout.SettingsSpec;
import dev.hiore.components.layout.SidebarItem;
import dev.hiore.components.layout.SidebarSpec;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageLayoutTest {
    @Test
    void topNavBuildsBarAboveContent() {
        ComponentContext context = TestFixtures.context();
        OreWidget content = label(context, "content");
        OreWidget root = PageLayout.topNav(context,
                NavSpec.of("Brand", List.of(NavItem.of("Home", () -> {
                }))), content);

        assertInstanceOf(OreSurface.class, root);
        assertEquals(2, root.children().size());
        OreWidget bar = root.children().get(0);
        assertEquals(2, bar.children().size());
        assertTrue(bar.style().height() > 0f);
    }

    @Test
    void sidebarUsesTokenWidthAndFlexibleContent() {
        ComponentContext context = TestFixtures.context();
        OreWidget root = PageLayout.sidebar(context,
                SidebarSpec.of("Menu", List.of(SidebarItem.of("A", () -> {
                }))), label(context, "main"));

        assertEquals(2, root.children().size());
        OreWidget side = root.children().get(0);
        assertEquals(SizeToken.TAB_STRIP_WIDTH.value(), side.style().width(), 0.01f);
        assertEquals(1f, root.children().get(1).style().flexGrow(), 0.01f);
    }

    @Test
    void singlePageStacksSectionsInsideScrollPane() {
        ComponentContext context = TestFixtures.context();
        OreWidget root = PageLayout.singlePage(context, List.of(
                Section.of("One", label(context, "a")),
                Section.of("Two", label(context, "b")),
                Section.of("Three", label(context, "c")),
                Section.of("Four", label(context, "d")),
                Section.of("Five", label(context, "e")),
                Section.of("Six", label(context, "f")),
                Section.of("Seven", label(context, "g")),
                Section.of("Eight", label(context, "h"))));

        OreScrollPane pane = assertInstanceOf(OreScrollPane.class, root);
        assertEquals(16, pane.content().children().size());
        ComponentTree tree = new ComponentTree(root);
        tree.layout(new Rect2f(0f, 0f, 320f, 120f));
        tree.layout(new Rect2f(0f, 0f, 320f, 120f));
        assertTrue(pane.content().bounds().height() > 120f,
                "contentHeight=" + pane.content().bounds().height());
        assertTrue(pane.keyPressed(KeyCodes.PAGE_DOWN, 0));
        assertTrue(pane.scrollY() > 0f);
    }

    @Test
    void columnsHonourFixedWidthAndWeights() {
        ComponentContext context = TestFixtures.context();
        OreWidget root = PageLayout.columns(context, List.of(
                ColumnSpec.fixed(label(context, "fixed"), SizeToken.TAB_WIDTH_SM),
                ColumnSpec.flex(label(context, "one"), 1),
                ColumnSpec.flex(label(context, "two"), 2)));
        ComponentTree tree = new ComponentTree(root);
        tree.layout(new Rect2f(0f, 0f, 420f, 100f));

        OreWidget fixed = root.children().get(0);
        OreWidget one = root.children().get(1);
        OreWidget two = root.children().get(2);
        assertEquals(SizeToken.TAB_WIDTH_SM.value(), fixed.bounds().width(), 0.5f);
        assertTrue(two.bounds().width() > one.bounds().width());
    }

    @Test
    void tabViewContentVariantAndPaddingAreConfigurable() {
        ComponentContext context = TestFixtures.context();
        OreTabView view = new OreTabView(context, OreTabs.TabPlacement.TOP)
                .setContentVariant(SurfaceVariant.PANEL)
                .setContentPadding(Space.MD);

        assertEquals(Space.MD.value(), view.content().style().padding().top(), 0.01f);
        assertEquals(Space.MD.value(), view.content().style().padding().left(), 0.01f);
    }

    @Test
    void officialTemplatesSupportMinimalLongEmptyNarrowAndThreeThemes() {
        ComponentContext ctx = TestFixtures.context();
        List<Rect2f> viewports = List.of(new Rect2f(0f, 0f, 320f, 240f), new Rect2f(0f, 0f, 720f, 450f));
        List<dev.hiore.theme.OreTheme> themes = List.of(OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT);

        // SettingsPage: minimal + long Chinese + empty
        OreToggle toggle = new OreToggle(ctx);
        OreSlider slider = new OreSlider(ctx, SliderMode.DISCRETE_TICKS);
        OreButton saveBtn = new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.MD, TestFixtures.text("保存"), () -> { });
        SettingsPage settings = PageLayout.settings(ctx, new SettingsSpec(
                TestFixtures.text("系统设置"),
                TestFixtures.text("配置渲染、音频与辅助功能，所有修改实时生效"),
                List.of(SettingsGroup.of("基础设置", "超长中文说明用于验证窄屏下的换行与截断行为，不应挤压右侧控件为零宽",
                        List.of(
                                SettingsRow.of("启用圆角外观", "在柔和主题下启用弹簧动效", toggle),
                                SettingsRow.of("主音量", "调节整体音效输出强度", slider)))),
                List.of(),
                List.of(saveBtn),
                TestFixtures.text("暂无设置项")));
        SettingsPage emptySettings = PageLayout.settings(ctx, SettingsSpec.of("空设置", List.of()));

        // BrowserPage: items + empty toggle
        BrowserPage browser = PageLayout.browser(ctx, new BrowserSpec(
                TestFixtures.text("资源包浏览器"),
                TestFixtures.text("按类别筛选并实时搜索"),
                List.of(TestFixtures.text("全部"), TestFixtures.text("已启用")),
                List.of(label(ctx, "材质包 Alpha"), label(ctx, "超长名称材质包测试-0123456789ABCDEF")),
                List.of(new OreButton(ctx, ButtonVariant.SECONDARY, ControlSize.MD, TestFixtures.text("返回"), () -> { })),
                TestFixtures.text("没有匹配的条目"),
                TestFixtures.text("共 2 项")));
        BrowserPage emptyBrowser = PageLayout.browser(ctx, BrowserSpec.of("空目录",
                List.of(TestFixtures.text("全部")), List.of()));

        // DialogPage: compact + empty
        DialogPage dialog = PageLayout.dialog(ctx, DialogSpec.of("确认应用",
                DialogSize.STANDARD, label(ctx, "确定将更改应用到当前配置文件吗？"),
                List.of(new OreButton(ctx, ButtonVariant.SECONDARY, ControlSize.MD, TestFixtures.text("取消"), () -> { }),
                        new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.MD, TestFixtures.text("确认"), () -> { }))));
        DialogPage emptyDialog = PageLayout.dialog(ctx, DialogSpec.of("提示", DialogSize.COMPACT, null, List.of()));

        List<OreWidget> roots = List.of(settings.root(), emptySettings.root(),
                browser.root(), emptyBrowser.root(), dialog.root(), emptyDialog.root());
        for (dev.hiore.theme.OreTheme theme : themes) {
            ctx.setTheme(theme);
            for (Rect2f vp : viewports) {
                for (OreWidget root : roots) {
                    ComponentTree tree = new ComponentTree(root);
                    tree.layout(vp);
                    tree.update(0.016f);
                    tree.layout(vp);
                    assertTrue(root.bounds().width() > 0f && root.bounds().height() > 0f);
                    assertTrue(tree.failures().isEmpty());
                }
            }
        }
        assertTrue(toggle.bounds().width() > 0f && slider.bounds().width() > 0f);
        assertTrue(saveBtn.bounds().width() >= SizeToken.MODAL_OK_W.value(),
                "footer button collapsed: " + saveBtn.bounds().width());
        // Verify dynamic empty-state toggle on BrowserPage
        browser.setItems(List.of());
        browser.setStatus(TestFixtures.text("0 项"));
        assertEquals(List.of("0 项"), browser.statusLabel().lines());
        // Verify DialogPage token widths
        assertEquals(SizeToken.MODAL_W_MD.value(), dialog.dialogCard().style().width(), 0.01f);
        assertEquals(SizeToken.MODAL_W_SM.value(), emptyDialog.dialogCard().style().width(), 0.01f);

        // Steady-state layout budget check (< 0.2ms per frame, AGENTS.md rule 8)
        Rect2f budgetViewport = new Rect2f(0f, 0f, 720f, 450f);
        for (OreWidget root : List.of(settings.root(), browser.root(), dialog.root())) {
            ComponentTree tree = new ComponentTree(root);
            tree.layout(budgetViewport);
            for (int i = 0; i < 100; i++) {
                tree.layout(budgetViewport);
            }
            long start = System.nanoTime();
            for (int i = 0; i < 500; i++) {
                tree.layout(budgetViewport);
            }
            double avgMs = (System.nanoTime() - start) / 1e6 / 500.0;
            System.out.printf(java.util.Locale.ROOT, "template.steadyAvgMs=%.5f%n", avgMs);
            assertTrue(avgMs < 0.2, "Template steady layout exceeded 0.2ms budget: " + avgMs);
        }
    }

    @Test
    void batchOneTemplatesSupportMinimalLongEmptyNarrowThreeThemesAndNavigation() {
        ComponentContext ctx = TestFixtures.context();
        List<Rect2f> viewports = List.of(new Rect2f(0f, 0f, 320f, 240f), new Rect2f(0f, 0f, 720f, 450f));
        List<dev.hiore.theme.OreTheme> themes = List.of(OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT);

        dev.hiore.components.layout.SidebarPage sidebar = PageLayout.sidebarPage(ctx,
                dev.hiore.components.layout.SidebarPageSpec.of("侧栏设置", List.of(
                        dev.hiore.components.layout.SidebarSection.of("general", "常规选项", () -> label(ctx, "常规内容")),
                        dev.hiore.components.layout.SidebarSection.of("advanced", "超长高级选项测试文本截断",
                                () -> label(ctx, "高级内容")))));
        dev.hiore.components.layout.SidebarPage emptySidebar = PageLayout.sidebarPage(ctx,
                dev.hiore.components.layout.SidebarPageSpec.of("空侧栏", List.of()));

        dev.hiore.components.layout.CollectionPage collection = PageLayout.collection(ctx,
                new dev.hiore.components.layout.CollectionSpec(
                        TestFixtures.text("图鉴集合"),
                        TestFixtures.text("双列卡片集合模板"),
                        3,
                        List.of(label(ctx, "卡片一"), label(ctx, "卡片二"), label(ctx, "卡片三"), label(ctx, "超长卡片四名称")),
                        List.of(),
                        TestFixtures.text("共 4 项"),
                        null));
        dev.hiore.components.layout.CollectionPage emptyCollection = PageLayout.collection(ctx,
                dev.hiore.components.layout.CollectionSpec.of("空图鉴", List.of()));

        dev.hiore.components.layout.MasterDetailPage masterDetail = PageLayout.masterDetail(ctx,
                dev.hiore.components.layout.MasterDetailSpec.of("任务指南", List.of(
                        dev.hiore.components.layout.MasterDetailItem.of("m1", "第一章", "入门简介", () -> label(ctx, "第一章正文")),
                        dev.hiore.components.layout.MasterDetailItem.of("m2", "第二章超长标题", "进阶内容", () -> label(ctx, "第二章正文")))));
        dev.hiore.components.layout.MasterDetailPage emptyMaster = PageLayout.masterDetail(ctx,
                dev.hiore.components.layout.MasterDetailSpec.of("空指南", List.of()));

        boolean[] finished = { false };
        boolean[] cancelled = { false };
        dev.hiore.components.layout.WizardPage wizard = PageLayout.wizard(ctx,
                dev.hiore.components.layout.WizardSpec.of("创建向导", List.of(
                        dev.hiore.components.layout.WizardStep.of("基础信息", "填写名称与说明", () -> label(ctx, "步骤一")),
                        dev.hiore.components.layout.WizardStep.of("确认提交", "检查并完成创建", () -> label(ctx, "步骤二"))),
                        () -> finished[0] = true,
                        () -> cancelled[0] = true));
        dev.hiore.components.layout.WizardPage emptyWizard = PageLayout.wizard(ctx,
                dev.hiore.components.layout.WizardSpec.of("空向导", List.of(), () -> { }, () -> { }));

        List<OreWidget> roots = List.of(
                sidebar.root(), emptySidebar.root(),
                collection.root(), emptyCollection.root(),
                masterDetail.root(), emptyMaster.root(),
                wizard.root(), emptyWizard.root());

        for (dev.hiore.theme.OreTheme theme : themes) {
            ctx.setTheme(theme);
            for (Rect2f vp : viewports) {
                for (OreWidget root : roots) {
                    ComponentTree tree = new ComponentTree(root);
                    tree.layout(vp);
                    tree.update(0.016f);
                    tree.layout(vp);
                    assertTrue(root.bounds().width() > 0f && root.bounds().height() > 0f);
                    assertScrollPanesPositive(root);
                    assertTrue(tree.failures().isEmpty());
                }
            }
        }

        // Interactive navigation checks
        assertEquals(0, sidebar.selectedIndex());
        sidebar.select(1);
        assertEquals(1, sidebar.selectedIndex());
        assertEquals(-1, emptySidebar.selectedIndex());

        assertEquals(3, collection.columns());
        collection.setItems(List.of());
        collection.setStatus(TestFixtures.text("0 项"));

        assertEquals(0, masterDetail.selectedIndex());
        masterDetail.select(1);
        assertEquals(1, masterDetail.selectedIndex());
        assertEquals(-1, emptyMaster.selectedIndex());

        assertEquals(0, wizard.stepIndex());
        assertEquals(2, wizard.stepCount());
        wizard.back();
        assertEquals(0, wizard.stepIndex());
        wizard.next();
        assertEquals(1, wizard.stepIndex());
        wizard.next();
        assertTrue(finished[0]);
        assertEquals(-1, emptyWizard.stepIndex());

        // Steady-state layout budget (< 0.2ms)
        Rect2f budgetViewport = new Rect2f(0f, 0f, 720f, 450f);
        for (OreWidget root : List.of(sidebar.root(), collection.root(), masterDetail.root(), wizard.root())) {
            ComponentTree tree = new ComponentTree(root);
            tree.layout(budgetViewport);
            for (int i = 0; i < 100; i++) {
                tree.layout(budgetViewport);
            }
            long start = System.nanoTime();
            for (int i = 0; i < 500; i++) {
                tree.layout(budgetViewport);
            }
            double avgMs = (System.nanoTime() - start) / 1e6 / 500.0;
            System.out.printf(java.util.Locale.ROOT, "b3b.steadyAvgMs=%.5f%n", avgMs);
            assertTrue(avgMs < 0.2, "B3-b template steady layout exceeded 0.2ms budget: " + avgMs);
        }
    }

    @Test
    void batchTwoTemplatesSupportMinimalLongEmptyNarrowThreeThemesAndBudget() {
        ComponentContext ctx = TestFixtures.context();
        List<Rect2f> viewports = List.of(new Rect2f(0f, 0f, 320f, 240f), new Rect2f(0f, 0f, 720f, 450f));
        List<dev.hiore.theme.OreTheme> themes = List.of(OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT);

        dev.hiore.components.layout.DashboardPage dashboard = PageLayout.dashboard(ctx,
                new dev.hiore.components.layout.DashboardSpec(
                        TestFixtures.text("运行仪表盘"),
                        TestFixtures.text("实时状态总览"),
                        List.of(
                                dev.hiore.components.layout.MetricCard.of("TPS", "20.0", "稳定", BadgeSeverity.SUCCESS),
                                dev.hiore.components.layout.MetricCard.of("能量", "84%", "剩余充足")),
                        List.of(Section.of("事件", label(ctx, "无异常告警"))),
                        List.of(),
                        TestFixtures.text("已连接"),
                        null));
        dev.hiore.components.layout.DashboardPage emptyDashboard = PageLayout.dashboard(ctx,
                dev.hiore.components.layout.DashboardSpec.of("空仪表盘", List.of(), List.of()));

        dev.hiore.components.layout.InventoryPage inventory = PageLayout.inventory(ctx,
                new dev.hiore.components.layout.InventorySpec(
                        TestFixtures.text("机器容器"),
                        TestFixtures.text("熔炉槽位与玩家背包"),
                        new OreFluidSlot(ctx),
                        3, java.util.Collections.nCopies(3, null),
                        9, java.util.Collections.nCopies(27, null),
                        List.of(),
                        TestFixtures.text("拖拽或点击槽位")));

        dev.hiore.components.layout.ModelEditorPage modelEditor = PageLayout.modelEditor(ctx,
                dev.hiore.components.layout.ModelEditorSpec.of("模型编辑", null, List.of(
                        label(ctx, "缩放 1.0"),
                        new OreToggle(ctx))));
        dev.hiore.components.layout.ModelEditorPage emptyModelEditor = PageLayout.modelEditor(ctx,
                dev.hiore.components.layout.ModelEditorSpec.of("空编辑", null, List.of()));

        dev.hiore.components.layout.HudLayout hud = PageLayout.hud(ctx,
                dev.hiore.components.layout.HudSpec.of(List.of(
                        dev.hiore.components.layout.HudEntry.of(
                                dev.hiore.components.layout.HudAnchor.TOP_LEFT, label(ctx, "FPS 120")),
                        dev.hiore.components.layout.HudEntry.of(
                                dev.hiore.components.layout.HudAnchor.TOP_RIGHT, label(ctx, "12:30")),
                        dev.hiore.components.layout.HudEntry.of(
                                dev.hiore.components.layout.HudAnchor.BOTTOM_CENTER, label(ctx, "生命 20/20")))));

        dev.hiore.components.layout.DocumentPage doc = PageLayout.document(ctx,
                dev.hiore.components.layout.DocumentSpec.of("使用手册", List.of(
                        dev.hiore.components.layout.DocSection.of("intro", "快速开始",
                                List.of("第一段说明文字，用于验证自动换行与中文排版基线。")),
                        dev.hiore.components.layout.DocSection.of("advanced", "进阶技巧超长章节标题",
                                List.of("第二段内容较长，用于检查目录跳转与滚动条行为。")))));
        dev.hiore.components.layout.DocumentPage emptyDoc = PageLayout.document(ctx,
                dev.hiore.components.layout.DocumentSpec.of("空手册", List.of()));

        List<OreWidget> roots = List.of(
                dashboard.root(), emptyDashboard.root(),
                inventory.root(),
                modelEditor.root(), emptyModelEditor.root(),
                hud.root(),
                doc.root(), emptyDoc.root());

        for (dev.hiore.theme.OreTheme theme : themes) {
            ctx.setTheme(theme);
            for (Rect2f vp : viewports) {
                for (OreWidget root : roots) {
                    ComponentTree tree = new ComponentTree(root);
                    tree.layout(vp);
                    tree.update(0.016f);
                    tree.layout(vp);
                    assertTrue(root.bounds().width() > 0f && root.bounds().height() > 0f);
                    assertScrollPanesPositive(root);
                    assertTrue(tree.failures().isEmpty());
                }
            }
        }

        // Verify HudLayout uses pure layout node (no opaque PANEL background)
        assertInstanceOf(dev.hiore.components.layout.OreLayoutGroup.class, hud.root());
        // Verify ModelEditorPage preview interactions
        modelEditor.preview().setZoom(1.4f);
        assertEquals(1.4f, modelEditor.preview().zoom(), 0.01f);
        // Verify DocumentPage TOC jump API does not throw
        doc.scrollToSection(1);
        assertEquals(3, inventory.containerGrid().columns());
        assertEquals(9, inventory.playerGrid().columns());

        // Steady-state layout budget (< 0.2ms)
        Rect2f budgetViewport = new Rect2f(0f, 0f, 720f, 450f);
        for (OreWidget root : List.of(dashboard.root(), inventory.root(), modelEditor.root(), hud.root(), doc.root())) {
            ComponentTree tree = new ComponentTree(root);
            tree.layout(budgetViewport);
            for (int i = 0; i < 100; i++) {
                tree.layout(budgetViewport);
            }
            long start = System.nanoTime();
            for (int i = 0; i < 500; i++) {
                tree.layout(budgetViewport);
            }
            double avgMs = (System.nanoTime() - start) / 1e6 / 500.0;
            System.out.printf(java.util.Locale.ROOT, "b3c.steadyAvgMs=%.5f%n", avgMs);
            assertTrue(avgMs < 0.2, "B3-c template steady layout exceeded 0.2ms budget: " + avgMs);
        }
    }

    private static void assertScrollPanesPositive(OreWidget node) {
        if (node instanceof dev.hiore.components.OreScrollPane pane) {
            assertTrue(pane.bounds().width() > 0f && pane.bounds().height() > 0f,
                    "OreScrollPane collapsed to " + pane.bounds().width() + "x" + pane.bounds().height());
        }
        for (OreWidget child : node.children()) {
            assertScrollPanesPositive(child);
        }
    }

    private static OreLabel label(ComponentContext context, String text) {
        return new OreLabel(context, TestFixtures.text(text), TypeRole.BODY, LabelOverflow.CLIP, 100);
    }
}