package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.jutsus.IzanagiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KotoamatsukamiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * The two Sharingan techniques that write their effect on a body instead of finishing it there.
 *
 * <p>Izanagi rewrites the caster's own death and Kotoamatsukami plants a belief about who is a
 * friend. Neither can be a single moment's work: the first has to answer a blow that has not been
 * thrown yet, and the second has to survive the creature walking out of the loaded chunks and back.
 * So each cast writes only a timestamp - and, where it matters, the author's UUID - into the
 * persistent data of the body it affects.</p>
 *
 * <p>That is deliberately not a field holding an {@link Entity} or a {@link Player}: a reference
 * would be stale the moment the target relogs, changes dimension or dies, would keep a chunk of the
 * world in memory for as long as the mark lasts, and would not exist at all on the other side of a
 * server restart. A mark in persistent data is just two numbers in data the target already carries,
 * so it survives everything the body survives and dies with it. Every consequence is enforced here,
 * on the server; the abilities never act after the cast, they only sign the mark and show it once.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID)
public final class SharinganIllusionEvents {

    /** The longest the burnt-out eye can be held shut, whatever the mark says. */
    private static final int MAX_BLIND_TICKS = 900;

    /** What is left of the caster after Izanagi refuses a killing blow. */
    private static final float IZANAGI_REMAINS = 0.4f;

    private SharinganIllusionEvents() {
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        CompoundTag data = victim.getPersistentData();
        long now = victim.level().getGameTime();

        // A refused blow is not a blow at all: nothing after this point should treat it as one.
        if (refuseDeath(event, victim, data, now)) {
            return;
        }
        breakBelief(event, data, now);
    }

