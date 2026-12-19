package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.ITextInputHost;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Border;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;
import dev.hiore.theme.Motion;
import dev.hiore.theme.TypeRole;

import java.util.ArrayDeque;
import java.util.Deque;

public final class OreTextField extends OreInteractive {
    private final StringBuilder value = new StringBuilder();
    private final int maxLength;
    private final InputValidation validation;
    private final Deque<String> undo = new ArrayDeque<>();
    private final ITextInputHost inputHost;
    private int caret;
    private int shownCaret = -1;
    private int generation;
    private String shownValue = "";
    private String shownPreedit = "";
    private IText display;
    private TextMetrics metrics;
    private float caretWidth;
    private float blinkElapsed;

    public OreTextField(ComponentContext context, InputValidation validation, int maxLength) {
        this(context, validation, maxLength,
                validation == InputValidation.TEXT || validation == InputValidation.SEARCH
                        ? context.createTextInput(maxLength) : null);
    }

    public OreTextField(ComponentContext context, InputValidation validation, int maxLength,
                        ITextInputHost inputHost) {
        super(context);
        this.validation = validation;
        this.maxLength = maxLength;
        this.inputHost = inputHost;
        if (inputHost != null) {
            inputHost.setMaxLength(maxLength);
        }
        style().width(SizeToken.SLIDER_WIDTH.value()).height(SizeToken.CONTROL_HEIGHT_MD.value());
    }

    public String text() {
        return value.toString();
    }

    public void setText(String text) {
        String next = text == null ? "" : text;
        if (next.length() > maxLength) {
            next = next.substring(0, maxLength);
        }
        value.setLength(0);
        value.append(next);
        caret = value.length();
        if (inputHost != null) {
            inputHost.setValue(next);
        }
        markDirty();
    }

    public int caret() {
        return caret;
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        blinkElapsed = 0f;
        if (inputHost != null) {
            if (!focused) {
                syncFromHost();
            }
            inputHost.setFocused(focused);
        }
        if (focused) {
            caret = inputHost != null ? inputHost.cursorPosition() : value.length();
        }
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        if (inputHost != null) {
            inputHost.setBounds(bounds().x(), bounds().y(), bounds().width(), bounds().height());
        }
    }

    @Override
    public void update(float deltaSeconds) {
        if (isFocused() && inputHost != null && inputHost.nativeFocused()) {
            syncFromHost();
        }
        refreshDisplay();
        blinkElapsed += deltaSeconds;
        super.update(deltaSeconds);
    }

