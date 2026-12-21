package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.HiramekareiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.weapons.KabutowariItem;
import com.sekwah.narutoaddon.item.weapons.KibaItem;
import com.sekwah.narutoaddon.item.weapons.SamehadaItem;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutoaddon.util.CloneExtendedArts;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.CloneSelfArts;
import com.sekwah.narutoaddon.util.KillCredit;
import com.sekwah.narutoaddon.util.ScalingDamage;
import com.sekwah.narutoaddon.util.WeaponArtDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Event hooks for the extended copy arts: weapon passives, shared cloak guard, Gudodama companion
 * and the courier gesture. Tick-driven parts live in {@link CloneExtendedArts}.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CloneExtendedEvents {

    private static final String GUDODAMA_BLOCK_READY_TAG = "narutoaddon:clone_gudodama_block_ready";
    private static final int GUDODAMA_BLOCK_COOLDOWN = 60;
    private static final float GUDODAMA_BLOCK_COST = 4.0f;
    private static final int LIGHTNING_CHAIN_COOLDOWN = 40;
    private static final float LIGHTNING_CHAIN_COST = 3.0f;
    private static final int LIGHTNING_CHAIN_TARGETS = 2;
    private static final int HIRAMEKAREI_BLAST_COOLDOWN = 100;
    private static final float HIRAMEKAREI_BLAST_COST = 8.0f;
    private static final float HIRAMEKAREI_BLAST_TARGET_CAP = 5;
    private static final float HIRAMEKAREI_BLAST_SCALE = 0.6f;

    private CloneExtendedEvents() {
    }

    // ---------------------------------------------------------------------------------------------
    // Melee hits from copies: eye bonuses and weapon arts
    // ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled()
                || event.getAmount() <= 0.0f) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target instanceof Player owner) {
            CloneExtendedArts.tryPerfectCloakGuard(owner, event);
        }
        Entity direct = event.getSource().getDirectEntity();
        Entity causing = event.getSource().getEntity();
        if (!(direct instanceof ShadowCloneEntity clone) || causing != clone
                || !clone.isAlive()) {
            return;
        }
        Player owner = clone.getOwner();
        INinjaData data = CloneModes.dataOf(clone);
        if (owner == null || data == null || target == clone || target == owner
                || Friends.isOwnSide(owner, target)) {
            return;
        }
        long now = target.level().getGameTime();
        float amount = event.getAmount();

        // Sharingan copied style: the copy recognises the blow it read before.
        if (SharinganAbility.isActive(data)
                && CloneExtendedArts.matchesSharinganStyle(clone, target, now)) {
            amount *= 1.10f;
            WorkerTrace.event(clone, "SHARINGAN_STYLE",
                    "target=" + target.getName().getString());
        }

        // Byakugan weak-point strike: a share of maximum health and an armour-piercing cut.
        if (ByakuganAbility.isActive(data)) {
            float share = ScalingDamage.shareDamage(target, 0.01f);
            float raw = amount + share;
            if (!JukenEvents.isCloneGentleFist(clone)) {
                raw = KabutowariEvents.piercedAmount(raw, target, event.getSource(), 0.15f);
            }
            amount = raw;
            WorkerTrace.event(clone, "BYAKUGAN_PIERCE",
                    "share=" + String.format(Locale.ROOT, "%.2f", share));
        }

        // Senrigan death mark: the next blow after the foreseen dodge lands heavier.
        if (CloneExtendedArts.consumeSenriganMark(clone, target, now)) {
            amount *= 1.25f;
            if (target.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CRIT, target.getX(),
                        target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                        14, 0.35d, 0.35d, 0.35d, 0.06d);
                level.sendParticles(ParticleTypes.END_ROD, target.getX(),
                        target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                        6, 0.25d, 0.25d, 0.25d, 0.02d);
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.75f, 1.35f);
            }
            WorkerTrace.event(clone, "SENRIGAN_MARK",
                    "target=" + target.getName().getString());
        }

        // Dharma-eye enlarged copy hits harder and shoves the target.
        if (CloneExtendedArts.isDharmaLarge(clone, now)) {
            amount *= 1.10f;
            if (target.isAlive()) {
                Vec3 push = target.position().subtract(clone.position());
                push = new Vec3(push.x, 0.0d, push.z);
                if (push.lengthSqr() > 1.0E-4d) {
                    push = push.normalize().scale(0.25d);
                    target.push(push.x, 0.05d, push.z);
                    target.hurtMarked = true;
                }
            }
        }

        ItemStack held = clone.getMainHandItem();
        if (held.getItem() instanceof SamehadaItem samehada) {
            handleSamehada(clone, owner, held, samehada, target, now);
        }
        if (HiramekareiAbility.isBlade(held)) {
            amount += handleHiramekarei(clone, owner, data, held, target, now);
        }
        if (held.getItem() instanceof KabutowariItem) {
            amount = handleKabutowari(clone, held, target, event.getSource(), amount, now);
        }
        if (held.getItem() instanceof KibaItem kiba) {
            amount = handleKiba(clone, owner, held, kiba, target, amount, now);
        }
        event.setAmount(amount);

        if (ToggleState.isActive(data, LightningModeAbility.ID)) {
            handleLightningChain(clone, owner, data, target, now);
        }
    }

    private static void handleSamehada(ShadowCloneEntity clone, Player owner, ItemStack held,
                                       SamehadaItem sword, LivingEntity target, long now) {
        float bite = sword.chakraBite(target);
        float stolen = bite;
        if (target instanceof Player victimPlayer) {
            INinjaData victimData = victimPlayer.getCapability(
                    NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
            if (victimData != null) {
                float available = victimData.getActualChakra();
                stolen = Math.min(bite, available);
                if (stolen > 0.0f) {
                    victimData.setChakra(Math.max(0.0f, available - stolen));
                }
            }
        }
        INinjaData ownerData = CloneModes.dataOf(clone);
        if (ownerData != null) {
            double overflow = SamehadaItem.addChakraEaten(held, stolen, ownerData);
            ownerData.addChakra(SamehadaItem.ownerShare(stolen) + (float) overflow);
        }
        clone.addCloneChakra(Math.min(4.0f, stolen * 0.05f));
        CompoundTag tag = clone.getPersistentData();
        boolean healed = false;
        if (tag.getLong(CloneExtendedArts.SAMEHADA_HEAL_CD_TAG) <= now
                && owner.isAlive() && owner.getHealth() < owner.getMaxHealth()) {
            owner.heal(1.0f);
            tag.putLong(CloneExtendedArts.SAMEHADA_HEAL_CD_TAG, now + 20);
            healed = true;
        }
        if (target.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SQUID_INK, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    6, 0.25d, 0.3d, 0.25d, 0.02d);
            level.sendParticles(ParticleTypes.ENCHANT, clone.getX(),
                    clone.getY() + clone.getBbHeight() * 0.6d, clone.getZ(),
                    5, 0.25d, 0.25d, 0.25d, 0.02d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.45f, 0.8f);
        }
        WorkerTrace.event(clone, "SAMEHADA_BITE",
                "stolen=" + String.format(Locale.ROOT, "%.1f", stolen)
                        + (healed ? " heal=1" : ""));
    }

    private static float handleHiramekarei(ShadowCloneEntity clone, Player owner, INinjaData data,
                                           ItemStack held, LivingEntity target, long now) {
        HiramekareiAbility.charge(held);
        float charge = HiramekareiAbility.chakra(held);
        CompoundTag tag = clone.getPersistentData();
        if (charge < 50.0f
                || tag.getLong(CloneExtendedArts.HIRAMEKAREI_BLAST_CD_TAG) > now
                || !(target.level() instanceof ServerLevel level)
                || !CloneSelfArts.canSpend(clone, HIRAMEKAREI_BLAST_COST)
                || !clone.useCloneChakra(HIRAMEKAREI_BLAST_COST)) {
            return 0.0f;
        }
        tag.putLong(CloneExtendedArts.HIRAMEKAREI_BLAST_CD_TAG,
                now + HIRAMEKAREI_BLAST_COOLDOWN);
        double radius = HiramekareiAbility.releaseRadius(held);
        float blast = ChakraScaling.scaleFlat(data,
                HIRAMEKAREI_BLAST_SCALE * HiramekareiAbility.releaseDamage(held));
        int hit = 0;
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(radius),
                entity -> entity != target && CloneExtendedArts.isEnemy(clone, owner, entity))) {
            if (hit >= HIRAMEKAREI_BLAST_TARGET_CAP) {
                break;
            }
            KillCredit.creditHelper(clone, other);
            if (other.hurt(clone.damageSources().magic(), blast) && other.isAlive()) {
                Vec3 away = other.position().subtract(clone.position());
                away = new Vec3(away.x, 0.0d, away.z);
                if (away.lengthSqr() > 1.0E-4d) {
                    away = away.normalize().scale(0.9d);
                    other.push(away.x, 0.25d, away.z);
                    other.hurtMarked = true;
                }
            }
            hit++;
        }
        HiramekareiAbility.setChakra(held, 0.0f);
        level.sendParticles(ParticleTypes.CLOUD, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                16, radius * 0.35d, 0.25d, radius * 0.35d, 0.02d);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                4, radius * 0.25d, 0.2d, radius * 0.25d, 0.0d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.0f);
        WorkerTrace.event(clone, "HIRAMEKAREI_BLAST",
                "charge=" + String.format(Locale.ROOT, "%.1f", charge)
                        + " radius=" + String.format(Locale.ROOT, "%.1f", radius)
                        + " targets=" + hit);
        return blast * 0.5f;
    }

    private static float handleKabutowari(ShadowCloneEntity clone, ItemStack held,
                                          LivingEntity target, DamageSource source,
                                          float amount, long now) {
        KabutowariItem.applyShatter(target, 1);
        float raw = amount + KabutowariItem.damageBonus(held);
        float pierce = KabutowariItem.shatterPierce(target);
        float result = KabutowariEvents.piercedAmount(raw, target, source, pierce);
        KabutowariItem.addBreak(held, target.getArmorValue() >= 15 ? 3 : 1);
        WorkerTrace.event(clone, "KABUTOWARI_HIT",
                "pierce=" + String.format(Locale.ROOT, "%.2f", pierce));
        return result;
    }

    private static float handleKiba(ShadowCloneEntity clone, Player owner, ItemStack held,
                                    KibaItem kiba, LivingEntity target, float amount, long now) {
        int kills = KibaItem.getKills(held);
        boolean thundering = target.level().isThundering();
        boolean raining = target.level().isRaining();
        float shock = KibaItem.shockDamage(kills, thundering, raining);
        amount += KibaItem.meleeBonus(kills) + shock;
        if (!(target.level() instanceof ServerLevel level)) {
            return amount;
        }
        int extraTargets;
        double radius;
        if (thundering) {
            extraTargets = Math.max(0, KibaItem.maxTargets(kills) - 1);
            radius = 8.0d;
        } else if (raining) {
            extraTargets = 3;
            radius = 8.0d;
        } else {
            extraTargets = 1;
            radius = 6.0d;
        }
        int hit = 0;
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(radius),
                entity -> entity != target && CloneExtendedArts.isEnemy(clone, owner, entity));
        candidates.sort(Comparator.comparingDouble(target::distanceToSqr));
        for (LivingEntity extra : candidates) {
            if (hit >= extraTargets) {
                break;
            }
            if (target.distanceToSqr(extra) > radius * radius) {
                continue;
            }
            KillCredit.creditHelper(clone, extra);
            extra.hurt(level.damageSources().lightningBolt(), WeaponArtDamage.spread(extra, shock));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, extra.getX(),
                    extra.getY() + extra.getBbHeight() * 0.5d, extra.getZ(),
                    14, 0.35d, 0.35d, 0.35d, 0.05d);
            hit++;
        }
        if (hit > 0) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 0.55f, 1.5f);
            WorkerTrace.event(clone, "KIBA_CHAIN", "targets=" + hit);
        }
        return amount;
    }

    private static void handleLightningChain(ShadowCloneEntity clone, Player owner, INinjaData data,
                                              LivingEntity target, long now) {
        CompoundTag tag = clone.getPersistentData();
        if (tag.getLong(CloneExtendedArts.LIGHTNING_CHAIN_CD_TAG) > now) {
            return;
        }
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(6.0d),
                entity -> entity != target && CloneExtendedArts.isEnemy(clone, owner, entity));
        candidates.sort(Comparator.comparingDouble(target::distanceToSqr));
        int chain = 0;
        for (LivingEntity extra : candidates) {
            if (chain >= LIGHTNING_CHAIN_TARGETS) {
                break;
            }
            if (target.distanceToSqr(extra) <= 36.0d) {
                chain++;
            }
        }
        if (chain <= 0) {
            return;
        }
        if (!CloneSelfArts.canSpend(clone, LIGHTNING_CHAIN_COST)
                || !clone.useCloneChakra(LIGHTNING_CHAIN_COST)) {
            return;
        }
        tag.putLong(CloneExtendedArts.LIGHTNING_CHAIN_CD_TAG,
                now + LIGHTNING_CHAIN_COOLDOWN);
        float mastery = Mastery.level(data, LightningModeAbility.ID);
        float damage = ChakraScaling.scaleFlat(data, 3.0f + 2.0f * mastery);
        int hit = 0;
        for (LivingEntity extra : candidates) {
            if (hit >= LIGHTNING_CHAIN_TARGETS) {
                break;
            }
            if (target.distanceToSqr(extra) > 36.0d) {
                continue;
            }
            KillCredit.creditHelper(clone, extra);
            extra.hurt(clone.damageSources().magic(), damage);
            Vec3 from = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d);
            Vec3 to = extra.position().add(0.0d, extra.getBbHeight() * 0.5d, 0.0d);
            for (int i = 1; i <= 4; i++) {
                Vec3 at = from.add(to.subtract(from).scale(i / 5.0d));
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z,
                        2, 0.15d, 0.15d, 0.15d, 0.03d);
            }
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, extra.getX(),
                    extra.getY() + extra.getBbHeight() * 0.5d, extra.getZ(),
                    10, 0.3d, 0.3d, 0.3d, 0.05d);
            hit++;
        }
        if (hit > 0) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 0.45f, 1.5f);
            WorkerTrace.event(clone, "LIGHTNING_CHAIN",
                    "targets=" + hit + " damage=" + String.format(Locale.ROOT, "%.1f", damage));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Kabutowari breaks a raised shield for a copy as well
    // ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onShieldBlock(ShieldBlockEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        DamageSource source = event.getDamageSource();
        if (source == null) {
            return;
        }
        Entity direct = source.getDirectEntity();
        if (!(direct instanceof ShadowCloneEntity clone) || direct != source.getEntity()) {
            return;
        }
        ItemStack held = clone.getMainHandItem();
        if (!(held.getItem() instanceof KabutowariItem)) {
            return;
        }
        event.setBlockedDamage(0.0f);
        event.setShieldTakesDamage(false);
        KabutowariItem.addBreak(held, 5);
        KabutowariItem.breakShield(event.getEntity());
        WorkerTrace.event(clone, "KABUTOWARI_SHIELD",
                "victim=" + event.getEntity().getName().getString());
    }

    // ---------------------------------------------------------------------------------------------
    // Gudodama companion orb blocks one projectile for a copy
    // ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (!(projectile.level() instanceof ServerLevel level)) {
            return;
        }
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof ShadowCloneEntity clone)
                || !clone.isAlive() || clone.level() != level) {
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
        if (data == null || !GudodamaFormAbility.isActive(data)) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        long now = level.getGameTime();
        if (tag.getLong(GUDODAMA_BLOCK_READY_TAG) > now) {
            return;
        }
        if (!CloneSelfArts.canSpend(clone, GUDODAMA_BLOCK_COST)
                || !clone.useCloneChakra(GUDODAMA_BLOCK_COST)) {
            return;
        }
        tag.putLong(GUDODAMA_BLOCK_READY_TAG, now + GUDODAMA_BLOCK_COOLDOWN);
        event.setCanceled(true);
        projectile.discard();
        level.sendParticles(ParticleTypes.SQUID_INK, projectile.getX(), projectile.getY(),
                projectile.getZ(), 10, 0.2d, 0.2d, 0.2d, 0.02d);
        level.sendParticles(ParticleTypes.END_ROD, projectile.getX(), projectile.getY(),
                projectile.getZ(), 8, 0.2d, 0.2d, 0.2d, 0.02d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.SHULKER_BULLET_HIT, SoundSource.PLAYERS, 0.6f, 1.1f);
        WorkerTrace.event(clone, "GUDODAMA_BLOCK",
                "projectile=" + projectile.getType().toString());
    }

    // ---------------------------------------------------------------------------------------------
    // Courier gesture: show an item to your copy to have it fetched from the supply chest
    // ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getTarget() instanceof ShadowCloneEntity clone) || !clone.isOwnedBy(player)) {
            return;
        }
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (held.isEmpty()) {
            return;
        }
        ItemStack request = held.copy();
        request.setCount(1);
        clone.getPersistentData().put(CloneExtendedArts.COURIER_REQUEST_TAG,
                request.save(new CompoundTag()));
        player.displayClientMessage(Component.translatable(
                        "message.narutoaddon.clone.fetch_started",
                        request.getHoverName().copy().withStyle(ChatFormatting.AQUA))
                .withStyle(ChatFormatting.GRAY), true);
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.7d, clone.getZ(),
                    6, 0.25d, 0.3d, 0.25d, 0.02d);
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }
}
