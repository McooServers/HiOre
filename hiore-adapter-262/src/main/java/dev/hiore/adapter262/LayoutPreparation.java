package dev.hiore.adapter262;

import dev.hiore.api.FitPolicy;
import dev.hiore.api.SceneSize;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.LabelOverflow;
import dev.hiore.components.LiteralText;
import dev.hiore.components.OreLabel;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.components.scene.SceneInstance;
import dev.hiore.components.scene.SceneModel;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutEngine;
import dev.hiore.layout.LayoutNode;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.concurrent.CompletableFuture;

/** A private, short-lived sample. Never takes a consumer model, a screen or a render target. */
final class LayoutPreparation {
    private final SceneModel model;
    private final ComponentContext context;
    private final SceneInstance instance;

    /** Only a private Taffy tree runs on the worker. No game objects or shared layout nodes. */
    static void engine() {
        LayoutNode root = new LayoutNode();
        root.style().direction(LayoutStyle.Direction.COLUMN).gap(Space.SM.value());
        LayoutNode row = new LayoutNode();
        row.style().direction(LayoutStyle.Direction.ROW).gap(Space.XS.value());
        LayoutNode item = new LayoutNode();
        item.style().height(SizeToken.CONTROL_HEIGHT_MD.value()).flexGrow(1);
        row.addChild(item);
        root.addChild(row);
        LayoutEngine engine = new LayoutEngine();
        engine.setRoot(root);
        int width = SizeToken.MODAL_W_MD.value();
        engine.compute(new Rect2f(0, 0, width, engine.measureHeight(width)));
    }

    static CompletableFuture<LayoutPreparation> controls() {
        // Create platform services on the client. Only the sample owns this context.
        var context = HiOreHost.createContext(OreTokens.DARK, new Fabric26GameObjectRenderer());
        return CompletableFuture.supplyAsync(() -> new LayoutPreparation(context));
    }

    private LayoutPreparation(ComponentContext context) {
        this.context = context;
        // These constructors only configure styles. Button text is measured later by syncFrames.
        model = SceneBuilder.create(SceneSize.MEDIUM).fitPolicy(FitPolicy.CONTAIN)
                .row(SceneBuilder.column().toggle(false).slider(0))
                .button("", true, null).build();
        instance = model.instantiate(context);
        instance.tree().clearFocus();
    }

    void layout() {
        // Label construction and frame sync consult the platform's font providers on the client.
        instance.root().addChild(new OreLabel(context, new LiteralText(""), TypeRole.BODY,
                LabelOverflow.ELLIPSIS, SizeToken.MODAL_W_MD.value()));
        SceneTickDriver driver = HiOreHost.createDriver(model, instance, context);
        driver.layout(OreGuiScale.width(), OreGuiScale.height(), model.width(), model.height());
        driver.refresh(context.theme(), false);
        var failures = instance.tree().failures();
        if (!failures.isEmpty()) throw new IllegalStateException("Sample layout failed", failures.getFirst().cause());
    }
}
