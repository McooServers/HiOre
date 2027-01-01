package dev.hiore.adapter262;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.hiore.api.FitPolicy;
import dev.hiore.components.IconKey;
import dev.hiore.components.IconRegistry;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.core.geom.SceneProjection;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.TypeRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.LoadingOverlay;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * A caller-driven client-thread preparation plan. Configure once, advance once per frame, and
 * close after the real host has acquired its panel atlas. No scene factories or GUI submissions.
 * Budgets are cooperative. A single glyph, texture upload or driver compile cannot be preempted.
 */
public final class ResourcePreparation implements AutoCloseable {
    private static int revision;
    private final SceneModel scene;
    private final Set<Job> requested = new LinkedHashSet<>();
    private final List<Job> work = new ArrayList<>();
    private OreFonts.Family family;
    private PanelAtlas atlas;
    private CompletableFuture<int[]> raster;
    private CompletableFuture<Void> engine;
    private CompletableFuture<LayoutPreparation> sample;
    private boolean started;
    private boolean closed;
    private int epoch = -1;
    private int cursor;
    private int gui;
    private int vanilla;
    private int fontGeneration;
    private float fit;

    ResourcePreparation(SceneModel scene) {
        this.scene = Objects.requireNonNull(scene, "scene");
    }

    /** Warm the layout engine, basic controls and host layout using only HiOre-owned data. */
    public ResourcePreparation layout() {
        configuring();
        requested.add(Stage.ENGINE);
        requested.add(Stage.CONTROLS);
        requested.add(Stage.LAYOUT);
        return this;
    }

    /** Select a local family. Omitting this uses the current global family or custom face. */
    public ResourcePreparation font(OreFonts.Family value) {
        configuring();
        family = Objects.requireNonNull(value, "family");
        requested.add(Stage.FONT);
        return this;
    }

