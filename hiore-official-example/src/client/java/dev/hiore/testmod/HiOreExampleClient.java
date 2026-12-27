package dev.hiore.testmod;

import com.mojang.blaze3d.platform.InputConstants;
import dev.hiore.adapter262.Fabric26Pipelines;
import dev.hiore.adapter262.HiOreModCatalog;
import dev.hiore.adapter262.HiOreModHubScreen;
import dev.hiore.adapter262.OreGuiScale;
import dev.hiore.api.HiOre;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HiOreExampleClient implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-official-example");
    private static final boolean SMOKE = Boolean.parseBoolean(System.getProperty("hiore.smoke", "false"));
    private static final String SHOT_NAME = System.getProperty("hiore.shot", "hiore-gallery-smoke");
    private static final boolean WORLD = Boolean.parseBoolean(System.getProperty("hiore.world", "false"));
    private static final boolean V2 = Boolean.parseBoolean(System.getProperty("hiore.v2", "false"));
    private static final boolean SHOWCASE = Boolean.parseBoolean(System.getProperty("hiore.showcase", "false"));
    private static final boolean SCENE = Boolean.parseBoolean(System.getProperty("hiore.scene", "false"));
    private static final boolean RESIZE_TEST = Boolean.parseBoolean(System.getProperty("hiore.resizeTest", "false"));
    private static final boolean PAGES = Boolean.parseBoolean(System.getProperty("hiore.pages", "false"));
    private static final boolean DUAL_HOST = Boolean.parseBoolean(System.getProperty("hiore.dualHost", "false"));
    private static final boolean ACCEPTANCE = Boolean.parseBoolean(System.getProperty("hiore.acceptance", "false"));
    private static final boolean VUE_PROBE = Boolean.parseBoolean(System.getProperty("hiore.vueProbe", "false"));
    private static final boolean HUB = Boolean.parseBoolean(System.getProperty("hiore.hub", "false"));
    private static final boolean TEMPLATES = Boolean.parseBoolean(System.getProperty("hiore.templates", "false"));

    private int ticks;
    private int hubOpenedAt = -1;
    private int stopAt = -1;
    private int captureAt = -1;
    private boolean titleSeen;
    private boolean captured;
    private boolean galleryOpened;
    private boolean showcaseKeyDown;
    private boolean probeKeyDown;
    private int resizeStep;
    private int initialWidth;
    private int initialHeight;
    private int dualStep;
    private int pageShot;
    private int pagesNextTick = -1;

    @Override
    public void onInitializeClient() {
        int guiScale = Integer.getInteger("hiore.guiScale", 0);
        if (guiScale > 0) {
            OreGuiScale.setOverride(guiScale);
        }
        Fabric26Pipelines.initialize();
        HiOreModCatalog.registerLauncher("hiore-official-example",
                () -> {
                    Minecraft client = Minecraft.getInstance();
                    client.gui.setScreen(new HiOreComponentShowcaseScreen(client.gui.screen()));
                });
        LOG.info("[hiore] testmod initialized ({}:{})", HiOre.MOD_ID, HiOre.VERSION);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ticks++;
            if (!titleSeen && client.gui.screen() instanceof TitleScreen && client.gui.overlay() == null) {
                titleSeen = true;
                if (VUE_PROBE) {
                    openVueProbeScreen(client);
                } else if (TEMPLATES) {
                    client.gui.setScreen(new HiOreTemplatePreviewScreen());
                    LOG.info("[hiore] template preview opened");
                } else if (HUB) {
                    hubOpenedAt = ticks;
                    client.gui.setScreen(new HiOreModHubScreen(client.gui.screen()));
                    LOG.info("[hiore] Mod hub opened for manual testing");
                } else if (WORLD) {
                    openSmokeWorld(client, client.gui.screen());
                    LOG.info("[hiore] smoke world requested");
                } else if (ACCEPTANCE) {
                    client.gui.setScreen(new HiOreAcceptanceScreen());
                    LOG.info("[hiore] manual acceptance opened");
                } else if (SMOKE) {
                    if (SCENE) {
                        client.gui.setScreen(new HiOreSceneDemoScreen());
                        LOG.info("[hiore] scene demo screen opened");
                    } else if (SHOWCASE) {
                        client.gui.setScreen(new HiOreComponentShowcaseScreen());
                        LOG.info("[hiore] showcase screen opened");
                    } else {
                        client.gui.setScreen(V2 ? new HiOreV2GalleryScreen() : new HiOreGalleryScreen());
                        LOG.info("[hiore] gallery screen opened{}", V2 ? " (v2)" : "");
                    }
                    captureAt = ticks + 100;
                    stopAt = PAGES || DUAL_HOST || RESIZE_TEST ? -1 : captureAt + 20;
                } else {
                    client.gui.setScreen(SCENE ? new HiOreSceneDemoScreen() : new HiOreComponentShowcaseScreen());
                    LOG.info("[hiore] {} screen opened at title", SCENE ? "scene demo" : "showcase");
                }
            }
            if (HUB && !captured && client.gui.screen() instanceof HiOreModHubScreen
                    && hubOpenedAt >= 0 && ticks - hubOpenedAt >= 12
                    && System.getProperty("hiore.shot") != null) {
                captured = true;
                Screenshot.grab(client.gameDirectory, SHOT_NAME, client.gameRenderer.mainRenderTarget(), 1,
                        component -> {
                            LOG.info("[hiore] {} screenshot: {}", SHOT_NAME, component.getString());
                            client.execute(client::stop);
                        });
            }
            if (client.level != null && !galleryOpened) {
                galleryOpened = true;
                boolean useShowcase = SHOWCASE || !SMOKE;
                client.gui.setScreen(SCENE ? new HiOreSceneDemoScreen()
                        : useShowcase ? new HiOreComponentShowcaseScreen()
                        : V2 ? new HiOreV2GalleryScreen() : new HiOreGalleryScreen());
                LOG.info("[hiore] {} screen opened in world",
                        SCENE ? "scene demo" : useShowcase ? "showcase" : V2 ? "v2 gallery" : "gallery");
                if (SMOKE && !ACCEPTANCE) {
                    captureAt = ticks + 20;
                    stopAt = captureAt + 40;
                }
            }
            if (TEMPLATES && client.gui.screen() instanceof HiOreTemplatePreviewScreen preview) {
                preview.tickPreview(client);
            }
            if (client.gui.screen() instanceof HiOreGalleryScreen gallery) {
                gallery.tickFrame();
            }
            if (client.gui.screen() instanceof HiOreV2GalleryScreen v2Gallery) {
                v2Gallery.tickFrame();
            }
            if (client.gui.screen() instanceof HiOreComponentShowcaseScreen showcase) {
                showcase.tickFrame();
            }
            if (ACCEPTANCE && client.gui.screen() instanceof HiOreAcceptanceScreen acceptance) {
                acceptance.tickAcceptance(client);
            }
            if (PAGES && client.gui.screen() instanceof HiOreComponentShowcaseScreen showcase) {
                if (pagesNextTick < 0) {
                    pagesNextTick = ticks + 100;
                    showcase.selectPage(0);
                } else if (ticks >= pagesNextTick) {
                    if (pageShot >= showcase.pageCount()) {
                        LOG.info("[hiore] page screenshots done ({})", pageShot);
                        client.stop();
                        return;
                    }
                    grab(client, System.getProperty("hiore.shot", "hiore-p30") + "-p" + (pageShot + 1));
                    pageShot++;
                    if (pageShot < showcase.pageCount()) {
                        showcase.selectPage(pageShot);
                    }
                    pagesNextTick = ticks + 40;
                }
            }
            if (RESIZE_TEST && (client.gui.screen() instanceof HiOreComponentShowcaseScreen
                    || client.gui.screen() instanceof HiOreSceneDemoScreen
                    || (resizeStep >= 8 && client.gui.screen() instanceof TitleScreen))) {
                if (resizeStep == 0 && ticks >= 60) {
                    initialWidth = client.getWindow().getWidth();
                    initialHeight = client.getWindow().getHeight();
                    resizeStep = 1;
                    LOG.info("[hiore] resize test maximize");
                    GLFW.glfwMaximizeWindow(client.getWindow().handle());
                } else if (resizeStep == 1 && ticks >= 140) {
                    resizeStep = 2;
                    logWindow(client, "maximized");
                    grab(client, "hiore-resize-max");
                } else if (resizeStep == 2 && ticks >= 200) {
                    resizeStep = 3;
                    LOG.info("[hiore] resize test restore");
                    GLFW.glfwRestoreWindow(client.getWindow().handle());
                } else if (resizeStep == 3 && ticks >= 280) {
                    resizeStep = 4;
                    logWindow(client, "restored");
                    grab(client, "hiore-resize-restore");
                } else if (resizeStep == 4 && ticks >= 340) {
                    resizeStep = 5;
                    LOG.info("[hiore] resize test -> 640x400");
                    GLFW.glfwSetWindowSize(client.getWindow().handle(), 640, 400);
                } else if (resizeStep == 5 && ticks >= 420) {
                    resizeStep = 6;
                    logWindow(client, "small");
                    grab(client, "hiore-resize-small");
                } else if (resizeStep == 6 && ticks >= 480) {
                    resizeStep = 7;
                    LOG.info("[hiore] resize test -> 320x240");
                    GLFW.glfwSetWindowSize(client.getWindow().handle(), 320, 240);
                } else if (resizeStep == 7 && ticks >= 560) {
                    resizeStep = 8;
                    logWindow(client, "tiny");
                    LOG.info("[hiore] resize test closing screen to exercise remove rebind");
                    client.gui.setScreen(new TitleScreen());
                } else if (resizeStep == 8 && ticks >= 620) {
                    resizeStep = 9;
                    LOG.info("[hiore] resize test reopen scene demo after close");
                    client.gui.setScreen(new HiOreSceneDemoScreen());
                } else if (resizeStep == 9 && ticks >= 700) {
                    resizeStep = 10;
                    if (SMOKE) {
                        LOG.info("[hiore] resize test resize/close/reopen done; stopping");
                        client.stop();
                    } else {
                        GLFW.glfwSetWindowSize(client.getWindow().handle(), initialWidth, initialHeight);
                        LOG.info("[hiore] resize test complete, ready for manual testing");
                    }
                }
            }
            if (DUAL_HOST && client.gui.screen() instanceof HiOreSceneDemoScreen) {
                if (dualStep == 0 && ticks >= 80) {
                    dualStep = 1;
                    LOG.info("[hiore] dual host: open second scene screen");
                    client.gui.setScreen(new HiOreSceneDemoScreen());
                } else if (dualStep == 1 && ticks >= 140) {
                    dualStep = 2;
                    grab(client, "hiore-dualhost-second");
                    LOG.info("[hiore] dual host: reopen scene screen");
                    client.gui.setScreen(new HiOreSceneDemoScreen());
                } else if (dualStep == 2 && ticks >= 220) {
                    dualStep = 3;
                    grab(client, "hiore-dualhost-reopen");
                    LOG.info("[hiore] dual host smoke done; stopping");
                    client.stop();
                }
            }
            boolean showcaseKey = InputConstants.isKeyDown(client.getWindow(), InputConstants.KEY_F8);
            if (showcaseKey && !showcaseKeyDown && client.gui.screen() instanceof TitleScreen) {
                client.gui.setScreen(HUB ? new HiOreModHubScreen(client.gui.screen()) : ACCEPTANCE ? new HiOreAcceptanceScreen()
                        : RESIZE_TEST ? new HiOreSceneDemoScreen() : new HiOreComponentShowcaseScreen());
                LOG.info("[hiore] example screen reopened");
            }
            showcaseKeyDown = showcaseKey;
            if (VUE_PROBE) {
                boolean probeKey = InputConstants.isKeyDown(client.getWindow(), InputConstants.KEY_F9);
                if (probeKey && !probeKeyDown && (client.gui.screen() instanceof TitleScreen || client.gui.screen() == null)) {
                    openVueProbeScreen(client);
                    LOG.info("[hiore] vue probe screen reopened via F9");
                }
                probeKeyDown = probeKey;
            }
            boolean shotReady = !(client.gui.screen() instanceof HiOreGalleryScreen pendingGallery)
                    || pendingGallery.itemsReady();
            if (SMOKE && !captured && captureAt > 0 && ticks >= captureAt && shotReady) {
                captured = true;
                Screenshot.grab(client.gameDirectory, SHOT_NAME,
                        client.gameRenderer.mainRenderTarget(), 1,
                        component -> LOG.info("[hiore] smoke screenshot: {}", component.getString()));
            }
            if (stopAt > 0 && ticks >= stopAt) {
                LOG.info("[hiore] testmod smoke stop");
                client.stop();
            }
        });
    }

    private static void openVueProbeScreen(Minecraft client) {
        try {
            client.gui.setScreen((Screen) Class.forName("dev.hiore.testmod.VueProbeScreen").getConstructor().newInstance());
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Vue probe classes are not on the normal classpath", error);
        }
    }

    private static void openSmokeWorld(Minecraft client, Screen parent) {
        LevelSettings settings = new LevelSettings("hiore-smoke", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, false, WorldDataConfiguration.DEFAULT);
        client.createWorldOpenFlows().createFreshLevel("hiore-smoke", settings,
                WorldOptions.testWorldWithRandomSeed(),
                WorldPresets::createNormalWorldDimensions, parent);
    }

    private static void logWindow(Minecraft client, String phase) {
        Screen screen = client.gui.screen();
        LOG.info("[hiore] window {}: physical {}x{}, gui {}x{}, screen {}x{}", phase,
                client.getWindow().getWidth(), client.getWindow().getHeight(),
                client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScaledHeight(),
                screen == null ? -1 : screen.width, screen == null ? -1 : screen.height);
    }

    private static void grab(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1,
                component -> LOG.info("[hiore] {} screenshot: {}", name, component.getString()));
    }
}
