package dev.hiore.components.layout;

import dev.hiore.components.LiteralText;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IModelPreviewHandle;
import dev.hiore.components.platform.IText;

import java.util.List;
import java.util.Objects;

/**
 * Declarative specification for {@link ModelEditorPage}.
 */
public record ModelEditorSpec(
        IText title,
        IText subtitle,
        IModelPreviewHandle model,
        List<OreWidget> inspectorItems,
        List<OreWidget> headerActions,
        List<OreWidget> footerActions,
        IText emptyInspectorMessage
) {
    public ModelEditorSpec {
        Objects.requireNonNull(title, "title");
        inspectorItems = inspectorItems == null ? List.of() : List.copyOf(inspectorItems);
        headerActions = headerActions == null ? List.of() : List.copyOf(headerActions);
        footerActions = footerActions == null ? List.of() : List.copyOf(footerActions);
        emptyInspectorMessage = emptyInspectorMessage == null ? new LiteralText("暂无可编辑属性") : emptyInspectorMessage;
    }

    public static ModelEditorSpec of(String title, IModelPreviewHandle model, List<OreWidget> inspectorItems) {
        return new ModelEditorSpec(new LiteralText(title), null, model, inspectorItems, List.of(), List.of(), null);
    }
}
