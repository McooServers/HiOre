package dev.hiore.vue.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.File;

/**
 * Manual opt-in bootstrap task that installs {@code vue@3.5.22} locally for AOT compilation.
 */
@DisableCachingByDefault(because = "Downloads npm packages into the local project directory")
public abstract class HiOreInstallVueToolsTask extends DefaultTask {
    @Input
    public abstract Property<String> getNpmExecutable();

    @OutputDirectory
    public abstract DirectoryProperty getInstallPrefixDir();

    @TaskAction
    public void install() {
        File prefix = getInstallPrefixDir().get().getAsFile();
        prefix.mkdirs();
        HiOreNodeRunner.ProcessResult result = HiOreNodeRunner.runNpmInstall(
                getNpmExecutable().get(),
                prefix,
                getProject().getProjectDir());
        if (result.exitCode() != 0) {
            throw new GradleException("hioreInstallVueTools failed (exit " + result.exitCode() + "): "
                    + result.combinedOutput());
        }
        getLogger().lifecycle("Installed vue@3.5.22 into {}", new File(prefix, "node_modules").getAbsolutePath());
    }
}
