package dev.hiore.theme;

import dev.hiore.theme.PanelMaterial.Linear;
import dev.hiore.theme.PanelMaterial.Radial;
import dev.hiore.theme.PanelMaterial.Solid;
import dev.hiore.theme.PanelMaterial.Stop;
import dev.hiore.theme.PanelMaterial.Texture;
import dev.hiore.theme.PanelShadow.Offset;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PanelMaterialTest {
    @Test
    void derivedTokensAreImmutableAndIndependent() {
        MaterialKey lake = new MaterialKey("my-mod-lake");
        List<Stop> stops = new ArrayList<>(List.of(new Stop(0f, ColorRole.GLASS_TINT, 1f),
                new Stop(1f, ColorRole.GLASS_LIGHT, 0f)));
        Linear gradient = new Linear(45f, stops);
        stops.clear();
        PanelMaterial material = PanelMaterial.of(gradient);
        OreTheme theme = OreTokens.DARK.derive().material(lake, material)
                .panelBorder(BorderKey.GLASS, new PanelBorder(Border.THICK, ColorRole.GLASS_LIGHT, 0.5f))
                .override(Space.SM, 9).build();
        assertSame(material, theme.derive().build().material(new MaterialKey("my-mod-lake")));
        assertEquals(2, gradient.stops().size());
        assertEquals(Border.HAIRLINE, OreTokens.DARK.panelBorder(BorderKey.GLASS).width());
        assertEquals(Border.THICK, theme.panelBorder(BorderKey.GLASS).width());
        assertEquals(9f, theme.shadows(ShadowKey.FLOATING).getFirst().y().resolve(theme));
        assertEquals(-9f, Offset.minus(Space.SM).resolve(theme));
        assertThrows(IllegalStateException.class, () -> OreTokens.DARK.material(lake));
        assertThrows(UnsupportedOperationException.class, theme.materials()::clear);
        assertThrows(UnsupportedOperationException.class, theme.shadows(ShadowKey.FLOATING)::clear);
    }

    @Test
    void invalidTokensAndDegenerateGradientsAreRejectedBeforeExtraction() {
        Stop first = new Stop(0f, ColorRole.GLASS_LIGHT, 1f);
        Stop last = new Stop(1f, ColorRole.GLASS_LIGHT, 0f);
        assertThrows(IllegalArgumentException.class, () -> new MaterialKey("bad--name"));
        assertThrows(IllegalArgumentException.class, () -> new Solid(ColorRole.GLASS_LIGHT, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> new Linear(0f, List.of(first)));
        assertThrows(IllegalArgumentException.class, () -> new Linear(0f, List.of(last, first)));
        assertThrows(IllegalArgumentException.class, () -> new Linear(0f, List.of(first, first)));
        assertThrows(IllegalArgumentException.class, () -> new Radial(0, 0, 0, 1, 1, 1, List.of(first, last)));
        Texture texture = new Texture(AssetKey.PANEL_NINE_SLICE, 1f);
        assertThrows(IllegalArgumentException.class, () -> PanelMaterial.of(texture, texture));
    }
}
