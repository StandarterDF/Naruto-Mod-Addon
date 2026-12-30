package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutomod.NarutoMod;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which techniques a caster is actually allowed to use.
 *
 * <p>A fresh ninja only gets the handful of basics that keep them moving and refilling - everything
 * else is bought in the skill tree, so the tree is the way the mod teaches its own mechanics rather
 * than a purely numeric board. The set of learned nodes is the single source of truth: the client
 * asks the same question to grey a row out in the jutsu menu, and the server asks it again before it
 * runs a technique, so a hacked client cannot skip the tree.</p>
 */
public final class AbilityUnlocks {

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("narutoaddon");

    /**
     * Paths of the techniques every ninja has from the start. Kept deliberately tiny: enough to
     * charge chakra and to get out of trouble, nothing that gives a direction in a fight.
     */
    private static final Set<String> BASIC = Set.of(
            "chakra_charge",
            "substitution",
            "leap");

    /**
     * Techniques that are never on the skill tree and are learned from a scroll alone. See
     * {@code JutsuScrollItem}: the scroll writes its knowledge into the caster's scroll set, and this
     * is the single check both sides share.
     */
    private static final Set<String> SCROLL_ONLY = Set.of(
            "kirin",
            "earth_breath");

    /**
     * Techniques that have to be learned before another one, in the order they are checked. Most
     * entries hold a single key; a few hold two, because a technique can be built on more than one
     * foundation (the black shuriken is the Rasenshuriken with Amaterasu folded into it).
     */
    private static final Map<String, List<String>> BASE_REQUIREMENTS = new HashMap<>();

    /**
     * Guards the recursive dependency check: A needs B, B needs A is a data mistake, but it must not
     * hang the server. The first repeated id is treated as satisfied so the chain can finish.
     */
    private static final ThreadLocal<Set<ResourceLocation>> CHECKING =
            ThreadLocal.withInitial(HashSet::new);

    /** Records that {@code unlockKey} cannot be learned until every one of {@code bases} is. */
    private static void require(String unlockKey, String... bases) {
        BASE_REQUIREMENTS.computeIfAbsent(unlockKey, key -> new ArrayList<>()).addAll(List.of(bases));
    }

