package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ProjectileReflectAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Fireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GravityCombatEvents {
    // TODO(diagnostic): remove once the "arrow bounces off the caster" report is closed.
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("narutoaddon");

    private GravityCombatEvents() {
    }

    /**
     * Diagnostic: prints how a projectile hit on a player ended. Vanilla bounces an arrow back out
     * of whatever refuses its damage ({@code AbstractArrow#onHitEntity} reverses the motion when
     * {@code hurt} returns false), so a cancelled event is exactly what "the arrow bounced off me"
     * looks like in game.
     */
    // TODO(diagnostic): remove once the "arrow bounces off the caster" report is closed.
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onProjectileAttack(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (!(event.getSource().getDirectEntity() instanceof Projectile)) {
            return;
        }
        LOGGER.info("[projdbg] attack side=server player={} canceled={} source={} amount={} toggles={}",
                player.getName().getString(), event.isCanceled(), event.getSource().getMsgId(),
                event.getAmount(), togglesOf(player));
    }

    // TODO(diagnostic): remove once the "arrow bounces off the caster" report is closed.
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onProjectileHurt(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (!(event.getSource().getDirectEntity() instanceof Projectile)) {
            return;
        }
        LOGGER.info("[projdbg] hurt side=server player={} canceled={} source={} amount={} toggles={}",
                player.getName().getString(), event.isCanceled(), event.getSource().getMsgId(),
                event.getAmount(), togglesOf(player));
    }

    private static Object togglesOf(Player player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        return ToggleState.activeToggles(data);
    }

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (!(projectile instanceof AbstractArrow)
                && !(projectile instanceof ThrownTrident)
                && !(projectile instanceof Fireball)) {
            return;
        }

        Level level = projectile.level();
        for (Player player : level.players()) {
            if (player.distanceTo(projectile) > 3.0d) {
                continue;
            }
            INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                    .resolve().orElse(null);
            boolean stance = ProjectileReflectAbility.isActive(data);
            boolean eye = TenseiganAbility.isActive(data);
            if (stance || eye) {
                // TODO(diagnostic): remove once the "arrow bounces off the caster" report is closed.
                LOGGER.info("[projdbg] reflect-check side={} player={} projectile={} stance={} eye={} toggles={}",
                        level.isClientSide, player.getName().getString(),
                        projectile.getClass().getSimpleName(), stance, eye,
                        ToggleState.activeToggles(data));
            }
            if (!stance) {
                continue;
            }
            // The stance lives on the eye: a closed Tenseigan switches the reflection off, even if
            // the toggle outlived it. Dropping the stale stance here clears both toggle sets.
            if (!eye) {
                ToggleState.deactivate(player, data, NarutoAbilities.PROJECTILE_REFLECT.get());
                continue;
            }

            event.setCanceled(true);

            Entity shooter = projectile.getOwner();
            Vec3 dir = shooter != null
                    ? shooter.position().subtract(projectile.position()).normalize()
                    : projectile.getDeltaMovement().reverse().normalize();
            projectile.setDeltaMovement(dir.scale(1.5d));
            projectile.hurtMarked = true;

            if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.ENCHANTED_HIT,
                        projectile.getX(), projectile.getY(), projectile.getZ(),
                        12, 0.3d, 0.3d, 0.3d, 0.02d);
            }
            return;
        }
    }
}
