package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.Orientation;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreDivider;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreProgressBar;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ProgressStyle;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.TextAlign;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.List;

/**
 * Official WizardPage template (step indicator header + scrollable step body + back/next/finish footer).
 */
public final class WizardPage {
    private final ComponentContext context;
    private final WizardSpec spec;
    private final OreSurface root;
    private final OreLabel stepCaption;
    private final OreProgressBar progressBar;
    private final OreScrollPane scrollPane;
    private final OreLayoutGroup stepContainer;
    private final OreButton backButton;
    private final OreButton nextButton;
    private int stepIndex = -1;

    private WizardPage(ComponentContext context, WizardSpec spec, OreSurface root,
                       OreLabel stepCaption, OreProgressBar progressBar,
                       OreScrollPane scrollPane, OreLayoutGroup stepContainer,
                       OreButton backButton, OreButton nextButton) {
        this.context = context;
        this.spec = spec;
        this.root = root;
        this.stepCaption = stepCaption;
        this.progressBar = progressBar;
        this.scrollPane = scrollPane;
        this.stepContainer = stepContainer;
        this.backButton = backButton;
        this.nextButton = nextButton;
    }

    public static WizardPage create(ComponentContext context, WizardSpec spec) {
        int padMd = Space.MD.value();
        int padSm = Space.SM.value();
        int padXs = Space.XS.value();

        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .padding(new Insets(0f, 0f, 0f, 0f));

        // Header bar with step progress
        OreSurface header = new OreSurface(context, SurfaceVariant.TOOLBAR);
        header.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XXS.value()).flexGrow(0f)
                .padding(new Insets(padXs, padMd, padXs, padMd));
        OreLayoutGroup titleRow = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
        titleRow.style().alignItems(LayoutStyle.Align.CENTER);
        OreLabel title = new OreLabel(context, spec.title(), TypeRole.TITLE, LabelOverflow.ELLIPSIS,
                SizeToken.MODAL_W_MD.value());
        title.style().flexGrow(1f);
        OreLabel stepCaption = new OreLabel(context, new LiteralText(""), TypeRole.CAPTION,
                LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_MD.value());
        titleRow.addChild(title);
        titleRow.addChild(stepCaption);
        header.addChild(titleRow);

        OreProgressBar progressBar = new OreProgressBar(context, ProgressStyle.SEGMENTED);
        progressBar.style().height(Space.SM.value()).flexGrow(0f);
        header.addChild(progressBar);
        root.addChild(header);

