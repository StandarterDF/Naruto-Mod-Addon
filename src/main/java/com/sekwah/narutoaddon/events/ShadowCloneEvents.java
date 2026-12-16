package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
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
     * The copy wears the caster's defensive stances as a small guard of its own, and the rest of the
     * body the modes lend: a read by the Sharingan, the Wheel of Dharma, the gates' hardening, the
     * outer shell, the lightning charge's answer. A clone has one point of health and no capability,
     * so all of this lives in {@link CloneModes#mitigateBlow} and is applied to the blow before it
     * reaches the one-point body.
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
        CloneModes.mitigateBlow(clone, event);
    }

    /**
     * A clone carrying a totem of undying survives the blow that would have popped it, once.
     *
     * <p>The totem cannot be handled in {@code die()}: by the time that runs the clone has already
     * taken the lethal damage and is on its way out, so restoring health there would spend the
     * totem and still pop the clone in the same breath. Instead the blow is caught here, before the
     * damage is applied, exactly where vanilla checks a player's totem. A blow from the caster is
     * the exception: their own hand always pops a clone, totem or not.</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLethalDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ShadowCloneEntity clone)) {
            return;
        }
        if (clone.level().isClientSide || event.isCanceled()) {
            return;
        }
        // Same rule as vanilla checkTotemDeathProtection: /kill and anything else that bypasses
        // invulnerability cannot be bought off with a totem.
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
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
        // The blow's own owner first: a mob the caster hit earlier carries the caster as its kill
        // credit for a hundred ticks, and reading only that would leave a clone's kill on the ground.
        Entity killer = event.getSource() == null ? null : event.getSource().getEntity();
        ShadowCloneEntity clone = killer instanceof ShadowCloneEntity fromBlow ? fromBlow
                : event.getEntity().getKillCredit() instanceof ShadowCloneEntity fromCredit ? fromCredit
                : null;
        if (clone == null) {
            return;
        }
        if (!com.sekwah.narutoaddon.config.NarutoConfig.clonesPickUpLoot) {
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

    /**
     * Pops copies whose world-clock deadline has passed, even when they are not being ticked.
     *
     * <p>A clone ages by the world clock (see {@code ShadowCloneEntity#expiresAtGameTime}), so a copy
     * outside every player's entity-ticking range stops counting ticks but not time. Without this
     * sweep such a copy would stand frozen until its chunk happened to be ticked again, which is
     * exactly how a squad summoned in one breath came apart over a stretch of minutes - the ones near
     * the caster popped on time, the ones left at a distant worksite did not. Once a second is enough:
     * the deadline is whole ticks and the difference is invisible at twenty times that rate.</p>
     *
     * <p>Only loaded entities are reached from here - an entity in an unloaded chunk does not exist in
     * memory to be popped. When its chunk comes back it ticks once and expires there, which is the
     * same deadline, just witnessed later.</p>
     */
    @SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END
                || event.getServer().getTickCount() % 20 != 0) {
            return;
        }
        for (net.minecraft.server.level.ServerLevel level : event.getServer().getAllLevels()) {
            List<ShadowCloneEntity> expired = null;
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ShadowCloneEntity clone && clone.isAlive()
                        && clone.isExpiredByClock()) {
                    if (expired == null) {
                        expired = new ArrayList<>();
                    }
                    expired.add(clone);
                }
            }
            if (expired == null) {
                continue;
            }
            for (ShadowCloneEntity clone : expired) {
                clone.dispel();
            }
        }
    }
}