    /**
     * Izanagi: a blow that would have finished the caster is not allowed to have happened.
     *
     * <p>The mark is spent in the same breath it is read, so one cast can only refuse one death and
     * a body cannot be kept alive by a mark that has already done its work. The blindness that
     * follows is the price of the rewrite and lasts a fixed forty-five seconds.</p>
     *
     * @return whether the blow was refused, in which case the rest of the hurt handling is moot.
     */
    private static boolean refuseDeath(LivingHurtEvent event, LivingEntity victim, CompoundTag data, long now) {
        if (!data.getBoolean(IzanagiAbility.ARMED_TAG)) {
            return false;
        }
        // The mark lives on the eye: a Sharingan that is no longer open cannot refuse anything, and
        // a stale mark is dropped here in case the eye ended without its own cleanup.
        if (victim instanceof Player player) {
            INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                    .resolve().orElse(null);
            if (!SharinganAbility.isActive(ninjaData)) {
                data.remove(IzanagiAbility.ARMED_TAG);
                return false;
            }
        }
        if (event.getAmount() < victim.getHealth()) {
            return false;
        }

        event.setCanceled(true);
        data.remove(IzanagiAbility.ARMED_TAG);
        victim.setHealth(Math.min(victim.getMaxHealth(), victim.getMaxHealth() * IZANAGI_REMAINS));

        victim.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, MAX_BLIND_TICKS, 0, false, true));
        return true;
    }

    /**
     * Kotoamatsukami: the belief is not broken by the caster's blows.
     *
     * <p>Once planted, the creature treats the caster as a full ally for the whole duration, even
     * if the caster strikes it. Only expired marks are cleaned up here; the illusion holds until
     * {@link KotoamatsukamiAbility#UNTIL_TAG} runs out.</p>
     */
    private static void breakBelief(LivingHurtEvent event, CompoundTag data, long now) {
        if (!data.contains(KotoamatsukamiAbility.UNTIL_TAG)) {
            return;
        }
        if (data.getLong(KotoamatsukamiAbility.UNTIL_TAG) <= now) {
            data.remove(KotoamatsukamiAbility.UNTIL_TAG);
            data.remove(KotoamatsukamiAbility.SOURCE_TAG);
            return;
        }
    }

    /**
     * The creature refuses to take the caster for an enemy while the belief lasts.
     *
     * <p>The target change is cancelled outright and the new target cleared, so neither the AI nor
     * a queued goal can commit to the caster. Other targets are left alone: the illusion is about
     * one person only.</p>
     */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void onTargetChange(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) {
            return;
        }
        LivingEntity chosen = event.getNewTarget();
        if (chosen == null) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        long now = mob.level().getGameTime();
        if (data.getLong(KotoamatsukamiAbility.UNTIL_TAG) <= now) {
            return;
        }
        if (data.getString(KotoamatsukamiAbility.SOURCE_TAG).equals(chosen.getStringUUID())) {
            event.setCanceled(true);
            event.setNewTarget(null);
        }
    }

    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        Entity attackerEntity = event.getSource().getEntity();
        if (!(attackerEntity instanceof Mob attacker)) {
            return;
        }
        CompoundTag data = attacker.getPersistentData();
        long now = attacker.level().getGameTime();
        if (data.getLong(KotoamatsukamiAbility.UNTIL_TAG) <= now) {
            return;
        }
        if (data.getString(KotoamatsukamiAbility.SOURCE_TAG).equals(victim.getStringUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onKotoLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !(entity instanceof Mob mob)) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        long now = mob.level().getGameTime();
        if (data.getLong(KotoamatsukamiAbility.UNTIL_TAG) <= now) {
            return;
        }
        String source = data.getString(KotoamatsukamiAbility.SOURCE_TAG);
        if (source.isEmpty()) {
            return;
        }
        UUID sourceUuid;
        try {
            sourceUuid = UUID.fromString(source);
        } catch (IllegalArgumentException ignored) {
            return;
        }
        if (!(mob.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        Player caster = serverLevel.getServer().getPlayerList().getPlayer(sourceUuid);
        if (caster == null) {
            return;
        }
        if (mob.getLastHurtByMob() == caster) {
            mob.setLastHurtByMob(null);
        }
        LivingEntity currentTarget = mob.getTarget();
        if (currentTarget != null && sourceUuid.equals(currentTarget.getUUID())) {
            mob.setTarget(null);
        }
        if (mob instanceof Warden warden) {
            warden.clearAnger(caster);
        }
        if (mob instanceof net.minecraft.world.entity.NeutralMob neutral
                && caster.getUUID().equals(neutral.getPersistentAngerTarget())) {
            neutral.stopBeingAngry();
        }
        // The charmed body fights for the caster: every second it is pointed at the nearest enemy
        // of the caster, and if it wanders too far it follows its new master.
        if (mob.tickCount % 20 == 0) {
            LivingEntity enemy = nearestEnemyOf(caster, mob);
            if (enemy != null) {
                mob.setTarget(enemy);
            }
        }
        if (mob.distanceToSqr(caster) > 100.0d) {
            mob.getNavigation().moveTo(caster, 1.0d);
        }
        if (mob.tickCount % 10 == 0) {
            serverLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH,
                    mob.getX(), mob.getY() + mob.getBbHeight() + 0.3d, mob.getZ(),
                    3, 0.3d, 0.2d, 0.3d, 0.0d);
        }
    }

    /** Nearest body the caster is fighting, skipping the caster, their friends and other charmed mobs. */
    private static LivingEntity nearestEnemyOf(Player caster, Mob charmed) {
        LivingEntity best = null;
        double bestDistance = 16.0d * 16.0d;
        for (LivingEntity candidate : caster.level().getEntitiesOfClass(LivingEntity.class,
                caster.getBoundingBox().inflate(16.0d))) {
            if (candidate == caster || candidate == charmed || !candidate.isAlive()
                    || candidate.isSpectator()) {
                continue;
            }
            if (candidate instanceof Player other && (other.isCreative() || other.isSpectator())) {
                continue;
            }
            if (candidate.isAlliedTo(caster) || com.sekwah.narutoaddon.friends.Friends.areFriends(caster, candidate)) {
                continue;
            }
            if (candidate instanceof com.sekwah.narutoaddon.entity.ShadowCloneEntity clone
                    && clone.isOwnedBy(caster)) {
                continue;
            }
            // Do not order one charmed body to attack another.
            if (candidate instanceof Mob otherMob
                    && otherMob.getPersistentData().getLong(KotoamatsukamiAbility.UNTIL_TAG)
                    > caster.level().getGameTime()) {
                continue;
            }
            double distance = candidate.distanceToSqr(caster);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }
}
