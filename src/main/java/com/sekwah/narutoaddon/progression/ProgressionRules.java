package com.sekwah.narutoaddon.progression;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ModeBus;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import com.sekwah.narutoaddon.skills.SkillBranchTiers;
import com.sekwah.narutoaddon.skills.SkillTree;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Single source of truth for the new progression gates (gates, chakra cloak, six paths). Keeps the
 * legacy behaviour available through {@code legacyProgression} and {@code NarutoConfig.hardProgressionEnabled}.
 */
public final class ProgressionRules {

    private static final ResourceLocation EIGHT_GATES_ID = NarutoAbilities.EIGHT_GATES.getId();
    private static final ResourceLocation CHAKRA_CLOAK_ID = NarutoAbilities.CHAKRA_CLOAK.getId();
    private static final ResourceLocation CURSE_SEAL_ONE_ID = new ResourceLocation("narutoaddon", "curse_seal_one");
    /** Legacy spelling, kept only for reading scroll knowledge written by older saves. */
    private static final ResourceLocation SIX_PATHS_SCROLL_NARUTOMOD = new ResourceLocation("narutomod", "six_paths_mode");
    private static final ResourceLocation SIX_PATHS_SCROLL_NARUTOADDON = new ResourceLocation("narutoaddon", "six_paths_mode");

    private ProgressionRules() {
    }

    /**
     * Mastery-only gate cap: {@code 1 + round(rawLevel * 7)}, clamped to 1..8.
     *
     * <p>This is a threshold of the Eight Gates themselves, so it reads the technique's own
     * practised level, not the cross-mastery blend. The blend includes {@code chakra_fist} and the
     * GATES branch, and untouched neighbours sit at 0.5; a fully practised Eight Gates with an
     * untrained branch therefore plateaus around 87% effective and could never reach the 92.86%
     * the eighth gate asks for. {@link Mastery} documents the same rule: gates and thresholds read
     * {@code rawLevel}, while price, cooldown and effect read the effective level.</p>
     */
    public static int masteryCap(INinjaData data) {
        if (data == null) {
            return 1;
        }
        float level = Mastery.rawLevel(data, EIGHT_GATES_ID);
        int gates = 1 + Math.round(level * 7);
        return Math.min(8, Math.max(1, gates));
    }

    /** Gates allowed by purchased TAIJUTSU branch nodes (16 unlock nodes). */
    public static int taijutsuCap(Set<ResourceLocation> unlocked) {
        int count = 0;
        if (unlocked != null) {
            for (Skill skill : Skill.all()) {
                if (skill.branch() == SkillBranch.TAIJUTSU && unlocked.contains(skill.id())) {
                    count++;
                }
            }
        }
        if (count >= 16) return 8;
        if (count >= 13) return 7;
        if (count >= 10) return 6;
        if (count >= 8) return 5;
        if (count >= 6) return 4;
        if (count >= 3) return 3;
        return 2;
    }

