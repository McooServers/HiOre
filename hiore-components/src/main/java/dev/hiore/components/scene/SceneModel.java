package dev.hiore.components.scene;

import dev.hiore.api.FitPolicy;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.OreModal;
import dev.hiore.components.OverlayManager;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreWidget;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.IWidgetFactory;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;


import java.util.List;
import java.util.Objects;

/**
 * Declarative scene description: widgets are declared with tokens and instantiated against a
 * platform {@link ComponentContext} at mount time. The model itself is pure Java and never touches
 * Minecraft types or the render context (P26-2).
 */
public final class SceneModel {
    private final float width;
    private final float height;
    private final OreTheme theme;
    private final Space padding;
    private final Space gap;
    private final List<IWidgetFactory<? extends OreWidget>> entries;
    private final FitPolicy fitPolicy;
    private final float minFitScale;
    private final float maxFitScale;
    private final float fitMargin;
    private final int preferredGuiScale;
    private final boolean transparentRoot;

    /**
     * Builds a scene directly without {@link SceneBuilder}, for advanced composition where the
     * entries are already expressed as {@link IWidgetFactory} instances. Dimensions use tokens
     * ({@link SizeToken}) to match the rest of the public API; {@link SceneBuilder#build()} remains
     * the recommended path for the common case (P49). Fit settings default to {@link FitPolicy#NONE}.
     */
    public SceneModel(SizeToken width, SizeToken height, OreTheme theme, Space padding, Space gap,
                      List<IWidgetFactory<? extends OreWidget>> entries) {
        this(width.value(), height.value(), theme, padding, gap, entries,
                FitPolicy.NONE, 0.25f, 1f, 8f, 0, false);
    }

    public SceneModel withFit(FitPolicy policy, Space margin) {
        FitPolicy nextPolicy = policy == null ? FitPolicy.NONE : policy;
        float nextMargin = margin == null ? fitMargin : theme.space(margin);
        return new SceneModel(width, height, theme, padding, gap, entries,
                nextPolicy, 0.1f, 16f, nextMargin, preferredGuiScale, transparentRoot);
    }

    /**
     * Returns a copy that uses a transparent layout group root instead of an opaque
     * {@link SurfaceVariant#PANEL} (used by HUD overlays and {@link dev.hiore.components.layout.HudLayout}).
     */
    public SceneModel withTransparentRoot() {
        return transparentRoot ? this : new SceneModel(width, height, theme, padding, gap, entries,
                fitPolicy, minFitScale, maxFitScale, fitMargin, preferredGuiScale, true);
    }

    public boolean transparentRoot() {
        return transparentRoot;
    }

    // Float-dimension constructor stays package-private: ArchUnit forbids public constructors with
    // bare float dimensions (P26-6/铁律二). Wide scenes use SizeToken.SCENE_WIDE / SCENE_EXTRA_WIDE.
    SceneModel(float width, float height, OreTheme theme, Space padding, Space gap,
               List<IWidgetFactory<? extends OreWidget>> entries) {
        this(width, height, theme, padding, gap, entries, FitPolicy.NONE, 0.25f, 1f, 8f, 0, false);
    }

    SceneModel(float width, float height, OreTheme theme, Space padding, Space gap,
               List<IWidgetFactory<? extends OreWidget>> entries, FitPolicy fitPolicy,
               float minFitScale, float maxFitScale, float fitMargin, int preferredGuiScale) {
        this(width, height, theme, padding, gap, entries, fitPolicy,
                minFitScale, maxFitScale, fitMargin, preferredGuiScale, false);
    }

    SceneModel(float width, float height, OreTheme theme, Space padding, Space gap,
               List<IWidgetFactory<? extends OreWidget>> entries, FitPolicy fitPolicy,
               float minFitScale, float maxFitScale, float fitMargin, int preferredGuiScale,
               boolean transparentRoot) {
        this.width = width;
        this.height = height;
        this.theme = Objects.requireNonNull(theme, "theme");
        this.padding = Objects.requireNonNull(padding, "padding");
        this.gap = Objects.requireNonNull(gap, "gap");
        this.entries = List.copyOf(entries);
        this.fitPolicy = Objects.requireNonNull(fitPolicy, "fitPolicy");
        this.minFitScale = minFitScale;
        this.maxFitScale = maxFitScale;
        this.fitMargin = fitMargin;
        this.preferredGuiScale = preferredGuiScale;
        this.transparentRoot = transparentRoot;
    }

    public float width() {
        return width;
    }

    public float height() {
        return height;
    }

    public OreTheme theme() {
        return theme;
    }

    public Space padding() {
        return padding;
    }

    public Space gap() {
        return gap;
    }

    public FitPolicy fitPolicy() {
        return fitPolicy;
    }

    public float minFitScale() {
        return minFitScale;
    }

    public float maxFitScale() {
        return maxFitScale;
    }

    public float fitMargin() {
        return fitMargin;
    }

    /**
     * Per-screen GUI scale pinned by the adapter host; {@code 0} follows the vanilla/global scale
     * (issue 3). Purely declarative here — the components module never reads Minecraft state.
     */
    public int preferredGuiScale() {
        return preferredGuiScale;
    }

    public int widgetCount() {
        return 1 + entries.size();
    }

    public SceneInstance instantiate(ComponentContext context) {
        OreWidget root = transparentRoot
                ? new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN)
                : new OreSurface(context, SurfaceVariant.PANEL);
        int p = padding.value();
        root.style().direction(LayoutStyle.Direction.COLUMN)
                .width(width).height(height)
                .padding(new Insets(p, p, p, p)).gap(gap.value());
        buildChildren(root, context);
        ComponentTree tree = new ComponentTree(root);
        mountModals(root, tree.overlayManager());
        return new SceneInstance(root, tree);
    }

    // Preserve declaration order across nested groups without laying out or painting modals twice.
    private static void mountModals(OreWidget parent, OverlayManager overlays) {
        List<OreWidget> children = parent.children();
        for (int i = 0; i < children.size();) {
            OreWidget child = children.get(i);
            if (child instanceof OreModal modal && modal.isOpen() && parent.removeChild(child)) {
                overlays.push(modal, OverlayManager.Layer.MODAL);
            } else {
                mountModals(child, overlays);
                i++;
            }
        }
    }

    void addTo(OreWidget parent, ComponentContext context) {
        buildChildren(parent, context);
    }

    private void buildChildren(OreWidget parent, ComponentContext context) {
        for (IWidgetFactory<? extends OreWidget> entry : entries) {
            parent.addChild(entry.create(context));
        }
    }

}