    /** Keep a whole run's display/body decision even when a mixed string is split into glyphs. */
    public ResourcePreparation glyphs(TypeRole role, String text) {
        configuring();
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(text, "text");
        requested.add(Stage.FONT);
        boolean ascii = dev.hiore.core.text.TextGeometry.isPrintableAscii(text);
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isISOControl(cp)) requested.add(new Glyph(role, Character.toString(cp), ascii));
        }
        return this;
    }

    /** Use the same registered document, logical size and currentColor role as OreIcon. */
    public ResourcePreparation svg(IconKey key, SizeToken size, ColorRole tint) {
        return svg(key, Objects.requireNonNull(size, "size").value(), tint);
    }

    /** Cache key for an already resolved icon size in logical units, before GUI and Fit scaling. */
    public ResourcePreparation svg(IconKey key, float logicalSize, ColorRole tint) {
        configuring();
        if (!(logicalSize > 0) || !Float.isFinite(logicalSize)) {
            throw new IllegalArgumentException("SVG logical size must be finite and positive");
        }
        requested.add(new Svg(Objects.requireNonNull(key), logicalSize, Objects.requireNonNull(tint)));
        return this;
    }

    public ResourcePreparation panels() {
        configuring();
        requested.add(Stage.ATLAS);
        requested.add(Stage.SDF);
        requested.add(Stage.PANEL);
        requested.add(Stage.BLEND);
        requested.add(Stage.COMPOSITE);
        return this;
    }

    public ResourcePreparation layers() {
        configuring();
        requested.add(Stage.COMPOSITE);
        requested.add(Stage.BACKDROP);
        return this;
    }

    private void configuring() {
        if (started || closed) throw new IllegalStateException("Configure before advancing");
    }

    /** Returns true once the current generation is ready. Zero budget does no work. */
    public boolean advance(int maxOperations, Duration budget) {
        if (closed) throw new IllegalStateException("Preparation closed");
        if (maxOperations < 0 || budget.isNegative()) throw new IllegalArgumentException("Negative budget");
        long nanos = budget.toNanos();
        if (maxOperations == 0 || nanos == 0) return isReady();
        Minecraft client = Minecraft.getInstance();
        if (client == null || !client.isSameThread()) throw new IllegalStateException("Run on the client thread");
        long start = System.nanoTime();
        if (!started) {
            work.addAll(requested);
            if (requested.contains(Stage.FONT)) work.add(Stage.UPLOAD);
            requested.clear();
            started = true;
        }
        // CLIENT_STARTED can precede the initial shader reload. Never touch a half-loaded pipeline.
        if (!resourcesReady(client)) return false;
        int previous = OreGuiScale.pushScope(scene.preferredGuiScale());
        OreFonts.Family oldFont = OreFonts.pushScope(family);
        try {
            refresh();
            for (int done = 0; cursor < work.size() && done < maxOperations; done++) {
                if (done > 0 && System.nanoTime() - start >= nanos) break;
                if (!work.get(cursor).run(this)) break;
                cursor++;
            }
            return cursor == work.size();
        } finally {
            OreFonts.popScope(oldFont);
            OreGuiScale.popScope(previous);
        }
    }

    private static boolean resourcesReady(Minecraft client) {
        return client.isGameLoadFinished() && !(client.gui.overlay() instanceof LoadingOverlay);
    }

    public boolean isReady() {
        return started && !closed && cursor == work.size() && currentGeneration();
    }

    private boolean currentGeneration() {
        if (epoch != revision || !resourcesReady(Minecraft.getInstance())) return false;
        int previous = OreGuiScale.pushScope(scene.preferredGuiScale());
        OreFonts.Family oldFont = OreFonts.pushScope(family);
        try {
            return gui == OreGuiScale.scale() && vanilla == OreGuiScale.minecraftScale()
                    && fontGeneration == OreFonts.generation() && fit == currentFit();
        } finally {
            OreFonts.popScope(oldFont);
            OreGuiScale.popScope(previous);
        }
    }

    public int completed() {
        return !closed && cursor != 0 && currentGeneration() ? cursor : 0;
    }

    public int total() {
        if (closed) return 0;
        return started ? work.size() : requested.size() + (requested.contains(Stage.FONT) ? 1 : 0);
    }

    private float currentFit() {
        return scene.fitPolicy() == FitPolicy.CONTAIN
                ? SceneProjection.fitScale(OreGuiScale.width(), OreGuiScale.height(), scene.width(), scene.height(),
                        scene.fitMargin(), scene.minFitScale(), scene.maxFitScale()) : 1f;
    }

    private void refresh() {
        int scale = OreGuiScale.scale(), nativeScale = OreGuiScale.minecraftScale();
        float factor = currentFit();
        int font = OreFonts.generation();
        if (epoch == revision && gui == scale && fit == factor && vanilla == nativeScale && fontGeneration == font) return;
        discardPending();
        epoch = revision;
        gui = scale;
        vanilla = nativeScale;
        fit = factor;
        fontGeneration = font;
        cursor = 0;
    }

    private void discardPending() {
        // Workers never capture the plan or the scene. Discard late results after close or reload.
        raster = null;
        engine = null;
        sample = null;
    }

    @Override
    public void close() {
        closed = true;
        discardPending();
        if (atlas != null) {
            atlas.release();
            atlas = null;
        }
        requested.clear();
        work.clear();
    }

    static int generation() { return revision; }

    static void invalidate(Minecraft client) {
        revision++;
        MinecraftFonts.invalidate();
        HiOreHdFont.invalidate();
        SvgTextureCache.invalidate(client);
        PanelAtlas.invalidate();
    }

    private interface Job {
        boolean run(ResourcePreparation plan);
    }

    private enum Stage implements Job {
        ENGINE, CONTROLS, LAYOUT, FONT, UPLOAD, ATLAS, SDF, PANEL, BLEND, COMPOSITE, BACKDROP;

        public boolean run(ResourcePreparation plan) {
            switch (this) {
                case ENGINE -> {
                    if (plan.engine == null) plan.engine = CompletableFuture.runAsync(LayoutPreparation::engine);
                    if (!plan.engine.isDone()) return false;
                    plan.engine.join();
                    plan.engine = null;
                }
                case CONTROLS -> {
                    if (plan.sample == null) plan.sample = LayoutPreparation.controls();
                    if (!plan.sample.isDone()) return false;
                    plan.sample.join();
                }
                case LAYOUT -> {
                    // Layout alone must not implicitly load the requested or global custom face.
                    OreFonts.Family previous = OreFonts.pushScope(OreFonts.Family.DEFAULT);
                    try {
                        plan.sample.join().layout();
                        plan.sample = null;
                    } finally {
                        OreFonts.popScope(previous);
                    }
                }
                case FONT -> {
                    if (OreFonts.isHdFontActive()) {
                        if (OreFonts.customFontId() == null && !HiOreHdFont.prepareBuiltIn()) return false;
                        if (!HiOreHdFont.isAvailable()) throw new IllegalStateException("Font unavailable");
                    } else {
                        MinecraftFonts.body();
                    }
                }
                case UPLOAD -> HiOreHdFont.flushUploads();
                case ATLAS -> {
                    if (plan.atlas == null) plan.atlas = PanelAtlas.acquire(plan.scene.theme());
                    else plan.atlas.refreshTextures(Minecraft.getInstance());
                }
                case SDF -> compile(Fabric26Pipelines.SDF);
                case PANEL -> compile(Fabric26Pipelines.PANEL);
                case BLEND -> compile(Fabric26Pipelines.PANEL_BLEND);
                case COMPOSITE -> compile(Fabric26Pipelines.COMPOSITE);
                case BACKDROP -> compile(Fabric26Pipelines.BACKDROP);
            }
            return true;
        }

        private static void compile(RenderPipeline pipeline) {
            if (!RenderSystem.getDevice().precompilePipeline(pipeline).isValid()) {
                throw new IllegalStateException("Pipeline unavailable " + pipeline);
            }
        }
    }

    private record Glyph(TypeRole role, String value, boolean ascii) implements Job {
        public boolean run(ResourcePreparation plan) {
            boolean display = ascii && FontRole.useDisplay(role, value);
            if (!display && OreFonts.isHdFontActive()) {
                float physical = Math.max(1f, plan.vanilla * (OreGuiScale.renderScale() * plan.fit));
                var metrics = HiOreHdFont.measure(value, role, plan.gui);
                if (metrics != null && (HiOreHdFont.physicalPixels(role, physical) == HiOreHdFont.physicalPixels(role, plan.gui)
                        || HiOreHdFont.measure(value, role, physical) != null)) return true;
            }
            Font font = display ? MinecraftFonts.display() : MinecraftFonts.body();
            font.prepareText(value, 0, 0, -1, false, 0).bounds();
            return true;
        }
    }

    private record Svg(IconKey key, float size, ColorRole tint) implements Job {
        public boolean run(ResourcePreparation plan) {
            var document = IconRegistry.getSvg(key);
            if (document == null) throw new IllegalArgumentException("Unregistered SVG " + key.id());
            int px = SvgTextureCache.physicalSize(size, plan.vanilla, OreGuiScale.renderScale() * plan.fit);
            int color = document.usesCurrentColor() ? plan.scene.theme().color(tint) : -1;
            if (SvgTextureCache.ready(document, px, color)) {
                plan.raster = null;
                return true;
            }
            if (plan.raster == null) {
                plan.raster = CompletableFuture.supplyAsync(() -> document.rasterize(px, px, color));
            }
            if (!plan.raster.isDone()) return false;
            int[] data = plan.raster.join();
            plan.raster = null;
            SvgTextureCache.request(document, px, px, color, data);
            if (!SvgTextureCache.ready(document, px, color)) {
                throw new IllegalStateException("SVG upload failed " + key.id());
            }
            return true;
        }
    }
}
