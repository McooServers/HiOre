package dev.hiore.testmod;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreTabs;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToolCard;
import dev.hiore.components.OreWidget;
import dev.hiore.components.Orientation;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.platform.IText;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Value;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Incremental Vue 3 bridge driving a mod catalog directory with keyed OreToolCard reuse. */
public final class VueHubProbe {
    record Entry(String id, String name, boolean favorite, boolean canOpen) {
    }

    interface CatalogSource {
        List<Entry> entries();

        boolean toggleFavorite(String id);

        boolean isFavorite(String id);

        boolean open(String id);

        static CatalogSource live() {
            return new LiveCatalog();
        }

        static CatalogSource inMemory(List<Entry> seed) {
            return new MemoryCatalog(seed);
        }
    }

    private static final class LiveCatalog implements CatalogSource {
        @Override
        public List<Entry> entries() {
            return dev.hiore.adapter262.HiOreModCatalog.entries().stream()
                    .map(item -> new Entry(item.id(), item.displayName(), item.favorite(), item.canOpen()))
                    .toList();
        }

        @Override
        public boolean toggleFavorite(String id) {
            return dev.hiore.adapter262.HiOreModCatalog.toggleFavorite(id);
        }

        @Override
        public boolean isFavorite(String id) {
            return dev.hiore.adapter262.HiOreModCatalog.isFavorite(id);
        }

        @Override
        public boolean open(String id) {
            return dev.hiore.adapter262.HiOreModCatalog.open(id);
        }
    }

    private static final class MemoryCatalog implements CatalogSource {
        private final List<Entry> items;
        private final Set<String> favorites = new HashSet<>();

        MemoryCatalog(List<Entry> seed) {
            this.items = new ArrayList<>(seed);
            for (Entry entry : seed) {
                if (entry.favorite()) favorites.add(entry.id());
            }
        }

        @Override
        public List<Entry> entries() {
            List<Entry> list = new ArrayList<>(items.size());
            for (Entry entry : items) {
                list.add(new Entry(entry.id(), entry.name(), favorites.contains(entry.id()), entry.canOpen()));
            }
            list.sort(Comparator.comparing(Entry::favorite).reversed()
                    .thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(Entry::id));
            return list;
        }

        @Override
        public boolean toggleFavorite(String id) {
            if (!favorites.remove(id)) {
                favorites.add(id);
                return true;
            }
            return false;
        }

        @Override
        public boolean isFavorite(String id) {
            return favorites.contains(id);
        }

        @Override
        public boolean open(String id) {
            for (Entry entry : items) {
                if (entry.id().equals(id)) return entry.canOpen();
            }
            return false;
        }
    }

    private static final class Node {
        final int nid;
        final String tag;
        final Map<String, Object> props = new HashMap<>();
        final List<Integer> children = new ArrayList<>();
        int parent = -1;
        String text = "";
        OreWidget widget;

        Node(int nid, String tag) {
            this.nid = nid;
            this.tag = tag;
        }
    }

    private static final String LONG_QUERY = "不存在的模组-HiOreSearchOverflowCheck-0123456789";

    private final CatalogSource catalog;
    private final boolean manual;
    private final Runnable onClose;
    private final Map<Integer, Node> nodes = new HashMap<>();
    private final List<Integer> gridOrder = new ArrayList<>();
    private final Map<Integer, OreToolCard> cards = new HashMap<>();
    private final Set<String> openedIds = new HashSet<>();

    private ComponentContext context;
    private OreWidget root;
    private Value app;
    private int hubNid = -1;
    private int gridNid = -1;
    private int searchNid = -1;
    private OreScrollPane scroll;
    private OreLayoutGroup gridContent;
    private OreTextField searchInput;
    private OreTabs filterTabs;
    private String lastSearch = "";
    private String themeName = "ore";
    private String sourceFile = "";
    private Value locations;
    private boolean gridDirty;
    private boolean closeRequested;

    private int toolCardsCreated;
    private int toolCardsMoved;
    private int toolCardsRemoved;