    static {
        // Dharma techniques grow out of the Dharma eye itself.
        String[] dharma = {"ability:dimension_step", "ability:sewing_pocket", "ability:sewing_lock",
                "ability:size_shift",
                "ability:dimension_banish", "ability:armor_collapse", "ability:space_drill",
                "ability:black_rod_throw", "ability:cube_summon"};
        for (String k : dharma) require(k, "ability:dharma_eye");

        // Tenseigan techniques grow out of the Tenseigan itself.
        String[] tenseigan = {"ability:gravity_well", "ability:telekinesis_loot",
                "ability:projectile_reflect", "ability:gravity_press", "ability:zero_gravity",
                "ability:orb_shot", "ability:orb_cocoon", "ability:golden_wheel",
                "ability:flesh_rupture", "ability:gravity_drill", "ability:otsutsuki_will"};
        for (String k : tenseigan) require(k, "ability:tenseigan");
        // The Tenseigan is the Byakugan carried to its next form: the eye cannot be learned by a
        // caster who never opened the Byakugan at all.
        require("ability:tenseigan", "ability:byakugan");

        // Senrigan techniques all grow out of the eye itself.
        String[] senrigan = {
                "ability:senrigan_sight", "ability:senrigan_flight",
                "ability:senrigan_evasion", "ability:senrigan_guidance",
                "ability:senrigan_pulse", "ability:senrigan_freecam",
                "ability:senrigan_deathmark", "ability:senrigan_deathstep",
                "ability:senrigan_world"
        };
        for (String k : senrigan) require(k, "ability:senrigan");

        // Sharingan techniques that are Mangekyo-level still need the eye itself.
        String[] sharingan = {
                "ability:amaterasu", "ability:kagutsuchi", "ability:susanoo",
                "ability:tsukuyomi", "ability:izanagi", "ability:izanami",
                "ability:kamui", "ability:kamui_travel", "ability:kamui_phasing", "ability:kotoamatsukami"
        };
        for (String k : sharingan) require(k, "ability:sharingan");

        // Rinnegan techniques need the Rinnegan itself.
        String[] rinnegan = {
                "ability:universal_force", "ability:chibaku_tensei", "ability:chakra_transfer",
                "ability:naraka_path", "ability:asura_missiles", "ability:outer_chains",
                "ability:outer_armor", "ability:momoshiki_absorption", "ability:limbo",
                "ability:rinnegan_prison", "ability:item_attraction", "ability:black_rod"
        };
        for (String k : rinnegan) require(k, "ability:rinnegan");

        // Byakugan techniques need the Byakugan itself.
        String[] byakugan = {
                "ability:rotation", "ability:chakra_grip",
                "ability:byakugan_sonar", "ability:sixty_four_palms", "ability:air_palm",
                "ability:circular_block", "ability:palm_lance", "ability:eight_trigrams_collapse",
                "ability:juken_stance", "ability:juken_purge"
        };
        for (String k : byakugan) require(k, "ability:byakugan");

        // Mode techniques need their base mode/technique.
        require("ability:curse_seal_two", "ability:curse_seal_one");
        require("ability:senrigan_deathmark", "ability:chakra_marker");
        require("ability:senrigan_deathstep", "ability:chakra_marker");
        require("ability:tailed_cloak", "ability:chakra_cloak");
        require("ability:perfect_cloak", "ability:tailed_cloak");
        require("ability:divided_cloak", "ability:tailed_cloak");
        require("ability:seal_vessel", "ability:perfect_cloak");
        require("ability:tailed_ball", "ability:perfect_cloak");
        // A technique that only makes sense on top of another one. The tree cannot say this across
        // branches (a branch may not depend on another), so the gate lives here and is checked on
        // every use: the suggestion is a shaped illusion, the black flame can only be shaped by a
        // caster who already commands Amaterasu, and Kurai is the same illusion craft.
        require("ability:suggestion", "ability:genjutsu");
        require("ability:kurai", "ability:genjutsu");
        require("ability:kagutsuchi", "ability:amaterasu");
        // The black flame is fire chakra shaped by the eye: a caster who never learned the fire
        // breath has nothing to shape into Amaterasu, however good the eye is.
        require("ability:amaterasu", "ability:fire_breath");
        // The black-flame shuriken is the Rasenshuriken with Amaterasu folded into it, so both the
        // disc and the flame have to be known before the technique can forge its black twin.
        require("ability:izanami", "ability:rasenshuriken", "ability:amaterasu");
        // The second stage of the Susanoo is pulled over the first with Amaterasu: the bare ribs
        // have to be learned, and the flame that is laid over them has to be known.
        require("ability:susanoo_kagutsuchi", "ability:susanoo", "ability:amaterasu");
    }

    private AbilityUnlocks() {
    }

    /**
     * Whether the caster has read the scroll of this technique.
     *
     * <p>Scroll knowledge is written under the {@code narutomod} namespace - that is the id the
     * scroll item carries - while the same technique is registered by the addon under
     * {@code narutoaddon}. Comparing the two directly always failed, so a caster who had bought the
     * node <em>and</em> read the scroll still saw "Six Paths Sage Mode" greyed out in the jutsu menu.
     * Both spellings are accepted here, the same way {@code NarutoAbilities#byId} accepts them.</p>
     */
    public static boolean hasScroll(INinjaData ninjaData, ResourceLocation abilityId) {
        if (ninjaData == null || ninjaData.getSkillData() == null) {
            return false;
        }
        if (ninjaData.getSkillData().hasScroll(abilityId)) {
            return true;
        }
        String namespace = abilityId.getNamespace();
        String twin = "narutomod".equals(namespace) ? "narutoaddon" : "narutomod";
        return ninjaData.getSkillData().hasScroll(new ResourceLocation(twin, abilityId.getPath()));
    }