    /**
     * Number of purchased (unique) nodes in the given branch. Counts every node type - passive,
     * utility and unlock - because all of them feed the branch tier. Other branches are never
     * counted, even when their node names look similar.
     */
    public static int branchNodeCount(SkillBranch branch, Set<ResourceLocation> unlocked) {
        if (branch == null || unlocked == null || unlocked.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (Skill skill : Skill.all()) {
            if (skill.branch() == branch && unlocked.contains(skill.id())) {
                count++;
            }
        }
        return count;
    }

    /** {@code branchNodeCount / totalNodesInBranch}, in 0..1. Returns 0 for an empty branch. */
    public static double branchNodeRatio(SkillBranch branch, Set<ResourceLocation> unlocked) {
        if (branch == null) {
            return 0d;
        }
        int total = 0;
        for (Skill skill : Skill.all()) {
            if (skill.branch() == branch) {
                total++;
            }
        }
        if (total <= 0) {
            return 0d;
        }
        return (double) branchNodeCount(branch, unlocked) / (double) total;
    }

    /** Branch tier for an already computed node count. */
    public static int branchNodeTier(SkillBranch branch, int count) {
        if (branch == null || count <= 0) {
            return 0;
        }
        // TAIJUTSU uses the dedicated gate ladder 0/3/6/8/10/13/16 -> 0..6.
        int[] thresholds = SkillBranchTiers.thresholds(branch);
        int tier = 0;
        for (int t = 1; t < thresholds.length; t++) {
            if (count >= thresholds[t]) {
                tier = t;
            } else {
                break;
            }
        }
        return tier;
    }

    /** Branch tier computed from the unlocked set. */
    public static int branchNodeTier(SkillBranch branch, Set<ResourceLocation> unlocked) {
        return branchNodeTier(branch, branchNodeCount(branch, unlocked));
    }

    /** Same as {@link #taijutsuCap(Set)} but reads the unlocked set from the player data. */
    public static int trainingCap(INinjaData data) {
        if (data == null || data.getSkillData() == null) {
            return 2;
        }
        return taijutsuCap(data.getSkillData().getUnlocked());
    }

    /** Gates allowed by claimed boss milestones. */
    public static int bossCap(INinjaData data) {
        if (data == null) {
            return 5;
        }
        boolean wither = data.hasClaimedBossMilestone("wither");
        boolean dragon = data.hasClaimedBossMilestone("ender_dragon");
        boolean warden = data.hasClaimedBossMilestone("warden");
        if (wither && dragon && warden) return 8;
        if (wither && dragon) return 7;
        if (wither) return 6;
        return 5;
    }

    /** Boss milestones that must be claimed before the given unlock key may be purchased.
     *  Returns an empty list when no boss gate applies. The order is the order in which the
     *  milestones should be checked for a "first missing" message. */
    public static List<String> requiredBossMilestones(String unlockKey) {
        String path = normalizeUnlockKey(unlockKey);
        List<String> out = new ArrayList<>();
        switch (path) {
            case "kamui", "kamui_phasing" -> out.add("elder_guardian");
            // The Wither is the wall between the mid game and the late eyes: the tailed cloak and
            // both "settled" eyes that stand next to the Rinnegan in power wait for that kill.
            case "tailed_cloak", "tenseigan", "dharma_eye" -> out.add("wither");
            case "rinnegan", "rasenshuriken" -> out.add("ender_dragon");
            case "six_paths_mode" -> {
                out.add("six_paths_dragon");
                out.add("warden_six_paths");
            }
            // The dragon is the easier of the two late bosses - the warden is the tier above it - so
            // the hermit's mode opens on the dragon, while the settled cloak still waits for the
            // warden.
            case "sage_mode" -> out.add("ender_dragon");
            case "perfect_cloak" -> out.add("warden");
            default -> {
            }
        }
        return out;
    }

    /** ResourceLocation overload: uses the ability path. */
    public static List<String> requiredBossMilestones(ResourceLocation abilityId) {
        return requiredBossMilestones(abilityId == null ? null : abilityId.getPath());
    }

    private static String normalizeUnlockKey(String unlockKey) {
        if (unlockKey == null) {
            return "";
        }
        String s = unlockKey;
        if (s.startsWith("ability:")) {
            s = s.substring("ability:".length());
        }
        int colon = s.lastIndexOf(':');
        if (colon >= 0) {
            s = s.substring(colon + 1);
        }
        return s;
    }

    /** All boss milestone ids the debug command and the board may hand out. */
    public static final Set<String> KNOWN_BOSS_MILESTONES = Set.of(
            "elder_guardian", "wither", "ender_dragon",
            "six_paths_dragon", "warden", "warden_six_paths",
            "wither_sword_unlock");

    /** Effective gate cap for this player. */
    public static int maxGates(INinjaData data) {
        int mastery = masteryCap(data);
        if (data == null) {
            return mastery;
        }
        if (!NarutoConfig.hardProgressionEnabled) {
            return mastery;
        }
        if (data.isLegacyProgression()) {
            // The migrated cap is a floor, not a ceiling: it keeps the step the character already
            // had (so a death or an untrained new boss gate cannot take it away), while further
            // practice can still open the next one. The old min(mastery, legacyCap) froze every
            // character that migrated below 92.86% at seven gates forever.
            return Math.min(8, Math.max(mastery, data.getLegacyGateCap()));
        }
        return Math.min(mastery, Math.min(trainingCap(data), bossCap(data)));
    }

    /** Whether the chakra cloak may be activated. */
    public static boolean canActivateChakraCloak(INinjaData data) {
        if (data == null) {
            return true;
        }
        if (!NarutoConfig.hardProgressionEnabled) {
            return true;
        }
        if (data.isLegacyProgression() && data.getLegacyModeExceptions() != null
                && data.getLegacyModeExceptions().contains(CHAKRA_CLOAK_ID)) {
            return true;
        }
        if (!data.hasClaimedBossMilestone("elder_guardian")) {
            return false;
        }
        return Mastery.rawLevel(data, CURSE_SEAL_ONE_ID) >= 0.25f;
    }

    /** Migrate an old save (progressionVersion == 0) to the new scheme. Idempotent on version != 0. */
    public static void migrateIfNeeded(ServerPlayer player, INinjaData data) {
        if (data == null || data.getProgressionVersion() != 0) {
            return;
        }
        // 1. Legacy mode exceptions: already purchased modes.
        Set<ResourceLocation> exceptions = new HashSet<>();
        if (data.getSkillData() != null) {
            Set<ResourceLocation> unlocked = data.getSkillData().getUnlocked();
            for (ResourceLocation modeId : ModeBus.majorModes()) {
                if (SkillTree.hasUnlock(unlocked, "ability:" + modeId.getPath())) {
                    exceptions.add(modeId);
                }
            }
        }
        data.setLegacyModeExceptions(exceptions);

        // 2. legacyGateCap from raw mastery of eight gates.
        float raw = Mastery.rawLevel(data, EIGHT_GATES_ID);
        int cap;
        if (raw >= 0.9286f) {
            cap = 8;
        } else if (raw >= 0.7857f) {
            cap = 7;
        } else if (raw >= 0.6429f) {
            cap = 6;
        } else {
            cap = 5;
        }
        data.setLegacyGateCap(cap);

        // 3. ender dragon -> six_paths_dragon.
        if (data.hasClaimedBossMilestone("ender_dragon")) {
            data.claimBossMilestone("six_paths_dragon");
        }

        // 4. scroll or purchased ability -> six_paths_dragon + warden_six_paths.
        boolean hasScroll = (data.getSkillData() != null)
                && (data.getSkillData().hasScroll(SIX_PATHS_SCROLL_NARUTOMOD)
                || data.getSkillData().hasScroll(SIX_PATHS_SCROLL_NARUTOADDON));
        boolean hasNode = (data.getSkillData() != null)
                && SkillTree.hasUnlock(data.getSkillData().getUnlocked(), "ability:six_paths_mode");
        if (hasScroll || hasNode) {
            data.claimBossMilestone("six_paths_dragon");
            data.claimBossMilestone("warden_six_paths");
        }

        data.setProgressionVersion(1);
        data.setLegacyProgression(true);

        // 6. try grant six paths knowledge.
        tryGrantSixPaths(player);
    }

    /** Idempotently grants the six paths scroll knowledge when both milestones are claimed.
     *  @return true if the knowledge was newly granted. */
    public static boolean tryGrantSixPaths(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        final boolean[] changed = {false};
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            if (!data.hasClaimedBossMilestone("six_paths_dragon")) {
                return;
            }
            if (!data.hasClaimedBossMilestone("warden_six_paths")) {
                return;
            }
            if (data.getSkillData() == null) {
                return;
            }
            if (data.getSkillData().hasScroll(SIX_PATHS_SCROLL_NARUTOMOD)
                    || data.getSkillData().hasScroll(SIX_PATHS_SCROLL_NARUTOADDON)) {
                return;
            }
            if (data.getSkillData().learnScroll(SIX_PATHS_SCROLL_NARUTOADDON)) {
                changed[0] = true;
            }
        });
        return changed[0];
    }
}
