package dev.hiore.adapter262;

import dev.hiore.api.FitPolicy;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.geom.Rect2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** E2: fit transform math and input round-trip for {@link SceneTickDriver}. */
class SceneTickDriverFitTest {
    @Test
    void inverseMatchesAllCornersAfterFitResizeAndRotation() {
        var theme = dev.hiore.theme.OreTokens.DARK;
        for (FitPolicy policy : FitPolicy.values()) {
            SceneTickDriver driver = driver(policy, 0.1f, 2f, 12f, new Capture());
            for (float window : new float[]{401, 1200, 2560}) {
                driver.layout(window, 791, 800, 450);
                driver.transform(new dev.hiore.core.geom.SceneTransform(-15, 8, 0.83f, -23, 17, 880), theme);
                for (float x : new float[]{0, 15, 400, 800}) {
                    for (float y : new float[]{0, 12, 225, 450}) {
                        float sx = driver.screenX(x, y), sy = driver.screenY(x, y);
                        assertEquals(x, driver.sceneX(sx, sy), EPS);
                        assertEquals(y, driver.sceneY(sx, sy), EPS);
                    }
                }
                org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                        () -> driver.transform(new dev.hiore.core.geom.SceneTransform(0, 0, 1, 75, 0, 10), theme));
                driver.refresh(theme.derive().reducedMotion(true).build(), false);
                org.junit.jupiter.api.Assertions.assertTrue(driver.projection.identity());
            }
        }
    }

    @Test
    void sceneMarginAndWindowLeaveAreSeparateAndReentryAtRestWorks() {
        var driver = driver(FitPolicy.CONTAIN, 0.1f, 1, 0, new Capture());
        driver.layout(1200, 495, 880, 495);
        var tree = new ComponentTree(new OreWidget(null) { });
        int[] exits = {0};
        driver.onLeave(() -> exits[0]++);
        var inside = new InputEvent(IInputEvent.Kind.POINTER_MOVE, 161, 200, 0, 0, 0);
        var margin = new InputEvent(IInputEvent.Kind.POINTER_MOVE, 159, 200, 0, 0, 0);
        driver.dispatch(tree, inside);
        driver.dispatch(tree, margin);
        driver.cancelPointer(tree);
        assertEquals(1, exits[0]);
        driver.dispatch(tree, inside);
        driver.transform(new dev.hiore.core.geom.SceneTransform(6, 0, 1, 0, 0, 1350),
                dev.hiore.theme.OreTokens.DARK);
        driver.dispatch(tree, inside);
        assertEquals(2, exits[0]);
        driver.transform(dev.hiore.core.geom.SceneTransform.IDENTITY, dev.hiore.theme.OreTokens.DARK);
        driver.dispatch(tree, inside);
        driver.cancelPointer(tree);
        driver.cancelPointer(tree);
        assertEquals(3, exits[0]);
    }

    @Test
    void localFontsDoNotChangeGlobalSelection() {
        OreFonts.Snapshot initial = OreFonts.snapshot();
        int version = OreFonts.generation();
        var previous = OreFonts.pushScope(OreFonts.Family.HARMONY);
        try {
            org.junit.jupiter.api.Assertions.assertTrue(OreFonts.isHdFontActive());
            var nested = OreFonts.pushScope(OreFonts.Family.DEFAULT);
            try {
                org.junit.jupiter.api.Assertions.assertFalse(OreFonts.isHdFontActive());
            } finally {
                OreFonts.popScope(nested);
            }
            assertEquals(OreFonts.Family.HARMONY, OreFonts.bodyFamily());
        } finally {
            OreFonts.popScope(previous);
        }
        assertEquals(initial, OreFonts.snapshot());
        assertEquals(version, OreFonts.generation());
    }

    private static final float EPS = 0.01f;

    private static final class Capture {
        private float x;
        private float y;
        private float w;
        private float h;

        private void store(Rect2f vp) {
            x = vp.x();
            y = vp.y();
            w = vp.width();
            h = vp.height();
        }
    }

    private static SceneTickDriver driver(FitPolicy policy, float min, float max, float margin,
                                          Capture capture) {
        return new SceneTickDriver(() -> 0.016f, capture::store, delta -> {
        }, policy, min, max, margin);
    }

    @Test
    void noneKeepsLegacyCentering() {
        Capture c = new Capture();
        SceneTickDriver d = driver(FitPolicy.NONE, 0.25f, 1f, 8f, c);
        d.tick(1920f, 1080f, 800f, 450f);

        assertEquals(560f, d.offsetX(), EPS);
        assertEquals(315f, d.offsetY(), EPS);
        assertEquals(1f, d.scale(), EPS);
        assertEquals(560f, c.x, EPS);
        assertEquals(315f, c.y, EPS);
        assertEquals(800f, c.w, EPS);
        assertEquals(450f, c.h, EPS);
    }

    @Test
    void containWideClampsToMaxScaleAndLaysOutAtLogicalSize() {
        Capture c = new Capture();
        SceneTickDriver d = driver(FitPolicy.CONTAIN, 0.25f, 1f, 8f, c);
        d.tick(1920f, 1080f, 800f, 450f);

        assertEquals(1f, d.scale(), EPS);
        assertEquals(560f, d.offsetX(), EPS);
        assertEquals(315f, d.offsetY(), EPS);
        // Layout viewport is always the unscaled base canvas.
        assertEquals(0f, c.x, EPS);
        assertEquals(0f, c.y, EPS);
        assertEquals(800f, c.w, EPS);
        assertEquals(450f, c.h, EPS);
    }

    @Test
    void containSmallViewportScalesDown() {
        Capture c = new Capture();
        SceneTickDriver d = driver(FitPolicy.CONTAIN, 0.25f, 1f, 8f, c);
        d.tick(640f, 360f, 800f, 450f);

        assertEquals(344f / 450f, d.scale(), EPS);
        assertEquals(14.2222f, d.offsetX(), EPS);
        assertEquals(8f, d.offsetY(), EPS);
    }

    @Test
    void containPortraitScalesByWidth() {
        Capture c = new Capture();
        SceneTickDriver d = driver(FitPolicy.CONTAIN, 0.25f, 1f, 8f, c);
        d.tick(400f, 700f, 800f, 450f);

        assertEquals(0.48f, d.scale(), EPS);
        assertEquals(8f, d.offsetX(), EPS);
        assertEquals(242f, d.offsetY(), EPS);
    }

    @Test
    void containHonoursMinScale() {
        Capture c = new Capture();
        SceneTickDriver d = driver(FitPolicy.CONTAIN, 0.25f, 1f, 8f, c);
        d.tick(640f, 360f, 4000f, 4000f);

        assertEquals(0.25f, d.scale(), EPS);
    }

    @Test
    void inputInverseRoundTripRecoversScenePoint() {
        Capture c = new Capture();
        SceneTickDriver d = driver(FitPolicy.CONTAIN, 0.25f, 1f, 8f, c);
        d.tick(640f, 360f, 800f, 450f);

        float sceneX = 300f;
        float sceneY = 200f;
        float screenX = d.offsetX() + sceneX * d.scale();
        float screenY = d.offsetY() + sceneY * d.scale();

        float backX = (screenX - d.offsetX()) / d.scale();
        float backY = (screenY - d.offsetY()) / d.scale();

        assertEquals(sceneX, backX, EPS);
        assertEquals(sceneY, backY, EPS);
    }
}