package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.CloneMindTransfer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Event hooks for the rare Yamanaka clone class: a blow on the frozen copy body ejects the mind,
 * the worn mob never turns on the caster's side, and losing either body ends the possession.
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CloneMindTransferEvents {

    private CloneMindTransferEvents() {
    }

    @SubscribeEvent
    public static void onCloneHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (event.getEntity() instanceof ShadowCloneEntity clone && !clone.level().isClientSide
                && CloneMindTransfer.isPossessing(clone)) {
            // The frozen body is the anchor: any blow on it snaps the mind back before damage lands.
            CloneMindTransfer.releaseFromHit(clone);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (event.getEntity() instanceof ShadowCloneEntity clone) {
            CloneMindTransfer.releaseOnDeath(clone);
        } else if (event.getEntity() instanceof Mob mob) {
            CloneMindTransfer.onPossessedMobDeath(mob);
        }
    }

    /** A possessed mob must never acquire the caster, a friendly player or another clone as a target. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTargetChange(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) {
            return;
        }
        LivingEntity chosen = event.getNewTarget();
        if (chosen == null) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        UUID cloneId = parseUuid(data.getString(CloneMindTransfer.POSSESSED_BY_TAG));
        if (cloneId == null) {
            return;
        }
        if (!(mob.level() instanceof ServerLevel level)
                || !(level.getEntity(cloneId) instanceof ShadowCloneEntity clone)
                || !CloneMindTransfer.isPossessing(clone)) {
            // Stale mark from a vanished clone: clear it and let the mob live its own life again.
            data.remove(CloneMindTransfer.POSSESSED_BY_TAG);
            return;
        }
        Player owner = clone.getOwner();
        if (chosen == clone || chosen == owner
                || (owner != null && Friends.isOwnSide(owner, chosen))) {
            event.setCanceled(true);
            event.setNewTarget(null);
        }
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
