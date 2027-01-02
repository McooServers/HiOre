package dev.hiore.adapter262;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.Identifier;

/**
 * Client initialisation for HiOre (E6). Registers a single global key mapping (default {@code H})
 * that opens the aggregate Mod hub in-game or from the title screen. 26.2 identifies key categories
 * by {@link Identifier}; the display name resolves from {@code key.category.hiore.hiore}.
 */
public final class HiOreClientInit implements ClientModInitializer {
    private static final String OPEN_MENU_KEY = "key.hiore.open_menu";
    private boolean inLevel;

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            inLevel = false;
            HiOreHost.clearHudReservations();
        });
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> {
            // Keep registrations established before the first join. Replacing a level ends their lifetime.
            if (inLevel) HiOreHost.clearHudReservations();
            inLevel = true;
        });
        // In Fabric 0.161 addFirst belongs to MISC_OVERLAYS, which is skipped under F1.
        HudElementRegistry.attachElementBefore(VanillaHudElements.SLEEP,
                Identifier.fromNamespaceAndPath("hiore", "hud_visibility"),
                (graphics, delta) -> {
                    if (Minecraft.getInstance().gui.hud.isHidden()) HiOreHost.hideHuds();
                });
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("hiore", "scenes"),
                (graphics, delta) -> HiOreHost.renderHud(graphics, delta.getGameTimeDeltaPartialTick(false)));
        KeyMapping.Category category = new KeyMapping.Category(Identifier.tryParse("hiore:hiore"));
        KeyMapping openMenu = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                OPEN_MENU_KEY, InputConstants.Type.KEYSYM, InputConstants.KEY_H, category));
        boolean[] openKeyDown = new boolean[1];
        net.fabricmc.fabric.api.resource.v1.ResourceLoader.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)
                .registerReloadListener(Identifier.fromNamespaceAndPath("hiore", "prepared_resources"),
                        (net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                                manager -> ResourcePreparation.invalidate(Minecraft.getInstance()));
        ClientTickEvents.END_CLIENT_TICK.register(SvgTextureCache::prepare);
        ClientTickEvents.END_CLIENT_TICK.register(PanelAtlas::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(PanelAtlas::closeAll);
        ClientTickEvents.END_CLIENT_TICK.register(HiOreHdFont::flushUploads);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (openMenu.consumeClick() && Minecraft.getInstance().gui.screen() == null) {
                HiOreModHubScreen.open(null);
            }
            Window window = client.getWindow();
            InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(openMenu);
            boolean pressed = bound.getType() == InputConstants.Type.KEYSYM
                    && bound.getValue() != InputConstants.UNKNOWN.getValue()
                    && InputConstants.isKeyDown(window, bound.getValue());
            if (pressed && !openKeyDown[0] && client.gui.screen() instanceof TitleScreen title
                    && !hasModifierDown(window)) {
                HiOreModHubScreen.open(title);
            }
            openKeyDown[0] = pressed;
        });
    }

    private static boolean hasModifierDown(Window window) {
        return InputConstants.isKeyDown(window, InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(window, InputConstants.KEY_RCONTROL)
                || InputConstants.isKeyDown(window, InputConstants.KEY_LALT)
                || InputConstants.isKeyDown(window, InputConstants.KEY_RALT)
                || InputConstants.isKeyDown(window, InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(window, InputConstants.KEY_RSHIFT);
    }
}
