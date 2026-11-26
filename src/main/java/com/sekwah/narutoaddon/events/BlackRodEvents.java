package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.BlackRodThrowAbility;
import com.sekwah.narutoaddon.friends.Friends;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * The black rod's aftermath: a pinned body cannot move, and killing it while the rod still holds
 * spreads the withering through everything standing around it.
 *
 * <p>Both halves live here rather than in the ability because the ability is over the moment the rod
 * leaves the hand; a mixin cancels pinned {@code aiStep} before movement and re-applies the anchor
 * at the tail, while the burst has to happen on a death the ability never sees.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlackRodEvents {

    /** Radius of the withering burst, in blocks. */
    private static final double BURST_RADIUS = 10.0d;

    /** How long the burst's wither lasts, in ticks. */
    private static final int BURST_WITHER_TICKS = 200;

    /** Amplifier of the burst's wither (1 = wither II). */
    private static final int BURST_WITHER_AMPLIFIER = 1;

    private BlackRodEvents() {
    }

    /** @return whether the body currently has a valid black-rod pin in this dimension. */
    public static boolean isPinned(LivingEntity entity) {
        if (entity.level().isClientSide()) {
            return false;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(BlackRodThrowAbility.PIN_UNTIL_KEY)) {
            return false;
        }
        long until = data.getLong(BlackRodThrowAbility.PIN_UNTIL_KEY);
        String dimension = data.getString(BlackRodThrowAbility.PIN_DIMENSION_KEY);
        return entity.level().getGameTime() < until
                && entity.level().dimension().location().toString().equals(dimension);
    }

    /**
     * Re-applies the pin after vanilla movement has run.
     *
     * <p>Called from {@code BlackRodPinMixin} at the tail of {@code LivingEntity#tick}. Zeroing
     * velocity in a pre-tick event is too early: spiders and other climbers move inside their own
     * {@code aiStep/travel} afterwards. The anchor cancels horizontal motion and climbing, while a
     * body that is still falling may move downward until it reaches the ground.</p>
     */
    public static void enforcePin(LivingEntity entity) {
        if (entity.level().isClientSide()) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(BlackRodThrowAbility.PIN_UNTIL_KEY)) {
            return;
        }
        long until = data.getLong(BlackRodThrowAbility.PIN_UNTIL_KEY);
        String dimension = data.getString(BlackRodThrowAbility.PIN_DIMENSION_KEY);
        if (entity.level().getGameTime() >= until
                || !entity.level().dimension().location().toString().equals(dimension)) {
            clearPin(data);
            return;
        }
        double x = data.getDouble(BlackRodThrowAbility.PIN_X_KEY);
        double y = data.getDouble(BlackRodThrowAbility.PIN_Y_KEY);
        double z = data.getDouble(BlackRodThrowAbility.PIN_Z_KEY);
        // Falling is allowed, climbing and knockback are not. Once the body is lower, that lower
        // position becomes the anchor, so gravity can settle it onto the block below.
        if (entity.getY() < y) {
            y = entity.getY();
            data.putDouble(BlackRodThrowAbility.PIN_Y_KEY, y);
        }
        entity.setPos(x, y, z);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.hurtMarked = true;
        entity.setNoGravity(false);
        if (entity.tickCount % 10 == 0 && entity.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SMOKE, x,
                    y + entity.getBbHeight() * 0.5d, z,
                    3, 0.25d, 0.25d, 0.25d, 0.01d);
        }
    }

    /** Removes every persistent part of a finished or invalid pin. */
    public static void clearPin(CompoundTag data) {
        data.remove(BlackRodThrowAbility.PIN_UNTIL_KEY);
        data.remove(BlackRodThrowAbility.PIN_OWNER_KEY);
        data.remove(BlackRodThrowAbility.PIN_X_KEY);
        data.remove(BlackRodThrowAbility.PIN_Y_KEY);
        data.remove(BlackRodThrowAbility.PIN_Z_KEY);
        data.remove(BlackRodThrowAbility.PIN_DIMENSION_KEY);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        CompoundTag data = victim.getPersistentData();
        if (!data.contains(BlackRodThrowAbility.PIN_UNTIL_KEY)) {
            return;
        }
        long until = data.getLong(BlackRodThrowAbility.PIN_UNTIL_KEY);
        boolean stillPinned = victim.level().getGameTime() < until;
        UUID ownerId = data.contains(BlackRodThrowAbility.PIN_OWNER_KEY)
                ? data.getUUID(BlackRodThrowAbility.PIN_OWNER_KEY) : null;
        clearPin(data);
        if (!stillPinned || !(victim.level() instanceof ServerLevel level)) {
            return;
        }
        Player owner = ownerId == null || level.getServer() == null
                ? null : level.getServer().getPlayerList().getPlayer(ownerId);
        AABB area = victim.getBoundingBox().inflate(BURST_RADIUS);
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (other == victim || other == owner || !other.isAlive()) {
                continue;
            }
            if (other instanceof Player player && (player.isCreative() || player.isSpectator())) {
                continue;
            }
            if (owner != null && Friends.isOwnSide(owner, other)) {
                continue;
            }
            other.addEffect(new MobEffectInstance(MobEffects.WITHER, BURST_WITHER_TICKS,
                    BURST_WITHER_AMPLIFIER));
        }
        level.sendParticles(ParticleTypes.SQUID_INK, victim.getX(),
                victim.getY() + victim.getBbHeight() * 0.5d, victim.getZ(),
                60, BURST_RADIUS * 0.5d, 1.5d, BURST_RADIUS * 0.5d, 0.05d);
    }
}
