package dev.hiore.components.scene;

import dev.hiore.api.FitPolicy;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.IconKey;
import dev.hiore.components.InputValidation;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreDivider;
import dev.hiore.components.OreIcon;
import dev.hiore.components.OreIconButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreTextField;
import dev.hiore.components.OreToolCard;
import dev.hiore.components.Orientation;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.TextAlign;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.core.geom.Insets;
import dev.hiore.core.text.TextGeometry;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Open modern web-style mod portal: transparent floating stage, centered hero header + Spotlight
 * pill search bar, wide horizontal nav-site cards ({@code 228×62}, 3 columns on standard
 * {@code 744×465} screens and 4 columns on 21:9 ultrawide {@code 980×465} screens), pinned section
 * separated by a divider, and Windows Start Menu style A–Z standalone letter rows (empty letters hidden).
 */
public final class ToolHubScene {
    public enum LayoutMode {
        STANDARD,
        ULTRAWIDE
    }

    private static final int SEARCH_MAX_LENGTH = 48;
    private static final Comparator<Tool> BY_NAME = Comparator
            .comparing(Tool::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Tool::id);
    private static final Comparator<Character> BY_INITIAL = (a, b) -> {
        if (a.equals(b)) {
            return 0;
        }
        if (a == '#') {
            return 1;
        }
        if (b == '#') {
            return -1;
        }
        return Character.compare(a, b);
    };

    public record Tool(String id, String name, String detail, IconKey icon, String textureIconId,
                       boolean favorite, Runnable open, Runnable toggle) {
        public Tool(String id, String name, String detail, IconKey icon, boolean favorite,
                    Runnable open, Runnable toggle) {
            this(id, name, detail, icon, null, favorite, open, toggle);
        }
    }

    public record Labels(String title, String searchPlaceholder, String empty) {
    }

    private ToolHubScene() {
    }

    public static SceneModel create(Supplier<List<Tool>> source, Labels labels, Runnable close) {
        return create(source, labels, OreTokens.DARK, close, null, LayoutMode.STANDARD);
    }

    public static SceneModel create(Supplier<List<Tool>> source, Labels labels, OreTheme theme,
                                    Runnable close, Runnable onToggleTheme) {
        return create(source, labels, theme, close, onToggleTheme, LayoutMode.STANDARD);
    }

    public static SceneModel create(Supplier<List<Tool>> source, Labels labels, OreTheme theme,
                                    Runnable close, Runnable onToggleTheme, LayoutMode layoutMode) {
        OreTheme activeTheme = theme == null ? OreTokens.DARK : theme;
        LayoutMode mode = layoutMode == null ? LayoutMode.STANDARD : layoutMode;
        int columns = mode == LayoutMode.ULTRAWIDE ? 4 : 3;
        int width = mode == LayoutMode.ULTRAWIDE
                ? SizeToken.HUB_ULTRAWIDE_WIDTH.value() : SizeToken.HUB_DRAWER_WIDTH.value();
        int height = mode == LayoutMode.ULTRAWIDE
                ? SizeToken.HUB_ULTRAWIDE_HEIGHT.value() : SizeToken.HUB_DRAWER_HEIGHT.value();
        return new SceneModel(width, height,
                activeTheme, Space.MD, Space.XS,
                List.of(ctx -> buildBody(ctx, source, labels, close, onToggleTheme, columns)),
                FitPolicy.CONTAIN, 0.1f, 16f, Space.SM.value(), 0)
                .withTransparentRoot();
    }

    private static OreLayoutGroup buildBody(ComponentContext ctx, Supplier<List<Tool>> source,
                                            Labels labels, Runnable close, Runnable onToggleTheme,
                                            int columns) {
        OreLayoutGroup root = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.XS);
        root.style().height(0f).flexGrow(1f);

        int btnSize = SizeToken.CONTROL_HEIGHT_LG.value();
        int countW = SizeToken.MODAL_OK_W.value();
        int buttonsW = onToggleTheme != null ? btnSize * 2 + Space.SM.value() : btnSize;
        int rightClusterWidth = countW + Space.SM.value() + buttonsW;

