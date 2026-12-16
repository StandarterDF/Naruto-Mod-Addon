package com.sekwah.narutoaddon.capabilities.guidebook;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * Visibility rule for one handbook chapter.
 *
 * <p>The handbook no longer stores which chapters a player has opened. A chapter is visible exactly
 * while its gate is satisfied by the player's live progression: a learned technique, a purchased
 * skill node, a branch tier, a boss milestone or a field note. That keeps older saves working - the
 * old {@code unlockedChapters} tag is simply ignored - and stops a chapter from staying open after
 * the progression that justified it is gone.</p>
 *
 * <p>All checks read the same synced ninja data the HUD and the skill tree read, so the gate works
 * on the client without a server round trip.</p>
 */
@FunctionalInterface
public interface GuidebookGate {

    boolean isOpen(@Nullable INinjaData data);

    /** A chapter every ninja may read: the introduction, the path and the price of power. */
    static GuidebookGate always() {
        return data -> true;
    }

    /** Open once the technique itself is learned, whether from the tree, a scroll or the basics. */
    static GuidebookGate ability(String path) {
        ResourceLocation id = new ResourceLocation("narutoaddon", path);
        return data -> data != null && AbilityUnlocks.isUnlocked(data, id);
    }

    /** Open once one exact node of the tree has been purchased. */
    static GuidebookGate node(String path) {
        Skill skill = SkillTree.byPath(path);
        return data -> {
            if (data == null || skill == null || data.getSkillData() == null) {
                return false;
            }
            Set<ResourceLocation> unlocked = data.getSkillData().getUnlocked();
            return unlocked != null && unlocked.contains(skill.id());
        };
    }

    /** Open once the branch has at least {@code nodes} purchased nodes, the same count the tree uses. */
    static GuidebookGate branch(SkillBranch branch, int nodes) {
        return data -> data != null && data.getSkillData() != null
                && ProgressionRules.branchNodeCount(branch, data.getSkillData().getUnlocked()) >= nodes;
    }

    /** Open once any field note in the inclusive range has been read. */
    static GuidebookGate notes(int first, int last) {
        return data -> {
            if (data == null || data.getGuidebookData() == null) {
                return false;
            }
            for (int note : data.getGuidebookData().getReadNotes()) {
                if (note >= first && note <= last) {
                    return true;
                }
            }
            return false;
        };
    }

    /** Open when at least one of the alternatives is open. */
    static GuidebookGate any(GuidebookGate... gates) {
        return data -> {
            for (GuidebookGate gate : gates) {
                if (gate.isOpen(data)) {
                    return true;
                }
            }
            return false;
        };
    }
}