    private int ticks;
    private boolean zetaWasFavorite;
    private boolean pinnedShotReady;
    private OreToolCard beforeCard;
    private int beforeCreated;
    private int zetaNid = -1;

    VueHubProbe(boolean manual, Runnable onClose) {
        this(CatalogSource.live(), manual, onClose);
    }

    VueHubProbe(CatalogSource catalog, boolean manual, Runnable onClose) {
        this.catalog = catalog;
        this.manual = manual;
        this.onClose = onClose == null ? () -> { } : onClose;
    }

    SceneModel scene() {
        return new SceneModel(SizeToken.HUB_WIDTH, SizeToken.HUB_HEIGHT, OreTokens.DARK,
                Space.LG, Space.SM, List.of(ctx -> {
                    context = ctx;
                    return new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN);
                })).withFit(dev.hiore.api.FitPolicy.CONTAIN, Space.SM);
    }

    void bind(OreWidget root) {
        this.root = root;
        for (var child : List.copyOf(root.children())) {
            root.removeChild(child);
        }
    }

    void afterMount(Value mountedApp) {
        this.app = mountedApp;
        if (mountedApp.hasMember("theme")) {
            themeName = mountedApp.getMember("theme").asString();
        }
        if (mountedApp.hasMember("file")) {
            sourceFile = mountedApp.getMember("file").asString();
        }
        if (mountedApp.hasMember("locations")) {
            locations = mountedApp.getMember("locations");
        }
        rebuildGrid();
        System.out.printf(Locale.ROOT, "[Vue] ModHub.vue ready cardsCreated=%d nodes=%d theme=%s%n",
                toolCardsCreated, nodes.size(), themeName);
    }

    OreTheme theme() {
        return switch (themeName) {
            case "ore" -> OreTokens.DARK;
            case "modern" -> OreTokens.MODERN;
            case "soft" -> OreTokens.SOFT;
            default -> OreTokens.DARK;
        };
    }

    boolean pinnedShotReady() {
        return pinnedShotReady;
    }

    boolean closeRequested() {
        return closeRequested;
    }

    String initialJson() {
        return snapshotJson();
    }

    @HostAccess.Export
    public void createNode(int nid, String tag) {
        Node node = new Node(nid, tag);
        nodes.put(nid, node);
        if ("hub".equals(tag)) {
            hubNid = nid;
        } else if ("grid".equals(tag)) {
            gridNid = nid;
            gridContent = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM).padding(Space.XS);
            scroll = new OreScrollPane(context, gridContent, ScrollBarPolicy.AUTO);
            scroll.style().height(0).flexGrow(1);
            node.widget = scroll;
        } else if ("div".equals(tag)) {
            node.widget = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
        } else if ("input".equals(tag)) {
            searchNid = nid;
            searchInput = new OreTextField(context, dev.hiore.components.InputValidation.TEXT, 64);
            searchInput.style().width(0).flexGrow(1);
            node.widget = searchInput;
        } else if ("tabs".equals(tag)) {
            // Built lazily in ensureWidget once items and selected props arrive.
        } else if ("tool-card".equals(tag)) {
            toolCardsCreated++;
        }
    }

    @HostAccess.Export
    public void setText(int nid, String text) {
        Node node = nodes.get(nid);
        if (node == null) return;
        node.text = text == null ? "" : text;
        if (node.widget instanceof OreLabel label) {
            label.setText(new LiteralText(node.text));
        } else if (node.widget instanceof OreButton button) {
            button.setText(new LiteralText(node.text));
        }
    }

    @HostAccess.Export
    public void setProp(int nid, String key, Value value) {
        Node node = nodes.get(nid);
        if (node == null) return;
        if (value == null || value.isNull()) {
            node.props.remove(key);
        } else if (value.isBoolean()) {
            node.props.put(key, value.asBoolean());
        } else if (value.isNumber()) {
            node.props.put(key, value.asInt());
        } else if (value.isString()) {
            node.props.put(key, value.asString());
        } else if (value.hasArrayElements()) {
            List<String> items = new ArrayList<>();
            for (long i = 0; i < value.getArraySize(); i++) {
                items.add(value.getArrayElement(i).asString());
            }
            node.props.put(key, List.copyOf(items));
        }
        if ("hub".equals(node.tag) && "theme".equals(key) && value != null && value.isString()) {
            themeName = value.asString();
        } else if ("input".equals(node.tag) && "value".equals(key) && searchInput != null) {
            String next = value == null || value.isNull() ? "" : value.asString();
            if (!next.equals(searchInput.text())) {
                searchInput.setText(next);
            }
            lastSearch = next;
        } else if ("tabs".equals(node.tag) && "selected".equals(key) && filterTabs != null
                && value != null && value.isNumber()) {
            int idx = value.asInt();
            if (filterTabs.selected() != idx) {
                filterTabs.select(idx);
            }
        } else if ("button".equals(node.tag) && "disabled".equals(key) && node.widget instanceof OreButton button) {
            boolean enabled = value == null || value.isNull() || (value.isBoolean() && !value.asBoolean());
            button.setEnabled(enabled);
        } else if ("tool-card".equals(node.tag) && "pinned".equals(key) && cards.containsKey(nid)
                && value != null && value.isBoolean()) {
            cards.get(nid).setPinned(value.asBoolean());
        }
    }

    @HostAccess.Export
    public void insertNode(int nid, int parentId, int anchorId) {
        Node node = nodes.get(nid);
        if (node == null) return;
        if (parentId == gridNid) {
            boolean existed = gridOrder.remove(Integer.valueOf(nid));
            int idx = anchorId >= 0 ? gridOrder.indexOf(anchorId) : -1;
            gridOrder.add(idx >= 0 ? idx : gridOrder.size(), nid);
            if (existed && "tool-card".equals(node.tag)) {
                toolCardsMoved++;
            }
            node.parent = parentId;
            ensureWidget(node);
            gridDirty = true;
            return;
        }
        OreWidget parentWidget = parentId == hubNid ? root : widgetOf(parentId);
        if (parentWidget == null) return;
        if (node.parent >= 0) {
            Node oldParent = nodes.get(node.parent);
            if (oldParent != null) oldParent.children.remove(Integer.valueOf(nid));
            if ("tool-card".equals(node.tag) && node.parent == gridNid) {
                gridOrder.remove(Integer.valueOf(nid));
                gridDirty = true;
            }
        }
        node.parent = parentId;
        Node parentNode = nodes.get(parentId);
        if (parentNode != null) {
            int idx = anchorId >= 0 ? parentNode.children.indexOf(anchorId) : -1;
            parentNode.children.add(idx >= 0 ? idx : parentNode.children.size(), nid);
        }
        if ("hub".equals(node.tag)) {
            return;
        }
        OreWidget child = ensureWidget(node);
        if (child == null) return;
        if (parentWidget instanceof OreLayoutGroup group && "div".equals(parentNode == null ? "" : parentNode.tag)) {
            configureDiv(parentNode, group);
            applyDivChildLayout(parentNode, node, child);
        }
        if (parentNode != null) {
            for (var existing : List.copyOf(parentWidget.children())) {
                parentWidget.removeChild(existing);
            }
            for (int cid : parentNode.children) {
                OreWidget w = widgetOf(cid);
                if (w != null) {
                    if (w.parent() != null) w.parent().removeChild(w);
                    parentWidget.addChild(w);
                }
            }
        } else {
            parentWidget.addChild(child);
        }
    }

    @HostAccess.Export
    public void removeNode(int nid) {
        Node node = nodes.get(nid);
        if (node == null) return;
        if (node.parent == gridNid) {
            gridOrder.remove(Integer.valueOf(nid));
            gridDirty = true;
        } else if (node.parent >= 0) {
            Node parent = nodes.get(node.parent);
            if (parent != null) parent.children.remove(Integer.valueOf(nid));
        }
        dropSubtree(node);
    }

    private void dropSubtree(Node node) {
        for (int childId : List.copyOf(node.children)) {
            Node child = nodes.get(childId);
            if (child != null) dropSubtree(child);
        }
        node.children.clear();
        if ("tool-card".equals(node.tag)) {
            toolCardsRemoved++;
            cards.remove(node.nid);
        }
        if (node.widget != null && node.widget.parent() != null) {
            node.widget.parent().removeChild(node.widget);
        }
        node.widget = null;
        nodes.remove(node.nid);
    }

    private OreWidget widgetOf(int nid) {
        Node node = nodes.get(nid);
        return node == null ? null : node.widget;
    }

    private OreWidget ensureWidget(Node node) {
        if (node.widget != null) return node.widget;
        return switch (node.tag) {
            case "label" -> {
                String roleStr = String.valueOf(node.props.getOrDefault("role", "label"));
                TypeRole role = switch (roleStr) {
                    case "title" -> TypeRole.TITLE;
                    case "heading" -> TypeRole.HEADING;
                    case "body" -> TypeRole.BODY;
                    default -> TypeRole.LABEL;
                };
                int width = switch (role) {
                    case TITLE -> SizeToken.MODAL_OK_W.value();
                    case HEADING -> SizeToken.TOOL_WIDTH.value();
                    default -> node.parent == gridNid ? SizeToken.MODAL_W_MD.value()
                            : SizeToken.SCENE_EXTRA_WIDE.value();
                };
                node.widget = new OreLabel(context, new LiteralText(node.text), role, LabelOverflow.ELLIPSIS, width);
                yield node.widget;
            }
            case "button" -> {
                ButtonVariant variant = "primary".equals(node.props.get("variant"))
                        ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY;
                int nid = node.nid;
                OreButton button = new OreButton(context, variant, ControlSize.MD, new LiteralText(node.text),
                        () -> emit(nid, "onClick", true));
                button.style().width(SizeToken.TAB_WIDTH_SM.value());
                Object disabled = node.props.get("disabled");
                if (disabled instanceof Boolean flag && flag) {
                    button.setEnabled(false);
                }
                node.widget = button;
                yield button;
            }
            case "tabs" -> {
                @SuppressWarnings("unchecked")
                List<String> items = (List<String>) node.props.getOrDefault("items", List.of("全部模组", "我的收藏", "可打开"));
                List<IText> labels = new ArrayList<>(items.size());
                for (String item : items) labels.add(new LiteralText(item));
                int nid = node.nid;
                filterTabs = new OreTabs(context, Orientation.HORIZONTAL, labels);
                filterTabs.setSizing(OreTabs.TabSizing.EQUAL);
                filterTabs.style().width(SizeToken.PANEL_MIN_WIDTH.value()).height(SizeToken.TAB_HEIGHT_LG.value())
                        .flexShrink(0);
                Object selected = node.props.get("selected");
                if (selected instanceof Integer idx && idx >= 0 && idx < labels.size()) {
                    filterTabs.select(idx);
                }
                filterTabs.setOnSelect(idx -> emit(nid, "onSelect", idx));
                node.widget = filterTabs;
                yield filterTabs;
            }
            case "tool-card" -> {
                int nid = node.nid;
                String id = String.valueOf(node.props.getOrDefault("id", "mod-" + nid));
                String name = String.valueOf(node.props.getOrDefault("name", id));
                String detail = String.valueOf(node.props.getOrDefault("detail", ""));
                boolean pinned = Boolean.TRUE.equals(node.props.get("pinned"));
                boolean canOpen = Boolean.TRUE.equals(node.props.get("can-open"));
                OreToolCard card = new OreToolCard(context, id, new LiteralText(name), new LiteralText(detail),
                        null, pinned, canOpen ? () -> emit(nid, "onOpen", true) : null,
                        () -> emit(nid, "onToggle", true));
                cards.put(nid, card);
                node.widget = card;
                yield card;
            }
            default -> null;
        };
    }

    private void configureDiv(Node divNode, OreLayoutGroup group) {
        String dir = String.valueOf(divNode.props.getOrDefault("direction", "row"));
        if ("column".equals(dir)) {
            group.style().direction(LayoutStyle.Direction.COLUMN);
        } else {
            group.style().direction(LayoutStyle.Direction.ROW).alignItems(LayoutStyle.Align.CENTER);
            if ("title".equals(firstRole(divNode))) {
                group.style().height(Space.XXL.value());
            } else {
                group.style().height(SizeToken.TAB_HEIGHT_LG.value());
            }
        }
    }

    private String firstRole(Node divNode) {
        for (int childId : divNode.children) {
            Node child = nodes.get(childId);
            if (child != null && child.props.containsKey("role")) {
                return String.valueOf(child.props.get("role"));
            }
        }
        return "";
    }

    private void applyDivChildLayout(Node divNode, Node childNode, OreWidget child) {
        if ("label".equals(childNode.tag) && "heading".equals(childNode.props.get("role"))) {
            child.style().flexGrow(1);
        } else if ("input".equals(childNode.tag)) {
            child.style().flexGrow(1);
        }
    }

    private void emit(int nid, String event, Object payload) {
        if (app != null) {
            app.invokeMember("emit", nid, event, payload);
        }
    }

    private void rebuildGrid() {
        if (gridContent == null) return;
        for (var child : List.copyOf(gridContent.children())) {
            if (child instanceof OreLayoutGroup row) {
                for (var item : List.copyOf(row.children())) {
                    row.removeChild(item);
                }
            }
            gridContent.removeChild(child);
        }
        OreLayoutGroup row = null;
        for (int nid : gridOrder) {
            Node node = nodes.get(nid);
            if (node == null) continue;
            OreWidget widget = ensureWidget(node);
            if (widget == null) continue;
            if (widget.parent() != null) {
                widget.parent().removeChild(widget);
            }
            if ("tool-card".equals(node.tag)) {
                if (row == null || row.children().size() == 2) {
                    row = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
                    row.style().height(SizeToken.TOOL_HEIGHT.value()).flexShrink(0);
                    gridContent.addChild(row);
                }
                row.addChild(widget);
            } else {
                var empty = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).padding(Space.LG);
                empty.addChild(widget);
                gridContent.addChild(empty);
            }
        }
        gridContent.markDirty();
        gridDirty = false;
    }

    void sync(ComponentTree tree) {
        if (searchInput != null && searchNid >= 0) {
            String current = searchInput.text();
            if (!current.equals(lastSearch)) {
                lastSearch = current;
                emit(searchNid, "onInput", current);
            }
        }
        if (gridDirty) {
            rebuildGrid();
            tree.invalidate();
        }
    }

    @HostAccess.Export
    public String toggleFavorite(String id) {
        catalog.toggleFavorite(id);
        return snapshotJson();
    }

    @HostAccess.Export
    public boolean openMod(String id) {
        if (manual) {
            return catalog.open(id);
        }
        for (Entry item : catalog.entries()) {
            if (item.id().equals(id) && item.canOpen()) {
                openedIds.add(id);
                return true;
            }
        }
        return false;
    }

    @HostAccess.Export
    public void closeHub() {
        closeRequested = true;
        if (manual) {
            onClose.run();
        }
    }

    private String snapshotJson() {
        List<Entry> items = catalog.entries();
        StringBuilder sb = new StringBuilder(256).append('[');
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            Entry item = items.get(i);
            String detail = item.canOpen() ? "打开界面  >" : "未提供入口";
            sb.append("{\"id\":").append(VueLayoutInspector.json(item.id()))
                    .append(",\"name\":").append(VueLayoutInspector.json(item.name()))
                    .append(",\"detail\":").append(VueLayoutInspector.json(detail))
                    .append(",\"favorite\":").append(item.favorite())
                    .append(",\"canOpen\":").append(item.canOpen())
                    .append('}');
        }
        return sb.append(']').toString();
    }

    int toolCardsCreated() {
        return toolCardsCreated;
    }

    int toolCardsMoved() {
        return toolCardsMoved;
    }

    int toolCardsRemoved() {
        return toolCardsRemoved;
    }

    int visibleCardCount() {
        return cards.size();
    }

    OreTabs filterTabs() {
        return filterTabs;
    }

    void resetCounters() {
        toolCardsCreated = 0;
        toolCardsMoved = 0;
        toolCardsRemoved = 0;
    }

    void toggleCard(String modId) {
        int nid = nidFor(modId);
        if (nid < 0) throw new IllegalStateException("missing card " + modId);
        emit(nid, "onToggle", true);
    }

    OreToolCard cardFor(String modId) {
        for (OreToolCard card : cards.values()) {
            if (card.toolId().equals(modId)) return card;
        }
        return null;
    }

    private int nidFor(String modId) {
        for (var entry : cards.entrySet()) {
            if (entry.getValue().toolId().equals(modId)) return entry.getKey();
        }
        return -1;
    }

    private boolean hasStatus(String expected) {
        for (Node node : nodes.values()) {
            if ("label".equals(node.tag) && node.text.contains(expected)) return true;
        }
        return false;
    }

    List<VueLayoutInspector.Issue> inspect(ComponentTree tree, String scene, boolean interactiveProbes) {
        Map<OreWidget, VueLayoutInspector.SourceRef> refs = new IdentityHashMap<>();
        Map<OreWidget, String> rawTexts = new IdentityHashMap<>();
        Map<OreWidget, TypeRole> roles = new IdentityHashMap<>();
        for (Node node : nodes.values()) {
            OreWidget widget = node.widget;
            if (widget == null || widget.parent() == null || "grid".equals(node.tag) || "div".equals(node.tag)) {
                continue;
            }
            String id = String.valueOf(node.props.getOrDefault("id", ""));
            String path = "hub > " + node.tag + "#" + (id.isEmpty() ? node.nid : id);
            int[] loc = locForTag(node.tag);
            refs.put(widget, new VueLayoutInspector.SourceRef(sourceFile, loc[0], loc[1], node.tag, id, path));
            if (widget instanceof OreLabel) {
                rawTexts.put(widget, node.text);
                String roleStr = String.valueOf(node.props.getOrDefault("role", "label"));
                roles.put(widget, switch (roleStr) {
                    case "title" -> TypeRole.TITLE;
                    case "heading" -> TypeRole.HEADING;
                    case "body" -> TypeRole.BODY;
                    default -> TypeRole.LABEL;
                });
            } else if (widget instanceof OreButton) {
                rawTexts.put(widget, node.text);
                roles.put(widget, TypeRole.LABEL);
            }
        }
        return VueLayoutInspector.inspect(tree, context, refs, rawTexts, roles, scene, interactiveProbes);
    }

    private int[] locForTag(String tag) {
        if (locations != null && locations.hasArrayElements()) {
            for (long i = 0; i < locations.getArraySize(); i++) {
                Value loc = locations.getArrayElement(i);
                if (tag.equals(loc.getMember("tag").asString())) {
                    return new int[] { loc.getMember("line").asInt(), loc.getMember("column").asInt() };
                }
            }
        }
        return new int[] { 0, 0 };
    }

    String layoutReportJson(ComponentTree tree, int scale) {
        return VueLayoutInspector.layoutReportJson(inspect(tree, "runtime", false), 0, scale);
    }

    boolean verify(ComponentTree tree) {
        switch (++ticks) {
            case 3 -> {
                var entries = catalog.entries();
                if (entries.size() < 4 || cardFor("alpha-toolkit") == null || cardFor("beta-workbench") == null
                        || cardFor("hiore-official-example") == null || cardFor("zeta-no-entry") == null) {
                    throw new IllegalStateException("expected >=4 discovered mods, got " + entries.size());
                }
                zetaWasFavorite = catalog.isFavorite("zeta-no-entry");
                if (zetaWasFavorite) {
                    emit(nidFor("zeta-no-entry"), "onToggle", true);
                }
                assertNoErrors(tree, "initial");
            }
            case 5 -> {
                beforeCard = cardFor("zeta-no-entry");
                zetaNid = nidFor("zeta-no-entry");
                beforeCreated = toolCardsCreated;
                if (beforeCard == null || beforeCard.isPinned()) {
                    throw new IllegalStateException("zeta card not ready for pin test");
                }
                emit(zetaNid, "onToggle", true);
            }
            case 7 -> {
                if (gridOrder.isEmpty() || gridOrder.getFirst() != zetaNid) {
                    throw new IllegalStateException("zeta card was not moved to top");
                }
                if (cardFor("zeta-no-entry") != beforeCard || !beforeCard.isPinned()) {
                    throw new IllegalStateException("zeta card instance was recreated or not pinned");
                }
                if (toolCardsCreated != beforeCreated) {
                    throw new IllegalStateException("pin created cards: " + beforeCreated + " -> " + toolCardsCreated);
                }
                System.out.printf(Locale.ROOT, "[Vue] HUB pinned reused=true created=%d moved=%d removed=%d%n",
                        toolCardsCreated, toolCardsMoved, toolCardsRemoved);
                pinnedShotReady = true;
            }
            case 9 -> {
                pinnedShotReady = false;
                if (filterTabs == null) throw new IllegalStateException("missing tabs");
                filterTabs.select(1);
            }
            case 11 -> {
                if (cardFor("zeta-no-entry") == null) {
                    throw new IllegalStateException("favorites tab missing zeta");
                }
                filterTabs.select(2);
            }
            case 13 -> {
                if (cardFor("zeta-no-entry") != null || cardFor("hiore-official-example") == null) {
                    throw new IllegalStateException("ready tab filter mismatch");
                }
                filterTabs.select(0);
            }
            case 15 -> searchInput.setText("alpha");
            case 17 -> {
                if (cards.size() != 1 || cardFor("alpha-toolkit") == null) {
                    throw new IllegalStateException("search alpha expected 1 card, got " + cards.size());
                }
                searchInput.setText(LONG_QUERY);
            }
            case 20 -> {
                if (!cards.isEmpty() || searchInput.scrollOffset() <= 0f) {
                    throw new IllegalStateException("empty search or scroll failed cards=" + cards.size()
                            + " scroll=" + searchInput.scrollOffset());
                }
                if (gridOrder.size() != 1 || !"没有匹配的模组".equals(nodes.get(gridOrder.getFirst()).text)) {
                    throw new IllegalStateException("missing empty state label");
                }
                assertNoErrors(tree, "long-search");
            }
            case 22 -> searchInput.setText("");
            case 24 -> {
                if (cards.size() < 4 || searchInput.scrollOffset() != 0f) {
                    throw new IllegalStateException("restore search failed cards=" + cards.size());
                }
                int exampleNid = nidFor("hiore-official-example");
                emit(exampleNid, "onOpen", true);
            }
            case 26 -> {
                if (!openedIds.contains("hiore-official-example") || !hasStatus("已打开 hiore-official-example")) {
                    throw new IllegalStateException("open mod callback mismatch");
                }
                if (catalog.isFavorite("zeta-no-entry") != zetaWasFavorite) {
                    catalog.toggleFavorite("zeta-no-entry");
                }
                assertNoErrors(tree, "final");
                System.out.printf(Locale.ROOT, "[Vue] HUB passed created=%d moved=%d removed=%d opened=%s%n",
                        toolCardsCreated, toolCardsMoved, toolCardsRemoved, openedIds);
            }
            default -> { }
        }
        if (!tree.failures().isEmpty()) {
            throw new IllegalStateException("native hub failure " + tree.failures());
        }
        return ticks >= 28;
    }

    private void assertNoErrors(ComponentTree tree, String phase) {
        for (VueLayoutInspector.Issue issue : inspect(tree, phase, false)) {
            if ("error".equals(issue.severity())) {
                throw new IllegalStateException("hub layout error in " + phase + ": " + issue);
            }
        }
    }
}
