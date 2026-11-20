package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Routes what a clone earns at a kill to the clone: the drops go into the caster's supply chest.
 *
 * <p>The drops would otherwise be left on the ground, where they would rot before anyone walked
 * over. Instead they are handed to the clone and end up in the caster's supply chest (or in the
 * clone's own bag, handed over when it pops). Every clone does this, not only a hunting worker -
 * one that was summoned for a fight is just as able to pick up what it kills. Anything the clone
 * missed is still on the ground, and {@code ClonePickupLootGoal} walks it over to pick that up too.
 * Experience for the kill is credited separately, see {@link KillCreditEvents}.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ShadowCloneEvents {

    /**
     * A caster's own swing pops their clone: it is the quickest way to dismiss one that is in the
     * way, and it is how clones were cleared in 1.7.10.
     *
     * <p>This runs off the click rather than off the damage so it cannot be swallowed on the way.
     * A clone copies the caster's offhand and keeps that shield up while it fights, and a blocked
     * blow deals no damage at all - so a caster trying to dismiss a clone that was busy would find
     * every swing stopped by their own shield. Weakness or a hit that works out to zero would skip
     * the damage call the same way. Popping the clone here means the gesture always works.</p>
     *
     * <p>The event also fires on the client; only the server may pop anything, or the smoke and the
     * poof sound would play twice.</p>
     */
    /**
     * A clone carrying a totem of undying survives the blow that would have popped it, once.
     *
     * <p>The totem cannot be handled in {@code die()}: by the time that runs the clone has already
     * taken the lethal damage and is on its way out, so restoring health there would spend the
     * totem and still pop the clone in the same breath. Instead the blow is caught here, before the
     * damage is applied, exactly where vanilla checks a player's totem. A blow from the caster is
     * the exception: their own hand always pops a clone, totem or not.</p>
     */
    /**
     * The copy wears the caster's defensive stances as a small guard of its own.
     *
     * <p>A clone has one point of health and no capability, so the mod's stances - Susanoo, the
     * cloaks, Six Paths - never reached it: they live on the caster's data and only potion effects
     * were ever copied across. A blow is therefore met by the guard first, and only what is left
     * after it has been eaten goes on to the one-point body. The guard itself comes from
     * {@link CloneModes#guardMax(ShadowCloneEntity)} and mends while the stance stays up.</p>
     *
     * <p>The caster's own hand is exempt: popping a clone with a swing is how clones have always
     * been dismissed, and a guard must not take that away.</p>
     */
    @SubscribeEvent
    public static void onCloneHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (!(event.getEntity() instanceof ShadowCloneEntity clone) || clone.level().isClientSide) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        Player caster = clone.getOwner();
        if (caster != null && CloneModes.casterOf(event.getSource().getEntity()) == caster) {
            return;
        }
        float guard = CloneModes.guardOf(clone);
        if (guard <= 0.0f) {
            return;
        }
        float absorbed = Math.min(guard, event.getAmount());
        CloneModes.spendGuard(clone, absorbed);
        event.setAmount(event.getAmount() - absorbed);
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANT,
                    clone.getX(), clone.getY() + clone.getBbHeight() * 0.6d, clone.getZ(),
                    8, 0.3d, 0.35d, 0.3d, 0.02d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.35f, 1.4f);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLethalDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ShadowCloneEntity clone)) {
            return;
        }
        if (clone.level().isClientSide || event.isCanceled()) {
            return;
        }
        // Final damage this blow carries: only a blow that would actually pop the clone spends a
        // totem, so armour and absorption still get their say.
        if (event.getAmount() < clone.getHealth()) {
            return;
        }
        if (clone.isFromCaster(event.getSource())) {
            return;
        }
        if (!clone.useTotemOfUndying()) {
            return;
        }
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackOwnClone(AttackEntityEvent event) {
        Player caster = event.getEntity();
        if (caster.level().isClientSide) {
            return;
        }
        if (!(event.getTarget() instanceof ShadowCloneEntity clone) || !clone.isOwnedBy(caster)) {
            return;
        }
        // A sparring copy is meant to be hit: the spar turns the blow into experience and keeps the
        // copy on its feet (see SummonMedicineEvents). Popping it on the first swing would end the
        // training session before it started.
        if (com.sekwah.narutoaddon.abilities.jutsus.CloneSparringAbility.isSparring(clone)) {
            return;
        }
        event.setCanceled(true);
        clone.dispel();
    }

    /** A clone bags its kill's drops instead of leaving them to rot in the field. */
    @SubscribeEvent
    public static void onLivingDrops(LivingDropsEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (!(event.getEntity().getKillCredit() instanceof ShadowCloneEntity clone)) {
            return;
        }
        // Before the caster can open the supply chest there is nowhere to put a kill's drops, so
        // they are left on the ground for the caster to pick up themselves.
        if (!clone.canGatherLoot()) {
            return;
        }
        List<ItemEntity> drops = new ArrayList<>(event.getDrops());
        if (drops.isEmpty()) {
            return;
        }
        for (ItemEntity drop : drops) {
            clone.collect(drop.getItem());
        }
        event.getDrops().clear();
    }
}
