package dev.hiore.adapter262;

import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Insets;
import dev.hiore.theme.AssetKey;
import dev.hiore.theme.BorderKey;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.PanelMaterial;
import dev.hiore.theme.PanelShadow;
import dev.hiore.theme.ShadowKey;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One row per theme token, zero reserved for absent tokens. Each RGBA8 texel holds
 * either an ARGB colour, an integer or the exact bits of one float (see ore_sdf.fsh).
 * Rows are compiled at theme installation, never per panel or per pixel on the CPU.
 */
final class PanelTable {
    private static final int SOLID = 1;
    private static final int LINEAR = 2;
    private static final int RADIAL = 3;
    private static final int TEXTURE = 4;
    // Longest layer is a radial: tag, six parameters, count and position/colour pairs.
    static final int WIDTH = 1 + PanelMaterial.MAX_LAYERS * (8 + 2 * PanelMaterial.MAX_STOPS);

    private final Map<MaterialKey, Integer> materials = new HashMap<>();
    private final Map<BorderKey, Integer> borders = new HashMap<>();
    private final Map<ShadowKey, Integer> shadows = new HashMap<>();
    final int[][] rows;
    final AssetKey[] textures;
    final Insets[] outsets;

    PanelTable(OreTheme theme) {
        int height = 1 + theme.materials().size() + theme.panelBorders().size() + theme.shadowGroups().size();
        rows = new int[height][WIDTH];
        textures = new AssetKey[height];
        outsets = new Insets[height];
        outsets[0] = new Insets();
        int row = 1;
        for (var entry : theme.materials().entrySet()) {
            materials.put(entry.getKey(), row);
            encodeMaterial(theme, row++, entry.getValue());
        }
        for (var entry : theme.panelBorders().entrySet()) {
            borders.put(entry.getKey(), row);
            var stroke = entry.getValue();
            rows[row][0] = bits(Math.max(0, theme.border(stroke.width())));
            rows[row++][1] = color(theme, stroke.color(), stroke.opacity());
        }
        for (var entry : theme.shadowGroups().entrySet()) {
            shadows.put(entry.getKey(), row);
            encodeShadows(theme, row++, entry.getValue());
        }
    }

    /** The vertex RGB channels select three independent rows. Alpha carries host opacity. */
    int indices(MaterialKey material, BorderKey border, ShadowKey shadow) {
        return (index(materials, material) << 16) | (index(borders, border) << 8) | index(shadows, shadow);
    }

    private static <K> int index(Map<K, Integer> map, K key) {
        if (key == null) return 0;
        Integer index = map.get(key);
        if (index == null) throw new IllegalStateException("Missing panel token: " + key);
        return index;
    }

    private void encodeMaterial(OreTheme theme, int row, PanelMaterial material) {
        int[] data = rows[row];
        data[0] = material.layers().size();
        int cursor = 1;
        for (var layer : material.layers()) {
            switch (layer) {
                case PanelMaterial.Solid solid -> {
                    data[cursor++] = SOLID;
                    data[cursor++] = color(theme, solid.color(), solid.opacity());
                }
                case PanelMaterial.Linear linear -> {
                    double angle = Math.toRadians(linear.degrees());
                    data[cursor++] = LINEAR;
                    data[cursor++] = bits((float) Math.sin(angle));
                    data[cursor++] = bits((float) -Math.cos(angle));
                    cursor = stops(theme, data, cursor, linear.stops());
                }
                case PanelMaterial.Radial radial -> {
                    data[cursor++] = RADIAL;
                    data[cursor++] = bits(radial.centerX());
                    data[cursor++] = bits(radial.centerY());
                    data[cursor++] = bits(radial.radiusX());
                    data[cursor++] = bits(radial.radiusY());
                    data[cursor++] = bits(radial.intensity());
                    data[cursor++] = bits(radial.falloff());
                    cursor = stops(theme, data, cursor, radial.stops());
                }
                case PanelMaterial.Texture texture -> {
                    textures[row] = texture.asset();
                    data[cursor++] = TEXTURE;
                    data[cursor++] = bits(texture.opacity());
                }
            }
        }
    }

    private static int stops(OreTheme theme, int[] data, int cursor, List<PanelMaterial.Stop> stops) {
        data[cursor++] = stops.size();
        for (var stop : stops) {
            data[cursor++] = bits(stop.position());
            data[cursor++] = color(theme, stop.color(), stop.opacity());
        }
        return cursor;
    }

    private void encodeShadows(OreTheme theme, int row, List<PanelShadow> group) {
        int[] data = rows[row];
        data[0] = group.size();
        int cursor = 1;
        Insets padding = new Insets();
        for (PanelShadow shadow : group.reversed()) {
            float x = shadow.x().resolve(theme);
            float y = shadow.y().resolve(theme);
            float blur = Math.max(0, theme.space(shadow.blur()));
            float spread = shadow.spread().resolve(theme);
            data[cursor++] = shadow.inset() ? 1 : 0;
            data[cursor++] = bits(x);
            data[cursor++] = bits(y);
            data[cursor++] = bits(blur);
            data[cursor++] = bits(spread);
            data[cursor++] = color(theme, shadow.color(), shadow.opacity());
            if (!shadow.inset()) {
                float extent = spread + Math.max(1f, blur);
                padding.set(Math.max(padding.top(), extent - y), Math.max(padding.right(), extent + x),
                        Math.max(padding.bottom(), extent + y), Math.max(padding.left(), extent - x));
            }
        }
        outsets[row] = padding;
    }

    private static int bits(float value) {
        return Float.floatToRawIntBits(value);
    }

    private static int color(OreTheme theme, ColorRole role, float opacity) {
        int argb = theme.color(role);
        return ColorMath.withAlpha(argb, Math.round(ColorMath.alpha(argb) * opacity));
    }
}
