package dev.hiore.theme;

import dev.hiore.theme.PanelMaterial.Linear;
import dev.hiore.theme.PanelMaterial.Radial;
import dev.hiore.theme.PanelMaterial.Solid;
import dev.hiore.theme.PanelMaterial.Stop;
import dev.hiore.theme.PanelShadow.Offset;

import java.util.List;

public final class OreTokens {
    /** Optional dark edge and drop shadow for light text over a moving scene. */
    public static final TextEffects HUD_TEXT = new TextEffects(0xC007121E, 1.25f, 0x7807121E, 0, 1.5f);
    public static final OreTheme DARK = buildDark();

    public static final OreTheme MODERN = DARK.derive()
            .formAppearance(FormAppearance.FLAT)
            .buttonAppearance(ButtonAppearance.FLAT)
            .toggleAppearance(ToggleAppearance.FLAT)
            .override(ColorRole.SURFACE_BASE, 0xFF151D29)
            .override(ColorRole.SURFACE_CARD, 0xFF202C3C)
            .override(ColorRole.SURFACE_SUNKEN, 0xFF0C131F)
            .override(ColorRole.SURFACE_RAISED_DEFAULT, 0xFF304158)
            .override(ColorRole.SURFACE_RAISED_HOVER, 0xFF394D68)
            .override(ColorRole.SURFACE_RAISED_PRESSED, 0xFF263549)
            .override(ColorRole.ACCENT_DEFAULT, 0xFF1461BE)
            .override(ColorRole.ACCENT_HOVER, 0xFF1B71D0)
            .override(ColorRole.ACCENT_PRESSED, 0xFF114B96)
            .override(ColorRole.ACCENT_HIGHLIGHT, 0xFF3B8CEB)
            .override(ColorRole.BORDER_OUTER, 0xFF0A1019)
            .override(ColorRole.FOCUS_RING, 0xFF83D5FF)
            .override(ColorRole.SLIDER_TRACK, 0xFF536880)
            .override(ColorRole.SWITCH_TRACK, 0xFF536880)
            .override(ColorRole.SELECTION, 0x661461BE)
            .build();
    public static final OreTheme SOFT = DARK.derive()
            .formAppearance(FormAppearance.ROUNDED)
            .buttonAppearance(ButtonAppearance.ROUNDED)
            .toggleAppearance(ToggleAppearance.ROUNDED)
            .override(ColorRole.SURFACE_BASE, 0xFF211E32)
            .override(ColorRole.SURFACE_CARD, 0xFF312C46)
            .override(ColorRole.SURFACE_SUNKEN, 0xFF131020)
            .override(ColorRole.SURFACE_RAISED_DEFAULT, 0xFF463E61)
            .override(ColorRole.SURFACE_RAISED_HOVER, 0xFF534973)
            .override(ColorRole.SURFACE_RAISED_PRESSED, 0xFF3A3452)
            .override(ColorRole.ACCENT_DEFAULT, 0xFF7051B5)
            .override(ColorRole.ACCENT_HOVER, 0xFF8260C7)
            .override(ColorRole.ACCENT_PRESSED, 0xFF593C99)
            .override(ColorRole.ACCENT_HIGHLIGHT, 0xFF9B7BE0)
            .override(ColorRole.BORDER_OUTER, 0xFF141122)
            .override(ColorRole.FOCUS_RING, 0xFFF1C3FF)
            .override(ColorRole.SLIDER_TRACK, 0xFF665D81)
            .override(ColorRole.SWITCH_TRACK, 0xFF665D81)
            .override(ColorRole.SELECTION, 0x667051B5)
            .build();

    private OreTokens() {
    }

