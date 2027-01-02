package dev.hiore.adapter262;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.OreModSwitcherDrawer;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.layout.HudRoot;
import dev.hiore.components.layout.HudSnapshot;
import dev.hiore.core.geom.SceneTransform;
import dev.hiore.theme.LayerTransition;
import dev.hiore.components.platform.IInputSink;
import dev.hiore.components.scene.SceneInstance;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.theme.OreTheme;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/**
 * One-call host for a {@link SceneModel} (P26-2 / ADR-26). It wires the platform implementations,
 * centres the scene, drives layout/update before extract, dispatches input to the component tree and
 * detaches itself when the screen is removed. Both the per-frame tick and the remove hook are
 * re-bound by the global {@code BEFORE_INIT/AFTER_INIT} listeners because Fabric rebuilds the
 * screen event instances on every resize (R17/R22).
 */
public final class HiOreHost {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-adapter");
    private static HiOreHost[] hudHosts = new HiOreHost[0];
    static final HudRegistry HUD = new HudRegistry(net.minecraft.util.Util::getMillis);
    private static boolean sharingHudFrame;
    private static boolean capturedHudFrame;
    private static final HostTable<Screen, HiOreHost> MOUNTED = new HostTable<>();

    static {
        ScreenEvents.BEFORE_INIT.register((client, screen, width, height) -> {
            for (HiOreHost host : MOUNTED.snapshot()) {
                if (host.screen == screen) {
                    host.onBeforeInit();
                }
            }
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            for (HiOreHost host : MOUNTED.snapshot()) {
                if (host.screen == screen && host.onAfterInit()) {
                    host.prepare(false);
                    LOG.info("[hiore] scene host rebound after resize {}x{}", width, height);
                }
            }
        });
    }

    private final Screen screen;
    private final SceneInstance scene;
    private final OreFabricScreenHost fabricHost;
    private final Fabric26GameObjectRenderer gameObjects;
    private final float sceneWidth;
    private final float sceneHeight;
    private final SceneTickDriver driver;
    private final boolean contain;
    private int preferredGuiScale;
    private final IntSupplier hudScale;
    private final boolean viewportRoot;
    private final HudRegistry.View hudView;
    private Consumer<HudSnapshot> beforeHudLayout;
    private final ComponentContext context;
    private final HostLifecycle lifecycle = new HostLifecycle();
    private final ScreenHookBinding hooks = new ScreenHookBinding();

    private HiOreHost(Screen screen, SceneInstance scene, OreFabricScreenHost fabricHost,
                      Fabric26GameObjectRenderer gameObjects, float sceneWidth, float sceneHeight,
                      SceneTickDriver driver, boolean contain, int preferredGuiScale,
                      ComponentContext context, boolean viewportRoot, Consumer<HudSnapshot> beforeHudLayout) {
        this.screen = screen;
        this.scene = scene;
        this.fabricHost = fabricHost;
        this.gameObjects = gameObjects;
        this.sceneWidth = sceneWidth;
        this.sceneHeight = sceneHeight;
        this.driver = driver;
        this.contain = contain;
        this.preferredGuiScale = preferredGuiScale;
        this.hudScale = screen == null ? () -> OreGuiScale.resolve(this.preferredGuiScale) : null;
        this.context = context;
        this.viewportRoot = viewportRoot;
        this.beforeHudLayout = beforeHudLayout;
        this.hudView = beforeHudLayout == null ? null : HUD.new View();
    }

    /** Plan client-side warmup without instantiating the scene or attaching an input/render host. */
    public static ResourcePreparation prepareResources(SceneModel scene) {
        return new ResourcePreparation(scene);
    }

    public static HiOreHost mount(Screen screen, SceneModel scene) {
        return mount(screen, scene, scene.theme(), null);
    }

    public static HiOreHost mount(Screen screen, SceneModel scene, OreTheme theme) {
        return mount(screen, scene, theme, null);
    }

