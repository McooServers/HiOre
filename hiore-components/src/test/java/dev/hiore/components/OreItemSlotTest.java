package dev.hiore.components;

import dev.hiore.components.platform.IGameObjectRenderer;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** E4: single-count display, dynamic count colouring and bounds-based item centring. */
class OreItemSlotTest {
    private static IGameObjectRenderer.IItemHandle item(int count) {
        return new IGameObjectRenderer.IItemHandle() {
            @Override
            public boolean isEmpty() {
                return false;
            }

            @Override
            public int count() {
                return count;
            }

            @Override
            public boolean isDamageable() {
                return false;
            }

            @Override
            public int durability() {
                return 0;
            }

            @Override
            public int durabilityMax() {
                return 0;
            }
        };
    }

    private static OreItemSlot slot(int count, int size, int slotOuter) {
        OreItemSlot slot = new OreItemSlot(TestFixtures.context(), SlotStyle.STANDARD_18);
        slot.setItem(item(count));
        slot.style().width(size).height(size);
        ComponentTree tree = new ComponentTree(slot);
        tree.layout(new Rect2f(0f, 0f, size, size));
        tree.layout(new Rect2f(0f, 0f, size, size));
        return slot;
    }

    @Test
    void hiddenChromeKeepsItemSingleCountWarningAndPointer() {
        RecordingRenderer renderer = new RecordingRenderer();
        OreItemSlot slot = new OreItemSlot(TestFixtures.context(renderer), SlotStyle.STANDARD_18)
                .setChromeVisible(false).setShowSingleCount(true).setCountArgb(0xFFFF2929);
        slot.setItem(item(1));
        var tree = new ComponentTree(slot);
        tree.clearFocus();
        tree.layout(new Rect2f(0, 0, 18, 18));
        slot.setHovered(true);
        CountingContext ctx = new CountingContext();
        slot.renderBackground(ctx);
        slot.renderForeground(ctx);
        assertEquals(0, ctx.chrome);
        assertEquals(1, ctx.argbCount);
        assertEquals(0xFFFF2929, ctx.lastArgb);
        assertEquals(14, renderer.rect.width());
        var clicks = new java.util.concurrent.atomic.AtomicInteger();
        slot.setOnClick(clicks::incrementAndGet);
        org.junit.jupiter.api.Assertions.assertTrue(slot.pointerDown(8, 8));
        org.junit.jupiter.api.Assertions.assertTrue(slot.pointerUp(8, 8));
        assertEquals(1, clicks.get());
    }

    @Test
    void singleCountHiddenUnlessEnabled() {
        OreItemSlot hidden = slot(1, 18, 18);
        CountingContext c1 = new CountingContext();
        hidden.renderForeground(c1);
        assertEquals(0, c1.textCount, "count == 1 must be hidden by default");

        OreItemSlot shown = slot(1, 18, 18);
        shown.setShowSingleCount(true);
        CountingContext c2 = new CountingContext();
        shown.renderForeground(c2);
        assertEquals(1, c2.textCount, "count == 1 must be drawn when showSingleCount is on");
    }

    @Test
    void customArgbThenClearRestoresDefault() {
        OreItemSlot slot = slot(5, 18, 18);
        slot.setShowSingleCount(true);
        slot.setCountArgb(0xFFFF2929);

        CountingContext argbCtx = new CountingContext();
        slot.renderForeground(argbCtx);
        assertEquals(1, argbCtx.argbCount);
        assertEquals(0xFFFF2929, argbCtx.lastArgb);

        slot.clearCountColor();
        CountingContext plainCtx = new CountingContext();
        slot.renderForeground(plainCtx);
        assertEquals(1, plainCtx.textCount, "after clear it must use the default themed colour path");
        assertEquals(0, plainCtx.argbCount);
    }

    @Test
    void itemIsCentredAndScaledFromBounds() {
        OreItemSlot slot = slot(1, 22, 22);
        RecordingRenderer renderer = new RecordingRenderer();
        OreItemSlot withRenderer = new OreItemSlot(TestFixtures.context(renderer), SlotStyle.STANDARD_18);
        withRenderer.setItem(item(1));
        withRenderer.style().width(22).height(22);
        ComponentTree tree = new ComponentTree(withRenderer);
        tree.layout(new Rect2f(0f, 0f, 22f, 22f));
        tree.layout(new Rect2f(0f, 0f, 22f, 22f));

        CountingContext ctx = new CountingContext();
        withRenderer.renderBackground(ctx);

        assertEquals(2f, renderer.rect.x(), 0.001f);
        assertEquals(2f, renderer.rect.y(), 0.001f);
        assertEquals(18f, renderer.rect.width(), 0.001f);
        assertEquals(18f, renderer.rect.height(), 0.001f);
    }

    private static final class CountingContext implements IRenderContext {
        private int chrome;
        private int textCount;
        private int argbCount;
        private int lastArgb;

        @Override
        public void begin() {
        }

        @Override
        public void end() {
        }

        @Override
        public void submitPixelRect(Rect2f rect, int argb) {
            chrome++;
        }

        @Override
        public void submitSdfRect(Rect2f rect, int argb, float radius, float border) {
        }

        @Override
        public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
            textCount++;
        }

        @Override
        public void submitTextArgb(IText text, float x, float y, TypeRole role, int argb) {
            argbCount++;
            lastArgb = argb;
        }

        @Override
        public void pushClip(Rect2f rect) {
        }

        @Override
        public void popClip() {
        }

        @Override
        public void pushTransform(float translateX, float translateY, float scale) {
        }

        @Override
        public void popTransform() {
        }

        @Override
        public void pushOpacity(float alpha) {
        }

        @Override
        public void popOpacity() {
        }
    }

    private static final class RecordingRenderer implements IGameObjectRenderer {
        private final Rect2f rect = new Rect2f();

        @Override
        public void submitItem(IItemHandle handle, Rect2f rect, float scale) {
            this.rect.set(rect.x(), rect.y(), rect.width(), rect.height());
        }

        @Override
        public void submitFluid(IFluidHandle handle, Rect2f rect) {
        }

        @Override
        public void submitEntity(IEntityHandle handle, Rect2f rect, float yaw, float pitch) {
        }
    }
}