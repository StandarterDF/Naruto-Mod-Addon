package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.world.KamuiChunkGenerator;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the Kamui pocket dimension honest: nothing lives in there that a caster did not drag in,
 * and everything dragged in gets thrown back out again after a while.
 *
 * @see KamuiJutsuAbility
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class KamuiEvents {

    /**
     * Counts down the time anything but the caster has left in the void.
     *
     * <p>Dragged entities carry their own countdown and return coordinate, so this only has to look
     * at things that were actually taken. Anything that is not in the pocket any more (it was spat
     * out, or it died and something else took its tags) is dropped from the books.</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity instanceof Player player) {
            // The phasing body has to be written before the player moves, on both sides, because
            // vanilla resets noPhysics at the top of Player#tick. LivingTickEvent is inside that
            // tick and before the movement step, which PlayerTickEvent is not.
            KamuiPhaseAbility.apply(player);
            if (!entity.level().isClientSide) {
                enforcePhaseLimit(player);
            }
        }
        if (entity.level().isClientSide) {
            return;
        }
        // The pocket keeps its own people out of the void; see catchFromVoid.
        if (entity instanceof ServerPlayer serverPlayer && KamuiJutsuAbility.isInKamui(serverPlayer)) {
            catchFromVoid(serverPlayer);
        }
        int ticksLeft = KamuiJutsuAbility.banishTicksLeft(entity);
        if (ticksLeft < 0) {
            return;
        }
        if (!KamuiJutsuAbility.isInKamui(entity)) {
            KamuiJutsuAbility.clearBanish(entity);
            return;
        }
        if (ticksLeft > 1) {
            KamuiJutsuAbility.setBanishTicksLeft(entity, ticksLeft - 1);
            return;
        }
        KamuiJutsuAbility.spitBack(entity);
    }

    /** Drops the rescue bookkeeping of a body that leaves the server. */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_CATCH.remove(player.getUUID());
            CATCH_WARNED.remove(player.getUUID());
            RESCUE_PENDING.remove(player.getUUID());
            // The friends door earned by a held cast dies with the session that earned it.
            KamuiJutsuAbility.closeFriendMenu(player);
        }
    }

    /**
     * Ends a phase that has run for its whole window and starts the short materialisation wait.
     *
     * <p>The clock is the game time written on the first tick of the stance, so it survives a lag
     * spike and a relog: the body comes back after 2400 ticks of continuous phasing, not after a
     * headcount of ticks that happened to be observed. A config value of zero leaves builders alone.
     * Immunity to ordinary damage is deliberately untouched here - only the duration is bounded.</p>
     */
    private static void enforcePhaseLimit(Player player) {
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (!KamuiPhaseAbility.isActive(ninjaData)) {
                player.getPersistentData().remove(KamuiPhaseAbility.START_TAG);
                return;
            }
            long now = player.level().getGameTime();
            if (!player.getPersistentData().contains(KamuiPhaseAbility.START_TAG)) {
                player.getPersistentData().putLong(KamuiPhaseAbility.START_TAG, now);
                return;
            }
            int maxSeconds = NarutoConfig.kamuiPhaseMaxSeconds;
            if (maxSeconds <= 0) {
                return;
            }
            if (now - player.getPersistentData().getLong(KamuiPhaseAbility.START_TAG) < maxSeconds * 20L) {
                return;
            }
            Ability phase = NarutoAbilities.KAMUI_PHASING.get();
            if (phase != null) {
                // The end handler restores collisions, gravity, flight and the lockout together.
                ToggleState.deactivate(player, ninjaData, phase);
                player.displayClientMessage(Component.translatable("jutsu.toggle.disabled",
                        Component.translatable(phase.getTranslationKey(ninjaData))
                                .withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
            }
        });
    }

    // ---------------------------------------------------------------------------------------------
    // The void safety net: the caster and their friends are caught, strangers are not.
    // ---------------------------------------------------------------------------------------------

    /** Y below which a protected body has clearly gone over the edge and is put back on a pillar. */
    private static final double VOID_CATCH_Y = KamuiChunkGenerator.PLATFORM_Y - 2.0d;

    /** How far to look for a pillar top that is not built over. The gap between pillars is two blocks. */
    private static final int SAFE_PILLAR_SEARCH = 6;

    /** A rescue this soon after the previous one belongs to the same fall, not to a new one. */
    private static final int CATCH_QUIET_TICKS = 60;

    private static final Logger LOGGER = LoggerFactory.getLogger("narutoaddon");

    /** Last game tick each body was rescued from the void. */
    private static final Map<UUID, Long> LAST_CATCH = new HashMap<>();

    /**
     * Bodies whose rescue is already queued. One fall produces one teleport, never one per tick:
     * the body stays below the line until the client confirms the move, so without this guard the
     * same fall would be caught again on every tick of the wait.
     */
    private static final Set<UUID> RESCUE_PENDING = new HashSet<>();

    /** Bodies already reported as being dragged back down, so the diagnosis is logged once. */
    private static final Set<UUID> CATCH_WARNED = new HashSet<>();

    /**
     * Catches the caster and their friends from the floor of the pocket.
     *
     * <p>The pocket is a field of pillars over nothing. A body that walks off the edge used to fall
     * out of the world and die, even though it was taken in to be held and returned. A caster inside
     * their own pocket (their return anchor is set) and a friend dragged in by a friend are put back
     * on the nearest pillar. A stranger dragged in by a caster is left to the void, which is how the
     * pocket is used against enemies.</p>
     *
     * <p>The rescue keeps the body's ability to move: the landing spot is resolved against real
     * blocks (see {@link KamuiJutsuAbility#safeStandingSpot}), never a bare coordinate that may be
     * inside a built block or over nothing. A body that something else keeps pulling back down (a
     * stance pinning it in place, a desync) would otherwise be rescued every tick; after the first
     * rescue of a run the repeats are silent and leave one diagnostic line in the log, so the loop
     * is visible without painting the screen every tick.</p>
     *
     * <p><b>The move itself is deferred to the next gap between server ticks.</b> This runs from
     * {@link LivingEvent.LivingTickEvent}, i.e. inside {@code ServerPlayer#doTick}, and vanilla
     * undoes any position written there right after the tick returns
     * ({@code ServerGamePacketListenerImpl#tick}: {@code absMoveTo(firstGoodX, ...)}). A teleport
     * issued here is therefore reverted in the same tick, the next tick sees the body still below
     * the line and teleports again, and each repeat invalidates the client's pending "accept
     * teleport" acknowledgement - while an acknowledgement is pending the server ignores every
     * movement packet of that body. The result is the body standing on a pillar and not moving for
     * several seconds, until an acknowledgement happens to land between two ticks. Scheduling the
     * move as a {@link TickTask} runs it outside the player's tick, so the position sticks and the
     * acknowledgement is accepted at once.</p>
     */
    private static void catchFromVoid(ServerPlayer player) {
        if (player.isSpectator() || player.getY() >= VOID_CATCH_Y) {
            return;
        }
        if (!protectedInKamui(player)) {
            return;
        }
        if (!RESCUE_PENDING.add(player.getUUID())) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            RESCUE_PENDING.remove(player.getUUID());
            return;
        }
        UUID id = player.getUUID();
        server.tell(new TickTask(server.getTickCount() + 1, () -> applyVoidCatch(server, id)));
    }

    /** Applies a queued rescue between server ticks: see {@link #catchFromVoid}. */
    private static void applyVoidCatch(MinecraftServer server, UUID id) {
        RESCUE_PENDING.remove(id);
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        // The body may have left, died, been moved out or climbed out during the one-tick wait.
        if (player == null || player.isRemoved() || player.hasDisconnected()
                || player.isSpectator() || player.getY() >= VOID_CATCH_Y) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level) || !KamuiJutsuAbility.isInKamui(player)) {
            return;
        }
        if (!protectedInKamui(player)) {
            return;
        }
        Vec3 spot = safePillar(level, player.getX(), player.getZ());
        if (player.isPassenger()) {
            player.stopRiding();
        }
        // The seven-argument overload also asks for a POST_TELEPORT chunk ticket, so the chunk
        // under the landing spot is loaded on both sides before the body is put there.
        player.teleportTo(level, spot.x, spot.y, spot.z, Set.of(), player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();

        long now = level.getGameTime();
        Long last = LAST_CATCH.put(id, now);
        if (last != null && now - last < CATCH_QUIET_TICKS) {
            if (CATCH_WARNED.add(id)) {
                LOGGER.warn("Kamui void catch repeats for {} at ({}, {}, {}); noGravity={}, noPhysics={}, passenger={}",
                        player.getName().getString(),
                        String.format("%.1f", player.getX()),
                        String.format("%.1f", player.getY()),
                        String.format("%.1f", player.getZ()),
                        player.isNoGravity(), player.noPhysics, player.isPassenger());
            }
            return;
        }
        CATCH_WARNED.remove(id);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, spot.x, spot.y + 1.0d, spot.z,
                30, 0.4d, 0.7d, 0.4d, 0.12d);
        level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.7f, 1.15f);
        player.displayClientMessage(Component.translatable("jutsu.kamui.void_catch")
                .withStyle(ChatFormatting.AQUA), true);
    }

    /**
     * Whether the void has to give this body back. The caster is recognised by their own return
     * anchor (written when they step into the pocket); a friend is recognised by the caster stored
     * on them when they were dragged in, so the check still works after that caster logs out.
     */
    private static boolean protectedInKamui(ServerPlayer player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data != null && data.getKamuiReturnDimension() != null) {
            return true;
        }
        java.util.UUID bringer = KamuiJutsuAbility.kamuiCasterOf(player);
        return bringer != null && Friends.areFriends(player.getServer(), bringer, player.getUUID());
    }

    /**
     * The nearest pillar top to where the body went over, skipping a pillar that has been built
     * over so nobody is dropped into their own wall. The arrival pillar is the last resort.
     */
    private static Vec3 safePillar(ServerLevel level, double x, double z) {
        int baseX = Mth.floor(x);
        int baseZ = Mth.floor(z);
        for (int radius = 0; radius <= SAFE_PILLAR_SEARCH; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    int px = baseX + dx;
                    int pz = baseZ + dz;
                    if (!KamuiChunkGenerator.isPlatform(px, pz)) {
                        continue;
                    }
                    Vec3 spot = KamuiJutsuAbility.safeStandingSpot(level, px + 0.5d,
                            KamuiChunkGenerator.surfaceY(px, pz), pz + 0.5d);
                    // A column whose only floor is a dug-out hole below the catch line would be
                    // "rescued" into the same fall again on the next tick; such a spot is not a
                    // landing spot at all.
                    if (spot != null && spot.y > VOID_CATCH_Y) {
                        return spot;
                    }
                }
            }
        }
        Vec3 home = KamuiJutsuAbility.defaultArrival(level);
        if (home.y > VOID_CATCH_Y) {
            return home;
        }
        // Even the arrival column has been dug below the catch line. The bare surface constant is
        // at least above it; the body may fall again, but a retry is far better than a spot that is
        // caught again the very next tick.
        return KamuiJutsuAbility.CASTER_ARRIVAL;
    }

    /**
     * The pocket has no wildlife, no monsters and no ore: it is a flat bedrock plane in the void,
     * and the only things in it are the ones a caster brought.
     *
     * <p>1.20.1 has no {@code LivingSpawnEvent.CheckSpawn} any more; the position gate of the mob
     * spawn flow is {@link MobSpawnEvent.PositionCheck}.</p>
     */
    @SubscribeEvent
    public static void onPositionCheck(MobSpawnEvent.PositionCheck event) {
        if (event.getResult() != Event.Result.DEFAULT) {
            return;
        }
        if (event.getLevel() instanceof ServerLevel level
                && level.dimension().equals(KamuiJutsuAbility.KAMUI_DIMENSION)) {
            event.setResult(Event.Result.DENY);
        }
    }

    /**
     * A dragged mob waits in the void for its turn, even with nobody else in there to keep it
     * loaded and looked at: without this it would quietly despawn after a minute and the promised
     * trip back would never happen.
     */
    @SubscribeEvent
    public static void onAllowDespawn(MobSpawnEvent.AllowDespawn event) {
        if (event.getResult() != Event.Result.DEFAULT) {
            return;
        }
        if (KamuiJutsuAbility.banishTicksLeft(event.getEntity()) >= 0) {
            event.setResult(Event.Result.DENY);
        }
    }

    /**
     * While the phasing stance is up the caster is half inside their own pocket, and nothing that
     * hits them is really touching them: damage is refused outright.
     *
     * <p>Run at the highest priority so it happens before anything that reacts to being hurt, so a
     * blow that was never going to land is not reacted to at all.</p>
     *
     * <p>The ways out of the world are left alone: {@code /kill}, the void below the platforms and
     * starvation still work, so phasing cannot be used to sit out a fight forever or to ignore the
     * rules of the game.</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypes.STARVE)) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (!KamuiPhaseAbility.isActive(ninjaData)) {
                return;
            }
            // The phase lives on the eye: with the Sharingan closed the body is solid again.
            if (!SharinganAbility.isActive(ninjaData)) {
                // Closing the eye ends the stance exactly as the time limit does. The registry entry
                // is only null before registration; the guard keeps a refused hit a refusal instead
                // of an NPE inside the damage pipeline.
                Ability phase = NarutoAbilities.KAMUI_PHASING.get();
                if (phase != null) {
                    ToggleState.deactivate(player, ninjaData, phase);
                }
                return;
            }
            event.setCanceled(true);
        });
    }
}
