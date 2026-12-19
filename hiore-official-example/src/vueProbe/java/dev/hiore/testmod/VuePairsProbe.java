package dev.hiore.testmod;

import dev.hiore.components.ComponentTree;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.OreBox;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreToggle;
import dev.hiore.components.OreVirtualList;
import dev.hiore.components.RowHeightPolicy;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.platform.IInputEvent.Kind;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.Motion;
import dev.hiore.theme.TypeRole;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import org.graalvm.polyglot.Value;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Uses the same keyed Vue model as the Node probe, with an actual client host. */
final class VuePairsProbe {
    private static final float HEIGHT = SizeToken.CONTROL_HEIGHT_MD.value();
    private final Map<Integer, OreToggle[]> active = new HashMap<>();
    private final List<Integer> original;
    private List<Integer> keys;
    private List<Integer> window;
    private OreVirtualList<Integer> list;
    private OreScrollPane pane;
    private int epoch;
    private int accepted;

    record Press(int page, int epoch, int key, int col, float x, float y, String ticket) {}
    private String delayed;
    private String latest;

    private final int page;
    private int ticks;
    private Press press;

    private final boolean manual;
    private OreLabel status;
    private int first = -1;
    private boolean reverse;
    private boolean even;
    private boolean rebuild;
    private boolean restart;
    private boolean schedule;
    private int requested;
    private long deadline;
    private int refreshAt;
    private final OreButton[] controls = new OreButton[4];
    private boolean dirtyWindow;
    private int previewStage;

    VuePairsProbe(int size, int page, boolean manual) {
        this.manual = manual;
        this.page = page;
        original = IntStream.range(0, size).boxed().toList();
        keys = original;
    }

    int page() {
        return page;
    }

    Press pending() {
        return press;
    }

    SceneModel scene() {
        if (manual) return previewScene();
        return new SceneModel(SizeToken.TAB_WIDTH_LG, SizeToken.SCROLL_HEIGHT, OreTokens.MODERN,
                Space.NONE, Space.NONE, List.of(ctx -> {
                    list = new OreVirtualList<>(ctx, RowHeightPolicy.ESTIMATED, HEIGHT, keys, (context, id) -> {
                        if (id == 2) throw new IllegalStateException("probe fault slot");
                        var row = new OreBox(context);
                        row.style().direction(LayoutStyle.Direction.ROW).height(HEIGHT);
                        var cells = new OreToggle[]{new OreToggle(context), new OreToggle(context)};
                        for (var cell : cells) row.addChild(cell);
                        active.put(id, cells);
                        return row;
                    });
                    float height = SizeToken.TAB_WIDTH_LG.value();
                    list.style().height(height).minHeight(height);
                    pane = new OreScrollPane(ctx, list, ScrollBarPolicy.ALWAYS);
                    pane.style().height(SizeToken.SCROLL_HEIGHT.value());
                    return pane;
                }));
    }

