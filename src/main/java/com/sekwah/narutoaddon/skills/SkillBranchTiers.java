package com.sekwah.narutoaddon.skills;

import java.util.HashMap;
import java.util.Map;

/**
 * Branch-gating data: the required branch tier for every unlock node (188 nodes) and the
 * per-branch node-count thresholds that define those tiers. Passive/root nodes default to 0.
 * Source of truth for the numbers: notes/research/progression/branch-gating.md sections 4-5.
 */
public final class SkillBranchTiers {

    private static final Map<String, Integer> NODE_TIERS = new HashMap<>();
    static {
        // ATHLETICS
        NODE_TIERS.put("agility_adhesion", 3);
        NODE_TIERS.put("agility_beast_carry", 1);
        NODE_TIERS.put("agility_blade_rain", 3);
        NODE_TIERS.put("agility_jump", 1);
        NODE_TIERS.put("agility_shunshin", 2);
        NODE_TIERS.put("agility_water_walk", 1);
        // BYAKUGAN
        NODE_TIERS.put("byakugan_air_palm", 4);
        NODE_TIERS.put("byakugan_circular_block", 4);
        NODE_TIERS.put("byakugan_collapse", 4);
        NODE_TIERS.put("byakugan_eye", 0);
        NODE_TIERS.put("byakugan_grip", 3);
        NODE_TIERS.put("byakugan_palm_lance", 4);
        NODE_TIERS.put("byakugan_pool", 2);
        NODE_TIERS.put("byakugan_pure_flow", 2);
        NODE_TIERS.put("byakugan_rotation", 1);
        NODE_TIERS.put("byakugan_scale", 2);
        NODE_TIERS.put("byakugan_sixty_four", 4);
        NODE_TIERS.put("byakugan_sonar", 3);
        NODE_TIERS.put("byakugan_surgical", 3);
        NODE_TIERS.put("juken_purge", 3);
        NODE_TIERS.put("juken_stance", 2);
        // CLONES
        NODE_TIERS.put("agility_shuriken_shadow", 1);
        NODE_TIERS.put("clone_medic", 2);
        NODE_TIERS.put("clone_meditation", 0);
        NODE_TIERS.put("clone_multi", 3);
        NODE_TIERS.put("clone_recall", 0);
        NODE_TIERS.put("clone_sacrifice", 3);
        NODE_TIERS.put("clone_shadow", 0);
        NODE_TIERS.put("clone_sparring", 2);
        NODE_TIERS.put("clone_storage", 4);
        NODE_TIERS.put("labour_chop", 3);
        NODE_TIERS.put("labour_fish", 3);
        NODE_TIERS.put("labour_guard", 0);
        NODE_TIERS.put("labour_hunt", 0);
        NODE_TIERS.put("labour_mine", 3);
        NODE_TIERS.put("labour_worker", 0);
        // DHARMA
        NODE_TIERS.put("armor_collapse", 4);
        NODE_TIERS.put("black_rod_throw", 3);
        NODE_TIERS.put("cube_summon", 3);
        NODE_TIERS.put("dharma_aura", 3);
        NODE_TIERS.put("dharma_eye", 0);
        NODE_TIERS.put("dharma_gate", 2);
        NODE_TIERS.put("dharma_hack", 4);
        NODE_TIERS.put("dharma_lock", 3);
        NODE_TIERS.put("dharma_pocket", 2);
        NODE_TIERS.put("dharma_wheel", 3);
        NODE_TIERS.put("dimension_banish", 4);
        NODE_TIERS.put("size_shift", 4);
        NODE_TIERS.put("space_drill", 3);
        // EARTH
        NODE_TIERS.put("elem_earth_wall", 3);
        NODE_TIERS.put("elem_ore_excavation", 1);
        NODE_TIERS.put("elem_ore_sense", 3);
        NODE_TIERS.put("elem_ore_vein", 2);
        NODE_TIERS.put("elem_wide_dig", 2);
        // FIRE
        NODE_TIERS.put("elem_campfire", 2);
        NODE_TIERS.put("elem_fire", 1);
        NODE_TIERS.put("elem_fire_breath", 3);
        // GATES
        NODE_TIERS.put("body_eight_gates", 1);
        NODE_TIERS.put("taijutsu_gate_elephant", 4);
        NODE_TIERS.put("taijutsu_gate_peacock", 2);
        NODE_TIERS.put("taijutsu_gate_tiger", 3);
        // KENJUTSU
        NODE_TIERS.put("ken_bleeding_blade", 2);
        NODE_TIERS.put("ken_field_repair", 1);
        NODE_TIERS.put("ken_elemental_edge", 3);
        NODE_TIERS.put("ken_hiramekarei", 4);
        NODE_TIERS.put("ken_kabutowari", 4);
        NODE_TIERS.put("ken_kamae", 2);
        NODE_TIERS.put("ken_kesa_giri", 2);
        NODE_TIERS.put("ken_kiba", 4);
        NODE_TIERS.put("ken_kubikiribocho", 4);
        NODE_TIERS.put("ken_kusa_giri", 2);
        NODE_TIERS.put("ken_nuibari", 4);
        NODE_TIERS.put("ken_samehada", 4);
        NODE_TIERS.put("ken_shibuki", 4);
        NODE_TIERS.put("taijutsu_blade_parry", 1);
        NODE_TIERS.put("taijutsu_bone_tools", 2);
        NODE_TIERS.put("taijutsu_camellia_dance", 3);
        NODE_TIERS.put("taijutsu_vacuum_blade", 3);
        // MEDICINE
        NODE_TIERS.put("body_feeding", 1);
        NODE_TIERS.put("body_regen", 3);
        NODE_TIERS.put("body_shield", 2);
        // MIND
        NODE_TIERS.put("mind_face_swap", 4);
        NODE_TIERS.put("mind_genjutsu", 0);
        NODE_TIERS.put("mind_henge", 2);
        NODE_TIERS.put("mind_kai", 2);
        NODE_TIERS.put("mind_nightvision", 1);
        NODE_TIERS.put("mind_player_genjutsu", 4);
        NODE_TIERS.put("mind_sensing", 1);
        NODE_TIERS.put("mind_shadow_grab", 3);
        NODE_TIERS.put("mind_silence", 3);
        NODE_TIERS.put("mind_smoke", 2);
        NODE_TIERS.put("mind_transfer", 3);
        // RINNEGAN
        NODE_TIERS.put("eye_absorb", 2);
        NODE_TIERS.put("eye_asura", 3);
        NODE_TIERS.put("eye_attract", 1);
        NODE_TIERS.put("eye_chains", 4);
        NODE_TIERS.put("eye_limbo", 4);
        NODE_TIERS.put("eye_naraka", 3);
        NODE_TIERS.put("eye_push", 2);
        NODE_TIERS.put("eye_residual", 3);
        NODE_TIERS.put("eye_rinnegan", 0);
        NODE_TIERS.put("eye_rod", 2);
        NODE_TIERS.put("eye_shell", 4);
        NODE_TIERS.put("eye_tensei", 4);
        NODE_TIERS.put("eye_transfer", 4);
        NODE_TIERS.put("rinnegan_prison", 4);
        // SAGE
        NODE_TIERS.put("body_sage_mode", 0);
        NODE_TIERS.put("body_senjutsu", 0);
        NODE_TIERS.put("body_great_regeneration", 2);
        NODE_TIERS.put("body_impure_resurrection", 4);
        NODE_TIERS.put("medical_katsuyu", 2);
        NODE_TIERS.put("sage_chakra_cloak", 3);
        NODE_TIERS.put("sage_curse_seal_one", 1);
        NODE_TIERS.put("sage_curse_seal_two", 2);
        NODE_TIERS.put("sage_divided_cloak", 4);
        NODE_TIERS.put("sage_guardian", 1);
        NODE_TIERS.put("sage_orochimaru_body", 2);
        NODE_TIERS.put("sage_perfect_cloak", 4);
        NODE_TIERS.put("sage_seal_break", 4);
        NODE_TIERS.put("sage_seal_vessel", 3);
        NODE_TIERS.put("sage_tailed_ball", 4);
        NODE_TIERS.put("sage_tailed_cloak", 4);
        // SENRIGAN
        NODE_TIERS.put("senrigan_deathmark", 4);
        NODE_TIERS.put("senrigan_deathstep", 4);
        NODE_TIERS.put("senrigan_evasion", 3);
        NODE_TIERS.put("senrigan_eye", 1);
        NODE_TIERS.put("senrigan_flight", 2);
        NODE_TIERS.put("senrigan_freecam", 4);
        NODE_TIERS.put("senrigan_guidance", 3);
        NODE_TIERS.put("senrigan_pulse", 3);
        NODE_TIERS.put("senrigan_sight", 2);
        NODE_TIERS.put("senrigan_world", 4);
        // SHARINGAN
        NODE_TIERS.put("mind_intent_reading", 1);
        NODE_TIERS.put("sharingan_amaterasu", 3);
        NODE_TIERS.put("sharingan_chakra_trail", 2);
        NODE_TIERS.put("sharingan_eye", 1);
        NODE_TIERS.put("sharingan_illusory_double", 3);
        NODE_TIERS.put("sharingan_izanagi", 4);
        NODE_TIERS.put("sharingan_izanami", 4);
        NODE_TIERS.put("sharingan_kagutsuchi", 4);
        NODE_TIERS.put("sharingan_kotoamatsukami", 4);
        NODE_TIERS.put("sharingan_kurai", 3);
        NODE_TIERS.put("sharingan_suggestion", 2);
        NODE_TIERS.put("sharingan_susanoo", 4);
        NODE_TIERS.put("sharingan_susanoo_kagutsuchi", 4);
        NODE_TIERS.put("sharingan_tsukuyomi", 3);
        // SIX_PATHS
        NODE_TIERS.put("six_paths_form", 4);
        NODE_TIERS.put("six_paths_guard", 3);
        NODE_TIERS.put("six_paths_launch", 3);
        NODE_TIERS.put("six_paths_mode", 3);
        NODE_TIERS.put("six_paths_yin_yang", 2);
        // SPACE
        NODE_TIERS.put("space_adaptation", 0);
        // Kamui and its phasing are the reason the SPACE branch exists as a theme, not a tax on the
        // technique: the eye, the Elder Guardian and the scroll are their real gates, so neither
        // unlock charges SPACE branch nodes.
        NODE_TIERS.put("space_kamui", 0);
        // The travel rift is its own 100-point art behind the Sharingan and the two Kamui nodes.
        NODE_TIERS.put("space_worldwalk", 0);
        NODE_TIERS.put("space_marker", 1);
        NODE_TIERS.put("space_phasing", 0);
        NODE_TIERS.put("space_silencer", 1);
        NODE_TIERS.put("space_thread", 2);
        NODE_TIERS.put("space_workbench", 0);
        // TAIJUTSU
        NODE_TIERS.put("body_fist", 1);
        NODE_TIERS.put("taijutsu_bone_bullets", 3);
        NODE_TIERS.put("taijutsu_chakra_seal_bomb", 2);
        NODE_TIERS.put("taijutsu_drunken_fist", 2);
        NODE_TIERS.put("taijutsu_flame_fist", 3);
        NODE_TIERS.put("taijutsu_palm_block", 2);
        NODE_TIERS.put("taijutsu_projectile_cut", 2);
        NODE_TIERS.put("taijutsu_size_expansion", 3);
        NODE_TIERS.put("taijutsu_water_hand", 3);
        // TENSEIGAN
        NODE_TIERS.put("flesh_rupture", 4);
        NODE_TIERS.put("golden_wheel", 4);
        NODE_TIERS.put("gravity_drill", 4);
        NODE_TIERS.put("gravity_press", 4);
        NODE_TIERS.put("gravity_well", 3);
        NODE_TIERS.put("orb_cocoon", 4);
        NODE_TIERS.put("orb_shot", 4);
        NODE_TIERS.put("otsutsuki_will", 4);
        NODE_TIERS.put("projectile_reflect", 4);
        NODE_TIERS.put("telekinesis_loot", 3);
        NODE_TIERS.put("tenseigan_eye", 0);
        NODE_TIERS.put("tenseigan_jump", 2);
        NODE_TIERS.put("tenseigan_meteor", 3);
        NODE_TIERS.put("tenseigan_orbs", 3);
        NODE_TIERS.put("tenseigan_trajectory", 2);
        NODE_TIERS.put("zero_gravity", 4);
        // WATER
        NODE_TIERS.put("elem_irrigation", 3);
        NODE_TIERS.put("elem_water", 1);
        NODE_TIERS.put("elem_water_breath", 2);
        // WIND
        NODE_TIERS.put("elem_lightning_mode", 1);
        NODE_TIERS.put("elem_rasengan", 3);
        NODE_TIERS.put("elem_rasenshuriken", 4);
        NODE_TIERS.put("elem_wind_breath", 0);
        // WOOD
        NODE_TIERS.put("elem_mokuton_growth", 1);
        NODE_TIERS.put("elem_wood_breath", 2);
    }

