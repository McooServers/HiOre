package dev.hiore.adapter262;

import com.mojang.blaze3d.platform.Window;
import dev.hiore.components.scene.ToolHubScene;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Zero-tab app-drawer aggregate page for discovered HiOre mods with crisp SVG icons. */
public final class HiOreModHubScreen extends Screen {
    private static final OreTheme[] THEMES = { OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT };
    private static final String[] THEME_NAMES = { "ore", "modern", "soft" };
    private static final float ULTRAWIDE_ASPECT = 2.05f;

    private final Screen parent;
    private HiOreHost host;
    private OreFonts.Snapshot previousFont;
    private ToolHubScene.LayoutMode mountedMode;
    private int themeIndex;
    private boolean dismissOnReturn;

    public HiOreModHubScreen(Screen parent) {
        super(Component.literal("HiOre Mod Hub"));
        this.parent = parent;
        this.themeIndex = initialThemeIndex();
    }

    private static int initialThemeIndex() {
        String prop = System.getProperty("hiore.hubTheme");
        String selected = (prop != null && !prop.isBlank()) ? prop : HiOreModCatalog.hubThemeName();
        return switch (selected.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "modern" -> 1;
            case "soft" -> 2;
            default -> 0;
        };
    }

    private static ToolHubScene.LayoutMode resolveLayoutMode() {
        String prop = System.getProperty("hiore.hubLayout", "").toLowerCase(java.util.Locale.ROOT);
        if ("ultrawide".equals(prop)) {
            return ToolHubScene.LayoutMode.ULTRAWIDE;
        }
        if ("standard".equals(prop)) {
            return ToolHubScene.LayoutMode.STANDARD;
        }
        Window window = Minecraft.getInstance().getWindow();
        float aspect = (float) window.getWidth() / Math.max(1, window.getHeight());
        return aspect >= ULTRAWIDE_ASPECT ? ToolHubScene.LayoutMode.ULTRAWIDE : ToolHubScene.LayoutMode.STANDARD;
    }

    public static void open(Screen parent) {
        Minecraft.getInstance().gui.setScreen(new HiOreModHubScreen(parent));
    }

    @Override
    protected void init() {
        if (dismissOnReturn) {
            dismissOnReturn = false;
            Minecraft.getInstance().gui.setScreen(parent);
            return;
        }
        if (previousFont == null) {
            previousFont = OreFonts.snapshot();
        }
        OreFonts.setBodyFamily(OreFonts.Family.HARMONY);
        ToolHubScene.LayoutMode targetMode = resolveLayoutMode();
        if (host != null && host.isMounted() && mountedMode != targetMode) {
            host.unmount();
            host = null;
        }
        if (host == null || !host.isMounted()) {
            var labels = new ToolHubScene.Labels("模组中心", "搜索模组名称或 ID...",
                    "没有找到匹配的模组");
            OreTheme theme = THEMES[themeIndex];
            host = HiOreHost.mount(this, ToolHubScene.create(() -> HiOreModCatalog.entries().stream()
                    .map(item -> new ToolHubScene.Tool(item.id(), item.displayName(),
                            item.description() == null || item.description().isBlank() ? item.id() : item.description(),
                            item.icon(), resolveTextureIcon(item.iconTextureId()), item.favorite(),
                            item.canOpen() ? () -> launchMod(item.id()) : null,
                            () -> HiOreModCatalog.toggleFavorite(item.id()))).toList(),
                    labels, theme, this::onClose, this::cycleTheme, targetMode), theme);
            mountedMode = targetMode;
        }
    }

    private static String resolveTextureIcon(String textureId) {
        if (textureId == null || textureId.isBlank()) {
            return null;
        }
        Identifier id = Identifier.tryParse(textureId);
        if (id == null) {
            return null;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getResourceManager().getResource(id).isPresent()) {
                return textureId;
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private void launchMod(String modId) {
        dismissOnReturn = true;
        HiOreModCatalog.open(modId);
        if (Minecraft.getInstance().gui.screen() == this) {
            dismissOnReturn = false;
        }
    }

    private void cycleTheme() {
        themeIndex = (themeIndex + 1) % THEMES.length;
        HiOreModCatalog.setHubThemeName(THEME_NAMES[themeIndex]);
        if (host != null && host.isMounted()) {
            host.setTheme(THEMES[themeIndex]);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        if (minecraft != null && minecraft.level == null) {
            extractPanorama(extractor, partialTick);
        }
        extractor.blurBeforeThisStratum();
        extractMenuBackground(extractor);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public void removed() {
        try {
            if (previousFont != null) {
                OreFonts.restore(previousFont);
                previousFont = null;
            }
        } finally {
            super.removed();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
