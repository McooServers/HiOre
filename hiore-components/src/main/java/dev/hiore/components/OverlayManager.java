package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;

import java.util.ArrayList;
import java.util.List;

/**
 * Overlay stack with explicit layers (P26-7A). Rendering walks up the stack and input walks
 * down; every overlay is isolated so one broken overlay cannot abort the frame. Tooltips are
 * globally unique and toasts follow a bounded queue policy.
 */
public final class OverlayManager {
    public enum Layer {
        CONTENT,
        POPUP,
        TOOLTIP,
        TOAST,
        MODAL
    }

    private static final int MAX_TOASTS = 3;

    private final List<Entry> entries = new ArrayList<>();
    private final List<WidgetFailure> failures = new ArrayList<>();
    private final Rect2f lastViewport = new Rect2f();
    private boolean hasViewport;
    private boolean clipPopups;
    private ComponentTree owner;

    void owner(ComponentTree tree) { owner = tree; }

    void pageChanged() {
        if (owner != null) owner.pageChanged();
    }

    void syncFocus() {
        Entry exclusive = topExclusive();
        if (owner != null) owner.suspendFocus(exclusive != null);
        for (Entry entry : stack) {
            if (entry.widget instanceof OreModal modal && modal.contentTree() != null) {
                modal.contentTree().suspendFocus(entry != exclusive);
            }
        }
    }

    /** Immediate teardown on screen replacement. Do not run user close handlers during disconnect. */
    public void clear() {
        for (Entry entry : stack) {
            if (entry.widget instanceof OreModal modal) modal.discard();
            detach(entry);
        }
    }

    void restrictPopupsToViewport() {
        clipPopups = true;
    }
    // Publish only on stack changes. Callbacks may remove or replace entries during a pass.
    private Entry[] stack = new Entry[0];

    public void push(OreWidget overlay) {
        push(overlay, Layer.CONTENT);
    }

    /** Custom feedback is drawn passively. Explicitly remove it when its own lifetime ends. */
    public void pushPassive(OreWidget overlay, boolean aboveModal) {
        push(overlay, Layer.TOAST, true, aboveModal);
    }

    public void push(OreWidget overlay, Layer layer) {
        push(overlay, layer, false, false);
    }

    private void push(OreWidget overlay, Layer layer, boolean passive, boolean aboveModal) {
        if (overlay == null) {
            return;
        }
        remove(overlay);
        if (layer == Layer.TOOLTIP) {
            for (Entry entry : stack) {
                if (entry.layer == Layer.TOOLTIP) {
                    detach(entry);
                }
            }
        } else if (layer == Layer.TOAST && overlay instanceof OreToast toast) {
            applyToastPolicy(toast);
        }
        Entry entry = new Entry(overlay, layer, passive, aboveModal);
        entries.add(entry);
        sortByLayer();
        stack = entries.toArray(Entry[]::new);
        if (overlay instanceof OreModal modal) {
            modal.bindStack(this);
            syncFocus();
        }
        if (hasViewport) {
            layoutEntry(entry);
        }
    }

    /**
     * Updates every modal's viewport and re-lays its content for the current frame (E3). Called from
     * {@link ComponentTree#layout(Rect2f)} after the tree has been laid out.
     */
    public void layout(Rect2f viewport) {
        if (viewport == null) {
            return;
        }
        lastViewport.set(viewport.x(), viewport.y(), viewport.width(), viewport.height());
        hasViewport = true;
        for (Entry entry : stack) {
            if (entry.active) {
                layoutEntry(entry);
            }
        }
    }

    private void layoutEntry(Entry entry) {
        try {
            if (entry.widget instanceof OreModal modal) {
                modal.setViewport(lastViewport);
                modal.layoutContent();
            } else if (entry.widget instanceof OreModSwitcherDrawer drawer) {
                drawer.setViewport(lastViewport);
            } else if (clipPopups && entry.widget instanceof OreDropdown.DropdownPopup popup) {
                popup.layoutPopup(lastViewport);
            }
        } catch (Throwable throwable) {
            quarantine(entry, "overlayLayout", throwable);
        }
    }

    public void remove(OreWidget overlay) {
        for (Entry entry : stack) {
            if (entry.widget == overlay) {
                detach(entry);
                return;
            }
        }
    }

