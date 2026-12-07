package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.TechniqueDamage;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Puts the addon's minimal percentage of maximum health under every technique hit.
 *
 * <p>The floor itself lives in {@link TechniqueDamage}; this listener only decides whether a blow
 * belongs to one of our techniques and who cast it. It runs at {@code LOWEST} so every other listener
 * has already had its say - a mode multiplier, a weak-point bonus, a resistance - and the floor is
 * measured against the number that will actually land.</p>
 *
 * <p>Attribution, in order: the damage type or projectile (a fireball still burning after the cast),
 * then the technique whose body is running on this thread (an instant hit dealt inside
 * {@code performServer}). If neither names a technique the blow is left alone, so a sword swing and
 * another mod's damage are never touched.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class TechniqueDamageEvents {

    private TechniqueDamageEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }

        String path = TechniqueDamage.pathForDamageSource(event.getSource());
        Player caster;
        if (path == null) {
            // No damage type of ours: the hit may still be an instant technique being dealt right
            // now from inside its own performServer body.
            path = TechniqueDamage.currentPath();
            caster = TechniqueDamage.currentCaster();
            if (path == null || caster == null) {
                return;
            }
            // A technique body can damage somebody other than the body the caster aimed at (an
            // explosion catching a passer-by). Both roads still belong to that technique, so the
            // source's owner is only used to confirm it is the same caster when it is present.
            // A blow with no attributer at all (magic with no body behind it) is accepted; a blow
            // attributed to somebody else - a mob that happened to swing during the cast - is not.
            Entity sourceOwner = event.getSource().getEntity();
            if (sourceOwner != null && sourceOwner != caster) {
                return;
            }
        } else {
            Player attacker = attackerOf(event.getSource());
            if (attacker == null) {
                return;
            }
            caster = attacker;
        }

        if (Friends.isOwnSide(caster, victim)) {
            // A floor is a floor: no friendly fire, no hurting the caster's own clone with their
            // own blast. The technique's own code already filters allies; this is the second gate.
            return;
        }

        long now = victim.level().getGameTime();
        if (!TechniqueDamage.mayApply(caster, victim, path, now)) {
            return;
        }
        INinjaData data = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        event.setAmount(TechniqueDamage.floor(victim, path, data, event.getAmount()));
    }

    /** The player behind a blow: the attacker itself, or the owner of a clone, shadow or pet. */
    private static Player attackerOf(DamageSource source) {
        Entity entity = source.getEntity();
        if (entity instanceof Player player) {
            return player;
        }
        if (entity instanceof OwnableEntity ownable && ownable.getOwner() instanceof Player owner) {
            return owner;
        }
        return null;
    }
}
