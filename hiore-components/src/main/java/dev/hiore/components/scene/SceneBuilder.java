package dev.hiore.components.scene;

import dev.hiore.api.FitPolicy;
import dev.hiore.api.OreScene;
import dev.hiore.api.SceneSize;
import dev.hiore.components.AccordionMode;
import dev.hiore.components.BadgeSeverity;
import dev.hiore.components.ChoiceMode;
import dev.hiore.components.ContextMenuEntry;
import dev.hiore.components.ControlSize;
import dev.hiore.components.DropdownSize;
import dev.hiore.components.IWidgetFactory;
import dev.hiore.components.IconKey;
import dev.hiore.components.InputValidation;
import dev.hiore.components.KeyConflictPolicy;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.ModalSize;
import dev.hiore.components.OreAccordion;
import dev.hiore.components.OreBadge;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreChoiceBox;
import dev.hiore.components.OreContextMenu;
import dev.hiore.components.OreDivider;
import dev.hiore.components.OreDropdown;
import dev.hiore.components.OreEntityPreview;
import dev.hiore.components.OreFluidSlot;
import dev.hiore.components.OreIcon;
import dev.hiore.components.OreIconButton;
import dev.hiore.components.OreItemGrid;
import dev.hiore.components.OreItemSlot;
import dev.hiore.components.OreKeybind;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModal;
import dev.hiore.components.OreModelPreview;
import dev.hiore.components.OrePanelFrame;
import dev.hiore.components.OreProgressBar;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSegmentedControl;
import dev.hiore.components.OreSlider;
import dev.hiore.components.OreSpinner;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreTabView;
import dev.hiore.components.OreTabs;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToast;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreTooltip;
import dev.hiore.components.OreVirtualList;
import dev.hiore.components.OreWidget;
import dev.hiore.components.Orientation;
import dev.hiore.components.ProgressStyle;
import dev.hiore.components.RowHeightPolicy;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SliderMode;
import dev.hiore.components.SlotStyle;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.ToastSeverity;
import dev.hiore.components.TooltipPlacement;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.platform.IGameObjectRenderer.IEntityHandle;
import dev.hiore.components.platform.IGameObjectRenderer.IFluidHandle;
import dev.hiore.components.platform.IGameObjectRenderer.IItemHandle;
import dev.hiore.components.platform.IModelPreviewHandle;
import dev.hiore.components.platform.IText;
import dev.hiore.layout.LayoutStyle;

import dev.hiore.theme.AssetKey;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.PanelStyle;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Declarative builder for controls and layout containers. Inline callbacks are declared next to the
 * widget, so a working screen fits in a handful of lines (P26-2 / ADR-26).
 */
public final class SceneBuilder implements OreScene {
    private static final float MEDIUM_WIDTH = SizeToken.MODAL_W_MD.value();
    private static final float MEDIUM_HEIGHT = SizeToken.MODAL_W_SM.value();
    private static final float LARGE_WIDTH = 480f;
    private static final float LARGE_HEIGHT = SizeToken.MODAL_W_MD.value();
    private static final int CONTENT_WIDTH = SizeToken.MODAL_W_MD.value();

    private final float width;
    private final float height;
    private final List<IWidgetFactory<? extends OreWidget>> entries = new ArrayList<>();
    private OreTheme theme = OreTokens.DARK;
    private Space padding = Space.XS;
    private Space gap = Space.XXS;
    private FitPolicy fitPolicy = FitPolicy.NONE;
    private float minFitScale = 0.25f;
    private float maxFitScale = 1.0f;
    private float fitMargin = Space.SM.value();
    private Space marginToken;
    private int preferredGuiScale;

    private SceneBuilder(float width, float height) {
        this.width = width;
        this.height = height;
    }

    public static SceneBuilder create(SceneSize size) {
        return size == SceneSize.LARGE
                ? new SceneBuilder(LARGE_WIDTH, LARGE_HEIGHT)
                : new SceneBuilder(MEDIUM_WIDTH, MEDIUM_HEIGHT);
    }

    public static SceneBuilder create(SizeToken width, SizeToken height) {
        return new SceneBuilder(width.value(), height.value());
    }

    /**
     * Builds a scene with an explicit logical base size (E1). Unlike the {@link SizeToken}
     * factories this accepts arbitrary positive dimensions (e.g. {@code 800f, 450f}) so a consumer
     * can target an exact reference canvas.
     */
    public static SceneBuilder create(float width, float height) {
        if (width <= 0f || height <= 0f) {
            throw new IllegalArgumentException("scene width/height must be > 0");
        }
        return new SceneBuilder(width, height);
    }

