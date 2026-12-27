package dev.hiore.adapter262;

import dev.hiore.components.platform.ITimeSource;
import net.minecraft.client.Minecraft;

public final class Fabric26TimeSource implements ITimeSource {
    @Override
    public float deltaSeconds() {
        float dt = Minecraft.getInstance().getDeltaTracker().getRealtimeDeltaTicks() / 20f;
        return Math.max(0f, Math.min(dt, 0.1f));
    }
}