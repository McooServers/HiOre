package dev.hiore.theme;

import java.util.List;
import java.util.Objects;

/** Immutable layers in bottom-to-top paint order. Geometry is relative to the panel. */
public record PanelMaterial(List<Layer> layers) {
    public static final int MAX_LAYERS = 8;
    public static final int MAX_STOPS = 8;

    public PanelMaterial {
        layers = List.copyOf(layers);
        if (layers.size() > MAX_LAYERS || layers.stream().filter(Texture.class::isInstance).count() > 1) {
            throw new IllegalArgumentException("A panel supports up to eight layers including one texture");
        }
    }

    public static PanelMaterial of(Layer... layers) {
        return new PanelMaterial(List.of(layers));
    }

    public sealed interface Layer permits Solid, Linear, Radial, Texture {
    }

    public record Solid(ColorRole color, float opacity) implements Layer {
        public Solid {
            Objects.requireNonNull(color);
            PanelStyle.checkOpacity(opacity);
        }
    }

    public record Texture(AssetKey asset, float opacity) implements Layer {
        public Texture {
            Objects.requireNonNull(asset);
            PanelStyle.checkOpacity(opacity);
        }
    }

    public record Stop(float position, ColorRole color, float opacity) {
        public Stop {
            Objects.requireNonNull(color);
            if (!(position >= 0f && position <= 1f)) {
                throw new IllegalArgumentException("Expected stop position in [0, 1]");
            }
            PanelStyle.checkOpacity(opacity);
        }
    }

    /** Clockwise CSS angle in degrees, with zero pointing up. */
    public record Linear(float degrees, List<Stop> stops) implements Layer {
        public Linear {
            if (!Float.isFinite(degrees)) throw new IllegalArgumentException("Invalid angle");
            stops = checkedStops(stops);
        }
    }

    /** Centre and semi-axes in fractions of panel width and height. */
    public record Radial(float centerX, float centerY, float radiusX, float radiusY,
                         float intensity, float falloff, List<Stop> stops) implements Layer {
        public Radial {
            if (!Float.isFinite(centerX) || !Float.isFinite(centerY)
                    || !Float.isFinite(radiusX) || radiusX <= 0f
                    || !Float.isFinite(radiusY) || radiusY <= 0f
                    || !Float.isFinite(intensity) || intensity < 0f
                    || !Float.isFinite(falloff) || falloff <= 0f) {
                throw new IllegalArgumentException("Invalid radial gradient geometry, intensity or falloff");
            }
            stops = checkedStops(stops);
        }
    }

    private static List<Stop> checkedStops(List<Stop> stops) {
        List<Stop> copy = List.copyOf(stops);
        if (copy.size() < 2 || copy.size() > MAX_STOPS) {
            throw new IllegalArgumentException("A gradient requires two to eight stops");
        }
        float previous = -1f;
        for (Stop stop : copy) {
            if (stop.position() <= previous) throw new IllegalArgumentException("Stops must be increasing");
            previous = stop.position();
        }
        return copy;
    }
}
