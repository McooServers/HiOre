package dev.hiore.vue.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Extracts bundled HiOre Vue schema and compiler scripts from the plugin JAR.
 */
@CacheableTask
public abstract class HiOreExtractToolsTask extends DefaultTask {
    @Input
    public abstract Property<String> getContentFingerprint();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDir();

    @TaskAction
    public void extract() {
        Path outDir = getOutputDir().get().getAsFile().toPath();
        ClassLoader loader = HiOreExtractToolsTask.class.getClassLoader();
        try {
            Files.createDirectories(outDir);
            for (String tool : HiOreNodeRunner.TOOL_FILES) {
                String resource = HiOreNodeRunner.RESOURCE_PREFIX + tool;
                try (InputStream in = loader.getResourceAsStream(resource)) {
                    if (in == null) {
                        throw new GradleException("Missing bundled HiOre Vue tool resource: " + resource);
                    }
                    Files.copy(in, outDir.resolve(tool), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (IOException error) {
            throw new GradleException("Failed to extract HiOre Vue tools to " + outDir, error);
        }
    }
}
