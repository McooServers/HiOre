package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Single step in a {@link WizardPage}.
 */
public record WizardStep(IText title, IText description, Supplier<OreWidget> content) {
    public WizardStep {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(content, "content");
    }

    public static WizardStep of(String title, String description, Supplier<OreWidget> content) {
        return new WizardStep(new LiteralText(title),
                description == null ? null : new LiteralText(description), content);
    }
}
