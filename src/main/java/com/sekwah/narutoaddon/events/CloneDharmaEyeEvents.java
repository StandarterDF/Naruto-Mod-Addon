package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.CloneSelfArts;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

/**
 * The Dharma Eye shrinking an incoming projectile out of the air before it reaches a copy.
 *
 * <p>Sukunahikona is the eye's answer to anything flying at its bearer: the copy compresses the
 * shot to nothing in a wisp of smoke. A copy can do it once every three seconds, paying four of
 * its own chakra while keeping the self-arts' reserve, and only against shots from outside the
 * caster's side - an ally's arrow, the caster's own or the copy's own shot passes untouched.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CloneDharmaEyeEvents {

    private static final String COMPRESS_READY_TAG = "narutoaddon:clone_dharma_compress_ready";
    private static final int COMPRESS_COOLDOWN = 60;
    private static final float COMPRESS_COST = 4.0f;

    private CloneDharmaEyeEvents() {
    }

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (!(projectile.level() instanceof ServerLevel level)) {
            return;
        }
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof ShadowCloneEntity clone)) {
            return;
        }
        if (!clone.isAlive() || clone.level() != level) {
            return;
        }
        Entity owner = projectile.getOwner();
        if (owner == null || owner == clone) {
            return;
        }
        Player caster = clone.getOwner();
        if (caster == null) {
            return;
        }
        if (owner == caster
                || (owner instanceof LivingEntity living && Friends.isOwnSide(caster, living))
                || (owner instanceof ShadowCloneEntity other && other.isOwnedBy(caster))) {
            return;
        }
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null || !DharmaEyeAbility.isActive(data)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        long now = level.getGameTime();
        if (tag.getLong(COMPRESS_READY_TAG) > now) {
            return;
        }
        if (!CloneSelfArts.canSpend(clone, COMPRESS_COST)
                || !clone.useCloneChakra(COMPRESS_COST)) {
            return;
        }
        tag.putLong(COMPRESS_READY_TAG, now + COMPRESS_COOLDOWN);
        event.setCanceled(true);
        projectile.discard();
        level.sendParticles(ParticleTypes.ENCHANT, projectile.getX(), projectile.getY(),
                projectile.getZ(), 10, 0.2d, 0.2d, 0.2d, 0.02d);
        level.sendParticles(ParticleTypes.SMOKE, projectile.getX(), projectile.getY(),
                projectile.getZ(), 8, 0.2d, 0.2d, 0.2d, 0.01d);
        level.sendParticles(ParticleTypes.CRIT, projectile.getX(), projectile.getY(),
                projectile.getZ(), 6, 0.2d, 0.2d, 0.2d, 0.05d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.55f, 1.4f);
        WorkerTrace.event(clone, "DHARMA_COMPRESS",
                "projectile=" + projectile.getType().toString()
                        + " cost=" + String.format(Locale.ROOT, "%.1f", COMPRESS_COST));
    }
}