        // Scrollable step body
        OreLayoutGroup stepContainer = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.SM);
        stepContainer.style().padding(new Insets(padMd, padMd, padMd, padMd));
        OreScrollPane scroll = new OreScrollPane(context, stepContainer, ScrollBarPolicy.AUTO);
        scroll.style().height(0f).flexGrow(1f);
        root.addChild(scroll);

        // Footer bar
        OreSurface footer = new OreSurface(context, SurfaceVariant.TOOLBAR);
        footer.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                .padding(new Insets(padXs, padMd, padXs, padMd))
                .alignItems(LayoutStyle.Align.CENTER);
        OreButton cancelBtn = new OreButton(context, ButtonVariant.GHOST, ControlSize.MD,
                spec.cancelLabel(), spec.onCancel());
        cancelBtn.style().width(SizeToken.MODAL_OK_W.value()).flexGrow(0f);
        OreLayoutGroup spacer = new OreLayoutGroup(context, LayoutStyle.Direction.ROW);
        spacer.style().flexGrow(1f);

        WizardPage[] holder = new WizardPage[1];
        OreButton backBtn = new OreButton(context, ButtonVariant.SECONDARY, ControlSize.MD,
                spec.backLabel(), () -> holder[0].back());
        backBtn.style().width(SizeToken.TAB_WIDTH_SM.value()).flexGrow(0f);
        OreButton nextBtn = new OreButton(context, ButtonVariant.PRIMARY, ControlSize.MD,
                spec.nextLabel(), () -> holder[0].next());
        nextBtn.style().width(SizeToken.TAB_WIDTH_SM.value()).flexGrow(0f);

        footer.addChild(cancelBtn);
        footer.addChild(spacer);
        footer.addChild(backBtn);
        footer.addChild(nextBtn);
        root.addChild(footer);

        WizardPage page = new WizardPage(
                context, spec, root, stepCaption, progressBar, scroll, stepContainer, backBtn, nextBtn);
        holder[0] = page;
        if (spec.steps().isEmpty()) {
            page.showEmpty();
        } else {
            page.goTo(0);
        }
        return page;
    }

    public void goTo(int index) {
        if (spec.steps().isEmpty()) {
            stepIndex = -1;
            showEmpty();
            return;
        }
        int clamped = Math.clamp(index, 0, spec.steps().size() - 1);
        if (clamped == stepIndex) {
            return;
        }
        stepIndex = clamped;
        WizardStep step = spec.steps().get(clamped);
        int count = spec.steps().size();
        stepCaption.setText(new LiteralText((clamped + 1) + " / " + count + " · " + step.title().key()));
        progressBar.setValue((float) (clamped + 1) / (float) count);
        backButton.setEnabled(clamped > 0);
        nextButton.setEnabled(true);
        nextButton.setText(clamped == count - 1 ? spec.finishLabel() : spec.nextLabel());

        clearChildren(stepContainer);
        OreSurface card = new OreSurface(context, SurfaceVariant.CARD);
        card.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.SM.value())
                .padding(new Insets(Space.MD.value(), Space.MD.value(), Space.MD.value(), Space.MD.value()));
        card.addChild(new OreLabel(context, step.title(), TypeRole.HEADING, LabelOverflow.ELLIPSIS,
                SizeToken.MODAL_W_MD.value()));
        if (step.description() != null) {
            card.addChild(new OreLabel(context, step.description(), TypeRole.CAPTION, LabelOverflow.WRAP,
                    SizeToken.SCENE_WIDE.value()));
        }
        card.addChild(new OreDivider(context, Orientation.HORIZONTAL));
        OreWidget body = step.content().get();
        if (body != null) {
            card.addChild(body);
        }
        stepContainer.addChild(card);
        scrollPane.scrollTo(0f);
        root.markDirty();
    }

    public void next() {
        if (spec.steps().isEmpty()) {
            return;
        }
        if (stepIndex >= spec.steps().size() - 1) {
            spec.onFinish().run();
        } else {
            goTo(stepIndex + 1);
        }
    }

    public void back() {
        if (stepIndex > 0) {
            goTo(stepIndex - 1);
        }
    }

    private void showEmpty() {
        stepCaption.setText(new LiteralText("0 / 0"));
        progressBar.setValue(0f);
        backButton.setEnabled(false);
        nextButton.setEnabled(false);
        clearChildren(stepContainer);
        OreSurface emptyCard = new OreSurface(context, SurfaceVariant.CARD);
        emptyCard.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XS.value())
                .padding(new Insets(Space.LG.value(), Space.LG.value(), Space.LG.value(), Space.LG.value()))
                .alignItems(LayoutStyle.Align.CENTER);
        emptyCard.addChild(new OreLabel(context, spec.emptyMessage(), TypeRole.BODY, LabelOverflow.WRAP,
                SizeToken.MODAL_W_MD.value(), 3, TextAlign.CENTER));
        stepContainer.addChild(emptyCard);
    }

    private static void clearChildren(OreWidget parent) {
        List<OreWidget> copy = List.copyOf(parent.children());
        for (OreWidget child : copy) {
            parent.removeChild(child);
        }
    }

    public int stepIndex() {
        return stepIndex;
    }

    public int stepCount() {
        return spec.steps().size();
    }

    public OreWidget root() {
        return root;
    }

    public OreScrollPane scrollPane() {
        return scrollPane;
    }
}
