package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.ScrollPhysics;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutEngine;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.SizeToken;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Virtualised list. {@code FIXED} uses index * rowHeight; {@code ESTIMATED} keeps a prefix-sum of
 * measured heights (incrementally updated) so scrolling stays anchored while rows are measured
 * (P26-7B).
 */
public final class OreVirtualList<T> extends OreWidget {
    private static final float BORDER = Border.HAIRLINE.value();
    private static final float SCROLLBAR_PAD = Border.THICK.value();
    private static final float HEIGHT_EPSILON = 0.5f;

    private final RowHeightPolicy policy;
    private final float estimatedRowHeight;
    private final List<T> items;
    private final VirtualRowFactory<T> factory;
    private final Map<Integer, OreWidget> cache = new HashMap<>();
    // Failed slots retain their height and stay disabled across eviction until setItems.
    private final Map<Integer, WidgetFailure> rowFailures = new HashMap<>();
    private final List<OreWidget> rows = new ArrayList<>();
    private final LayoutEngine rowEngine = new LayoutEngine();
    private final LayoutEngine childEngine = new LayoutEngine();
    private float[] heights = new float[0];
    private float[] offsets = new float[1];
    private final ScrollPhysics physics = new ScrollPhysics();
    private int firstIndex;
    private final Rect2f thumb = new Rect2f();
    private boolean draggingThumb;
    private float dragOffset;
    private OreInteractive pressedRow;
    private ComponentTree inputTree;

    boolean hasPointerCapture() {
        return draggingThumb || pressedRow != null;
    }

    private OreWidget rowRoot(OreWidget target) {
        while (target.parent() != null) target = target.parent();
        return target;
    }

    boolean visible(OreWidget target) {
        OreWidget row = rowRoot(target);
        return !target.isQuarantined() && !row.isQuarantined() && rows.contains(row)
                && target.bounds().bottom() > bounds().y() && target.bounds().y() < bounds().bottom();
    }

    boolean revealAdjacent(OreWidget target, int direction) {
        int slot = rows.indexOf(rowRoot(target));
        if (slot < 0) return false;
        int index = firstIndex + slot + direction;
        while (index >= 0 && index < items.size() && rowFailures.containsKey(index)) index += direction;
        if (index < 0 || index >= items.size()) return false;
        float next = direction < 0 ? offsets[index] : offsets[index + 1] - bounds().height();
        if ((next - physics.position()) * direction <= 0) return false;
        if (direction > 0) next = Math.min(next, offsets[index]);
        else next = Math.max(next, offsets[index + 1] - bounds().height());
        setScroll(next);
        return true;
    }

    OreWidget focusRow(float x, float y) {
        if (!contains(x, y) || (scrollable() && overScrollbar(x))) return null;
        int slot = findIndex(y - bounds().y() + physics.position()) - firstIndex;
        if (slot < 0 || slot >= rows.size()) return null;
        OreWidget row = rows.get(slot);
        if (row == null || row.isQuarantined()) return null;
        try {
            return row.hitTest(x, y);
        } catch (Throwable error) {
            failRow(firstIndex + slot, row, "hitTest", error);
            return null;
        }
    }

    void collectVisibleRows(ComponentTree tree) {
        inputTree = tree;
        for (int i = 0; i < rows.size(); i++) {
            OreWidget row = rows.get(i);
            if (row == null || row.isQuarantined() || row.bounds().bottom() <= bounds().y()
                    || row.bounds().y() >= bounds().bottom()) continue;
            tree.collect(row, this);
        }
    }

    public OreVirtualList(ComponentContext context, RowHeightPolicy policy, float rowHeight,
                          List<T> items, VirtualRowFactory<T> factory) {
        super(context);
        if (rowHeight <= 0f) {
            throw new IllegalArgumentException("rowHeight must be positive");
        }
        this.policy = policy;
        this.estimatedRowHeight = rowHeight;
        this.items = new ArrayList<>(items);
        this.factory = factory;
        rebuildHeights();
    }

    public RowHeightPolicy policy() {
        return policy;
    }

    public float rowHeight() {
        return estimatedRowHeight;
    }

    public float scroll() {
        return physics.position();
    }

    public int instantiatedRows() {
        return rows.size();
    }

    public int firstVisibleIndex() {
        return firstIndex;
    }

