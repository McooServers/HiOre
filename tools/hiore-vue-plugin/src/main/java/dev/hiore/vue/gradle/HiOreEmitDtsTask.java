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
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import javax.inject.Inject;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

/**
 * Generates TypeScript element declarations ({@code hiore-elements.d.ts}) from the bundled schema.
 */
@DisableCachingByDefault(because = "Invokes an external Node.js executable and node_modules runtime")
public abstract class HiOreEmitDtsTask extends DefaultTask {
    @Inject
    protected abstract ProjectLayout getProjectLayout();

    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getToolsDir();

    @Input
    public abstract Property<String> getNodeExecutable();

    @Internal
    public abstract DirectoryProperty getNodeModulesDir();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    @TaskAction
    public void emit() {
        Path nodeModules = HiOreNodeRunner.resolveValidNodeModules(getNodeModulesDir().getOrNull() == null
                ? null : getNodeModulesDir().get().getAsFile());
        File script = new File(getToolsDir().get().getAsFile(), "compile-sfc.cjs");
        File outFile = getOutputFile().get().getAsFile();
        File parent = outFile.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        HiOreNodeRunner.ProcessResult result = HiOreNodeRunner.runNode(
                getNodeExecutable().get(),
                nodeModules,
                List.of(script.getAbsolutePath(), "--emit-dts", outFile.getAbsolutePath()),
                getProjectLayout().getProjectDirectory().getAsFile());
        if (result.exitCode() != 0) {
            throw new GradleException("hioreEmitDts failed (exit " + result.exitCode() + "): "
                    + result.combinedOutput());
        }
        getLogger().lifecycle("Generated {}", outFile.getAbsolutePath());
    }
}
