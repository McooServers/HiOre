package dev.hiore.vue.gradle;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiOreVuePluginFunctionalTest {
    @Test
    void thirdPartyProjectCompilesRunsCachesCleansAndValidates(@TempDir Path projectDir) throws IOException {
        writeBaseProject(projectDir, "main", "java");
        writeValidSfcs(projectDir.resolve("src/main/vue"));
        writeConsumerRunner(projectDir.resolve("src/main/java/com/example/thirdparty/ConsumerRunner.java"));

        // 1. hioreEmitDts generates hiore-elements.d.ts containing layout attrs and AOT contract.
        BuildResult dtsResult = runner(projectDir, "hioreEmitDts").build();
        assertEquals(TaskOutcome.SUCCESS, dtsResult.task(":hioreEmitDts").getOutcome());
        Path dtsFile = projectDir.resolve("build/hiore-vue/hiore-elements.d.ts");
        assertTrue(Files.isRegularFile(dtsFile));
        String dts = Files.readString(dtsFile, StandardCharsets.UTF_8);
        assertTrue(dts.contains("HiOreLayoutAttrs"));
        assertTrue(dts.contains("AOT"));

        // 2. check build runConsumer succeeds with -Xlint:all -Werror and zero JS/Vue leaks in JAR.
        BuildResult buildResult = runner(projectDir, "check", "build", "runConsumer").build();
        assertEquals(TaskOutcome.SUCCESS, buildResult.task(":hioreValidateVue").getOutcome());
        assertEquals(TaskOutcome.SUCCESS, buildResult.task(":hioreCompileVue").getOutcome());
        assertTrue(buildResult.getOutput().contains("THIRD_PARTY_AOT_OK"), buildResult.getOutput());

        Path consumerJar = projectDir.resolve("build/libs/thirdparty-consumer-1.0.0.jar");
        assertTrue(Files.isRegularFile(consumerJar));
        try (ZipFile zip = new ZipFile(consumerJar.toFile())) {
            assertNotNull(zip.getEntry("com/example/thirdparty/ui/SamplePresetAotScene.class"));
            assertNotNull(zip.getEntry("com/example/thirdparty/ui/StyledCardAotScene.class"));
            assertNotNull(zip.getEntry("com/example/thirdparty/ui/GlassAotScene.class"));
            assertNotNull(zip.getEntry("com/example/thirdparty/ui/GameWidgetsAotScene.class"));
            assertNotNull(zip.getEntry("com/example/thirdparty/ui/catalog/PackBrowserAotScene.class"));
            for (ZipEntry entry : zip.stream().filter(e -> e.getName().endsWith(".class")).toList()) {
                try (var stream = zip.getInputStream(entry)) {
                    String bytes = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
                    assertFalse(bytes.contains(projectDir.toString()), entry.getName());
                    assertFalse(bytes.contains(projectDir.toString().replace('\\', '/')), entry.getName());
                }
            }
            List<String> leaks = zip.stream()
                    .map(ZipEntry::getName)
                    .filter(name -> name.endsWith(".vue")
                            || name.endsWith(".cjs")
                            || name.contains("node_modules")
                            || name.toLowerCase(java.util.Locale.ROOT).contains("graal")
                            || name.toLowerCase(java.util.Locale.ROOT).contains("truffle"))
                    .toList();
            assertTrue(leaks.isEmpty(), "Unexpected runtime leaks in consumer jar: " + leaks);
        }

        // 3. Re-running hioreCompileVue is UP_TO_DATE.
        BuildResult cachedResult = runner(projectDir, "hioreCompileVue").build();
        assertEquals(TaskOutcome.UP_TO_DATE, cachedResult.task(":hioreCompileVue").getOutcome());

        // 4. Deleting PackBrowser.vue removes stale PackBrowserAotScene.java on next compile.
        Path staleJava = projectDir.resolve(
                "build/generated/sources/hioreVue/java/com/example/thirdparty/ui/catalog/PackBrowserAotScene.java");
        assertTrue(Files.isRegularFile(staleJava));
        Files.delete(projectDir.resolve("src/main/vue/catalog/PackBrowser.vue"));
        BuildResult cleanResult = runner(projectDir, "hioreCompileVue").build();
        assertEquals(TaskOutcome.SUCCESS, cleanResult.task(":hioreCompileVue").getOutcome());
        assertFalse(Files.exists(staleJava), "Stale generated Java file was not removed");
        assertTrue(Files.isRegularFile(projectDir.resolve(
                "build/generated/sources/hioreVue/java/com/example/thirdparty/ui/SamplePresetAotScene.java")));

        // 5. Invalid SFC causes hioreValidateVue to fail with structured error naming the file.
        writeFile(projectDir.resolve("src/main/vue/Broken.vue"), """
                <template>
                  <form theme="ore">
                    <unknown-widget />
                  </form>
                </template>
                """);
        BuildResult failResult = runner(projectDir, "hioreValidateVue").buildAndFail();
        assertTrue(failResult.getOutput().contains("Broken.vue"), failResult.getOutput());

        // 6. Hardcoded pixel CSS fails hioreValidateVue with CSS_HARDCODED_VALUE and token suggestion.
        Files.delete(projectDir.resolve("src/main/vue/Broken.vue"));
        writeFile(projectDir.resolve("src/main/vue/BadStyle.vue"), """
                <template>
                  <form theme="modern">
                    <div class="box">
                      <label>Bad</label>
                    </div>
                  </form>
                </template>
                <script setup lang="ts">
                const ok = true
                </script>
                <style scoped>
                .box {
                  flex-direction: row;
                  padding: 12px;
                }
                </style>
                """);
        BuildResult cssFail = runner(projectDir, "hioreValidateVue").buildAndFail();
        assertTrue(cssFail.getOutput().contains("BadStyle.vue"), cssFail.getOutput());
        assertTrue(cssFail.getOutput().contains("CSS_HARDCODED_VALUE"), cssFail.getOutput());
        assertTrue(cssFail.getOutput().contains("var(--space-md)"), cssFail.getOutput());
    }

    @Test
    void supportsCustomClientSourceSet(@TempDir Path projectDir) throws IOException {
        writeBaseProject(projectDir, "client", "client");
        writeFile(projectDir.resolve("src/client/vue/ClientPanel.vue"), """
                <script setup lang="ts">
                import { ref } from 'vue'
                const label = ref('Client OK')
                </script>
                <template>
                  <form theme="modern">
                    <label>{{ label }}</label>
                  </form>
                </template>
                """);
        writeFile(projectDir.resolve("src/client/java/com/example/thirdparty/ClientEntry.java"), """
                package com.example.thirdparty;

                import com.example.thirdparty.ui.ClientPanelAotScene;

                public final class ClientEntry {
                    public ClientPanelAotScene create() {
                        return new ClientPanelAotScene();
                    }
                }
                """);
        BuildResult result = runner(projectDir, "compileClientJava", "hioreValidateVue").build();
        assertEquals(TaskOutcome.SUCCESS, result.task(":hioreCompileVue").getOutcome());
        assertEquals(TaskOutcome.SUCCESS, result.task(":compileClientJava").getOutcome());
        assertEquals(TaskOutcome.SUCCESS, result.task(":hioreValidateVue").getOutcome());
    }

    private GradleRunner runner(Path projectDir, String... args) {
        String nodeModules = System.getProperty("hiore.nodeModules");
        assertNotNull(nodeModules, "hiore.nodeModules system property is required");
        assertTrue(new File(nodeModules, "@vue/compiler-sfc/package.json").isFile(),
                "Missing @vue/compiler-sfc in " + nodeModules);
        java.util.Map<String, String> env = new java.util.HashMap<>(System.getenv());
        env.put("NODE_PATH", nodeModules);
        List<String> arguments = new ArrayList<>(List.of(args));
        arguments.add("--warning-mode=fail");
        return GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withEnvironment(env)
                .withArguments(arguments);
    }

    private void writeBaseProject(Path projectDir, String sourceSetName, String mode) throws IOException {
        String pureJarsProp = System.getProperty("hiore.pureJars");
        assertNotNull(pureJarsProp, "hiore.pureJars system property is required");
        String filesExpr = Arrays.stream(pureJarsProp.split(File.pathSeparator))
                .map(path -> {
                    assertTrue(Files.isRegularFile(Path.of(path)), "Missing built HiOre jar: " + path);
                    return "'" + path.replace("\\", "/") + "'";
                })
                .collect(Collectors.joining(", "));
        String nodeModules = System.getProperty("hiore.nodeModules").replace("\\", "/");
        String clientBlock = mode.equals("client")
                ? """
                sourceSets {
                    client {
                        compileClasspath += sourceSets.main.compileClasspath
                        runtimeClasspath += sourceSets.main.runtimeClasspath
                    }
                }
                """
                : "";
        String vueDir = mode.equals("client") ? "src/client/vue" : "src/main/vue";
        String runTask = mode.equals("client")
                ? ""
                : """
                tasks.register('runConsumer', JavaExec) {
                    dependsOn tasks.named('classes')
                    classpath = sourceSets.main.runtimeClasspath
                    mainClass = 'com.example.thirdparty.ConsumerRunner'
                }
                """;
        writeFile(projectDir.resolve("settings.gradle"), "rootProject.name = 'thirdparty-consumer'\n");
        writeFile(projectDir.resolve("build.gradle"), """
                plugins {
                    id 'java'
                    id 'dev.hiore.vue'
                }

                group = 'com.example.thirdparty'
                version = '1.0.0'

                java {
                    toolchain {
                        languageVersion = JavaLanguageVersion.of(25)
                    }
                }

                tasks.withType(JavaCompile).configureEach {
                    options.encoding = 'UTF-8'
                    options.compilerArgs += ['-Xlint:all', '-Werror']
                }

                %s
                dependencies {
                    implementation files(%s)
                }

                hioreVue {
                    sourceDir = file('%s')
                    sourceSet = '%s'
                    nodeModulesDir = file('%s')
                }

                %s
                """.formatted(clientBlock, filesExpr, vueDir, sourceSetName, nodeModules, runTask));
    }

    private void writeValidSfcs(Path vueRoot) throws IOException {
        writeFile(vueRoot.resolve("SamplePreset.vue"), """
                <script setup lang="ts">
                import { ref, computed } from 'vue'

                const name = ref('')
                const enabled = ref(true)
                const saved = ref('尚未保存')
                const summary = computed(() => (name.value.trim() || '未命名') + (enabled.value ? ' · 已启用' : ' · 已停用'))

                function save() {
                  saved.value = '已保存 ' + summary.value
                }
                </script>

                <template>
                  <form theme="modern">
                    <label role="title">第三方预设</label>
                    <input id="name" v-model="name" />
                    <toggle id="enabled" v-model="enabled" />
                    <button variant="primary" :disabled="!name.trim()" @click="save">保存</button>
                    <label>{{ saved }}</label>
                  </form>
                </template>
                """);

        writeFile(vueRoot.resolve("Glass.vue"), """
                <template>
                  <surface class="glass-panel">
                    <label role="title">载具展厅</label>
                  </surface>
                </template>

                <style scoped>
                .glass-panel {
                  padding: var(--space-md);
                  gap: var(--space-sm);
                  border-radius: var(--radius-lg);
                  background: var(--material-my-lake);
                  border: var(--border-glass);
                  box-shadow: var(--shadow-floating);
                }
                </style>
                """);

        writeFile(vueRoot.resolve("StyledCard.vue"), """
                <script setup lang="ts">
                import { ref } from 'vue'
                const value = ref('Styled OK')
                </script>

                <template>
                  <form theme="soft">
                    <surface variant="card" class="card">
                      <div class="row">
                        <input id="styled" v-model="value" class="field" />
                        <label>CSS</label>
                      </div>
                    </surface>
                  </form>
                </template>

                <style scoped>
                .card {
                  padding: var(--space-md);
                  gap: var(--space-sm);
                  background: var(--material-glass);
                  border-radius: var(--radius-xl);
                  border: var(--border-glass);
                  box-shadow: var(--shadow-floating);
                }
                .row {
                  display: flex;
                  flex-direction: row;
                  align-items: center;
                  justify-content: space-between;
                  gap: var(--space-xs);
                }
                .field {
                  width: var(--size-lg);
                  flex-grow: 1;
                }
                </style>
                """);

        writeFile(vueRoot.resolve("GameWidgets.vue"), """
                <script setup lang="ts">
                interface Props {
                  item: ItemHandle
                  items: ItemHandle[]
                  fluid: FluidHandle
                  entity: EntityHandle
                  model: ModelHandle
                  level: Float
                }
                const props = defineProps<Props>()
                </script>

                <template>
                  <form theme="ore">
                    <div direction="row" gap="sm">
                      <item-slot id="slot1" slot-style="large" :item="props.item" :show-single="true" />
                      <item-grid id="grid1" columns="3" slot-style="standard" :items="props.items" />
                      <fluid-slot id="tank1" :fluid="props.fluid" :level="props.level" />
                      <entity-preview id="ent1" :entity="props.entity" :yaw="30" :pitch="10" />
                      <model-preview id="mdl1" mode="auto" :model="props.model" :zoom="1.2" :orthographic="false" />
                    </div>
                  </form>
                </template>
                """);

        writeFile(vueRoot.resolve("catalog/PackBrowser.vue"), """
                <script setup lang="ts">
                import { ref, computed } from 'vue'

                interface PackEntry {
                  id: string
                  name: string
                  detail: string
                  favorite: boolean
                  canOpen: boolean
                }

                interface PackHost {
                  isAvailable(): boolean
                  toggleFavorite(id: string): string
                  openPack(id: string): boolean
                  close(): void
                }

                const props = defineProps<{
                  initialJson: string
                  host: PackHost
                }>()

                const tabs = ['全部', '收藏']
                const items = ref<PackEntry[]>(JSON.parse(props.initialJson))
                const activeTab = ref(0)
                const query = ref('')

                const filtered = computed(() => {
                  const q = query.value.trim().toLowerCase()
                  return items.value.filter(item => {
                    if (activeTab.value === 1 && !item.favorite) return false
                    if (q && !item.name.toLowerCase().includes(q)) return false
                    return true
                  })
                })

                function onToggle(id: string) {
                  items.value = JSON.parse(props.host.toggleFavorite(id))
                }

                function onOpen(id: string) {
                  props.host.openPack(id)
                }

                function onClose() {
                  props.host.close()
                }
                </script>

                <template>
                  <hub theme="soft">
                    <div direction="row">
                      <label role="heading">资源包</label>
                      <button @click="onClose">关闭</button>
                    </div>
                    <div direction="row">
                      <tabs id="filter" :items="tabs" :selected="activeTab" @select="activeTab = $event" />
                      <input id="search" v-model="query" />
                    </div>
                    <grid id="cards">
                      <tool-card
                        v-for="item in filtered"
                        :key="item.name"
                        :id="item.id"
                        :name="item.name"
                        :detail="item.detail"
                        :pinned="item.favorite"
                        :can-open="item.canOpen && props.host.isAvailable()"
                        @open="onOpen(item.id)"
                        @toggle="onToggle(item.id)"
                      />
                      <label v-if="!filtered.length">暂无匹配</label>
                    </grid>
                  </hub>
                </template>
                """);
    }

    private void writeConsumerRunner(Path target) throws IOException {
        writeFile(target, """
                package com.example.thirdparty;

                import com.example.thirdparty.ui.GameWidgetsAotScene;
                import com.example.thirdparty.ui.GlassAotScene;
                import com.example.thirdparty.ui.SamplePresetAotScene;
                import com.example.thirdparty.ui.StyledCardAotScene;
                import com.example.thirdparty.ui.catalog.PackBrowserAotScene;
                import dev.hiore.components.ComponentContext;
                import dev.hiore.components.ComponentTree;
                import dev.hiore.components.OreTextField;
                import dev.hiore.components.OreSurface;
                import dev.hiore.components.platform.IClipboard;
                import dev.hiore.components.platform.IGameObjectRenderer;
                import dev.hiore.components.platform.IKeybindBridge;
                import dev.hiore.components.platform.IModelPreviewHandle;
                import dev.hiore.components.platform.ISoundPlayer;
                import dev.hiore.components.platform.ITextMeasurer;
                import dev.hiore.components.platform.ITextSource;
                import dev.hiore.components.platform.ITimeSource;
                import dev.hiore.components.platform.TextMetrics;
                import dev.hiore.core.geom.Rect2f;
                import dev.hiore.theme.OreTheme;
                import dev.hiore.theme.MaterialKey;
                import dev.hiore.theme.Radius;
                import dev.hiore.theme.Space;
                import java.util.List;

                public final class ConsumerRunner {
                    public static void main(String[] args) {
                        SamplePresetAotScene preset = new SamplePresetAotScene();
                        ComponentContext presetCtx = offlineContext(preset.theme());
                        ComponentTree presetTree = preset.scene().instantiate(presetCtx).tree();
                        presetTree.layout(new Rect2f(0f, 0f, 720f, 450f));
                        presetTree.update(0.016f);
                        preset.sync(presetTree);
                        OreTextField nameInput = (OreTextField) preset.control("name");
                        nameInput.setText("HiOre Plugin");
                        presetTree.update(0.016f);
                        preset.sync(presetTree);

                        StyledCardAotScene styled = new StyledCardAotScene();
                        ComponentContext styledCtx = offlineContext(styled.theme());
                        ComponentTree styledTree = styled.scene().instantiate(styledCtx).tree();
                        styledTree.layout(new Rect2f(0f, 0f, 720f, 450f));
                        styledTree.update(0.016f);
                        styled.sync(styledTree);

                        GlassAotScene glass = new GlassAotScene();
                        MaterialKey key = new MaterialKey("my-lake");
                        OreTheme theme = glass.theme().derive().override(Radius.LG, 16)
                                .override(Space.MD, 17).override(Space.SM, 6)
                                .material(key, glass.theme().material(MaterialKey.GLASS)).build();
                        var glassScene = glass.scene(theme);
                        var instance = glassScene.instantiate(offlineContext(glassScene.theme()));
                        instance.tree().layout(new Rect2f(0f, 0f, 720f, 450f));
                        var panel = (OreSurface) instance.root().children().getFirst();
                        var style = panel.panelStyle();
                        if (!glassScene.transparentRoot() || theme.radius(style.radius()) != 16
                                || !style.background().equals(key) || !style.border().name().equals("glass")
                                || !style.shadow().name().equals("floating") || panel.style().padding().top() != 17
                                || panel.style().rowGap() != 6 || glass.labels().size() != 1) {
                            throw new AssertionError("Panel theme tokens lost during AOT");
                        }

                        IGameObjectRenderer.IItemHandle item = new IGameObjectRenderer.IItemHandle() {
                            @Override public boolean isEmpty() { return false; }
                            @Override public int count() { return 1; }
                            @Override public boolean isDamageable() { return false; }
                            @Override public int durability() { return 0; }
                            @Override public int durabilityMax() { return 0; }
                        };
                        IGameObjectRenderer.IFluidHandle fluid = new IGameObjectRenderer.IFluidHandle() { };
                        IGameObjectRenderer.IEntityHandle entity = new IGameObjectRenderer.IEntityHandle() { };
                        IModelPreviewHandle model = new IModelPreviewHandle() {
                            @Override public String key() { return "demo:model"; }
                            @Override public boolean isReady() { return false; }
                        };
                        GameWidgetsAotScene game = new GameWidgetsAotScene(item, List.of(item), fluid, entity, model, 0.5f);
                        ComponentContext gameCtx = offlineContext(game.theme());
                        ComponentTree gameTree = game.scene().instantiate(gameCtx).tree();
                        gameTree.layout(new Rect2f(0f, 0f, 720f, 450f));
                        gameTree.update(0.016f);
                        game.sync(gameTree);

                        String json = "[{\\"id\\":\\"p1\\",\\"name\\":\\"Alpha\\",\\"detail\\":\\"OK\\",\\"favorite\\":false,\\"canOpen\\":true}]";
                        var host = new PackBrowserAotScene.PackHost() {
                            boolean available = true;
                            String opened;

                            @Override
                            public boolean isAvailable() {
                                return available;
                            }

                            @Override
                            public String toggleFavorite(String id) {
                                if (!"p1".equals(id)) throw new AssertionError(id);
                                return json.replace("p1", "p2");
                            }

                            @Override
                            public boolean openPack(String id) {
                                opened = id;
                                return true;
                            }

                            @Override
                            public void close() {
                            }
                        };
                        PackBrowserAotScene browser = new PackBrowserAotScene(json, host);
                        if (!"catalog/PackBrowser.vue".equals(browser.sourceFile())) {
                            throw new AssertionError(browser.sourceFile());
                        }
                        ComponentContext browserCtx = offlineContext(browser.theme());
                        ComponentTree browserTree = browser.scene().instantiate(browserCtx).tree();
                        browserTree.layout(new Rect2f(0f, 0f, 720f, 450f));
                        browserTree.update(0.016f);
                        browser.sync(browserTree);
                        var original = browser.cardFor("Alpha");
                        host.available = false;
                        browser.sync(browserTree);
                        browser.openCard("Alpha");
                        if (original.isEnabled() || host.opened != null) {
                            throw new AssertionError("External availability change was skipped");
                        }
                        host.available = true;
                        browser.toggleCard("Alpha");
                        browser.openCard("Alpha");
                        if (original == browser.cardFor("Alpha") || original.isEnabled() || !"p2".equals(host.opened)) {
                            throw new AssertionError("Key reuse retained the old id or launcher");
                        }

                        System.out.println("THIRD_PARTY_AOT_OK");
                    }

                    private static ComponentContext offlineContext(OreTheme theme) {
                        ITextSource textSource = text -> text.key();
                        ITextMeasurer measurer = (text, role, maxWidth) -> {
                            String raw = text == null ? "" : text.key();
                            int lineHeight = theme.type(role).lineHeight();
                            return new TextMetrics(raw.length() * 6, lineHeight, lineHeight, 1,
                                    Math.max(1, lineHeight - 2), List.of(raw));
                        };
                        IClipboard clipboard = new IClipboard() {
                            private String value = "";

                            @Override
                            public String get() {
                                return value;
                            }

                            @Override
                            public void set(String text) {
                                value = text == null ? "" : text;
                            }
                        };
                        ISoundPlayer sound = (role, v, p) -> { };
                        IKeybindBridge keybind = new IKeybindBridge() {
                            @Override
                            public String displayName(int keyCode) {
                                return Integer.toString(keyCode);
                            }

                            @Override
                            public boolean conflicts(int a, int b) {
                                return a == b;
                            }
                        };
                        ITimeSource time = () -> 0.016f;
                        return new ComponentContext(theme, textSource, measurer, clipboard, sound, keybind, time, null);
                    }
                }
                """);
    }

    private void writeFile(Path path, String content) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, content, StandardCharsets.UTF_8);
    }
}