    /**
     * Total content height derived from the prefix sums (estimated rows update incrementally).
     */
    public float contentHeight() {
        return totalHeight();
    }

    public void setItems(List<T> next) {
        cancelRowPress();
        draggingThumb = false;
        rowFailures.clear();
        items.clear();
        items.addAll(next);
        cache.clear();
        rows.clear();
        if (inputTree != null) inputTree.virtualWindowChanged(this);
        rebuildHeights();
        physics.stopAt(clampScroll(physics.position()));
        rebuild();
        markDirty();
    }

    public void setScroll(float offset) {
        float next = clampScroll(offset);
        if (next != physics.position()) cancelRowPress();
        physics.stopAt(next);
        rebuild();
        if (!bounds().isEmpty()) {
            syncFrames();
        }
    }

    /**
     * Reports a measured row height. Only meaningful for {@code ESTIMATED}; prefix sums are updated
     * incrementally so already-visible rows keep their position (anchor).
     */
    public void setMeasuredHeight(int index, float height) {
        measureRow(index, height);
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        rebuild();
        float width = Math.max(Border.HAIRLINE.value(), bounds().width() - BORDER * Border.THICK.value());
        if (policy == RowHeightPolicy.ESTIMATED) {
            measureWindow(width);
        }
        for (int i = 0; i < rows.size(); i++) {
            int index = firstIndex + i;
            OreWidget row = rows.get(i);
            if (row == null || row.isQuarantined()) {
                continue;
            }
            try {
                float top = bounds().y() + offsets[index] - wholeScroll();
                row.layoutNode().frame().set(bounds().x() + BORDER, top, width, rowHeightAt(index));
                if (!row.children().isEmpty()) {
                    childEngine.setRoot(row.layoutNode());
                    childEngine.compute(row.layoutNode().frame());
                }
                row.syncFrames();
            } catch (Throwable throwable) {
                failRow(index, row, "layout", throwable);
            }
        }
        if (pressedRow != null && !visible(pressedRow)) cancelRowPress();
        if (inputTree != null) inputTree.virtualWindowChanged(this);
    }

    private void measureWindow(float width) {
        int from = 0;
        while (from < rows.size()) {
            float previousMax = maxScroll();
            for (int i = from; i < rows.size(); i++) {
                OreWidget row = rows.get(i);
                if (row == null || row.isQuarantined()) {
                    continue;
                }
                try {
                    if (row.layoutNode().style().width() != width) {
                        row.layoutNode().style().width(width);
                    }
                    float height = row.style().height();
                    if (Float.isNaN(height)) {
                        rowEngine.setRoot(row.layoutNode());
                        height = rowEngine.measureHeight(width);
                    }
                    measureRow(firstIndex + i, height);
                } catch (Throwable throwable) {
                    failRow(firstIndex + i, row, "measure", throwable);
                }
            }
            int previous = firstIndex;
            from = rows.size();
            float max = maxScroll();
            if (max <= 0f) {
                physics.stopAt(0f);
            } else if (physics.position() > max && max < previousMax) {
                physics.clampBounds(max);
            }
            rebuild();
            if (firstIndex != previous) from = 0;
        }
    }

    @Override
    public void update(float deltaSeconds) {
        float max = maxScroll();
        if (!draggingThumb) {
            if (max <= 0f || context.theme().reducedMotion()) {
                if (physics.isActive(max)) {
                    physics.stopAt(Math.max(0f, Math.min(max, physics.position())));
                    rebuild();
                    if (!bounds().isEmpty()) {
                        syncFrames();
                    }
                }
            } else if (physics.isActive(max)) {
                float prevWhole = wholeScroll();
                boolean moved = physics.advance(deltaSeconds, max,
                        ScrollPhysics.defaultOverscrollLimit(bounds().height()));
                if (moved && wholeScroll() != prevWhole) {
                    rebuild();
                    if (!bounds().isEmpty()) {
                        syncFrames();
                    }
                }
            }
        }
        super.update(deltaSeconds);
        for (int i = 0; i < rows.size(); i++) {
            OreWidget row = rows.get(i);
            if (row == null || row.isQuarantined()) {
                continue;
            }
            try {
                row.update(deltaSeconds);
            } catch (Throwable throwable) {
                failRow(firstIndex + i, row, "update", throwable);
            }
        }
    }

