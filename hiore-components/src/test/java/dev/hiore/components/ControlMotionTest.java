package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ControlMotionTest {
    private static final PanelStyle CLEAR = new PanelStyle(Radius.PILL, MaterialKey.NONE, null, null);
    private static final PanelStyle GLASS = new PanelStyle(Radius.LG, MaterialKey.GLASS, BorderKey.GLASS, ShadowKey.FLOATING);
    private static final PanelStyle WELL = new PanelStyle(Radius.SM, MaterialKey.WELL, null, null);
    private static final List<String> NAMES = List.of("one", "two", "three", "four", "five");

    private static final class Mix extends TestRenderContext {
        float clear, glass, well;
        float weight = 1;
        int depth;
        @Override public void pushPanelBlend() { depth++; }
        @Override public void popPanelBlend() { depth--; }
        @Override public void pushOpacity(float value) { weight = value; }
        @Override public void popOpacity() { weight = 1; }
        @Override public void submitPanel(Rect2f box, float radius, MaterialKey key, BorderKey edge, ShadowKey shadow) {
            if (key.equals(MaterialKey.NONE)) clear += weight;
            if (key.equals(MaterialKey.GLASS)) {
                assertEquals(BorderKey.GLASS, edge);
                assertEquals(ShadowKey.FLOATING, shadow);
                glass += weight;
            }
            if (key.equals(MaterialKey.WELL)) well += weight;
        }
    }

    private static Mix sample(OreWidget widget) {
        Mix mix = new Mix();
        widget.renderBackground(mix);
        assertEquals(0, mix.depth);
        assertEquals(1, mix.weight);
        assertEquals(1, mix.clear + mix.glass + mix.well, 0.0001);
        return mix;
    }

    private static void point(ComponentTree tree, IInputEvent.Kind kind, int x) {
        tree.dispatch(new InputEvent(kind, x, 8, 0, 0, 0));
    }

    @Test
    void togglingDuringFlightRetainsMomentumAndUsesTheSameTrackWeight() {
        var ctx = TestFixtures.context();
        var toggle = new OreToggle(ctx).setTrackStyles(CLEAR, GLASS);
        toggle.bounds().set(0, 0, 36, 16);
        var events = new AtomicInteger();
        toggle.setOnChanged(value -> {
            events.incrementAndGet();
            toggle.setOn(value);
        });
        toggle.update(0);
        assertTrue(toggle.keyPressed(KeyCodes.SPACE, 0));
        toggle.update(0.025f);
        float p = toggle.thumbProgress();
        assertTrue(p > 0 && p < 1);
        assertEquals(p, sample(toggle).glass);
        toggle.setOn(true);
        assertEquals(p, toggle.thumbProgress());
        toggle.keyPressed(KeyCodes.ENTER, 0);
        assertEquals(p, sample(toggle).glass);
        toggle.update(0.001f);
        assertTrue(toggle.thumbProgress() > p);
        toggle.update(1f);
        assertEquals(1, sample(toggle).clear);
        assertEquals(2, events.get());
        toggle.setEnabled(false);
        assertFalse(toggle.keyPressed(KeyCodes.SPACE, 0));
        toggle.setTrackStates(new PanelStates(CLEAR, null, null, WELL, null),
                new PanelStates(WELL, null, null, GLASS, null));
        assertEquals(1, sample(toggle).well);
        ctx.setTheme(ctx.theme().derive().reducedMotion(true).build());
        toggle.setOn(true);
        assertEquals(1, toggle.thumbProgress());
        assertEquals(1, sample(toggle).glass);
    }

    @Test
    void interruptedButtonIncludesPreviousMixUntilTheNewTransitionSettles() {
        var ctx = TestFixtures.context();
        OreButton button = new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.MD,
                TestFixtures.text("Go"), null).setPanelStates(new PanelStates(CLEAR, GLASS, WELL, WELL, CLEAR));
        var tree = new ComponentTree(button);
        tree.clearFocus();
        tree.layout(new Rect2f(0, 0, 100, 20));
        point(tree, IInputEvent.Kind.POINTER_MOVE, 20);
        tree.update(0.032f);
        Mix hover = sample(button);
        assertTrue(hover.glass > 0 && hover.glass < 1);
        point(tree, IInputEvent.Kind.POINTER_DOWN, 20);
        tree.update(0);
        assertEquals(hover.glass, sample(button).glass, 0.0001);
        tree.update(0.02f);
        Mix press = sample(button);
        assertTrue(press.clear > 0 && press.glass > 0 && press.well > 0);
        point(tree, IInputEvent.Kind.POINTER_MOVE, 120);
        tree.update(0);
        assertNotEquals(ControlState.PRESSED, button.state());
        assertEquals(press.glass, sample(button).glass, 0.0001);
        assertEquals(press.well, sample(button).well, 0.0001);
        point(tree, IInputEvent.Kind.POINTER_UP, 120);
        tree.update(0.01f);
        point(tree, IInputEvent.Kind.POINTER_MOVE, 20);
        tree.update(1f);
        assertEquals(ControlState.HOVER, button.state());
        assertEquals(1, sample(button).glass);
        button.setEnabled(false);
        tree.update(0);
        assertEquals(1, sample(button).well);
        ctx.setTheme(ctx.theme().derive().reducedMotion(true).build());
        button.setEnabled(true);
        button.setFocused(false);
        tree.update(0);
        assertEquals(1, sample(button).clear);
    }

    @Test
    void selectionRetargetsSkipsDisabledAndClampsAfterShrinking() {
        var ctx = TestFixtures.context();
        var segmented = new OreSegmentedControl(ctx, Orientation.HORIZONTAL, List.of())
                .setItems(NAMES).setSelectionStyle(GLASS).setItemMuted(2, true).setItemEnabled(4, false);
        segmented.bounds().set(0, 0, 500, 24);
        AtomicInteger events = new AtomicInteger();
        segmented.setOnSelect(i -> {
            events.incrementAndGet();
            segmented.setItems(NAMES);
            segmented.select(i);
        });
        segmented.update(0);
        segmented.pointerDown(350, 8);
        segmented.update(0.024f);
        float x = segmented.selectionPosition(), v = segmented.selectionVelocity();
        assertTrue(x > 0 && x < 3 && v > 0);
        assertTrue(segmented.selectionBounds(new Rect2f()).width() > 98);
        segmented.setItems(List.copyOf(NAMES)).select(3);
        segmented.pointerDown(150, 8);
        assertEquals(x, segmented.selectionPosition());
        assertEquals(v, segmented.selectionVelocity());
        segmented.pointerDown(450, 8);
        assertEquals(1, segmented.selected());
        assertEquals(2, events.get());
        segmented.setItemEnabled(2, false);
        segmented.keyPressed(KeyCodes.RIGHT, 0);
        assertEquals(3, segmented.selected());
        assertEquals(3, events.get());
        segmented.setItems(List.of("a", "b", "c"));
        assertEquals(2, segmented.selected());
        assertTrue(segmented.isItemMuted(2));
        segmented.setItems(List.of());
        assertEquals(-1, segmented.selected());
        assertTrue(segmented.selectionBounds(new Rect2f()).isEmpty());
        ctx.setTheme(ctx.theme().derive().reducedMotion(true).build());
        segmented.setItems(NAMES).select(4);
        assertEquals(4, segmented.selectionPosition());
        assertEquals(0, segmented.selectionVelocity());
        assertEquals(3, events.get());
    }

    @Test
    void unchangedSegmentsDoNotMeasureDuringExtraction() {
        var base = TestFixtures.context();
        var calls = new AtomicInteger();
        var ctx = new ComponentContext(base.theme(), base.textSource(), (text, role, width) -> {
            calls.incrementAndGet();
            return base.textMeasurer().measure(text, role, width);
        }, base.clipboard(), base.sound(), base.keybind(), base.time(), null);
        var picker = new OreSegmentedControl(ctx, Orientation.VERTICAL, List.of()).setItems(NAMES);
        picker.bounds().set(0, 0, 100, 200);
        var trace = new TestRenderContext();
        picker.update(0);
        picker.renderForeground(trace);
        picker.setItems(NAMES);
        picker.update(0.016f);
        picker.renderForeground(trace);
        assertEquals(NAMES.size(), calls.get());
        assertEquals(NAMES.size() * 2, trace.textCount());
    }

    @Test
    void passiveFeedbackCannotConsumeClicksEscapeOrFocus() {
        var ctx = TestFixtures.context();
        var notices = new AtomicInteger();
        var notice = new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.MD, TestFixtures.text("Notice"),
                notices::incrementAndGet);
        notice.bounds().set(0, 0, 100, 30);
        var modal = new OreModal(ctx, TestFixtures.text("Title"), TestFixtures.text("body"), ModalSize.CONFIRM_SM)
                .setWindowBackdrop(true);
        var overlays = new OverlayManager();
        overlays.layout(new Rect2f(0, 0, 400, 300));
        overlays.push(modal, OverlayManager.Layer.MODAL);
        modal.setOpen(true);
        overlays.pushPassive(notice, true);
        overlays.update(1);
        var trace = new TestRenderContext() {
            int windows;
            int textsBeforeWindow;
            @Override public boolean submitWindowBackdrop(int argb) {
                windows++;
                textsBeforeWindow = textCount();
                return true;
            }
        };
        overlays.render(trace);
        assertEquals(1, trace.windows);
        assertEquals(0, trace.textsBeforeWindow);
        assertTrue(overlays.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.ESCAPE, 0, 0)));
        assertFalse(modal.isOpen());
        assertFalse(overlays.closeTop());
        assertFalse(overlays.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 5, 5, 0, 0, 0)));
        assertFalse(overlays.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 5, 5, 0, 0, 0)));
        assertFalse(notice.isFocused());
        assertEquals(0, notices.get());
        for (int i = 0; i < 4; ++i) {
            var toast = new OreToast(ctx, TestFixtures.text("toast " + i), ToastSeverity.INFO);
            toast.show();
            overlays.push(toast, OverlayManager.Layer.TOAST);
        }
        assertTrue(overlays.overlays().contains(notice));
        assertEquals(4, overlays.overlays().size());
        overlays.remove(notice);
        assertEquals(3, overlays.overlays().size());
    }
}
