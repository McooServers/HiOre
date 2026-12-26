package dev.hiore.testmod;

import dev.hiore.adapter262.HiOreHost;
import dev.hiore.api.FitPolicy;
import dev.hiore.components.AccordionMode;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.InputValidation;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreAccordion;
import dev.hiore.components.OreButton;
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
import dev.hiore.components.layout.DialogPage;
import dev.hiore.components.layout.DialogSize;
import dev.hiore.components.layout.DialogSpec;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.layout.PageLayout;
import dev.hiore.components.layout.SettingsGroup;
import dev.hiore.components.layout.SettingsPage;
import dev.hiore.components.layout.SettingsRow;
import dev.hiore.components.layout.SettingsSpec;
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
        SceneModel model = switch (kind) {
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

    public void tickPreview(Minecraft client) {
        if (shotInFlight || host == null) {
            return;
        }
        waitTicks++;
        if (waitTicks < 6) {
            return;
        }
        shotInFlight = true;
        String name = prefix + "-" + SLIDE_NAMES[slideIndex];
        Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1, msg -> {
            System.out.println("[Templates] shot=" + name);
            client.execute(() -> {
                slideIndex++;
                if (slideIndex >= SLIDE_NAMES.length) {
                    System.out.println("[Templates] completed " + SLIDE_NAMES.length + " shots");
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