    private static OreTheme buildDark() {
        OreTheme.Builder builder = OreTheme.builder();
        builder.override(ColorRole.BACKDROP, 0x80000000);
        builder.override(ColorRole.SURFACE_BASE, 0xFF313233);
        builder.override(ColorRole.SURFACE_CARD, 0xFF3C3D3E);
        builder.override(ColorRole.SURFACE_RAISED_DEFAULT, 0xFF48494A);
        builder.override(ColorRole.SURFACE_RAISED_HOVER, 0xFF535455);
        builder.override(ColorRole.SURFACE_RAISED_PRESSED, 0xFF3E3F40);
        builder.override(ColorRole.SURFACE_RAISED_DISABLED, 0xFF3A3B3C);
        builder.override(ColorRole.SURFACE_SUNKEN, 0xFF1E1E1F);
        builder.override(ColorRole.BORDER_OUTER, 0xFF141415);
        builder.override(ColorRole.BEVEL_LIGHT, 0xFF6E6F70);
        builder.override(ColorRole.BEVEL_DARK, 0xFF202021);
        builder.override(ColorRole.WELL_SHADOW, 0xFF121213);
        builder.override(ColorRole.WELL_RIM, 0xFF5A5B5C);
        builder.override(ColorRole.ACCENT_DEFAULT, 0xFF3C8527);
        builder.override(ColorRole.ACCENT_HOVER, 0xFF4CA632);
        builder.override(ColorRole.ACCENT_PRESSED, 0xFF2A641C);
        builder.override(ColorRole.ACCENT_DISABLED, 0xFF2E4A26);
        builder.override(ColorRole.ACCENT_LIP, 0xFF1D4D13);
        builder.override(ColorRole.ACCENT_HIGHLIGHT, 0xFF639D52);
        builder.override(ColorRole.ACCENT_HIGHLIGHT_PRESSED, 0xFF3F7333);
        builder.override(ColorRole.SECONDARY_DEFAULT, 0xFFD0D1D4);
        builder.override(ColorRole.SECONDARY_HOVER, 0xFFE3E4E6);
        builder.override(ColorRole.SECONDARY_PRESSED, 0xFFB4B5B8);
        builder.override(ColorRole.SECONDARY_DISABLED, 0xFF7C7D80);
        builder.override(ColorRole.SECONDARY_LIP, 0xFF58585A);
        builder.override(ColorRole.SECONDARY_HIGHLIGHT, 0xFFE2E3E5);
        builder.override(ColorRole.SECONDARY_HIGHLIGHT_PRESSED, 0xFFC1C2C4);
        builder.override(ColorRole.DANGER_DEFAULT, 0xFFC33636);
        builder.override(ColorRole.DANGER_HOVER, 0xFFD64A4A);
        builder.override(ColorRole.DANGER_PRESSED, 0xFFA32A2A);
        builder.override(ColorRole.DANGER_DISABLED, 0xFF6E3A3A);
        builder.override(ColorRole.DANGER_LIP, 0xFFAD1D1D);
        builder.override(ColorRole.DANGER_HIGHLIGHT, 0xFFCF4A4A);
        builder.override(ColorRole.DANGER_HIGHLIGHT_PRESSED, 0xFFC64242);
        builder.override(ColorRole.TEXT_PRIMARY, 0xFFFFFFFF);
        builder.override(ColorRole.TEXT_SECONDARY, 0xFFD0D1D4);
        builder.override(ColorRole.TEXT_MUTED, 0xFFA0A2A6);
        builder.override(ColorRole.TEXT_DISABLED, 0xFF6E7073);
        builder.override(ColorRole.TEXT_ON_LIGHT, 0xFF1E1E1F);
        builder.override(ColorRole.TEXT_ON_ACCENT, 0xFFFFFFFF);
        builder.override(ColorRole.TEXT_SHADOW, 0x59000000);
        builder.override(ColorRole.FOCUS_RING, 0xFFFFFFFF);
        builder.override(ColorRole.TOOLTIP_BG, 0xF2141416);
        builder.override(ColorRole.TOOLTIP_BORDER, 0xFF525461);
        builder.override(ColorRole.TOAST_INFO_ACCENT, 0xFF2E89FF);
        builder.override(ColorRole.TOAST_SUCCESS_ACCENT, 0xFF3C8527);
        builder.override(ColorRole.TOAST_WARNING_ACCENT, 0xFFF5A623);
        builder.override(ColorRole.TOAST_ERROR_ACCENT, 0xFFC33636);
        builder.override(ColorRole.SCROLL_TRACK, 0x40000000);
        builder.override(ColorRole.SCROLL_THUMB, 0xFF6E7073);
        builder.override(ColorRole.SCROLL_THUMB_HOVER, 0xFF8A8C8F);
        builder.override(ColorRole.SLIDER_FILL, 0xFF3C8527);
        builder.override(ColorRole.SLIDER_KNOB, 0xFFD0D1D4);
        builder.override(ColorRole.SLIDER_KNOB_HOVER, 0xFFFFFFFF);
        builder.override(ColorRole.SLIDER_TRACK, 0xFF8C8D90);
        builder.override(ColorRole.SLIDER_TRACK_HIGHLIGHT, 0xFFA3A4A6);
        builder.override(ColorRole.SLIDER_THUMB_HIGHLIGHT, 0xFFE2E3E5);
        builder.override(ColorRole.SLIDER_THUMB_SHADOW, 0xFF58585A);
        builder.override(ColorRole.SWITCH_TRACK, 0xFF8C8D90);
        builder.override(ColorRole.SWITCH_TRACK_HIGHLIGHT, 0xFFA3A4A6);
        builder.override(ColorRole.SWITCH_THUMB, 0xFFD0D1D4);
        builder.override(ColorRole.SWITCH_THUMB_HIGHLIGHT, 0xFFE2E3E5);
        builder.override(ColorRole.SWITCH_THUMB_SHADOW, 0xFF58585A);
        builder.override(ColorRole.CHECKBOX_TRACK, 0xFF8C8D90);
        builder.override(ColorRole.CHECKBOX_TRACK_HIGHLIGHT, 0xFFA3A4A6);
        builder.override(ColorRole.PROGRESS_FILL, 0xFF43A02A);
        builder.override(ColorRole.PROGRESS_FILL_LIP, 0xFF2A641C);
        builder.override(ColorRole.CARET, 0xFFFFFFFF);
        builder.override(ColorRole.SELECTION, 0x663C8527);
        builder.override(ColorRole.SLOT_HOVER, 0x66FFFFFF);
        builder.override(ColorRole.GAUGE_TICK, 0x99FFFFFF);
        builder.override(ColorRole.DIVIDER_DARK, 0xFF313233);
        builder.override(ColorRole.DIVIDER_LIGHT, 0xFF58585A);
        builder.override(ColorRole.ICON_PRIMARY, 0xFFFFFFFF);
        builder.override(ColorRole.ICON_MUTED, 0xFFA0A2A6);
        builder.override(ColorRole.GLASS_BASE, 0xFF132840);
        builder.override(ColorRole.GLASS_LIGHT, 0xFFF2FAFF);
        builder.override(ColorRole.GLASS_TINT, 0xFF7DDCFF);
        builder.override(ColorRole.GLASS_SHADOW, 0xFF071123);
        builder.material(MaterialKey.NONE, PanelMaterial.of());
        builder.material(MaterialKey.BASE, PanelMaterial.of(new Solid(ColorRole.SURFACE_BASE, 1f)));
        builder.material(MaterialKey.CARD, PanelMaterial.of(new Solid(ColorRole.SURFACE_CARD, 1f)));
        builder.material(MaterialKey.WELL, PanelMaterial.of(new Solid(ColorRole.SURFACE_SUNKEN, 1f)));
        builder.material(MaterialKey.TOOLBAR, PanelMaterial.of(new Solid(ColorRole.SURFACE_RAISED_DEFAULT, 1f)));
        builder.material(MaterialKey.GLASS, PanelMaterial.of(
                new Solid(ColorRole.GLASS_BASE, 0.68f),
                new Linear(155f, List.of(new Stop(0f, ColorRole.GLASS_LIGHT, 0.28f),
                        new Stop(0.48f, ColorRole.GLASS_TINT, 0.10f),
                        new Stop(1f, ColorRole.GLASS_BASE, 0.22f))),
                new Radial(0.18f, 0f, 0.86f, 0.95f, 0.36f, 2f, List.of(
                        new Stop(0f, ColorRole.GLASS_LIGHT, 1f), new Stop(1f, ColorRole.GLASS_LIGHT, 0f)))));
        builder.panelBorder(BorderKey.GLASS, new PanelBorder(Border.HAIRLINE, ColorRole.GLASS_LIGHT, 0.62f));
        builder.shadows(ShadowKey.FLOATING,
                new PanelShadow(false, Offset.ZERO, Offset.of(Space.SM), Space.MD, Offset.of(Space.XXS),
                        ColorRole.GLASS_SHADOW, 0.52f),
                new PanelShadow(true, Offset.ZERO, Offset.of(Space.XXS), Space.XS, Offset.ZERO,
                        ColorRole.GLASS_LIGHT, 0.32f));

        for (Space token : Space.values()) {
            builder.override(token, token.value());
        }
        for (SizeToken token : SizeToken.values()) {
            builder.override(token, token.value());
        }
        for (Radius token : Radius.values()) {
            builder.override(token, token.value());
        }
        for (Border token : Border.values()) {
            builder.override(token, token.value());
        }
        for (TypeRole role : TypeRole.values()) {
            builder.override(role, role.toStyle());
        }
        for (Motion token : Motion.values()) {
            builder.override(token, token.millis());
        }

        builder.override(AssetKey.PANEL_NINE_SLICE, "hiore:panel_nine_slice");
        builder.override(AssetKey.SHADER_SDF_UI, "hiore:sdf_ui");
        builder.override(AssetKey.ICON_BUTTON_TEXTURE, "hiore:missing");
        builder.override(AssetKey.PANEL_TEXTURE, "hiore:missing");
        builder.override(SoundRole.CLICK, "click");
        builder.override(SoundRole.TOGGLE_ON, "toggle_on");
        builder.override(SoundRole.TOGGLE_OFF, "toggle_off");
        builder.override(SoundRole.TYPING, "typing");
        builder.override(SoundRole.POPUP_OPEN, "popup_open");
        builder.override(SoundRole.POPUP_CLOSE, "popup_close");
        builder.override(SoundRole.MODAL_OPEN, "modal_open");
        builder.override(SoundRole.TOAST, "toast");
        builder.override(SoundRole.ERROR, "error");
        builder.override(SoundRole.SCROLL, "scroll");
        return builder.build();
    }
}
