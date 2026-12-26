package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CircularBlockAbility;
import com.sekwah.narutoaddon.abilities.jutsus.IzanagiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KuraiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SuggestionAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TsukuyomiAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutoaddon.util.CloneAdaptiveArts;
import com.sekwah.narutoaddon.util.CloneCooldowns;
import com.sekwah.narutoaddon.util.CloneEyeTechniques;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.KillCredit;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

/**
 * Passive hit and reaction effects of the adaptive clone kit: stance strikes, Sharingan passive
 * procs (Kurai, Suggestion, Tsukuyomi, Izanagi), Byakugan Circular Block and the lethal-save hook.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CloneAdaptiveEvents {

    private CloneAdaptiveEvents() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("narutoaddon", path);
    }

    /**
     * A Six Paths copy wears its Truth-Seeking Orb guard passively: the lethal blow is taken by one
     * of the copy's own orbs instead of popping it. The save costs no chakra and needs no guard
     * stance; the copy's reserve starts at zero and regrows to six, so an orb has to be waited for.
     * Runs before the totem handler at HIGHEST so a totem is not wasted when an orb can pay.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onSixPathsLethalDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ShadowCloneEntity clone) || clone.level().isClientSide
                || event.isCanceled() || event.getAmount() < clone.getHealth()) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || clone.isFromCaster(event.getSource())) {
            return;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner == null || data == null
                || !(ToggleState.isActive(data, SixPathsModeAbility.ID)
                || SixPathsModeAbility.isActive(owner))) {
            return;
        }
        int orbs = CloneEyeTechniques.orbs(clone);
        if (orbs <= 0 || !CloneEyeTechniques.spendOrb(clone)) {
            return;
        }
        event.setCanceled(true);
        clone.setHealth(clone.getMaxHealth());
        clone.invulnerableTime = 40;
        clone.clearFire();
        if (clone.level() instanceof ServerLevel level) {
            double y = clone.getY() + clone.getBbHeight() * 0.5d;
            level.sendParticles(ParticleTypes.SQUID_INK, clone.getX(), y, clone.getZ(),
                    16, 0.6d, 0.5d, 0.6d, 0.03d);
            level.sendParticles(ParticleTypes.END_ROD, clone.getX(), y, clone.getZ(),
                    12, 0.45d, 0.45d, 0.45d, 0.02d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.75f, 1.25f);
        }
        WorkerTrace.event(clone, "SIX_PATHS_GUARD_SAVE",
                "spheres=" + CloneEyeTechniques.orbs(clone) + " cost=0");
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        LivingEntity victim = event.getEntity();
        // Izanagi / Circular Block / Suggestion on a clone that is being hit.
        if (victim instanceof ShadowCloneEntity clone) {
            if (tryIzanagi(clone, event)) {
                return;
            }
            tryCircularBlock(clone, event);
            trySuggestion(clone, event);
        }
        Entity direct = event.getSource().getDirectEntity();
        Entity causing = event.getSource().getEntity();
        if (!(direct instanceof ShadowCloneEntity clone) || causing != clone
                || !clone.isAlive() || victim == clone) {
            return;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner == null || data == null || victim == owner || Friends.isOwnSide(owner, victim)) {
            return;
        }
        long now = clone.level().getGameTime();
        float amount = event.getAmount();

        // Stance strikes.
        if (clone.getPersistentData().getBoolean(CloneAdaptiveArts.TAG_FLAME_FIST)) {
            float bonus = ChakraScaling.scaleFlat(data, 2.5f + 2.5f
                    * Mastery.level(data, id("flame_fist")));
            amount += bonus;
            victim.setSecondsOnFire(4);
            particles(clone, victim, ParticleTypes.FLAME);
            WorkerTrace.event(clone, "CLONE_STRIKE", "stance=flame_fist bonus="
                    + String.format(Locale.ROOT, "%.1f", bonus));
        }
        if (clone.getPersistentData().getBoolean(CloneAdaptiveArts.TAG_WATER_HAND)) {
            float bonus = ChakraScaling.scaleFlat(data, 2.0f + 1.5f
                    * Mastery.level(data, id("water_hand")));
            amount += bonus;
            clone.clearFire();
            Vec3 push = victim.position().subtract(clone.position());
            if (push.lengthSqr() > 1.0E-4d) {
                push = push.normalize();
                victim.push(push.x * 0.3d, 0.05d, push.z * 0.3d);
                victim.hurtMarked = true;
            }
            particles(clone, victim, ParticleTypes.SPLASH);
            WorkerTrace.event(clone, "CLONE_STRIKE", "stance=water_hand bonus="
                    + String.format(Locale.ROOT, "%.1f", bonus));
        }
        if (clone.getPersistentData().getBoolean(CloneAdaptiveArts.TAG_ELEMENTAL_EDGE)) {
            String nature = data.getNatureAffinity() == null ? ""
                    : data.getNatureAffinity().toLowerCase(Locale.ROOT);
            float bonus = ChakraScaling.scaleFlat(data, 2.0f);
            amount += bonus;
            if (nature.contains("fire")) {
                victim.setSecondsOnFire(3);
            } else if (nature.contains("water")) {
                victim.setRemainingFireTicks(0);
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, false, false));
            } else if (nature.contains("wind")) {
                Vec3 push = victim.position().subtract(clone.position());
                if (push.lengthSqr() > 1.0E-4d) {
                    push = push.normalize();
                    victim.push(push.x * 0.45d, 0.1d, push.z * 0.45d);
                    victim.hurtMarked = true;
                }
            } else if (nature.contains("earth")) {
                victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, false, false));
            } else if (nature.contains("lightning") || nature.contains("wood")) {
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 0, false, false));
            }
            particles(clone, victim, ParticleTypes.ENCHANT);
            WorkerTrace.event(clone, "CLONE_STRIKE", "stance=elemental_edge nature=" + nature
                    + " bonus=" + String.format(Locale.ROOT, "%.1f", bonus));
        }
        if (clone.getPersistentData().getBoolean(CloneAdaptiveArts.TAG_BLEEDING_BLADE)) {
            victim.getPersistentData().putLong(CamelliaDanceAbility.BLEED_TAG, now + 100L);
            victim.getPersistentData().putUUID(CamelliaDanceAbility.BLEED_BY_TAG, owner.getUUID());
            particles(clone, victim, ParticleTypes.DAMAGE_INDICATOR);
            WorkerTrace.event(clone, "CLONE_STRIKE", "stance=bleeding_blade");
        }

        // Sharingan passive procs on a landed hit.
        if (SharinganAbility.isActive(data) && victim instanceof Mob mob) {
            tryKurai(clone, owner, data, mob, now);
            tryTsukuyomi(clone, owner, data, mob, now);
        }
        event.setAmount(amount);
    }

    private static boolean tryIzanagi(ShadowCloneEntity clone, LivingHurtEvent event) {
        float incoming = event.getAmount();
        if (incoming < clone.getHealth()) {
            return false;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner == null || data == null || !SharinganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, IzanagiAbility.ID)) {
            return false;
        }
        long now = clone.level().getGameTime();
        if (clone.getPersistentData().getLong(CloneAdaptiveArts.TAG_IZANAGI_LOCK_UNTIL) > now
                || !CloneCooldowns.ready(clone, "izanagi")
                || !CloneCooldowns.squadReady(clone, owner, "izanagi")
                || clone.getCloneChakra() < 60.0f) {
            return false;
        }
        if (!clone.useCloneChakra(60.0f)) {
            return false;
        }
        event.setCanceled(true);
        clone.setHealth(1.0f);
        clone.invulnerableTime = 40;
        clone.clearFire();
        clone.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30, 4, false, false));
        CloneCooldowns.set(clone, "izanagi", 2400);
        CloneCooldowns.setSquad(clone, owner, "izanagi", 400);
        clone.getPersistentData().putLong(CloneAdaptiveArts.TAG_IZANAGI_LOCK_UNTIL, now + 1200L);
        particles(clone, clone, ParticleTypes.ENCHANT);
        if (clone.level() instanceof ServerLevel level) {
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1.0f, 0.8f);
        }
        WorkerTrace.event(clone, "IZANAGI", "cost=60 eye_lock=1200t");
        return true;
    }

    private static void tryCircularBlock(ShadowCloneEntity clone, LivingHurtEvent event) {
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner == null || data == null || !ByakuganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, CircularBlockAbility.ID)) {
            return;
        }
        long now = clone.level().getGameTime();
        if (!CloneCooldowns.ready(clone, "circular_block")
                || !CloneCooldowns.squadReady(clone, owner, "circular_block")
                || !CloneCooldowns.spendChakra(clone, 10.0f)) {
            return;
        }
        event.setAmount(event.getAmount() * 0.5f);
        CloneCooldowns.set(clone, "circular_block", 400);
        CloneCooldowns.setSquad(clone, owner, "circular_block", 120);
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof LivingEntity living && living != clone) {
            Vec3 push = living.position().subtract(clone.position());
            if (push.lengthSqr() > 1.0E-4d) {
                push = push.normalize();
                living.push(push.x * 0.9d, 0.25d, push.z * 0.9d);
                living.hurtMarked = true;
            }
        }
        particles(clone, clone, ParticleTypes.SWEEP_ATTACK);
        WorkerTrace.event(clone, "CIRCULAR_BLOCK", "cost=10");
    }

    private static void trySuggestion(ShadowCloneEntity clone, LivingHurtEvent event) {
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner == null || data == null || !SharinganAbility.isActive(data)
                || !AbilityUnlocks.isUnlocked(data, SuggestionAbility.ID)) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof Mob mob) || mob == clone) {
            return;
        }
        long now = clone.level().getGameTime();
        if (!CloneCooldowns.ready(clone, "suggestion")
                || !CloneCooldowns.squadReady(clone, owner, "suggestion")
                || !CloneCooldowns.spendChakra(clone, 10.0f)) {
            return;
        }
        mob.setTarget(null);
        mob.setLastHurtByMob(null);
        mob.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 40, 0, false, false));
        CloneCooldowns.set(clone, "suggestion", 600);
        CloneCooldowns.setSquad(clone, owner, "suggestion", 160);
        particles(clone, mob, ParticleTypes.WITCH);
        WorkerTrace.event(clone, "PASSIVE_PROC", "proc=suggestion target="
                + mob.getName().getString());
    }

    private static void tryKurai(ShadowCloneEntity clone, Player owner, INinjaData data, Mob mob,
                                 long now) {
        if (!AbilityUnlocks.isUnlocked(data, KuraiAbility.ID)
                || !CloneCooldowns.ready(clone, "kurai")
                || !CloneCooldowns.squadReady(clone, owner, "kurai")
                || !CloneCooldowns.spendChakra(clone, 12.0f)) {
            return;
        }
        mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, false, false));
        mob.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, false));
        CloneCooldowns.set(clone, "kurai", 500);
        CloneCooldowns.setSquad(clone, owner, "kurai", 120);
        particles(clone, mob, ParticleTypes.WITCH);
        WorkerTrace.event(clone, "PASSIVE_PROC", "proc=kurai target=" + mob.getName().getString());
    }

    private static void tryTsukuyomi(ShadowCloneEntity clone, Player owner, INinjaData data, Mob mob,
                                     long now) {
        if (!AbilityUnlocks.isUnlocked(data, TsukuyomiAbility.ID)
                || mob.getMaxHealth() >= 250.0f
                || now < mob.getPersistentData().getLong(CloneAdaptiveArts.TAG_CONTROL_IMMUNE_UNTIL)
                || !CloneCooldowns.ready(clone, "tsukuyomi")
                || !CloneCooldowns.squadReady(clone, owner, "tsukuyomi")
                || !CloneCooldowns.spendChakra(clone, 35.0f)) {
            return;
        }
        mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 6, false, false));
        mob.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 50, 0, false, false));
        mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0, false, false));
        mob.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 50, 1, false, false));
        mob.getPersistentData().putLong(CloneAdaptiveArts.TAG_CONTROL_IMMUNE_UNTIL, now + 130L);
        CloneCooldowns.set(clone, "tsukuyomi", 900);
        CloneCooldowns.setSquad(clone, owner, "tsukuyomi", 300);
        particles(clone, mob, ParticleTypes.SOUL_FIRE_FLAME);
        WorkerTrace.event(clone, "PASSIVE_PROC", "proc=tsukuyomi target="
                + mob.getName().getString());
    }

    private static void particles(ShadowCloneEntity clone, LivingEntity target,
                                  net.minecraft.core.particles.ParticleOptions particle) {
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(particle, target.getX(),
                    target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                    6, 0.2d, 0.25d, 0.2d, 0.02d);
        }
    }
}