    private SceneModel previewScene() {
        return new SceneModel(SizeToken.TABVIEW_DEFAULT_WIDTH, SizeToken.PANEL_MIN_WIDTH, OreTokens.MODERN,
                Space.MD, Space.SM, List.of(ctx -> new OreLabel(ctx, new LiteralText("HiOre   /   Vue   ·   双列状态复测"),
                        TypeRole.TITLE, LabelOverflow.CLIP, SizeToken.TABVIEW_DEFAULT_WIDTH.value()),
                ctx -> {
                    var bar = new OreBox(ctx);
                    bar.style().direction(LayoutStyle.Direction.ROW).gap(Space.XS.value()).height(HEIGHT);
                    String[] labels = {"倒序切换", "偶数筛选", "延迟关闭 A", "重开页面"};
                    Runnable[] actions = {() -> { reverse = !reverse; rebuild = true; },
                            () -> { even = !even; rebuild = true; }, () -> schedule = true, () -> restart = true};
                    for (int i = 0; i < labels.length; i++) {
                        var button = new OreButton(ctx, i == 2 ? ButtonVariant.PRIMARY : ButtonVariant.SECONDARY,
                                ControlSize.MD, new LiteralText(labels[i]), actions[i]);
                        button.style().width(SizeToken.BADGE_MIN_WIDTH.value());
                        controls[i] = button;
                        bar.addChild(button);
                    }
                    return bar;
                }, ctx -> {
                    list = new OreVirtualList<>(ctx, RowHeightPolicy.FIXED, HEIGHT, keys, (context, id) -> {
                        dirtyWindow = true;
                        var row = new OreBox(context);
                        row.style().direction(LayoutStyle.Direction.ROW).height(HEIGHT);
                        row.addChild(new OreLabel(context, new LiteralText("记录  #" + id), TypeRole.LABEL,
                                LabelOverflow.CLIP, SizeToken.TAB_WIDTH_MD.value()));
                        var cells = new OreToggle[]{new OreToggle(context), new OreToggle(context)};
                        for (int col = 0; col < cells.length; col++) {
                            row.addChild(new OreLabel(context, new LiteralText(col == 0 ? "A" : "B"), TypeRole.LABEL,
                                    LabelOverflow.CLIP, SizeToken.TOAST_MIN_HEIGHT.value()));
                            row.addChild(cells[col]);
                            cells[col].style().width(SizeToken.TOAST_MIN_HEIGHT.value());
                        }
                        active.put(id, cells);
                        return row;
                    });
                    list.style().height(HEIGHT * 6);
                    return list;
                }, ctx -> status = new OreLabel(ctx, new LiteralText("滚动列表或切换任一开关"),
                        TypeRole.LABEL, LabelOverflow.CLIP, SizeToken.TABVIEW_DEFAULT_WIDTH.value()),
                ctx -> new OreLabel(ctx, new LiteralText("延迟关闭 A 作用于首个完整可见行，等待时可手动修改。"),
                        TypeRole.CAPTION, LabelOverflow.CLIP, SizeToken.TABVIEW_DEFAULT_WIDTH.value())));
    }

    boolean preview(Value app) {
        if (restart) return true;
        if (rebuild) {
            var next = original.stream().filter(id -> !even || id % 2 == 0).toList();
            replace(app, reverse ? next.reversed() : next);
            rebuild = false;
            first = list.firstVisibleIndex();
            status.setText(new LiteralText(keys.size() + " 条记录  ·  " + (reverse ? "倒序" : "正序")));
        }
        if (dirtyWindow || first != list.firstVisibleIndex() || window == null || window.size() != list.instantiatedRows()) {
            sync(app);
            first = list.firstVisibleIndex();
        }
        if (refreshAt != accepted) {
            receive(app);
            refreshAt = accepted;
        }
        if (schedule) {
            requested = keys.get((int) Math.ceil(list.scroll() / HEIGHT));
            delayed = app.invokeMember("request", requested, 0).asString();
            deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(Motion.TOAST_DWELL.millis());
            schedule = false;
            status.setText(new LiteralText("#" + requested + "  ·  等待关闭 A，手动修改 A 可取消"));
        }
        if (delayed != null && System.nanoTime() >= deadline) {
            boolean applied = app.invokeMember("resolve", delayed, requested, 0, 0).asBoolean();
            delayed = null;
            receive(app);
            status.setText(new LiteralText("#" + requested + (applied ? "  ·  已关闭 A" : "  ·  已忽略过期结果")));
        }
        if (++ticks == 2) System.out.println("[Vue] manual ready page=" + page + " rows=" + active.size());
        return false;
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException(reason);
    }

    private static void detach(OreToggle[] cells) {
        for (var cell : cells) cell.setOnChanged(null);
    }

    void unbind() {
        active.values().forEach(VuePairsProbe::detach);
        active.clear();
    }

    private void sync(Value app) {
        dirtyWindow = false;
        int start = list.firstVisibleIndex();
        window = keys.subList(start, start + list.instantiatedRows()).stream().filter(id -> manual || id != 2).toList();
        active.entrySet().removeIf(entry -> {
            if (window.contains(entry.getKey())) return false;
            detach(entry.getValue());
            return true;
        });
        int token = app.invokeMember("window", window.toArray()).asInt();
        check(token == ++epoch, "window epoch");
        for (int id : window) {
            for (int column = 0; column < 2; column++) {
                int col = column;
                active.get(id)[col].setOnChanged(on -> {
                    check(app.invokeMember("input", page, token, id, col, on ? 1 : 0).asBoolean(), "input");
                    accepted++;
                    if (manual) status.setText(new LiteralText("#" + id + (col == 0 ? "  A" : "  B")
                            + (on ? "  ·  已打开" : "  ·  已关闭")));
                });
            }
        }
        receive(app);
    }