    private static final Map<SkillBranch, int[]> THRESHOLDS = new HashMap<>();
    static {
        THRESHOLDS.put(SkillBranch.CORE, new int[] {0, 6, 11, 15, 21, 26});
        THRESHOLDS.put(SkillBranch.ATHLETICS, new int[] {0, 3, 4, 6, 7, 7});
        // The eight gates are a separate ladder in ProgressionRules#taijutsuCap and still ask for the
        // whole branch: 16 nodes opened, all of them.
        THRESHOLDS.put(SkillBranch.TAIJUTSU, new int[] {0, 3, 6, 8, 10, 13, 16});
        THRESHOLDS.put(SkillBranch.KENJUTSU, new int[] {0, 2, 4, 8, 10, 10});
        THRESHOLDS.put(SkillBranch.MEDICINE, new int[] {0, 1, 2, 3, 4, 5});
        THRESHOLDS.put(SkillBranch.FIRE, new int[] {0, 1, 2, 3, 4, 5});
        THRESHOLDS.put(SkillBranch.WATER, new int[] {0, 1, 2, 3, 4, 5});
        THRESHOLDS.put(SkillBranch.EARTH, new int[] {0, 2, 4, 5, 7, 8});
        THRESHOLDS.put(SkillBranch.WIND, new int[] {0, 2, 4, 5, 7, 8});
        THRESHOLDS.put(SkillBranch.WOOD, new int[] {0, 1, 2, 3, 4, 5});
        THRESHOLDS.put(SkillBranch.CLONES, new int[] {0, 5, 8, 12, 15, 20});
        THRESHOLDS.put(SkillBranch.SPACE, new int[] {0, 2, 4, 6, 8, 10});
        THRESHOLDS.put(SkillBranch.MIND, new int[] {0, 4, 7, 11, 14, 17});
        // Tier 2 opens one node early (7 instead of the formula's 8): the sage branch is short
        // and the cursed seal line, the Katsuyu pact and Orochimaru's body all sit there, so
        // asking for eight nodes pushed the second stage past the whole early chain.
        THRESHOLDS.put(SkillBranch.SAGE, new int[] {0, 4, 7, 11, 13, 19});
        THRESHOLDS.put(SkillBranch.GATES, new int[] {0, 2, 4, 5, 7, 8});
        THRESHOLDS.put(SkillBranch.SHARINGAN, new int[] {0, 5, 9, 12, 15, 22});
        THRESHOLDS.put(SkillBranch.RINNEGAN, new int[] {0, 5, 9, 12, 15, 21});
        THRESHOLDS.put(SkillBranch.BYAKUGAN, new int[] {0, 5, 10, 14, 18, 23});
        THRESHOLDS.put(SkillBranch.DHARMA, new int[] {0, 5, 9, 12, 18, 22});
        THRESHOLDS.put(SkillBranch.TENSEIGAN, new int[] {0, 5, 10, 12, 15, 25});
        THRESHOLDS.put(SkillBranch.SENRIGAN, new int[] {0, 3, 6, 8, 11, 15});
        THRESHOLDS.put(SkillBranch.SIX_PATHS, new int[] {0, 3, 5, 8, 10, 12});
    }

