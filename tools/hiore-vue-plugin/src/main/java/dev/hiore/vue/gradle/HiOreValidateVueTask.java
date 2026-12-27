package dev.hiore.vue.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.ProjectLayout;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import javax.inject.Inject;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Validates every {@code .vue} SFC with both SFC static diagnostics and AOT lowering.
 */
@DisableCachingByDefault(because = "Invokes an external Node.js executable and node_modules runtime")
public abstract class HiOreValidateVueTask extends DefaultTask {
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

    @OutputFile
    public abstract RegularFileProperty getReportFile();

    @TaskAction
    public void validate() {
        File srcDir = getSourceDir().isPresent() ? getSourceDir().get().getAsFile() : null;
        List<Path> vueFiles = HiOreNodeRunner.collectVueFiles(srcDir);
        Path reportPath = getReportFile().get().getAsFile().toPath();
        if (vueFiles.isEmpty()) {
            writeReport(reportPath, "hioreValidateVue: OK (0 files)" + System.lineSeparator());
            return;
        }

        Path nodeModules = HiOreNodeRunner.resolveValidNodeModules(
                getNodeModulesDir().getOrNull() == null ? null : getNodeModulesDir().get().getAsFile());
        File sfcScript = new File(getToolsDir().get().getAsFile(), "compile-sfc.cjs");
        File aotScript = new File(getToolsDir().get().getAsFile(), "compile-java.cjs");
        Path sourceRoot = srcDir.toPath().toAbsolutePath().normalize();
        String basePackage = getBasePackage().get();
        String suffix = getClassNameSuffix().get();
        String nodeExe = getNodeExecutable().get();

        List<String> failures = new ArrayList<>();
        StringBuilder report = new StringBuilder();
        Path tempDir = createTempDir();
        try {
            for (Path vueFile : vueFiles) {
                HiOreNodeRunner.TargetSpec target = HiOreNodeRunner.resolveTarget(
                        sourceRoot, vueFile, basePackage, suffix);
                HiOreNodeRunner.ProcessResult diagResult = HiOreNodeRunner.runNode(
                        nodeExe,
                        nodeModules,
                        List.of(sfcScript.getAbsolutePath(), "--diagnose", vueFile.toAbsolutePath().toString()),
                        getProjectLayout().getProjectDirectory().getAsFile());
                if (diagResult.exitCode() != 0) {
                    String msg = target.relativePath() + " [SFC_DIAG] " + diagResult.combinedOutput();
                    failures.add(msg);
                    report.append("FAIL ").append(msg).append(System.lineSeparator());
                    continue;
                }
                Path tempJava = target.resolveOutputFile(tempDir);
                HiOreNodeRunner.ProcessResult aotResult = HiOreNodeRunner.runNode(
                        nodeExe,
                        nodeModules,
                        List.of(
                                aotScript.getAbsolutePath(),
                                vueFile.toAbsolutePath().toString(),
                                tempJava.toAbsolutePath().toString(),
                                target.packageName(),
                                target.className(),
                                target.relativePath()),
                        getProjectLayout().getProjectDirectory().getAsFile());
                if (aotResult.exitCode() != 0) {
                    String msg = target.relativePath() + " [AOT_COMPILE] " + aotResult.combinedOutput();
                    failures.add(msg);
                    report.append("FAIL ").append(msg).append(System.lineSeparator());
                } else {
                    report.append("OK ").append(target.relativePath())
                            .append(" -> ").append(target.packageName()).append('.').append(target.className())
                            .append(System.lineSeparator());
                }
            }
        } finally {
            deleteRecursively(tempDir);
        }

        if (!failures.isEmpty()) {
            writeReport(reportPath, report.toString());
            throw new GradleException("hioreValidateVue failed (" + failures.size() + "/" + vueFiles.size() + "):"
                    + System.lineSeparator() + String.join(System.lineSeparator(), failures));
        }
        report.append("hioreValidateVue: OK (").append(vueFiles.size()).append(" files)")
                .append(System.lineSeparator());
        writeReport(reportPath, report.toString());
        getLogger().lifecycle("hioreValidateVue: OK ({} files)", vueFiles.size());
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("hiore-vue-validate-");
        } catch (IOException error) {
            throw new GradleException("Failed to create temp directory for hioreValidateVue", error);
        }
    }

    private static void writeReport(Path reportPath, String content) {
        try {
            Path parent = reportPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(reportPath, content, StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new GradleException("Failed to write validation report: " + reportPath, error);
        }
    }

    private static void deleteRecursively(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path entry : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(entry);
            }
        } catch (IOException ignored) {
            // Best-effort temp cleanup.
        }
    }
}
