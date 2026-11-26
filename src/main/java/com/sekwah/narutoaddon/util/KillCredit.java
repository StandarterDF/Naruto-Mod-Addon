package com.sekwah.narutoaddon.util;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Marks an unattributed blow as the caster's, so a kill it lands is still theirs.
 *
 * <p>Vanilla only drops experience for a kill whose credit is a player: {@code LivingEntity#die}
 * pays out only while {@code lastHurtByPlayerTime} is running, and that clock is started by a damage
 * source that actually carries a player. Several of the mod's effects are deliberately built on
 * plain {@code damageSources().magic()} - the tail of a cloak, the arms of the settled cloak, a
 * shard that grew inside the body - because the type is what decides how the blow is mitigated and
 * what the death message says. Those sources carry no attacker, so a kill made by them used to be
 * nobody's: no experience, no advancement, no kill counter.</p>
 *
 * <p>Rather than change every one of those damage types (and with them their tags, their messages
 * and every hook that recognises them), the credit is written onto the victim just before the blow.
 * The damage itself is untouched.</p>
 */
public final class KillCredit {

    private KillCredit() {
    }

    /**
     * Hands the next blow on this victim to the caster.
     *
     * <p>Safe to call for a caster who is not a player, for a victim that is already gone, and for a
     * blow that turns out to be fatal. Only the credit is written; nothing here deals damage.</p>
     *
     * @param caster the player the blow belongs to, or null when there is none
     * @param victim the body about to be hurt
     */
    public static void credit(Player caster, LivingEntity victim) {
        if (caster == null || victim == null || !victim.isAlive()) {
            return;
        }
        victim.setLastHurtByPlayer(caster);
    }

    /** The same, for a blow whose owner is only known as a living body. */
    public static void credit(LivingEntity caster, LivingEntity victim) {
        credit(caster instanceof Player player ? player : null, victim);
    }

    /**
     * Credits a helper's own blow to the helper, not to the player it belongs to.
     *
     * <p>A clone's chakra arm has no attacker of its own, and writing the caster onto the victim made
     * third-party loot code treat the kill as the caster's: telekinesis pulled a clone's drops into the
     * caster's inventory. The clone is written instead, so the credit stays where the blow came from;
     * experience still reaches the caster through {@code KillCreditEvents}, which pays for helper
     * kills by resolving the owner.</p>
     */
    public static void creditHelper(LivingEntity helper, LivingEntity victim) {
        if (helper == null || victim == null || !victim.isAlive()) {
            return;
        }
        victim.setLastHurtByPlayer(null);
        victim.setLastHurtByMob(helper);
    }
}
