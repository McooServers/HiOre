package dev.hiore.adapter262;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;

final class Fabric26EditBox extends EditBox {
    private String preedit = "";
    private int highlightPos;

    Fabric26EditBox(int x, int y, int width, int height, Component message) {
        super(Minecraft.getInstance().font, x, y, width, height, message);
    }

    @Override
    public void setHighlightPos(int pos) {
        super.setHighlightPos(pos);
        highlightPos = Math.clamp(pos, 0, getValue().length());
    }

    @Override
    public boolean preeditUpdated(PreeditEvent event) {
        preedit = event == null ? "" : event.fullText();
        return super.preeditUpdated(event);
    }

    @Override
    public void setFocused(boolean focused) {
        if (!focused) {
            preedit = "";
        }
        super.setFocused(focused);
    }

    String preedit() {
        return preedit;
    }

    int highlightPos() {
        return Math.min(highlightPos, getValue().length());
    }
}