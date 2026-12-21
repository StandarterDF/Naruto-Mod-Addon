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

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Impure Resurrection summons this client marks with an endless timer above the name tag.
 *
 * <p>Like the genjutsu countdown, the list belongs only to the owner's client and is fed by a small
 * server packet: the summon tag itself lives in the mob's persistent data on the server and is not
 * synced. An entry means "this entity is my impure summon", so its name tag shows the infinity
 * symbol instead of a countdown.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientImpureSummons {

    /** Entity ids currently marked as the local player's impure summons. */
    private static final Set<Integer> SUMMONS = ConcurrentHashMap.newKeySet();

    /** The dimension the current ids belong to; a change means every id in the set is stale. */
    private static ResourceLocation dimension;

    private ClientImpureSummons() {
    }

    public static void set(int entityId, boolean active) {
        if (!active) {
            SUMMONS.remove(entityId);
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        rememberDimension(level);
        SUMMONS.add(entityId);
    }

    private static void rememberDimension(ClientLevel level) {
        ResourceLocation next = level.dimension().location();
        if (dimension != null && !dimension.equals(next)) {
            SUMMONS.clear();
        }
        dimension = next;
    }

    public static boolean isSummon(int entityId) {
        return SUMMONS.contains(entityId);
    }

    /** The name tag as the owner reads it: the summon's name and an endless timer. */
    public static Component infinityName(Component name) {
        return Component.translatable("entity.narutoaddon.impure_summon.countdown", name,
                Component.literal("\u221E").withStyle(ChatFormatting.GRAY));
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        SUMMONS.clear();
        dimension = null;
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        LocalPlayer player = event.getNewPlayer();
        if (player == null) {
            return;
        }
        ResourceLocation next = player.level().dimension().location();
        if (dimension != null && !dimension.equals(next)) {
            SUMMONS.clear();
        }
        dimension = next;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            SUMMONS.clear();
            dimension = null;
        }
    }
}
