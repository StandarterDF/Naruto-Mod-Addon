package com.sekwah.narutoaddon.events;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.jutsus.RotationAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE;

/**
 * Kaiten (Rotation) projectile cancellation: a projectile entering the dome of a player who is
 * currently channeling Rotation is cancelled and discarded.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = FORGE)
public final class RotationEvents {

    /** Chakra a copy pays from its own pool to turn one projectile out of its small dome. */
    private static final float CLONE_SPIN_COST = 6.0f;

    /** Per-copy game-time tag and cooldown, so a squad does not all spin on one arrow. */
    private static final String CLONE_SPIN_READY_TAG = "narutoaddon:clone_rotation_ready";
    private static final int CLONE_SPIN_COOLDOWN = 20;

    private RotationEvents() {
    }

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (projectile.level().isClientSide) {
            return;
        }
        if (!(projectile.level() instanceof ServerLevel level)) {
            return;
        }

        Vec3 pos = projectile.position();
        for (Player player : level.getEntitiesOfClass(Player.class,
                projectile.getBoundingBox().inflate(3.0d))) {
            if (player.distanceToSqr(pos) > 9.0d) {
                continue;
            }
            if (!RotationAbility.isActive(player)) {
                continue;
            }
            // The caster's own shots are not turned away by their own dome.
            if (projectile.getOwner() == player) {
                continue;
            }
            event.setCanceled(true);
            projectile.discard();
            return;
        }

        // A Byakugan copy that has learned Rotation spins a small dome of its own to turn a hostile
        // projectile aside, paying from its own chakra pool. The dome is the same three-block reach
        // as the caster's, with a short per-copy cooldown so an entire squad does not spin at once.
        long now = level.getGameTime();
        for (ShadowCloneEntity clone : level.getEntitiesOfClass(ShadowCloneEntity.class,
                projectile.getBoundingBox().inflate(3.0d))) {
            if (clone.isMeditating() || clone.distanceToSqr(pos) > 9.0d) {
                continue;
            }
            var owner = clone.getOwner();
            if (owner == null) {
                continue;
            }
            var shooter = projectile.getOwner();
            if (shooter == owner) {
                continue;
            }
            if (shooter instanceof LivingEntity shooterLiving && Friends.isOwnSide(owner, shooterLiving)) {
                continue;
            }
            var data = CloneModes.dataOf(clone);
            if (data == null || !ByakuganAbility.isActive(data)
                    || !AbilityUnlocks.isUnlocked(data, RotationAbility.ID)) {
                continue;
            }
            if (clone.getPersistentData().getLong(CLONE_SPIN_READY_TAG) > now) {
                continue;
            }
            float cost = Mastery.cost(data, NarutoAbilities.ROTATION.get(), CLONE_SPIN_COST);
            if (!clone.useCloneChakra(cost)) {
                continue;
            }
            clone.getPersistentData().putLong(CLONE_SPIN_READY_TAG, now + CLONE_SPIN_COOLDOWN);
            event.setCanceled(true);
            projectile.discard();
            level.sendParticles(ParticleTypes.ENCHANTED_HIT,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    10, 0.4d, 0.4d, 0.4d, 0.02d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.6f, 1.3f);
            WorkerTrace.event(clone, "ROTATION", "blocked=projectile cost=" + CLONE_SPIN_COST);
            return;
        }
    }

    /**
     * Carries stored debuffs from a Rotation tap onto the next melee target.
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        // Turn-away: a channeling defender flings melee attackers out of the dome.
        if (event.getEntity() instanceof Player defender
                && !defender.level().isClientSide
                && RotationAbility.isActive(defender)) {
            Entity attackerEntity = event.getSource().getDirectEntity();
            if (attackerEntity instanceof LivingEntity attacker
                    && attacker != defender
                    && !Friends.isOwnSide(defender, attacker)
                    && attacker.distanceToSqr(defender) <= 16.0d) {
                INinjaData data = defender.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
                if (data != null && data.getChakra() >= RotationAbility.TURN_AWAY_COST) {
                    data.useChakra(RotationAbility.TURN_AWAY_COST, 20);
                    event.setCanceled(true);
                    Vec3 away = attacker.position().subtract(defender.position());
                    if (away.lengthSqr() < 1.0E-6d) {
                        away = defender.getLookAngle().reverse();
                    }
                    away = away.normalize().scale(0.8d);
                    attacker.push(away.x, 0.25d, away.z);
                    attacker.hurtMarked = true;
                    if (defender.level() instanceof ServerLevel level) {
                        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT,
                                defender.getX(), defender.getY() + defender.getBbHeight() * 0.5d, defender.getZ(),
                                10, 0.4d, 0.4d, 0.4d, 0.02d);
                        level.playSound(null, defender.getX(), defender.getY(), defender.getZ(),
                                net.minecraft.sounds.SoundEvents.SHIELD_BLOCK,
                                net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 1.3f);
                    }
                    return;
                }
            }
        }

        // Carries stored debuffs from a Rotation tap onto the next melee target.
        if (!(event.getSource().getDirectEntity() instanceof Player attacker)) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target == attacker) {
            return;
        }
        if (!RotationAbility.hasPending(attacker)) {
            return;
        }
        if (Friends.isOwnSide(attacker, target)) {
            return;
        }
        RotationAbility.transferPending(attacker, target);
    }
}