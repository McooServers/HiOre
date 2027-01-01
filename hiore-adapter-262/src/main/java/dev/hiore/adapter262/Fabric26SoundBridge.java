package dev.hiore.adapter262;

import dev.hiore.components.platform.ISoundPlayer;
import dev.hiore.theme.SoundRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

public final class Fabric26SoundBridge implements ISoundPlayer {
    // Same base gain as vanilla AbstractWidget's two-argument forUI overload.
    private static final float MENU_CLICK_VOLUME = 0.25f;

    @Override
    public void play(SoundRole role, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event(role), pitch,
                role == SoundRole.CLICK ? volume * MENU_CLICK_VOLUME : volume));
    }

    private static SoundEvent event(SoundRole role) {
        return switch (role) {
            case CLICK -> SoundEvents.UI_BUTTON_CLICK.value();
            case SCROLL -> SoundEvents.STONE_BUTTON_CLICK_ON;
            case TOGGLE_ON, TOGGLE_OFF -> SoundEvents.LEVER_CLICK;
            case TYPING, POPUP_OPEN, POPUP_CLOSE -> SoundEvents.BOOK_PAGE_TURN;
            case MODAL_OPEN -> SoundEvents.NOTE_BLOCK_BELL.value();
            case TOAST -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case ERROR -> SoundEvents.NOTE_BLOCK_BASS.value();
        };
    }
}