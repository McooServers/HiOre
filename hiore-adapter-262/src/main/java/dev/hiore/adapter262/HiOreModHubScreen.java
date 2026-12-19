package dev.hiore.adapter262;

import dev.hiore.components.scene.ToolHubScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Aggregate page for discovered HiOre mods. */
public final class HiOreModHubScreen extends Screen {
    private final Screen parent;
    private HiOreHost host;

    public HiOreModHubScreen(Screen parent) {
        super(Component.literal("HiOre Mod Hub"));
        this.parent = parent;
    }

    public static void open(Screen parent) {
        Minecraft.getInstance().gui.setScreen(new HiOreModHubScreen(parent));
    }

    @Override
    protected void init() {
        if (host == null || !host.isMounted()) {
            var labels = new ToolHubScene.Labels("模组中心", "全部模组", "我的收藏", "可打开",
                    "这里还没有模组", "点击星标收藏  ·  绿色标记的卡片可直接打开", "ESC  返回");
            host = HiOreHost.mount(this, ToolHubScene.create(() -> HiOreModCatalog.entries().stream()
                    .map(item -> new ToolHubScene.Tool(item.id(), item.displayName(),
                            item.canOpen() ? "打开界面  >" : "未提供入口", null, item.favorite(),
                            item.canOpen() ? () -> HiOreModCatalog.open(item.id()) : null,
                            () -> HiOreModCatalog.toggleFavorite(item.id()))).toList(), labels, this::onClose));
        }
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