    private void detach(Entry entry) {
        if (entry.active) {
            entry.active = false;
            entries.remove(entry);
            stack = entries.toArray(Entry[]::new);
            if (entry.widget instanceof OreModal modal) {
                modal.bindStack(null);
                syncFocus();
            }
        }
    }

    public OreWidget top() {
        return entries.isEmpty() ? null : entries.get(entries.size() - 1).widget;
    }

    public List<OreWidget> overlays() {
        List<OreWidget> widgets = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            widgets.add(entry.widget);
        }
        return widgets;
    }

    public List<WidgetFailure> failures() {
        return List.copyOf(failures);
    }

    /**
     * Advances every overlay with per-overlay isolation. Expired toasts are removed so the bounded
     * queue drains without help from the caller (P30-7).
     */
    public void update(float deltaSeconds) {
        Entry[] pass = stack;
        for (int i = pass.length - 1; i >= 0; i--) {
            Entry entry = pass[i];
            if (!entry.active) {
                continue;
            }
            try {
                entry.widget.update(deltaSeconds);
            } catch (Throwable throwable) {
                quarantine(entry, "overlayUpdate", throwable);
                continue;
            }
            if (entry.layer == Layer.TOAST && entry.widget instanceof OreToast toast
                    && toast.remaining() <= 0f) {
                detach(entry);
            }
        }
    }

    /**
     * Closes the topmost dismissible overlay (popup or modal). Content/tooltip/toast layers are not
     * closed by Esc so ephemeral feedback keeps its own lifetime (ADR-12/ADR-23).
     */
    public boolean closeTop() {
        Entry[] pass = stack;
        for (int i = pass.length - 1; i >= 0; i--) {
            Entry entry = pass[i];
            if ((entry.widget instanceof OreModal modal && !modal.isOpen())
                    || (entry.widget instanceof OreModSwitcherDrawer drawer && !drawer.isOpen())) {
                detach(entry);
                continue;
            }
            if (entry.layer == Layer.POPUP || entry.layer == Layer.MODAL) {
                close(entry);
                return true;
            }
        }
        return false;
    }

    private void close(Entry entry) {
        try {
            if (entry.widget instanceof OreModal modal) {
                modal.requestClose();
                return;
            }
            detach(entry);
            if (entry.widget instanceof OreModSwitcherDrawer drawer) {
                drawer.setOpen(false);
            } else if (entry.widget instanceof OreDropdown.DropdownPopup popup) {
                popup.overlayClosed();
            }
        } catch (Throwable throwable) {
            quarantine(entry, "overlayClose", throwable);
        }
    }

    public OreModal topModal() {
        Entry entry = topExclusive();
        return entry != null && entry.widget instanceof OreModal modal ? modal : null;
    }

    private Entry topExclusive() {
        for (int i = stack.length - 1; i >= 0; i--) {
            Entry entry = stack[i];
            if (entry.layer != Layer.MODAL) {
                break;
            }
            if ((entry.widget instanceof OreModal modal && modal.isOpen())
                    || (entry.widget instanceof OreModSwitcherDrawer drawer && drawer.isOpen())) {
                return entry;
            }
        }
        return null;
    }

    /**
     * Renders all overlays as a single late stratum, background and foreground per entry, so an
     * overlay is never split by the host's own foreground text (P7-3/P7-4). Entries are visited in
     * layer order; one broken overlay is isolated.
     */
    public void render(IRenderContext ctx) {
        Entry exclusive = topExclusive();
        renderPass(ctx, exclusive, false);
        if (exclusive != null) renderPass(ctx, exclusive, true);
    }

    private void renderPass(IRenderContext ctx, Entry exclusive, boolean above) {
        for (Entry entry : stack) {
            boolean late = exclusive != null && entry.layer == Layer.TOAST
                    && (entry.passive ? entry.aboveModal : entry.widget instanceof OreToast toast && toast.aboveModal());
            if (!entry.active || late != above) {
                continue;
            }
            try {
                if (entry.widget instanceof OreModal modal) {
                    modal.renderOverlay(ctx, entry == exclusive);
                } else {
                    entry.widget.renderBackground(ctx);
                    entry.widget.renderForeground(ctx);
                }
            } catch (Throwable throwable) {
                quarantine(entry, "overlayRender", throwable);
            }
        }
    }

    void cancelPointer() {
        for (Entry entry : stack) {
            if (!entry.active || entry.passive) continue;
            try {
                entry.widget.cancelPress();
            } catch (Throwable throwable) {
                quarantine(entry, "overlayCancel", throwable);
            }
        }
    }

    public boolean dispatch(IInputEvent event) {
        if (event.kind() == IInputEvent.Kind.KEY_DOWN && event.code() == KeyCodes.ESCAPE) {
            return closeTop();
        }
        Entry exclusive = topExclusive();
        if (exclusive != null) {
            try {
                if (exclusive.widget instanceof OreModal modal) {
                    boolean handled = modal.handleEvent(event);
                    if (!modal.isOpen()) {
                        detach(exclusive);
                    }
                    return handled;
                }
                OreModSwitcherDrawer drawer = (OreModSwitcherDrawer) exclusive.widget;
                boolean handled = drawer.handleEvent(event);
                if (!drawer.isOpen()) {
                    detach(exclusive);
                }
                return handled;
            } catch (Throwable throwable) {
                quarantine(exclusive, "overlayInput", throwable);
                return true;
            }
        }
        if (event.kind() == IInputEvent.Kind.KEY_DOWN) {
            return false;
        }
        Entry[] pass = stack;
        for (int i = pass.length - 1; i >= 0; i--) {
            Entry entry = pass[i];
            if (!entry.active || entry.passive) {
                continue;
            }
            OreWidget overlay = entry.widget;
            String phase = "overlayContains";
            try {
                boolean inside = overlay.contains(event.x(), event.y());
                if (!entry.active) {
                    continue;
                }
                if (!inside) {
                    phase = "overlayDismiss";
                    if (event.kind() == IInputEvent.Kind.POINTER_DOWN
                            && overlay.pointerDownOutside(event.x(), event.y())) {
                        return true;
                    }
                    continue;
                }
                phase = "overlayInput";
                boolean handled = switch (event.kind()) {
                    case POINTER_DOWN -> overlay.pointerDown(event.x(), event.y());
                    case POINTER_UP -> overlay.pointerUp(event.x(), event.y());
                    case POINTER_MOVE -> overlay.pointerMove(event.x(), event.y());
                    case WHEEL -> overlay.wheel(event.code());
                    default -> false;
                };
                if (handled) {
                    return true;
                }
            } catch (Throwable throwable) {
                quarantine(entry, phase, throwable);
            }
        }
        return false;
    }

    private void applyToastPolicy(OreToast toast) {
        int toasts = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry entry = entries.get(i);
            if (entry.layer != Layer.TOAST || !(entry.widget instanceof OreToast existing)) {
                continue;
            }
            if (toast.severity() == ToastSeverity.ERROR && existing.severity() != ToastSeverity.ERROR) {
                detach(entry);
                continue;
            }
            if (existing.key().equals(toast.key())) {
                detach(entry);
                continue;
            }
            toasts++;
        }
        while (toasts >= MAX_TOASTS) {
            if (!removeOldestToast()) {
                break;
            }
            toasts--;
        }
    }

    private boolean removeOldestToast() {
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.layer == Layer.TOAST && entry.widget instanceof OreToast) {
                detach(entry);
                return true;
            }
        }
        return false;
    }

    private void quarantine(Entry entry, String phase, Throwable cause) {
        failures.add(new WidgetFailure(entry.widget, phase, cause));
        detach(entry);
    }

    private void sortByLayer() {
        for (int i = 1; i < entries.size(); i++) {
            Entry current = entries.get(i);
            int j = i - 1;
            while (j >= 0 && entries.get(j).layer.ordinal() > current.layer.ordinal()) {
                entries.set(j + 1, entries.get(j));
                j--;
            }
            entries.set(j + 1, current);
        }
    }

    private static final class Entry {
        private final OreWidget widget;
        private final Layer layer;
        private boolean active = true;

        private final boolean passive;
        private final boolean aboveModal;

        private Entry(OreWidget widget, Layer layer, boolean passive, boolean aboveModal) {
            this.passive = passive;
            this.aboveModal = aboveModal;
            this.widget = widget;
            this.layer = layer;
        }
    }
}