package dev.hiore.adapter262;

import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.AssetKey;
import dev.hiore.theme.Border;
import dev.hiore.theme.BorderKey;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.PanelBorder;
import dev.hiore.theme.PanelMaterial;
import dev.hiore.theme.PanelMaterial.Stop;
import dev.hiore.theme.PanelShadow;
import dev.hiore.theme.PanelShadow.Offset;
import dev.hiore.theme.ShadowKey;
import dev.hiore.theme.Space;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PanelTableTest {
    private static final MaterialKey LAKE = new MaterialKey("lake");
    private static final ShadowKey DEPTH = new ShadowKey("depth");

    @Test
    void independentRowsCarryStopsAlphaAndSignedShadowDistances() {
        var theme = OreTokens.DARK.derive()
                .override(ColorRole.GLASS_BASE, 0x80FF8000).override(Border.HAIRLINE, 2)
                .material(LAKE, PanelMaterial.of(
                        new PanelMaterial.Solid(ColorRole.GLASS_BASE, 0.5f),
                        new PanelMaterial.Linear(90, List.of(
                                new Stop(0, ColorRole.GLASS_LIGHT, 1), new Stop(0.375f, ColorRole.GLASS_TINT, 1),
                                new Stop(1, ColorRole.GLASS_TINT, 0))),
                        new PanelMaterial.Texture(AssetKey.PANEL_TEXTURE, 0.75f)))
                .panelBorder(BorderKey.GLASS, new PanelBorder(Border.HAIRLINE, ColorRole.GLASS_BASE, 0.25f))
                .shadows(DEPTH, new PanelShadow(false, Offset.minus(Space.SM), Offset.of(Space.XS),
                        Space.MD, Offset.minus(Space.XXS), ColorRole.GLASS_SHADOW, 1f),
                        new PanelShadow(true, Offset.ZERO, Offset.ZERO, Space.XXL, Offset.ZERO,
                                ColorRole.GLASS_LIGHT, 1f))
                .build();
        PanelTable table = new PanelTable(theme);
        int rows = table.indices(LAKE, BorderKey.GLASS, DEPTH);
        int id = ColorMath.red(rows);
        int[] material = table.rows[id];
        assertEquals(3, material[0]);
        assertEquals(0x40FF8000, material[2]);
        assertEquals(1f, Float.intBitsToFloat(material[4]));
        assertEquals(0f, Float.intBitsToFloat(material[5]), 0.0001f);
        assertEquals(3, material[6]);
        assertEquals(0.375f, Float.intBitsToFloat(material[9]));
        assertEquals(0, ColorMath.alpha(material[12]));
        assertEquals(0.75f, Float.intBitsToFloat(material[14]));
        assertEquals(AssetKey.PANEL_TEXTURE, table.textures[id]);
        int[] border = table.rows[ColorMath.green(rows)];
        assertEquals(2f, Float.intBitsToFloat(border[0]));
        assertEquals(0x20FF8000, border[1]);
        int shadow = ColorMath.blue(rows);
        assertEquals(1, table.rows[shadow][1]); // backmost inset first
        assertEquals(-8f, Float.intBitsToFloat(table.rows[shadow][8]));
        assertEquals(-2f, Float.intBitsToFloat(table.rows[shadow][11]));
        assertEquals(18f, table.outsets[shadow].left());
        assertEquals(2f, table.outsets[shadow].right());
        assertEquals(6f, table.outsets[shadow].top());
        assertEquals(14f, table.outsets[shadow].bottom());
        assertEquals(0, table.indices(LAKE, null, null) & 65535);
    }

    @Test
    void shadowOnlyIntersectionIsVisibleAndSnapshotsRejectChangedGeometryOrOpacity() {
        PanelTable table = new PanelTable(OreTokens.DARK);
        int rows = table.indices(MaterialKey.NONE, BorderKey.GLASS, ShadowKey.FLOATING);
        assertEquals(0, table.rows[ColorMath.red(rows)][0]);
        Rect2f rect = new Rect2f(20, 20, 100, 60);
        var clip = new ScreenRectangle(30, 82, 80, 30);
        var setup = TextureSetup.noTexture();
        var pose = new Matrix3x2f();
        var state = new SdfRectState(null, pose, 20, 20, 120, 80, rows, 16f, 0f, clip,
                table.outsets[ColorMath.blue(rows)], setup);
        assertEquals(new ScreenRectangle(30, 82, 80, 20), state.bounds());
        assertTrue(state.matchesPanel(new Matrix3x2f(), rect, rows, 16f, 0f, clip, setup));
        assertFalse(state.matchesPanel(pose, rect, ColorMath.withAlpha(rows, 128), 16f, 0f, clip, setup));
        assertFalse(state.matchesPanel(pose, rect, rows, 16f, 0f, null, setup));
        assertFalse(state.matchesPanel(new Matrix3x2f().scale(2), rect, rows, 16f, 0f, clip, setup));
    }

    @Test
    void maximumRadialStackFitsAndRetainsLastStop() {
        var stops = new java.util.ArrayList<Stop>();
        for (int i = 0; i < PanelMaterial.MAX_STOPS; i++) {
            stops.add(new Stop(i / (PanelMaterial.MAX_STOPS - 1f), ColorRole.GLASS_LIGHT, 1));
        }
        var radial = new PanelMaterial.Radial(0.8f, 0.2f, 0.7f, 1.1f, 0.5f, 2, stops);
        var material = new PanelMaterial(Collections.nCopies(PanelMaterial.MAX_LAYERS, radial));
        var theme = OreTokens.DARK.derive().material(LAKE, material).build();
        PanelTable table = new PanelTable(theme);
        int[] data = table.rows[ColorMath.red(table.indices(LAKE, null, null))];
        assertEquals(theme.color(ColorRole.GLASS_LIGHT), data[PanelTable.WIDTH - 1]);
        assertEquals(2f, Float.intBitsToFloat(data[7]));
    }
}
