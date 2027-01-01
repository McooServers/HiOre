package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ButtonVariant;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** E3: custom-content modals route input through an inner tree, never auto-close, and stack. */
class OreModalCustomTest {
    private static final Rect2f VIEWPORT = new Rect2f(0f, 0f, 400f, 300f);

    private static OreButton contentButton(ComponentContext ctx, AtomicInteger clicks) {
        return new OreButton(ctx, ButtonVariant.PRIMARY, ControlSize.MD, new LiteralText("Go"),
                clicks::incrementAndGet);
    }

    private static OreModal modal(ComponentContext ctx, OreWidget content, float w, float h,
                                  AtomicInteger closes) {
        OreModal modal = new OreModal(ctx, new LiteralText("Title"), content, w, h);
        modal.setOnClose(closes::incrementAndGet);
        modal.setOpen(true);
        return modal;
    }

    private static InputEvent pointer(IInputEvent.Kind kind, float x, float y) {
        return new InputEvent(kind, x, y, 0, 0, '\0');
    }

    @Test
    void vetoExitReverseAndRestoreFocusOnlyAfterDetach() {
        ComponentContext context = TestFixtures.context();
        OreButton root = contentButton(context, new AtomicInteger());
        ComponentTree tree = new ComponentTree(root);
        tree.layout(VIEWPORT);
        tree.dispatch(pointer(IInputEvent.Kind.POINTER_DOWN, 1, 1));
        tree.dispatch(pointer(IInputEvent.Kind.POINTER_UP, 1, 1));
        assertTrue(root.isFocused());
        AtomicInteger closed = new AtomicInteger();
        OreModal dialog = new OreModal(context, TestFixtures.text("Header"),
                contentButton(context, new AtomicInteger()), 200, 150)
                .setTransition(dev.hiore.theme.LayerTransition.FLOATING)
                .setBlurProgress(1).setOnCloseRequest(() -> false)
                .setOnClose(() -> {
                    assertTrue(root.isFocused());
                    assertTrue(tree.overlayManager().overlays().isEmpty());
                    closed.incrementAndGet();
                });
        tree.overlayManager().push(dialog, OverlayManager.Layer.MODAL);
        dialog.setOpen(true);
        tree.update(1);
        assertFalse(root.isFocused());
        assertTrue(tree.overlayManager().closeTop());
        assertFalse(dialog.isClosing());
        dialog.setOnCloseRequest(() -> true);
        assertTrue(tree.overlayManager().closeTop());
        tree.update(0.08f);
        assertTrue(dialog.isClosing());
        float mid = dialog.transitionProgress();
        assertTrue(mid > 0 && mid < 1);
        assertTrue(tree.dispatch(pointer(IInputEvent.Kind.POINTER_DOWN, 1, 1)));
        assertTrue(tree.overlayManager().closeTop());
        dialog.setOpen(true);
        assertEquals(mid, dialog.transitionProgress());
        tree.update(1);
        assertEquals(1, dialog.transitionProgress());
        assertEquals(0, closed.get());
        dialog.setOpen(false);
        tree.update(1);
        tree.update(1);
        assertEquals(1, closed.get());
        assertFalse(dialog.isOpen());
        assertTrue(root.isFocused());
    }

    @Test
    void groupedEscapeDismissesPopupFirstAndHardTeardownCancelsCompletion() {
        ComponentContext context = TestFixtures.context();
        AtomicInteger closed = new AtomicInteger();
        OreModal dialog = modal(context, contentButton(context, closed), 200, 120, closed)
                .setTransition(dev.hiore.theme.LayerTransition.FLOATING);
        OverlayManager manager = new OverlayManager();
        manager.push(dialog, OverlayManager.Layer.MODAL);
        manager.layout(VIEWPORT);
        manager.update(1);
        dialog.contentTree().overlayManager().push(contentButton(context, closed), OverlayManager.Layer.POPUP);
        assertTrue(manager.closeTop());
        assertFalse(dialog.isClosing());
        assertTrue(manager.closeTop());
        assertTrue(dialog.isClosing());
        manager.clear();
        assertTrue(manager.overlays().isEmpty());
        assertFalse(dialog.isOpen());
        assertEquals(0, closed.get());
    }

    @Test
    void delayedTimelineAndReducedMotion() {
        LayerProgress p = new LayerProgress(false);
        var theme = dev.hiore.theme.OreTokens.DARK;
        var style = new dev.hiore.theme.LayerTransition(dev.hiore.theme.Motion.SLOW, dev.hiore.theme.Motion.FAST,
                0.9f, dev.hiore.theme.Space.SM);
        p.target(true, style, theme);
        p.advance(0.05f, style, theme);
        assertEquals(0, p.value());
        p.advance(0.06f, style, theme);
        assertTrue(p.value() > 0);
        p.target(false, style, theme.derive().reducedMotion(true).build());
        assertTrue(p.hidden());
    }

    @Test
    void innerButtonClickFiresAndDoesNotClose() {
        ComponentContext ctx = TestFixtures.context();
        AtomicInteger clicks = new AtomicInteger();
        AtomicInteger closes = new AtomicInteger();
        OreModal modal = modal(ctx, contentButton(ctx, clicks), 300f, 200f, closes);

        OverlayManager overlays = new OverlayManager();
        overlays.push(modal, OverlayManager.Layer.MODAL);
        overlays.layout(VIEWPORT);

        // Content rect is (50, 70, 300, 180); click near its centre.
        overlays.dispatch(pointer(IInputEvent.Kind.POINTER_DOWN, 200f, 160f));
        overlays.dispatch(pointer(IInputEvent.Kind.POINTER_UP, 200f, 160f));

        assertEquals(1, clicks.get(), "inner button must receive the click");
        assertTrue(modal.isOpen(), "clicking inside content must not close the modal");
        assertEquals(0, closes.get());
    }

