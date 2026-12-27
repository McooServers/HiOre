package dev.hiore.adapter262;

import dev.hiore.components.LiteralText;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiOreModCatalogTest {
    @org.junit.jupiter.api.io.TempDir
    java.nio.file.Path temp;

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
        assertEquals("soft", HiOreModCatalog.hubThemeName());
        HiOreModCatalog.setHubThemeName("modern");
        HiOreModCatalog.resetForTests(temp.resolve("favorites.txt"));
        assertEquals("modern", HiOreModCatalog.hubThemeName());

        HiOreModCatalog.setHubThemeName("dark");
        HiOreModCatalog.resetForTests(temp.resolve("favorites.txt"));
        assertEquals("ore", HiOreModCatalog.hubThemeName());

        HiOreModCatalog.setHubThemeName("unknown-theme");
        HiOreModCatalog.resetForTests(temp.resolve("favorites.txt"));
        assertEquals("soft", HiOreModCatalog.hubThemeName());
    }
}
