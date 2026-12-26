package dev.hiore.vue.gradle;

import org.gradle.api.Project;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;

import java.io.File;

/**
 * Configuration extension for the {@code dev.hiore.vue} build-time AOT plugin.
 */
public abstract class HiOreVueExtension {
    public abstract DirectoryProperty getSourceDir();

    public abstract DirectoryProperty getOutputDir();

    public abstract RegularFileProperty getDtsOutput();

    public abstract Property<String> getBasePackage();

    public abstract Property<String> getClassNameSuffix();

    public abstract Property<String> getSourceSet();

    public abstract Property<String> getNodeExecutable();

    public abstract Property<String> getNpmExecutable();

    public abstract DirectoryProperty getNodeModulesDir();

    public abstract Property<Boolean> getValidateOnCheck();

    public HiOreVueExtension() {
    }

    void applyDefaults(Project project) {
        getSourceDir().convention(project.getLayout().getProjectDirectory().dir("src/main/vue"));
        getOutputDir().convention(project.getLayout().getBuildDirectory().dir("generated/sources/hioreVue/java"));
        getDtsOutput().convention(project.getLayout().getBuildDirectory().file("hiore-vue/hiore-elements.d.ts"));
        getBasePackage().convention(project.provider(() -> deriveDefaultPackage(project.getGroup())));
        getClassNameSuffix().convention("AotScene");
        getSourceSet().convention("main");
        getNodeExecutable().convention("node");
        getNpmExecutable().convention("npm");
        getValidateOnCheck().convention(Boolean.TRUE);
        getNodeModulesDir().convention(project.getLayout().dir(project.provider(() -> findDefaultNodeModules(project))));
    }

    private static String deriveDefaultPackage(Object group) {
        String raw = group == null ? "" : group.toString().trim();
        if (raw.isEmpty()) {
            return "dev.hiore.generated";
        }
        return raw + ".ui";
    }

    private static File findDefaultNodeModules(Project project) {
        String env = System.getenv("NODE_PATH");
        if (env != null && !env.isBlank()) {
            for (String segment : env.split(File.pathSeparator)) {
                if (segment.isBlank()) {
                    continue;
                }
                File candidate = new File(segment);
                if (HiOreNodeRunner.hasVueCompiler(candidate)) {
                    return candidate;
                }
            }
        }
        File projectLocal = new File(project.getProjectDir(), ".gradle/hiore-vue/node_modules");
        if (HiOreNodeRunner.hasVueCompiler(projectLocal)) {
            return projectLocal;
        }
        File rootLocal = new File(project.getRootDir(), ".gradle/hiore-vue/node_modules");
        if (HiOreNodeRunner.hasVueCompiler(rootLocal)) {
            return rootLocal;
        }
        File rootProbe = new File(project.getRootDir(), ".gradle/vue-probe/node_modules");
        if (HiOreNodeRunner.hasVueCompiler(rootProbe)) {
            return rootProbe;
        }
        return projectLocal;
    }
}
