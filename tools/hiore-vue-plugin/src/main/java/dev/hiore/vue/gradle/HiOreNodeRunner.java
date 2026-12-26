package dev.hiore.vue.gradle;

import org.gradle.api.GradleException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

final class HiOreNodeRunner {
    static final List<String> TOOL_FILES = List.of("hiore-schema.json", "parse-css.cjs", "compile-sfc.cjs", "compile-java.cjs");
    static final String RESOURCE_PREFIX = "dev/hiore/vue/gradle/tools/";
    private static final Set<String> JAVA_KEYWORDS = Set.of(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
            "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
            "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
            "interface", "long", "native", "new", "package", "private", "protected", "public",
            "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
            "throw", "throws", "transient", "try", "void", "volatile", "while", "var", "record",
            "sealed", "permits", "yield", "true", "false", "null");

    private HiOreNodeRunner() {
    }

    static String computeResourceFingerprint() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            ClassLoader loader = HiOreNodeRunner.class.getClassLoader();
            for (String tool : TOOL_FILES) {
                digest.update(tool.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                try (InputStream in = loader.getResourceAsStream(RESOURCE_PREFIX + tool)) {
                    if (in == null) {
                        throw new GradleException("Missing bundled HiOre Vue tool resource: " + RESOURCE_PREFIX + tool);
                    }
                    digest.update(in.readAllBytes());
                }
                digest.update((byte) 0);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException | IOException error) {
            throw new GradleException("Failed to fingerprint bundled HiOre Vue tools", error);
        }
    }

    static boolean hasVueCompiler(File nodeModulesDir) {
        if (nodeModulesDir == null) {
            return false;
        }
        return new File(nodeModulesDir, "@vue/compiler-sfc/package.json").isFile();
    }

    static Path resolveValidNodeModules(File configured) {
        if (hasVueCompiler(configured)) {
            return configured.toPath().toAbsolutePath().normalize();
        }
        String checked = configured == null ? "<unset>" : configured.getAbsolutePath();
        throw new GradleException(
                "Missing @vue/compiler-sfc in node_modules (checked: " + checked + "). "
                        + "Set NODE_PATH, configure hioreVue.nodeModulesDir, or run './gradlew hioreInstallVueTools'.");
    }

