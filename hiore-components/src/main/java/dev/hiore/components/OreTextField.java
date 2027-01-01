package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.ITextInputHost;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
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
import java.util.function.Consumer;

public final class OreTextField extends OreInteractive {
    private static final int MAX_UNDO = 32;
    private final StringBuilder value = new StringBuilder();
    private final int maxLength;
    private final InputValidation validation;
    private final Deque<UndoEntry> undo = new ArrayDeque<>();
    private final ITextInputHost inputHost;
    private int caret;
    private int selectionAnchor;
    private int shownCaret = -1;
    private int shownAnchor = -1;
    private float shownWidth = Float.NaN;
    private int generation;
    private String shownValue = "";
    private String shownPreedit = "";
    private IText display;
    private IText placeholder;
    private TextMetrics placeholderMetrics;
    private int placeholderGeneration = -1;
    private Consumer<String> onChange;
    private String lastNotified = "";
    private TextMetrics metrics;
    private float caretWidth;
    private float scrollX;
    private float selStartX;
    private float selEndX;
    private boolean dragging;
    private float blinkElapsed;
    private IconKey leadingIcon;
    private final Rect2f contentClip = new Rect2f();
    private final Rect2f pillInner = new Rect2f();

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
        if (shownValue.contentEquals(value)) {
            return shownValue;
        }
        if (lastNotified.contentEquals(value)) {
            return lastNotified;
        }
        return value.toString();
    }

    public void setText(String text) {
        String next = text == null ? "" : text;
        if (next.length() > maxLength) {
            next = next.substring(0, maxLength);
        }
        value.setLength(0);
        value.append(next);
        lastNotified = next;
        caret = value.length();
        selectionAnchor = caret;
        if (inputHost != null) {
            inputHost.setValue(next);
        }
        markDirty();
    }

    public void setPlaceholder(IText placeholder) {
        this.placeholder = placeholder;
        this.placeholderMetrics = null;
        this.placeholderGeneration = -1;
    }

    public void setOnChange(Consumer<String> onChange) {
        this.onChange = onChange;
        this.lastNotified = value.toString();
    }

    public OreTextField setLeadingIcon(IconKey key) {
        this.leadingIcon = key;
        return this;
    }

    private float leadingInset() {
        return leadingIcon == null ? 0f : SizeToken.ICON_MD.value() + Space.SM.value();
    }

    public int caret() {
        return caret;
    }

    public int selectionStart() {
        return Math.min(selectionAnchor, caret);
    }

    public int selectionEnd() {
        return Math.max(selectionAnchor, caret);
    }

    public boolean hasSelection() {
        return selectionStart() < selectionEnd();
    }

    public String selectedText() {
        int start = Math.min(selectionStart(), value.length());
        int end = Math.min(selectionEnd(), value.length());
        return start < end ? value.substring(start, end) : "";
    }

    public float scrollOffset() {
        return scrollX;
    }

    private float insetX() {
        return context.theme().formAppearance() == FormAppearance.ORE
                ? Border.THICK.value() + Border.HAIRLINE.value()
                : Space.XS.value() + Border.THICK.value();
    }

    public float contentWidth() {
        float insetX = insetX();
        return Math.max(Border.HAIRLINE.value(), bounds().width() - insetX * 2f - leadingInset());
    }

    public float textWidth() {
        return metrics == null ? 0f : metrics.width();
    }

    public float caretVisibleX() {
        return caretWidth - scrollX;
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        blinkElapsed = 0f;
        if (!focused) {
            dragging = false;
        }
        if (inputHost != null) {
            if (!focused) {
                syncFromHost();
            }
            inputHost.setFocused(focused);
        }
        if (focused) {
            caret = inputHost != null ? Math.min(inputHost.cursorPosition(), value.length()) : value.length();
            selectionAnchor = inputHost != null ? Math.min(inputHost.selectionAnchor(), value.length()) : caret;
        } else {
            selectionAnchor = caret;
        }
    }

    void syncNativeFrame(float x, float y, float width, float height) {
        if (inputHost != null) inputHost.setBounds(x, y, width, height);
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
        if (!isEnabled() || !contains(x, y)) {
            return false;
        }
        int pos = indexAt(x);
        dragging = true;
        caret = pos;
        selectionAnchor = pos;
        blinkElapsed = 0f;
        if (inputHost != null) {
            inputHost.setSelection(pos, pos);
        }
        markDirty();
        return true;
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!dragging || !isEnabled()) {
            return false;
        }
        int pos = indexAt(x);
        caret = pos;
        blinkElapsed = 0f;
        if (inputHost != null) {
            inputHost.setSelection(selectionAnchor, caret);
        }
        markDirty();
        return true;
    }

    @Override
    void cancelPress() {
        super.cancelPress();
        dragging = false;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (!dragging) {
            return false;
        }
        dragging = false;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        if (!isEnabled()) {
            return false;
        }
        boolean shift = (modifiers & 1) != 0;
        boolean ctrl = (modifiers & 2) != 0;
        boolean alt = (modifiers & 4) != 0;
        if (inputHost != null) {
            if (key == KeyCodes.Z && ctrl && !shift && !alt && inputHost.preeditText().isEmpty()) {
                syncFromHost();
                performUndo();
                return true;
            }
            if (inputHost.nativeFocused()) {
                syncFromHost();
                return false;
            }
            boolean handled = inputHost.keyPressed(key, modifiers);
            syncFromHost();
            return handled;
        }
        if (key == KeyCodes.BACKSPACE) {
            if (hasSelection()) {
                pushUndo();
                deleteSelection();
            } else if (caret > 0) {
                int cp = value.codePointBefore(caret);
                pushUndo();
                value.delete(caret - Character.charCount(cp), caret);
                caret -= Character.charCount(cp);
                selectionAnchor = caret;
            }
            return true;
        }
        if (key == KeyCodes.DELETE) {
            if (hasSelection()) {
                pushUndo();
                deleteSelection();
            } else if (caret < value.length()) {
                int cp = value.codePointAt(caret);
                pushUndo();
                value.delete(caret, caret + Character.charCount(cp));
                selectionAnchor = caret;
            }
            return true;
        }
        if (key == KeyCodes.LEFT) {
            if (!shift && hasSelection()) {
                caret = selectionStart();
                selectionAnchor = caret;
            } else {
                caret = caret > 0 ? caret - Character.charCount(value.codePointBefore(caret)) : 0;
                if (!shift) {
                    selectionAnchor = caret;
                }
            }
            return true;
        }
        if (key == KeyCodes.RIGHT) {
            if (!shift && hasSelection()) {
                caret = selectionEnd();
                selectionAnchor = caret;
            } else {
                caret = caret < value.length() ? caret + Character.charCount(value.codePointAt(caret)) : caret;
                if (!shift) {
                    selectionAnchor = caret;
                }
            }
            return true;
        }
        if (key == KeyCodes.HOME) {
            caret = 0;
            if (!shift) {
                selectionAnchor = caret;
            }
            return true;
        }
        if (key == KeyCodes.END) {
            caret = value.length();
            if (!shift) {
                selectionAnchor = caret;
            }
            return true;
        }
        if (key == KeyCodes.A && ctrl) {
            selectionAnchor = 0;
            caret = value.length();
            return true;
        }
        if (key == KeyCodes.C && ctrl) {
            context.clipboard().set(hasSelection() ? selectedText() : value.toString());
            return true;
        }
        if (key == KeyCodes.V && ctrl) {
            insert(context.clipboard().get());
            return true;
        }
        if (key == KeyCodes.Z && ctrl && !shift && !alt) {
            performUndo();
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(int codepoint) {
        if (!isEnabled() || !valid(codepoint)) {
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
        if (!hasSelection() && value.length() >= maxLength) {
            return false;
        }
        String inserted = new String(Character.toChars(codepoint));
        if (value.length() - (selectionEnd() - selectionStart()) + inserted.length() > maxLength) {
            return false;
        }
        insert(inserted);
        return true;
    }

    private void syncFromHost() {
        String next = inputHost.value();
        int nextCaret = Math.min(inputHost.cursorPosition(), next.length());
        int nextAnchor = Math.min(inputHost.selectionAnchor(), next.length());
        boolean textChanged = !next.contentEquals(value);
        if (!textChanged && caret == nextCaret && selectionAnchor == nextAnchor) {
            return;
        }
        if (textChanged) {
            pushUndo();
        }
        value.setLength(0);
        value.append(next);
        caret = nextCaret;
        selectionAnchor = nextAnchor;
        markDirty();
    }

    private void deleteSelection() {
        int start = selectionStart();
        int end = selectionEnd();
        if (end > start) {
            value.delete(start, end);
            caret = start;
            selectionAnchor = start;
        }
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
        int start = selectionStart();
        int end = selectionEnd();
        int room = maxLength - value.length() + (end - start);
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
        if (end > start) {
            value.delete(start, end);
            caret = start;
        }
        value.insert(caret, insert);
        caret += insert.length();
        selectionAnchor = caret;
    }

    private boolean valid(int codepoint) {
        return switch (validation) {
            case INT -> Character.isDigit(codepoint);
            case FLOAT -> Character.isDigit(codepoint) || codepoint == '.';
            case TEXT, SEARCH -> Character.isValidCodePoint(codepoint) && codepoint >= ' ' && codepoint != 127;
        };
    }

    private void pushUndo() {
        String snapshot = value.toString();
        int snapshotCaret = Math.clamp(Math.max(caret, selectionAnchor), 0, snapshot.length());
        if (!undo.isEmpty() && undo.peek().text().equals(snapshot)) {
            return;
        }
        undo.push(new UndoEntry(snapshot, snapshotCaret));
        if (undo.size() > MAX_UNDO) {
            undo.removeLast();
        }
    }

    private void performUndo() {
        if (undo.isEmpty()) {
            return;
        }
        UndoEntry previous = undo.pop();
        value.setLength(0);
        value.append(previous.text());
        caret = Math.clamp(previous.caret(), 0, value.length());
        selectionAnchor = caret;
        blinkElapsed = 0f;
        if (inputHost != null) {
            inputHost.setValue(previous.text());
            inputHost.setSelection(caret, caret);
        }
        markDirty();
    }

    private record UndoEntry(String text, int caret) {
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        FormAppearance form = context.theme().formAppearance();
        if (form != FormAppearance.ORE) {
            float edge = Border.HAIRLINE.value();
            if (form == FormAppearance.ROUNDED && leadingIcon != null) {
                float r = h * 0.5f;
                int rim = isFocused() ? color(ColorRole.FOCUS_RING)
                        : ColorMath.withAlpha(color(ColorRole.TEXT_PRIMARY), 56);
                int fillArgb = ColorMath.withAlpha(color(ColorRole.SURFACE_SUNKEN), 216);
                ctx.submitSdfRect(bounds(), rim, r, 0f);
                pillInner.set(x + edge, y + edge, w - edge * 2f, h - edge * 2f);
                ctx.submitSdfRect(pillInner, fillArgb, Math.max(0f, r - edge), 0f);
            } else {
                float inset = form == FormAppearance.ROUNDED ? context.theme().radius(Radius.LG) : 0;
                if (form == FormAppearance.ROUNDED) {
                    fillForm(ctx, isFocused() ? ColorRole.FOCUS_RING : ColorRole.SWITCH_TRACK,
                            x, y, w, h, Radius.LG);
                    fillForm(ctx, ColorRole.SURFACE_SUNKEN, x + edge, y + edge,
                            w - edge * 2f, h - edge * 2f, Radius.LG);
                } else {
                    fillForm(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h, Radius.NONE);
                }
                fill(ctx, isFocused() ? ColorRole.FOCUS_RING
                        : form == FormAppearance.ROUNDED ? ColorRole.ACCENT_DEFAULT : ColorRole.SWITCH_TRACK,
                        x + inset, y + h - edge, w - inset * 2, edge);
            }
            if (leadingIcon != null) {
                int iconSize = SizeToken.ICON_MD.value();
                icon(ctx, leadingIcon, x + insetX() + Space.XXS.value(), y + (h - iconSize) * 0.5f,
                        iconSize, isFocused() ? ColorRole.TEXT_PRIMARY : ColorRole.TEXT_MUTED);
            }
            drawFocus(ctx);
            return;
        }
        fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h);
        outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, Border.HAIRLINE.value());
        if (leadingIcon != null) {
            int iconSize = SizeToken.ICON_MD.value();
            icon(ctx, leadingIcon, x + insetX() + Space.XXS.value(), y + (h - iconSize) * 0.5f,
                    iconSize, isFocused() ? ColorRole.TEXT_PRIMARY : ColorRole.TEXT_MUTED);
        }
        drawFocus(ctx);
    }

    private int indexAt(float x) {
        if (value.length() == 0) {
            return 0;
        }
        float insetX = insetX() + leadingInset();
        float target = (x - (bounds().x() + insetX)) + scrollX;
        if (target <= 0f) {
            return 0;
        }
        String current = value.toString();
        int bestIndex = 0;
        float prevWidth = 0f;
        int index = 0;
        while (index < current.length()) {
            int next = index + Character.charCount(current.codePointAt(index));
            float nextWidth = context.textMeasurer()
                    .measure(new LiteralText(current.substring(0, next)), TypeRole.BODY, 0f).width();
            if (target <= (prevWidth + nextWidth) * 0.5f) {
                return bestIndex;
            }
            bestIndex = next;
            prevWidth = nextWidth;
            index = next;
        }
        return current.length();
    }

    private float measurePrefixWidth(String source, int endIndex) {
        if (endIndex <= 0) {
            return 0f;
        }
        if (endIndex >= source.length()) {
            return metrics != null ? metrics.width() : context.textMeasurer()
                    .measure(new LiteralText(source), TypeRole.BODY, 0f).width();
        }
        return context.textMeasurer()
                .measure(new LiteralText(source.substring(0, endIndex)), TypeRole.BODY, 0f).width();
    }

    private void refreshDisplay() {
        int nextGeneration = context.textSource().generation();
        if (placeholder != null && (placeholderMetrics == null || placeholderGeneration != nextGeneration)) {
            placeholderGeneration = nextGeneration;
            placeholderMetrics = context.textMeasurer().measure(placeholder, TypeRole.BODY, 0f);
        }
        String preedit = inputHost == null || !isFocused() ? "" : inputHost.preeditText();
        float width = bounds().width();
        if (generation == nextGeneration && shownCaret == caret && shownAnchor == selectionAnchor
                && Float.compare(shownWidth, width) == 0 && shownValue.contentEquals(value)
                && shownPreedit.equals(preedit)) {
            return;
        }
        generation = nextGeneration;
        shownCaret = caret;
        shownAnchor = selectionAnchor;
        shownWidth = width;
        shownPreedit = preedit;
        String current = value.toString();
        shownValue = current;
        int caretPos = Math.min(caret, current.length());
        String presented = preedit.isEmpty() ? current
                : current.substring(0, caretPos) + preedit + current.substring(caretPos);
        display = new LiteralText(presented);
        metrics = context.textMeasurer().measure(display, TypeRole.BODY, 0f);
        int end = caretPos + preedit.length();
        caretWidth = end == 0 ? 0f : end == presented.length() ? metrics.width() : context.textMeasurer()
                .measure(new LiteralText(presented.substring(0, end)), TypeRole.BODY, 0f).width();
        if (preedit.isEmpty() && selectionStart() < selectionEnd()) {
            int selStart = Math.min(selectionStart(), current.length());
            int selEnd = Math.min(selectionEnd(), current.length());
            selStartX = measurePrefixWidth(current, selStart);
            selEndX = selEnd == current.length() ? metrics.width() : measurePrefixWidth(current, selEnd);
        } else {
            selStartX = 0f;
            selEndX = 0f;
        }
        float viewW = contentWidth();
        float caretReserve = Border.HAIRLINE.value();
        float maxScroll = Math.max(0f, metrics.width() + caretReserve - viewW);
        if (caretWidth - scrollX > viewW - caretReserve) {
            scrollX = caretWidth - (viewW - caretReserve);
        } else if (caretWidth - scrollX < 0f) {
            scrollX = caretWidth;
        }
        scrollX = Math.clamp(scrollX, 0f, maxScroll);
        if (onChange != null && !current.equals(lastNotified)) {
            lastNotified = current;
            onChange.accept(current);
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (metrics == null) {
            return;
        }
        float insetX = insetX();
        float lead = leadingInset();
        float clipW = bounds().width() - insetX * 2f - lead;
        float clipH = bounds().height() - Border.THICK.value();
        if (clipW <= 0f || clipH <= 0f) {
            return;
        }
        contentClip.set(bounds().x() + insetX + lead, bounds().y() + Border.HAIRLINE.value(), clipW, clipH);
        float originX = contentClip.x() - scrollX;
        ColorRole color = isEnabled() ? ColorRole.TEXT_PRIMARY : ColorRole.TEXT_DISABLED;
        ctx.pushClip(contentClip);
        try {
            float caretH = Math.min(Space.MD.value(), clipH);
            float caretY = bounds().y() + (bounds().height() - caretH) * 0.5f;
            if (isFocused() && selEndX > selStartX) {
                float sx = Math.max(contentClip.x(), originX + selStartX);
                float ex = Math.min(contentClip.right(), originX + selEndX);
                if (ex > sx) {
                    fill(ctx, ColorRole.SELECTION, sx, caretY, ex - sx, caretH);
                }
            }
            if (!isFocused() && value.length() == 0 && shownPreedit.isEmpty()
                    && placeholder != null && placeholderMetrics != null) {
                text(ctx, placeholder, contentClip.x(),
                        textCenterY(contentClip.y(), contentClip.height(), placeholderMetrics),
                        TypeRole.BODY, ColorRole.TEXT_MUTED);
            } else {
                text(ctx, display, originX, textCenterY(contentClip.y(), contentClip.height(), metrics),
                        TypeRole.BODY, color);
            }
            if (isFocused()) {
                float period = Motion.CARET_BLINK.millis() / 1000f;
                if ((blinkElapsed % (period * Border.THICK.value())) < period) {
                    float caretX = originX + caretWidth;
                    float maxCaretX = contentClip.right() - Border.HAIRLINE.value();
                    if (caretX >= contentClip.x() - 0.5f && caretX <= maxCaretX + 0.5f) {
                        caretX = Math.clamp(caretX, contentClip.x(), maxCaretX);
                        fill(ctx, ColorRole.CARET, caretX, caretY, Border.HAIRLINE.value(), caretH);
                    }
                }
            }
        } finally {
            ctx.popClip();
        }
    }
}
