package dev.hiore.adapter262;

import dev.hiore.components.IconKey;
import dev.hiore.components.LiteralText;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.api.metadata.ModMetadata;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiOreModCatalogTest {
    @org.junit.jupiter.api.io.TempDir
    java.nio.file.Path temp;

    private final List<String> registeredScreenIds = new ArrayList<>();
    private final List<String> registeredLauncherIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        HiOreModCatalog.resetForTests(temp.resolve("favorites.txt"));
        HiOreScreenRegistry.register(new HiOreScreenRegistry.Entry(
                "catalog:beta", new LiteralText("Beta"), null, null, 0, null, () -> { }));
        HiOreScreenRegistry.register(new HiOreScreenRegistry.Entry(
                "catalog:alpha", new LiteralText("Alpha"), null, null, 0, null, () -> { }));
    }

    @AfterEach
    void tearDown() {
        for (String id : registeredScreenIds) {
            HiOreScreenRegistry.unregister(id);
        }
        for (String id : registeredLauncherIds) {
            HiOreModCatalog.unregisterLauncher(id);
        }
        registeredScreenIds.clear();
        registeredLauncherIds.clear();
        HiOreScreenRegistry.unregister("catalog:alpha");
        HiOreScreenRegistry.unregister("catalog:beta");
        HiOreModCatalog.unregisterLauncher("catalog:alpha");
        HiOreModCatalog.resetForTests(null);
    }

    @Test
    void registeredEntriesAreAlphabeticalAndFavoritesComeFirst() {
        List<String> ids = HiOreModCatalog.entries().stream().filter(item -> item.id().startsWith("catalog:"))
                .map(HiOreModCatalog.Item::id).toList();
        assertEquals(List.of("catalog:alpha", "catalog:beta"), ids);

        assertTrue(HiOreModCatalog.toggleFavorite("catalog:beta"));
        HiOreModCatalog.resetForTests(temp.resolve("favorites.txt"));
        ids = HiOreModCatalog.entries().stream().filter(item -> item.id().startsWith("catalog:"))
                .map(HiOreModCatalog.Item::id).toList();
        assertEquals(List.of("catalog:beta", "catalog:alpha"), ids);
        assertFalse(HiOreModCatalog.toggleFavorite("catalog:beta"));
    }

    @Test
    void launcherIsOptionalAndOpeningIsIsolated() {
        List<String> opened = new ArrayList<>();
        HiOreModCatalog.registerLauncher("catalog:alpha", () -> opened.add("alpha"));
        assertFalse(new HiOreModCatalog.Item("catalog:missing", "Missing", null, null,
                false, true, null).canOpen());
        assertTrue(HiOreModCatalog.open("catalog:alpha"));
        assertEquals(List.of("alpha"), opened);
        assertTrue(HiOreModCatalog.open("catalog:beta"));
    }

    @Test
    void launcherFailureDoesNotEscape() {
        AtomicInteger calls = new AtomicInteger();
        HiOreModCatalog.registerLauncher("catalog:alpha", () -> {
            calls.incrementAndGet();
            throw new IllegalStateException("test");
        });
        assertFalse(HiOreModCatalog.open("catalog:alpha"));
        assertEquals(1, calls.get());
    }

    @Test
    void hubThemePersistsAndNormalizesInvalidValues() {
        assertEquals("ore", HiOreModCatalog.hubThemeName());
        HiOreModCatalog.setHubThemeName("modern");
        HiOreModCatalog.resetForTests(temp.resolve("favorites.txt"));
        assertEquals("modern", HiOreModCatalog.hubThemeName());

        HiOreModCatalog.setHubThemeName("soft");
        HiOreModCatalog.resetForTests(temp.resolve("favorites.txt"));
        assertEquals("soft", HiOreModCatalog.hubThemeName());

        HiOreModCatalog.setHubThemeName("unknown-theme");
        HiOreModCatalog.resetForTests(temp.resolve("favorites.txt"));
        assertEquals("ore", HiOreModCatalog.hubThemeName());
    }

    @Test
    void dependsRecommendsAndSuggestsModsAreDiscoveredAndMergeScreens() {
        ModContainer depends = mod("depmod", "Dep Mod", "  Dep\n\tmod   summary  ", "dep.png",
                dependency("hiore", ModDependency.Kind.DEPENDS));
        ModContainer recommends = mod("recmod", "Rec Mod", "Rec\nsummary", "rec.png",
                dependency("hiore", ModDependency.Kind.RECOMMENDS));
        ModContainer suggests = mod("sugmod", "Sug Mod", "Sug\tsummary", "sug.png",
                dependency("hiore", ModDependency.Kind.SUGGESTS));
        registerScreen(new HiOreScreenRegistry.Entry(
                "depmod:main", new LiteralText("Dep Screen"), null, "screen:dep", 0, null, () -> { }));
        registerScreen(new HiOreScreenRegistry.Entry(
                "recmod:main", new LiteralText("Rec Screen"), null, null, 0, null, () -> { }));
        registerScreen(new HiOreScreenRegistry.Entry(
                "sugmod:main", new LiteralText("Sug Screen"), null, null, 0, null, () -> { }));

        Map<String, HiOreModCatalog.Item> items = byId(HiOreModCatalog.entries(
                List.of(depends, recommends, suggests), id -> Optional.empty()));

        assertEquals("Dep Mod", items.get("depmod").displayName());
        assertEquals("depmod:dep.png", items.get("depmod").iconTextureId());
        assertEquals("Dep mod summary", items.get("depmod").description());
        assertTrue(items.get("depmod").canOpen());

        assertEquals("Rec Mod", items.get("recmod").displayName());
        assertEquals("recmod:rec.png", items.get("recmod").iconTextureId());
        assertEquals("Rec summary", items.get("recmod").description());
        assertTrue(items.get("recmod").canOpen());

        assertEquals("Sug Mod", items.get("sugmod").displayName());
        assertEquals("sugmod:sug.png", items.get("sugmod").iconTextureId());
        assertEquals("Sug summary", items.get("sugmod").description());
        assertTrue(items.get("sugmod").canOpen());

        assertFalse(items.containsKey("depmod:main"));
        assertFalse(items.containsKey("recmod:main"));
        assertFalse(items.containsKey("sugmod:main"));
    }

    @Test
    void conflictsBreaksAndHiOreAreNotDiscovered() {
        ModContainer conflicts = mod("conflictmod", "Conflict Mod", "conflict", "c.png",
                dependency("hiore", ModDependency.Kind.CONFLICTS));
        ModContainer breaks = mod("breaksmod", "Breaks Mod", "breaks", "b.png",
                dependency("hiore", ModDependency.Kind.BREAKS));
        ModContainer hiore = mod("hiore", "HiOre", "self", "h.png",
                dependency("hiore", ModDependency.Kind.DEPENDS));

        Set<String> ids = byId(HiOreModCatalog.entries(
                List.of(conflicts, breaks, hiore), id -> Optional.empty())).keySet();

        assertFalse(ids.contains("conflictmod"));
        assertFalse(ids.contains("breaksmod"));
        assertFalse(ids.contains("hiore"));
    }

    @Test
    void runtimeLauncherModIsDiscoveredWithoutHiOreDependency() {
        ModContainer launcherMod = mod("launchermod", "Launcher Mod",
                "  Runtime   registered\nlauncher  ", "launcher.png");
        ModContainer ordinaryMod = mod("ordinarymod", "Ordinary Mod", "ordinary", "ordinary.png");
        List<String> opened = new ArrayList<>();
        registerLauncher("launchermod", () -> opened.add("opened"));

        Map<String, HiOreModCatalog.Item> items = byId(HiOreModCatalog.entries(
                List.of(launcherMod, ordinaryMod), id -> Optional.empty()));
        HiOreModCatalog.Item item = items.get("launchermod");

        assertNotNull(item);
        assertEquals("Launcher Mod", item.displayName());
        assertEquals("launchermod:launcher.png", item.iconTextureId());
        assertEquals("Runtime registered launcher", item.description());
        assertTrue(item.canOpen());
        item.launcher().run();
        assertEquals(List.of("opened"), opened);
        assertFalse(items.containsKey("ordinarymod"));
    }

    @Test
    void screenFallbackUsesModMetadataForDescriptionAndIcon() {
        registerScreen(new HiOreScreenRegistry.Entry(
                "optmod:garage", new LiteralText("Garage"), null, null, 0, null, () -> { }));
        ModContainer optmod = mod("optmod", "Opt Mod", "  Optional   garage\n screen  ", "opt.png");
        List<String> lookups = new ArrayList<>();

        HiOreModCatalog.Item item = byId(HiOreModCatalog.entries(List.of(), id -> {
            lookups.add(id);
            return "optmod".equals(id) ? Optional.of(optmod) : Optional.empty();
        })).get("optmod:garage");

        assertNotNull(item);
        assertEquals("Garage", item.displayName());
        assertEquals("Optional garage screen", item.description());
        assertEquals("optmod:opt.png", item.iconTextureId());
        assertTrue(lookups.contains("optmod"));
        assertFalse(lookups.contains("optmod:garage"));
    }

    @Test
    void screenFallbackPreservesExplicitTextureIcon() {
        registerScreen(new HiOreScreenRegistry.Entry(
                "optmod:garage", new LiteralText("Garage"), null, "custom:garage.png", 0, null, () -> { }));
        ModContainer optmod = mod("optmod", "Opt Mod", "Metadata description", "metadata.png");

        HiOreModCatalog.Item item = byId(HiOreModCatalog.entries(List.of(),
                id -> "optmod".equals(id) ? Optional.of(optmod) : Optional.empty())).get("optmod:garage");

        assertNotNull(item);
        assertEquals("Metadata description", item.description());
        assertEquals("custom:garage.png", item.iconTextureId());
    }

    @Test
    void screenFallbackWithoutContainerUsesEntryId() {
        registerScreen(new HiOreScreenRegistry.Entry(
                "optmod:garage", new LiteralText("Garage"), null, "entry:fallback.png", 0, null, () -> { }));

        HiOreModCatalog.Item item = byId(HiOreModCatalog.entries(List.of(),
                id -> Optional.empty())).get("optmod:garage");

        assertNotNull(item);
        assertEquals("optmod:garage", item.description());
        assertEquals("entry:fallback.png", item.iconTextureId());
    }

    @Test
    void screenFallbackIsolatesLookupAndMetadataFailures() {
        registerScreen(new HiOreScreenRegistry.Entry(
                "lookupfail:page", new LiteralText("Lookup Fail"), null, "entry:icon.png", 0, null, () -> { }));
        registerScreen(new HiOreScreenRegistry.Entry(
                "metadatafail:page", new LiteralText("Metadata Fail"), null, null, 0, null, () -> { }));
        ModContainer broken = brokenContainer(new IllegalStateException("broken metadata"));

        Map<String, HiOreModCatalog.Item> items = byId(HiOreModCatalog.entries(List.of(), id -> {
            if ("lookupfail".equals(id)) {
                throw new IllegalStateException("broken lookup");
            }
            if ("metadatafail".equals(id)) {
                return Optional.of(broken);
            }
            return Optional.empty();
        }));

        HiOreModCatalog.Item lookupFailure = items.get("lookupfail:page");
        assertNotNull(lookupFailure);
        assertEquals("lookupfail:page", lookupFailure.description());
        assertEquals("entry:icon.png", lookupFailure.iconTextureId());

        HiOreModCatalog.Item metadataFailure = items.get("metadatafail:page");
        assertNotNull(metadataFailure);
        assertEquals("metadatafail:page", metadataFailure.description());
        assertNull(metadataFailure.iconTextureId());
    }

    @Test
    void blankDescriptionFallsBackToModId() {
        ModContainer blank = mod("blankmod", "Blank Mod", "  \n\t ", null,
                dependency("hiore", ModDependency.Kind.RECOMMENDS));
        ModContainer nullDescription = mod("nulldescmod", "Null Desc Mod", null, null,
                dependency("hiore", ModDependency.Kind.DEPENDS));

        Map<String, HiOreModCatalog.Item> items = byId(HiOreModCatalog.entries(
                List.of(blank, nullDescription), id -> Optional.empty()));

        assertEquals("blankmod", items.get("blankmod").description());
        assertEquals("nulldescmod", items.get("nulldescmod").description());
    }

    @Test
    void propagatesScreenIconKeyAndNormalizesAssetsTexturePaths() {
        IconKey mergedIcon = IconKey.of("flymetothemcoo:svg/logo");
        IconKey fallbackIcon = IconKey.of("standalone:svg/logo");
        ModContainer recommends = mod("flymetothemcoo", "FlyMeToTheMcoo", "Rocket garage",
                "assets/flymetothemcoo/icon.png",
                dependency("hiore", ModDependency.Kind.RECOMMENDS));
        ModContainer noModIcon = mod("noiconmod", "No Icon Mod", "Summary", null,
                dependency("hiore", ModDependency.Kind.RECOMMENDS));
        registerScreen(new HiOreScreenRegistry.Entry(
                "flymetothemcoo:garage", new LiteralText("Garage"), mergedIcon, null, 0, null, () -> { }));
        registerScreen(new HiOreScreenRegistry.Entry(
                "noiconmod:main", new LiteralText("Main"), null, "noiconmod:textures/gui/logo.png", 0, null, () -> { }));
        registerScreen(new HiOreScreenRegistry.Entry(
                "standalone:panel", new LiteralText("Panel"), fallbackIcon, null, 0, null, () -> { }));

        Map<String, HiOreModCatalog.Item> items = byId(HiOreModCatalog.entries(
                List.of(recommends, noModIcon), id -> Optional.empty()));

        HiOreModCatalog.Item fly = items.get("flymetothemcoo");
        assertNotNull(fly);
        assertEquals(mergedIcon, fly.icon());
        assertEquals("flymetothemcoo:icon.png", fly.iconTextureId());

        HiOreModCatalog.Item noIcon = items.get("noiconmod");
        assertNotNull(noIcon);
        assertEquals("noiconmod:textures/gui/logo.png", noIcon.iconTextureId());

        HiOreModCatalog.Item standalone = items.get("standalone:panel");
        assertNotNull(standalone);
        assertEquals(fallbackIcon, standalone.icon());

        assertEquals("flymetothemcoo:icon.png",
                HiOreModCatalog.toTextureId("flymetothemcoo", "/assets/flymetothemcoo/icon.png"));
        assertEquals("other:textures/logo.png",
                HiOreModCatalog.toTextureId("flymetothemcoo", "assets/other/textures/logo.png"));
        assertEquals("depmod:dep.png",
                HiOreModCatalog.toTextureId("depmod", "dep.png"));
    }

    private void registerScreen(HiOreScreenRegistry.Entry entry) {
        HiOreScreenRegistry.register(entry);
        registeredScreenIds.add(entry.id());
    }

    private void registerLauncher(String modId, Runnable launcher) {
        HiOreModCatalog.registerLauncher(modId, launcher);
        registeredLauncherIds.add(modId);
    }

    private static Map<String, HiOreModCatalog.Item> byId(List<HiOreModCatalog.Item> items) {
        Map<String, HiOreModCatalog.Item> result = new HashMap<>();
        for (HiOreModCatalog.Item item : items) {
            result.put(item.id(), item);
        }
        return result;
    }

    private static ModDependency dependency(String modId, ModDependency.Kind kind) {
        return (ModDependency) Proxy.newProxyInstance(
                ModDependency.class.getClassLoader(),
                new Class<?>[] {ModDependency.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getKind" -> kind;
                    case "getModId" -> modId;
                    case "toString" -> kind.name() + ":" + modId;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static ModMetadata metadata(String id, String name, String description,
                                        List<ModDependency> dependencies, String iconPath) {
        return (ModMetadata) Proxy.newProxyInstance(
                ModMetadata.class.getClassLoader(),
                new Class<?>[] {ModMetadata.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getId" -> id;
                    case "getName" -> name;
                    case "getDescription" -> description;
                    case "getDependencies" -> dependencies;
                    case "getIconPath" -> Optional.ofNullable(iconPath);
                    case "toString" -> "metadata:" + id;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static ModContainer container(ModMetadata metadata) {
        return (ModContainer) Proxy.newProxyInstance(
                ModContainer.class.getClassLoader(),
                new Class<?>[] {ModContainer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMetadata" -> metadata;
                    case "toString" -> "container:" + metadata.getId();
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static ModContainer brokenContainer(RuntimeException failure) {
        return (ModContainer) Proxy.newProxyInstance(
                ModContainer.class.getClassLoader(),
                new Class<?>[] {ModContainer.class},
                (proxy, method, args) -> {
                    if ("getMetadata".equals(method.getName())) {
                        throw failure;
                    }
                    return switch (method.getName()) {
                        case "toString" -> "broken-container";
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        default -> throw new UnsupportedOperationException(method.getName());
                    };
                });
    }

    private static ModContainer mod(String id, String name, String description, String iconPath,
                                    ModDependency... dependencies) {
        return container(metadata(id, name, description, List.of(dependencies), iconPath));
    }
}
