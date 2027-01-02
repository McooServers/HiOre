package dev.hiore.consumertest;

import dev.hiore.api.OreCanvas;
import dev.hiore.api.OreScene;
import dev.hiore.api.HiOre;
import dev.hiore.api.SceneSize;
import dev.hiore.components.ComponentContext;
import dev.hiore.components.OreWidget;
import dev.hiore.components.layout.BrowserPage;
import dev.hiore.components.layout.BrowserSpec;
import dev.hiore.components.layout.CollectionPage;
import dev.hiore.components.layout.CollectionSpec;
import dev.hiore.components.layout.DashboardPage;
import dev.hiore.components.layout.DashboardSpec;
import dev.hiore.components.layout.DialogPage;
import dev.hiore.components.layout.DialogSize;
import dev.hiore.components.layout.DialogSpec;
import dev.hiore.components.layout.DocumentPage;
import dev.hiore.components.layout.DocumentSpec;
import dev.hiore.components.layout.HudLayout;
import dev.hiore.components.layout.HudSpec;
import dev.hiore.components.layout.InventoryPage;
import dev.hiore.components.layout.InventorySpec;
import dev.hiore.components.layout.MasterDetailPage;
import dev.hiore.components.layout.MasterDetailSpec;
import dev.hiore.components.layout.ModelEditorPage;
import dev.hiore.components.layout.ModelEditorSpec;
import dev.hiore.components.layout.NavItem;
import dev.hiore.components.layout.NavSpec;
import dev.hiore.components.layout.PageLayout;
import dev.hiore.components.layout.SettingsPage;
import dev.hiore.components.layout.SettingsSpec;
import dev.hiore.components.layout.SidebarPage;
import dev.hiore.components.layout.SidebarPageSpec;
import dev.hiore.components.layout.WizardPage;
import dev.hiore.components.layout.WizardSpec;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.components.scene.SceneModel;

/**
 * Compile-time consumer: it builds scenes through public API only and never renders or mounts
 * (rendering is adapter-only). The builder path proves {@code dev.hiore.components.scene} is
 * reachable without touching platform contracts (P26-1 / P26-8).
 */
public final class ConsumerSmoke {
    private ConsumerSmoke() {
    }

    public static void main(String[] args) {
        OreScene scene = OreCanvas.create(SceneSize.MEDIUM);
        scene.label("consumer");
        scene.button("Go", true, () -> {
        });
        scene.button("Cancel", false, () -> {
        });
        scene.toggle(true);
        scene.slider(0.4f);
        scene.textField("consumer");
        scene.accordion("More", "Body");
        scene.itemSlot(1, true, 30, 100);
        scene.itemGrid(9, 5, 12, 32);

        int widgets = scene.widgetCount();
        if (widgets < 10) {
            throw new IllegalStateException("consumer scene too small: " + widgets);
        }
        System.out.println(HiOre.MOD_ID + ":" + HiOre.VERSION + " widgets=" + widgets);
    }

    public static OreWidget topNavTemplate(ComponentContext context, OreWidget content) {
        return PageLayout.topNav(context,
                NavSpec.of("consumer", java.util.List.of(NavItem.of("Home", () -> {
                }))), content);
    }

    public static SettingsPage settingsTemplate(ComponentContext context) {
        return PageLayout.settings(context, SettingsSpec.of("Settings", java.util.List.of()));
    }

    public static BrowserPage browserTemplate(ComponentContext context) {
        return PageLayout.browser(context, BrowserSpec.of("Browser", java.util.List.of(), java.util.List.of()));
    }

    public static DialogPage dialogTemplate(ComponentContext context) {
        return PageLayout.dialog(context, DialogSpec.of("Dialog", DialogSize.STANDARD, null, java.util.List.of()));
    }

    public static SidebarPage sidebarTemplate(ComponentContext context) {
        return PageLayout.sidebarPage(context, SidebarPageSpec.of("Sidebar", java.util.List.of()));
    }

    public static CollectionPage collectionTemplate(ComponentContext context) {
        return PageLayout.collection(context, CollectionSpec.of("Collection", java.util.List.of()));
    }

    public static MasterDetailPage masterDetailTemplate(ComponentContext context) {
        return PageLayout.masterDetail(context, MasterDetailSpec.of("Master", java.util.List.of()));
    }

    public static WizardPage wizardTemplate(ComponentContext context) {
        return PageLayout.wizard(context, WizardSpec.of("Wizard", java.util.List.of(), () -> {
        }, () -> {
        }));
    }

    public static DashboardPage dashboardTemplate(ComponentContext context) {
        return PageLayout.dashboard(context,
                DashboardSpec.of("Dashboard", java.util.List.of(), java.util.List.of()));
    }

    public static InventoryPage inventoryTemplate(ComponentContext context) {
        return PageLayout.inventory(context,
                InventorySpec.of("Inventory", 9, java.util.List.of(), java.util.List.of()));
    }

    public static ModelEditorPage modelEditorTemplate(ComponentContext context) {
        return PageLayout.modelEditor(context,
                ModelEditorSpec.of("Model", null, java.util.List.of()));
    }

    public static HudLayout hudTemplate(ComponentContext context) {
        return PageLayout.hud(context, HudSpec.of(java.util.List.of())).fillParent();
    }

    public static DocumentPage documentTemplate(ComponentContext context) {
        return PageLayout.document(context, DocumentSpec.of("Document", java.util.List.of()));
    }

    public static SceneModel declarativeScene() {
        return SceneBuilder.create(SceneSize.MEDIUM)
                .label("consumer")
                .button("Go", true, () -> {
                })
                .toggle(true)
                .slider(0.4f)
                .textField("consumer")
                .accordion("More", "Body")
                .itemSlot(1, true, 30, 100)
                .itemGrid(9, 5, 12, 32)
                .build();
    }
}
