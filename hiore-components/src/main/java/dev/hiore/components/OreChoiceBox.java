package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.Border;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.SoundRole;
import dev.hiore.theme.Space;

import java.util.function.Consumer;

public final class OreChoiceBox extends OreInteractive {
    private final ChoiceMode mode;
    private boolean selected;
    private Consumer<Boolean> onChanged;

    public OreChoiceBox(ComponentContext context, ChoiceMode mode) {
        super(context);
        this.mode = mode;
        style().width(SizeToken.CHOICE_BOX.value()).height(SizeToken.CHOICE_BOX.value());
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    /** Registers a callback fired with the new state after the user changes the control. */
    public void setOnChanged(Consumer<Boolean> onChanged) {
        this.onChanged = onChanged;
    }

    @Override
    protected void activate() {
        boolean previous = selected;
        if (mode == ChoiceMode.RADIO_SINGLE) {
            selected = true;
        } else {
            selected = !selected;
        }
        if (selected != previous && onChanged != null) {
            onChanged.accept(selected);
        }
        context.sound().play(selected ? SoundRole.TOGGLE_ON : SoundRole.TOGGLE_OFF, Border.HAIRLINE.value(), Border.HAIRLINE.value());
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        FormAppearance form = context.theme().formAppearance();
        if (form != FormAppearance.ORE) {
            float size = SizeToken.CHOICE_INNER.value();
            float x = bounds().x() + (bounds().width() - size) * 0.5f;
            float y = bounds().y() + (bounds().height() - size) * 0.5f;
            Radius radius = mode == ChoiceMode.RADIO_SINGLE ? Radius.PILL
                    : form == FormAppearance.ROUNDED ? Radius.SM : Radius.NONE;
            ColorRole role = !isEnabled() ? ColorRole.SURFACE_RAISED_DISABLED
                    : selected ? ColorRole.ACCENT_DEFAULT : ColorRole.SWITCH_TRACK;
            fillForm(ctx, role, x, y, size, size, radius);
            if (selected) {
                float inset = Border.THICK.value() + Border.HAIRLINE.value();
                float mark = size - inset * 2;
                fillForm(ctx, ColorRole.TEXT_ON_ACCENT, x + inset, y + inset, mark, mark, radius);
            }
        } else if (mode == ChoiceMode.RADIO_SINGLE) {
            renderRadio(ctx);
        } else {
            renderCheckbox(ctx);
        }
        if (state() == ControlState.FOCUSED) {
            drawFocus(ctx);
        }
    }

    private void renderCheckbox(IRenderContext ctx) {
        float x = bounds().x() + Border.THICK.value();
        float y = bounds().y() + Border.THICK.value();
        ColorRole background = selected ? ColorRole.ACCENT_DEFAULT : ColorRole.CHECKBOX_TRACK;
        ColorRole highlight = selected ? ColorRole.ACCENT_HIGHLIGHT : ColorRole.CHECKBOX_TRACK_HIGHLIGHT;
        float size = SizeToken.CHOICE_INNER.value();
        float span = size - Border.THICK.value();
        fill(ctx, background, x, y, size, size);
        outline(ctx, ColorRole.BORDER_OUTER, x, y, size, size, Border.HAIRLINE.value());
        fill(ctx, highlight, x + Border.HAIRLINE.value(), y + Border.HAIRLINE.value(), span, Border.HAIRLINE.value());
        fill(ctx, highlight, x + Border.HAIRLINE.value(), y + Border.HAIRLINE.value(), Border.HAIRLINE.value(), span);
        fill(ctx, highlight, x + span, y + Border.HAIRLINE.value(), Border.HAIRLINE.value(), span);
        fill(ctx, highlight, x + Border.HAIRLINE.value(), y + span, span, Border.HAIRLINE.value());
        if (selected) {
            fill(ctx, ColorRole.TEXT_ON_ACCENT, x + (Border.THICK.value() + Border.HAIRLINE.value()), y + (Border.THICK.value() + Border.HAIRLINE.value()), (Space.XS.value() + Space.XXS.value()), Space.XS.value() + Space.XXS.value());
        }
    }

    private void renderRadio(IRenderContext ctx) {
        float x = bounds().x() + Border.THICK.value();
        float y = bounds().y() + Border.THICK.value();
        ColorRole background = selected ? ColorRole.ACCENT_DEFAULT : ColorRole.CHECKBOX_TRACK;
        ColorRole highlight = selected ? ColorRole.ACCENT_HIGHLIGHT : ColorRole.CHECKBOX_TRACK_HIGHLIGHT;
        int size = SizeToken.CHOICE_INNER.value();
        int thin = size - Border.THICK.value();
        int core = thin - Border.THICK.value();
        diamond(ctx, ColorRole.BORDER_OUTER, x, y, size);
        diamond(ctx, highlight, x + Border.HAIRLINE.value(), y + Border.HAIRLINE.value(), thin);
        diamond(ctx, background, x + Border.THICK.value(), y + Border.THICK.value(), core);
        if (selected) {
            diamond(ctx, ColorRole.TEXT_ON_ACCENT, x + Space.XS.value(), y + Space.XS.value(), Space.XS.value());
        }
    }

    private void diamond(IRenderContext ctx, ColorRole role, float x, float y, int size) {
        for (int row = 0; row < size; row++) {
            int inset = Math.min(row, size - 1 - row);
            int start = (size - 1) / 2 - inset;
            fill(ctx, role, x + start, y + row, size - start * 2, Border.HAIRLINE.value());
        }
    }
}