    /**
     * Mounts a scene and installs the consumer's model renderer. The renderer is the only bridge
     * for {@link dev.hiore.components.OreModelPreview}: HiOre never parses model formats itself.
     */
    public static HiOreHost mount(Screen screen, SceneModel scene,
                                  IModelPreviewRenderer modelPreviewRenderer) {
        return mount(screen, scene, scene.theme(), modelPreviewRenderer);
    }

    public static HiOreHost mount(Screen screen, SceneModel scene, OreTheme theme,
                                  IModelPreviewRenderer modelPreviewRenderer) {
        if (screen == null) {
            throw new NullPointerException("screen");
        }
        if (scene == null) {
            throw new NullPointerException("scene");
        }
        HiOreHost existing = MOUNTED.find(screen);
        if (existing != null) {
            if (modelPreviewRenderer != null) {
                existing.gameObjects.setModelPreviewRenderer(modelPreviewRenderer);
            }
            existing.bindScreenHooks();
            LOG.warn("[hiore] scene already mounted on {}, reusing existing host",
                    screen.getClass().getSimpleName());
            return existing;
        }
        return create(screen, scene, theme, modelPreviewRenderer, HudRoot.FIXED, null, null);
    }

    /** Mount a display-only HUD scene. The caller owns its lifetime. */
    public static HiOreHost mountHud(SceneModel scene) {
        return mountHud(HudRoot.FIXED, scene);
    }

    /** Mount using a host-local font during creation, layout and extraction. */
    public static HiOreHost mountHud(SceneModel scene, OreFonts.Family family) {
        return mountHud(HudRoot.FIXED, scene, family, null);
    }

    public static HiOreHost mountHud(HudRoot root, SceneModel scene) {
        return mountHud(root, scene, null, null);
    }

    public static HiOreHost mountHud(HudRoot root, SceneModel scene, Consumer<HudSnapshot> beforeLayout) {
        return mountHud(root, scene, null, beforeLayout);
    }

    /**
     * Optional host-local font and pre-layout callback. The callback runs in host units before
     * measurement, including initial layout. A null callback opts out of occupancy collection.
     */
    public static HiOreHost mountHud(HudRoot root, SceneModel scene, OreFonts.Family family,
                                    Consumer<HudSnapshot> beforeLayout) {
        OreFonts.Family previous = OreFonts.pushScope(family);
        try {
            return create(null, scene, scene.theme(), null, Objects.requireNonNull(root), family, beforeLayout);
        } finally {
            OreFonts.popScope(previous);
        }
    }

    /** Pin this live HUD to a scale, or pass OreGuiScale.SYNC to follow the global choice. */
    public HiOreHost setHudGuiScale(int scale) {
        requireHud();
        if (scale < OreGuiScale.SYNC) throw new IllegalArgumentException("preferredGuiScale must be >= 0");
        if (scale != preferredGuiScale) {
            preferredGuiScale = scale;
            scene.tree().invalidate();
        }
        return this;
    }

    /** Register in this host's logical window coordinates. Released automatically on unmount. */
    public HudReservation reserveHud(String id, int priority) {
        requireHud();
        return HUD.register(hudScale, id, priority);
    }

    private void requireHud() {
        if (screen != null || !isMounted()) throw new IllegalStateException("Expected a mounted HUD");
    }

    public HiOreHost setFontFamily(OreFonts.Family family) {
        driver.fontFamily = family;
        scene.tree().invalidate();
        return this;
    }

    static void renderHud(net.minecraft.client.gui.GuiGraphicsExtractor extractor, float delta) {
        if (hudHosts.length == 0) return;
        prepareHuds(extractor, delta, true);
    }

    // Fabric skips the CHAT layer under F1. Notify subscribers without drawing or ticking the trees.
    static void hideHuds() {
        if (HUD.visible()) prepareHuds(null, 0, false);
    }

