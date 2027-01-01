package dev.hiore.adapter262;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.OreModSwitcherDrawer;
import dev.hiore.components.OreWidget;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IInputSink;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.scene.SceneInstance;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.theme.OreTheme;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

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
    private final int preferredGuiScale;
    private final ComponentContext context;
    private final HostLifecycle lifecycle = new HostLifecycle();
    private final ScreenHookBinding hooks = new ScreenHookBinding();

    private HiOreHost(Screen screen, SceneInstance scene, OreFabricScreenHost fabricHost,
                      Fabric26GameObjectRenderer gameObjects, float sceneWidth, float sceneHeight,
                      SceneTickDriver driver, boolean contain, int preferredGuiScale,
                      ComponentContext context) {
        this.screen = screen;
        this.scene = scene;
        this.fabricHost = fabricHost;
        this.gameObjects = gameObjects;
        this.sceneWidth = sceneWidth;
        this.sceneHeight = sceneHeight;
        this.driver = driver;
        this.contain = contain;
        this.preferredGuiScale = preferredGuiScale;
        this.context = context;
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
        return create(screen, scene, theme, modelPreviewRenderer);
    }

    /** Mount a display-only HUD scene. The caller owns its lifetime. */
    public static HiOreHost mountHud(SceneModel scene) {
        return create(null, scene, scene.theme(), null);
    }

    static void renderHud(net.minecraft.client.gui.GuiGraphicsExtractor extractor, float delta) {
        for (HiOreHost host : hudHosts) {
            if (host.isMounted()) {
                host.prepare(true);
                host.fabricHost.renderHud(extractor, delta);
            }
        }
    }

    private static HiOreHost create(Screen screen, SceneModel scene, OreTheme theme,
                                    IModelPreviewRenderer modelPreviewRenderer) {
        Fabric26TextSource textSource = new Fabric26TextSource();
        Fabric26TextMeasurer measurer = new Fabric26TextMeasurer(textSource, theme);
        Fabric26GameObjectRenderer gameObjects = new Fabric26GameObjectRenderer();
        gameObjects.setModelPreviewRenderer(modelPreviewRenderer);
        Fabric26TimeSource timeSource = new Fabric26TimeSource();
        ComponentContext context = new ComponentContext(theme, textSource, measurer,
                new Fabric26Clipboard(), new Fabric26SoundBridge(), new Fabric26KeybindBridge(),
                timeSource, gameObjects)
                .setResourceProvider(new Fabric26ResourceProvider(theme));
        if (screen != null) {
            context.setTextInputFactory(limit -> new Fabric26TextFieldHost(screen, limit));
        }
        SceneInstance instance = scene.instantiate(context);
        ComponentTree tree = instance.tree();
        tree.clearFocus();
        boolean contain = scene.fitPolicy() == dev.hiore.api.FitPolicy.CONTAIN;
        int preferredGuiScale = scene.preferredGuiScale();
        SceneTickDriver driver = new SceneTickDriver(timeSource, instance::layout, instance::update,
                scene.fitPolicy(), scene.minFitScale(), scene.maxFitScale(), scene.fitMargin());
        OreFabricScreenHost fabricHost = new OreFabricScreenHost(screen, theme, textSource,
                (ctx, layer, tickDelta) -> {
                    if (layer != OreFabricScreenHost.RenderLayer.FOREGROUND) {
                        return;
                    }
                    if (contain) {
                        ctx.pushTransform(driver.offsetX(), driver.offsetY(), driver.scale());
                        try {
                            tree.renderBackground(ctx);
                            tree.renderForeground(ctx);
                        } finally {
                            ctx.popTransform();
                        }
                    } else {
                        tree.renderBackground(ctx);
                        tree.renderForeground(ctx);
                    }
                }, (IInputSink.Routing) event -> dispatchInput(tree, event, driver, contain), gameObjects);
        fabricHost.managePointerInScene();
        fabricHost.setPreferredGuiScale(preferredGuiScale);
        HiOreHost host = new HiOreHost(screen, instance, fabricHost, gameObjects,
                scene.width(), scene.height(), driver, contain, preferredGuiScale, context);
        host.lifecycle.mount();
        if (screen == null) {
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
        scene.tree().clearFocus();
        if (screen == null) {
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
        int previousScale = OreGuiScale.pushScope(preferredGuiScale);
        try {
            HiOreHdFont.flushUploads();
            if (advance) {
                driver.tick(OreGuiScale.width(), OreGuiScale.height(), sceneWidth, sceneHeight);
            } else {
                driver.layout(OreGuiScale.width(), OreGuiScale.height(), sceneWidth, sceneHeight);
            }
            HiOreHdFont.flushUploads();
        } finally {
            OreGuiScale.popScope(previousScale);
        }
        if (contain) {
            gameObjects.setFitTransform(driver.offsetX(), driver.offsetY(), driver.scale());
        } else {
            gameObjects.setFitTransform(0f, 0f, 1f);
        }
    }

    /**
     * Dispatches an input event to the tree. In {@link dev.hiore.api.FitPolicy#CONTAIN} mode the
     * pointer/wheel coordinates are mapped from screen space back into the scene's base coordinates
     * so hit-testing matches the scaled render; keyboard/char events pass through unchanged (E2).
     */
    private static boolean dispatchInput(ComponentTree tree, IInputEvent event,
                                         SceneTickDriver driver, boolean contain) {
        if (!contain || event == null) {
            return tree.dispatch(event);
        }
        return switch (event.kind()) {
            case POINTER_DOWN, POINTER_MOVE, POINTER_UP, WHEEL -> {
                float scale = driver.scale();
                float sceneX = (event.x() - driver.offsetX()) / scale;
                float sceneY = (event.y() - driver.offsetY()) / scale;
                yield tree.dispatch(new InputEvent(event.kind(), sceneX, sceneY, event.code(),
                        event.modifiers(), event.character()));
            }
            default -> tree.dispatch(event);
        };
    }
}
