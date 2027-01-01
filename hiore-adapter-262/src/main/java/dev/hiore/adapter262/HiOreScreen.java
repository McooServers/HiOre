package dev.hiore.adapter262;

import dev.hiore.components.scene.SceneModel;
import dev.hiore.theme.OreTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Objects;

/**
 * Convenience {@link Screen} base class for downstream mods that want HiOre's mounted scene
 * lifecycle together with Minecraft 26.2's native GPU Gaussian blur background.
 * Foreign screens that only call {@link HiOreHost#mount} keep full control over their background.
 */
public class HiOreScreen extends Screen {
    private final Screen parent;
    private final SceneModel scene;
    private final OreTheme theme;
    private HiOreHost host;

    public HiOreScreen(Component title, Screen parent, SceneModel scene) {
        this(title, parent, scene, Objects.requireNonNull(scene, "scene").theme());
    }

    public HiOreScreen(Component title, Screen parent, SceneModel scene, OreTheme theme) {
        super(title == null ? Component.empty() : title);
        this.parent = parent;
        this.scene = Objects.requireNonNull(scene, "scene");
        this.theme = theme == null ? this.scene.theme() : theme;
    }

    public static void open(SceneModel scene) {
        Minecraft client = Minecraft.getInstance();
        client.gui.setScreen(new HiOreScreen(Component.empty(), client.gui.screen(), scene));
    }

    public static void open(Component title, Screen parent, SceneModel scene) {
        Minecraft.getInstance().gui.setScreen(new HiOreScreen(title, parent, scene));
    }

    protected boolean blurBackground() {
        return true;
    }

    protected HiOreHost host() {
        return host;
    }

    @Override
    protected void init() {
        if (host == null || !host.isMounted()) {
            host = HiOreHost.mount(this, scene, theme);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        if (minecraft != null && minecraft.level == null) {
            extractPanorama(extractor, partialTick);
        }
        if (blurBackground() && host != null) {
            host.extractBlur(extractor);
        }
        extractMenuBackground(extractor);
    }

    @Override
    public void onClose() {
        if (host == null || !host.isMounted()) {
            Minecraft.getInstance().gui.setScreen(parent);
            return;
        }
        if (host.scene().tree().overlayManager().closeTop()) return;
        host.setVisible(false, () -> {
            if (minecraft.gui.screen() == this) minecraft.gui.setScreen(parent);
        });
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