    /**
     * Nested content root for container widgets; width/height are irrelevant inside a container.
     */
    public static SceneBuilder column() {
        return new SceneBuilder(MEDIUM_WIDTH, MEDIUM_HEIGHT);
    }

    public SceneBuilder theme(OreTheme next) {
        this.theme = next;
        return this;
    }

    public SceneBuilder padding(Space next) {
        this.padding = next;
        return this;
    }

    public SceneBuilder gap(Space next) {
        this.gap = next;
        return this;
    }

    public SceneBuilder fitPolicy(FitPolicy policy) {
        this.fitPolicy = policy == null ? FitPolicy.NONE : policy;
        return this;
    }

    public SceneBuilder minFitScale(float minScale) {
        if (minScale <= 0f) {
            throw new IllegalArgumentException("minFitScale must be > 0");
        }
        this.minFitScale = minScale;
        return this;
    }

    public SceneBuilder maxFitScale(float maxScale) {
        if (maxScale < minFitScale) {
            throw new IllegalArgumentException("maxFitScale must be >= minFitScale");
        }
        this.maxFitScale = maxScale;
        return this;
    }

    public SceneBuilder fitMargin(Space margin) {
        marginToken = java.util.Objects.requireNonNull(margin);
        return this;
    }

    public SceneBuilder fitMargin(float margin) {
        marginToken = null;
        this.fitMargin = Math.max(0f, margin);
        return this;
    }

