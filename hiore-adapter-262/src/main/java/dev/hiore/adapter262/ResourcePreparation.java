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
        configuring();
        requested.add(new Svg(Objects.requireNonNull(key), Objects.requireNonNull(size), Objects.requireNonNull(tint)));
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

    public boolean isReady() {
        if (!started || closed || epoch != revision || cursor != work.size()) return false;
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

    public int completed() { return closed || epoch != revision ? 0 : cursor; }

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
        raster = null;
        epoch = revision;
        gui = scale;
        vanilla = nativeScale;
        fit = factor;
        fontGeneration = font;
        cursor = 0;
    }

    @Override
    public void close() {
        closed = true;
        raster = null;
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
        FONT, UPLOAD, ATLAS, SDF, PANEL, BLEND, COMPOSITE, BACKDROP;

        public boolean run(ResourcePreparation plan) {
            switch (this) {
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

    private record Svg(IconKey key, SizeToken size, ColorRole tint) implements Job {
        public boolean run(ResourcePreparation plan) {
            var document = IconRegistry.getSvg(key);
            if (document == null) throw new IllegalArgumentException("Unregistered SVG " + key.id());
            int px = SvgTextureCache.physicalSize(size.value(), plan.vanilla, OreGuiScale.renderScale() * plan.fit);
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
