package dev.hiore.components.scene;

import dev.hiore.api.FitPolicy;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.IconKey;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreIconButton;
import dev.hiore.components.OreIcons;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreTabs;
import dev.hiore.components.OreToolCard;
import dev.hiore.components.Orientation;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.TextAlign;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.List;
import java.util.function.Supplier;

/** A fitted catalogue. The source returns pinned tools first, sorted within each group. */
public final class ToolHubScene {
    public record Tool(String id, String name, String detail, IconKey icon, boolean favorite,
                       Runnable open, Runnable toggle) {
    }

    public record Labels(String title, String all, String favorites, String ready, String empty, String hint, String back) {
    }

    private ToolHubScene() {
    }

    public static SceneModel create(Supplier<List<Tool>> source, Labels labels, Runnable close) {
        return new SceneModel(SizeToken.HUB_WIDTH.value(), SizeToken.HUB_HEIGHT.value(), OreTokens.DARK,
                Space.LG, Space.SM, List.of(ctx -> header(ctx, labels, close),
                ctx -> directory(ctx, labels, source),
                ctx -> footer(ctx, labels)),
                FitPolicy.CONTAIN, 0.1f, 16f, Space.SM.value(), 0);
    }

    private static OreLabel label(ComponentContext ctx, String text, TypeRole role, SizeToken width) {
        return new OreLabel(ctx, new LiteralText(text), role, LabelOverflow.ELLIPSIS, width.value());
    }

    private static OreLayoutGroup footer(ComponentContext ctx, Labels labels) {
        var row = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW);
        row.style().justifyContent(LayoutStyle.Justify.SPACE_BETWEEN);
        row.addChild(label(ctx, labels.hint(), TypeRole.LABEL, SizeToken.MODAL_W_MD));
        row.addChild(new OreLabel(ctx, new LiteralText(labels.back()), TypeRole.LABEL, LabelOverflow.ELLIPSIS,
                SizeToken.TAB_WIDTH_SM.value(), 1, TextAlign.END));
        return row;
    }

    private static OreLayoutGroup header(ComponentContext ctx, Labels labels, Runnable close) {
        var row = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.MD);
        row.style().height(Space.XXL.value()).alignItems(LayoutStyle.Align.CENTER);
        row.addChild(label(ctx, "HIORE", TypeRole.TITLE, SizeToken.MODAL_OK_W));
        var title = label(ctx, labels.title(), TypeRole.HEADING, SizeToken.TOOL_WIDTH);
        title.style().flexGrow(1);
        row.addChild(title);
        var exit = new OreIconButton(ctx, OreIcons.CLOSE, SizeToken.ICON_MD, close);
        exit.style().width(Space.XL.value()).height(Space.XL.value());
        row.addChild(exit);
        return row;
    }

    private static OreLayoutGroup directory(ComponentContext ctx, Labels labels, Supplier<List<Tool>> source) {
        var body = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.MD);
        body.style().height(0).flexGrow(1);
        var grid = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).gap(Space.SM).padding(Space.XS);
        var scroll = new OreScrollPane(ctx, grid, ScrollBarPolicy.AUTO);
        scroll.style().height(0).flexGrow(1);
        var tabs = new OreTabs(ctx, Orientation.HORIZONTAL, List.of(new LiteralText(labels.all()),
                new LiteralText(labels.favorites()), new LiteralText(labels.ready())));
        tabs.setSizing(OreTabs.TabSizing.EQUAL);
        tabs.style().width(SizeToken.SCENE_EXTRA_WIDE.value()).height(SizeToken.TAB_HEIGHT_LG.value());
        body.addChild(tabs).addChild(scroll);
        Runnable refresh = () -> populate(ctx, labels, source, grid, scroll, tabs.selected());
        tabs.setOnSelect(index -> refresh.run());
        refresh.run();
        return body;
    }

    private static void populate(ComponentContext ctx, Labels labels, Supplier<List<Tool>> source,
                                 OreLayoutGroup grid, OreScrollPane scroll, int filter) {
        scroll.scrollBy(-scroll.scrollY());
        for (var child : List.copyOf(grid.children())) {
            grid.removeChild(child);
        }
        OreLayoutGroup row = null;
        for (Tool tool : source.get()) {
            if ((filter == 1 && !tool.favorite()) || (filter == 2 && tool.open() == null)) {
                continue;
            }
            if (row == null || row.children().size() == 2) {
                row = new OreLayoutGroup(ctx, LayoutStyle.Direction.ROW).gap(Space.SM);
                row.style().height(SizeToken.TOOL_HEIGHT.value()).flexShrink(0);
                grid.addChild(row);
            }
            row.addChild(new OreToolCard(ctx, tool.id(), new LiteralText(tool.name()),
                    new LiteralText(tool.detail()), tool.icon(), tool.favorite(), tool.open(), () -> {
                        tool.toggle().run();
                        populate(ctx, labels, source, grid, scroll, filter);
                    }));
        }
        if (row == null) {
            var empty = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN).padding(Space.LG);
            empty.addChild(label(ctx, labels.empty(), TypeRole.BODY, SizeToken.MODAL_W_MD));
            grid.addChild(empty);
        }
        grid.markDirty();
    }
}