        // Row 1: Optically centered [logo + title] with mirrored right cluster (count + theme + close)
        OreLayoutGroup heroRow = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.SM);
        heroRow.style().height(btnSize)
                .alignItems(LayoutStyle.Align.CENTER).flexGrow(0f);

        OreLayoutGroup leftBalance = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW);
        leftBalance.style().width(rightClusterWidth).flexGrow(0f);
        heroRow.addChild(leftBalance);

        OreLayoutGroup heroCenter = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.SM);
        heroCenter.style().width(0f).flexGrow(1f)
                .justifyContent(LayoutStyle.Justify.CENTER)
                .alignItems(LayoutStyle.Align.CENTER);
        heroCenter.addChild(new OreIcon(ctx, OreToolCard.SVG_HUB_LOGO, SizeToken.HUB_TILE_ICON.value(),
                ColorRole.ACCENT_HIGHLIGHT));
        LiteralText titleText = new LiteralText(labels.title());
        int titleW = Math.min(SizeToken.TAB_WIDTH_SM.value(),
                (int) Math.ceil(ctx.textMeasurer().measure(titleText, TypeRole.TITLE, 0f).width()) + Space.XXS.value());
        OreLabel title = new OreLabel(ctx, titleText, TypeRole.TITLE,
                LabelOverflow.ELLIPSIS, Math.max(Space.XXL.value(), titleW), 1, TextAlign.START);
        heroCenter.addChild(title);
        heroRow.addChild(heroCenter);

        OreLayoutGroup rightCluster = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.SM);
        rightCluster.style().width(rightClusterWidth).flexGrow(0f).alignItems(LayoutStyle.Align.CENTER);
        OreLabel countLabel = new OreLabel(ctx, new LiteralText(""), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, countW, 1, TextAlign.END);
        rightCluster.addChild(countLabel);
        if (onToggleTheme != null) {
            OreIconButton themeBtn = new OreIconButton(ctx, OreToolCard.SVG_THEME, SizeToken.ICON_MD, onToggleTheme)
                    .setIconColor(ColorRole.TEXT_SECONDARY)
                    .setHoverColor(ColorRole.TEXT_PRIMARY)
                    .setHitPadding(Space.XXS);
            themeBtn.style().width(btnSize).height(btnSize).flexGrow(0f);
            rightCluster.addChild(themeBtn);
        }
        OreIconButton exit = new OreIconButton(ctx, OreToolCard.SVG_CLOSE, SizeToken.ICON_MD, close)
                .setIconColor(ColorRole.TEXT_SECONDARY)
                .setHoverColor(ColorRole.TEXT_PRIMARY)
                .setHitPadding(Space.XXS);
        exit.style().width(btnSize).height(btnSize).flexGrow(0f);
        rightCluster.addChild(exit);
        heroRow.addChild(rightCluster);
        root.addChild(heroRow);

        // Row 2: Centered Spotlight pill search bar with SVG leading icon
        OreLayoutGroup searchRow = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW);
        searchRow.style().height(btnSize)
                .justifyContent(LayoutStyle.Justify.CENTER)
                .alignItems(LayoutStyle.Align.CENTER)
                .flexGrow(0f);
        OreTextField search = new OreTextField(ctx, InputValidation.SEARCH, SEARCH_MAX_LENGTH)
                .setLeadingIcon(OreToolCard.SVG_SEARCH);
        search.setPlaceholder(new LiteralText(labels.searchPlaceholder()));
        search.style().width(SizeToken.MODAL_W_MD.value()).height(btnSize).flexGrow(0f);
        searchRow.addChild(search);
        root.addChild(searchRow);

        // Open frameless scrollable directory (3*228 + 2*8 = 700 in 720, or 4*228 + 3*8 = 936 in 956)
        int padXs = Space.XS.value();
        int padSm = Space.SM.value();
        int rowGap = Space.XS.value() + Space.XXS.value();
        OreLayoutGroup grid = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN);
        grid.style().gap(rowGap).padding(new Insets(padXs, padSm, padXs, padSm));
        OreScrollPane scroll = new OreScrollPane(ctx, grid, ScrollBarPolicy.AUTO)
                .setBackgroundVisible(false);
        scroll.style().height(0f).flexGrow(1f);
        root.addChild(scroll);

        Map<String, OreToolCard> cache = new HashMap<>();
        Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = () -> populate(ctx, labels, source, grid, scroll, countLabel, search.text(),
                cache, refreshRef[0], columns);
        search.setOnChange(ignored -> refreshRef[0].run());
        refreshRef[0].run();
        return root;
    }

    private static void populate(ComponentContext ctx, Labels labels, Supplier<List<Tool>> source,
                                 OreLayoutGroup grid, OreScrollPane scroll, OreLabel countLabel,
                                 String query, Map<String, OreToolCard> cache, Runnable refresh,
                                 int columns) {
        scroll.scrollTo(0f);
        for (var child : List.copyOf(grid.children())) {
            grid.removeChild(child);
        }
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Tool> pinned = new ArrayList<>();
        List<Tool> unpinned = new ArrayList<>();
        var removedIds = new HashSet<>(cache.keySet());
        for (Tool tool : source.get()) {
            removedIds.remove(tool.id());
            if (!needle.isEmpty()
                    && !tool.name().toLowerCase(Locale.ROOT).contains(needle)
                    && !tool.id().toLowerCase(Locale.ROOT).contains(needle)
                    && (tool.detail() == null || !tool.detail().toLowerCase(Locale.ROOT).contains(needle))) {
                OreToolCard hidden = cache.get(tool.id());
                if (hidden != null) {
                    hidden.updateActions(null, null);
                }
                continue;
            }
            if (tool.favorite()) {
                pinned.add(tool);
            } else {
                unpinned.add(tool);
            }
        }
        for (String id : removedIds) {
            cache.remove(id).updateActions(null, null);
        }
        int total = pinned.size() + unpinned.size();
        countLabel.setText(new LiteralText(total + " 个模组"));

        if (total == 0) {
            int padLg = Space.LG.value();
            OreSurface emptyCard = new OreSurface(ctx, SurfaceVariant.CARD);
            emptyCard.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XS.value())
                    .padding(new Insets(padLg, padLg, padLg, padLg))
                    .alignItems(LayoutStyle.Align.CENTER);
            emptyCard.addChild(new OreLabel(ctx, new LiteralText(labels.empty()), TypeRole.BODY,
                    LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_MD.value(), 1, TextAlign.CENTER));
            grid.addChild(emptyCard);
            grid.markDirty();
            return;
        }

        if (!pinned.isEmpty()) {
            pinned.sort(BY_NAME);
            OreLayoutGroup pinHeader = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.XS);
            pinHeader.style().height(SizeToken.BADGE_HEIGHT.value())
                    .alignItems(LayoutStyle.Align.CENTER)
                    .padding(new Insets(0f, 0f, 0f, Space.XXS.value()));
            pinHeader.addChild(new OreIcon(ctx, OreToolCard.SVG_STAR_FILLED,
                    SizeToken.ICON_SM.value() + Space.XXS.value(), ColorRole.TOAST_WARNING_ACCENT));
            pinHeader.addChild(new OreLabel(ctx, new LiteralText("已收藏"), TypeRole.CAPTION,
                    LabelOverflow.ELLIPSIS, SizeToken.TAB_WIDTH_SM.value(), 1, TextAlign.START)
                    .setColorOverride(ColorRole.TOAST_WARNING_ACCENT));
            grid.addChild(pinHeader);
            appendRows(ctx, grid, pinned, cache, refresh, columns);
        }

        if (!pinned.isEmpty() && !unpinned.isEmpty()) {
            OreLayoutGroup sep = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN);
            sep.style().padding(new Insets(Space.XS.value(), 0f, Space.XS.value(), 0f)).flexGrow(0f);
            sep.addChild(new OreDivider(ctx, Orientation.HORIZONTAL));
            grid.addChild(sep);
        }

        if (!unpinned.isEmpty()) {
            Map<Character, List<Tool>> groups = new TreeMap<>(BY_INITIAL);
            for (Tool tool : unpinned) {
                char initial = TextGeometry.initialGroup(tool.name());
                groups.computeIfAbsent(initial, ignored -> new ArrayList<>()).add(tool);
            }
            int groupIdx = 0;
            for (Map.Entry<Character, List<Tool>> entry : groups.entrySet()) {
                List<Tool> group = entry.getValue();
                group.sort(BY_NAME);
                int topPad = groupIdx == 0 ? 0 : Space.XS.value();
                OreLayoutGroup letterRow = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW);
                letterRow.style().height(SizeToken.BADGE_HEIGHT.value() + topPad)
                        .alignItems(LayoutStyle.Align.CENTER)
                        .padding(new Insets(topPad, 0f, 0f, Space.XXS.value()));
                letterRow.addChild(new OreLabel(ctx, new LiteralText(String.valueOf(entry.getKey())),
                        TypeRole.HEADING, LabelOverflow.CLIP, Space.XL.value(), 1, TextAlign.START)
                        .setColorOverride(ColorRole.TEXT_PRIMARY));
                grid.addChild(letterRow);
                appendRows(ctx, grid, group, cache, refresh, columns);
                groupIdx++;
            }
        }
        grid.markDirty();
    }

    private static void appendRows(ComponentContext ctx, OreLayoutGroup grid, List<Tool> tools,
                                   Map<String, OreToolCard> cache, Runnable refresh, int columns) {
        OreLayoutGroup row = null;
        for (Tool tool : tools) {
            if (row == null || row.children().size() == columns) {
                row = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.SM);
                row.style().height(SizeToken.HUB_TILE_HEIGHT.value()).flexShrink(0);
                grid.addChild(row);
            }
            Runnable toggleAction = tool.toggle() == null ? refresh : () -> {
                tool.toggle().run();
                refresh.run();
            };
            OreToolCard card = cache.get(tool.id());
            LiteralText name = new LiteralText(tool.name());
            LiteralText detail = new LiteralText(tool.detail() == null ? tool.id() : tool.detail());
            if (card == null) {
                card = new OreToolCard(ctx, tool.id(), name, detail, tool.icon(), tool.favorite(),
                        tool.open(), toggleAction, OreToolCard.CardStyle.TILE)
                        .setTextureIconId(tool.textureIconId());
                cache.put(tool.id(), card);
            } else {
                card.updateContent(name, detail);
                card.updateIcon(tool.icon(), tool.textureIconId());
                card.setPinned(tool.favorite());
                card.updateActions(tool.open(), toggleAction);
            }
            row.addChild(card);
        }
    }
}