    static List<Path> collectVueFiles(File sourceDir) {
        if (sourceDir == null || !sourceDir.isDirectory()) {
            return List.of();
        }
        Path root = sourceDir.toPath().toAbsolutePath().normalize();
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".vue"))
                    .sorted(Comparator.comparing(path -> root.relativize(path).toString().replace('\\', '/')))
                    .toList();
        } catch (IOException error) {
            throw new GradleException("Failed to scan Vue source directory: " + root, error);
        }
    }

    static TargetSpec resolveTarget(Path sourceRoot, Path vueFile, String basePackage, String classSuffix) {
        Path normalizedRoot = sourceRoot.toAbsolutePath().normalize();
        Path normalizedFile = vueFile.toAbsolutePath().normalize();
        Path relative = normalizedRoot.relativize(normalizedFile);
        List<String> packageParts = new ArrayList<>();
        if (basePackage != null && !basePackage.isBlank()) {
            for (String segment : basePackage.split("\\.")) {
                if (!segment.isBlank()) {
                    packageParts.add(sanitizePackageSegment(segment));
                }
            }
        }
        for (int i = 0; i < relative.getNameCount() - 1; i++) {
            packageParts.add(sanitizePackageSegment(relative.getName(i).toString()));
        }
        String packageName = packageParts.isEmpty() ? "dev.hiore.generated" : String.join(".", packageParts);
        String fileName = relative.getFileName().toString();
        String stem = fileName.endsWith(".vue") ? fileName.substring(0, fileName.length() - 4) : fileName;
        String pascal = toPascalCase(stem);
        String suffix = classSuffix == null ? "" : classSuffix.trim();
        String className = suffix.isEmpty() || pascal.endsWith(suffix) ? pascal : pascal + suffix;
        if (Character.isDigit(className.charAt(0))) {
            className = "Vue" + className;
        }
        String relPosix = relative.toString().replace('\\', '/');
        return new TargetSpec(relPosix, packageName, className);
    }

    private static String sanitizePackageSegment(String raw) {
        StringBuilder out = new StringBuilder();
        String lower = raw.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '_') {
                out.append(ch);
            } else {
                out.append('_');
            }
        }
        String result = out.toString().replaceAll("^_+|_+$", "");
        if (result.isEmpty()) {
            return "ui";
        }
        if (Character.isDigit(result.charAt(0))) {
            result = "p" + result;
        }
        if (JAVA_KEYWORDS.contains(result)) {
            result = result + "_";
        }
        return result;
    }

    private static String toPascalCase(String stem) {
        StringBuilder out = new StringBuilder();
        boolean upperNext = true;
        for (int i = 0; i < stem.length(); i++) {
            char ch = stem.charAt(i);
            if (!Character.isLetterOrDigit(ch)) {
                upperNext = true;
                continue;
            }
            if (upperNext) {
                out.append(Character.toUpperCase(ch));
                upperNext = false;
            } else {
                out.append(ch);
            }
        }
        return out.isEmpty() ? "View" : out.toString();
    }

    static ProcessResult runNode(String nodeExe, Path nodeModules, List<String> args, File workingDir) {
        List<String> command = new ArrayList<>();
        command.add(nodeExe);
        command.addAll(args);
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(workingDir);
        pb.environment().put("NODE_PATH", nodeModules.toString());
        return execute(pb, "Failed to invoke Node executable '" + nodeExe + "'");
    }

    static ProcessResult runNpmInstall(String npmExe, File prefixDir, File workingDir) {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        List<String> command = new ArrayList<>();
        if (windows) {
            command.add("cmd");
            command.add("/c");
        }
        command.add(npmExe);
        command.add("install");
        command.add("--ignore-scripts");
        command.add("--no-package-lock");
        command.add("--prefix");
        command.add(prefixDir.getAbsolutePath());
        command.add("vue@3.5.22");
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(workingDir);
        return execute(pb, "Failed to run npm install via '" + npmExe + "'");
    }

    private static ProcessResult execute(ProcessBuilder pb, String errorPrefix) {
        try {
            Process process = pb.start();
            ByteArrayOutputStream stdout = new ByteArrayOutputStream();
            ByteArrayOutputStream stderr = new ByteArrayOutputStream();
            Thread outReader = Thread.ofVirtual().start(() -> copyQuietly(process.getInputStream(), stdout));
            Thread errReader = Thread.ofVirtual().start(() -> copyQuietly(process.getErrorStream(), stderr));
            int exitCode = process.waitFor();
            outReader.join();
            errReader.join();
            return new ProcessResult(
                    exitCode,
                    stdout.toString(StandardCharsets.UTF_8),
                    stderr.toString(StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new GradleException(errorPrefix + ": " + error.getMessage(), error);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new GradleException(errorPrefix + " (interrupted)", error);
        }
    }

    private static void copyQuietly(InputStream in, ByteArrayOutputStream out) {
        try (InputStream source = in) {
            source.transferTo(out);
        } catch (IOException ignored) {
            // Stream closed on process termination.
        }
    }

    record TargetSpec(String relativePath, String packageName, String className) {
        Path resolveOutputFile(Path outputRoot) {
            return outputRoot.resolve(packageName.replace('.', '/')).resolve(className + ".java");
        }
    }

    record ProcessResult(int exitCode, String stdout, String stderr) {
        String combinedOutput() {
            String out = stdout == null ? "" : stdout.trim();
            String err = stderr == null ? "" : stderr.trim();
            if (err.isEmpty()) {
                return out;
            }
            if (out.isEmpty()) {
                return err;
            }
            return out + System.lineSeparator() + err;
        }
    }
}