    @Override
    public void setOverlayManager(OverlayManager overlayManager) {
        super.setOverlayManager(overlayManager);
        for (int i = 0; i < rows.size(); i++) {
            OreWidget row = rows.get(i);
            if (row == null || row.isQuarantined()) {
                continue;
            }
            try {
                row.setOverlayManager(overlayManager);
            } catch (Throwable throwable) {
                failRow(firstIndex + i, row, "setOverlayManager", throwable);
            }
        }
    }

    @Override
    public boolean wheel(int delta) {
        if (delta == 0) {
            return false;
        }
        cancelRowPress();
        if (inputTree != null) {
            inputTree.virtualWindowChanged(this);
        }
        float max = maxScroll();
        if (max <= 0f) {
            return false;
        }
        float step = -delta * estimatedRowHeight;
        if (context.theme().reducedMotion()) {
            float before = physics.position();
            setScroll(before + step);
            return physics.position() != before;
        }
        physics.impulse(step, max, ScrollPhysics.defaultOverscrollLimit(bounds().height()));
        return true;
    }

    @Override
    public OreWidget hitTest(float x, float y) {
        // Rows span the full width and would otherwise swallow clicks on the track; a press on the
        // scrollbar column must resolve to the list itself so the thumb can be dragged.
        if (scrollable() && contains(x, y) && overScrollbar(x)) {
            return this;
        }
        return super.hitTest(x, y);
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!bounds().contains(x, y)) {
            return false;
        }
        if (scrollable() && overScrollbar(x)) {
            updateThumb();
            if (thumb.contains(x, y)) {
                draggingThumb = true;
                dragOffset = y - thumb.y();
            } else {
                scrollThumbTo(y - thumb.height() * 0.5f);
                draggingThumb = true;
                dragOffset = thumb.height() * 0.5f;
            }
            return true;
        }
        return dispatchRow(x, y, Pointer.DOWN);
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (draggingThumb) {
            draggingThumb = false;
            return true;
        }
        return dispatchRow(x, y, Pointer.UP);
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (draggingThumb) {
            scrollThumbTo(y - dragOffset);
            return true;
        }
        return dispatchRow(x, y, Pointer.MOVE);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        fill(ctx, ColorRole.SURFACE_SUNKEN, bounds().x(), bounds().y(), bounds().width(), bounds().height());
        outline(ctx, ColorRole.BORDER_OUTER, bounds().x(), bounds().y(),
                bounds().width(), bounds().height(), BORDER);
        float frac = fracScroll();
        ctx.pushClip(bounds());
        if (frac != 0f) {
            ctx.pushTransform(0f, -frac, Border.HAIRLINE.value());
        }
        try {
            for (int i = 0; i < rows.size(); i++) {
                OreWidget row = rows.get(i);
                if (row == null || row.isQuarantined()) {
                    continue;
                }
                try {
                    row.renderBackground(ctx);
                } catch (Throwable throwable) {
                    failRow(firstIndex + i, row, "renderBackground", throwable);
                }
            }
        } finally {
            if (frac != 0f) {
                ctx.popTransform();
            }
            ctx.popClip();
        }
        drawScrollbar(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        float frac = fracScroll();
        ctx.pushClip(bounds());
        if (frac != 0f) {
            ctx.pushTransform(0f, -frac, Border.HAIRLINE.value());
        }
        try {
            for (int i = 0; i < rows.size(); i++) {
                OreWidget row = rows.get(i);
                if (row == null || row.isQuarantined()) {
                    continue;
                }
                try {
                    row.renderForeground(ctx);
                } catch (Throwable throwable) {
                    failRow(firstIndex + i, row, "renderForeground", throwable);
                }
            }
        } finally {
            if (frac != 0f) {
                ctx.popTransform();
            }
            ctx.popClip();
        }
    }

    private void drawScrollbar(IRenderContext ctx) {
        float trackWidth = SizeToken.SCROLLBAR_W.value();
        float x = bounds().right() - trackWidth - SCROLLBAR_PAD;
        float y = bounds().y() + BORDER;
        float height = bounds().height() - BORDER * Border.THICK.value();
        fill(ctx, ColorRole.SCROLL_TRACK, x, y, trackWidth, height);
        if (totalHeight() <= 0f) {
            return;
        }
        updateThumb();
        fill(ctx, draggingThumb ? ColorRole.SCROLL_THUMB_HOVER : ColorRole.SCROLL_THUMB,
                thumb.x(), thumb.y(), thumb.width(), thumb.height());
    }

