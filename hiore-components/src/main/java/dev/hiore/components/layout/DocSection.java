package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/**
 * Section entry inside a {@link DocumentPage}.
 */
public record DocSection(String id, IText heading, List<IText> paragraphs, OreWidget extra) {
    public DocSection {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(heading, "heading");
        paragraphs = paragraphs == null ? List.of() : List.copyOf(paragraphs);
    }

    public static DocSection of(String id, String heading, List<String> paragraphs) {
        List<IText> texts = paragraphs == null ? List.of()
                : paragraphs.stream().map(s -> (IText) new LiteralText(s)).toList();
        return new DocSection(id, new LiteralText(heading), texts, null);
    }
}
