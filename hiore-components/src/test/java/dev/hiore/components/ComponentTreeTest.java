package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.ControlState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComponentTreeTest {
    @Test
    void pointerClickActivatesButtonAndFocusWorks() {
        ComponentContext context = TestFixtures.context();
        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        TestFixtures.fillSurface(context, root, 200, 200);
        int[] clicks = {0};
        OreButton button = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                TestFixtures.text("Go"), () -> clicks[0]++);
        button.style().width(100f);
        root.addChild(button);

        ComponentTree tree = new ComponentTree(root);
        tree.layout(new Rect2f(0f, 0f, 200f, 200f));
        assertEquals(button, tree.focused());

        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 10f, 10f, 0, 0, '\0')));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 10f, 10f, 0, 0, '\0')));
        assertEquals(1, clicks[0]);
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0f, 0f, 258, 0, '\0')));
    }

    @Test
    void windowExitCancelsPressWithoutClickAndRetainsKeyboardFocus() {
        int[] clicks = {0};
        var button = new OreButton(TestFixtures.context(), ButtonVariant.PRIMARY, ControlSize.MD,
                TestFixtures.text("Go"), () -> clicks[0]++);
        var tree = new ComponentTree(button);
        tree.layout(new Rect2f(0, 0, 100, 20));
        var down = new InputEvent(IInputEvent.Kind.POINTER_DOWN, 5, 5, 0, 0, 0);
        var up = new InputEvent(IInputEvent.Kind.POINTER_UP, 5, 5, 0, 0, 0);
        assertTrue(tree.dispatch(down));
        assertEquals(ControlState.PRESSED, button.state());
        tree.cancelPointer();
        assertEquals(button, tree.focused());
        assertEquals(ControlState.FOCUSED, button.state());
        assertFalse(tree.dispatch(up));
        assertEquals(0, clicks[0]);
        tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_MOVE, 5, 5, 0, 0, 0));
        assertEquals(ControlState.HOVER, button.state());
        assertTrue(tree.dispatch(down));
        assertTrue(tree.dispatch(up));
        assertEquals(1, clicks[0]);
    }

    @Test
    void cancellingModalCaptureDoesNotChangeSliderOnLateMove() {
        var context = TestFixtures.context();
        var owner = new ComponentTree(new OreBox(context));
        var slider = new OreSlider(context, SliderMode.CONTINUOUS);
        var modal = new OreModal(context, TestFixtures.text("Drag"), slider, 180, 90);
        owner.overlayManager().push(modal, OverlayManager.Layer.MODAL);
        modal.setOpen(true);
        owner.layout(new Rect2f(0, 0, 320, 180));
        var b = slider.bounds();
        var tree = modal.contentTree();
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, b.x()+4, b.y()+3, 0, 0, 0)));
        float value = slider.value();
        owner.cancelPointer();
        tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_MOVE, b.right()-4, b.y()+3, 0, 0, 0));
        tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, b.right()-4, b.y()+3, 0, 0, 0));
        assertEquals(value, slider.value());
    }

    @Test
    void invalidateMarksTreeDirtyForRelayout() {
        ComponentContext context = TestFixtures.context();
        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        TestFixtures.fillSurface(context, root, 200, 200);
        ComponentTree tree = new ComponentTree(root);
        tree.layout(new Rect2f(0f, 0f, 200f, 200f));
        assertFalse(root.layoutNode().isDirty());

        tree.invalidate();

        assertTrue(root.layoutNode().isDirty());
    }

    @Test
    void pointerMoveReachesHoveredWidgetWithoutCapture() {
        ComponentContext context = TestFixtures.context();
        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        TestFixtures.fillSurface(context, root, 200, 200);
        MoveProbe probe = new MoveProbe(context);
        probe.style().width(60f).height(40f);
        root.addChild(probe);
        ComponentTree tree = new ComponentTree(root);
        tree.layout(new Rect2f(0f, 0f, 200f, 200f));

        Rect2f bounds = probe.bounds();
        tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_MOVE,
                bounds.x() + 5f, bounds.y() + 5f, 0, 0, '\0'));

        assertTrue(probe.moved);
    }

    private static final class MoveProbe extends OreWidget {
        private boolean moved;

        private MoveProbe(ComponentContext context) {
            super(context);
        }

        @Override
        public boolean pointerMove(float x, float y) {
            moved = true;
            return false;
        }
    }
}