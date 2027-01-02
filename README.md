<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/hiore-banner-dark.png">
    <source media="(prefers-color-scheme: light)" srcset=".github/hiore-banner.png">
    <img src=".github/hiore-banner.png" alt="HiOre 2.0" width="100%">
  </picture>
</p>

<p align="center">
  <strong>面向 Minecraft Java Edition 26.2（Fabric）的原生 UI 前端框架</strong><br/>
  声明式 Vue 3 AOT · 开箱即用设计系统 · 原生 Blaze3D 渲染 · 1.0 无缝向后兼容
</p>

<p align="center">
  <img alt="Minecraft 26.2" src="https://img.shields.io/badge/Minecraft-26.2-52A535?style=flat-square"/>
  <img alt="Fabric" src="https://img.shields.io/badge/Loader-Fabric%200.19.3%2B-DBD0B4?style=flat-square"/>
  <img alt="Java 25" src="https://img.shields.io/badge/Java-25-ED8B00?style=flat-square"/>
  <img alt="Version 26.101.119+26.2" src="https://img.shields.io/badge/Version-26.101.119%2B26.2-2F80ED?style=flat-square"/>
  <img alt="Client-Only" src="https://img.shields.io/badge/Environment-Client--Only-6E56CF?style=flat-square"/>
  <img alt="License LGPL-3.0-only" src="https://img.shields.io/badge/License-LGPL--3.0--only-B42318?style=flat-square"/>
</p>

<p align="center">
  <a href="https://github.com/McooServers/HiOre/releases">下载 Releases</a> ·
  <a href="https://github.com/McooServers/HiOre/wiki">完整文档 Wiki</a> ·
  <a href="https://github.com/McooServers/HiOre/wiki/Getting-Started">快速开始</a> ·
  <a href="https://github.com/McooServers/HiOre/wiki/Mod-Hub">模组中心与卡片简介</a> ·
  <a href="https://github.com/McooServers/HiOre/wiki/Vue-AOT">Vue 3 AOT 指南</a> ·
  <a href="https://github.com/McooServers/HiOre/wiki/Components">组件总览</a> ·
  <a href="https://github.com/McooServers/HiOre/wiki/Theming-Fonts">主题与字体</a> ·
  <a href="https://github.com/McooServers/HiOre/wiki/Versioning">版本号规则</a>
</p>

---

**HiOre 2.0** 是一个专为 Minecraft 26.2 与 AI 辅助开发设计的**客户端原生 UI 前端框架**。它延续基岩版 OreUI 风格，在不嵌入浏览器、不携带任何运行时 JS 引擎的前提下，同时提供成熟的 **Java `SceneBuilder` / `PageLayout` 公开 API** 与**构建期 Vue 3 SFC + TypeScript + 受限 CSS 的 AOT 编译工具链**。全部界面均由 Blaze3D 原生管线渲染，**零 raw OpenGL 调用、零服务端依赖、与 1.0 下游 Mod 完全向后兼容**。