    static void clearHudReservations() {
        HUD.clear();
        if (hudHosts.length != 0) prepareHuds(null, 0, false);
    }

    private static void prepareHuds(net.minecraft.client.gui.GuiGraphicsExtractor extractor, float delta,
                                    boolean visible) {
        if (sharingHudFrame) return;
        sharingHudFrame = true;
        try {
            for (HiOreHost host : hudHosts) {
                if (host.beforeHudLayout != null) {
                    captureHud(visible);
                    break;
                }
            }
            for (HiOreHost host : hudHosts) {
                if (!host.isMounted()) continue;
                if (visible || host.beforeHudLayout != null) host.prepare(visible);
                if (visible && host.isMounted()) host.fabricHost.renderHud(extractor, delta);
            }
        } finally {
            sharingHudFrame = false;
            capturedHudFrame = false;
        }
    }

    private static void captureHud(boolean visible) {
        Minecraft client = Minecraft.getInstance();
        var window = client.getWindow();
        int width = window.getGuiScaledWidth(), height = window.getGuiScaledHeight();
        boolean show = visible && client.level != null && client.player != null && !client.gui.hud.isHidden();
        HUD.begin(width, height, OreGuiScale.minecraftScale(), show);
        if (show) VanillaHud.capture(client, HUD, width, height);
        HUD.freeze();
        capturedHudFrame = sharingHudFrame;
    }

    private static HiOreHost create(Screen screen, SceneModel scene, OreTheme theme,
                                    IModelPreviewRenderer modelPreviewRenderer, HudRoot root,
                                    OreFonts.Family family, Consumer<HudSnapshot> beforeLayout) {
        Fabric26GameObjectRenderer gameObjects = new Fabric26GameObjectRenderer();
        gameObjects.setModelPreviewRenderer(modelPreviewRenderer);
        ComponentContext context = createContext(theme, gameObjects);
        if (screen != null) {
            context.setTextInputFactory(limit -> new Fabric26TextFieldHost(screen, limit));
        }
        int preferredGuiScale = scene.preferredGuiScale();
        int previous = OreGuiScale.pushScope(preferredGuiScale);
        SceneInstance instance;
        try {
            instance = scene.instantiate(context);
        } finally {
            OreGuiScale.popScope(previous);
        }
        ComponentTree tree = instance.tree();
        tree.clearFocus();
        boolean viewport = root == HudRoot.VIEWPORT;
        boolean contain = !viewport && scene.fitPolicy() == dev.hiore.api.FitPolicy.CONTAIN;
        SceneTickDriver driver = viewport
                ? new SceneTickDriver(context.time(), instance::layout, instance::update)
                : createDriver(scene, instance, context);
        driver.fontFamily = family;
        OreFabricScreenHost fabricHost = new OreFabricScreenHost(screen, theme, context.textSource(),
                (ctx, layer, tickDelta) -> {
                    if (layer != OreFabricScreenHost.RenderLayer.FOREGROUND) {
                        return;
                    }
                    driver.render(tree, ctx);
                }, (IInputSink.Routing) event -> driver.dispatch(tree, event), gameObjects);
        fabricHost.managePointerInScene(() -> driver.cancelPointer(tree));
        fabricHost.setPreferredGuiScale(preferredGuiScale);
        HiOreHost host = new HiOreHost(screen, instance, fabricHost, gameObjects,
                scene.width(), scene.height(), driver, contain, preferredGuiScale, context, viewport, beforeLayout);
        host.lifecycle.mount();
        if (screen == null) {
            if (beforeLayout != null && !capturedHudFrame) captureHud(true);
            HiOreHost[] next = java.util.Arrays.copyOf(hudHosts, hudHosts.length + 1);
            next[next.length - 1] = host;
            hudHosts = next;
        } else {
            MOUNTED.addIfAbsent(screen, host);
            host.bindScreenHooks();
            fabricHost.attach();
        }
        host.prepare(false);
        return host;
    }