    /** The base techniques an unlock key depends on, in check order; empty when it stands alone. */
    public static List<String> baseRequirements(String unlockKey) {
        if (unlockKey == null) {
            return List.of();
        }
        return TechniqueDependencies.allUnlockRequirements(unlockKey,
                BASE_REQUIREMENTS.getOrDefault(unlockKey, List.of()));
    }

    /** @return the first required technique this caster has not learned, or null when all are met. */
    public static ResourceLocation firstMissingBase(INinjaData ninjaData, ResourceLocation abilityId) {
        if (abilityId == null) {
            return null;
        }
        for (String base : baseRequirements(unlockKey(abilityId))) {
            ResourceLocation baseId = abilityId(base);
            if (!isUnlocked(ninjaData, baseId)) {
                return baseId;
            }
        }
        return null;
    }

    /**
     * Machine-readable reason why a skill node may not be bought yet. {@code null} means "allowed as
     * far as the static rules go"; points are checked separately by the caller. The order of the
     * constants is the order in which the rules are evaluated, so the first non-null result is the
     * first unmet rule.
     */
    public enum PurchaseBlockReason {
        PREREQUISITES_NOT_MET,
        BRANCH_TIER_TOO_LOW,
        BASE_REQUIREMENT_MISSING,
        SCROLL_MISSING,
        KAMUI_REQUIRES_SHARINGAN,
        SIX_PATHS_REQUIRES_EYE,
        RINNEGAN_REQUIRES_SHARINGAN,
        RINNEGAN_REQUIRES_MANGEKYO,
        MANGEKYO_REQUIRES_LOSS,
        BOSS_MILESTONE_REQUIRED
    }

    /** @return the first unmet static purchase rule for this node, or {@code null} when it may be bought. */
    public static PurchaseBlockReason purchaseBlockReason(Skill skill, INinjaData ninjaData) {
        if (skill == null) {
            return null;
        }
        Set<ResourceLocation> unlocked = (ninjaData == null || ninjaData.getSkillData() == null)
                ? Set.of() : ninjaData.getSkillData().getUnlocked();
        if (!SkillTree.prerequisitesMet(skill, unlocked)) {
            return PurchaseBlockReason.PREREQUISITES_NOT_MET;
        }
        // The Mangekyo is not only a node: it has to be awakened by a personal loss first. The flag
        // is written by MangekyoEvents when the caster kills a friend or their own tamed animal.
        // A node that is already bought is exempt: an old save must not be told it is blocked by a
        // rule that did not exist when it was bought.
        if ("sharingan_mangekyo".equals(skill.path())
                && !unlocked.contains(skill.id())
                && (ninjaData == null || !ninjaData.hasMangekyoAwakening())) {
            return PurchaseBlockReason.MANGEKYO_REQUIRES_LOSS;
        }
        if (skill.isUnlock() && skill.requiredBranchTier() > 0
                && NarutoConfig.hardProgressionEnabled && NarutoConfig.branchNodeGatingEnabled) {
            int branchCount = ProgressionRules.branchNodeCount(skill.branch(), unlocked);
            // Read the node's own price, not its tier's: a node with an override opens earlier while
            // the rest of its tier keeps the ladder.
            if (branchCount < com.sekwah.narutoaddon.skills.SkillBranchTiers.requiredNodeCount(skill)) {
                return PurchaseBlockReason.BRANCH_TIER_TOO_LOW;
            }
        }
        if (skill.isUnlock()) {
            for (String base : baseRequirements(skill.unlock())) {
                ResourceLocation baseId = new ResourceLocation("narutoaddon",
                        base.startsWith("ability:") ? base.substring("ability:".length()) : base);
                if (!isUnlocked(ninjaData, baseId)) {
                    return PurchaseBlockReason.BASE_REQUIREMENT_MISSING;
                }
            }
        }
        if (skill.requiresScroll()) {
            ResourceLocation knowledge = skill.scrollKnowledge();
            boolean has = ninjaData != null && ninjaData.getSkillData() != null
                    && hasScroll(ninjaData, knowledge);
            if (!has) {
                return PurchaseBlockReason.SCROLL_MISSING;
            }
        }
        if (skill.isUnlock()) {
            String unlock = skill.unlock();
            if ("ability:kamui".equals(unlock) || "ability:kamui_travel".equals(unlock)
                    || "ability:kamui_phasing".equals(unlock)) {
                if (!SkillTree.hasUnlock(unlocked, "ability:sharingan")) {
                    return PurchaseBlockReason.KAMUI_REQUIRES_SHARINGAN;
                }
            }
            if ("ability:six_paths_mode".equals(unlock)) {
                if (!SkillTree.hasUnlock(unlocked, "ability:rinnegan")
                        && !SkillTree.hasUnlock(unlocked, "ability:tenseigan")) {
                    return PurchaseBlockReason.SIX_PATHS_REQUIRES_EYE;
                }
            }
            if ("ability:rinnegan".equals(unlock)) {
                if (!SkillTree.hasUnlock(unlocked, "ability:sharingan")) {
                    return PurchaseBlockReason.RINNEGAN_REQUIRES_SHARINGAN;
                }
                boolean hasMangekyo = SkillTree.hasUnlock(unlocked, "ability:tsukuyomi")
                        || SkillTree.hasUnlock(unlocked, "ability:susanoo")
                        || SkillTree.hasUnlock(unlocked, "ability:izanagi")
                        || SkillTree.hasUnlock(unlocked, "ability:izanami");
                if (!hasMangekyo) {
                    return PurchaseBlockReason.RINNEGAN_REQUIRES_MANGEKYO;
                }
            }
        }
        if (skill.isUnlock() && NarutoConfig.hardProgressionEnabled) {
            for (String milestone : ProgressionRules.requiredBossMilestones(skill.unlock())) {
                if (ninjaData == null || !ninjaData.hasClaimedBossMilestone(milestone)) {
                    return PurchaseBlockReason.BOSS_MILESTONE_REQUIRED;
                }
            }
        }
        return null;
    }

