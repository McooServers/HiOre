package dev.hiore.theme;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class OreTheme {
    private final Map<MaterialKey, PanelMaterial> materials;
    private final Map<BorderKey, PanelBorder> panelBorders;
    private final Map<ShadowKey, List<PanelShadow>> shadows;
    private final FormAppearance formAppearance;
    private final boolean reducedMotion;
    private final ToggleAppearance toggleAppearance;
    private final ButtonAppearance buttonAppearance;
    private final EnumMap<ColorRole, Integer> colors;
    private final EnumMap<Space, Integer> spaces;
    private final EnumMap<SizeToken, Integer> sizes;
    private final EnumMap<Radius, Integer> radii;
    private final EnumMap<Border, Integer> borders;
    private final EnumMap<TypeRole, TypeStyle> types;
    private final EnumMap<Motion, Integer> motions;
    private final EnumMap<AssetKey, String> assets;
    private final EnumMap<SoundRole, String> sounds;
    private final EnumMap<ButtonVariant, EnumMap<ControlState, StateStyle>> states;

    private OreTheme(Builder builder) {
        materials = Map.copyOf(builder.materials);
        panelBorders = Map.copyOf(builder.panelBorders);
        shadows = Map.copyOf(builder.shadows);
        if (materials.size() + panelBorders.size() + shadows.size() > 255) {
            throw new IllegalArgumentException("At most 255 panel tokens per theme");
        }
        formAppearance = builder.formAppearance;
        reducedMotion = builder.reducedMotion;
        toggleAppearance = builder.toggleAppearance;
        buttonAppearance = builder.buttonAppearance;
        colors = new EnumMap<>(builder.colors);
        spaces = new EnumMap<>(builder.spaces);
        sizes = new EnumMap<>(builder.sizes);
        radii = new EnumMap<>(builder.radii);
        borders = new EnumMap<>(builder.borders);
        types = new EnumMap<>(builder.types);
        motions = new EnumMap<>(builder.motions);
        assets = new EnumMap<>(builder.assets);
        sounds = new EnumMap<>(builder.sounds);
        states = new EnumMap<>(ButtonVariant.class);
        for (ButtonVariant variant : ButtonVariant.values()) {
            states.put(variant, new EnumMap<>(builder.states.get(variant)));
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public PanelMaterial material(MaterialKey key) {
        return require(materials, key);
    }

    public PanelBorder panelBorder(BorderKey key) {
        return require(panelBorders, key);
    }

    public List<PanelShadow> shadows(ShadowKey key) {
        return require(shadows, key);
    }

    public Map<MaterialKey, PanelMaterial> materials() {
        return materials;
    }

    public Map<BorderKey, PanelBorder> panelBorders() {
        return panelBorders;
    }

    public Map<ShadowKey, List<PanelShadow>> shadowGroups() {
        return shadows;
    }

    public int color(ColorRole role) {
        return require(colors, role);
    }

    public int space(Space space) {
        return require(spaces, space);
    }

    public int size(SizeToken size) {
        return require(sizes, size);
    }

    public int radius(Radius radius) {
        return require(radii, radius);
    }

    public int border(Border border) {
        return require(borders, border);
    }

    public TypeStyle type(TypeRole role) {
        return require(types, role);
    }

    public int motion(Motion motion) {
        return require(motions, motion);
    }

    public String asset(AssetKey key) {
        return require(assets, key);
    }

    public String sound(SoundRole role) {
        return require(sounds, role);
    }

    public FormAppearance formAppearance() {
        return formAppearance;
    }

    public boolean reducedMotion() {
        return reducedMotion;
    }

    public boolean compatibleMetrics(OreTheme other) {
        return spaces.equals(other.spaces) && sizes.equals(other.sizes) && types.equals(other.types)
                && borders.equals(other.borders) && assets.equals(other.assets) && sounds.equals(other.sounds);
    }

    public ToggleAppearance toggleAppearance() {
        return toggleAppearance;
    }

    public ButtonAppearance buttonAppearance() {
        return buttonAppearance;
    }

    public StateStyle state(ButtonVariant variant, ControlState state) {
        EnumMap<ControlState, StateStyle> byState = states.get(variant);
        if (byState == null) {
            throw new IllegalStateException("missing theme variant: " + variant);
        }
        return require(byState, state);
    }

    public Builder derive() {
        return new Builder(this);
    }

    private static <K, V> V require(Map<K, V> map, K key) {
        V value = map.get(key);
        if (value == null) {
            throw new IllegalStateException("missing theme token: " + key);
        }
        return value;
    }

    public static final class Builder {
        private final Map<MaterialKey, PanelMaterial> materials = new HashMap<>();
        private final Map<BorderKey, PanelBorder> panelBorders = new HashMap<>();
        private final Map<ShadowKey, List<PanelShadow>> shadows = new HashMap<>();
        private FormAppearance formAppearance = FormAppearance.ORE;
        private boolean reducedMotion;
        private ToggleAppearance toggleAppearance = ToggleAppearance.ORE;
        private ButtonAppearance buttonAppearance = ButtonAppearance.ORE;
        private final EnumMap<ColorRole, Integer> colors = new EnumMap<>(ColorRole.class);
        private final EnumMap<Space, Integer> spaces = new EnumMap<>(Space.class);
        private final EnumMap<SizeToken, Integer> sizes = new EnumMap<>(SizeToken.class);
        private final EnumMap<Radius, Integer> radii = new EnumMap<>(Radius.class);
        private final EnumMap<Border, Integer> borders = new EnumMap<>(Border.class);
        private final EnumMap<TypeRole, TypeStyle> types = new EnumMap<>(TypeRole.class);
        private final EnumMap<Motion, Integer> motions = new EnumMap<>(Motion.class);
        private final EnumMap<AssetKey, String> assets = new EnumMap<>(AssetKey.class);
        private final EnumMap<SoundRole, String> sounds = new EnumMap<>(SoundRole.class);
        private final EnumMap<ButtonVariant, EnumMap<ControlState, StateStyle>> states =
                new EnumMap<>(ButtonVariant.class);

        private Builder() {
            initStates();
        }

        private Builder(OreTheme source) {
            materials.putAll(source.materials);
            panelBorders.putAll(source.panelBorders);
            shadows.putAll(source.shadows);
            formAppearance = source.formAppearance;
            reducedMotion = source.reducedMotion;
            toggleAppearance = source.toggleAppearance;
            buttonAppearance = source.buttonAppearance;
            colors.putAll(source.colors);
            spaces.putAll(source.spaces);
            sizes.putAll(source.sizes);
            radii.putAll(source.radii);
            borders.putAll(source.borders);
            types.putAll(source.types);
            motions.putAll(source.motions);
            assets.putAll(source.assets);
            sounds.putAll(source.sounds);
            for (ButtonVariant variant : ButtonVariant.values()) {
                states.put(variant, new EnumMap<>(source.states.get(variant)));
            }
        }

        public Builder material(MaterialKey key, PanelMaterial value) {
            materials.put(Objects.requireNonNull(key), Objects.requireNonNull(value));
            return this;
        }

        public Builder panelBorder(BorderKey key, PanelBorder value) {
            panelBorders.put(Objects.requireNonNull(key), Objects.requireNonNull(value));
            return this;
        }

        /** Shadows are listed front to back, as for CSS box-shadow. */
        public Builder shadows(ShadowKey key, PanelShadow... values) {
            if (values.length > PanelShadow.MAX_SHADOWS) {
                throw new IllegalArgumentException("At most four shadows per group");
            }
            shadows.put(Objects.requireNonNull(key), List.of(values));
            return this;
        }

        public Builder override(ColorRole role, int argb) {
            if (role == null) {
                throw new NullPointerException("role");
            }
            colors.put(role, argb);
            return this;
        }

        public Builder override(Space space, int value) {
            if (space == null) {
                throw new NullPointerException("space");
            }
            spaces.put(space, value);
            return this;
        }

        public Builder override(SizeToken size, int value) {
            if (size == null) {
                throw new NullPointerException("size");
            }
            sizes.put(size, value);
            return this;
        }

        public Builder override(Radius radius, int value) {
            if (radius == null) {
                throw new NullPointerException("radius");
            }
            radii.put(radius, value);
            return this;
        }

        public Builder override(Border border, int value) {
            if (border == null) {
                throw new NullPointerException("border");
            }
            borders.put(border, value);
            return this;
        }

        public Builder override(TypeRole role, TypeStyle style) {
            if (role == null || style == null) {
                throw new NullPointerException("type role/style");
            }
            types.put(role, style);
            return this;
        }

        public Builder override(Motion motion, int millis) {
            if (motion == null) {
                throw new NullPointerException("motion");
            }
            motions.put(motion, millis);
            return this;
        }

        public Builder override(AssetKey key, String value) {
            if (key == null || value == null) {
                throw new NullPointerException("asset key/value");
            }
            assets.put(key, value);
            return this;
        }

        public Builder override(SoundRole role, String value) {
            if (role == null || value == null) {
                throw new NullPointerException("sound role/value");
            }
            sounds.put(role, value);
            return this;
        }

        public Builder formAppearance(FormAppearance value) {
            formAppearance = java.util.Objects.requireNonNull(value, "appearance");
            return this;
        }

        public Builder reducedMotion(boolean value) {
            reducedMotion = value;
            return this;
        }

        public Builder toggleAppearance(ToggleAppearance appearance) {
            toggleAppearance = java.util.Objects.requireNonNull(appearance, "appearance");
            return this;
        }

        public Builder buttonAppearance(ButtonAppearance appearance) {
            buttonAppearance = java.util.Objects.requireNonNull(appearance, "appearance");
            return this;
        }

        public Builder overrideState(ButtonVariant variant, ControlState state, StateStyle style) {
            if (variant == null || state == null || style == null) {
                throw new NullPointerException("variant/state/style");
            }
            EnumMap<ControlState, StateStyle> byState = states.get(variant);
            if (byState == null) {
                byState = new EnumMap<>(ControlState.class);
                states.put(variant, byState);
            }
            byState.put(state, style);
            return this;
        }

        public OreTheme build() {
            return new OreTheme(this);
        }

        private void initStates() {
            for (ButtonVariant variant : ButtonVariant.values()) {
                EnumMap<ControlState, StateStyle> byState = new EnumMap<>(ControlState.class);
                for (ControlState state : ControlState.values()) {
                    byState.put(state, StateStyle.ForVariant.of(variant, state));
                }
                states.put(variant, byState);
            }
        }
    }
}
