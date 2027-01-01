package dev.hiore.adapter262;

import dev.hiore.theme.AssetKey;
import dev.hiore.theme.OreTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Shared by screen and HUD hosts on the client thread. No texture uploads during extraction. */
final class PanelAtlas {
    private static final List<PanelAtlas> ACTIVE = new ArrayList<>();

    final PanelTable table;
    private final OreTheme theme;
    private final DynamicTexture parameters;
    private final TextureSetup plain;
    private final TextureSetup[] setups;
    private final Identifier[] assets;
    private final Fabric26ResourceProvider resources;
    private int users;

    static PanelAtlas acquire(OreTheme theme) {
        for (int i = 0; i < ACTIVE.size(); i++) {
            PanelAtlas atlas = ACTIVE.get(i);
            if (atlas.theme == theme) {
                atlas.users++;
                return atlas;
            }
        }
        PanelAtlas atlas = new PanelAtlas(theme);
        atlas.users = 1;
        ACTIVE.add(atlas);
        return atlas;
    }

    void release() {
        users--;
    }

    static void tick(Minecraft client) {
        // Do not close texture views in the middle of a frame that references them.
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            PanelAtlas atlas = ACTIVE.get(i);
            if (atlas.users == 0) {
                ACTIVE.remove(i).parameters.close();
            } else {
                atlas.refreshTextures(client);
            }
        }
    }

    static void invalidate() {
        for (PanelAtlas atlas : ACTIVE) {
            atlas.resources.invalidate();
            java.util.Arrays.fill(atlas.setups, null);
        }
    }

    static void closeAll(Minecraft client) {
        for (PanelAtlas atlas : ACTIVE) atlas.parameters.close();
        ACTIVE.clear();
    }

    private PanelAtlas(OreTheme theme) {
        this.theme = theme;
        table = new PanelTable(theme);
        resources = new Fabric26ResourceProvider(theme);
        setups = new TextureSetup[table.rows.length];
        assets = new Identifier[table.rows.length];
        parameters = new DynamicTexture("HiOre panel parameters", PanelTable.WIDTH, table.rows.length, false);
        try {
            var image = parameters.getPixels();
            for (int y = 0; y < table.rows.length; y++) {
                for (int x = 0; x < PanelTable.WIDTH; x++) {
                    image.setPixel(x, y, table.rows[y][x]);
                }
                AssetKey key = table.textures[y];
                if (key != null) assets[y] = Identifier.tryParse(theme.asset(key));
            }
            parameters.upload();
            plain = TextureSetup.doubleTexture(parameters.getTextureView(), parameters.getSampler(),
                    parameters.getTextureView(), parameters.getSampler());
            refreshTextures(Minecraft.getInstance());
        } catch (RuntimeException | Error failure) {
            parameters.close();
            throw failure;
        }
    }

    void refreshTextures(Minecraft client) {
        for (int i = 0; i < assets.length; i++) {
            if (assets[i] == null) continue;
            if (resources.isMissing(table.textures[i])) {
                setups[i] = null;
                continue;
            }
            try {
                var texture = client.getTextureManager().getTexture(assets[i]);
                if (setups[i] == null || setups[i].texure1() != texture.getTextureView()
                        || setups[i].sampler1() != texture.getSampler()) {
                    setups[i] = TextureSetup.doubleTexture(parameters.getTextureView(), parameters.getSampler(),
                            texture.getTextureView(), texture.getSampler());
                }
            } catch (RuntimeException unavailable) {
                // A resource reload can temporarily leave a view unbound. Retain all other layers.
                setups[i] = null;
                Fabric26RenderContext.warnTexture(theme.asset(table.textures[i]));
            }
        }
    }

    TextureSetup setup(int row) {
        return setups[row] == null ? plain : setups[row];
    }

    boolean hasTexture(int row) {
        return setups[row] != null;
    }
}
