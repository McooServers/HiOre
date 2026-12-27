package dev.hiore.adapter262;

import dev.hiore.core.geom.Rect2f;
import net.minecraft.client.gui.GuiGraphicsExtractor.ScissorStack;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercise the 26.2 scissor implementation without starting Minecraft. */
class Fabric26RenderContextClipTest {
    private static final float VIEW_W = 480f;
    private static final float VIEW_H = 270f;
    private static final float SCENE_W = 800f;
    private static final float SCENE_H = 450f;
    private static final float MARGIN = 8f;

    /** pose = translate(offset) * scale(fit) with renderScale 1, mirroring SceneTickDriver.CONTAIN. */
    private static Matrix3x2f containPose() {
        float availW = Math.max(1f, VIEW_W - MARGIN * 2f);
        float availH = Math.max(1f, VIEW_H - MARGIN * 2f);
        float fit = Math.min(availW / SCENE_W, availH / SCENE_H);
        float offX = (VIEW_W - SCENE_W * fit) * 0.5f;
        float offY = (VIEW_H - SCENE_H * fit) * 0.5f;
        return new Matrix3x2f().translate(offX, offY).scale(fit);
    }

    static ScissorStack host() throws ReflectiveOperationException {
        var constructor = ScissorStack.class.getDeclaredConstructor(ScreenRectangle.class);
        constructor.setAccessible(true);
        return constructor.newInstance(new ScreenRectangle(0, 0, (int) VIEW_W, (int) VIEW_H));
    }

    @Test
    void nestedClipRestoresOuterAndHostAcrossPoseChanges() throws ReflectiveOperationException {
        var host = host();
        host.push(new ScreenRectangle(10, 10, 120, 100));
        var original = host.peek();
        var stack = new RenderStack();
        stack.begin();
        var pose = new Matrix3x2f();
        stack.pushClip(host, pose, new Rect2f(0, 0, 100, 100));
        var outer = host.peek();
        assertEquals(new ScreenRectangle(10, 10, 90, 90), outer);
        pose.translate(-150, 0);
        stack.pushClip(host, pose, new Rect2f(170, 20, 40, 40));
        assertEquals(new ScreenRectangle(20, 20, 40, 40), host.peek());
        stack.popClip(host);
        assertSame(outer, host.peek());
        stack.popClip(host);
        stack.end(host);
        assertSame(original, host.peek());
    }

    @Test
    void endUnwindsOnlyOwnedClipsOnFailure() throws ReflectiveOperationException {
        var host = host();
        host.push(new ScreenRectangle(1, 2, 90, 80));
        var original = host.peek();
        var stack = new RenderStack();
        stack.begin();
        var pose = new Matrix3x2f();
        assertThrows(ArithmeticException.class, () -> {
            try {
                stack.pushClip(host, pose, new Rect2f(20, 20, 40, 40));
                stack.pushClip(host, pose, new Rect2f(90, 70, 30, 30));
                assertEquals(ScreenRectangle.empty(), host.peek());
                throw new ArithmeticException();
            } finally {
                stack.end(host);
            }
        });
        stack.end(host);
        assertSame(original, host.peek());
        assertThrows(IllegalStateException.class, () -> stack.popClip(host));
        assertSame(original, host.peek());
    }

    @Test
    void containViewportClipCoversBaseCanvas() throws ReflectiveOperationException {
        var host = host();
        var stack = new RenderStack();
        stack.begin();
        stack.pushClip(host, containPose(), new Rect2f(0, 0, SCENE_W, SCENE_H));
        assertTrue(host.peek().left() >= 0 && host.peek().left() <= 32);
        assertTrue(host.peek().top() >= 0 && host.peek().top() <= 32);
        assertTrue(host.peek().width() > VIEW_W - 64 && host.peek().height() > VIEW_H - 64);
        stack.pushClip(host, containPose(), new Rect2f(500, 300, 200, 100));
        assertTrue(host.peek().width() > 0 && host.peek().height() > 0);
        stack.end(host);
    }

    @Test
    void identityPoseClampsToScreen() throws ReflectiveOperationException {
        var host = host();
        var stack = new RenderStack();
        stack.begin();
        stack.pushClip(host, new Matrix3x2f(), new Rect2f(0, 0, SCENE_W, SCENE_H));
        assertEquals(new ScreenRectangle(0, 0, (int) VIEW_W, (int) VIEW_H), host.peek());
        stack.end(host);
    }

    @Test
    void sdfRectStateClipsBoundsAgainstScissorAndDropsEmptyOrDisjoint() {
        Matrix3x2f identity = new Matrix3x2f();
        assertNull(new SdfRectState(null, identity, 10f, 10f, 50f, 50f, -1, 4, 0,
                ScreenRectangle.empty()).bounds());
        assertNull(new SdfRectState(null, identity, 10f, 10f, 50f, 50f, -1, 4, 0,
                new ScreenRectangle(100, 100, 40, 40)).bounds());
        assertEquals(new ScreenRectangle(20, 20, 30, 30),
                new SdfRectState(null, identity, 10f, 10f, 50f, 50f, -1, 4, 0,
                        new ScreenRectangle(20, 20, 100, 100)).bounds());
        assertNull(new SdfRectState(null, identity, 10f, 10f, 10f, 10f, -1, 4, 0, null).bounds());
    }
}