    private SkillBranchTiers() {
    }

    /** Required branch tier for a skill node; 0 for passive/root/unlisted nodes. */
    public static int requiredBranchTier(Skill skill) {
        if (skill == null) {
            return 0;
        }
        return requiredBranchTier(skill.path());
    }

    /** Required branch tier by node path; 0 when unlisted. */
    public static int requiredBranchTier(String path) {
        if (path == null) {
            return 0;
        }
        Integer value = NODE_TIERS.get(path);
        return value == null ? 0 : value;
    }

    /** Per-branch node-count thresholds, index = tier (thresholds[0] == 0). */
    public static int[] thresholds(SkillBranch branch) {
        int[] value = THRESHOLDS.get(branch);
        if (value == null) {
            return new int[] {0};
        }
        return value.clone();
    }

    /** Node count required to reach the given tier in a branch (0 for tier 0). */
    public static int threshold(SkillBranch branch, int tier) {
        int[] value = THRESHOLDS.get(branch);
        if (value == null || tier < 0 || tier >= value.length) {
            return 0;
        }
        return value[tier];
    }

    /**
     * Per-node overrides of the node count, for the rare node that should open a step earlier than
     * its tier's ladder asks. The tier itself stays where it is - only this node's price is lowered,
     * so neighbours on the same tier are not dragged along.
     */
    private static final Map<String, Integer> NODE_COUNT_OVERRIDES = new HashMap<>();
    static {
        // The Six Paths mode is the branch's own gate: the Yin-Yang heal and all three Truth-Seeking
        // arms require it as a base technique, so before it is bought only seven branch nodes exist
        // (base, flight, regen, immunity, gate, void, orbs). The ladder's eight asked for the eighth
        // node while every eighth node was locked behind the mode itself - a permanent 7/8.
        NODE_COUNT_OVERRIDES.put("six_paths_mode", 7);
        // The first two cloaks must not hide the Warden behind the branch ladder. Without Sage Mode
        // (Warden) and the scroll-only nodes, SAGE offers exactly eight buyable nodes; the chakra
        // cloak's tier-3 price of 11 therefore required Sage Mode, making the beginner cloak harder
        // than the mode it grows into. Seven leaves one optional node out and keeps it in the
        // Overworld/Ocean Monument stage.
        NODE_COUNT_OVERRIDES.put("sage_chakra_cloak", 7);
        // The tailed cloak is documented as "chakra cloak + Wither". After the cloak the branch can
        // offer nine nodes without a scroll or the Warden; the tier-4 price of 13 instead forced the
        // Curse Seal II scroll (the only non-circular 13th node) on top of the Warden, so the price
        // is the nine nodes the documented route actually has.
        NODE_COUNT_OVERRIDES.put("sage_tailed_cloak", 9);
        // The Senrigan's pulse is the branch's first real technique and should not wait for the
        // whole third-tier ladder: seven nodes opened, not eight.
        NODE_COUNT_OVERRIDES.put("senrigan_pulse", 7);
        // Tsukuyomi sits on the branch's third tier, where the ladder asks for 12 nodes. The owner
        // wants it to open together with the Mangekyo techniques of the fourth tier instead, so it
        // carries its own price of fifteen nodes whatever the ladder says.
        NODE_COUNT_OVERRIDES.put("sharingan_tsukuyomi", 15);
    }

    /**
     * Node count this specific skill asks for: its branch tier's threshold, or its own override.
     * This is what every purchase gate and the menu's "need N more nodes" line must read, so a node
     * with a lower price is cheap everywhere instead of only in the packet that checks it.
     */
    public static int requiredNodeCount(Skill skill) {
        if (skill == null) {
            return 0;
        }
        Integer override = NODE_COUNT_OVERRIDES.get(skill.path());
        if (override != null) {
            return override;
        }
        return threshold(skill.branch(), skill.requiredBranchTier());
    }

    /** Highest tier defined for a branch. */
    public static int maxTier(SkillBranch branch) {
        int[] value = THRESHOLDS.get(branch);
        return value == null ? 0 : value.length - 1;
    }
}
