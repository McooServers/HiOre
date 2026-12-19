# HiOre

Bedrock OreUI-style UI library for **Minecraft Java Edition 26.2** on Fabric. Client-only. Full documentation: [GitHub Wiki](https://github.com/McooServers/HiOre/wiki).

**Development preview.** The [Vue form example](hiore-official-example/src/vueProbe/Preset.vue) renders native HiOre controls and supports live editing. The released library uses the Java API described below. See the [FAQ](https://github.com/McooServers/HiOre/wiki/FAQ) for preview capabilities and limitations.

## Features

- 32 controls covering atoms, forms, navigation, overlays, scrolling and game objects.
- Build scenes with `SceneBuilder` and mount them with `HiOreHost.mount(screen, scene)`. Open the cross-mod drawer with `host.openModSwitcher(currentId)`.
- Generic 3D model preview (`OreModelPreview`) with free orbit, constant-speed auto orbit and a frozen/orthographic mode; optional chrome hiding for model-only rendering; model parsing and PIP submission stay in the consuming adapter.
- Page layout templates (`PageLayout`): Top Nav, Sidebar, Single Page and Columns — composition factories over existing widgets, not new controls.
- Variable icon grids (8/16/32) with integer-multiple upscale, nearest-neighbour downsample and per-run submission.
- Tabbed page containers with horizontal/vertical strips, icons, closable/addable tabs and scroll overflow.
- Semantic theme tokens (`ColorRole` / `Space` / `SizeToken` / `Radius` / `TypeRole` / `Motion`) with a built-in dark theme.
- Pixel-aligned rendering at GUI scale 1/2/3/Auto, plus an independent `OreGuiScale` override.
- CJK-aware text geometry, measured ink baselines and Chinese IME through a hosted vanilla `EditBox`.
- Declarative layout tree on top of vendored taffy (Flex/Block), with dirty-node recomputation.
- Per-widget fault isolation for update/layout/render/input (including hit testing)/overlay; a failing control is quarantined without stopping the frame.
- Layered overlay stack (content/popup/tooltip/toast/modal), globally unique delayed/wrapping tooltips, auto-expiring bounded toast queue, spatial keyboard navigation and Esc dismissal.
- Built-in `Minecraft Ten` and `HarmonyOS Sans` fonts with runtime hot switching.

## Requirements

| Item | Version |
| :--- | :--- |
| Minecraft Java Edition | 26.2 |
| Fabric Loader | 0.19.3 |
| Fabric API | 0.161.0+26.2 |
| Fabric Loom | 1.19.4 (`net.fabricmc.fabric-loom`) |
| Java | 25 (toolchain) |

No Yarn or Mojang mappings are used: 26.2 ships unobfuscated, so there is no `mappings` configuration.

## Modules

| Module | Role |
| :--- | :--- |
| `hiore-core` | Pure Java primitives, zero third-party dependencies |
| `hiore-layout` | taffy-java bridge, layout tree, viewport clamp |
| `hiore-theme` | Semantic tokens and built-in dark theme |
| `hiore-components` | Widgets, scene DSL, focus/overlay managers, platform interfaces |
| `hiore-adapter-262` | The only module allowed to reference Minecraft 26.2 / Fabric |
| `hiore-official-example` | Official example and showcase mod |
| `hiore-consumer-test` | Compile-time consumer of the public API (CI guard) |

## Using in another mod

### Source / Maven

`hiore-adapter-262` is the only runtime (Fabric mod) artifact; the four pure-Java modules are transitive API dependencies. In a Fabric Loom project use `modImplementation` for the adapter (use `modApi` if your own public API exposes HiOre types):

```groovy
repositories {
    mavenLocal()
    maven { name = 'Fabric'; url = 'https://maven.fabricmc.net/' }
}

dependencies {
    modImplementation "dev.hiore:hiore-adapter-262:26.56.79+26.2"
}
```

Non-Loom builds can use `implementation` for compile-time access and must place the adapter jar on the mod classpath at runtime. `./gradlew publishToMavenLocal` publishes all five artifacts.

### Drop-in mod

For drop-in installation, download `hiore-26.56.79+26.2.jar` from GitHub Releases and place it in `mods/`; it bundles the adapter and the four pure-Java modules and is the single source of the library. The showcase mod is published as `HiOreOfficialExample+<short-commit>-26.2.jar` (for example, `HiOreOfficialExample+517e533-26.2.jar`); it is a small add-on that demonstrates all controls and **requires the HiOre drop-in mod above** (it declares a dependency on `hiore` and bundles no modules, so the two never duplicate classes).

Declare a scene and mount it onto any screen (one call, centred, input included):

```java
@Override
protected void init() {
    HiOreHost.mount(this, SceneBuilder.create(SceneSize.MEDIUM)
            .label("Hello HiOre")
            .button("Primary", ButtonVariant.PRIMARY, ControlSize.MD, this::onPrimary)
            .toggle(true)
            .slider(0.5f)
            .textField("type here")
            .build());
}
```

> Mount once per screen: repeated calls on the same screen reuse the existing host. Both the tick and the remove hook rebind automatically after a window resize. Call `unmount()` explicitly only when you need early or deterministic teardown.

Use `OreScene` and `OreCanvas` for platform-independent scene construction. For custom drawing, use `OreCustomRender` on `OreSurface`.

**Token-based styling** supports `iconButton(OreIcons.MENU, SizeToken.ICON_LG, action)`, `fitMargin(Space.SM)` and `box(SizeToken, SizeToken, content)`. For a texture button, override `AssetKey.ICON_BUTTON_TEXTURE` in the scene theme with your namespaced PNG path and pass that key in place of the icon. Existing numeric and string signatures remain available.

`hiore-official-example` renders `HiOreComponentShowcaseScreen` (24 pages, 32 controls, component names labelled) and `HiOreSceneDemoScreen` (one-call declarative mount). Run with `./gradlew :hiore-official-example:runClient`; `Esc` returns to the title screen and `F8` reopens the showcase.

## Build

Requires JDK 25. The Gradle 9.8.2 wrapper is included.

```bash
./gradlew --no-daemon --console=plain build
./gradlew --no-daemon --console=plain check
./gradlew --no-daemon --console=plain publishToMavenLocal
./gradlew --no-daemon --console=plain :hiore-official-example:runClient
```

Run `./gradlew check` for architecture, API compatibility, unit and layout budget checks. Each module writes its test report to `build/reports/tests/test/index.html`.

## License and disclaimer

LGPL-3.0-only. See [LICENSE](LICENSE). Vendored taffy code remains under its original MIT license (see `hiore-layout/TAFFY_LICENSE.txt`). Bundled fonts are noted in [NOTICE](NOTICE). Downstream publishers must include LICENSE and NOTICE in their artifacts; this project's Maven jars already embed both and declare the license in the POM.

This project is not affiliated with, endorsed by, or sponsored by Mojang Studios or Microsoft. Minecraft is a trademark of Mojang Studios. Release artifacts do not bundle Bedrock Edition assets. Local/self-use builds may reference local game resources for visual comparison; any extracted assets must be excluded from published artifacts and replaced before distribution. Release visuals are original or used under a permissive license.