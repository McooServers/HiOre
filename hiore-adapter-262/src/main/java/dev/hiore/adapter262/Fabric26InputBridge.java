package dev.hiore.adapter262;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IInputSink;
import dev.hiore.components.platform.InputEvent;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.Screen;

public final class Fabric26InputBridge {
    private final IInputSink sink;
    private int guiScale;
    private boolean active = true;
    private boolean pointerDown;
    private boolean pointerRefresh;
    private InputEvent passiveMove;
    private int consumedButton = -1;
    private int cancelledButton = -1;
    private boolean inWindow = true;
    private Runnable windowExit;

    Fabric26InputBridge(IInputSink sink) {
        if (sink == null) {
            throw new NullPointerException("sink");
        }
        this.sink = sink;
        this.guiScale = OreGuiScale.SYNC;
    }

    /**
     * @param guiScale per-screen scale pinned by the host, or {@link OreGuiScale#SYNC} to follow the
     *                 process-wide scale (issue 3). Pointer coordinates are converted inside this
     *                 scope so hit-testing matches the host's render scale.
     */
    public Fabric26InputBridge(Screen screen, IInputSink sink, int guiScale) {
        if (sink == null) {
            throw new NullPointerException("sink");
        }
        if (screen == null) {
            throw new NullPointerException("screen");
        }
        this.sink = sink;
        this.guiScale = Math.max(OreGuiScale.SYNC, guiScale);
        ScreenMouseEvents.allowMouseClick(screen).register((s, event) ->
                allowPointer(IInputEvent.Kind.POINTER_DOWN, event.x(), event.y(),
                        event.button(), event.modifiers()));
        ScreenMouseEvents.allowMouseRelease(screen).register((s, event) ->
                allowPointer(IInputEvent.Kind.POINTER_UP, event.x(), event.y(),
                        event.button(), event.modifiers()));
        ScreenMouseEvents.allowMouseDrag(screen).register((s, event, dx, dy) ->
                allowPointer(IInputEvent.Kind.POINTER_MOVE, event.x(), event.y(),
                        event.button(), event.modifiers()));
        ScreenMouseEvents.allowMouseScroll(screen).register((s, x, y, dx, dy) ->
                allowPointer(IInputEvent.Kind.WHEEL, x, y, wheelDelta(dy), 0));
        ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) ->
                !active || allow(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0f, 0f,
                        event.key(), event.modifiers(), 0)));
        ScreenKeyboardEvents.allowKeyRelease(screen).register((s, event) ->
                !active || allow(new InputEvent(IInputEvent.Kind.KEY_UP, 0f, 0f,
                        event.key(), event.modifiers(), 0)));
        ScreenKeyboardEvents.allowCharType(screen).register((s, event) ->
                !active || allow(new InputEvent(IInputEvent.Kind.CHAR_TYPED, 0f, 0f,
                        event.codepoint(), 0, event.codepoint())));
    }

    void onWindowExit(Runnable cancel) {
        windowExit = cancel;
    }

    boolean windowPresence(boolean inside) {
        if (inWindow == inside) return inside;
        inWindow = inside;
        pointerRefresh = true;
        if (!inside) {
            pointerDown = false;
            if (consumedButton >= 0) cancelledButton = consumedButton;
            consumedButton = -1;
            if (windowExit != null) windowExit.run();
        }
        return inside;
    }

    boolean allow(IInputEvent event) {
        if (!active) {
            return true;
        }
        // A release may arrive after focus returns. It still belongs to the cancelled press.
        if (cancelledButton >= 0 && cancelledButton == event.code()) {
            switch (event.kind()) {
                case POINTER_DOWN -> cancelledButton = -1;
                case POINTER_MOVE -> { return false; }
                case POINTER_UP -> {
                    cancelledButton = -1;
                    return false;
                }
                default -> { }
            }
        }
        switch (event.kind()) {
            case POINTER_DOWN, POINTER_MOVE, POINTER_UP, WHEEL -> {
                if (!inWindow) return true;
                if (event.kind() == IInputEvent.Kind.POINTER_DOWN) pointerDown = true;
                if (event.kind() == IInputEvent.Kind.POINTER_UP) {
                    pointerDown = false;
                    pointerRefresh = true;
                }
            }
            default -> { }
        }
        if (sink instanceof IInputSink.Routing routing) {
            boolean consumed = routing.dispatch(event);
            switch (event.kind()) {
                case POINTER_DOWN -> consumedButton = consumed ? event.code() : -1;
                case POINTER_MOVE -> consumed |= consumedButton == event.code();
                case POINTER_UP -> {
                    if (consumedButton == event.code()) {
                        consumedButton = -1;
                        consumed = true;
                    }
                }
                default -> { }
            }
            return !consumed;
        }
        sink.accept(event);
        return true;
    }

    /**
     * Forwards a passive move synthesized by the screen host for hover updates. Goes through the
     * same scale conversion as drag moves so hit-testing stays consistent (issue 19).
     */
    void forwardPointerMove(float x, float y) {
        if (!active) {
            return;
        }
        int previous = OreGuiScale.pushScope(guiScale);
        try {
            float localX = OreGuiScale.toOreX(x);
            float localY = OreGuiScale.toOreY(y);
            if (passiveMove == null || passiveMove.x() != localX || passiveMove.y() != localY) {
                passiveMove = new InputEvent(IInputEvent.Kind.POINTER_MOVE, localX, localY, 0, 0, 0);
            }
            sink.accept(passiveMove);
        } finally {
            OreGuiScale.popScope(previous);
        }
    }

    void setGuiScale(int scale) {
        this.guiScale = Math.max(OreGuiScale.SYNC, scale);
    }

    boolean isPointerDown() {
        return pointerDown;
    }

    /**
     * One-shot refresh requested after a release: hover may have been parked during the drag, so
     * the host must re-resolve it even if the pointer did not move afterwards (issue 19).
     */
    boolean consumePointerRefresh() {
        boolean refresh = pointerRefresh;
        pointerRefresh = false;
        return refresh;
    }

    private boolean allowPointer(IInputEvent.Kind kind, double x, double y, int code, int modifiers) {
        if (!active) {
            return true;
        }
        // A drag or release can arrive before the next beforeExtract, even with stale coordinates.
        if (windowExit != null) windowPresence(HiOreHost.isPointerInWindow());
        int previous = OreGuiScale.pushScope(guiScale);
        try {
            return allow(new InputEvent(kind, OreGuiScale.toOreX((float) x),
                    OreGuiScale.toOreY((float) y), code, modifiers, '\0'));
        } finally {
            OreGuiScale.popScope(previous);
        }
    }

    public void stop() {
        active = false;
    }

    private static int wheelDelta(double scrollY) {
        int delta = (int) Math.round(scrollY);
        if (delta == 0 && scrollY != 0.0) {
            delta = scrollY > 0.0 ? 1 : -1;
        }
        return delta;
    }

    public boolean isActive() {
        return active;
    }
}