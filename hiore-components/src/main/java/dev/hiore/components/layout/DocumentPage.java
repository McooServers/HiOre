package dev.hiore.components.layout;

import dev.hiore.components.ComponentContext;
import dev.hiore.components.ControlSize;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.Orientation;
import dev.hiore.components.OreButton;
import dev.hiore.components.OreDivider;
import dev.hiore.components.OreLabel;
import dev.hiore.components.OreScrollPane;
import dev.hiore.components.OreSurface;
import dev.hiore.components.OreWidget;
import dev.hiore.components.ScrollBarPolicy;
import dev.hiore.components.SurfaceVariant;
import dev.hiore.components.TextAlign;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.List;

/**
 * Official DocumentPage template (table-of-contents sidebar + scrollable wrapped article pane).
 */
public final class DocumentPage {
    private static final int MAX_PARAGRAPH_LINES = 16;

    private final OreSurface root;
    private final OreScrollPane articleScrollPane;
    private final List<OreWidget> sectionAnchors;
    private final List<OreButton> tocButtons;
    private int activeIndex = -1;

    private DocumentPage(OreSurface root, OreScrollPane articleScrollPane,
                         List<OreWidget> sectionAnchors, List<OreButton> tocButtons) {
        this.root = root;
        this.articleScrollPane = articleScrollPane;
        this.sectionAnchors = sectionAnchors;
        this.tocButtons = tocButtons;
    }

    public static DocumentPage create(ComponentContext context, DocumentSpec spec) {
        int padMd = Space.MD.value();
        int padSm = Space.SM.value();
        int padXs = Space.XS.value();
        int tocW = SizeToken.TAB_STRIP_WIDTH.value();

        OreSurface root = new OreSurface(context, SurfaceVariant.PANEL);
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .padding(new Insets(0f, 0f, 0f, 0f));

        // Header bar
        OreSurface header = new OreSurface(context, SurfaceVariant.TOOLBAR);
        header.style().direction(LayoutStyle.Direction.ROW).gap(padSm).flexGrow(0f)
                .padding(new Insets(padXs, padMd, padXs, padMd))
                .alignItems(LayoutStyle.Align.CENTER);
        OreLayoutGroup titleCol = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.XXS);
        titleCol.style().flexGrow(1f);
        titleCol.addChild(new OreLabel(context, spec.title(), TypeRole.TITLE, LabelOverflow.ELLIPSIS,
                SizeToken.SCENE_WIDE.value()));
        if (spec.subtitle() != null) {
            titleCol.addChild(new OreLabel(context, spec.subtitle(), TypeRole.CAPTION, LabelOverflow.ELLIPSIS,
                    SizeToken.SCENE_WIDE.value()));
        }
        header.addChild(titleCol);
        for (OreWidget action : spec.headerActions()) {
            if (Float.isNaN(action.style().width())) {
                action.style().width(SizeToken.MODAL_OK_W.value());
            }
            action.style().flexGrow(0f);
            header.addChild(action);
        }
        root.addChild(header);

        // Split body: TOC | article ScrollPane
        OreLayoutGroup body = new OreLayoutGroup(context, LayoutStyle.Direction.ROW).gap(Space.SM);
        body.style().padding(new Insets(padSm, padMd, padSm, padMd)).flexGrow(1f).height(0f);

        OreSurface tocCard = new OreSurface(context, SurfaceVariant.CARD);
        tocCard.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.XXS.value())
                .width(tocW).flexGrow(0f).flexShrink(0f)
                .padding(new Insets(padSm, padXs, padSm, padXs));
        tocCard.addChild(new OreLabel(context, new LiteralText("目录"), TypeRole.HEADING, LabelOverflow.ELLIPSIS,
                tocW - padXs * 2));
        OreLayoutGroup tocList = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.XXS);
        OreScrollPane tocScroll = new OreScrollPane(context, tocList, ScrollBarPolicy.AUTO);
        tocScroll.style().height(0f).flexGrow(1f);
        tocCard.addChild(tocScroll);
        body.addChild(tocCard);

        OreSurface articleCard = new OreSurface(context, SurfaceVariant.CARD);
        articleCard.style().direction(LayoutStyle.Direction.COLUMN).gap(0f)
                .width(0f).flexGrow(1f).padding(new Insets(padXs, padXs, padXs, padXs));
        OreLayoutGroup articleContent = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.MD);
        articleContent.style().padding(new Insets(padSm, padMd, padSm, padMd));
        OreScrollPane articleScroll = new OreScrollPane(context, articleContent, ScrollBarPolicy.AUTO);
        articleScroll.style().height(0f).flexGrow(1f);
        articleCard.addChild(articleScroll);
        body.addChild(articleCard);
        root.addChild(body);

        List<OreWidget> sectionAnchors = new ArrayList<>(spec.sections().size());
        List<OreButton> tocButtons = new ArrayList<>(spec.sections().size());
        DocumentPage page = new DocumentPage(root, articleScroll, sectionAnchors, tocButtons);
        int innerBtnWidth = Math.max(SizeToken.MODAL_OK_W.value(), tocW - padXs * 4);
        if (spec.sections().isEmpty()) {
            articleContent.addChild(new OreLabel(context, spec.emptyMessage(), TypeRole.BODY, LabelOverflow.WRAP,
                    SizeToken.MODAL_W_MD.value(), 3, TextAlign.CENTER));
        } else {
            for (int i = 0; i < spec.sections().size(); i++) {
                final int index = i;
                DocSection section = spec.sections().get(i);
                OreButton tocBtn = new OreButton(context, i == 0 ? ButtonVariant.PRIMARY : ButtonVariant.GHOST,
                        ControlSize.SM, section.heading(), () -> page.scrollToSection(index));
                tocBtn.style().width(innerBtnWidth).flexGrow(0f);
                tocButtons.add(tocBtn);
                tocList.addChild(tocBtn);

                OreLayoutGroup sectionBlock = new OreLayoutGroup(context, LayoutStyle.Direction.COLUMN).gap(Space.XS);
                if (i > 0) {
                    sectionBlock.addChild(new OreDivider(context, Orientation.HORIZONTAL));
                }
                sectionBlock.addChild(new OreLabel(context, section.heading(), TypeRole.HEADING,
                        LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_MD.value()));
                for (IText paragraph : section.paragraphs()) {
                    sectionBlock.addChild(new OreLabel(context, paragraph, TypeRole.BODY, LabelOverflow.WRAP,
                            SizeToken.MODAL_W_MD.value(), MAX_PARAGRAPH_LINES, TextAlign.START));
                }
                if (section.extra() != null) {
                    sectionBlock.addChild(section.extra());
                }
                sectionAnchors.add(sectionBlock);
                articleContent.addChild(sectionBlock);
            }
            page.activeIndex = 0;
        }
        return page;
    }

    public void scrollToSection(int index) {
        if (sectionAnchors.isEmpty()) {
            return;
        }
        int clamped = Math.clamp(index, 0, sectionAnchors.size() - 1);
        if (clamped != activeIndex) {
            activeIndex = clamped;
            for (int i = 0; i < tocButtons.size(); i++) {
                tocButtons.get(i).setVariant(i == clamped ? ButtonVariant.PRIMARY : ButtonVariant.GHOST);
            }
        }
        OreWidget target = sectionAnchors.get(clamped);
        float offset = target.bounds().y() - articleScrollPane.content().bounds().y();
        articleScrollPane.scrollTo(Math.max(0f, offset));
    }

    public OreWidget root() {
        return root;
    }

    public OreScrollPane articleScrollPane() {
        return articleScrollPane;
    }
}
