package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.ModelPreviewMode;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreModelPreview;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.TextAlign;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/**
 * Official ModelEditorPage template (3D PIP preview + camera controls + scrollable inspector panel).
 */
public final class ModelEditorPage {
    private static final float ZOOM_STEP = 0.2f;

    private final OreSurface root;
    private final OreModelPreview preview;
    private final OreScrollPane inspectorScrollPane;

    private ModelEditorPage(OreSurface root, OreModelPreview preview, OreScrollPane inspectorScrollPane) {
        this.root = root;
        this.preview = preview;
        this.inspectorScrollPane = inspectorScrollPane;
    }

    public static ModelEditorPage create(ComponentContext context, ModelEditorSpec spec) {
        int padMd = Space.MD.value();
        int padSm = Space.SM.value();
        int padXs = Space.XS.value();

        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .padding(new Insets(0f, 0f, 0f, 0f));

        // Create preview upfront so header/bar buttons wire directly
        OreModelPreview preview = new OreModelPreview(context);
        preview.setMode(ModelPreviewMode.FREE_ORBIT);
        preview.setModel(spec.model());
        preview.setPlaceholderText(new LiteralText("模型预览占位"));
        preview.style().width(Float.NaN).height(0f).flexGrow(1f);

        // Header bar with quick mode toggles
        OreSurface header = new OreSurface(context, SurfaceVariant.TOOLBAR);
        header.style().direction(LayoutStyle.Direction.ROW).gap(padXs).flexGrow(0f)
                .padding(new Insets(padXs, padMd, padXs, padMd))
                .alignItems(LayoutStyle.Align.CENTER);
        OreLayoutGroup titleCol = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.XXS);
        titleCol.style().flexGrow(1f);
        titleCol.addChild(new OreLabel(context, spec.title(), TypeRole.TITLE, LabelOverflow.ELLIPSIS,
                SizeToken.MODAL_W_MD.value()));
        if (spec.subtitle() != null) {
            titleCol.addChild(new OreLabel(context, spec.subtitle(), TypeRole.CAPTION, LabelOverflow.ELLIPSIS,
                    SizeToken.MODAL_W_MD.value()));
        }
        header.addChild(titleCol);
        OreButton freeBtn = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.SM,
                new LiteralText("自由"), () -> preview.setMode(ModelPreviewMode.FREE_ORBIT));
        freeBtn.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        OreButton autoBtn = new OreButton(context, ButtonVariant.GHOST, ControlSize.SM,
                new LiteralText("旋转"), () -> preview.setMode(ModelPreviewMode.AUTO_ORBIT));
        autoBtn.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        OreButton fixedBtn = new OreButton(context, ButtonVariant.GHOST, ControlSize.SM,
                new LiteralText("锁定"), () -> preview.setMode(ModelPreviewMode.FIXED));
        fixedBtn.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        header.addChild(freeBtn);
        header.addChild(autoBtn);
        header.addChild(fixedBtn);
        for (OreWidget action : spec.headerActions()) {
            if (Float.isNaN(action.style().width())) {
                action.style().width(SizeToken.MODAL_OK_W.value());
            }
            action.style().flexGrow(0f);
            header.addChild(action);
        }
        root.addChild(header);

        // Split body: preview card | inspector card
        OreLayoutGroup body = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
        body.style().padding(new Insets(padSm, padMd, padSm, padMd)).flexGrow(1f).height(0f);

        OreSurface stageCard = new OreSurface(context, SurfaceVariant.CARD);
        stageCard.style().direction(LayoutStyle.Direction.COLUMN).gap(padXs)
                .width(0f).flexGrow(1f).padding(new Insets(padSm, padSm, padSm, padSm));
        stageCard.addChild(preview);

        OreLayoutGroup controls = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.XS);
        controls.style().alignItems(LayoutStyle.Align.CENTER).flexGrow(0f);
        OreButton zoomOut = new OreButton(context, ButtonVariant.GHOST, ControlSize.SM,
                new LiteralText("缩小"), () -> preview.setZoom(preview.zoom() - ZOOM_STEP));
        zoomOut.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        OreButton zoomIn = new OreButton(context, ButtonVariant.GHOST, ControlSize.SM,
                new LiteralText("放大"), () -> preview.setZoom(preview.zoom() + ZOOM_STEP));
        zoomIn.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        OreButton resetView = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.SM,
                new LiteralText("复位"), () -> {
                    preview.setView(0f, 15f);
                    preview.setZoom(1f);
                });
        resetView.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        OreButton orthoBtn = new OreButton(context, ButtonVariant.GHOST, ControlSize.SM,
                new LiteralText("正交"), () -> preview.setOrthographic(!preview.isOrthographic()));
        orthoBtn.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        controls.addChild(zoomOut);
        controls.addChild(zoomIn);
        controls.addChild(resetView);
        controls.addChild(orthoBtn);
        stageCard.addChild(controls);
        body.addChild(stageCard);

        OreSurface inspectorCard = new OreSurface(context, SurfaceVariant.CARD);
        inspectorCard.style().direction(LayoutStyle.Direction.COLUMN).gap(padXs)
                .width(SizeToken.MODAL_W_SM.value()).flexGrow(0f).flexShrink(0f)
                .padding(new Insets(padSm, padSm, padSm, padSm));
        inspectorCard.addChild(new OreLabel(context, new LiteralText("属性检查器"), TypeRole.HEADING,
                LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_SM.value() - padSm * 2));
        OreLayoutGroup inspectorList = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        if (spec.inspectorItems().isEmpty()) {
            inspectorList.addChild(new OreLabel(context, spec.emptyInspectorMessage(), TypeRole.CAPTION,
                    LabelOverflow.WRAP, SizeToken.MODAL_W_SM.value() - padSm * 2, 3, TextAlign.CENTER));
        } else {
            for (OreWidget item : spec.inspectorItems()) {
                inspectorList.addChild(item);
            }
        }
        OreScrollPane inspectorScroll = new OreScrollPane(context, inspectorList, ScrollBarPolicy.AUTO);
        inspectorScroll.style().height(0f).flexGrow(1f);
        inspectorCard.addChild(inspectorScroll);
        body.addChild(inspectorCard);
        root.addChild(body);

        if (!spec.footerActions().isEmpty()) {
            OreSurface footer = new OreSurface(context, SurfaceVariant.TOOLBAR);
            footer.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                    .padding(new Insets(padXs, padMd, padXs, padMd))
                    .alignItems(LayoutStyle.Align.CENTER);
            OreLayoutGroup spacer = new OreLayoutGroup(context, LayoutStyle.Direction.ROW);
            spacer.style().flexGrow(1f);
            footer.addChild(spacer);
            for (OreWidget action : spec.footerActions()) {
                if (Float.isNaN(action.style().width())) {
                    action.style().width(SizeToken.TAB_WIDTH_SM.value());
                }
                action.style().flexGrow(0f);
                footer.addChild(action);
            }
            root.addChild(footer);
        }
        return new ModelEditorPage(root, preview, inspectorScroll);
    }

    public OreModelPreview preview() {
        return preview;
    }

    public OreWidget root() {
        return root;
    }

    public OreScrollPane inspectorScrollPane() {
        return inspectorScrollPane;
    }
}
