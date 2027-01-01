package dev.hiore.adapter262;

import dev.hiore.components.IconKey;
import dev.hiore.components.LiteralText;
import dev.hiore.components.platform.IText;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Client-side catalogue for mods that integrate with HiOre through a required ({@code depends}) or
 * optional ({@code recommends}/{@code suggests}) dependency, or by registering a runtime launcher
 * via {@link #registerLauncher(String, Runnable)}. The catalogue is deliberately separate from
 * {@link HiOreScreenRegistry}: discovery controls visibility, while a registered launcher or screen
 * entry controls whether a card can open a page. Unmatched screen entries look up their owning mod
 * via {@code FabricLoader#getModContainer(String)} for fallback metadata.
 */
public final class HiOreModCatalog {
    private static final String HIORE_ID = "hiore";
    private static final Path FAVORITES = Path.of("config", "hiore-favorites.txt");
    private static final Path THEME_FILE = Path.of("config", "hiore-hub-theme.txt");
    private static final ConcurrentHashMap<String, Runnable> LAUNCHERS = new ConcurrentHashMap<>();
    private static final Set<String> FAVORITE_IDS = ConcurrentHashMap.newKeySet();
    private static volatile boolean favoritesLoaded;
    private static volatile String hubTheme;
    private static volatile boolean hubThemeLoaded;
    private static Path testFile;

    private HiOreModCatalog() {
    }

    public record Item(String id, String displayName, IText title, IconKey icon, String iconTextureId,
                       String description, boolean favorite, boolean available, Runnable launcher) {
        public Item(String id, String displayName, IText title, String iconTextureId,
                    String description, boolean favorite, boolean available, Runnable launcher) {
            this(id, displayName, title, null, iconTextureId, description, favorite, available, launcher);
        }

        public Item(String id, String displayName, IText title, String iconTextureId,
                    boolean favorite, boolean available, Runnable launcher) {
            this(id, displayName, title, null, iconTextureId, "", favorite, available, launcher);
        }

        public Item {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("catalog id must be non-blank");
            }
            if (displayName == null || displayName.isBlank()) {
                displayName = id;
            }
            title = title == null ? new LiteralText(displayName) : title;
            description = description == null ? "" : description;
        }

        public boolean canOpen() {
            return available && launcher != null;
        }
    }

    public static void registerLauncher(String modId, Runnable launcher) {
        if (modId == null || modId.isBlank()) {
            throw new IllegalArgumentException("modId must be non-blank");
        }
        if (launcher == null) {
            LAUNCHERS.remove(modId);
        } else {
            LAUNCHERS.put(modId, launcher);
        }
    }

    public static void unregisterLauncher(String modId) {
        if (modId != null) {
            LAUNCHERS.remove(modId);
        }
    }

    public static boolean toggleFavorite(String modId) {
        ensureFavoritesLoaded();
        boolean favorite;
        if (FAVORITE_IDS.remove(modId)) {
            favorite = false;
        } else {
            favorite = FAVORITE_IDS.add(modId);
        }
        saveFavorites();
        return favorite;
    }

    public static boolean isFavorite(String modId) {
        ensureFavoritesLoaded();
        return FAVORITE_IDS.contains(modId);
    }

    public static String hubThemeName() {
        ensureHubThemeLoaded();
        return hubTheme;
    }

    public static void setHubThemeName(String name) {
        String normalized = normalizeThemeName(name);
        synchronized (HiOreModCatalog.class) {
            hubTheme = normalized;
            hubThemeLoaded = true;
        }
        saveHubTheme(normalized);
    }

    public static List<Item> entries() {
        FabricLoader loader = FabricLoader.getInstance();
        return entries(loader.getAllMods(), loader::getModContainer);
    }

    static List<Item> entries(Collection<ModContainer> allMods,
                              Function<String, Optional<ModContainer>> modLookup) {
        ensureFavoritesLoaded();
        List<Item> result = new ArrayList<>();
        var mods = new LinkedHashMap<String, ModContainer>();
        for (ModContainer mod : allMods) {
            try {
                String id = mod.getMetadata().getId();
                if (!HIORE_ID.equals(id) && (integratesWithHiOre(mod) || LAUNCHERS.containsKey(id))) {
                    mods.put(id, mod);
                }
            } catch (RuntimeException failure) {
                org.slf4j.LoggerFactory.getLogger("hiore-adapter").warn("Skipping invalid mod metadata", failure);
            }
        }
        var screens = new LinkedHashMap<String, HiOreScreenRegistry.Entry>();
        for (var entry : HiOreScreenRegistry.entries()) {
            String prefix = idPrefix(entry.id());
            String owner = mods.containsKey(prefix) ? prefix : entry.id();
            var previous = screens.get(owner);
            if (previous == null || (!isAvailable(previous) && isAvailable(entry))) {
                screens.put(owner, entry);
            }
        }
        for (var mod : mods.entrySet()) {
            String id = mod.getKey();
            String name = id;
            String icon = null;
            String description = id;
            try {
                name = safeName(mod.getValue());
                icon = iconId(mod.getValue());
                description = safeDescription(mod.getValue());
            } catch (RuntimeException failure) {
                org.slf4j.LoggerFactory.getLogger("hiore-adapter").warn("Missing card metadata for {}", id, failure);
            }
            HiOreScreenRegistry.Entry merged = screens.remove(id);
            if (icon == null && merged != null) {
                icon = merged.textureIconId();
            }
            result.add(item(id, name, icon, description, merged));
        }
        for (var entry : screens.values()) {
            String name;
            try {
                name = new Fabric26TextSource().resolve(entry.title());
            } catch (RuntimeException failure) {
                name = entry.id();
            }
            String icon = entry.textureIconId();
            String description = entry.id();
            try {
                Optional<ModContainer> container = modLookup.apply(idPrefix(entry.id()));
                if (container != null && container.isPresent()) {
                    ModContainer mod = container.get();
                    description = safeDescription(mod);
                    if (icon == null) {
                        icon = iconId(mod);
                    }
                }
            } catch (RuntimeException failure) {
                org.slf4j.LoggerFactory.getLogger("hiore-adapter")
                        .warn("Missing fallback metadata for {}", entry.id(), failure);
            }
            result.add(item(entry.id(), name, icon, description, entry));
        }
        result.sort(Comparator.comparing(Item::favorite).reversed()
                .thenComparing(Item::displayName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Item::id));
        return List.copyOf(result);
    }

    private static String idPrefix(String id) {
        int separator = id.indexOf(':');
        return separator > 0 ? id.substring(0, separator) : id;
    }

    private static Item item(String id, String name, String icon, String description,
                             HiOreScreenRegistry.Entry entry) {
        Runnable launcher = LAUNCHERS.get(id);
        boolean available = true;
        IconKey iconKey = entry != null ? entry.icon() : null;
        if (launcher == null && entry != null) {
            available = isAvailable(entry);
            launcher = entry.opener();
        }
        return new Item(id, name, null, iconKey, icon, description, FAVORITE_IDS.contains(id), available, launcher);
    }

    public static boolean open(String modId) {
        for (Item item : entries()) {
            if (!item.id().equals(modId) || !item.canOpen()) {
                continue;
            }
            try {
                item.launcher().run();
                HiOreScreenRegistry.recordOpened(modId);
                return true;
            } catch (RuntimeException exception) {
                HiOreScreenRegistry.logLauncherFailure(modId, exception);
                return false;
            }
        }
        return false;
    }

    static void resetForTests(Path file) {
        testFile = file;
        LAUNCHERS.clear();
        FAVORITE_IDS.clear();
        favoritesLoaded = false;
        hubTheme = null;
        hubThemeLoaded = false;
    }

    private static boolean integratesWithHiOre(ModContainer mod) {
        for (ModDependency dependency : mod.getMetadata().getDependencies()) {
            if (HIORE_ID.equals(dependency.getModId())) {
                ModDependency.Kind kind = dependency.getKind();
                if (kind == ModDependency.Kind.DEPENDS
                        || kind == ModDependency.Kind.RECOMMENDS
                        || kind == ModDependency.Kind.SUGGESTS) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String safeName(ModContainer mod) {
        String name = mod.getMetadata().getName();
        return name == null || name.isBlank() ? mod.getMetadata().getId() : name;
    }

    private static String safeDescription(ModContainer mod) {
        String desc = mod.getMetadata().getDescription();
        if (desc == null || desc.isBlank()) {
            return mod.getMetadata().getId();
        }
        return desc.replaceAll("\\s+", " ").trim();
    }

    private static String iconId(ModContainer mod) {
        return mod.getMetadata().getIconPath(0)
                .map(path -> toTextureId(mod.getMetadata().getId(), path))
                .orElse(null);
    }

    static String toTextureId(String modId, String iconPath) {
        if (iconPath == null || iconPath.isBlank()) {
            return null;
        }
        String normalized = iconPath.replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.startsWith("assets/")) {
            String rest = normalized.substring("assets/".length());
            int slash = rest.indexOf('/');
            if (slash > 0 && slash + 1 < rest.length()) {
                return rest.substring(0, slash) + ":" + rest.substring(slash + 1);
            }
        }
        return modId + ":" + normalized;
    }

    private static boolean isAvailable(HiOreScreenRegistry.Entry entry) {
        if (entry.available() == null) {
            return true;
        }
        try {
            return entry.available().getAsBoolean();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static void ensureFavoritesLoaded() {
        if (favoritesLoaded) {
            return;
        }
        synchronized (HiOreModCatalog.class) {
            if (favoritesLoaded) {
                return;
            }
            try {
                Path file = configPath();
                if (Files.exists(file)) {
                    FAVORITE_IDS.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
                }
            } catch (IOException | RuntimeException ignored) {
                FAVORITE_IDS.clear();
            }
            favoritesLoaded = true;
        }
    }

    private static void saveFavorites() {
        try {
            Path file = configPath();
            Files.createDirectories(file.getParent());
            Files.write(file, FAVORITE_IDS.stream().sorted().toList(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // A missing or read-only config must not prevent the catalogue from opening.
        }
    }

    private static Path configPath() {
        if (testFile != null) {
            return testFile;
        }
        try {
            return Minecraft.getInstance().gameDirectory.toPath().resolve(FAVORITES);
        } catch (RuntimeException exception) {
            return FAVORITES;
        }
    }

    private static String normalizeThemeName(String name) {
        if (name == null) {
            return "ore";
        }
        return switch (name.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "soft" -> "soft";
            case "modern" -> "modern";
            default -> "ore";
        };
    }

    private static void ensureHubThemeLoaded() {
        if (hubThemeLoaded) {
            return;
        }
        synchronized (HiOreModCatalog.class) {
            if (hubThemeLoaded) {
                return;
            }
            String value = "ore";
            try {
                Path file = themeConfigPath();
                if (Files.exists(file)) {
                    value = normalizeThemeName(Files.readString(file, StandardCharsets.UTF_8));
                }
            } catch (IOException | RuntimeException ignored) {
                value = "ore";
            }
            hubTheme = value;
            hubThemeLoaded = true;
        }
    }

    private static void saveHubTheme(String value) {
        try {
            Path file = themeConfigPath();
            Files.createDirectories(file.getParent());
            Files.writeString(file, value, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // A missing or read-only config must not prevent switching themes at runtime.
        }
    }

    private static Path themeConfigPath() {
        if (testFile != null) {
            return testFile.resolveSibling("hiore-hub-theme.txt");
        }
        try {
            return Minecraft.getInstance().gameDirectory.toPath().resolve(THEME_FILE);
        } catch (RuntimeException exception) {
            return THEME_FILE;
        }
    }
}
