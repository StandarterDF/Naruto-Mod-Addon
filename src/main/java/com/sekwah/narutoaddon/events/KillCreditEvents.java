package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Pays the caster for kills their helpers made.
 *
 * <p>Vanilla only drops experience when the killing blow came from a player, or from a pet, which
 * carries its owner's name. A mob finished by a shadow clone, or by a creature fighting under a
 * genjutsu, is therefore worth nothing at all - the fight was still won for the caster, but the
 * experience never appears. This hands that experience straight to the caster instead.</p>
 *
 * <p>Only the case vanilla skips is handled: when a player is on the kill credit, vanilla already
 * dropped the orbs (even if a clone or a puppet landed the last hit inside the credit window), and
 * paying again here would double the reward.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class KillCreditEvents {

    private KillCreditEvents() {
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(victim.level() instanceof ServerLevel level)) {
            return;
        }
        // Killing players is not worth experience in vanilla either.
        if (victim instanceof Player) {
            return;
        }
        // A player on the credit means the vanilla path already paid out; only helpers are ours.
        LivingEntity credit = victim.getKillCredit();
        if (credit == null || credit instanceof Player) {
            return;
        }
        Player owner = resolveCaster(credit);
        if (owner == null || owner == victim) {
            return;
        }
        if (victim.wasExperienceConsumed() || !victim.shouldDropExperience()) {
            return;
        }
        if (!level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            return;
        }
        // Through the event so other mods can see and adjust the reward, exactly as for a player
        // kill; the result is handed over directly rather than dropped as orbs, because the caster
        // is usually nowhere near a clone's kill.
        int reward = ForgeEventFactory.getExperienceDrop(victim, owner, victim.getExperienceReward());
        if (reward > 0) {
            owner.giveExperiencePoints(reward);
        }
    }

    /**
     * Pays Chibaku Tensei's kills straight to the caster instead of leaving the orbs where the ball
     * killed them.
     *
     * <p>The technique grinds its catch down eight to twenty-six blocks up in the air, and the
     * caster is usually on the ground below - or has already walked off by the time the ball drops.
     * Vanilla does credit those kills and does drop the orbs, but they land under a mountain of
     * rock, far out of the pickup range, so in practice the caster often sees no experience at all
     * for a battlefield they cleared. The reward is unchanged; only the delivery is made direct,
     * exactly as for a clone's kill.</p>
     */
    @SubscribeEvent
    public static void onExperienceDrop(LivingExperienceDropEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        Player caster = event.getAttackingPlayer();
        if (caster == null) {
            return;
        }
        DamageSource source = victim.getLastDamageSource();
        if (source == null || !source.is(NarutoDamageTypes.CHIBAKU_TENSEI)) {
            return;
        }
        int reward = event.getDroppedExperience();
        if (reward <= 0) {
            return;
        }
        event.setDroppedExperience(0);
        caster.giveExperiencePoints(reward);
    }

    /**
     * @return the player a helper fights for, or null when the credit is not a helper of anybody.
     */
    private static Player resolveCaster(LivingEntity credit) {
        if (credit instanceof ShadowCloneEntity clone) {
            return clone.getOwner();
        }
        if (credit instanceof Mob mob) {
            // A puppet under an illusion fights on the caster's behalf, not its own.
            return GenjutsuEvents.getCaster(mob);
        }
        return null;
    }
}
