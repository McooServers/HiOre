package dev.hiore.adapter262;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PipPlacementTest {
    record State(int x0, int y0) implements PictureInPictureRenderState {
        public int x1() { return x0 + 50; }
        public int y1() { return y0 + 50; }
        public float scale() { return 1; }
        public ScreenRectangle scissorArea() { return null; }
        public ScreenRectangle bounds() { return new ScreenRectangle(x0, y0, 50, 50); }
    }

    @Test
    void correctionIsPerSubmissionAndDoesNotReplaceCustomOrForeignPoses() {
        var placements = new PipPlacement();
        var first = new State(10, 15);
        var second = new State(10, 15);
        var vanilla = PictureInPictureRenderState.IDENTITY_POSE;
        placements.capture(10.25f, 14.625f);
        placements.submitted(first);
        placements.end();
        placements.capture(9.625f, 15.375f);
        placements.submitted(second);
        placements.end();
        var unrelated = new State(10, 15);
        placements.submitted(unrelated);
        assertSame(vanilla, placements.pose(unrelated, vanilla));
        assertEquals(0.25f, placements.pose(first, vanilla).m20());
        assertEquals(-0.375f, placements.pose(first, vanilla).m21());
        assertEquals(0.375f, placements.pose(second, vanilla).m21());
        var custom = new Matrix3x2f().translation(4, 6);
        assertSame(custom, placements.pose(first, custom));
        var a = placements.nextEntity();
        var b = placements.nextEntity();
        a.origin.set(1, 2, 3);
        b.origin.set(3, 4, 5);
        assertEquals(2f, a.origin.y);
        assertNotSame(a.rotation, b.rotation);
        placements.reset();
        assertSame(vanilla, placements.pose(first, vanilla));
        assertSame(a, placements.nextEntity());
    }
}
