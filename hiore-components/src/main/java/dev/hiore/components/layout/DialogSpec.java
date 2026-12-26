package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/** Typed configuration for {@link DialogPage}. */
public record DialogSpec(IText title, DialogSize size, OreWidget body, List<OreWidget> actions,
                         IText emptyBodyMessage) {
    public DialogSpec {
        Objects.requireNonNull(title, "title");
        size = size == null ? DialogSize.STANDARD : size;
        actions = actions == null ? List.of() : List.copyOf(actions);
        emptyBodyMessage = emptyBodyMessage == null ? new LiteralText("无详细信息") : emptyBodyMessage;
    }

    public static DialogSpec of(String title, DialogSize size, OreWidget body, List<OreWidget> actions) {
        return new DialogSpec(new LiteralText(title), size, body, actions, null);
    }
}
