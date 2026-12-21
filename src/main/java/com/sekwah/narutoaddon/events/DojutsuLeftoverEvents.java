package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.BlackRodAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * The consequences that outlive the cast of the dojutsu techniques in this block: a rod that keeps
 * holding a body's chakra, and the glow that shows it.
 *
 * <p>Every one of these is a mark first and an effect second. The techniques write a tag and walk
 * away; this class reads it on the next relevant tick and does the work. That keeps the ability
 * classes small, keeps the server the only authority for anything that changes a body, and means a
 * mark written just before a crash still means something when the world comes back.</p>
 *
 * <p>The rod drain and glow run on the server side only, at the default event priority. The phase
 * flags of the Kamui techniques live in {@link PhasingSyncEvents}, not here.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DojutsuLeftoverEvents {

    /** How often a body is tested against the rods around it, in ticks. */
    private static final int ROD_INTERVAL = 5;

    /** The glow a rod puts on a nearby ninja, refreshed rather than permanent. */
    private static final int ROD_GLOW_TICKS = 40;

    /** How long a rod keeps natural regeneration switched off after the last refresh. */
    private static final int ROD_REGEN_DELAY = 40;

    private DojutsuLeftoverEvents() {
    }

    /** @return whether the black-rod drain mark is still burning chakra on this body. */
    public static boolean isChakraDraining(Player player) {
        if (player == null) {
            return false;
        }
        CompoundTag drain = player.getPersistentData();
        if (!drain.contains("narutomod:black_rod_drain_until")) {
            return false;
        }
        long until = drain.getLong("narutomod:black_rod_drain_until");
        return until > player.level().getGameTime() && player.isAlive();
    }

    /**
     * @return whether a rod of the outer path owned by another ninja currently stands within its
     *         suppression radius of this body, pinning the pool's natural regeneration back.
     */
    public static boolean isSuppressedByRod(Player player) {
        if (player == null) {
            return false;
        }
        List<Display.ItemDisplay> rods = player.level().getEntitiesOfClass(Display.ItemDisplay.class,
                player.getBoundingBox().inflate(BlackRodAbility.SUPPRESSION_RADIUS_MAX), BlackRodAbility::isRod);
        for (Display.ItemDisplay rod : rods) {
            CompoundTag data = rod.getPersistentData();
            if (!data.hasUUID(BlackRodAbility.OWNER_TAG)) {
                continue;
            }
            Player owner = rod.level().getPlayerByUUID(data.getUUID(BlackRodAbility.OWNER_TAG));
            INinjaData ownerData = owner == null
                    ? null
                    : owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
            double radius = BlackRodAbility.suppressionRadius(ownerData);
            if (rod.distanceToSqr(player) <= radius * radius) {
                return true;
            }
        }
        return false;
    }

    /**
     * A rod of the outer path holds the chakra of every ninja standing near it still: regeneration is
     * pushed back every few ticks, and the eye that planted the rod can see the bodies it caught.
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        // A body pierced by the rod of the outer path loses its chakra slowly until the mark
        // expires: half a point a second, and the regeneration delay keeps the pool from refilling.
        CompoundTag drain = player.getPersistentData();
        if (drain.contains("narutomod:black_rod_drain_until")) {
            if (!isChakraDraining(player)) {
                drain.remove("narutomod:black_rod_drain_until");
                drain.remove("narutomod:black_rod_drain_caster");
            } else {
                player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                        .ifPresent(data -> data.useChakra(0.025f, 20));
            }
        }
        if (player.tickCount % ROD_INTERVAL != 0) {
            return;
        }
        if (!isSuppressedByRod(player)) {
            return;
        }
        player.addEffect(new MobEffectInstance(MobEffects.GLOWING, ROD_GLOW_TICKS, 0, false, false));
        // Zero is spent: only the regeneration delay is wanted, and this is the public way to set it.
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .ifPresent(data -> data.useChakra(0.0f, ROD_REGEN_DELAY));
    }

}
