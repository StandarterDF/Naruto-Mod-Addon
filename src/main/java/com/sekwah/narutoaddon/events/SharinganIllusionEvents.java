package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.IzanagiAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.jutsus.KotoamatsukamiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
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
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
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

        breakBelief(event, data, now);
    }

    /**
     * Izanagi reads the final number, not the raw one.
     *
     * <p>{@code LivingHurtEvent} is fired before armour, enchantments and absorption, so comparing
     * its amount with the health bar made Izanagi spend the eye on blows the body would have
     * survived anyway. {@code LivingDamageEvent} carries the amount that is actually about to be
     * taken from health; LOWEST keeps it final and lets earlier cancellations skip it.</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLethalDamageIzanagi(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (event.isCanceled() || event.getAmount() <= 0.0f
                || event.getAmount() < player.getHealth()) {
            return;
        }
        // The rewritten moment is a blow, not a command or the void: those still end the body,
        // the same way they do for the Six Paths orb totem and the Senrigan's fate.
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (refuseDeath(player, player.getPersistentData(), player.level().getGameTime())) {
            event.setCanceled(true);
        }
    }

    /**
     * Izanagi: a blow that would have finished the caster is not allowed to have happened.
     *
     * <p>The mark is spent in the same breath it is read, so one cast can only refuse one death and
     * a body cannot be kept alive by a mark that has already done its work. The blindness that
     * follows is the price of the rewrite and shortens from forty-five seconds to twenty-two and a
     * half with mastery.</p>
     *
     * @return whether the blow was refused, in which case the rest of the damage handling is moot.
     */
    private static boolean refuseDeath(LivingEntity victim, CompoundTag data, long now) {
        if (!data.getBoolean(IzanagiAbility.ARMED_TAG)) {
            return false;
        }
        INinjaData ninjaData = null;
        // The mark lives on the eye: a Sharingan that is no longer open cannot refuse anything, and
        // a stale mark is dropped here in case the eye ended without its own cleanup.
        if (victim instanceof Player player) {
            ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                    .resolve().orElse(null);
            if (!SharinganAbility.isActive(ninjaData)) {
                data.remove(IzanagiAbility.ARMED_TAG);
                return false;
            }
        }

        data.remove(IzanagiAbility.ARMED_TAG);
        victim.setHealth(Math.min(victim.getMaxHealth(), victim.getMaxHealth() * IZANAGI_REMAINS));
        if (victim instanceof Player player) {
            // Spending Izanagi burns the eye out: it slams shut and cannot be opened again until the
            // mark runs out, so the rewrite costs the caster their eye as well as their sight.
            ToggleState.deactivate(player, ninjaData, NarutoAbilities.SHARINGAN.get());
            // The rewritten moment has to be given room to exist: for thirty seconds after the blow
            // the body cannot be hurt again, so the caster can walk out of whatever killed them.
            data.putLong(IzanagiAbility.INVULNERABLE_UNTIL_TAG, now + IzanagiAbility.INVULNERABLE_TICKS);
            data.putLong(IzanagiAbility.SHARINGAN_LOCK_UNTIL_TAG,
                    now + IzanagiAbility.sharinganLockoutTicks(ninjaData));
            // The blindness is a mark of its own, not just an effect: it is re-applied every tick
            // from this timestamp, so nothing the caster drinks, casts or types can end it early.
            data.putLong(IzanagiAbility.BLIND_UNTIL_TAG, now + IzanagiAbility.blindTicks(ninjaData));
            // The rewritten moment is paid for with the eye's memory too: every practised technique
            // of the Sharingan school loses a random one to five percent of its mastery.
            Mastery.applyIzanagiDecay(ninjaData, victim.getRandom());
            player.displayClientMessage(Component.translatable("jutsu.izanagi.saved",
                            Math.round(IZANAGI_REMAINS * 100.0f))
                    .withStyle(ChatFormatting.DARK_RED), true);
        }

        victim.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,
                IzanagiAbility.blindTicks(ninjaData), 0, false, true, true));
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

    /**
     * Izanagi's shield: a body that just had its death rewritten cannot be hurt while the mark lasts.
     *
     * <p>This is not {@link net.minecraft.world.entity.Entity#setInvulnerable(boolean)} on purpose -
     * that flag is saved with the body and a relog would leave the player permanently untouchable.
     * A timestamp in persistent data can only ever run out, and it is dropped on death as well, so
     * the worst case is a shield that ends a little early, never one that never ends.</p>
     *
     * <p>Highest priority so the blow is refused before any other handler reads it as a hit.</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttackIzanagi(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        // The thirty-second shield is for blows, not for the world itself: /kill and the void
        // still end the body, exactly as they do for the one blow that was rewritten.
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        long until = data.getLong(IzanagiAbility.INVULNERABLE_UNTIL_TAG);
        if (until <= 0L) {
            return;
        }
        if (player.level().getGameTime() >= until) {
            data.remove(IzanagiAbility.INVULNERABLE_UNTIL_TAG);
            return;
        }
        event.setCanceled(true);
    }

    /**
     * Keeps the aftermath of a rewrite honest: the blindness is re-applied every tick so nothing can
     * shake it off, and expired marks are swept now and then so a body that is never hit does not
     * carry stale timestamps.
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();

        // Nobody ends this blindness but time: milk, Kai and /effect clear all run before the next
        // tick, so a one-tick re-application turns "blind for forty-five seconds" into a fact.
        long blindUntil = data.getLong(IzanagiAbility.BLIND_UNTIL_TAG);
        if (blindUntil > 0L) {
            if (now >= blindUntil) {
                data.remove(IzanagiAbility.BLIND_UNTIL_TAG);
                player.removeEffect(MobEffects.BLINDNESS);
            } else {
                player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, true, true));
            }
        }

        if (player.tickCount % 20 != 0) {
            return;
        }
        long invulnerableUntil = data.getLong(IzanagiAbility.INVULNERABLE_UNTIL_TAG);
        if (invulnerableUntil > 0L && now >= invulnerableUntil) {
            data.remove(IzanagiAbility.INVULNERABLE_UNTIL_TAG);
        }
        long lockUntil = data.getLong(IzanagiAbility.SHARINGAN_LOCK_UNTIL_TAG);
        if (lockUntil > 0L && now >= lockUntil) {
            data.remove(IzanagiAbility.SHARINGAN_LOCK_UNTIL_TAG);
        }
    }

    /**
     * A death that still happens (command, void, another rewrite) must not respawn into the shield or
     * keep the blindness: both belong to a life that has already ended. The burnt-out eye is left
     * alone - the price of the rewrite is served for its full time, death or not.
     */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player player) {
            player.getPersistentData().remove(IzanagiAbility.INVULNERABLE_UNTIL_TAG);
            player.getPersistentData().remove(IzanagiAbility.BLIND_UNTIL_TAG);
            player.removeEffect(MobEffects.BLINDNESS);
        }
    }

    /**
     * The burnt-out eye survives death, so it has to be carried over by hand.
     *
     * <p>Forge copies only the {@code PlayerPersisted} subtree of the old body's data onto the
     * respawned one; a mark in the root of {@code ForgeData} is simply gone. Without this the
     * ten-minute lock could be washed off by dying, which is exactly the "die to reset the price"
     * exploit the lock exists to prevent. The shield and the blindness are deliberately NOT copied:
     * they are dropped on death by {@link #onDeath} and must not come back with the new body.</p>
     */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        long until = event.getOriginal().getPersistentData().getLong(IzanagiAbility.SHARINGAN_LOCK_UNTIL_TAG);
        if (until > 0L) {
            event.getEntity().getPersistentData().putLong(IzanagiAbility.SHARINGAN_LOCK_UNTIL_TAG, until);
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
            if (GenjutsuEvents.isTargetBlacklisted(charmed, candidate)) {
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