    /**
     * Pins the GUI scale for this scene only (issue 3). {@code 0} (default) follows the vanilla
     * scale or the process-wide {@code OreGuiScale.setOverride}; a positive value makes the adapter
     * host render, hit-test and lay out at that scale without affecting other screens.
     */
    public SceneBuilder preferredGuiScale(int scale) {
        if (scale < 0) {
            throw new IllegalArgumentException("preferredGuiScale must be >= 0");
        }
        this.preferredGuiScale = scale;
        return this;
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

    public SceneModel build() {
        return new SceneModel(width, height, theme, padding, gap, entries,
                fitPolicy, minFitScale, maxFitScale, marginToken == null ? fitMargin : theme.space(marginToken),
                preferredGuiScale);
    }

    @Override
    public int widgetCount() {
        return 1 + entries.size();
    }

    /** Create fresh content for each mount using that host's theme, input, text and game-object services. */
    public SceneBuilder widget(IWidgetFactory<? extends OreWidget> factory) {
        entries.add(java.util.Objects.requireNonNull(factory, "factory"));
        return this;
    }

    private static List<IText> toTexts(String... labels) {
        List<IText> texts = new ArrayList<>(labels.length);
        for (String label : labels) {
            texts.add(new LiteralText(label));
        }
        return texts;
    }

    // --- Tier 1: primitives and form controls ------------------------------------------------

    @Override
    public SceneBuilder label(String text) {
        return label(text, TypeRole.BODY, LabelOverflow.ELLIPSIS);
    }

    public SceneBuilder label(String text, TypeRole role, LabelOverflow overflow) {
        return widget(ctx -> {
            OreLabel label = new OreLabel(ctx, new LiteralText(text), role, overflow, CONTENT_WIDTH);
            return label;
        });
    }

    public SceneBuilder divider(Orientation orientation) {
        return widget(ctx -> new OreDivider(ctx, orientation));
    }

    public SceneBuilder icon(IconKey key, SizeToken size) {
        return widget(ctx -> new OreIcon(ctx, key, size));
    }

    public SceneBuilder iconButton(IconKey key, SizeToken size, Runnable action) {
        return widget(ctx -> new OreIconButton(ctx, key, size, action));
    }

    public SceneBuilder iconButton(AssetKey asset, SizeToken size, Runnable action) {
        return widget(ctx -> new OreIconButton(ctx, asset, size, action));
    }

    public SceneBuilder iconButton(IconKey key, int size, Runnable action) {
        return widget(ctx -> new OreIconButton(ctx, key, size, action));
    }

    public SceneBuilder iconButton(String textureId, int size, Runnable action) {
        return widget(ctx -> new OreIconButton(ctx, textureId, size, action));
    }

    public SceneBuilder surface(SurfaceVariant variant, SizeToken w, SizeToken h, SceneBuilder content) {
        return surface(variant, w, h, null, content);
    }

    public SceneBuilder surface(SurfaceVariant variant, SizeToken w, SizeToken h,
                                PanelStyle style, SceneBuilder content) {
        SceneModel inner = content.build();
        return widget(ctx -> {
            OreSurface surface = new OreSurface(ctx, variant).setPanelStyle(style);
            surface.style().width(ctx.theme().size(w)).height(ctx.theme().size(h));
            inner.addTo(surface, ctx);
            return surface;
        });
    }

    public SceneBuilder row(SceneBuilder content) {
        return stack(LayoutStyle.Direction.ROW, content);
    }

    public SceneBuilder column(SceneBuilder content) {
        return stack(LayoutStyle.Direction.COLUMN, content);
    }

    private SceneBuilder stack(LayoutStyle.Direction direction, SceneBuilder content) {
        SceneModel inner = content.build();
        return widget(ctx -> {
            OreSurface surface = new OreSurface(ctx, SurfaceVariant.CARD);
            surface.style().direction(direction);
            inner.addTo(surface, ctx);
            return surface;
        });
    }

    /**
     * Borderless layout-only group. Unlike {@link #row}/{@link #column} it wraps no {@code OreSurface},
     * so children are laid out with {@code direction}/{@code gap} but no background or inner border
     * (P48). Use it for flat form groups, e.g. {@code group(ROW, Space.MD, label().slider())}.
     */
    public SceneBuilder group(LayoutStyle.Direction direction, Space gap, SceneBuilder content) {
        SceneModel inner = content.build();
        return widget(ctx -> {
            OreLayoutGroup group = new OreLayoutGroup(ctx, direction);
            group.gap(gap);
            inner.addTo(group, ctx);
            return group;
        });
    }

    public SceneBuilder group(LayoutStyle.Direction direction, SceneBuilder content) {
        return group(direction, Space.XS, content);
    }

    /**
     * Arbitrary-size, decoration-free layout container (E1). {@code width}/{@code height} may be
     * {@link Float#NaN} to size automatically from content.
     */
    public SceneBuilder box(float width, float height, SceneBuilder content) {
        return boxFactory((box, tokens) -> box.style().width(width).height(height), content);
    }

    public SceneBuilder box(SizeToken width, SizeToken height, SceneBuilder content) {
        return boxFactory((box, tokens) -> box.style().width(tokens.size(width)).height(tokens.size(height)), content);
    }

    private SceneBuilder boxFactory(java.util.function.BiConsumer<OreBox, OreTheme> configure, SceneBuilder content) {
        SceneModel inner = content.build();
        return widget(ctx -> {
            OreBox box = new OreBox(ctx);
            configure.accept(box, ctx.theme());
            inner.addTo(box, ctx);
            return box;
        });
    }

    @Override
    public SceneBuilder button(String text, boolean primary, Runnable action) {
        return button(text, primary ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY,
                ControlSize.MD, action);
    }

    public SceneBuilder button(String text, ButtonVariant variant, ControlSize size, Runnable action) {
        return widget(ctx -> new OreButton(ctx, variant, size, new LiteralText(text), action));
    }

    @Override
    public SceneBuilder toggle(boolean on) {
        return toggle(on, null);
    }

    /** Toggle with a state-change callback fired on user interaction (P47). */
    public SceneBuilder toggle(boolean on, Consumer<Boolean> onChanged) {
        return widget(ctx -> {
            OreToggle toggle = new OreToggle(ctx);
            toggle.setOn(on);
            toggle.setOnChanged(onChanged);
            return toggle;
        });
    }

    public SceneBuilder choiceBox(ChoiceMode mode, boolean selected) {
        return widget(ctx -> {
            OreChoiceBox box = new OreChoiceBox(ctx, mode);
            box.setSelected(selected);
            return box;
        });
    }

    @Override
    public SceneBuilder slider(float value) {
        return slider(SliderMode.CONTINUOUS, value, null);
    }

    public SceneBuilder slider(SliderMode mode, float value) {
        return slider(mode, value, null);
    }

    /** Slider with a value-change callback fired on user interaction (P47). */
    public SceneBuilder slider(float value, Consumer<Float> onChanged) {
        return slider(SliderMode.CONTINUOUS, value, onChanged);
    }

    public SceneBuilder slider(SliderMode mode, float value, Consumer<Float> onChanged) {
        return widget(ctx -> {
            OreSlider slider = new OreSlider(ctx, mode);
            slider.setValue(value);
            slider.setOnChanged(onChanged);
            return slider;
        });
    }

    public SceneBuilder progressBar(ProgressStyle style, float value) {
        return widget(ctx -> {
            OreProgressBar bar = new OreProgressBar(ctx, style);
            bar.setValue(value);
            return bar;
        });
    }

    @Override
    public SceneBuilder textField(String text) {
        return textField(InputValidation.TEXT, 64, text);
    }

    public SceneBuilder textField(InputValidation validation, int maxLength, String text) {
        return widget(ctx -> {
            OreTextField field = new OreTextField(ctx, validation, maxLength);
            field.setText(text);
            return field;
        });
    }

    public SceneBuilder spinner() {
        return widget(ctx -> new OreSpinner(ctx));
    }

    public SceneBuilder badge(String text, BadgeSeverity severity) {
        return widget(ctx -> new OreBadge(ctx, new LiteralText(text), severity));
    }

    public SceneBuilder keybind(KeyConflictPolicy policy, int keyCode) {
        return keybind(policy, keyCode, null);
    }

    /** Keybind with a callback fired with the new key code after a capture completes (P47). */
    public SceneBuilder keybind(KeyConflictPolicy policy, int keyCode, IntConsumer onChanged) {
        return widget(ctx -> {
            OreKeybind keybind = new OreKeybind(ctx, policy);
            keybind.setKeyCode(keyCode);
            keybind.setOnChanged(onChanged);
            return keybind;
        });
    }

    // --- Tier 2: navigation, scrolling and overlays ------------------------------------------

    public SceneBuilder tabs(Orientation orientation, String... labels) {
        List<IText> texts = toTexts(labels);
        return widget(ctx -> new OreTabs(ctx, orientation, texts));
    }

    public SceneBuilder tabView(OreTabs.TabPlacement placement, List<String> labels,
                                List<SceneBuilder> pages) {
        List<String> labelCopy = List.copyOf(labels);
        List<SceneModel> pageModels = new ArrayList<>(pages.size());
        for (SceneBuilder page : pages) {
            pageModels.add(page.build());
        }
        return widget(ctx -> {
            OreTabView view = new OreTabView(ctx, placement);
            for (int i = 0; i < labelCopy.size(); i++) {
                OreSurface pane = new OreSurface(ctx, SurfaceVariant.CARD);
                if (i < pageModels.size()) {
                    pageModels.get(i).addTo(pane, ctx);
                }
                view.addPage(new LiteralText(labelCopy.get(i)), pane);
            }
            return view;
        });
    }

    public SceneBuilder segmentedControl(Orientation orientation, String... labels) {
        List<IText> texts = toTexts(labels);
        return widget(ctx -> new OreSegmentedControl(ctx, orientation, texts));
    }

    @Override
    public SceneBuilder accordion(String title, String body) {
        return accordion(AccordionMode.SINGLE, title, SceneBuilder.column().label(body));
    }

    public SceneBuilder accordion(AccordionMode mode, String title, SceneBuilder content) {
        SceneModel inner = content.build();
        return widget(ctx -> {
            OreAccordion accordion = new OreAccordion(ctx, mode);
            OreSurface pane = new OreSurface(ctx, SurfaceVariant.CARD);
            inner.addTo(pane, ctx);
            accordion.addSection(new LiteralText(title), pane);
            accordion.setExpanded(0, true);
            return accordion;
        });
    }

    public SceneBuilder dropdown(DropdownSize size, String... items) {
        List<IText> texts = toTexts(items);
        return widget(ctx -> new OreDropdown(ctx, size, texts));
    }

    /**
     * Page-level scroll area that fills the remaining height of its parent so a long form is
     * scrollable instead of being clipped to the fixed default height (P47).
     */
    public SceneBuilder scrollPane(ScrollBarPolicy policy, SceneBuilder content) {
        return scrollPane(policy, null, content);
    }

    /** Scroll area with an explicit fixed height (height {@code null} keeps the fill behaviour). */
    public SceneBuilder scrollPane(ScrollBarPolicy policy, SizeToken height, SceneBuilder content) {
        SceneModel inner = content.build();
        float fixedHeight = height == null ? Float.NaN : height.value();
        return widget(ctx -> {
            OreSurface pane = new OreSurface(ctx, SurfaceVariant.WELL);
            inner.addTo(pane, ctx);
            OreScrollPane scroll = new OreScrollPane(ctx, pane, policy);
            scroll.style().height(fixedHeight);
            if (Float.isNaN(fixedHeight)) {
                scroll.style().flexGrow(1f);
            }
            return scroll;
        });
    }

    public SceneBuilder virtualList(float rowHeight, List<String> rows) {
        List<String> copy = List.copyOf(rows);
        return widget(ctx -> new OreVirtualList<String>(ctx, RowHeightPolicy.FIXED, rowHeight, copy,
                (rowContext, value) -> new OreLabel(rowContext, new LiteralText(value),
                        TypeRole.CAPTION, LabelOverflow.ELLIPSIS, CONTENT_WIDTH)));
    }

    public SceneBuilder modal(ModalSize size, String title, String body) {
        return widget(ctx -> {
            OreModal modal = new OreModal(ctx, new LiteralText(title), new LiteralText(body), size);
            modal.setOpen(true);
            return modal;
        });
    }

    public SceneBuilder tooltip(String text, TooltipPlacement placement) {
        return widget(ctx -> new OreTooltip(ctx, new LiteralText(text), placement));
    }

    public SceneBuilder toast(String text, ToastSeverity severity) {
        return widget(ctx -> {
            OreToast toast = new OreToast(ctx, new LiteralText(text), severity);
            toast.show();
            return toast;
        });
    }

    public SceneBuilder contextMenu(List<ContextMenuEntry> entries) {
        List<ContextMenuEntry> copy = List.copyOf(entries);
        return widget(ctx -> new OreContextMenu(ctx, copy));
    }

    // --- Tier 3/4: game objects and panel frame ----------------------------------------------

    @Override
    public SceneBuilder itemSlot(int count, boolean damageable, int durability, int durabilityMax) {
        return itemSlot(SlotStyle.STANDARD_18, count, damageable, durability, durabilityMax);
    }

    public SceneBuilder itemSlot(SlotStyle style, int count, boolean damageable, int durability,
                                 int durabilityMax) {
        return itemSlot(style, SceneItems.item(count, damageable, durability, durabilityMax));
    }

    public SceneBuilder itemSlot(IItemHandle item) {
        return itemSlot(SlotStyle.STANDARD_18, item);
    }

    public SceneBuilder itemSlot(SlotStyle style, IItemHandle item) {
        return widget(ctx -> {
            OreItemSlot slot = new OreItemSlot(ctx, style);
            slot.setItem(item);
            return slot;
        });
    }

    @Override
    public SceneBuilder itemGrid(int columns, int... counts) {
        List<IItemHandle> items = new ArrayList<>(counts.length);
        for (int count : counts) {
            items.add(SceneItems.item(count));
        }
        return itemGrid(columns, items);
    }

    /** Snapshot the grid order, retaining live handles and null slots. */
    public SceneBuilder itemGrid(int columns, List<? extends IItemHandle> items) {
        List<IItemHandle> copy = new ArrayList<>(items);
        return widget(ctx -> {
            OreItemGrid grid = new OreItemGrid(ctx, Math.max(1, columns));
            grid.setItems(copy);
            return grid;
        });
    }

    public SceneBuilder fluidSlot(float level) {
        return fluidSlot(SceneItems.fluid(), level);
    }

    public SceneBuilder fluidSlot(IFluidHandle fluid, float level) {
        return widget(ctx -> {
            OreFluidSlot slot = new OreFluidSlot(ctx);
            slot.setFluid(fluid);
            slot.setLevel(level);
            return slot;
        });
    }

    public SceneBuilder entityPreview() {
        return entityPreview(null);
    }

    public SceneBuilder entityPreview(IEntityHandle entity) {
        return widget(ctx -> {
            OreEntityPreview preview = new OreEntityPreview(ctx);
            preview.setEntity(entity);
            return preview;
        });
    }

    public SceneBuilder modelPreview() {
        return widget(ctx -> new OreModelPreview(ctx));
    }

    public SceneBuilder modelPreview(IModelPreviewHandle handle) {
        return widget(ctx -> {
            OreModelPreview preview = new OreModelPreview(ctx);
            preview.setModel(handle);
            return preview;
        });
    }

    public SceneBuilder modelPreview(IModelPreviewHandle handle, boolean chromeVisible) {
        return widget(ctx -> {
            OreModelPreview preview = new OreModelPreview(ctx);
            preview.setModel(handle);
            preview.setChromeVisible(chromeVisible);
            return preview;
        });
    }

    public SceneBuilder panelFrame(String title, SceneBuilder content) {
        SceneModel inner = content.build();
        return widget(ctx -> {
            OrePanelFrame frame = new OrePanelFrame(ctx, new LiteralText(title));
            OreSurface pane = new OreSurface(ctx, SurfaceVariant.CARD);
            inner.addTo(pane, ctx);
            frame.setContent(pane);
            return frame;
        });
    }
}