    /** Convenience wrapper: {@code true} when {@link #purchaseBlockReason} returns {@code null}. */
    public static boolean canPurchaseUnlock(Skill skill, INinjaData ninjaData) {
        return purchaseBlockReason(skill, ninjaData) == null;
    }

    /** @return the first boss milestone this node still needs, or {@code null} when none is missing. */
    public static String firstMissingBossMilestone(Skill skill, INinjaData ninjaData) {
        if (skill == null || !skill.isUnlock()) {
            return null;
        }
        if (!NarutoConfig.hardProgressionEnabled) {
            return null;
        }
        for (String milestone : ProgressionRules.requiredBossMilestones(skill.unlock())) {
            if (ninjaData == null || !ninjaData.hasClaimedBossMilestone(milestone)) {
                return milestone;
            }
        }
        return null;
    }

    /** Turns an {@code ability:path} unlock key into the addon's registry id. */
    private static ResourceLocation abilityId(String unlockKey) {
        String path = unlockKey.startsWith("ability:")
                ? unlockKey.substring("ability:".length())
                : unlockKey;
        return new ResourceLocation("narutoaddon", path);
    }

    /** The skill-tree key a technique is gated behind. */
    public static String unlockKey(ResourceLocation abilityId) {
        String path = abilityId.getPath();
        // The extra VBVV forms reuse existing training instead of adding duplicate nodes:
        // mass genjutsu is a Rinnegan art and the expulsion out of the cube is the banish taught
        // the other way round. Field repair is no longer an extra form: it is the only blade-mending
        // technique left, so its own node (ability:field_repair) is the default answer below.
        if ("mass_genjutsu".equals(path)) {
            return "ability:rinnegan";
        }
        if ("dimension_expel".equals(path)) {
            return "ability:dimension_banish";
        }
        // Travel has its own "Walking Between Dimensions" node; it no longer rides on Kamui.
        return "ability:" + path;
    }

    /**
     * Whether the caster has learned to gather nature energy. The nature energy pool is not part of
     * a ninja from birth: without this node there is nowhere to put the energy, so
     * {@link INinjaData#getMaxSeninMana()} stays at zero and the senin bar never appears.
     */
    public static boolean hasSenjutsu(INinjaData ninjaData) {
        return ninjaData != null
                && isUnlocked(ninjaData, com.sekwah.narutoaddon.abilities.jutsus.SenjutsuChargingAbility.ID);
    }