    static ComponentContext createContext(OreTheme theme, Fabric26GameObjectRenderer gameObjects) {
        Fabric26TextSource source = new Fabric26TextSource();
        return new ComponentContext(theme, source, new Fabric26TextMeasurer(source, theme),
                new Fabric26Clipboard(), new Fabric26SoundBridge(), new Fabric26KeybindBridge(),
                new Fabric26TimeSource(), gameObjects).setResourceProvider(new Fabric26ResourceProvider(theme));
    }

    static SceneTickDriver createDriver(SceneModel model, SceneInstance instance, ComponentContext context) {
        return new SceneTickDriver(context.time(), instance::layout, instance::update,
                model.fitPolicy(), model.minFitScale(), model.maxFitScale(), model.fitMargin());
    }

    public SceneInstance scene() {
        return scene;
    }

    /**
     * One-line helper that opens the cross-mod switcher drawer on this scene (E6). It reads the
     * registry's currently available entries, marks {@code currentId} as the active item, and routes
     * selection back through {@link HiOreScreenRegistry#open(String)}.
     */
    public void openModSwitcher(String currentId) {
        OverlayManager overlays = scene.tree().overlayManager();
        // Toggle: if a switcher drawer is already open, close and remove it instead of stacking.
        for (OreWidget overlay : overlays.overlays()) {
            if (overlay instanceof OreModSwitcherDrawer existing && existing.isOpen()) {
                existing.setOpen(false);
                overlays.remove(existing);
                return;
            }
        }
        List<OreModSwitcherDrawer.Item> items = new ArrayList<>();
        for (HiOreScreenRegistry.Entry entry : HiOreScreenRegistry.availableEntries()) {
            items.add(new OreModSwitcherDrawer.Item(entry.id(), entry.title(), entry.icon(),
                    entry.textureIconId(), entry.id().equals(currentId)));
        }
        OreModSwitcherDrawer drawer = new OreModSwitcherDrawer(context, items,
                id -> HiOreScreenRegistry.open(id), () -> {
                });
        overlays.push(drawer, OverlayManager.Layer.MODAL);
        drawer.setOpen(true);
    }

    public boolean isMounted() {
        return lifecycle.isMounted();
    }

    public void setTheme(OreTheme theme) {
        context.setTheme(theme);
        fabricHost.setTheme(theme);
    }

    public void unmount() {
        if (!lifecycle.isMounted()) {
            return;
        }
        lifecycle.detach();
        scene.tree().cancelPointer();
        scene.tree().overlayManager().clear();
        scene.tree().clearFocus();
        if (screen == null) {
            HUD.release(hudScale);
            beforeHudLayout = null;
            fabricHost.detach();
            hudHosts = java.util.Arrays.stream(hudHosts).filter(host -> host != this)
                    .toArray(HiOreHost[]::new);
            return;
        }
        hooks.invalidate();
        MOUNTED.remove(screen, this);
        fabricHost.detach();
        LOG.info("[hiore] scene unmounted from {}", screen.getClass().getSimpleName());
    }

    private void onBeforeInit() {
        if (lifecycle.beforeInit()) {
            hooks.invalidate();
            scene.tree().cancelPointer();
        }
    }

    private boolean onAfterInit() {
        if (!lifecycle.takeRebind()) {
            return false;
        }
        bindScreenHooks();
        return true;
    }

    private void bindScreenHooks() {
        if (!lifecycle.isMounted()) {
            return;
        }
        hooks.bind(
                () -> ScreenEvents.beforeExtract(screen).register(
                        (s, extractor, mouseX, mouseY, tickDelta) -> {
                            if (isMounted()) {
                                prepare(true);
                                fabricHost.dispatchPassivePointer(mouseX, mouseY);
                            }
                        }),
                () -> ScreenEvents.remove(screen).register(s -> unmount()));
    }

