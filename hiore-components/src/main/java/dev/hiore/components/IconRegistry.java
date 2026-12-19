package dev.hiore.components;

import java.lang.System.Logger.Level;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class IconRegistry {
    private static final System.Logger LOG = System.getLogger("dev.hiore.components.icons");
    private static final Map<IconKey, IconSpec> ICONS = new ConcurrentHashMap<>();
    private static final Map<IconKey, SvgDocument> SVGS = new ConcurrentHashMap<>();
    private static final Set<IconKey> WARNED = ConcurrentHashMap.newKeySet();
    private static final IconSpec PLACEHOLDER = IconSpec.ofStrings(
            "..####..",
            ".##..##.",
            "....##..",
            "...##...",
            "..##....",
            "..##....",
            "........",
            "..##....");

    static {
        registerBuiltIns();
    }

    private IconRegistry() {
    }

    public static synchronized void register(IconKey key, IconSpec spec) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(spec, "spec");
        if (SVGS.containsKey(key)) {
            throw new IllegalArgumentException("SVG already registered: " + key.id());
        }
        IconSpec previous = ICONS.putIfAbsent(key, spec);
        if (previous != null && !previous.equals(spec)) {
            throw new IllegalArgumentException("icon already registered with another bitmap: " + key.id());
        }
    }

    /** Compile local vector SVG at setup time. Invalid input never modifies the registry. */
    public static synchronized void registerSvg(IconKey key, String source) {
        Objects.requireNonNull(key, "key");
        if (ICONS.containsKey(key)) {
            throw new IllegalArgumentException("Bitmap already registered: " + key.id());
        }
        var document = new SvgDocument(Objects.requireNonNull(source, "source"));
        var previous = SVGS.putIfAbsent(key, document);
        if (previous != null && !previous.matches(source)) {
            throw new IllegalArgumentException("icon already registered with another SVG: " + key.id());
        }
    }

    public static SvgDocument getSvg(IconKey key) {
        return key == null ? null : SVGS.get(key);
    }

    public static boolean isRegistered(IconKey key) {
        return key != null && (ICONS.containsKey(key) || SVGS.containsKey(key));
    }

    public static IconSpec get(IconKey key) {
        return key == null ? null : ICONS.get(key);
    }

    public static IconSpec require(IconKey key) {
        IconSpec spec = get(key);
        if (spec != null) {
            return spec;
        }
        if (key != null && WARNED.add(key)) {
            LOG.log(Level.WARNING, "missing icon " + key.id() + "; using placeholder");
        }
        return PLACEHOLDER;
    }

    private static void registerBuiltIns() {
        register(OreIcons.CHECK, IconSpec.of(
                0b00000000, 0b00000001, 0b00000010, 0b00000100,
                0b10001000, 0b01010000, 0b00100000, 0b00000000));
        register(OreIcons.CHEVRON_DOWN, IconSpec.of(
                0b00000000, 0b00000000, 0b10000001, 0b01000010,
                0b00100100, 0b00011000, 0b00000000, 0b00000000));
        register(OreIcons.CLOSE, IconSpec.of(
                0b10000001, 0b01000010, 0b00100100, 0b00011000,
                0b00011000, 0b00100100, 0b01000010, 0b10000001));
        register(OreIcons.SEARCH, IconSpec.of(
                0b01110000, 0b10001000, 0b10001000, 0b10001000,
                0b01111000, 0b00000100, 0b00000010, 0b00000001));
        register(OreIcons.DOT, IconSpec.of(
                0b00000000, 0b00000000, 0b00111100, 0b00111100,
                0b00111100, 0b00111100, 0b00000000, 0b00000000));
        register(OreIcons.PLUS, IconSpec.of(
                0b00011000, 0b00011000, 0b00011000, 0b11111111,
                0b11111111, 0b00011000, 0b00011000, 0b00011000));
        register(OreIcons.MENU, IconSpec.ofStrings(
                "................",
                "................",
                "................",
                "..############..",
                "..############..",
                "................",
                "................",
                "..############..",
                "..############..",
                "................",
                "................",
                "..############..",
                "..############..",
                "................",
                "................",
                "................"));
    }
}