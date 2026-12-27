package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.ITextInputHost;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OreTextFieldTest {
    private static final int SHIFT = 1;
    private static final int CTRL = 2;

    @Test
    void longTextClipsAndScrollsWhileKeepingCaretAndSelectionInsideClip() {
        ComponentContext context = TestFixtures.context();
        OreTextField field = new OreTextField(context, InputValidation.TEXT, 64);
        field.style().width(66f).height(20f);
        ComponentTree tree = new ComponentTree(field);
        tree.layout(new Rect2f(10f, 20f, 66f, 20f));
        field.setFocused(true);

        field.setText("abcd");
        tree.update(0f);
        assertEquals(0f, field.scrollOffset(), 0.001f);
        assertEquals(24f, field.textWidth(), 0.001f);
        assertEquals(60f, field.contentWidth(), 0.001f);

        String longText = "0123456789abcdefghij";
        field.setText(longText);
        tree.update(0f);
        assertEquals(120f, field.textWidth(), 0.001f);
        assertEquals(61f, field.scrollOffset(), 0.001f);
        assertEquals(59f, field.caretVisibleX(), 0.001f);

        // Extend selection leftward and verify drawn clip/rect bounds.
        for (int i = 0; i < 6; i++) {
            assertTrue(field.keyPressed(KeyCodes.LEFT, SHIFT));
        }
        assertTrue(field.hasSelection());
        assertEquals("efghij", field.selectedText());
        tree.update(0f);

        RecordingRenderContext render = new RecordingRenderContext();
        field.renderForeground(render);
        assertEquals(1, render.pushCount);
        assertEquals(1, render.popCount);
        assertEquals(0, render.depth);
        Rect2f clip = render.lastClip;
        assertEquals(13f, clip.x(), 0.001f);
        assertEquals(21f, clip.y(), 0.001f);
        assertEquals(60f, clip.width(), 0.001f);
        assertEquals(18f, clip.height(), 0.001f);
        assertEquals(1, render.textCount);

        int selectionArgb = OreTokens.DARK.color(ColorRole.SELECTION);
        int caretArgb = OreTokens.DARK.color(ColorRole.CARET);
        Rect2f selectionRect = render.rectFor(selectionArgb);
        Rect2f caretRect = render.rectFor(caretArgb);
        assertTrue(selectionRect.x() >= clip.x() - 0.01f);
        assertTrue(selectionRect.right() <= clip.right() + 0.01f);
        assertTrue(selectionRect.width() > 0f);
        assertTrue(caretRect.x() >= clip.x() - 0.01f);
        assertTrue(caretRect.right() <= clip.right() + 0.01f);

        // HOME pulls scroll back to 0, END pushes back to maxScroll.
        assertTrue(field.keyPressed(KeyCodes.HOME, 0));
        tree.update(0f);
        assertEquals(0f, field.scrollOffset(), 0.001f);
        assertEquals(0f, field.caretVisibleX(), 0.001f);
        assertFalse(field.hasSelection());

        assertTrue(field.keyPressed(KeyCodes.END, 0));
        tree.update(0f);
        assertEquals(61f, field.scrollOffset(), 0.001f);
        assertEquals(59f, field.caretVisibleX(), 0.001f);

        // Shrinking text pulls scrollOffset back to 0.
        field.setText("ok");
        tree.update(0f);
        assertEquals(0f, field.scrollOffset(), 0.001f);
    }

    @Test
    void localSelectionSupportsCopyDeleteReplaceAndFullLengthOverwrite() {
        ComponentContext context = TestFixtures.context();
        OreTextField field = new OreTextField(context, InputValidation.TEXT, 6);
        field.style().width(120f).height(20f);
        ComponentTree tree = new ComponentTree(field);
        tree.layout(new Rect2f(0f, 0f, 120f, 20f));
        field.setFocused(true);
        field.setText("abcdef");

        // Without selection, Ctrl+C falls back to full value.
        assertTrue(field.keyPressed(KeyCodes.C, CTRL));
        assertEquals("abcdef", context.clipboard().get());

        // Select last 3 chars with Shift+Left.
        assertTrue(field.keyPressed(KeyCodes.LEFT, SHIFT));
        assertTrue(field.keyPressed(KeyCodes.LEFT, SHIFT));
        assertTrue(field.keyPressed(KeyCodes.LEFT, SHIFT));
        assertEquals("def", field.selectedText());
        assertTrue(field.keyPressed(KeyCodes.C, CTRL));
        assertEquals("def", context.clipboard().get());

        // At maxLength, typing replaces the selected range.
        assertTrue(field.charTyped('X'));
        assertEquals("abcX", field.text());
        assertFalse(field.hasSelection());
        assertEquals(4, field.caret());

        // Ctrl+A selects all and Backspace clears it.
        assertTrue(field.keyPressed(KeyCodes.A, CTRL));
        assertEquals("abcX", field.selectedText());
        assertTrue(field.keyPressed(KeyCodes.BACKSPACE, 0));
        assertEquals("", field.text());
        assertEquals(0, field.caret());

        // Undo restores previous value, moves caret back to end, and collapses selection.
        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("abcX", field.text());
        assertEquals(4, field.caret());
        assertFalse(field.hasSelection());

        // Shift+Home / Shift+End and collapse with unmodified arrow keys.
        assertTrue(field.keyPressed(KeyCodes.HOME, SHIFT));
        assertEquals("abcX", field.selectedText());
        assertTrue(field.keyPressed(KeyCodes.LEFT, 0));
        assertEquals(0, field.caret());
        assertFalse(field.hasSelection());
        assertTrue(field.keyPressed(KeyCodes.END, SHIFT));
        assertEquals("abcX", field.selectedText());
        assertTrue(field.keyPressed(KeyCodes.RIGHT, 0));
        assertEquals(4, field.caret());
        assertFalse(field.hasSelection());
    }

    @Test
    void mouseClickAndDragSelectAndSyncWithHostedInput() {
        MockHost host = new MockHost();
        ComponentContext context = TestFixtures.context().setTextInputFactory(limit -> host);
        OreTextField field = new OreTextField(context, InputValidation.TEXT, 32);
        field.style().width(120f).height(20f);
        ComponentTree tree = new ComponentTree(field);
        tree.layout(new Rect2f(0f, 0f, 120f, 20f));
        field.setText("abcdefghij");
        tree.update(0f);

        float insetX = Border.THICK.value() + Border.HAIRLINE.value();
        float midY = 10f;
        // Click before inset clamps to index 0.
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, 1f, midY, 0, 0, 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, 1f, midY, 0, 0, 0)));
        assertEquals(0, field.caret());
        assertFalse(field.hasSelection());

        // Drag from index 2 (12px) to index 6 (36px).
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_DOWN, insetX + 12f, midY, 0, 0, 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_MOVE, insetX + 36f, midY, 0, 0, 0)));
        assertTrue(tree.dispatch(new InputEvent(IInputEvent.Kind.POINTER_UP, insetX + 36f, midY, 0, 0, 0)));
        assertEquals(2, field.selectionStart());
        assertEquals(6, field.selectionEnd());
        assertEquals("cdef", field.selectedText());
        assertEquals(2, host.anchor);
        assertEquals(6, host.cursor);

        // Native-initiated selection change syncs back on update.
        host.focused = true;
        host.anchor = 1;
        host.cursor = 4;
        tree.update(0f);
        assertEquals(1, field.selectionStart());
        assertEquals(4, field.selectionEnd());
        assertEquals("bcd", field.selectedText());
    }

    @Test
    void hostedInputSupportsCtrlZUndoAcrossTicksAndSameTick() {
        MockHost host = new MockHost();
        ComponentContext context = TestFixtures.context().setTextInputFactory(limit -> host);
        OreTextField field = new OreTextField(context, InputValidation.TEXT, 32);
        field.style().width(120f).height(20f);
        ComponentTree tree = new ComponentTree(field);
        tree.layout(new Rect2f(0f, 0f, 120f, 20f));
        field.setFocused(true);
        host.focused = true;

        // Multi-step native edits across ticks.
        host.setValue("a");
        tree.update(0f);
        host.setValue("ab");
        tree.update(0f);
        host.setValue("abc");
        tree.update(0f);
        assertEquals("abc", field.text());

        // Pure cursor/selection moves must not push spurious undo snapshots.
        host.anchor = 0;
        host.cursor = 2;
        tree.update(0f);
        host.anchor = 1;
        host.cursor = 3;
        tree.update(0f);

        // Ctrl+Shift+Z and Ctrl+Alt+Z must not be intercepted as undo.
        assertFalse(field.keyPressed(KeyCodes.Z, CTRL | SHIFT));
        assertFalse(field.keyPressed(KeyCodes.Z, CTRL | 4));
        assertEquals("abc", field.text());

        // While IME preedit is active, Ctrl+Z must not touch text or undo stack.
        host.preedit = "ni";
        assertFalse(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("abc", field.text());
        host.preedit = "";

        // Same-tick native edit before update() followed immediately by Ctrl+Z.
        host.setValue("abcd");
        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("abc", field.text());
        assertEquals("abc", host.value());
        assertEquals(3, field.caret());
        assertEquals(3, host.cursor);
        assertEquals(3, host.anchor);

        // Undo remaining steps back to empty string.
        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("ab", field.text());
        assertEquals("ab", host.value());
        assertEquals(2, host.cursor);
        assertEquals(2, host.anchor);

        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("a", field.text());
        assertEquals("a", host.value());
        assertEquals(1, host.cursor);
        assertEquals(1, host.anchor);

        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("", field.text());
        assertEquals("", host.value());
        assertEquals(0, host.cursor);
        assertEquals(0, host.anchor);

        // Extra Ctrl+Z on empty stack safely returns true with no change.
        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("", field.text());
        assertEquals("", host.value());

        // Deletion followed by Ctrl+Z must advance caret forward to follow restored characters.
        host.setValue("a");
        tree.update(0f);
        host.setValue("ab");
        tree.update(0f);
        host.setValue("abc");
        tree.update(0f);
        assertEquals(3, field.caret());

        host.setValue("ab");
        tree.update(0f);
        host.setValue("a");
        tree.update(0f);
        host.setValue("");
        tree.update(0f);
        assertEquals(0, field.caret());

        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("a", field.text());
        assertEquals("a", host.value());
        assertEquals(1, field.caret());
        assertEquals(1, host.cursor);
        assertEquals(1, host.anchor);

        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("ab", field.text());
        assertEquals("ab", host.value());
        assertEquals(2, field.caret());
        assertEquals(2, host.cursor);
        assertEquals(2, host.anchor);

        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("abc", field.text());
        assertEquals("abc", host.value());
        assertEquals(3, field.caret());
        assertEquals(3, host.cursor);
        assertEquals(3, host.anchor);

        // Right-to-left Shift+Left selection (anchor=3, cursor=1) + delete, then Ctrl+Z restores caret to 3.
        host.anchor = 3;
        host.cursor = 1;
        tree.update(0f);
        host.value = "a";
        host.cursor = 1;
        host.anchor = 1;
        tree.update(0f);
        assertEquals("a", field.text());
        assertEquals(1, field.caret());

        assertTrue(field.keyPressed(KeyCodes.Z, CTRL));
        assertEquals("abc", field.text());
        assertEquals("abc", host.value());
        assertEquals(3, field.caret());
        assertEquals(3, host.cursor);
        assertEquals(3, host.anchor);
    }

    private static final class MockHost implements ITextInputHost {
        private String value = "";
        private String preedit = "";
        private int cursor;
        private int anchor;
        private boolean focused;

        @Override
        public void setBounds(float x, float y, float width, float height) {
        }

        @Override
        public void setValue(String value) {
            this.value = value;
            cursor = value.length();
            anchor = cursor;
        }

        @Override
        public String value() {
            return value;
        }

        @Override
        public void setMaxLength(int maxLength) {
        }

        @Override
        public void setFocused(boolean focused) {
            this.focused = focused;
        }

        @Override
        public boolean nativeFocused() {
            return focused;
        }

        @Override
        public boolean keyPressed(int key, int modifiers) {
            return false;
        }

        @Override
        public boolean charTyped(int codepoint) {
            return false;
        }

        @Override
        public void insertText(String text) {
            value += text;
            cursor = value.length();
            anchor = cursor;
        }

        @Override
        public int cursorPosition() {
            return cursor;
        }

        @Override
        public int selectionAnchor() {
            return anchor;
        }

        @Override
        public void setSelection(int anchor, int cursor) {
            this.anchor = anchor;
            this.cursor = cursor;
        }

        @Override
        public String preeditText() {
            return preedit;
        }
    }

    private static final class RecordingRenderContext implements IRenderContext {
        private final List<Rect2f> rects = new ArrayList<>();
        private final List<Integer> colors = new ArrayList<>();
        private Rect2f lastClip;
        private int pushCount;
        private int popCount;
        private int depth;
        private int textCount;
        private IText lastText;

        private Rect2f rectFor(int argb) {
            for (int i = 0; i < colors.size(); i++) {
                if (colors.get(i) == argb) {
                    return rects.get(i);
                }
            }
            throw new AssertionError("Missing rect for color " + Integer.toHexString(argb));
        }

        @Override
        public void begin() {
        }

        @Override
        public void end() {
        }

        @Override
        public void submitPixelRect(Rect2f rect, int argb) {
            rects.add(new Rect2f(rect.x(), rect.y(), rect.width(), rect.height()));
            colors.add(argb);
        }

        @Override
        public void submitSdfRect(Rect2f rect, int argb, float radius, float border) {
        }

        @Override
        public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
            textCount++;
            lastText = text;
        }

        @Override
        public void pushClip(Rect2f rect) {
            pushCount++;
            depth++;
            lastClip = new Rect2f(rect.x(), rect.y(), rect.width(), rect.height());
        }

        @Override
        public void popClip() {
            popCount++;
            depth--;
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

    @Test
    void placeholderRendersWhenEmptyAndOnChangeIgnoresProgrammaticSetText() {
        ComponentContext context = TestFixtures.context();
        OreTextField field = new OreTextField(context, InputValidation.SEARCH, 32);
        field.style().width(120f).height(20f);
        field.setPlaceholder(new LiteralText("Search mods..."));
        List<String> changes = new ArrayList<>();
        field.setOnChange(changes::add);
        ComponentTree tree = new ComponentTree(field);
        tree.layout(new Rect2f(0f, 0f, 120f, 20f));
        tree.update(0f);

        RecordingRenderContext render = new RecordingRenderContext();
        field.renderForeground(render);
        assertEquals(1, render.textCount);

        field.setText("preset");
        tree.update(0f);
        assertTrue(changes.isEmpty());

        field.setFocused(true);
        field.charTyped('!');
        tree.update(0f);
        assertEquals(List.of("preset!"), changes);
    }

    @Test
    void placeholderHidesWhenFocusedAndCaretIsVerticallyCentered() {
        ComponentContext context = TestFixtures.context();
        OreTextField field = new OreTextField(context, InputValidation.SEARCH, 32);
        field.style().width(120f).height(24f);
        field.setPlaceholder(new LiteralText("Search mods..."));
        ComponentTree tree = new ComponentTree(field);
        tree.layout(new Rect2f(0f, 0f, 120f, 24f));
        field.setFocused(false);
        tree.update(0f);

        RecordingRenderContext unfocused = new RecordingRenderContext();
        field.renderForeground(unfocused);
        assertEquals(1, unfocused.textCount);
        assertEquals("Search mods...", context.textSource().resolve(unfocused.lastText));

        field.setFocused(true);
        tree.update(0f);
        RecordingRenderContext focused = new RecordingRenderContext();
        field.renderForeground(focused);
        Rect2f caret = focused.rectFor(OreTokens.DARK.color(ColorRole.CARET));
        assertEquals(6f, caret.y(), 0.01f);
        assertEquals(12f, caret.height(), 0.01f);
        // Empty focused field hides placeholder immediately.
        assertEquals(1, focused.textCount);
        assertEquals("", context.textSource().resolve(focused.lastText));

        field.setFocused(false);
        tree.update(0f);
        RecordingRenderContext unfocusedAgain = new RecordingRenderContext();
        field.renderForeground(unfocusedAgain);
        assertEquals(1, unfocusedAgain.textCount);
        assertEquals("Search mods...", context.textSource().resolve(unfocusedAgain.lastText));
    }

    @Test
    void leadingIconReducesContentWidthAndRendersSvgInSpotlightMode() {
        ComponentContext context = TestFixtures.context();
        context.setTheme(OreTokens.SOFT);
        OreTextField field = new OreTextField(context, InputValidation.SEARCH, 32)
                .setLeadingIcon(OreToolCard.SVG_SEARCH);
        field.style().width(160f).height(24f);
        ComponentTree tree = new ComponentTree(field);
        tree.layout(new Rect2f(0f, 0f, 160f, 24f));
        tree.update(0f);
        assertTrue(field.contentWidth() < 140f);
        int[] svgCalls = { 0 };
        TestRenderContext render = new TestRenderContext() {
            @Override
            public void submitSvg(SvgDocument svg, Rect2f rect, int tintArgb) {
                svgCalls[0]++;
            }
        };
        field.renderBackground(render);
        assertEquals(1, svgCalls[0]);
    }
}