    /** Whether the caster may use this technique right now. */
    /** @return whether this technique is one of the basics every ninja starts with. */
    public static boolean isBasic(ResourceLocation abilityId) {
        return abilityId != null && BASIC.contains(abilityId.getPath());
    }

    /**
     * @return whether this technique has no skill-tree node and is learned from its scroll alone,
     *         so a locked one should point the caster at the scroll rather than at the tree.
     */
    public static boolean isScrollOnly(ResourceLocation abilityId) {
        return abilityId != null && SCROLL_ONLY.contains(abilityId.getPath());
    }

    /** Every technique learned from its scroll alone, as registry ids under the addon namespace. */
    public static List<ResourceLocation> scrollOnlyIds() {
        List<ResourceLocation> ids = new ArrayList<>();
        for (String path : SCROLL_ONLY) {
            ids.add(new ResourceLocation("narutoaddon", path));
        }
        return List.copyOf(ids);
    }

    /** @return whether the caster has learned the technique, whether from the tree, a scroll or a basic. */
    public static boolean isUnlocked(INinjaData ninjaData, ResourceLocation abilityId) {
        if (abilityId == null || ninjaData == null) {
            return true;
        }
        ResourceLocation canonical = "narutomod".equals(abilityId.getNamespace())
                ? new ResourceLocation("narutoaddon", abilityId.getPath())
                : abilityId;
        Set<ResourceLocation> checking = CHECKING.get();
        if (!checking.add(canonical)) {
            return true;
        }
        try {
            return isUnlocked0(ninjaData, abilityId);
        } finally {
            checking.remove(canonical);
        }
    }

