package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PalmLanceAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Carries the Palm Lance dash: the cast only gives the caster a velocity, and this handler keeps
 * that speed for the few ticks of the flight, strikes what the body passes and stops at a wall.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PalmLanceEvents {

    private PalmLanceEvents() {
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        CompoundTag tag = player.getPersistentData();
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (tag.contains(PalmLanceAbility.DASH_INVULN_UNTIL)
                && level.getGameTime() > tag.getLong(PalmLanceAbility.DASH_INVULN_UNTIL)) {
            tag.remove(PalmLanceAbility.DASH_INVULN_UNTIL);
        }
        if (!tag.contains(PalmLanceAbility.DASH_DISTANCE)) {
            return;
        }
        double distance = tag.getDouble(PalmLanceAbility.DASH_DISTANCE);
        double travelled = tag.getDouble(PalmLanceAbility.DASH_TRAVELLED);
        double remaining = distance - travelled;
        if (remaining <= 0.05d) {
            clear(player);
            return;
        }
        double step = Math.min(PalmLanceAbility.DASH_SPEED, remaining);
        Vec3 direction = new Vec3(tag.getDouble(PalmLanceAbility.DASH_DIR_X), 0.0d,
                tag.getDouble(PalmLanceAbility.DASH_DIR_Z));
        if (direction.lengthSqr() < 1.0E-6d) {
            clear(player);
            return;
        }
        direction = direction.normalize();

        // The step can be several blocks long, so the wall is looked for in half-block substeps:
        // one long box test can pass straight through a one-block wall.
        int substeps = (int) Math.ceil(step / 0.5d);
        for (int i = 1; i <= substeps; i++) {
            double reach = Math.min(i * 0.5d, step);
            net.minecraft.world.phys.AABB ahead = player.getBoundingBox().move(
                    direction.x * reach, 0.0d, direction.z * reach);
            if (!level.noCollision(player, ahead)) {
                player.setDeltaMovement(0.0d, player.getDeltaMovement().y, 0.0d);
                player.hurtMarked = true;
                clear(player);
                return;
            }
        }

        // Keeping the speed set here rather than letting drag eat it is what makes the flight even.
        player.setDeltaMovement(direction.x * step, player.getDeltaMovement().y,
                direction.z * step);
        player.hurtMarked = true;
        player.fallDistance = 0.0f;
        tag.putDouble(PalmLanceAbility.DASH_TRAVELLED, travelled + step);

        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        float damage = ByakuganAbility.masteredDamage(data, NarutoAbilities.PALM_LANCE.get(),
                PalmLanceAbility.DAMAGE);
        // The body crosses several blocks in one tick, so the blow is taken along the whole
        // segment of this tick's flight, not only in the box around the caster.
        net.minecraft.world.phys.AABB sweep = player.getBoundingBox()
                .expandTowards(direction.x * step, 0.0d, direction.z * step)
                .inflate(PalmLanceAbility.STRIKE_RADIUS);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, sweep,
                entity -> canStrike(player, entity))) {
            target.hurt(player.damageSources().playerAttack(player), damage);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    PalmLanceAbility.SLOW_TICKS, 0, false, true));
            target.hurtMarked = true;
        }

        double midY = player.getY() + player.getBbHeight() * 0.5d;
        for (int i = 0; i < 4; i++) {
            double back = i * 0.8d;
            level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    player.getX() - direction.x * back, midY, player.getZ() - direction.z * back,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
        level.sendParticles(ParticleTypes.CLOUD, player.getX(), midY, player.getZ(),
                2, 0.15d, 0.15d, 0.15d, 0.0d);
    }

    /** The dash window is half a second of untouchability: nothing lands while it runs. */
    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        CompoundTag tag = player.getPersistentData();
        if (!tag.contains(PalmLanceAbility.DASH_INVULN_UNTIL)) {
            return;
        }
        if (player.level().getGameTime() > tag.getLong(PalmLanceAbility.DASH_INVULN_UNTIL)) {
            return;
        }
        event.setCanceled(true);
    }

    private static void clear(Player player) {
        CompoundTag tag = player.getPersistentData();
        tag.remove(PalmLanceAbility.DASH_DISTANCE);
        tag.remove(PalmLanceAbility.DASH_TRAVELLED);
        tag.remove(PalmLanceAbility.DASH_DIR_X);
        tag.remove(PalmLanceAbility.DASH_DIR_Z);
    }

    private static boolean canStrike(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || target.isSpectator() || !target.isAlive()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !target.isAlliedTo(caster) && !Friends.areFriends(caster, target);
    }
}