    private void prepare(boolean advance) {
        if (!lifecycle.isMounted()) {
            return;
        }
        // A scale requested by the layout callback takes effect on the next pass, including rendering.
        if (screen == null) fabricHost.setPreferredGuiScale(preferredGuiScale);
        int previousScale = OreGuiScale.pushScope(preferredGuiScale);
        OreFonts.Family previousFont = OreFonts.pushScope(driver.fontFamily);
        try {
            HiOreHdFont.flushUploads();
            int width = OreGuiScale.width(), height = OreGuiScale.height();
            if (viewportRoot) SceneTickDriver.sizeRoot(scene.root(), width, height);
            if (beforeHudLayout != null) {
                try {
                    beforeHudLayout.accept(hudView.read(width, height, OreGuiScale.scale()));
                } catch (RuntimeException failure) {
                    beforeHudLayout = null;
                    LOG.error("[hiore] disabled failing HUD layout callback", failure);
                }
                if (!isMounted()) return;
            }
            float canvasWidth = viewportRoot ? width : sceneWidth;
            float canvasHeight = viewportRoot ? height : sceneHeight;
            if (advance) {
                driver.tick(width, height, canvasWidth, canvasHeight);
            } else {
                driver.layout(width, height, canvasWidth, canvasHeight);
            }
            driver.refresh(context.theme(), advance);
            float gui = OreGuiScale.renderScale();
            scene.tree().syncInputFrame(driver.projection, contain ? driver.offsetX() * gui : 0f,
                    contain ? driver.offsetY() * gui : 0f, driver.scale() * gui);
            HiOreHdFont.flushUploads();
        } finally {
            OreFonts.popScope(previousFont);
            OreGuiScale.popScope(previousScale);
        }
    }

    private float blur = 1f;

    /** Logical scene coordinates are always relative to the canvas, including with FitPolicy.NONE. */
    public float sceneToScreenX(float x, float y) { return driver.screenX(x, y); }
    public float sceneToScreenY(float x, float y) { return driver.screenY(x, y); }
    public float screenToSceneX(float x, float y) { return driver.sceneX(x, y); }
    public float screenToSceneY(float x, float y) { return driver.sceneY(x, y); }

    public HiOreHost setSceneTransform(SceneTransform transform) {
        driver.transform(transform == null ? SceneTransform.IDENTITY : transform, context.theme());
        return this;
    }

    /**
     * Live client-area hover, independent of the scene projection, Fit margins and the last move.
     * Query on the client thread. Inactive or minimized windows return false.
     */
    public static boolean isPointerInWindow() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || !client.isSameThread()) return false;
        var window = client.getWindow();
        return window != null && window.isFocused() && !window.isIconified() && window.handle() != 0
                && GLFW.glfwGetWindowAttrib(window.handle(), GLFW.GLFW_HOVERED) == GLFW.GLFW_TRUE;
    }

    /** Scene-level leave, including crossing into a letterbox margin while still in the window. */
    public HiOreHost setOnPointerLeave(Runnable callback) {
        driver.onLeave(callback);
        return this;
    }

    public HiOreHost setOpacity(float alpha) {
        driver.opacity(alpha);
        return this;
    }

    /** Start an entrance. Each host (including HUD groups) can have its own delay. */
    public HiOreHost setTransition(LayerTransition transition) {
        driver.transition(transition, context.theme());
        return this;
    }

    public float transitionProgress() { return driver.progress.value(); }

    public void setVisible(boolean visible, Runnable onExited) {
        driver.visible(visible, context.theme(), onExited);
    }

    public HiOreHost setBlurProgress(float value) {
        blur = dev.hiore.components.LayerProgress.unit(value);
        return this;
    }

    private final SceneCompositor.Marker background = new SceneCompositor.Marker();

    /** Call in the screen's background pass only. HiOreScreen does this automatically. */
    public void extractBlur(net.minecraft.client.gui.GuiGraphicsExtractor extractor) {
        background.blur(extractor, blur * transitionProgress());
    }
}
