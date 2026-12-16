package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutomod.block.weapons.PaperBombBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps the local player's own paper bombs opaque while everyone else's stay translucent.
 *
 * <p>The server stores every placed paper bomb with {@code hidden=true}, which is the base mod's
 * translucent model. That is the right default for every other player and survives a chunk reload.
 * The owner's client is the only exception: it receives the positions of its bombs and flips those
 * blocks to {@code hidden=false} locally. The change never goes to the server, so it cannot leak to
 * anyone else.</p>
 *
 * <p>The block's own {@code animateTick} would flip an owned bomb back to {@code hidden=true}, so
 * {@code mixin/client/PaperBombHiddenMixin} skips that for positions in this set. The per-tick pass
 * still re-applies the opaque state after a chunk reload or a block update from the server. The
 * server owns the list and sends a fresh one whenever a bomb disappears, so a position is never
 * dropped here on a local state mismatch: the placement packet can arrive after the owner list and
 * a premature drop would leave the bomb translucent to its placer.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientPaperBombOwners {

    private static final Set<BlockPos> OWNED = new HashSet<>();

    private ClientPaperBombOwners() {
    }

    /** Whether this position belongs to a bomb placed by the local player. */
    public static boolean isOwned(BlockPos pos) {
        return OWNED.contains(pos);
    }

    /** Replaces the owned list with the server's authoritative one for the current dimension. */
    public static void replace(List<BlockPos> positions) {
        OWNED.clear();
        OWNED.addAll(positions);
        apply();
    }

    /** Drops the list when the connection or the level it belonged to is gone. */
    public static void clear() {
        OWNED.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            apply();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clear();
        }
    }

    private static void apply() {
        if (OWNED.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        for (BlockPos pos : OWNED) {
            if (!minecraft.level.hasChunkAt(pos)) {
                continue;
            }
            BlockState state = minecraft.level.getBlockState(pos);
            if (!state.is(NarutoBlocks.PAPER_BOMB.get())) {
                continue;
            }
            if (state.getValue(PaperBombBlock.HIDDEN)) {
                minecraft.level.setBlock(pos, state.setValue(PaperBombBlock.HIDDEN, false), 3);
            }
        }
    }
}