    private boolean overScrollbar(float x) {
        return x >= bounds().right() - SizeToken.SCROLLBAR_W.value() - SCROLLBAR_PAD;
    }

    private boolean scrollable() {
        return totalHeight() > bounds().height() + HEIGHT_EPSILON;
    }

    private void updateThumb() {
        float trackWidth = SizeToken.SCROLLBAR_W.value();
        float trackX = bounds().right() - trackWidth - SCROLLBAR_PAD;
        float trackY = bounds().y() + BORDER;
        float trackHeight = bounds().height() - BORDER * Border.THICK.value();
        float content = totalHeight();
        if (content <= 0f || trackHeight <= 0f) {
            thumb.set(trackX, trackY, trackWidth, 0f);
            return;
        }
        float baseThumbHeight = Math.max(SizeToken.SCROLLBAR_MIN_THUMB.value(),
                trackHeight * (trackHeight / Math.max(trackHeight, content)));
        float rawMax = maxScroll();
        float overscroll = physics.overscroll(rawMax);
        float thumbHeight;
        float thumbY;
        if (overscroll != 0f) {
            float limit = ScrollPhysics.defaultOverscrollLimit(bounds().height());
            float stretch = Math.abs(overscroll);
            thumbHeight = Math.max(Math.min(baseThumbHeight, SizeToken.SCROLLBAR_MIN_THUMB.value() * 0.5f),
                    baseThumbHeight / (1f + stretch / Math.max(1f, limit * 0.75f)));
            thumbY = overscroll < 0f ? trackY : trackY + trackHeight - thumbHeight;
        } else {
            thumbHeight = baseThumbHeight;
            float thumbMax = Math.max(Border.HAIRLINE.value(), content - trackHeight);
            float clamped = Math.max(0f, Math.min(thumbMax, physics.position()));
            float offset = (trackHeight - thumbHeight) * (clamped / thumbMax);
            thumbY = trackY + offset;
        }
        thumb.set(trackX, thumbY, trackWidth, thumbHeight);
    }

    private void scrollThumbTo(float thumbTop) {
        updateThumb();
        float trackY = bounds().y() + BORDER;
        float trackHeight = bounds().height() - BORDER * Border.THICK.value();
        float content = totalHeight();
        float maxScroll = Math.max(Border.HAIRLINE.value(), content - trackHeight);
        float travel = Math.max(Border.HAIRLINE.value(), trackHeight - thumb.height());
        float ratio = Math.max(0f, Math.min(1f, (thumbTop - trackY) / travel));
        setScroll(ratio * maxScroll);
    }

