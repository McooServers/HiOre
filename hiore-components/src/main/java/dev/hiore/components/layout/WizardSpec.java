package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link WizardPage}.
 */
public record WizardSpec(
        IText title,
        List<WizardStep> steps,
        IText backLabel,
        IText nextLabel,
        IText finishLabel,
        IText cancelLabel,
        Runnable onFinish,
        Runnable onCancel,
        IText emptyMessage
) {
    public WizardSpec {
        Objects.requireNonNull(title, "title");
        steps = steps == null ? List.of() : List.copyOf(steps);
        backLabel = backLabel == null ? new LiteralText("上一步") : backLabel;
        nextLabel = nextLabel == null ? new LiteralText("下一步") : nextLabel;
        finishLabel = finishLabel == null ? new LiteralText("完成") : finishLabel;
        cancelLabel = cancelLabel == null ? new LiteralText("取消") : cancelLabel;
        onFinish = onFinish == null ? () -> { } : onFinish;
        onCancel = onCancel == null ? () -> { } : onCancel;
        emptyMessage = emptyMessage == null ? new LiteralText("暂无向导步骤") : emptyMessage;
    }

    public static WizardSpec of(String title, List<WizardStep> steps, Runnable onFinish, Runnable onCancel) {
        return new WizardSpec(new LiteralText(title), steps, null, null, null, null, onFinish, onCancel, null);
    }
}
