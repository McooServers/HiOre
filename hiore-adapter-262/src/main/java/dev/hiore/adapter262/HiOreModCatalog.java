package dev.hiore.adapter262;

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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side catalogue for every loaded mod that depends on HiOre. The catalogue is deliberately
 * separate from {@link HiOreScreenRegistry}: discovery controls visibility, while a registered
 * launcher controls whether a card can open a page.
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

    public record Item(String id, String displayName, IText title, String iconTextureId,
                       String description, boolean favorite, boolean available, Runnable launcher) {
        public Item(String id, String displayName, IText title, String iconTextureId,
                    boolean favorite, boolean available, Runnable launcher) {
            this(id, displayName, title, iconTextureId, "", favorite, available, launcher);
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
        ensureFavoritesLoaded();
        List<Item> result = new ArrayList<>();
        var mods = new LinkedHashMap<String, ModContainer>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            try {
                String id = mod.getMetadata().getId();
                if (!HIORE_ID.equals(id) && dependsOnHiOre(mod)) {
                    mods.put(id, mod);
                }
            } catch (RuntimeException failure) {
                org.slf4j.LoggerFactory.getLogger("hiore-adapter").warn("Skipping invalid mod metadata", failure);
            }
        }
        var screens = new LinkedHashMap<String, HiOreScreenRegistry.Entry>();
        for (var entry : HiOreScreenRegistry.entries()) {
            int separator = entry.id().indexOf(':');
            String prefix = separator > 0 ? entry.id().substring(0, separator) : entry.id();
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
            result.add(item(id, name, icon, description, screens.remove(id)));
        }
        for (var entry : screens.values()) {
            String name;
            try {
                name = new Fabric26TextSource().resolve(entry.title());
            } catch (RuntimeException failure) {
                name = entry.id();
            }
            result.add(item(entry.id(), name, entry.textureIconId(), entry.id(), entry));
        }
        result.sort(Comparator.comparing(Item::favorite).reversed()
                .thenComparing(Item::displayName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Item::id));
        return List.copyOf(result);
    }

    private static Item item(String id, String name, String icon, String description,
                             HiOreScreenRegistry.Entry entry) {
        Runnable launcher = LAUNCHERS.get(id);
        boolean available = true;
        if (launcher == null && entry != null) {
            available = isAvailable(entry);
            launcher = entry.opener();
        }
        return new Item(id, name, null, icon, description, FAVORITE_IDS.contains(id), available, launcher);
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

    private static boolean dependsOnHiOre(ModContainer mod) {
        for (ModDependency dependency : mod.getMetadata().getDependencies()) {
            if (dependency.getKind() == ModDependency.Kind.DEPENDS
                    && HIORE_ID.equals(dependency.getModId())) {
                return true;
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
        return mod.getMetadata().getIconPath(0).map(path -> mod.getMetadata().getId() + ":" + path)
                .orElse(null);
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
            return "soft";
        }
        return switch (name.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "modern" -> "modern";
            case "ore", "dark" -> "ore";
            default -> "soft";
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
            String value = "soft";
            try {
                Path file = themeConfigPath();
                if (Files.exists(file)) {
                    value = normalizeThemeName(Files.readString(file, StandardCharsets.UTF_8));
                }
            } catch (IOException | RuntimeException ignored) {
                value = "soft";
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