    private void receive(Value app) {
        String[] data = app.invokeMember("snapshot").asString().split(" ");
        check(data.length == 1 + 2 * window.size() && Integer.parseInt(data[0]) == epoch, "snapshot");
        int i = 1;
        for (int id : window) {
            check(Integer.parseInt(data[i++]) == id, "key order");
            int bits = Integer.parseInt(data[i++]);
            check(bits >= 0 && bits < 4, "invalid state");
            for (int col = 0; col < 2; col++) {
                var cell = active.get(id)[col];
                boolean value = (bits & (1 << col)) != 0;
                if (cell.isOn() != value) cell.setOn(value);
            }
        }
    }

    private void replace(Value app, List<Integer> next) {
        unbind();
        keys = next;
        list.setItems(keys);
        list.setScroll(0);
        sync(app);
    }

    private void down(ComponentTree tree, int key, int col) {
        var cell = active.get(key)[col];
        float x = cell.bounds().x() + Space.XS.value();
        float y = cell.bounds().y() - (manual ? 0 : pane.scrollY()) + Space.XS.value();
        check(tree.dispatch(new InputEvent(Kind.POINTER_DOWN, x, y, 0, 0, 0)), "pointer down");
        check(tree.focused() == cell, "wrong column");
        press = new Press(page, epoch, key, col, x, y, delayed);
    }

    private void up(ComponentTree tree, Value app, Press event, boolean valid) {
        int before = accepted;
        boolean handled = tree.dispatch(new InputEvent(Kind.POINTER_UP, event.x(), event.y(), 0, 0, 0));
        check(handled == valid && accepted == before + (valid ? 1 : 0), "release at tick " + ticks);
        if (!valid) {
            check(!app.invokeMember("input", event.page(), event.epoch(), event.key(), event.col(), 1)
                    .asBoolean(), "stale event accepted");
        }
        receive(app);
        press = null;
    }

    private void verifyState() {
        check(active.get(1)[0].isOn() && !active.get(1)[1].isOn(), "first pair");
        check(!active.get(3)[0].isOn() && active.get(3)[1].isOn(), "second pair");
    }

    private void click(ComponentTree tree, Value app, int key, int col) {
        down(tree, key, col);
        up(tree, app, press, true);
    }

    boolean checkPreview(ComponentTree tree, Value app) {
        switch (ticks) {
            case 4 -> click(tree, app, 0, 0);
            case 5 -> controls[1].keyPressed(KeyCodes.SPACE, 0);
            case 7 -> {
                check(keys.size() == original.size() / 2 && active.get(0)[0].isOn(), "filter");
                controls[0].keyPressed(KeyCodes.SPACE, 0);
            }
            case 9 -> {
                check(keys.getFirst() == original.size() - 2, "reverse");
                controls[0].keyPressed(KeyCodes.SPACE, 0);
                controls[1].keyPressed(KeyCodes.SPACE, 0);
            }
            case 11 -> {
                list.setScroll(list.contentHeight());
                list.setScroll(0);
            }
            case 13 -> {
                check(active.get(0)[0].isOn(), "same tick scroll");
                controls[2].keyPressed(KeyCodes.SPACE, 0);
            }
            case 15 -> click(tree, app, 0, 1);
            default -> { }
        }
        if (ticks <= 15) return false;
        if (previewStage == 1 && delayed != null) {
            click(tree, app, 0, 0);
            previewStage = 2;
            return false;
        }
        if (delayed != null || schedule) return false;
        if (previewStage == 0) {
            check(!active.get(0)[0].isOn() && active.get(0)[1].isOn(), "independent async result");
            controls[2].keyPressed(KeyCodes.SPACE, 0);
            previewStage = 1;
            return false;
        }
        check(previewStage == 2 && active.get(0)[0].isOn() && active.get(0)[1].isOn(), "late overwrite");
        return true;
    }

