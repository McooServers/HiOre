package dev.hiore.core.anim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScrollPhysicsTest {
    @Test
    void singleNotchDecaysToExactDistance() {
        ScrollPhysics physics = new ScrollPhysics();
        physics.impulse(48f, 500f, 40f);
        assertTrue(physics.isActive(500f));
        for (int i = 0; i < 120; i++) {
            physics.advance(0.016f, 500f, 40f);
        }
        assertEquals(48f, physics.position(), 0.001f);
        assertEquals(0f, physics.velocity());
        assertFalse(physics.isActive(500f));

        ScrollPhysics small = new ScrollPhysics();
        small.impulse(20f, 500f, 40f);
        for (int i = 0; i < 120; i++) {
            small.advance(0.016f, 500f, 40f);
        }
        assertEquals(20f, small.position(), 0.001f);
        assertEquals(0f, small.velocity());
    }

    @Test
    void consecutiveImpulsesAccelerateAndRespectMaxVelocity() {
        ScrollPhysics physics = new ScrollPhysics();
        physics.impulse(48f, 5000f, 40f);
        float firstV = physics.velocity();
        physics.impulse(48f, 5000f, 40f);
        assertTrue(physics.velocity() > firstV * 2f,
                "consecutive same-direction impulse should apply mild boost");

        for (int i = 0; i < 50; i++) {
            physics.impulse(48f, 5000f, 40f);
        }
        assertEquals((float) ScrollPhysics.MAX_VELOCITY, physics.velocity(), 0.001f);
    }

    @Test
    void reverseImpulseImmediatelyBrakesAndReverses() {
        ScrollPhysics physics = new ScrollPhysics();
        physics.stopAt(200f);
        physics.impulse(48f, 500f, 40f);
        physics.impulse(48f, 500f, 40f);
        assertTrue(physics.velocity() > 0f);

        physics.impulse(-48f, 500f, 40f);
        assertEquals((float) (-48.0 * ScrollPhysics.DECAY_RATE), physics.velocity(), 0.01f);
    }

    @Test
    void momentumAndOverscrollAreFrameRateIndependent() {
        ScrollPhysics a = new ScrollPhysics();
        ScrollPhysics b = new ScrollPhysics();
        a.impulse(48f, 500f, 40f);
        b.impulse(48f, 500f, 40f);
        a.advance(0.125f, 500f, 40f);
        for (int i = 0; i < 8; i++) {
            b.advance(0.015625f, 500f, 40f);
        }
        assertEquals(a.position(), b.position(), 0.0001f);
        assertEquals(a.velocity(), b.velocity(), 0.0001f);

        ScrollPhysics oa = new ScrollPhysics();
        ScrollPhysics ob = new ScrollPhysics();
        oa.stopAt(-20f);
        ob.stopAt(-20f);
        oa.advance(0.125f, 500f, 40f);
        for (int i = 0; i < 8; i++) {
            ob.advance(0.015625f, 500f, 40f);
        }
        assertEquals(oa.position(), ob.position(), 0.0001f);
        assertEquals(oa.velocity(), ob.velocity(), 0.0001f);
    }

    @Test
    void topAndBottomOverscrollApplyRubberBandCeilingAndCriticallyDampedRebound() {
        float maxScroll = 300f;
        float limit = 40f;

        ScrollPhysics top = new ScrollPhysics();
        top.impulse(-48f, maxScroll, limit);
        float firstImpulseV = Math.abs(top.velocity());
        top.advance(0.05f, maxScroll, limit);
        float stretchAtFirst = -top.position();
        assertTrue(stretchAtFirst > 0f && stretchAtFirst < limit);

        top.stopAt(-limit * 0.75f);
        top.impulse(-48f, maxScroll, limit);
        assertTrue(Math.abs(top.velocity()) < firstImpulseV * 0.1f,
                "rubber-band resistance must sharply reduce outward impulse near limit");

        for (int i = 0; i < 50; i++) {
            top.impulse(-48f, maxScroll, limit);
            top.advance(0.016f, maxScroll, limit);
            assertTrue(top.position() >= -limit - 0.0001f, "top overscroll must never exceed limit");
        }
        for (int i = 0; i < 120; i++) {
            top.advance(0.016f, maxScroll, limit);
            assertTrue(top.position() <= 0.0001f, "critically damped rebound must not overshoot past 0");
        }
        assertEquals(0f, top.position());
        assertEquals(0f, top.velocity());
        assertFalse(top.isOverscrolled(maxScroll));

        ScrollPhysics bottom = new ScrollPhysics();
        bottom.stopAt(maxScroll);
        for (int i = 0; i < 50; i++) {
            bottom.impulse(48f, maxScroll, limit);
            bottom.advance(0.016f, maxScroll, limit);
            assertTrue(bottom.position() <= maxScroll + limit + 0.0001f,
                    "bottom overscroll must never exceed limit");
        }
        assertTrue(bottom.position() > maxScroll);
        for (int i = 0; i < 120; i++) {
            bottom.advance(0.016f, maxScroll, limit);
            assertTrue(bottom.position() >= maxScroll - 0.0001f,
                    "critically damped rebound must not overshoot past maxScroll");
        }
        assertEquals(maxScroll, bottom.position());
        assertEquals(0f, bottom.velocity());
    }

    @Test
    void fastCoastIntoBoundaryCushionsAndRebounds() {
        ScrollPhysics physics = new ScrollPhysics();
        physics.stopAt(180f);
        physics.impulse(200f, 200f, 40f);
        float maxReached = 180f;
        for (int i = 0; i < 120; i++) {
            physics.advance(0.016f, 200f, 40f);
            maxReached = Math.max(maxReached, physics.position());
        }
        assertTrue(maxReached > 200f && maxReached <= 240f,
                "fast coast into bottom boundary should cushion into overscroll: " + maxReached);
        assertEquals(200f, physics.position());
        assertEquals(0f, physics.velocity());
    }

    @Test
    void inwardImpulseWhileOverscrolledEscapesSmoothlyIntoBounds() {
        ScrollPhysics physics = new ScrollPhysics();
        physics.stopAt(-20f);
        physics.impulse(48f, 300f, 40f);
        assertTrue(physics.velocity() > 0f);
        for (int i = 0; i < 30; i++) {
            physics.advance(0.016f, 300f, 40f);
        }
        assertTrue(physics.position() > 0f && physics.position() < 300f);
    }

    @Test
    void stopClampShiftAndNonFiniteGuardsBehaveSafely() {
        ScrollPhysics physics = new ScrollPhysics();
        physics.stopAt(100f);
        physics.impulse(48f, 200f, 40f);
        physics.shift(15f);
        assertEquals(115f, physics.position());
        assertTrue(physics.velocity() > 0f);
        physics.shift(Float.NaN);
        assertEquals(115f, physics.position());

        physics.clampBounds(80f);
        assertEquals(80f, physics.position());
        assertEquals(0f, physics.velocity());

        assertFalse(physics.advance(0f, 80f, 40f));
        assertFalse(physics.advance(-1f, 80f, 40f));
        assertFalse(physics.advance(Float.NaN, 80f, 40f));
        physics.impulse(0f, 80f, 40f);
        physics.impulse(Float.POSITIVE_INFINITY, 80f, 40f);
        assertEquals(80f, physics.position());
        assertEquals(0f, physics.velocity());
    }
}
