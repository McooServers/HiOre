package dev.hiore.core.anim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpringTest {
    @Test
    void reversalPreservesMomentumPauseAndSettlement() {
        Spring spring = new Spring();
        spring.setTarget(1);
        spring.advance(0.04f, 200);
        float x = spring.value();
        float speed = spring.velocity();
        assertTrue(x > 0 && x < 1 && speed > 0);
        spring.setTarget(0);
        spring.advance(0, 200);
        assertEquals(x, spring.value());
        assertEquals(speed, spring.velocity());
        spring.advance(0.001f, 200);
        assertTrue(spring.value() > x);
        spring.advance(1, 200);
        assertEquals(0f, spring.value());
        assertEquals(0f, spring.velocity());
        spring.setTarget(1);
        spring.advance(0, 0);
        assertEquals(1f, spring.value());
        assertThrows(IllegalArgumentException.class, () -> spring.setTarget(Float.NaN));
    }

    @Test
    void responseIsIndependentOfFrameSubdivision() {
        Spring a = new Spring();
        Spring b = new Spring();
        a.setTarget(1);
        b.setTarget(1);
        a.advance(0.125f, 200);
        for (int i = 0; i < 8; i++) {
            b.advance(0.015625f, 200);
        }
        assertEquals(a.value(), b.value(), 0.00001);
        assertEquals(a.velocity(), b.velocity(), 0.00001);
    }
}
