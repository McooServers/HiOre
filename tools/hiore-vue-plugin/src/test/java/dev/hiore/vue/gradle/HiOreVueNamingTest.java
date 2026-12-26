package dev.hiore.vue.gradle;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiOreVueNamingTest {
    @Test
    void resolvesRootAndNestedTargetsWithSanitizedIdentifiers() {
        Path root = Path.of("project/src/main/vue").toAbsolutePath().normalize();

        HiOreNodeRunner.TargetSpec rootSpec = HiOreNodeRunner.resolveTarget(
                root, root.resolve("Preset.vue"), "com.example.ui", "AotScene");
        assertEquals("Preset.vue", rootSpec.relativePath());
        assertEquals("com.example.ui", rootSpec.packageName());
        assertEquals("PresetAotScene", rootSpec.className());

        HiOreNodeRunner.TargetSpec nestedSpec = HiOreNodeRunner.resolveTarget(
                root, root.resolve("my-screens/class/pack-browser.vue"), "com.example.ui", "AotScene");
        assertEquals("my-screens/class/pack-browser.vue", nestedSpec.relativePath());
        assertEquals("com.example.ui.my_screens.class_", nestedSpec.packageName());
        assertEquals("PackBrowserAotScene", nestedSpec.className());

        HiOreNodeRunner.TargetSpec dedupSpec = HiOreNodeRunner.resolveTarget(
                root, root.resolve("SettingsAotScene.vue"), "com.example.ui", "AotScene");
        assertEquals("SettingsAotScene", dedupSpec.className());
    }

    @Test
    void missingNodeModulesThrowsActionableError(@TempDir Path emptyDir) {
        GradleException error = assertThrows(
                GradleException.class,
                () -> HiOreNodeRunner.resolveValidNodeModules(emptyDir.toFile()));
        assertTrue(error.getMessage().contains("@vue/compiler-sfc"));
        assertTrue(error.getMessage().contains("hioreInstallVueTools"));
    }
}
