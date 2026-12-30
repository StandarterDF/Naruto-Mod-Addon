package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.ShadowGrabAbility;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.MobArts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Gives a shadow-held body its own mind back when the hold expires, drives the release handoff
 * window, and keeps handoff holder clones alive only while their hold lasts.
 *
 * <p>The caster's channel normally releases the mark, but a caster who logs out, dies or is
 * disconnected mid-hold leaves it behind. The mark carries its own deadline, so a single tick hook
 * is enough to clean up every victim without any list of holds to keep.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShadowGrabEvents {

    private ShadowGrabEvents() {
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity().level().isClientSide
                || !(event.getEntity().level() instanceof ServerLevel level)) {
            return;
        }
        LivingEntity entity = event.getEntity();
        long now = level.getGameTime();
        if (entity instanceof ShadowCloneEntity clone && clone.isShadowHolder()) {
            ShadowGrabAbility.tickHolderClone(clone, level, now);
        }
        if (entity instanceof Player player) {
            ShadowGrabAbility.tickPlayerWindow(player, level, now);
        }
        CompoundTag data = entity.getPersistentData();
        if (data.contains(ShadowGrabAbility.UNTIL_TAG)
                && data.getLong(ShadowGrabAbility.UNTIL_TAG) <= now) {
            ShadowGrabAbility.releaseHold(entity, level);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        if (entity instanceof ShadowCloneEntity clone && clone.isShadowHolder()) {
            ShadowGrabAbility.releaseHolderTarget(clone);
        }
        if (entity.getPersistentData().contains(ShadowGrabAbility.UNTIL_TAG)) {
            ShadowGrabAbility.releaseHold(entity, level);
        }
        // A mob struck down mid-hold frees the body it was holding.
        CompoundTag data = entity.getPersistentData();
        String mobTarget = data.getString(MobArts.TAG_MOB_SHADOW_TARGET);
        if (!mobTarget.isEmpty()) {
            data.remove(MobArts.TAG_MOB_SHADOW_TARGET);
            try {
                Entity found = level.getEntity(UUID.fromString(mobTarget));
                if (found instanceof LivingEntity target
                        && entity.getStringUUID().equals(
                        target.getPersistentData().getString(ShadowGrabAbility.SOURCE_TAG))) {
                    ShadowGrabAbility.releaseHold(target, level);
                }
            } catch (IllegalArgumentException ignored) {
                // The held body is already gone.
            }
        }
    }

    /** True while the body is bound by any shadow-grab source. */
    public static boolean isShadowHeld(LivingEntity entity) {
        if (entity.level().isClientSide) {
            return false;
        }
        CompoundTag data = entity.getPersistentData();
        return data.contains(ShadowGrabAbility.UNTIL_TAG)
                && entity.level().getGameTime() < data.getLong(ShadowGrabAbility.UNTIL_TAG);
    }

    /**
     * Re-applies the anchor after vanilla movement for a held player. Mobs are stopped by their
     * AI flag; players are client-authoritative, so the server has to put them back each tick.
     */
    public static void enforceShadowHold(LivingEntity entity) {
        if (entity.level().isClientSide || !(entity instanceof Player)
                || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(ShadowGrabAbility.UNTIL_TAG)) {
            return;
        }
        long now = level.getGameTime();
        if (now >= data.getLong(ShadowGrabAbility.UNTIL_TAG)) {
            ShadowGrabAbility.releaseHold(entity, level);
            return;
        }
        if (!data.contains(ShadowGrabAbility.ANCHOR_X_TAG)) {
            return;
        }
        String dimension = level.dimension().location().toString();
        if (!dimension.equals(data.getString(ShadowGrabAbility.ANCHOR_DIM_TAG))) {
            ShadowGrabAbility.releaseHold(entity, level);
            return;
        }
        double x = data.getDouble(ShadowGrabAbility.ANCHOR_X_TAG);
        double y = data.getDouble(ShadowGrabAbility.ANCHOR_Y_TAG);
        double z = data.getDouble(ShadowGrabAbility.ANCHOR_Z_TAG);
        entity.setPos(x, y, z);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.hurtMarked = true;
        entity.fallDistance = 0.0f;
    }
}
