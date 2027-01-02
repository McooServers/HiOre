// Build an independent consumer from the actual snippets, outside HiOre's composite build.
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')

const root = path.resolve(__dirname, '..')
const project = path.join(root, 'build', 'readme-consumer')
const readme = fs.readFileSync(path.join(root, 'README.md'), 'utf8').replaceAll('\r\n', '\n')
const versions = Object.fromEntries(fs.readFileSync(path.join(root, 'gradle.properties'), 'utf8')
  .split(/\r?\n/).filter(line => /^[a-z_]+=/.test(line)).map(line => line.split('=')))
function snippet(language, contains) {
  const matches = [...readme.matchAll(/^```(\w+)\n([\s\S]*?)^```$/gm)]
    .filter(([, lang, body]) => lang === language && body.includes(contains))
  assert.equal(matches.length, 1, 'Expected one README snippet for ' + contains)
  return matches[0][2]
}
function write(name, body) {
  const file = path.join(project, name)
  fs.mkdirSync(path.dirname(file), { recursive: true })
  fs.writeFileSync(file, body)
}

const plugin = snippet('groovy', 'dev.hiore.vue')
const dependencies = snippet('groovy', 'dev.hiore:hiore-adapter-')
const meta = JSON.parse(snippet('json', '"depends"'))
const client = snippet('java', 'HiOreModCatalog.registerLauncher')
assert.ok(plugin.includes("version '" + versions.loom_version + "'"))
assert.ok(plugin.includes("version '" + versions.mod_version + "'"))
assert.ok(dependencies.includes('hiore-adapter-262:' + versions.mod_version))
assert.equal(meta.depends.hiore, '>=' + versions.mod_version)
assert.equal(meta.depends.minecraft, '~' + versions.minecraft_version)
assert.equal(meta.depends.fabricloader, '>=' + versions.loader_version)
assert.equal(meta.environment, 'client')
assert.deepEqual(meta.entrypoints.client, ['com.example.mod.ExampleClient'])
assert.ok(meta.description.trim() && client.includes('registerLauncher("' + meta.id + '"'))

// Publish exactly the versioned upgrade instructions tested alongside the examples.
const heading = '## ' + versions.mod_version + ' 更新说明\n'
const sections = readme.split(heading)
assert.equal(sections.length, 2, 'Missing or duplicate release heading: ' + heading)
const notes = sections[1].split(/^## /m, 1)[0].trim()
assert.ok(notes.includes('hiore2.0-' + versions.mod_version + '.jar'), 'Incorrect release jar name')
write('release-notes.txt', notes + '\n')

write('settings.gradle', `pluginManagement {
    repositories {
        mavenLocal()
        maven { name = 'Fabric'; url = 'https://maven.fabricmc.net/' }
        mavenCentral()
        gradlePluginPortal()
    }
}
rootProject.name = 'readme-consumer'
`)
write('build.gradle', `${plugin}
${dependencies}
dependencies {
    minecraft "com.mojang:minecraft:${versions.minecraft_version}"
    implementation "net.fabricmc:fabric-loader:${versions.loader_version}"
    implementation "net.fabricmc.fabric-api:fabric-api:${versions.fabric_version}"
}
tasks.withType(JavaCompile).configureEach {
    options.encoding = 'UTF-8'
    options.compilerArgs += ['-Xlint:all', '-Werror']
}
`)
write('src/main/resources/fabric.mod.json', JSON.stringify(meta, null, 2))
write('src/client/java/com/example/mod/ExampleClient.java', client)
write('src/client/vue/SampleSettings.vue', snippet('vue', 'function onSave'))
write('src/client/vue/Glass.vue', snippet('vue', 'glass-panel'))
write('src/client/java/com/example/mod/GlassDemo.java', `package com.example.mod;
final class GlassDemo {
    static void open() {
        ${snippet('java', 'GlassAotScene')}
    }
}
`)
write('src/client/java/com/example/mod/ExampleScreen.java', `package com.example.mod;
import dev.hiore.adapter262.HiOreHost;
import dev.hiore.api.SceneSize;
import dev.hiore.components.ControlSize;
import dev.hiore.components.BadgeSeverity;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreBadge;
import dev.hiore.components.layout.*;
import dev.hiore.theme.Space;
import dev.hiore.components.OrePageTurn;
import dev.hiore.components.OreSurface;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.core.anim.Easings;
import dev.hiore.theme.Motion;
import dev.hiore.theme.PageTransition;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.theme.ButtonVariant;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class ExampleScreen extends Screen {
    ExampleScreen() { super(Component.empty()); }
    private void onPrimary() {}
    private HiOreHost mountOverlay() {
        ${snippet('java', 'HiOreHost.mountHud(HudRoot.VIEWPORT')}
        return hud;
    }
    private dev.hiore.components.OrePageTurn windowPages(dev.hiore.components.ComponentContext ctx) {
        ${snippet('java', 'new OrePageTurn(ctx,')}
        return pages;
    }
    private void mountedScene() {
        ${snippet('java', '.widget(ctx ->')}
        ${snippet('java', 'HiOreHost.prepareResources(scene)')}
        warmup.advance(8, java.time.Duration.ofMillis(2));
        warmup.close();
    }
    ${snippet('java', 'HiOreHost.mount(this,')}
}
`)
