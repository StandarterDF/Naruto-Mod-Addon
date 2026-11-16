package com.sekwah.narutoaddon.events;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import com.sekwah.narutoaddon.abilities.jutsus.RotationAbility;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.server.level.ServerLevel;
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