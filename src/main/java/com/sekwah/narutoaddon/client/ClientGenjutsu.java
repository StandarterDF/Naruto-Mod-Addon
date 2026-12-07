package com.sekwah.narutoaddon.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The genjutsu countdowns this client is allowed to show: one per mob the local player has put under
 * an illusion.
 *
 * <p>The server keeps the illusion in the victim's persistent data and never syncs it, so the client
 * is told only the time left, and only for its own victims
 * ({@code network/GenjutsuBroadcast}). Everything else about the illusion stays server state. The
 * countdown runs on the client's level time, which is why a received duration is turned into an end
 * tick once and not decremented by hand.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientGenjutsu {

    /** Entity id to the level time at which the illusion drops. */
    private static final Map<Integer, Long> ENDS = new ConcurrentHashMap<>();

    /** The dimension the current ids belong to; a change means every id in the map is stale. */
    private static ResourceLocation dimension;

    private ClientGenjutsu() {
    }

    /**
     * Applies a stamped duration. Zero clears the entry; anything else restarts the countdown from
     * now, which is also how a late resync after a long trip corrects the client's clock.
     */
    public static void set(int entityId, int ticks) {
        if (ticks <= 0) {
            ENDS.remove(entityId);
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        rememberDimension(level);
        ENDS.put(entityId, level.getGameTime() + ticks);
    }

    /**
     * Keeps the tracked dimension in step with the level the ids are read in. A stale registry of
     * genjutsu countdowns is not only wrong, it also pins the old ids: without this the map grew by
     * one entry per victim of the previous dimension and was never cleared (only a logout did it).
     */
    private static void rememberDimension(ClientLevel level) {
        ResourceLocation next = level.dimension().location();
        if (dimension != null && !dimension.equals(next)) {
            ENDS.clear();
        }
        dimension = next;
    }

    /** @return the ticks left on that victim's illusion, or zero when this client shows none. */
    public static int remainingTicks(int entityId) {
        Long end = ENDS.get(entityId);
        if (end == null) {
            return 0;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return 0;
        }
        long left = end - level.getGameTime();
        if (left <= 0L) {
            ENDS.remove(entityId);
            return 0;
        }
        return (int) Math.min(left, Integer.MAX_VALUE);
    }

    /**
     * The name tag as the caster reads it: the victim's own name and the time left, in the same
     * {@code m:ss} shape the clone tags use.
     *
     * <p>The timer is dimmed so the name stays the thing that is read first, and turns red for the
     * last ten seconds, when the illusion is about to slip.</p>
     */
    public static Component countdownName(Component name, int ticks) {
        int seconds = Math.max(0, (ticks + 19) / 20);
        String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        ChatFormatting colour = seconds <= 10 ? ChatFormatting.RED : ChatFormatting.GRAY;
        return Component.translatable("entity.narutoaddon.genjutsu.countdown", name,
                Component.literal(time).withStyle(colour));
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ENDS.clear();
        dimension = null;
    }

    /**
     * Entity ids restart in every level, so a countdown taken in one dimension must not be read as
     * its own by a stranger in the next. Cleared on a level change and on a respawn, the same way
     * the size and morph caches are.
     */
    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        LocalPlayer player = event.getNewPlayer();
        if (player == null) {
            return;
        }
        ResourceLocation next = player.level().dimension().location();
        if (dimension != null && !dimension.equals(next)) {
            ENDS.clear();
        }
        dimension = next;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            ENDS.clear();
            dimension = null;
        }
    }
}