    private void rebuild() {
        if (items.isEmpty()) {
            rows.clear();
            cache.clear();
            firstIndex = 0;
            return;
        }
        float height = bounds().height() > 0f ? bounds().height() : estimatedRowHeight;
        float clampedScroll = clampScroll(physics.position());
        int first = Math.max(0, findIndex(clampedScroll) - 1);
        int last;
        if (policy == RowHeightPolicy.FIXED) {
            int visible = Math.max(1, (int) Math.ceil(height / Math.max(Border.HAIRLINE.value(), estimatedRowHeight)));
            last = Math.min(items.size() - 1, first + visible + 1);
        } else {
            last = findIndex(clampedScroll + height);
            if (offsets[last] < clampedScroll + height && last + 1 < items.size()) last++;
        }
        if (firstIndex == first && rows.size() == last - first + 1) {
            return;
        }
        Iterator<Map.Entry<Integer, OreWidget>> iterator = cache.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, OreWidget> entry = iterator.next();
            if (entry.getKey() < first || entry.getKey() > last) {
                iterator.remove();
            }
        }
        rows.clear();
        firstIndex = first;
        for (int i = first; i <= last; i++) {
            if (rowFailures.containsKey(i)) {
                rows.add(null);
                continue;
            }
            OreWidget row = cache.get(i);
            if (row == null) {
                try {
                    row = factory.create(context, items.get(i));
                    if (row == null) {
                        throw new IllegalStateException("row factory returned null");
                    }
                    row.setOverlayManager(overlayManager());
                    cache.put(i, row);
                } catch (Throwable throwable) {
                    failRow(i, row, "create", throwable);
                    row = null;
                }
            }
            rows.add(row);
        }
    }

    private enum Pointer {
        DOWN, UP, MOVE
    }

    private void cancelRowPress() {
        if (pressedRow != null) pressedRow.cancelPress();
        pressedRow = null;
    }

    private boolean dispatchRow(float x, float y, Pointer action) {
        int index = findIndex(y - bounds().y() + physics.position());
        int offset = index - firstIndex;
        OreWidget row = offset >= 0 && offset < rows.size() ? rows.get(offset) : null;
        if (action == Pointer.DOWN) cancelRowPress();
        if (pressedRow != null) {
            row = pressedRow;
            index = firstIndex + rows.indexOf(rowRoot(row));
        } else if (row != null && !row.isQuarantined()) {
            if (!contains(x, y)) return false;
            row = focusRow(x, y);
        }
        if (action == Pointer.UP) pressedRow = null;
        if (row == null || row.isQuarantined()) {
            return false;
        }
        for (OreWidget current = row; current != null; current = current.parent()) {
            y += current.inputOffsetY();
        }
        try {
            return switch (action) {
                case DOWN -> {
                    boolean captured = row.pointerDown(x, y);
                    if (captured && row instanceof OreInteractive interactive) pressedRow = interactive;
                    yield captured;
                }
                case UP -> {
                    if (!bounds().contains(x, y) && row instanceof OreInteractive interactive) {
                        interactive.cancelPress();
                        yield false;
                    }
                    yield row.pointerUp(x, y);
                }
                case MOVE -> row.pointerMove(x, y);
            };
        } catch (Throwable throwable) {
            if (row.parent() == null) failRow(index, row, action.name(), throwable);
            else row.quarantine(action.name(), throwable);
            cancelRowPress();
            return false;
        }
    }

    private void failRow(int index, OreWidget row, String phase, Throwable cause) {
        String location = "row[" + index + "]." + phase;
        if (row == null) {
            rowFailures.put(index, new WidgetFailure(this, location, cause));
        } else {
            row.quarantine(location, cause);
            rowFailures.put(index, row.failure());
        }
    }

    void collectRowFailures(List<WidgetFailure> failures) {
        failures.addAll(rowFailures.values());
    }

    private void rebuildHeights() {
        int count = items.size();
        heights = new float[count];
        offsets = new float[count + 1];
        for (int i = 0; i < count; i++) {
            heights[i] = estimatedRowHeight;
        }
        for (int i = 0; i < count; i++) {
            offsets[i + 1] = offsets[i] + heights[i];
        }
    }

    private void measureRow(int index, float measured) {
        if (policy != RowHeightPolicy.ESTIMATED || index < 0 || index >= heights.length || !Float.isFinite(measured)) {
            return;
        }
        if (measured <= 0f || Math.abs(measured - heights[index]) < HEIGHT_EPSILON) {
            return;
        }
        float delta = measured - heights[index];
        if (offsets[index + 1] <= physics.position()) {
            physics.shift(delta);
        }
        heights[index] = measured;
        for (int i = index + 1; i < offsets.length; i++) {
            offsets[i] += delta;
        }
    }

    private float rowHeightAt(int index) {
        return index >= 0 && index < heights.length ? heights[index] : estimatedRowHeight;
    }

    private float totalHeight() {
        return offsets.length == 0 ? 0f : offsets[offsets.length - 1];
    }

    private int findIndex(float value) {
        int low = 0;
        int high = items.size() - 1;
        int result = 0;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (offsets[mid] <= value) {
                result = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return result;
    }

    private float wholeScroll() {
        return (float) Math.floor(physics.position());
    }

    private float fracScroll() {
        return physics.position() - wholeScroll();
    }

    private float maxScroll() {
        float content = totalHeight();
        float height = bounds().height() > 0f ? bounds().height() : content;
        return Math.max(0f, content - height);
    }

    private float clampScroll(float value) {
        return Math.max(0f, Math.min(maxScroll(), value));
    }
}