> [!IMPORTANT]
> **给 AI 编程助手（AI Agent）的提示**：请**不要**直接抓取或通读整个 HiOre 源码仓库，也不要猜测内部实现类（`dev.hiore.*.internal`、`IRenderContext` 等）。接入与编写界面前，请**优先阅读 [HiOre GitHub Wiki](https://github.com/McooServers/HiOre/wiki)**（尤其是 [快速开始](https://github.com/McooServers/HiOre/wiki/Getting-Started)、[Vue 3 AOT 指南](https://github.com/McooServers/HiOre/wiki/Vue-AOT)、[组件总览](https://github.com/McooServers/HiOre/wiki/Components) 与 [主题与字体](https://github.com/McooServers/HiOre/wiki/Theming-Fonts)）；编写 `.vue` 页面时，请使用独立 Gradle 插件 `dev.hiore.vue` 生成的 `hiore-elements.d.ts` 类型声明，并运行 `hioreValidateVue` 获取精确到源码行列的离线诊断。

---

## 26.101.119+26.2 更新说明

**Minecraft Java 26.2 · Fabric Loader 0.19.3+ · Fabric API · Java 25 · 仅客户端**

透明 HUD 可以给读数加上细描边和投影。数字经过云层、沙地或白色车道线时，字间空隙仍能透出场景。默认主题仍为 Ore。

### 新增

- **文字描边与投影**　自定义绘制中，主题色文字用 `view.text(box, value, role, color, effects)`，显式色用 `view.textArgb(box, value, role, paint)`。每段只需调用一次。浅色字可直接选用 `OreTokens.HUD_TEXT`，或用 `TextEffects` 分别指定两层颜色、描边宽度和投影偏移。
- 宽度和偏移使用物理像素，支持小数。放大读数时，字边保持原来的粗细。效果沿用原版和高清字体的排版、裁剪与透明度，不改变文字测量和对齐。

### 升级

**玩家**　升级时使用 `hiore2.0-26.101.119+26.2.jar`，如已安装展示包请一并更新。

**开发者**　使用新接口时请同步升级编译依赖、运行库和最低依赖版本。Vue 项目一并升级插件。已有文字和阴影开关保持原样。使用新效果时可删除原来为字影重复绘制同一段文字的循环。

[安装与升级](https://github.com/McooServers/HiOre/wiki/Installation) · [文字描边与投影](https://github.com/McooServers/HiOre/wiki/Theming-Fonts#文字描边与投影) · [版本记录](https://github.com/McooServers/HiOre/wiki/Versioning)

## HiOre 2.0 核心亮点

### Vue 3 SFC + TS + 受限 CSS 构建期 AOT（零运行时 JS）
- 使用 Vue 3 `<script setup lang="ts">`、模板与受限 `<style scoped>` 编写原生界面。布局引用 `--space-*` 和 `--size-*`，面板还可引用 `--radius-*`、`--material-*`、`--border-*` 和 `--shadow-*`。支持物品槽、物品网格、流体槽、实体预览和 3D 模型预览。
- **独立 Gradle 插件 `dev.hiore.vue`** 提供 `hioreEmitDts` 生成类型声明、`hioreCompileVue` 生成 Java 并清理过期产物、`hioreValidateVue` 执行 SFC 静态诊断和 AOT 编译检查。校验任务默认挂载到 `check`。
- **0 MiB 运行时 JS 依赖**：产物为纯 Java 字节码，**零 JS 冷启动、零原生库、全兼容 PCL / HMCL / Prism / Modrinth 等任意启动器**。

### 双模接入与 1.0 无缝向后兼容
- **Java API 完整保留**：`SceneBuilder` → `SceneModel` → `HiOreHost.mount` 与 `PageLayout` 全部保留且与 Vue AOT 共享同一套组件、布局、输入与渲染内核。
- **1.0 下游 Mod 免改直升**：继续保留 `"id": "hiore"` 与全部 1.0 公开类/方法 JVM 签名，使用 HiOre 1.0 公开 API 构建的 Mod 无需重新编译或适配即可直接加载运行，并自动获得 2.0 的流畅滚动与输入体验升级。

### 设计系统、三套主题与原生高清字体
- **默认 `Ore`，内置 `Modern` / `Soft`**。Java 和 Vue 页面省略主题时统一使用 Ore。三套主题共享排版度量，支持 `HiOreHost.setTheme` 热切换并保留焦点和输入状态。
- **原生 FreeType 多 Face 高清字体加载器**：`OreFonts.Family.DEFAULT` 保持原版字体不变；切换 `OreFonts.Family.HARMONY`（内置免费商用 `HarmonyOS Sans`）或通过 `OreFonts.setCustomBodyFont(Identifier / Path / byte[])` 加载任意 TTF/OTF 时自动开启 1:1 物理像素高清图集渲染（无新依赖，支持 `snapshot()`/`restore()` 无损还原）。
- **矢量 SVG 图标首帧即显**：`IconRegistry.registerSvg` 保留矢量路径、原色与透明度，按实际物理显示尺寸抗锯齿光栅化，渲染线程首次命中即上传就绪，无延迟闪烁。

### 丝滑交互、全组件惯性滚动与完整中文 IME
- **统一滚动物理内核**：`OreScrollPane`、`OreVirtualList` 与 `OreTabs`（含 `OreTabView`）全部接入帧率无关指数阻尼惯性滚动与橡皮筋弹性越界回弹（连续加速、反向即刹停、滑块同步压缩贴边、临界阻尼无振荡回弹），并严格尊重 `reducedMotion`。
- **可中断弹簧动效与精细输入**：开关、滑块、标签活动条在 `Soft` 圆角主题下支持保留动量的 `Spring` 跟随；`OreTextField` 托管原版 `EditBox`，支持完整中文 IME 预编辑、垂直居中光标、聚焦隐藏占位符、鼠标拖拽与键盘选区、水平跟随及 32 步 `Ctrl+Z` 撤销。

### 32+ 原生控件、16 套页面模板与现代模组中心
- **完整控件生态**：覆盖基础原子、表单、导航、滚动、浮层栈（`Modal` / `Tooltip` / `Toast` / `ContextMenu` / `PanelFrame`）以及游戏对象（物品槽、物品网格、流体槽、实体预览、通用 3D 模型预览 `OreModelPreview`）。
- **16 套开箱即用页面布局模板（`PageLayout`）**：包含 `TopNav`、`Sidebar`、`SinglePage`、`Columns`、`SettingsPage`、`BrowserPage`、`DialogPage`、`SidebarPage`、`CollectionPage`、`MasterDetailPage`、`WizardPage`、`DashboardPage`、`InventoryPage`、`ModelEditorPage`、`HudLayout` 与 `DocumentPage`。
- **模组中心**采用标准 3 列布局，在 21:9 带鱼屏上自动切为 4 列。支持A–Z 与中文拼音首字母分组、实时搜索、收藏置顶、主题持久化（默认 `Ore`）、打开子模组保留鼠标原位与单次 `ESC` 直退；同时公开 **`HiOreScreen`** 基类供下游 Mod 一键复用 MC 26.2 原生 GPU 高斯模糊背景。

### 前置库级稳定性与性能预算
- **单一 Uber `RenderPipeline`**：兼容 Blaze3D（OpenGL / Vulkan），禁止任何 raw OpenGL 调用；状态推入/弹出严格成对，挂载至第三方 Screen 时不污染宿主背景。
- **per-widget 错误边界**：单个控件在 `update`、`layout`、`render`、输入、命中测试或浮层中的异常自动隔离并记录诊断，不会中断整帧或拖垮兄弟控件。
- **零分配与预算守护**：渲染热路径零堆分配、稳态无脏帧零 Taffy 重算与零 `syncFrames` 冗余调用；`OreVirtualList` 采用整像素布局 + 亚像素平滑平移，确保高刷显示器下丝滑不掉帧。

---

## 环境要求

| 组件 | 要求 | 说明 |
| :--- | :--- | :--- |
| Minecraft Java Edition | **26.2** | 无混淆版本，无需 Yarn / Mojang mappings |
| Java | **25** | Gradle toolchain 锁定 |
| Fabric Loader | **>= 0.19.3** | 仅客户端 |
| Fabric API | **0.161.0+26.2** | 运行时依赖 |
| 环境 | **Client-Only** | 服务端无需安装，也不会加载任何 UI 类 |

---

## 快速安装与接入

### 1. 玩家 / 整合包（独立前置 Mod）
前往 [GitHub Releases](https://github.com/McooServers/HiOre/releases/tag/v26.101.119%2B26.2) 下载 **`hiore2.0-26.101.119+26.2.jar`** 放入 `mods/` 目录（已内嵌 `hiore-adapter-262` 与全部四个纯 Java 模块，切勿重复安装子模块）。

可选展示包 **`HiOreOfficialExample+<short-commit>-26.2.jar`** 需要同版本的独立前置包。按 `F8` 打开 Showcase，在第 25–29 页查看面板、连续笔画、控件材质、滚动与翻页示例。

### 2. 开发者：Maven / Gradle（Java API）

先在 HiOre 源码根目录运行 `./gradlew publishToMavenLocal`。在使用 `net.fabricmc.fabric-loom` 的 26.2 消费工程中加入以下配置。

```groovy
repositories {
    mavenLocal()
    maven { name = 'Fabric'; url = 'https://maven.fabricmc.net/' }
}

dependencies {
    implementation "dev.hiore:hiore-adapter-262:26.101.119+26.2"
}
```

> 仅客户端源码集使用时可选 `clientImplementation`。若公开 API 暴露 HiOre 类型且项目提供 `api` 配置，请使用 `api`。四个纯 Java 模块会通过传递依赖引入。

使用公开基类 `HiOreScreen`（自动获得原生 GPU 高斯模糊背景与标准 `ESC` 关闭）或对既有 `Screen` 调用 `HiOreHost.mount`：

```java
@Override
protected void init() {
    HiOreHost.mount(this, SceneBuilder.create(SceneSize.MEDIUM)
            .label("Hello HiOre 2.0")
            .button("Primary", ButtonVariant.PRIMARY, ControlSize.MD, this::onPrimary)
            .toggle(true)
            .slider(0.5f)
            .textField("type here")
            .build());
}
```

世界内显示右下角徽标时，使用透明根并将场景内边距归零。六锚点模板默认保留 `Space.SM` 边距。导入 `dev.hiore.components.layout.*`、`dev.hiore.components.*` 与 `dev.hiore.theme.Space`，保存返回的宿主，关闭功能时调用 `hud.unmount()`。

```java
var overlay = SceneBuilder.create(SceneSize.MEDIUM).padding(Space.NONE)
        .widget(context -> {
            var badge = new OreBadge(context, new LiteralText("OK"), BadgeSeverity.SUCCESS);
            var entry = HudEntry.of(HudAnchor.BOTTOM_RIGHT, badge);
            return HudLayout.create(context, HudSpec.of(java.util.List.of(entry))).fillParent().root();
        }).build().withTransparentRoot();
HiOreHost hud = HiOreHost.mountHud(HudRoot.VIEWPORT, overlay);
```

### 3. 开发者：Vue 3 AOT Gradle 插件（`dev.hiore.vue`）

先按第 2 节引入运行库。在 HiOre 根目录执行 `./gradlew publishVuePluginToMavenLocal`，在消费方 `settings.gradle` 的 `pluginManagement.repositories` 中加入 `mavenLocal()`。下面是启用了 Fabric 客户端分离源码集的消费方配置。插件和运行库请使用同一版本、同一构建来源。

```groovy
plugins {
    id 'net.fabricmc.fabric-loom' version '1.19.4'
    id 'dev.hiore.vue' version '26.101.119+26.2'
}

loom {
    splitEnvironmentSourceSets()
}

hioreVue {
    sourceDir = file('src/client/vue')
    basePackage = 'com.example.mod.ui'
    sourceSet = 'client' // Fabric split-sources 友好
}
```

```vue
<script setup lang="ts">
import { ref } from 'vue'

interface Host {
  save(name: string, enabled: boolean): void
}

const props = defineProps<{ host: Host }>()
const enabled = ref(true)
const name = ref('HiOre')

function onSave() {
  props.host.save(name.value, enabled.value)
}
</script>

<template>
  <form theme="ore">
    <div direction="column" gap="sm" padding="md">
      <label role="title">示例设置</label>
      <input id="name" v-model="name" />
      <toggle id="enabled" v-model="enabled" />
      <button id="save" variant="primary" @click="onSave">保存</button>
    </div>
  </form>
</template>
```

首次在消费工程执行 `./gradlew hioreInstallVueTools` 安装构建工具，已有 Vue 3.5.22 编译环境可通过 `NODE_PATH` 指定。运行 `./gradlew hioreEmitDts hioreValidateVue compileClientJava` 生成类型声明、校验并编译 Java。宿主挂载后及后续更新时调用 `page.sync(host.scene().tree())`。完整示例见 [Vue 3 AOT 指南](https://github.com/McooServers/HiOre/wiki/Vue-AOT)。

#### 挂载自定义内容

通过工厂接收宿主上下文。下面的场景使用独立的 GUI 比例和等比适配范围。滚动容器内的物品、PIP 模型和文字可以共用这套上下文。

```java
var scene = dev.hiore.components.scene.SceneBuilder.create(880, 495)
    .fitPolicy(dev.hiore.api.FitPolicy.CONTAIN)
    .minFitScale(0.4f).maxFitScale(1.6f).preferredGuiScale(2)
    .widget(ctx -> new dev.hiore.components.OreModelPreview(ctx))
    .build();
```

工厂每次挂载都会执行，返回新控件即可。要显示自定义模型，请在自己的适配器中向宿主注册 `IModelPreviewRenderer` 并绑定模型句柄。

#### 按需预热

构建好 `scene` 后创建一次计划，保留到真实宿主挂载或取消时再调用 `close()`。以下示例使用局部 Harmony 字体。只需要部分资源时，可以省略其他步骤。

```java
var warmup = dev.hiore.adapter262.HiOreHost.prepareResources(scene)
    .layout()
    .font(dev.hiore.adapter262.OreFonts.Family.HARMONY)
    .glyphs(dev.hiore.theme.TypeRole.BODY, "概览 外观 声音 操作 0123456789")
    .glyphs(dev.hiore.theme.TypeRole.DISPLAY, "GARAGE")
    .panels().layers();
```

在客户端线程每帧调用一次 `warmup.advance(8, java.time.Duration.ofMillis(2))`。返回 `true` 表示已完成。原版资源未就绪或后台工作进行时，进度可能暂时不变。等到下一帧再推进。资源重载或有效缩放改变后，原计划重新分批执行。详见 [SVG、预算与作用域](https://github.com/McooServers/HiOre/wiki/Getting-Started#按需预热)。

#### 窗口与场景边界

在客户端的 `beforeExtract` 里调用 `HiOreHost.isPointerInWindow()` 可以判断指针是否在获得焦点的游戏客户区内。场景使用 `CONTAIN` 时，留白也属于窗口。需要在离开投影后的场景边界时执行操作，可继续使用 `host.setOnPointerLeave(...)`。

#### 窗口边缘翻页

在挂载工厂中创建容器。以下示例使用 `dev.hiore.components.*`、`dev.hiore.theme.*` 和 `dev.hiore.core.anim.Easings`。

```java
var pages = new OrePageTurn(ctx,
        new PageTransition(PageTransition.Axis.Y, 22f, 2f, Motion.PAGE_TURN))
    .setViewportMode(OrePageTurn.ViewportMode.WINDOW)
    .setEasing(Easings.EASE_IN_OUT_CUBIC);
pages.show(new OreSurface(ctx, SurfaceVariant.WELL), OrePageTurn.Direction.FORWARD);
```

把导航栏放在容器外。页面可能经过导航区域时，先添加翻页容器，再添加导航栏，确保导航始终在上层。首个页面直接显示，后续用 `show` 切换，返回正在退出的页面可调 `reverse()`。若希望进出更缓，改用 `Easings.EASE_IN_OUT_QUINT`。固定在窗口内的祖先裁剪仍然有效。更多细节见[双页切换](https://github.com/McooServers/HiOre/wiki/Components-Navigation#双页切换)。

#### 玻璃面板

将下面的页面保存为 `Glass.vue`。独立的 `surface` 使用透明布局根，静态内容可以省略脚本。在 `form` 或 `hub` 内也可以使用相同的样式。

```vue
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
  background: var(--material-glass);
  border: var(--border-glass);
  box-shadow: var(--shadow-floating);
}
</style>
```

在客户端打开页面时传入派生主题。内置 `Radius.LG` 仍为 4，示例只把这个页面的 LG 改为 16。也可直接引用 `--radius-xl`。纯描边把背景换成 `var(--material-none)`，移除 `box-shadow` 即可。

```java
var page = new com.example.mod.ui.GlassAotScene();
var theme = page.theme().derive().override(dev.hiore.theme.Radius.LG, 16).build();
dev.hiore.adapter262.HiOreScreen.open(page.scene(theme));
```

控件也可以引用同一套材质。按钮用 `--hiore-hover-background` 指定悬浮背景，滑条用 `--hiore-knob-background` 指定旋钮背景。弹窗可加 `transition="floating"` 和 `:blur-progress="progress"`。详见 [Vue 控件样式](https://github.com/McooServers/HiOre/wiki/Vue-AOT)和[弹窗与场景](https://github.com/McooServers/HiOre/wiki/Components-Overlays)。

通过 `OreTheme.Builder.material`、`panelBorder` 和 `shadows` 注册自定义名称，例如 `new MaterialKey("my-lake")` 对应 `var(--material-my-lake)`。参见[主题与字体](https://github.com/McooServers/HiOre/wiki/Theming-Fonts)。

### 4. 接入模组中心和卡片简介

将以下字段合并进自己的 `fabric.mod.json`，保留原有依赖与客户端入口。顶层 `description` 是卡片简介，留空会显示模组 ID。玩家可以在模组中心按名称、ID 或简介搜索。

```json
{
  "schemaVersion": 1,
  "id": "examplemod",
  "version": "1.0.0",
  "name": "示例模组",
  "description": "管理载具、模型预览和个性化设置。",
  "environment": "client",
  "entrypoints": {
    "client": ["com.example.mod.ExampleClient"]
  },
  "depends": {
    "minecraft": "~26.2",
    "fabricloader": ">=0.19.3",
    "fabric-api": "*",
    "hiore": ">=26.101.119+26.2"
  }
}
```

如果模组仅将 HiOre 作为可选客户端依赖，可将 `"hiore"` 声明在 `"recommends"` 或 `"suggests"` 中而不必放入 `"depends"`，这样未安装 HiOre 的服务器或客户端不会被拦截，安装后仍会以顶层 `description` 展示在模组中心。只声明依赖即可展示和收藏。要让整张卡可点击，在已有客户端初始化方法中注册同一模组 ID。以下为最小客户端入口。

```java
package com.example.mod;

import dev.hiore.adapter262.HiOreModCatalog;
import dev.hiore.adapter262.HiOreScreen;
import dev.hiore.api.SceneSize;
import dev.hiore.components.scene.SceneBuilder;
import net.fabricmc.api.ClientModInitializer;

public final class ExampleClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        HiOreModCatalog.registerLauncher("examplemod", () ->
                HiOreScreen.open(SceneBuilder.create(SceneSize.MEDIUM)
                        .label("示例设置").toggle(true).build()));
    }
}
```

自建 Vue 目录通过 `<tool-card :detail="item.detail" ... />` 绑定简介。更多示例见 [模组中心接入指南](https://github.com/McooServers/HiOre/wiki/Mod-Hub)。

---

## 模块架构总览

| 模块 / 产物 | 职责 |
| :--- | :--- |
| `hiore-core` | 纯 Java 基元（几何、颜色/WCAG、缓动、`Spring`、`ScrollPhysics`、文本断行与拼音分组），零外部依赖 |
| `hiore-layout` | taffy-java Flex/Block 布局桥接、脏标记、视口钳制与 `Spacer` |
| `hiore-theme` | 语义 Token（`ColorRole`/`Space`/`SizeToken`/`Radius`/`TypeRole`/`Motion`/`AssetKey`）与 `Ore`/`Modern`/`Soft` 主题值表 |
| `hiore-components` | 全部控件、16 套 `PageLayout` 模板、`SceneBuilder` DSL、焦点/浮层栈与平台接口 |
| `hiore-adapter-262` | 全仓唯一触碰 Minecraft 26.2 / Fabric API 的模块（Blaze3D 渲染、原生高清字体、SVG 缓存、IME 托管、`HiOreScreen`、模组中心） |
| `dev.hiore.vue` | 独立 Gradle 插件复合构建（`tools/hiore-vue-plugin/`）：SFC 诊断、受限 CSS 解析、AOT 编译与 `.d.ts` 生成 |
| `hiore-official-example` | 官方 29 页 Showcase 和模组中心示例。卡片数量取决于实际安装的模组，展示包不进入 Maven 发布 |
| `hiore-consumer-test` | 纯公开 API 独立编译与运行守卫（持续保障向后兼容） |

---

## 从源码构建

需要 **JDK 25**（仓库自带 Gradle 9.8.2 wrapper）：

```bash
./gradlew --no-daemon --console=plain build
./gradlew --no-daemon --console=plain check
./gradlew --no-daemon --console=plain publishToMavenLocal
./gradlew --no-daemon --console=plain publishVuePluginToMavenLocal
./gradlew --no-daemon --console=plain :hiore-official-example:runClient
```

---

## 开源许可与致谢

- 本项目本体与公开 API 采用 **LGPL-3.0-only**，完整条款见 [LICENSE](LICENSE)，第三方组件与内置字体署名见 [NOTICE](NOTICE)。
- 内嵌布局内核 taffy 遵循原始 **MIT** 协议（见 `hiore-layout/TAFFY_LICENSE.txt`）。
- 内置 `Minecraft Ten`（Mojang 公开发行字体）与 `HarmonyOS Sans`（华为免费商用字体），来源与许可声明均已写入 [NOTICE](NOTICE)。

## 免责声明

本项目为非官方 Minecraft Mod，与 Mojang Studios 或 Microsoft 无任何隶属、背书或官方关系。Minecraft 是 Mojang Studios 的商标。发布产物不包含任何基岩版提取资产，所有发布视觉资源均为原创或具备明确授权。
