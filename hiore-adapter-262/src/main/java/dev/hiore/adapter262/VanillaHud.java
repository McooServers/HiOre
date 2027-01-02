package dev.hiore.adapter262;

import dev.hiore.components.layout.HudSnapshot.Source;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudStatusBarHeightRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.SubtitleOverlay;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * Read the 26.2 model once, before the CHAT layer. Chat, deferred subtitles and toasts have
 * not yet submitted their geometry at this point. Never advance a toast or purge a sound here.
 */
final class VanillaHud {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-adapter");
    private static final EnumSet<Source> WARNED = EnumSet.noneOf(Source.class);
    private static final EnumSet<Source> UNAVAILABLE = EnumSet.noneOf(Source.class);
    private static final Source[] SOURCES = {Source.TOAST, Source.STATUS_EFFECTS, Source.CHAT,
            Source.SUBTITLES, Source.HOTBAR, Source.MOUNT_HEALTH};
    private static final Fabric26TextMeasurer.SubtitleWidths WIDTHS = new Fabric26TextMeasurer.SubtitleWidths();
    private static final EffectRows EFFECTS = new EffectRows();

    private VanillaHud() { }

    static void capture(Minecraft client, HudRegistry out, int width, int height) {
        for (Source source : SOURCES) {
            if (UNAVAILABLE.contains(source)) {
                out.unknown(source);
                continue;
            }
            try {
                switch (source) {
                    case TOAST -> toasts(client, out, width);
                    case STATUS_EFFECTS -> effects(client, out, width);
                    case CHAT -> chat(client, out, width, height);
                    case SUBTITLES -> subtitles(client, out, width, height);
                    case HOTBAR -> hotbar(client, out, width, height);
                    case MOUNT_HEALTH -> mountHealth(client, out, width, height);
                    default -> throw new AssertionError(source);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                // A missing 26.2 binding is permanent. Do not throw and log on every frame.
                if (failure instanceof ReflectiveOperationException || failure instanceof LinkageError) {
                    UNAVAILABLE.add(source);
                }
                out.unknown(source);
                if (WARNED.add(source)) LOG.warn("[hiore] HUD source unavailable: {}", source, failure);
            }
        }
    }

    // Cache private field access per source. A changed field must not disable other observations.
    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class ToastFields {
        static final Field VISIBLE, MUSIC, TOAST, SLOT, PORTION, FINISHED;
        static {
            try {
                VISIBLE = field(ToastManager.class, "visibleToasts");
                MUSIC = field(ToastManager.class, "nowPlayingToast");
                Class<?> instance = MUSIC.getType();
                TOAST = field(instance, "toast");
                SLOT = field(instance, "firstSlotIndex");
                PORTION = field(instance, "visiblePortion");
                FINISHED = field(instance, "hasFinishedRendering");
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
    }

    private static void toasts(Minecraft client, HudRegistry out, int width) throws IllegalAccessException {
        var manager = client.gui.toastManager();
        List<?> visible = (List<?>) ToastFields.VISIBLE.get(manager);
        for (int i = 0; i < visible.size(); i++) toast(visible.get(i), out, width);
        if (client.options.musicToast().get().renderToast() && !(client.gui.screen() instanceof PauseScreen)) {
            Object music = ToastFields.MUSIC.get(manager);
            if (music != null) toast(music, out, width);
        }
    }

    private static void toast(Object instance, HudRegistry out, int width) throws IllegalAccessException {
        if (ToastFields.FINISHED.getBoolean(instance)) return;
        toast(out, width, (Toast) ToastFields.TOAST.get(instance),
                ToastFields.PORTION.getFloat(instance), ToastFields.SLOT.getInt(instance));
    }

    static void toast(HudRegistry out, int width, Toast toast, float portion, int slot) {
        out.vanilla(Source.TOAST, toast.xPos(width, portion), toast.yPos(slot), toast.width(), toast.height());
    }

    // A reused visitor lets the active-effect map count icons without a sorted copy or iterator.
    private static final class EffectRows implements Consumer<MobEffectInstance> {
        int good;
        int other;

        @Override
        public void accept(MobEffectInstance effect) {
            if (!effect.showIcon()) return;
            if (effect.getEffect().value().isBeneficial()) good++;
            else other++;
        }
    }

    private static void effects(Minecraft client, HudRegistry out, int width) {
        if (client.gui.screen() != null && client.gui.screen().showsActiveEffects()) return;
        var effects = client.player.getActiveEffects();
        if (effects.isEmpty()) return;
        EFFECTS.good = EFFECTS.other = 0;
        effects.forEach(EFFECTS);
        effectRows(out, width, client.isDemo(), EFFECTS.good, EFFECTS.other);
    }

    static void effectRows(HudRegistry out, int width, boolean demo, int good, int other) {
        int y = 1 + (demo ? 15 : 0);
        if (good > 0) out.vanilla(Source.STATUS_EFFECTS, width - 25 * good, y, 25 * good - 1, 24);
        if (other > 0) out.vanilla(Source.STATUS_EFFECTS, width - 25 * other, y + 26, 25 * other - 1, 24);
    }

    private static final class ChatFields {
        static final Field LINES, SCROLL;
        static {
            try {
                LINES = field(ChatComponent.class, "trimmedMessages");
                SCROLL = field(ChatComponent.class, "chatScrollbarPos");
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
    }

    private static void chat(Minecraft client, HudRegistry out, int width, int height) throws IllegalAccessException {
        var chat = client.gui.hud.getChat();
        boolean focused = chat.isChatFocused();
        if (focused) out.vanilla(Source.CHAT, 2, height - 14, width - 4, 12);
        boolean restricted = focused && client.player.chatAbilities().hasAnyRestrictions();
        List<?> lines = (List<?>) ChatFields.LINES.get(chat);
        if (lines.isEmpty() && !restricted) return;
        int first = ChatFields.SCROLL.getInt(chat);
        int limit = Math.min(lines.size() - first, chat.getLinesPerPage());
        int ticks = client.gui.hud.getGuiTicks();
        int rows = 0;
        for (int i = limit - 1; i >= 0; i--) {
            if (focused || ticks - ((GuiMessage.Line) lines.get(first + i)).addedTime() < 200) {
                rows = i + 1;
                break;
            }
        }
        float scale = client.options.chatScale().get().floatValue();
        int lineHeight = (int) (9 * (1 + client.options.chatLineSpacing().get()));
        chatRows(out, height, ChatComponent.getWidth(client.options.chatWidth().get()), scale,
                lineHeight, restricted ? rows + 1 : rows, client.gui.chatListener().queueSize() > 0);
    }

    static void chatRows(HudRegistry out, int height, int width, float scale, int lineHeight, int rows, boolean queued) {
        int columns = (int) Math.ceil(width / scale);
        int bottom = (int) Math.floor((height - 40) / scale);
        int block = rows * lineHeight;
        if (block > 0) out.vanilla(Source.CHAT, 0, (bottom - block) * scale, (columns + 12) * scale, block * scale);
        if (queued) out.vanilla(Source.CHAT, 2 * scale, bottom * scale, (columns + 6) * scale, 9 * scale);
    }

    private static final class SubtitleFields {
        static final Field OVERLAY, ENTRIES, TEXT, RANGE, SOUNDS, TIME, LOCATION;
        static {
            try {
                OVERLAY = field(Hud.class, "subtitleOverlay");
                ENTRIES = field(SubtitleOverlay.class, "subtitles");
                Class<?> entry = Class.forName(SubtitleOverlay.class.getName() + "$Subtitle");
                TEXT = field(entry, "text");
                RANGE = field(entry, "range");
                SOUNDS = field(entry, "playedAt");
                Class<?> sound = Class.forName(SubtitleOverlay.class.getName() + "$SoundPlayedAt");
                TIME = field(sound, "time");
                LOCATION = field(sound, "location");
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
    }

    private static void subtitles(Minecraft client, HudRegistry out, int width, int height) throws IllegalAccessException {
        if (!client.options.showSubtitles().get()) return;
        Object overlay = SubtitleFields.OVERLAY.get(client.gui.hud);
        List<?> entries = (List<?>) SubtitleFields.ENTRIES.get(overlay);
        if (entries.isEmpty()) return;
        Vec3 listener = client.getSoundManager().getListenerTransform().position();
        double cutoff = out.capturedAt() - 3000 * client.options.notificationDisplayTime().get();
        int rows = 0, widest = 0;
        for (int i = 0; i < entries.size(); i++) {
            Object entry = entries.get(i);
            List<?> sounds = (List<?>) SubtitleFields.SOUNDS.get(entry);
            float range = SubtitleFields.RANGE.getFloat(entry);
            boolean audible = Float.isInfinite(range), active = false;
            for (int j = 0; j < sounds.size(); j++) {
                Object sound = sounds.get(j);
                audible |= listener.closerThan((Vec3) SubtitleFields.LOCATION.get(sound), range);
                active |= SubtitleFields.TIME.getLong(sound) >= cutoff;
            }
            if (audible && active) {
                widest = Math.max(widest, WIDTHS.measure(client.font, (Component) SubtitleFields.TEXT.get(entry)));
                rows++;
            }
        }
        subtitleRows(out, width, height, widest, rows);
    }

    static void subtitleRows(HudRegistry out, int width, int height, int widest, int rows) {
        if (rows == 0) return;
        int span = widest / 2 * 2 + 2;
        out.vanilla(Source.SUBTITLES, width - span - 1, height - 30 - rows * 10, span, rows * 10);
    }

    private static void hotbar(Minecraft client, HudRegistry out, int width, int height) {
        if (client.gameMode.getPlayerMode() == GameType.SPECTATOR) {
            out.unknown(Source.HOTBAR);
            return;
        }
        if (!(client.getCameraEntity() instanceof Player player)) return;
        boolean attack = client.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR
                && client.player.getAttackStrengthScale(0) < 1;
        hotbar(out, width, height, player.getInventory().getSelectedSlot(),
                player.getMainArm() == HumanoidArm.RIGHT, !player.getOffhandItem().isEmpty(), attack);
    }

    static void hotbar(HudRegistry out, int width, int height, int slot, boolean offhandLeft,
                       boolean offhand, boolean attack) {
        int centre = width / 2;
        int selected = centre - 91 - 1 + slot * 20;
        int left = Math.min(centre - 91, selected), right = Math.max(centre + 91, selected + 24);
        if (offhand) {
            if (offhandLeft) left = centre - 91 - 29;
            else right = centre + 91 + 29;
        }
        if (attack) {
            if (offhandLeft) right = centre + 91 + 6 + 18;
            else left = centre - 91 - 22;
        }
        out.vanilla(Source.HOTBAR, left, height - 23, right - left, 23);
    }

    private static void mountHealth(Minecraft client, HudRegistry out, int width, int height) {
        if (!(client.getCameraEntity() instanceof Player player)
                || !(player.getVehicle() instanceof LivingEntity vehicle) || !vehicle.showVehicleHealth()) return;
        int y = height - HudStatusBarHeightRegistry.getHeight(VanillaHudElements.MOUNT_HEALTH);
        mountRows(out, width, y, vehicle.getMaxHealth());
    }

    static void mountRows(HudRegistry out, int width, int y, float maxHealth) {
        int hearts = Math.min(30, (int) (maxHealth + 0.5f) / 2);
        while (hearts > 0) {
            int span = Math.min(hearts, 10) * 8 + 1;
            out.vanilla(Source.MOUNT_HEALTH, width / 2 + 91 - span, y, span, 9);
            y -= 10;
            hearts -= 10;
        }
    }
}