    @Override
    public boolean pointerDown(float x, float y) {
        return isEnabled() && contains(x, y);
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!isEnabled()) {
            return false;
        }
        if (inputHost != null) {
            if (inputHost.nativeFocused()) {
                syncFromHost();
                return false;
            }
            boolean handled = inputHost.keyPressed(key, modifiers);
            syncFromHost();
            return handled;
        }
        if (key == KeyCodes.BACKSPACE) {
            if (caret > 0) {
                int cp = value.codePointBefore(caret);
                pushUndo();
                value.delete(caret - Character.charCount(cp), caret);
                caret -= Character.charCount(cp);
            }
            return true;
        }
        if (key == KeyCodes.DELETE) {
            if (caret < value.length()) {
                int cp = value.codePointAt(caret);
                pushUndo();
                value.delete(caret, caret + Character.charCount(cp));
            }
            return true;
        }
        if (key == KeyCodes.LEFT) {
            caret = caret > 0 ? caret - Character.charCount(value.codePointBefore(caret)) : 0;
            return true;
        }
        if (key == KeyCodes.RIGHT) {
            caret = caret < value.length() ? caret + Character.charCount(value.codePointAt(caret)) : caret;
            return true;
        }
        if (key == KeyCodes.HOME) {
            caret = 0;
            return true;
        }
        if (key == KeyCodes.END) {
            caret = value.length();
            return true;
        }
        if (key == KeyCodes.C && (modifiers & 2) != 0) {
            context.clipboard().set(value.toString());
            return true;
        }
        if (key == KeyCodes.V && (modifiers & 2) != 0) {
            insert(context.clipboard().get());
            return true;
        }
        if (key == KeyCodes.Z && (modifiers & 2) != 0) {
            if (!undo.isEmpty()) {
                String previous = undo.pop();
                value.setLength(0);
                value.append(previous);
                caret = Math.min(caret, value.length());
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(int codepoint) {
        if (!isEnabled() || !valid(codepoint) || value.length() >= maxLength) {
            return false;
        }
        if (inputHost != null) {
            if (inputHost.nativeFocused()) {
                syncFromHost();
                return false;
            }
            boolean handled = inputHost.charTyped(codepoint);
            syncFromHost();
            return handled;
        }
        String inserted = new String(Character.toChars(codepoint));
        if (value.length() + inserted.length() > maxLength) {
            return false;
        }
        insert(inserted);
        return true;
    }

    private void syncFromHost() {
        String next = inputHost.value();
        if (next.contentEquals(value) && caret == inputHost.cursorPosition()) {
            return;
        }
        value.setLength(0);
        value.append(next);
        caret = Math.min(inputHost.cursorPosition(), value.length());
        markDirty();
    }

    private void insert(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (inputHost != null) {
            inputHost.insertText(text);
            syncFromHost();
            return;
        }
        int room = maxLength - value.length();
        if (room <= 0) {
            return;
        }
        String insert = text;
        if (insert.length() > room) {
            insert = insert.substring(0, room);
            if (!insert.isEmpty() && Character.isHighSurrogate(insert.charAt(insert.length() - 1))) {
                insert = insert.substring(0, insert.length() - 1);
            }
        }
        if (insert.isEmpty()) {
            return;
        }
        pushUndo();
        value.insert(caret, insert);
        caret += insert.length();
    }

    private boolean valid(int codepoint) {
        return switch (validation) {
            case INT -> Character.isDigit(codepoint);
            case FLOAT -> Character.isDigit(codepoint) || codepoint == '.';
            case TEXT, SEARCH -> Character.isValidCodePoint(codepoint) && codepoint >= ' ' && codepoint != 127;
        };
    }

    private void pushUndo() {
        undo.push(value.toString());
        if (undo.size() > 16) {
            undo.removeLast();
        }
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        FormAppearance form = context.theme().formAppearance();
        if (form != FormAppearance.ORE) {
            float edge = Border.HAIRLINE.value();
            float inset = form == FormAppearance.ROUNDED ? context.theme().radius(Radius.LG) : 0;
            fillForm(ctx, ColorRole.SURFACE_SUNKEN, x, y, bounds().width(), bounds().height(),
                    form == FormAppearance.ROUNDED ? Radius.LG : Radius.NONE);
            fill(ctx, isFocused() ? ColorRole.FOCUS_RING : ColorRole.SWITCH_TRACK, x + inset,
                    y + bounds().height() - edge, bounds().width() - inset * 2, edge);
            drawFocus(ctx);
            return;
        }
        fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, bounds().width(), bounds().height());
        outline(ctx, ColorRole.BORDER_OUTER, x, y, bounds().width(), bounds().height(), Border.HAIRLINE.value());
        drawFocus(ctx);
    }

    private void refreshDisplay() {
        int nextGeneration = context.textSource().generation();
        String preedit = inputHost == null || !isFocused() ? "" : inputHost.preeditText();
        if (generation == nextGeneration && shownCaret == caret && shownValue.contentEquals(value)
                && shownPreedit.equals(preedit)) {
            return;
        }
        generation = nextGeneration;
        shownCaret = caret;
        shownPreedit = preedit;
        String current = value.toString();
        shownValue = current;
        int caretPos = Math.min(caret, current.length());
        String presented = preedit.isEmpty() ? current
                : current.substring(0, caretPos) + preedit + current.substring(caretPos);
        display = new LiteralText(presented);
        metrics = context.textMeasurer().measure(display, TypeRole.BODY, 0f);
        int end = caretPos + preedit.length();
        caretWidth = end == presented.length() ? metrics.width() : context.textMeasurer()
                .measure(new LiteralText(presented.substring(0, end)), TypeRole.BODY, 0f).width();
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (metrics == null) {
            return;
        }
        ColorRole color = isEnabled() ? ColorRole.TEXT_PRIMARY : ColorRole.TEXT_DISABLED;
        text(ctx, display, bounds().x() + (Border.THICK.value() + Border.HAIRLINE.value()),
                textCenterY(bounds().y() + Border.HAIRLINE.value(), Math.max(Border.HAIRLINE.value(), bounds().height() - Border.THICK.value()), metrics),
                TypeRole.BODY, color);
        if (isFocused()) {
            float period = Motion.CARET_BLINK.millis() / 1000f;
            if ((blinkElapsed % (period * Border.THICK.value())) < period) {
                float caretX = bounds().x() + Border.THICK.value() + Border.HAIRLINE.value() + caretWidth;
                fill(ctx, ColorRole.CARET, caretX, bounds().y() + Space.XS.value(), Border.HAIRLINE.value(), Space.MD.value());
            }
        }
    }
}