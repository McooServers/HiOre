package dev.hiore.adapter262;

import dev.hiore.components.LiteralText;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.ITextSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class Fabric26TextSource implements ITextSource {
    @Override
    public String resolve(IText text) {
        if (text == null) {
            return "";
        }
        if (text instanceof LiteralText) {
            return text.key();
        }
        return Component.translatable(text.key(), text.args().toArray()).getString();
    }

    @Override
    public int generation() {
        try {
            Minecraft client = Minecraft.getInstance();
            if (client == null || client.getLanguageManager() == null) {
                return 0;
            }
            return (client.getLanguageManager().getSelected().hashCode() * 31 + OreFonts.generation()) * 31
                    + ResourcePreparation.generation();
        } catch (Throwable throwable) {
            return 0;
        }
    }
}