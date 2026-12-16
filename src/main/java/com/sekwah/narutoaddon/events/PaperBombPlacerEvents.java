package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundPaperBombOwnersPacket;
import com.sekwah.narutoaddon.world.PaperBombOwners;
import com.sekwah.narutomod.block.weapons.PaperBombBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;

/**
 * Remembers who placed a paper-bomb block: that player is kept out of its blast, and only that
 * player's client draws the bomb opaque while everyone else always sees the translucent sheet.
 *
 * <p>A paper bomb is a block that turns into an entity when it is triggered - stepped on, clicked,
 * lit, caught in another explosion. The base block only tells the entity who <em>set it off</em>
 * (the mob or player that touched it), never who placed it, so a bomb a player had just planted
 * would happily blow that same player up when they walked over it. The base block also leaves the
 * block state {@code hidden=false} on the server, so the bomb turns translucent only on whichever
 * client happens to run {@code animateTick} nearby and becomes opaque again as soon as that client
 * reloads the chunk or walks back.</p>
 *
 * <p>The placer is recorded on {@link BlockEvent.EntityPlaceEvent} in per-dimension saved data
 * ({@link PaperBombOwners}), the placed block is put into the hidden (translucent) state on the
 * server, and the placer receives the list of their own bomb positions so their client can flip
 * just those blocks back to opaque locally. The owner survives a chunk unload, a relog and a
 * server restart, and their list is resent on login, respawn and dimension change.</p>
 *
 * <p>When the block is triggered, the owner UUID is copied onto the bomb entity in its persistent
 * data so {@link #onExplosionDetonate} can drop exactly that player from the affected list - not
 * their friends, not a mob that stepped on the trap, and not the player who triggered somebody
 * else's bomb. The base and the addon both ship a paper-bomb entity; both are matched.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PaperBombPlacerEvents {

    /** Persistent entity tag holding the placer UUID of the bomb. */
    private static final String PLACER_TAG = "narutoaddon:paper_bomb_placer";

    /** How often tracked blocks are checked against the world (ticks). */
    private static final int SWEEP_INTERVAL = 20;

    private PaperBombPlacerEvents() {
    }

    @SubscribeEvent
    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        BlockPos pos = event.getPos().immutable();
        if (!event.getPlacedBlock().is(NarutoBlocks.PAPER_BOMB.get())) {
            return;
        }
        PaperBombOwners owners = PaperBombOwners.get(level);
        UUID previous = owners.setOwner(pos, player.getUUID());
        // The server state is the default every client receives: always translucent. The placer's
        // own client flips this one block back to opaque locally without telling the server.
        BlockState state = level.getBlockState(pos);
        if (state.is(NarutoBlocks.PAPER_BOMB.get())
                && state.hasProperty(PaperBombBlock.HIDDEN)
                && !state.getValue(PaperBombBlock.HIDDEN)) {
            level.setBlock(pos, state.setValue(PaperBombBlock.HIDDEN, true), 3);
        }
        if (previous != null && !previous.equals(player.getUUID())) {
            sendOwners(level, previous);
        }
        sendOwners(level, player.getUUID());
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = event.getEntity();
        if (!isPaperBomb(entity)) {
            return;
        }
        // A triggered block spawns its entity at the same block position (the attachment offsets
        // stay inside that block), so the record is an exact lookup, not a proximity guess.
        BlockPos pos = BlockPos.containing(entity.getX(), entity.getY(), entity.getZ());
        UUID placer = PaperBombOwners.get(level).ownerOf(pos);
        if (placer != null) {
            entity.getPersistentData().putUUID(PLACER_TAG, placer);
        }
    }

    @SubscribeEvent
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        Entity bomb = paperBombOf(event.getExplosion().getDirectSourceEntity());
        if (bomb == null) {
            bomb = paperBombOf(event.getExplosion().getIndirectSourceEntity());
        }
        if (bomb == null) {
            return;
        }
        UUID placer = placerOf(bomb);
        if (placer == null) {
            return;
        }
        // Removing the entity from the list also prevents its knockback, so the placer can stand
        // on their own trap and walk away from the blast untouched.
        event.getAffectedEntities().removeIf(entity -> placer.equals(entity.getUUID()));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getGameTime() % SWEEP_INTERVAL != 0L) {
                continue;
            }
            PaperBombOwners owners = PaperBombOwners.get(level);
            Map<BlockPos, UUID> snapshot = owners.snapshot();
            if (snapshot.isEmpty()) {
                continue;
            }
            for (Map.Entry<BlockPos, UUID> entry : snapshot.entrySet()) {
                BlockPos pos = entry.getKey();
                if (!level.hasChunkAt(pos)) {
                    // An unloaded chunk is not a removed block; keep the owner for when it loads.
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                if (!state.is(NarutoBlocks.PAPER_BOMB.get())) {
                    owners.removeOwner(pos);
                    sendOwners(level, entry.getValue());
                } else if (state.hasProperty(PaperBombBlock.HIDDEN)
                        && !state.getValue(PaperBombBlock.HIDDEN)) {
                    // Something put a tracked bomb back into the opaque state on the server; restore
                    // the translucent default so other players never see it opaque.
                    level.setBlock(pos, state.setValue(PaperBombBlock.HIDDEN, true), 3);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        sendLater(event.getEntity());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        sendLater(event.getEntity());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        sendLater(event.getEntity());
    }

    /** Defers the sync one tick so dimension changes finish before the player's level is read. */
    private static void sendLater(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || serverPlayer.server == null) {
            return;
        }
        serverPlayer.server.execute(() -> {
            if (serverPlayer.isRemoved()) {
                return;
            }
            if (serverPlayer.level() instanceof ServerLevel level) {
                sendOwners(level, serverPlayer.getUUID());
            }
        });
    }

    /** Sends a player the authoritative list of their bombs in this dimension, empty list included. */
    private static void sendOwners(ServerLevel level, UUID owner) {
        MinecraftServer server = level.getServer();
        if (server == null) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player == null || player.level() != level) {
            return;
        }
        PacketHandler.NARUTO_CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new ClientboundPaperBombOwnersPacket(PaperBombOwners.get(level).ownedBy(owner)));
    }

    private static Entity paperBombOf(Entity entity) {
        return isPaperBomb(entity) ? entity : null;
    }

    private static boolean isPaperBomb(Entity entity) {
        return entity instanceof com.sekwah.narutomod.entity.item.PaperBombEntity
                || entity instanceof com.sekwah.narutoaddon.entity.item.PaperBombEntity;
    }

    @Nullable
    private static UUID placerOf(Entity bomb) {
        CompoundTag data = bomb.getPersistentData();
        return data.hasUUID(PLACER_TAG) ? data.getUUID(PLACER_TAG) : null;
    }
}