    private static boolean isUnlocked0(INinjaData ninjaData, ResourceLocation abilityId) {
        if (abilityId == null || ninjaData == null) {
            return true;
        }
        if (BASIC.contains(abilityId.getPath())) {
            return true;
        }
        if (SCROLL_ONLY.contains(abilityId.getPath())) {
            if (!hasScroll(ninjaData, abilityId)) {
                return false;
            }
            // Kirin is scroll-only, but a scroll alone is not enough: the caster has to have grown
            // into the lightning nature first, or the technique is just words on paper.
            if ("kirin".equals(abilityId.getPath())) {
                return isUnlocked(ninjaData, new ResourceLocation("narutoaddon", "lightning_mode"));
            }
            return true;
        }
        // Six Paths Sage Mode needs both roads: the tree node must be bought and the scroll must be
        // found and read. The node itself is not scroll-gated; the hasScroll check below gates
        // activation in isUnlocked0. Rinnegan OR Tenseigan satisfies the eye requirement, so both
        // late-eye lines lead to the mode without going through the Sharingan. purchaseBlockReason
        // still enforces the eye and boss milestone requirements for buying the node.
        if ("six_paths_mode".equals(abilityId.getPath())) {
            if (!isUnlocked(ninjaData, new ResourceLocation("narutoaddon", "rinnegan"))
                    && !isUnlocked(ninjaData, new ResourceLocation("narutoaddon", "tenseigan"))) {
                return false;
            }
            return SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), "ability:six_paths_mode")
                    && hasScroll(ninjaData, abilityId);
        }
        // The Rinnegan is the eye the Sharingan grows into: it no longer needs the whole Sharingan
        // branch, only the Sharingan itself and at least one Mangekyo technique such as Susanoo.
        if (abilityId != null && "rinnegan".equals(abilityId.getPath())) {
            Set<ResourceLocation> unlocked = ninjaData.getSkillData().getUnlocked();
            if (!SkillTree.hasUnlock(unlocked, "ability:sharingan")) {
                return false;
            }
            boolean hasMangekyo = SkillTree.hasUnlock(unlocked, "ability:tsukuyomi")
                    || SkillTree.hasUnlock(unlocked, "ability:susanoo")
                    || SkillTree.hasUnlock(unlocked, "ability:izanagi")
                    // The deep node still counts even though it now teaches the black shuriken: it
                    // sits in the Mangekyo cluster and a save that bought it should keep its Rinnegan.
                    || SkillTree.hasUnlock(unlocked, "ability:izanami");
            if (!hasMangekyo) {
                return false;
            }
        }
        // Kamui is a Sharingan technique: it cannot be learned without the Sharingan itself.
        if (abilityId != null && ("kamui".equals(abilityId.getPath())
                || "kamui_travel".equals(abilityId.getPath())
                || "kamui_phasing".equals(abilityId.getPath()))) {
            if (!isUnlocked(ninjaData, new ResourceLocation("narutoaddon", "sharingan"))) {
                return false;
            }
        }
        // Direct fallback for the Sharingan: the eye is taught by the sharingan_eye node, and a
        // lookup through SkillTree must never silently hide an already bought eye.
        if (abilityId != null && "sharingan".equals(abilityId.getPath())) {
            return ninjaData.getSkillData().getUnlocked()
                    .contains(new ResourceLocation(NarutoMod.MOD_ID, "sharingan_eye"));
        }
        // The same fallback for the Byakugan: its node is byakugan_eye, and every Byakugan art
        // hangs off the eye. A save that owns the node must never read as "no eye" and in turn hide
        // the whole branch from the menu and refuse every palm.
        if (abilityId != null && "byakugan".equals(abilityId.getPath())) {
            return SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), "ability:byakugan")
                    || ninjaData.getSkillData().getUnlocked()
                    .contains(new ResourceLocation(NarutoMod.MOD_ID, "byakugan_eye"));
        }
        // Each elemental wave is the tap arm of its stance's combo, so it shares the stance's
        // existing tree node instead of asking for a second node that does not exist.
        if ("water_wave".equals(abilityId.getPath())) {
            return SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), "ability:water_hand");
        }
        if ("flame_wave".equals(abilityId.getPath())) {
            return SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), "ability:flame_fist");
        }
        String key = unlockKey(abilityId);
        // Legacy saves: before 13.12.2026 the blade-mending node was ken_chakra_whetstone and it
        // granted ability:chakra_whetstone. A caster who bought it keeps the field pass without
        // paying for the renamed node a second time.
        if ("field_repair".equals(abilityId.getPath())
                && SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), "ability:chakra_whetstone")) {
            return true;
        }
        // Legacy saves: the Chakra Seal Bomb node moved from the SAGE board to TAIJUTSU and from
        // sage_chakra_seal_bomb to taijutsu_chakra_seal_bomb. A caster who bought the old node keeps
        // the technique without paying for the renamed node a second time.
        if ("chakra_seal_bomb".equals(abilityId.getPath())
                && ninjaData.getSkillData().getUnlocked()
                        .contains(new ResourceLocation(NarutoMod.MOD_ID, "sage_chakra_seal_bomb"))) {
            return true;
        }
        if (SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), key)) {
            // The technique itself is bought. It may still grow out of another one that lives in a
            // different branch (a suggestion is a genjutsu, Kamui is a Sharingan technique): the
            // tree cannot draw that link, so it is checked here. Until now this table was written
            // down but never read, and a technique could be used without the one it is built on.
            for (String base : baseRequirements(key)) {
                ResourceLocation baseId = abilityId(base);
                if (!isUnlocked(ninjaData, baseId)) {
                    LOGGER.trace("Denied {} (needs {} first)", abilityId, base);
                    return false;
                }
            }
            return true;
        }
        // A refusal here is the only way a bought technique can still read as locked, so the reason
        // is written down: the key asked for, the node that teaches it (if any) and whether that
        // node sits in the caster's learned set. Written at debug level: this runs for every row of
        // the jutsu menu on every frame, and it drowned the log even at debug level; trace is the
        Skill node = SkillTree.byUnlock(key);
        LOGGER.trace(
                "Denied {} (key {}, node {}, nodeId {}, learned {})",
                abilityId, key,
                node == null ? "none" : node.path(),
                node == null ? "none" : node.id(),
                node != null && ninjaData.getSkillData().getUnlocked().contains(node.id()));
        return false;
    }
}