    boolean tick(ComponentTree tree, Value app, Press previous) {
        if (previous != null) return reopen(tree, app, previous);
        switch (++ticks) {
            case 1 -> {
                sync(app);
                delayed = app.invokeMember("request", 1, 0).asString();
                check(tree.failures().size() == 1 && !active.containsKey(2), "fault isolation");
                down(tree, 1, 0);
            }
            case 2 -> {
                up(tree, app, press, true);
                check(!app.invokeMember("resolve", delayed, 1, 0, 0).asBoolean(), "local edit lost");
                delayed = app.invokeMember("request", 3, 0).asString();
            }
            case 3 -> {
                pane.scrollBy(HEIGHT);
                list.setScroll(HEIGHT);
                check(pane.scrollY() == HEIGHT && list.scroll() == HEIGHT, "nested offsets");
                sync(app);
                check(!app.invokeMember("resolve", delayed, 3, 0, 1).asBoolean(), "stale window");
            }
            case 4 -> down(tree, 3, 1);
            case 5 -> up(tree, app, press, true);
            case 6 -> down(tree, 3, 0);
            case 7 -> up(tree, app, press, true);
            case 8 -> {
                check(active.get(3)[0].isOn() && active.get(3)[1].isOn(), "independent columns");
                check(tree.dispatch(new InputEvent(Kind.KEY_DOWN, 0, 0, KeyCodes.SPACE, 0, 0)), "space");
                receive(app);
                verifyState();
            }
            case 9 -> {
                list.setScroll(list.contentHeight());
                sync(app);
                check(tree.focused() == null && active.containsKey(original.size() - 1), "tail");
            }
            case 10 -> {
                pane.scrollBy(-HEIGHT);
                list.setScroll(0);
                sync(app);
                verifyState();
            }
            case 11 -> down(tree, 1, 1);
            case 12 -> replace(app, List.of(3, 0, 1, 2));
            case 13 -> {
                up(tree, app, press, false);
                check(!active.get(0)[1].isOn(), "reorder activated replacement");
                verifyState();
            }
            case 14 -> down(tree, 3, 0);
            case 15 -> replace(app, List.of(1, 0));
            case 16 -> {
                up(tree, app, press, false);
                check(!app.invokeMember("input", page, epoch, 3, 1, 0).asBoolean(), "hidden key");
            }
            case 17 -> {
                replace(app, original);
                verifyState();
                check(accepted == 4 && tree.failures().size() == 1, "unexpected callbacks");
            }
            case 18 -> {
                delayed = app.invokeMember("request", 0, 0).asString();
                latest = app.invokeMember("request", 0, 0).asString();
            }
            case 19 -> {
                check(app.invokeMember("resolve", latest, 0, 0, 1).asBoolean(), "latest dropped");
                receive(app);
                check(active.get(0)[0].isOn(), "no native update");
            }
            case 20 -> {
                check(!app.invokeMember("resolve", delayed, 0, 0, 0).asBoolean(), "out of order");
                check(!app.invokeMember("resolve", latest, 0, 0, 0).asBoolean(), "duplicate");
                receive(app);
                check(active.get(0)[0].isOn() && accepted == 4, "silent patch");
                delayed = app.invokeMember("request", 1, 1).asString();
                down(tree, 1, 1);
            }
            case 21 -> { return true; }
            default -> throw new IllegalStateException("unexpected tick");
        }
        return false;
    }

    private boolean reopen(ComponentTree tree, Value app, Press previous) {
        switch (++ticks) {
            case 1 -> sync(app);
            case 2 -> {
                up(tree, app, previous, false);
                latest = app.invokeMember("request", 1, 1).asString();
                check(!app.invokeMember("resolve", previous.ticket(), 1, 1, 1).asBoolean(), "old page");
                // The new page reuses epoch 1, so only the page identity can reject this replay.
                check(!app.invokeMember("input", previous.page(), epoch, 1, 0, 1).asBoolean(), "page collision");
                for (var cells : active.values()) {
                    check(!cells[0].isOn() && !cells[1].isOn(), "retained page state");
                }
            }
            case 3 -> down(tree, 1, 1);
            case 4 -> {
                up(tree, app, press, true);
                check(accepted == 1 && active.get(1)[1].isOn(), "new input");
                delayed = app.invokeMember("request", 1, 1).asString();
                return true;
            }
            default -> throw new IllegalStateException("unexpected reopen tick");
        }
        return false;
    }

    void verifyClosed(Value app) {
        if (manual) return;
        check(!app.invokeMember("resolve", delayed, 1, 1, 0).asBoolean(), "result after close");
        check(!app.invokeMember("input", page, epoch, 1, 0, 0).asBoolean(), "input after close");
        System.out.println("[Vue] PAIRS passed epochs=" + epoch + " inputs=" + accepted + " ticks=" + ticks);
    }
}