    @Test
    void backdropClickClosesWhenEnabled() {
        AtomicInteger closes = new AtomicInteger();
        OreModal modal = modal(TestFixtures.context(), contentButton(TestFixtures.context(),
                new AtomicInteger()), 300f, 200f, closes);
        OverlayManager overlays = new OverlayManager();
        overlays.push(modal, OverlayManager.Layer.MODAL);
        overlays.layout(VIEWPORT);

        overlays.dispatch(pointer(IInputEvent.Kind.POINTER_DOWN, 5f, 5f));

        assertFalse(modal.isOpen());
        assertEquals(1, closes.get());
    }

    @Test
    void backdropClickIgnoredWhenDisabled() {
        OreModal modal = new OreModal(TestFixtures.context(), new LiteralText("T"),
                contentButton(TestFixtures.context(), new AtomicInteger()), 300f, 200f);
        modal.setOpen(true);
        modal.setCloseOnBackdropClick(false);
        OverlayManager overlays = new OverlayManager();
        overlays.push(modal, OverlayManager.Layer.MODAL);
        overlays.layout(VIEWPORT);

        overlays.dispatch(pointer(IInputEvent.Kind.POINTER_DOWN, 5f, 5f));

        assertTrue(modal.isOpen(), "closeOnBackdropClick=false must keep the modal open");
    }

    @Test
    void closeButtonAndEscFireOnCloseOnce() {
        AtomicInteger closes = new AtomicInteger();
        OreModal modal = modal(TestFixtures.context(), contentButton(TestFixtures.context(),
                new AtomicInteger()), 300f, 200f, closes);
        OverlayManager overlays = new OverlayManager();
        overlays.push(modal, OverlayManager.Layer.MODAL);
        overlays.layout(VIEWPORT);

        // Close hit rect is (332, 52, 16, 16).
        overlays.dispatch(pointer(IInputEvent.Kind.POINTER_DOWN, 340f, 60f));
        assertFalse(modal.isOpen());
        assertEquals(1, closes.get());

        // ESC on a fresh modal also triggers exactly one onClose.
        AtomicInteger closes2 = new AtomicInteger();
        OreModal second = modal(TestFixtures.context(), contentButton(TestFixtures.context(),
                new AtomicInteger()), 300f, 200f, closes2);
        OverlayManager overlays2 = new OverlayManager();
        overlays2.push(second, OverlayManager.Layer.MODAL);
        overlays2.layout(VIEWPORT);
        overlays2.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN,
                0f, 0f, KeyCodes.ESCAPE, 0, '\0'));
        assertFalse(second.isOpen());
        assertEquals(1, closes2.get());
    }

    @Test
    void stackedModalsOnlyTopIsInteractiveAndCloseTopRevealsLower() {
        ComponentContext ctx = TestFixtures.context();
        AtomicInteger lowerClicks = new AtomicInteger();
        AtomicInteger topClicks = new AtomicInteger();
        OreModal lower = modal(ctx, contentButton(ctx, lowerClicks), 360f, 260f, new AtomicInteger());
        OreModal top = modal(ctx, contentButton(ctx, topClicks), 200f, 150f, new AtomicInteger());

        OverlayManager overlays = new OverlayManager();
        overlays.push(lower, OverlayManager.Layer.MODAL);
        overlays.push(top, OverlayManager.Layer.MODAL);
        overlays.layout(VIEWPORT);

        // Top modal content rect centre (200, 135); a click there must reach only the top modal.
        overlays.dispatch(pointer(IInputEvent.Kind.POINTER_DOWN, 200f, 135f));
        overlays.dispatch(pointer(IInputEvent.Kind.POINTER_UP, 200f, 135f));
        assertEquals(1, topClicks.get());
        assertEquals(0, lowerClicks.get());
        assertTrue(top.isOpen());
        assertTrue(lower.isOpen());

        assertTrue(overlays.closeTop(), "closeTop must close the top modal");
        assertFalse(top.isOpen());
        assertTrue(lower.isOpen(), "lower modal stays open after closeTop");
        assertTrue(overlays.topModal() == lower, "lower modal becomes the interactive top");
    }

    @Test
    void relayoutRecentersContentAfterResize() {
        ComponentContext ctx = TestFixtures.context();
        OreButton button = contentButton(ctx, new AtomicInteger());
        OreModal modal = modal(ctx, button, 300f, 200f, new AtomicInteger());
        OverlayManager overlays = new OverlayManager();
        overlays.push(modal, OverlayManager.Layer.MODAL);
        overlays.layout(VIEWPORT);

        Rect2f before = new Rect2f(button.bounds().x(), button.bounds().y(),
                button.bounds().width(), button.bounds().height());

        overlays.layout(new Rect2f(0f, 0f, 800f, 600f));

        // modal 300x200 centred in 800x600 -> x=250, y=200; content y = 200 + 20(header).
        assertEquals(250f, button.bounds().x(), 1f);
        assertEquals(220f, button.bounds().y(), 1f);
        assertTrue(button.bounds().x() != before.x(), "content must move after a resize");
    }
}