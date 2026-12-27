package dev.hiore.vue.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.ProjectLayout;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import javax.inject.Inject;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * AOT-compiles all {@code .vue} SFCs under {@code sourceDir} into pure HiOre Java sources.
 */
@DisableCachingByDefault(because = "Invokes an external Node.js executable and node_modules runtime")
public abstract class HiOreCompileVueTask extends DefaultTask {
    @Inject
    protected abstract ProjectLayout getProjectLayout();

    @Optional
    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getSourceDir();

    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getToolsDir();

    @Input
    public abstract Property<String> getBasePackage();

    @Input
    public abstract Property<String> getClassNameSuffix();

    @Input
    public abstract Property<String> getNodeExecutable();

    @Internal
    public abstract DirectoryProperty getNodeModulesDir();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDir();

    @TaskAction
    public void compileAll() {
        Path outputRoot = getOutputDir().get().getAsFile().toPath();
        cleanDirectory(outputRoot);

        File srcDir = getSourceDir().isPresent() ? getSourceDir().get().getAsFile() : null;
        List<Path> vueFiles = HiOreNodeRunner.collectVueFiles(srcDir);
        if (vueFiles.isEmpty()) {
            getLogger().info("hioreCompileVue: no .vue files found in {}", srcDir);
            return;
        }

        Path nodeModules = HiOreNodeRunner.resolveValidNodeModules(
                getNodeModulesDir().getOrNull() == null ? null : getNodeModulesDir().get().getAsFile());
        File script = new File(getToolsDir().get().getAsFile(), "compile-java.cjs");
        Path sourceRoot = srcDir.toPath().toAbsolutePath().normalize();
        String basePackage = getBasePackage().get();
        String suffix = getClassNameSuffix().get();
        String nodeExe = getNodeExecutable().get();

        List<String> failures = new ArrayList<>();
        for (Path vueFile : vueFiles) {
            HiOreNodeRunner.TargetSpec target = HiOreNodeRunner.resolveTarget(
                    sourceRoot, vueFile, basePackage, suffix);
            Path outJava = target.resolveOutputFile(outputRoot);
            HiOreNodeRunner.ProcessResult result = HiOreNodeRunner.runNode(
                    nodeExe,
                    nodeModules,
                    List.of(
                            script.getAbsolutePath(),
                            vueFile.toAbsolutePath().toString(),
                            outJava.toAbsolutePath().toString(),
                            target.packageName(),
                            target.className(),
                            target.relativePath()),
                    getProjectLayout().getProjectDirectory().getAsFile());
            if (result.exitCode() != 0) {
                failures.add(target.relativePath() + " -> " + result.combinedOutput());
            } else {
                getLogger().info("AOT compiled {} -> {}.{}",
                        target.relativePath(), target.packageName(), target.className());
            }
        }
        if (!failures.isEmpty()) {
            throw new GradleException("hioreCompileVue failed (" + failures.size() + " file(s)):"
                    + System.lineSeparator() + String.join(System.lineSeparator(), failures));
        }
    }

    private static void cleanDirectory(Path dir) {
        try {
            if (Files.exists(dir)) {
                try (Stream<Path> walk = Files.walk(dir)) {
                    for (Path entry : walk.sorted(Comparator.reverseOrder()).toList()) {
                        if (!entry.equals(dir)) {
                            Files.deleteIfExists(entry);
                        }
                    }
                }
            }
            Files.createDirectories(dir);
        } catch (IOException error) {
            throw new GradleException("Failed to clean output directory: " + dir, error);
        }
    }
}
