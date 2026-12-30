package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.skills.SkillTree;

/**
 * The passive clone sacrifice learned from the CLONES tree board.
 *
 * <p>It is not a cast and has no upkeep: once the node is bought, the lethal-hit hook in
 * {@code SummonMedicineEvents} reads this gate on every otherwise fatal blow and spends the
 * nearest living clone in the caster's place. The class is only the single shared place for the
 * unlock key and the learned check, so the node and the hook cannot drift apart.</p>
 */
public final class CloneSacrificeAbility {

    /** Skill-tree unlock key taught by the {@code clone_sacrifice} node. */
    public static final String UNLOCK = "mechanic:clone_sacrifice";

    private CloneSacrificeAbility() {
    }

    /** @return whether the player has learned the passive clone sacrifice. */
    public static boolean isLearned(INinjaData ninjaData) {
        return ninjaData != null
                && ninjaData.getSkillData() != null
                && SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), UNLOCK);
    }
}
