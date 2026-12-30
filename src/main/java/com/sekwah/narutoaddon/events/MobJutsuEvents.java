package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.projectile.ShurikenEntity;
import com.sekwah.narutoaddon.util.BossSaveCleanse;
import com.sekwah.narutoaddon.util.MobArts;
import com.sekwah.narutoaddon.util.MobCopyArts;
import com.sekwah.narutoaddon.util.MobJutsuProgress;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Event glue for the mob-jutsu test module. All rules live in {@link MobArts}; this class only
 * routes the world's events to it: the per-mob tick, damage interception (chakra shield, palm
 * block, henge drop, clone sacrifice), melee stance bonuses, clone drops and the shadow shuriken's
 * clone landing.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MobJutsuEvents {

    private static boolean announced;

    private MobJutsuEvents() {
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (!entity.level().isClientSide && entity instanceof ServerPlayer player) {
            MobJutsuProgress.tickPlayer(player);
        }
        if (!entity.level().isClientSide && entity instanceof Mob victim) {
            // Timed effects (Tsukuyomi stun, Koto control) must clean up even if the module is
            // switched off mid-fight.
            MobArts.tickVictimEffects(victim);
        }
        if (!NarutoConfig.mobJutsuEnabled) {
            return;
        }
        if (!announced) {
            announced = true;
            org.slf4j.LoggerFactory.getLogger("narutoaddon").info(
                    "Mob jutsu test module is ENABLED (server.player.mobs.mobsUseJutsu = true)");
        }
        if (entity.level().isClientSide || !(entity instanceof Mob mob)) {
            return;
        }
        if (MobArts.isMobClone(mob)) {
            MobArts.tickMobClone(mob);
            return;
        }
        if (MobArts.isHengeDisguise(mob)) {
            MobArts.tickHenge(mob);
            return;
        }
        if (!(mob instanceof Enemy) && mob.getType().getCategory() != MobCategory.MONSTER
                && !(mob instanceof net.minecraft.world.entity.animal.AbstractGolem)) {
            return;
        }
        if (MobArts.isExcludedMob(mob)) {
            return;
        }
        MobArts.onMobTick(mob);
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        MobJutsuProgress.copyOnClone(event.getOriginal(), event.getEntity());
    }

    @SubscribeEvent
    public static void onCloneTargetChange(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob clone) || clone.level().isClientSide
                || !MobArts.isMobClone(clone)) {
            return;
        }
        LivingEntity newTarget = event.getNewTarget();
        if (newTarget != null && !MobArts.isValidCloneTarget(clone, newTarget)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        Entity source = event.getSource().getEntity();
        Entity direct = event.getSource().getDirectEntity();
        long now = victim.level().getGameTime();
        // Another mob hit a mob (or its clone): remember the attacker so clones can defend it.
        MobArts.recordCloneThreat(victim, source, now);
        // A mob's shadow clone never hurts its owner or an ordinary mob, and respects the player
        // controlling its owner; a mob attacking the creator is a valid target.
        if (source instanceof Mob attackerClone && MobArts.isMobClone(attackerClone)
                && !MobArts.isValidCloneTarget(attackerClone, victim)) {
            event.setCanceled(true);
            return;
        }
        if (victim instanceof Mob defendingClone && MobArts.isMobClone(defendingClone)
                && source instanceof LivingEntity cloneAttacker && cloneAttacker != defendingClone
                && MobArts.isValidCloneTarget(defendingClone, cloneAttacker)) {
            defendingClone.setTarget(cloneAttacker);
        }
        // Any blow resets the out-of-combat heal timer of a tier 2-5 contract boss, even if a
        // shield or a substitution ends up absorbing it.
        if (NarutoConfig.mobJutsuEnabled && victim instanceof Mob contactMob) {
            MobArts.markContractCombatContact(contactMob, now);
        }
        // A thrown weapon marks its shooter and puts the mob on its ranged-duel response. Run
        // before the off-hand shield check so even a fully blocked shot still provokes a reaction.
        if (NarutoConfig.mobJutsuEnabled && victim instanceof Mob rangedVictim
                && direct instanceof Projectile projectile) {
            LivingEntity shooter = source instanceof LivingEntity living && living != rangedVictim
                    ? living : null;
            if (shooter == null && projectile.getOwner() instanceof LivingEntity owner
                    && owner != rangedVictim) {
                shooter = owner;
            }
            MobArts.onProjectileHit(rangedVictim, shooter, direct, now);
            MobCopyArts.onPlayerProjectileHit(rangedVictim, shooter, direct,
                    event.getSource(), now);
        }
        if (victim instanceof Mob shieldBearer && source instanceof LivingEntity shieldAttacker
                && shieldAttacker != shieldBearer
                && MobArts.tryShieldBlock(shieldBearer, shieldAttacker, event, now)) {
            return;
        }
        if (!NarutoConfig.mobJutsuEnabled) {
            return;
        }

        // A henge disguise is only a face: the first blow drops it and lands on the real body.
        if (victim instanceof Mob disguise && MobArts.isHengeDisguise(disguise)
                && disguise.level() instanceof ServerLevel level) {
            event.setCanceled(true);
            Mob restored = MobArts.restoreFromHenge(disguise, level);
            if (restored != null) {
                if (source instanceof LivingEntity attacker && attacker != restored) {
                    restored.setTarget(attacker);
                }
                restored.hurt(event.getSource(), event.getAmount());
            }
            return;
        }

        // Chakra shield: consumes the shaped pool before the blow reaches health.
        if (victim instanceof Mob shielded) {
            float points = shielded.getPersistentData().getFloat(MobArts.TAG_SHIELD_POINTS);
            if (points > 0.0f) {
                float amount = event.getAmount();
                if (points >= amount) {
                    shielded.getPersistentData().putFloat(MobArts.TAG_SHIELD_POINTS, points - amount);
                    event.setCanceled(true);
                    shieldSparks(shielded);
                    return;
                }
                shielded.getPersistentData().putFloat(MobArts.TAG_SHIELD_POINTS, 0.0f);
                event.setAmount(amount - points);
                shieldSparks(shielded);
            }
        }

        if (victim instanceof Mob guarded) {
            CompoundTag data = guarded.getPersistentData();

            // Archetype trait reactions: parry, flat mitigations, Trickster dodge, Duelist riposte.
            if (MobArts.onTraitHurt(guarded,
                    source instanceof LivingEntity traitAttacker ? traitAttacker : null,
                    event, now)) {
                return;
            }
            if (source instanceof LivingEntity weaponAttacker && direct == source
                    && MobArts.tryWeaponParry(guarded, weaponAttacker, event, now)) {
                return;
            }

            // Susanoo: a second shield, bigger than the chakra shield, while the construct is up.
            if (data.getLong(MobArts.TAG_SUSANOO_UNTIL) > now) {
                float pool = data.getFloat(MobArts.TAG_SUSANOO_SHIELD);
                if (pool > 0.0f) {
                    if (pool >= event.getAmount()) {
                        data.putFloat(MobArts.TAG_SUSANOO_SHIELD, pool - event.getAmount());
                        event.setCanceled(true);
                        shieldSparks(guarded);
                        return;
                    }
                    data.putFloat(MobArts.TAG_SUSANOO_SHIELD, 0.0f);
                    event.setAmount(event.getAmount() - pool);
                    shieldSparks(guarded);
                }
            }
            // Kamui phase: the blow passes through the body for a moment.
            if (data.getLong(MobArts.TAG_KAMUI_UNTIL) > now) {
                event.setCanceled(true);
                if (guarded.level() instanceof ServerLevel level) {
                    level.sendParticles(ParticleTypes.PORTAL, guarded.getX(),
                            guarded.getY() + guarded.getBbHeight() * 0.6d, guarded.getZ(),
                            12, 0.3d, 0.5d, 0.3d, 0.05d);
                }
                return;
            }
            // Circular block: half the damage still lands, the striker is shoved back.
            if (data.getLong(MobArts.TAG_CIRCULAR_UNTIL) > now) {
                event.setAmount(event.getAmount() * 0.5f);
                if (source instanceof LivingEntity attacker && attacker != guarded) {
                    Vec3 away = attacker.position().subtract(guarded.position());
                    if (away.lengthSqr() > 1.0E-4d) {
                        away = away.normalize().scale(0.8d);
                        attacker.setDeltaMovement(away.x, 0.2d, away.z);
                        attacker.hurtMarked = true;
                    }
                }
                shieldSparks(guarded);
            }
            // Sharingan: read the blow (first hit reduced) and adapt to a repeated attacker.
            if (source instanceof LivingEntity attacker && attacker != guarded) {
                float factor = MobArts.sharinganDamageFactor(guarded, attacker, event, now);
                if (factor < 1.0f) {
                    event.setAmount(event.getAmount() * factor);
                }
                MobArts.trySuggestion(guarded, attacker, now);
                MobArts.tryCopyTechnique(guarded, attacker, event, now);
            }
        }

        // Open-palm guard: catches a share of melee blows and answers the striker.
        if (victim instanceof Mob blocker && source instanceof LivingEntity attacker
                && attacker != victim && direct == source
                && MobArts.tryPalmBlock(blocker, attacker, blocker.level().getGameTime())) {
            event.setCanceled(true);
            return;
        }

        // Contract bosses of tier 2-5 swap out with a substitution log on a lethal blow.
        if (victim instanceof Mob substitutionVictim
                && MobArts.trySubstitutionSave(substitutionVictim,
                        source instanceof LivingEntity livingAttacker ? livingAttacker : null,
                        event, now)) {
            return;
        }

        // Melee stances and the chakra fist on the attacker's side.
        if (source instanceof Mob attacker && attacker != victim && direct == attacker) {
            MobArts.onMeleeHit(attacker, victim, event, attacker.level().getGameTime());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCloneLethalDamage(LivingDamageEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof Mob clone) || clone.level().isClientSide
                || !MobArts.isMobClone(clone)) {
            return;
        }
        if (!clone.getPersistentData().getBoolean(MobArts.TAG_CLONE_TOTEM)) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (event.getAmount() < clone.getHealth()) {
            return;
        }
        if (MobArts.useCloneTotem(clone)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onCloneDeath(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getEntity() instanceof Mob clone && !clone.level().isClientSide
                && MobArts.isMobClone(clone)) {
            MobArts.onCloneDeath(clone);
            return;
        }
        if (event.getEntity() instanceof Mob owner && !owner.level().isClientSide) {
            MobArts.onMobOwnerDeath(owner);
        }
    }

    /** A styled skeleton's arrows sometimes carry a harmful potion effect. */
    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!NarutoConfig.mobJutsuEnabled || event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof Arrow arrow) {
            MobArts.enhanceSkeletonArrow(arrow);
        }
    }

    /** Stronger styled mobs (Sharingan, Eight Gates, elite mini-bosses) drop more experience. */
    @SubscribeEvent
    public static void onExperienceDrop(LivingExperienceDropEvent event) {
        if (!NarutoConfig.mobJutsuEnabled || event.getEntity().level().isClientSide
                || !(event.getEntity() instanceof Mob mob)) {
            return;
        }
        int dropped = event.getDroppedExperience();
        if (dropped <= 0) {
            return;
        }
        float multiplier = MobArts.experienceMultiplier(mob);
        if (multiplier <= 1.0f) {
            return;
        }
        event.setDroppedExperience(Math.max(dropped, Math.round(dropped * multiplier)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (!NarutoConfig.mobJutsuEnabled || event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) {
            return;
        }
        long now = mob.level().getGameTime();
        if (MobArts.tryIzanagiSave(mob, event, now)) {
            return;
        }
        if (!MobArts.canUseCloneSacrifice(mob)) {
            return;
        }
        if (event.getAmount() < mob.getHealth()) {
            return;
        }
        Mob clone = MobArts.nearestClone(mob, 16.0d);
        if (clone == null) {
            return;
        }
        clone.discard();
        event.setCanceled(true);
        mob.setHealth(1.0f);
        BossSaveCleanse.cleanseBoss(mob);
        mob.invulnerableTime = 20;
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CLOUD, clone.getX(),
                    clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    30, 0.5d, 0.7d, 0.5d, 0.02d);
            level.sendParticles(ParticleTypes.CLOUD, mob.getX(),
                    mob.getY() + mob.getBbHeight() * 0.5d, mob.getZ(),
                    20, 0.4d, 0.6d, 0.4d, 0.02d);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 1.6f);
        }
    }

    @SubscribeEvent
    public static void onLivingDrops(LivingDropsEvent event) {
        LivingEntity entity = event.getEntity();
        if (MobArts.isMobClone(entity)) {
            event.getDrops().clear();
            return;
        }
        if (!NarutoConfig.mobJutsuEnabled || entity.level().isClientSide
                || !(entity instanceof Mob mob)) {
            return;
        }
        if (MobArts.isHengeDisguise(mob) || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        com.sekwah.narutoaddon.loot.NinjaMobDrops.onStyledMobDrops(mob, level, event);
    }

    /** A shadow shuriken that lands leaves a shadow clone of its mob thrower at the victim. */
    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (!NarutoConfig.mobJutsuEnabled) {
            return;
        }
        Projectile projectile = event.getProjectile();
        if (projectile == null) {
            return;
        }
        if (!(projectile.level() instanceof ServerLevel level)) {
            return;
        }
        // Byakugan Rotation knocks incoming projectiles back at their shooter.
        if (event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof Mob rotated) {
            long now = rotated.level().getGameTime();
            if (rotated.getPersistentData().getLong(MobArts.TAG_ROTATION_UNTIL) > now
                    && projectile.getOwner() != rotated) {
                Vec3 motion = projectile.getDeltaMovement();
                projectile.setDeltaMovement(-motion.x, -motion.y, -motion.z);
                projectile.setOwner(rotated);
                event.setCanceled(true);
                return;
            }
        }
        if (!(event.getProjectile() instanceof ShurikenEntity blade)) {
            return;
        }
        CompoundTag data = blade.getPersistentData();
        if (data.getBoolean(MobArts.TAG_NUIBARI_NEEDLE)) {
            data.remove(MobArts.TAG_NUIBARI_NEEDLE);
            if (event.getRayTraceResult() instanceof EntityHitResult hit
                    && hit.getEntity() instanceof LivingEntity victim
                    && blade.getOwner() instanceof LivingEntity owner) {
                long now = level.getGameTime();
                victim.hurt(owner.damageSources().magic(), 2.0f);
                victim.getPersistentData().putLong(
                        com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility.BLEED_TAG,
                        now + 100L);
                victim.getPersistentData().putUUID(
                        com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility.BLEED_BY_TAG,
                        owner.getUUID());
            }
            return;
        }
        if (data.getBoolean(MobArts.TAG_BLACK_SHURIKEN)) {
            data.remove(MobArts.TAG_BLACK_SHURIKEN);
            if (event.getRayTraceResult() instanceof EntityHitResult hit
                    && hit.getEntity() instanceof LivingEntity victim
                    && blade.getOwner() instanceof LivingEntity owner) {
                AmaterasuEvents.igniteForMob(level, victim, owner, 120, 4.0f);
            }
            return;
        }
        if (!data.getBoolean(MobArts.TAG_SHADOW_BLADE)) {
            return;
        }
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        data.remove(MobArts.TAG_SHADOW_BLADE);
        CompoundTag saved = data.getCompound(MobArts.TAG_SHADOW_BLADE_NBT);
        if (saved.isEmpty() || !saved.contains("id")) {
            return;
        }
        UUID owner = parseUuid(data.getString(MobArts.TAG_SHADOW_BLADE_OWNER));
        if (owner == null) {
            return;
        }
        Mob clone = MobArts.spawnCloneFromSaved(level, saved,
                new Vec3(victim.getX(), victim.getY(), victim.getZ()), owner,
                level.getGameTime() + 300);
        if (clone != null && MobArts.isValidCloneTarget(clone, victim)) {
            clone.setTarget(victim);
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

    private static void shieldSparks(Mob mob) {
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }
        level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                10, 0.4d, 0.5d, 0.4d, 0.04d);
    }
}
