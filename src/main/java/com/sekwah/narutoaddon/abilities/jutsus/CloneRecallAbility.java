package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.mastery.MeditationData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import com.sekwah.narutoaddon.world.ShadowCloneIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The ninja's dismissal: every clone that can hear it is popped where it stands.
 *
 * <p>Clones are meant to be left behind - a worker posted at a mine or a treeline - and the one thing
 * that makes leaving them behind annoying is not knowing where they wandered off to. This dismisses
 * them all in one cast, fighters, workers and meditating clones alike: they puff into smoke, a worker
 * hands its harvest straight to the caster, and a meditating clone drops its link and settles into the
 * rest that follows a meditation, so nothing is lost by calling them off.</p>
 *
 * <p>A clone left in an unloaded chunk is found through the world's persistent clone roster
 * ({@link ShadowCloneIndex}), which remembers every clone's caster and last position. For every
 * owned clone inside the call's reach whose chunk is not loaded, this technique briefly force-loads
 * that chunk, waits a few server ticks for the body to come back into the world (chunk entity data is
 * read asynchronously), and then pops it through the normal dispel path - so a worker still hands over
 * its bag and a meditating clone still ends its meditation. The force-ticket is released again the
 * moment the clone is gone.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class CloneRecallAbility extends Ability implements Ability.Cooldown {
    /**
     * How far a cast of this technique carries as a game event. An ordinary cast.
     */
    @Override
    public int noiseRadius() {
        return 24;
    }


    /** Chakra for one call. */
    private static final float CHAKRA_COST = 30.0f;

    private static final int COOLDOWN = 20 * 5;

    /** How far away a clone can be and still hear the call, in blocks. */
    private static final double CALL_RANGE = 256.0d;

    /** How wide the smoke ring around the caster is, in blocks. */
    private static final double PUFF_RADIUS = 2.5d;

    /** How long an unloaded clone gets to appear after its chunk was force-loaded, in server ticks. */
    private static final int PENDING_TIMEOUT_TICKS = 200;

    /** Radius of the temporary forced ticket that loads one unloaded clone's chunk. */
    private static final int LOAD_TICKET_RADIUS = 1;

    /**
     * Clones whose chunks are being force-loaded so they can be popped. Keyed by clone UUID; each
     * entry keeps its own deadline and ticket so overlapping recalls cannot dispense twice.
     */
    private static final Map<UUID, PendingRecall> PENDING = new LinkedHashMap<>();

    /** How many pending recalls currently hold a forced ticket on each chunk, per server level. */
    private static final Map<ServerLevel, Map<ChunkPos, Integer>> HELD_TICKETS = new IdentityHashMap<>();

    /** One clone waiting for its chunk's entities to finish loading. */
    private record PendingRecall(UUID cloneId, UUID ownerId, ResourceLocation dimension,
                                 ChunkPos chunkPos, long deadline) {
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float cost = this.masteryCost(ninjaData, CHAKRA_COST);
        // Nothing to dismiss: the cast is refused here so the caster is not charged for a shout
        // that no clone hears.
        if (!hasClones(player, ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.recall.none")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        Level level = player.level();
        MinecraftServer server = player.getServer();
        if (!(level instanceof ServerLevel serverLevel) || server == null) {
            return;
        }
        ShadowCloneIndex index = ShadowCloneIndex.get(server);
        Set<UUID> handled = new HashSet<>();
        int dispelled = 0;

        // Every clone that is already loaded anywhere in the world answers at once: the recall is
        // not a shout with a range any more, it is a dismissal of every copy its caster owns.
        for (ServerLevel loadedLevel : server.getAllLevels()) {
            for (Entity entity : loadedLevel.getAllEntities()) {
                if (entity instanceof ShadowCloneEntity clone && clone.isOwnedBy(player)
                        && clone.isAlive() && !ImpureResurrectionEvents.isSummon(clone)) {
                    dispelClone(clone);
                    handled.add(clone.getUUID());
                    index.remove(clone.getUUID());
                    dispelled++;
                }
            }
        }

        // Clones remembered by the persistent roster but not loaded (unloaded chunk, another
        // dimension, or a chunk whose entity data is still being read) are marked and force-loaded
        // one by one. Even if a chunk never manages to load right away, the pending mark makes the
        // clone dismiss itself the moment it eventually enters the world.
        for (ShadowCloneIndex.Entry entry : index.ownedBy(player.getUUID())) {
            if (handled.contains(entry.cloneId()) || PENDING.containsKey(entry.cloneId())) {
                continue;
            }
            ServerLevel targetLevel = server.getLevel(
                    ResourceKey.create(Registries.DIMENSION, entry.dimension()));
            if (targetLevel != null) {
                Entity loaded = targetLevel.getEntity(entry.cloneId());
                if (loaded instanceof ShadowCloneEntity clone) {
                    if (clone.isOwnedBy(player) && clone.isAlive()
                            && !ImpureResurrectionEvents.isSummon(clone)) {
                        dispelClone(clone);
                        handled.add(clone.getUUID());
                        index.remove(clone.getUUID());
                        dispelled++;
                    } else {
                        index.remove(entry.cloneId());
                    }
                    continue;
                }
                if (loaded != null) {
                    // Another entity has taken that UUID; the remembered clone is gone.
                    index.remove(entry.cloneId());
                    continue;
                }
            }
            if (index.get(entry.cloneId()) == null) {
                continue;
            }
            index.markPendingDispel(entry.cloneId());
            if (targetLevel != null) {
                ChunkPos chunkPos = new ChunkPos(BlockPos.containing(entry.position()));
                holdChunk(targetLevel, chunkPos);
                PENDING.put(entry.cloneId(), new PendingRecall(entry.cloneId(), player.getUUID(),
                        entry.dimension(), chunkPos, server.getTickCount() + PENDING_TIMEOUT_TICKS));
            }
            dispelled++;
        }

        if (dispelled == 0) {
            player.displayClientMessage(Component.translatable("jutsu.recall.none")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        // Drop every meditation link immediately: an unloaded meditating clone cannot tick to drop
        // its own link, and leaving it behind both blocked new pairs and kept the capacity bonus
        // alive for a clone that was already dismissed.
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            MeditationData links = data.getMeditationData();
            if (!links.getLinks().isEmpty()) {
                links.clear();
                NarutoAbilities.CHAKRA_MEDITATION.get().onCloneGone(player, data);
            }
        });
        serverLevel.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2d, player.getZ(),
                20, PUFF_RADIUS, 0.3d, PUFF_RADIUS, 0.02d);
        player.displayClientMessage(Component.translatable("jutsu.recall.count", dispelled)
                .withStyle(ChatFormatting.AQUA), true);
    }

    /**
     * Pops one clone through the same path a timed-out or slain clone takes: smoke, a worker's
     * harvest handed over, and a meditating clone's link dropped and rest started.
     */
    private static void dispelClone(ShadowCloneEntity clone) {
        clone.getNavigation().stop();
        clone.setTarget(null);
        clone.dispel();
    }

    /**
     * The clones a call would actually reach: own, alive and inside the shout's range. Loaded ones
     * are answered by the world scan; unloaded ones come from the persistent roster.
     */
    private static boolean hasClones(Player player, INinjaData ninjaData) {
        if (player.getServer() == null) {
            return false;
        }
        for (ServerLevel level : player.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ShadowCloneEntity clone && clone.isOwnedBy(player)
                        && clone.isAlive() && !ImpureResurrectionEvents.isSummon(clone)) {
                    return true;
                }
            }
        }
        ShadowCloneIndex index = ShadowCloneIndex.get(player.getServer());
        for (ShadowCloneIndex.Entry entry : index.ownedBy(player.getUUID())) {
            if (PENDING.containsKey(entry.cloneId()) || index.isPendingDispel(entry.cloneId())) {
                continue;
            }
            // A loaded entity that is no longer a live clone makes the roster entry stale; do not
            // charge the caster for a cast that would only time out.
            ServerLevel targetLevel = player.getServer().getLevel(
                    ResourceKey.create(Registries.DIMENSION, entry.dimension()));
            Entity loaded = targetLevel == null ? null : targetLevel.getEntity(entry.cloneId());
            if (loaded == null) {
                return true;
            }
            if (loaded instanceof ShadowCloneEntity clone && clone.isOwnedBy(player) && clone.isAlive()
                    && !ImpureResurrectionEvents.isSummon(clone)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Holds a temporary forced ticket on a chunk so the clone left there can be loaded and popped.
     * Multiple clones in the same chunk share one ticket through a simple reference count.
     */
    private static void holdChunk(ServerLevel level, ChunkPos chunkPos) {
        Map<ChunkPos, Integer> held = HELD_TICKETS.computeIfAbsent(level, ignored -> new HashMap<>());
        Integer count = held.get(chunkPos);
        if (count == null) {
            level.getChunkSource().addRegionTicket(net.minecraft.server.level.TicketType.FORCED,
                    chunkPos, LOAD_TICKET_RADIUS, chunkPos);
            level.getChunk(chunkPos.x, chunkPos.z, ChunkStatus.FULL, true);
            held.put(chunkPos, 1);
        } else {
            held.put(chunkPos, count + 1);
        }
    }

    private static void releaseChunk(ServerLevel level, ChunkPos chunkPos) {
        Map<ChunkPos, Integer> held = HELD_TICKETS.get(level);
        if (held == null) {
            return;
        }
        Integer count = held.get(chunkPos);
        if (count == null) {
            return;
        }
        if (count <= 1) {
            held.remove(chunkPos);
            level.getChunkSource().removeRegionTicket(net.minecraft.server.level.TicketType.FORCED,
                    chunkPos, LOAD_TICKET_RADIUS, chunkPos);
        } else {
            held.put(chunkPos, count - 1);
        }
        if (held.isEmpty()) {
            HELD_TICKETS.remove(level);
        }
    }

    /**
     * Finishes pending recalls after the levels have ticked, when force-loaded chunks have processed
     * their pending entity loads. If a clone turns up it is dispelled normally; if it never turns up
     * (the remembered entry was stale), the roster entry and any lingering meditation link are
     * cleaned up when the deadline passes.
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        ShadowCloneIndex index = ShadowCloneIndex.get(server);
        long now = server.getTickCount();
        Iterator<PendingRecall> iterator = PENDING.values().iterator();
        while (iterator.hasNext()) {
            PendingRecall pending = iterator.next();
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, pending.dimension()));
            if (level == null) {
                index.removeEntry(pending.cloneId());
                cleanupMeditationLink(server, pending);
                iterator.remove();
                continue;
            }
            Entity entity = level.getEntity(pending.cloneId());
            if (entity instanceof ShadowCloneEntity clone) {
                boolean owned = clone.getOwnerUUID()
                        .map(owner -> owner.equals(pending.ownerId())).orElse(false);
                if (owned) {
                    dispelClone(clone);
                }
                index.remove(pending.cloneId());
                releaseChunk(level, pending.chunkPos());
                iterator.remove();
                continue;
            }
            if (entity != null) {
                index.remove(pending.cloneId());
                releaseChunk(level, pending.chunkPos());
                iterator.remove();
                continue;
            }
            if (index.get(pending.cloneId()) == null) {
                if (!index.isPendingDispel(pending.cloneId())) {
                    cleanupMeditationLink(server, pending);
                }
                releaseChunk(level, pending.chunkPos());
                iterator.remove();
                continue;
            }
            if (now >= pending.deadline()) {
                // Keep the pending-dismiss mark in the roster so the clone removes itself whenever
                // its chunk eventually loads, even if the temporary ticket could not bring it in.
                index.removeEntry(pending.cloneId());
                cleanupMeditationLink(server, pending);
                releaseChunk(level, pending.chunkPos());
                iterator.remove();
            }
        }
    }

    /** Drops a meditating clone's link when its body can no longer be dispelled in person. */
    private static void cleanupMeditationLink(MinecraftServer server, PendingRecall pending) {
        ServerPlayer owner = server.getPlayerList().getPlayer(pending.ownerId());
        if (owner == null) {
            return;
        }
        owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            if (data.getMeditationData().getLinks().remove(pending.cloneId()) != null) {
                NarutoAbilities.CHAKRA_MEDITATION.get().onCloneGone(owner, data);
            }
        });
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING.clear();
        HELD_TICKETS.clear();
    }
}
