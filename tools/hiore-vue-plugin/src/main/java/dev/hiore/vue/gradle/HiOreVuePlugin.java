package dev.hiore.vue.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.TaskProvider;

/**
 * Gradle plugin ({@code dev.hiore.vue}) compiling restricted Vue 3 SFCs into pure HiOre Java sources
 * at build time with zero runtime JavaScript dependencies.
 */
public final class HiOreVuePlugin implements Plugin<Project> {
    public static final String GROUP = "hiore-vue";

    @Override
    public void apply(Project project) {
        HiOreVueExtension ext = project.getExtensions().create("hioreVue", HiOreVueExtension.class);
        ext.applyDefaults(project);

        TaskProvider<HiOreExtractToolsTask> extractTask = project.getTasks().register(
                "hioreExtractVueTools", HiOreExtractToolsTask.class, task -> {
                    task.setGroup(GROUP);
                    task.setDescription("Extracts bundled HiOre Vue schema and AOT compiler scripts.");
                    task.getContentFingerprint().set(HiOreNodeRunner.computeResourceFingerprint());
                    task.getOutputDir().set(project.getLayout().getBuildDirectory().dir("hiore-vue/tools"));
                });

        project.getTasks().register("hioreEmitDts", HiOreEmitDtsTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Generates hiore-elements.d.ts from the bundled HiOre Vue schema.");
            task.getToolsDir().set(extractTask.flatMap(HiOreExtractToolsTask::getOutputDir));
            task.getNodeExecutable().set(ext.getNodeExecutable());
            task.getNodeModulesDir().set(ext.getNodeModulesDir());
            task.getOutputFile().set(ext.getDtsOutput());
        });

        TaskProvider<HiOreCompileVueTask> compileTask = project.getTasks().register(
                "hioreCompileVue", HiOreCompileVueTask.class, task -> {
                    task.setGroup(GROUP);
                    task.setDescription("AOT-compiles restricted Vue 3 SFCs into pure HiOre Java sources.");
                    task.getSourceDir().set(ext.getSourceDir());
                    task.getToolsDir().set(extractTask.flatMap(HiOreExtractToolsTask::getOutputDir));
                    task.getBasePackage().set(ext.getBasePackage());
                    task.getClassNameSuffix().set(ext.getClassNameSuffix());
                    task.getNodeExecutable().set(ext.getNodeExecutable());
                    task.getNodeModulesDir().set(ext.getNodeModulesDir());
                    task.getOutputDir().set(ext.getOutputDir());
                });

        TaskProvider<HiOreValidateVueTask> validateTask = project.getTasks().register(
                "hioreValidateVue", HiOreValidateVueTask.class, task -> {
                    task.setGroup(GROUP);
                    task.setDescription("Runs SFC diagnostics and AOT lowering checks on all .vue sources.");
                    task.getSourceDir().set(ext.getSourceDir());
                    task.getToolsDir().set(extractTask.flatMap(HiOreExtractToolsTask::getOutputDir));
                    task.getBasePackage().set(ext.getBasePackage());
                    task.getClassNameSuffix().set(ext.getClassNameSuffix());
                    task.getNodeExecutable().set(ext.getNodeExecutable());
                    task.getNodeModulesDir().set(ext.getNodeModulesDir());
                    task.getReportFile().set(project.getLayout().getBuildDirectory().file("hiore-vue/validate-report.txt"));
                });

        project.getTasks().register("hioreInstallVueTools", HiOreInstallVueToolsTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Manually installs vue@3.5.22 into .gradle/hiore-vue for local AOT builds.");
            task.getNpmExecutable().set(ext.getNpmExecutable());
            task.getInstallPrefixDir().set(project.getLayout().getProjectDirectory().dir(".gradle/hiore-vue"));
        });

        project.getPlugins().withType(JavaPlugin.class, unused -> project.afterEvaluate(evaluated -> {
            SourceSetContainer sourceSets = evaluated.getExtensions().getByType(SourceSetContainer.class);
            String targetName = ext.getSourceSet().get();
            SourceSet target = sourceSets.findByName(targetName);
            if (target == null) {
                throw new GradleException("hioreVue.sourceSet '" + targetName + "' not found. Available: "
                        + sourceSets.getNames());
            }
            target.getJava().srcDir(compileTask.flatMap(HiOreCompileVueTask::getOutputDir));
            if (Boolean.TRUE.equals(ext.getValidateOnCheck().get())) {
                evaluated.getTasks().named("check").configure(checkTask -> checkTask.dependsOn(validateTask));
            }
        }));
    }
}
