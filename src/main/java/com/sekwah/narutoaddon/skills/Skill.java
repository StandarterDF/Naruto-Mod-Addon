package com.sekwah.narutoaddon.skills;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * One node of the skill tree.
 *
 * <p>The table in the static block is the whole tree: a node's branch, where it sits on the board,
 * what it costs in skill points, what it grants and which nodes have to be learned first. Adding
 * a new node is one line there plus its two language keys - nothing else has to be touched, because
 * the screen lays the tree out from {@link #x()} and {@link #y()} and the rest of the game only ever
 * asks {@link SkillTree#bonus} or {@link SkillTree#hasUnlock}.</p>
 *
 * <p>There are two kinds of node. A stat node grants one {@link SkillEffect} and is created with
 * {@link #node}; an unlock node teaches a mechanic or a technique and is created with
 * {@link #unlock}, carrying a key like {@code ability:fireball} or {@code worker:mine}. The unlock
 * keys are what the rest of the game asks for, so a new technique only has to be listed here to be
 * pulled behind the tree.</p>
 *
 * <p>This is not an enum: a tree that grows in every direction reads far better as a table, and the
 * branches need to be free to spread into negative coordinates. Everything else only ever sees
 * {@link #all()}.</p>
 *
 * <h2>The sections and the branches</h2>
 * <p>The tree is two levels deep. A {@link SkillSection} is only a grouping on the top row of the tab
 * bar (the physical path, the elements, the special techniques, the eye bloodlines) and holds no
 * nodes. Each {@link SkillBranch} inside it is its own board with its own centre and is bought on its
 * own: the centre has no prerequisites, everything else in the branch hangs off it or off another
 * node of the same branch, and there are deliberately no links from one branch to another. That way
 * the centre is the whole entry price of a discipline - once it is paid a caster is free to go for
 * whatever technique they want, without having to walk a cross-country route through four other
 * trees first.</p>
 *
 * <p>A branch only ever carries what belongs to it: the elemental boards hold their element's
 * techniques and the passives that train them, the clone board holds the clones and the worker
 * trades, and raw stats stay in {@link SkillBranch#CORE}. That is what keeps a "fire" tab from
 * turning into a second stat tree.</p>
 *
 * <p>The dependencies that are kept are the ones that are really there: a clone variant waits on the
 * plain shadow clone, the worker trades wait on the clone they are worked by, the rasenshuriken waits
 * on the rasengan, sage mode waits on gathering nature energy. The elemental breaths are independent
 * of each other on purpose - there is no reason a caster who can breathe fire should have had to
 * learn to breathe water first.</p>
 *
 * <h2>How a board is laid out</h2>
 * <p>Inside a tab the placement follows a few rules; they keep a link from reading as a mistake:</p>
 * <ul>
 *     <li>a technique never hangs directly off another technique: between two of them there is
 *     always a passive "training" node, so the chain reads technique - practice - technique;</li>
 *     <li>a node and the node it requires normally stand at most two grid steps apart (four for the
 *     star spokes leaving a tab centre);</li>
 *     <li>a chain runs in a straight line and siblings sit side by side;</li>
 *     <li>two parents of one node are mirrored around it, so the two links meet in a symmetric V;</li>
 *     <li>the families of one tab keep out of each other's quadrants.</li>
 * </ul>
 * <p>{@code tools/skilltree_preview.py} renders this table offline and lints it against those rules,
 * so a layout can be planned (and looked at) without launching the game.</p>
 */
public final class Skill {

    private static final List<Skill> ALL = new ArrayList<>();

    /**
     * The techniques that are not only learned but found: their node also asks for the matching
     * scroll, so the tree's deepest secrets have to be dug out of the world before they can be
     * bought. Everything else is learned with points alone.
     *
     * <p>A technique may only be listed here when its scroll actually drops somewhere. The ones
     * whose scroll was removed from the loot in favour of a boss milestone - Rasenshuriken
     * (Ender Dragon), Kamui (Elder Guardian), Sage Mode (Warden), the tailed and settled cloaks
     * (Wither and Warden) and Six Paths (both Six Paths milestones) - are deliberately absent:
     * listing them without a scroll source made the node impossible to buy, and through
     * {@code baseRequirements} it also blocked every technique built on it. The Rinnegan scroll
     * (End City, fishing after the dragon) is reachable, so the eye node is gated on it.</p>
     */
    private static final Set<String> SCROLL_GATED = Set.of(
            "ability:rasengan",
            "ability:eight_gates",
            "ability:kamui_phasing",
            "ability:rinnegan",
            "ability:chibaku_tensei",
            "ability:sharingan",
            "ability:byakugan",
            "ability:multi_shadow_clone",
            "ability:curse_seal_two",
            "ability:seal_vessel",
            "ability:tailed_ball",
            "ability:divided_cloak",
            "ability:seal_break",
            "ability:gate_peacock",
            "ability:gate_tiger",
            "ability:gate_elephant",
            "ability:amaterasu",
            "ability:kagutsuchi",
            "ability:susanoo",
            "ability:tsukuyomi",
            "ability:izanagi",
            "ability:izanami",
            "ability:senrigan",
            "ability:senrigan_sight",
            "ability:senrigan_flight",
            "ability:senrigan_evasion",
            "ability:senrigan_guidance",
            "ability:senrigan_pulse",
            "ability:senrigan_freecam",
            "ability:senrigan_deathmark",
            "ability:senrigan_deathstep",
            "ability:senrigan_world",
            "ability:kotoamatsukami",
            "ability:tenseigan",
            "ability:gravity_well",
            "ability:telekinesis_loot",
            "ability:projectile_reflect",
            "ability:gravity_press",
            "ability:zero_gravity",
            "ability:orb_shot",
            "ability:orb_cocoon",
            "ability:golden_wheel",
            "ability:flesh_rupture",
            "ability:gravity_drill",
            "ability:otsutsuki_will",
            "ability:dharma_eye",
            "ability:dimension_step",
            "ability:sewing_pocket",
            "ability:sewing_lock",
            "ability:size_shift",
            "ability:dimension_banish",
            "ability:armor_collapse",
            "ability:space_drill",
            "ability:black_rod_throw",
            "ability:cube_summon",
            "ability:impure_resurrection");
    static {

        // =====================================================================================
        // 1. PHYSICAL PATH - raw pools, mobility, hand-to-hand and medical ninjutsu.
        //
        // CORE - Core: health, armour, chakra reserve and regeneration, cost and cooldown.
        node("root", SkillBranch.CORE, 0, 0, 4,
                SkillEffect.ALL_ROUNDED, 6f);
        node("body_vigor", SkillBranch.CORE, -1, -1, 10,
                SkillEffect.MAX_HEALTH, 1f, "root");
        node("body_hearty", SkillBranch.CORE, -1, -2, 19,
                SkillEffect.MAX_HEALTH, 1f, "body_vigor");
        node("body_tough", SkillBranch.CORE, -2, -2, 27,
                SkillEffect.MAX_HEALTH, 4f, "body_hearty");
        node("body_unbreak", SkillBranch.CORE, -3, -2, 36,
                SkillEffect.MAX_HEALTH, 6f, "body_tough");
        node("body_skin", SkillBranch.CORE, -1, 0, 14,
                SkillEffect.ARMOR, 1f, "root");
        node("body_iron", SkillBranch.CORE, -1, 1, 21,
                SkillEffect.ARMOR, 1f, "body_skin");
        node("body_plate", SkillBranch.CORE, -2, 1, 26,
                SkillEffect.ARMOR, 1f, "body_iron");
        node("chakra_reserve", SkillBranch.CORE, 0, -1, 13,
                SkillEffect.MAX_CHAKRA, 15f, "root");
        node("chakra_pool", SkillBranch.CORE, 0, -2, 19,
                SkillEffect.MAX_CHAKRA, 25f, "chakra_reserve");
        node("chakra_deep", SkillBranch.CORE, 1, -2, 26,
                SkillEffect.MAX_CHAKRA, 35f, "chakra_pool");
        node("chakra_pinnacle", SkillBranch.CORE, 2, -2, 36,
                SkillEffect.MAX_CHAKRA, 50f, "chakra_deep");
        node("chakra_flow", SkillBranch.CORE, 1, -1, 11,
                SkillEffect.CHAKRA_REGEN, 0.20f, "root");
        node("chakra_stream", SkillBranch.CORE, 2, -1, 17,
                SkillEffect.CHAKRA_REGEN, 0.25f, "chakra_flow");
        node("chakra_current", SkillBranch.CORE, 3, -1, 24,
                SkillEffect.CHAKRA_REGEN, 0.30f, "chakra_stream");
        node("control_flow", SkillBranch.CORE, 4, -1, 16,
                SkillEffect.CHAKRA_REGEN, 0.20f, "chakra_current");
        node("control_meditation", SkillBranch.CORE, 4, -2, 23,
                SkillEffect.CHAKRA_REGEN, 0.25f, "control_flow");
        node("chakra_ocean", SkillBranch.CORE, 3, -2, 42,
                SkillEffect.CHAKRA_REGEN, 0.45f, "control_meditation");
        node("control_focus", SkillBranch.CORE, 1, 0, 10,
                SkillEffect.COST_REDUCTION, 0.02f, "root");
        node("control_efficient", SkillBranch.CORE, 2, 0, 14,
                SkillEffect.COST_REDUCTION, 0.02f, "control_focus");
        node("control_frugal", SkillBranch.CORE, 3, 0, 19,
                SkillEffect.COST_REDUCTION, 0.02f, "control_efficient");
        node("control_economy", SkillBranch.CORE, 4, 0, 25,
                SkillEffect.COST_REDUCTION, 0.03f, "control_frugal");
        node("control_swift", SkillBranch.CORE, 0, 1, 14,
                SkillEffect.COOLDOWN_REDUCTION, 0.02f, "root");
        node("control_precision", SkillBranch.CORE, 1, 1, 19,
                SkillEffect.COOLDOWN_REDUCTION, 0.02f, "control_swift");
        node("control_mastery", SkillBranch.CORE, 2, 1, 25,
                SkillEffect.COOLDOWN_REDUCTION, 0.03f, "control_precision");
        node("control_zen", SkillBranch.CORE, 3, 1, 34,
                SkillEffect.COOLDOWN_REDUCTION, 0.05f, "control_mastery");
        //
        // ATHLETICS - Athletics: speed, stamina, the substitution, the double jump and water walking.
        node("agility_swift", SkillBranch.ATHLETICS, 1, 0, 10,
                SkillEffect.MOVEMENT_SPEED, 0.004f, "endurance");
        node("agility_reflex", SkillBranch.ATHLETICS, 2, 0, 14,
                SkillEffect.MOVEMENT_SPEED, 0.004f, "agility_swift");
        node("agility_drift", SkillBranch.ATHLETICS, 3, 0, 33,
                SkillEffect.MOVEMENT_SPEED, 0.004f, "agility_reflex");
        node("agility_dash", SkillBranch.ATHLETICS, 4, 0, 25,
                SkillEffect.MOVEMENT_SPEED, 0.006f, "agility_drift");
        node("agility_blur", SkillBranch.ATHLETICS, 4, 1, 32,
                SkillEffect.MOVEMENT_SPEED, 0.008f, "agility_dash");
        node("agility_gale", SkillBranch.ATHLETICS, 3, 1, 40,
                SkillEffect.MOVEMENT_SPEED, 0.01f, "agility_blur");
        node("agility_legend", SkillBranch.ATHLETICS, 3, 2, 42,
                SkillEffect.MOVEMENT_SPEED, 0.012f, "agility_gale");
        node("endurance", SkillBranch.ATHLETICS, 0, 0, 12,
                SkillEffect.STAMINA_REGEN, 0.08f);
        unlock("agility_shuriken_shadow", SkillBranch.CLONES, 1, 1, 20,
                "ability:shuriken_shadow", "clone_focus");
        unlock("agility_beast_carry", SkillBranch.ATHLETICS, 0, 1, 24,
                "ability:beast_carry", "endurance");
        unlock("agility_shunshin", SkillBranch.ATHLETICS, 0, -1, 22,
                "ability:chakra_dash", "endurance");
        unlock("agility_water_walk", SkillBranch.ATHLETICS, 1, -1, 21,
                "ability:water_walk", "endurance");
        unlock("agility_adhesion", SkillBranch.ATHLETICS, 1, -2, 21,
                "ability:chakra_adhesion", "endurance");
        node("sub_instinct", SkillBranch.ATHLETICS, -1, 1, 15,
                SkillEffect.MAX_SUBSTITUTIONS, 1f, "endurance");
        node("sub_reserve", SkillBranch.ATHLETICS, -1, 2, 18,
                SkillEffect.MAX_SUBSTITUTIONS, 1f, "sub_instinct");
        node("sub_mastery", SkillBranch.ATHLETICS, -1, 3, 21,
                SkillEffect.MAX_SUBSTITUTIONS, 1f, "sub_reserve");
        node("sub_legend", SkillBranch.ATHLETICS, 0, 3, 24,
                SkillEffect.MAX_SUBSTITUTIONS, 1f, "sub_mastery");
        node("endurance_regen", SkillBranch.ATHLETICS, 1, 3, 26,
                SkillEffect.SUBSTITUTION_REGEN, 0.3f, "sub_legend");
        node("endurance_veil", SkillBranch.ATHLETICS, 2, 3, 24,
                SkillEffect.SUBSTITUTION_INVISIBILITY, 10f, "endurance_regen");
        node("body_lungs", SkillBranch.ATHLETICS, -1, -2, 14,
                SkillEffect.MAX_STAMINA, 20f, "endurance");
        node("agility_spring", SkillBranch.ATHLETICS, -2, -2, 18,
                SkillEffect.MAX_STAMINA, 20f, "body_lungs");
        node("body_breathe", SkillBranch.ATHLETICS, -3, -2, 20,
                SkillEffect.MAX_STAMINA, 40f, "agility_spring");
        node("body_ironlungs", SkillBranch.ATHLETICS, -3, -1, 20,
                SkillEffect.MAX_STAMINA, 40f, "body_breathe");
        node("body_reservoir", SkillBranch.ATHLETICS, -4, -1, 44,
                SkillEffect.MAX_STAMINA, 60f, "body_ironlungs");
        node("body_endurance", SkillBranch.ATHLETICS, -1, 0, 16,
                SkillEffect.STAMINA_REGEN, 0.16f, "endurance");
        node("agility_breath", SkillBranch.ATHLETICS, -2, 0, 16,
                SkillEffect.STAMINA_REGEN, 0.16f, "body_endurance");
        node("agility_grip", SkillBranch.ATHLETICS, -2, 1, 25,
                SkillEffect.STAMINA_REGEN, 0.12f, "agility_breath");
        node("body_steady", SkillBranch.ATHLETICS, -2, 2, 27,
                SkillEffect.STAMINA_REGEN, 0.16f, "agility_grip");
        node("body_heart", SkillBranch.ATHLETICS, -2, 3, 45,
                SkillEffect.STAMINA_REGEN, 0.20f, "body_steady");
        unlock("agility_jump", SkillBranch.ATHLETICS, 1, 1, 20,
                "ability:double_jump", "endurance");
        node("endurance_jump", SkillBranch.ATHLETICS, 1, 2, 21,
                SkillEffect.DOUBLE_JUMP_POWER, 0.25f, "agility_jump");
        node("endurance_jump2", SkillBranch.ATHLETICS, 0, 2, 28,
                SkillEffect.DOUBLE_JUMP_POWER, 0.35f, "endurance_jump");
        node("endurance_charge", SkillBranch.ATHLETICS, -1, -1, 18,
                SkillEffect.CHAKRA_CHARGE_RATE, 0.3f, "endurance");
        node("endurance_landing", SkillBranch.ATHLETICS, -2, -1, 21,
                SkillEffect.SOFT_LANDING, 0.3f, "endurance_charge");
        //
        // TAIJUTSU - Taijutsu: unarmed damage, the chakra fist and the Eight Gates.
        node("agility_mighty", SkillBranch.TAIJUTSU, 1, 0, 15,
                SkillEffect.ATTACK_DAMAGE, 1f, "taijutsu");
        node("agility_power", SkillBranch.TAIJUTSU, 2, 0, 20,
                SkillEffect.ATTACK_DAMAGE, 1f, "agility_mighty");
        node("agility_fury", SkillBranch.TAIJUTSU, 2, -1, 30,
                SkillEffect.ATTACK_DAMAGE, 1f, "agility_power");
        node("agility_perfect", SkillBranch.TAIJUTSU, 2, -2, 42,
                SkillEffect.ATTACK_DAMAGE, 3f, "agility_fury");
        node("tech_body", SkillBranch.TAIJUTSU, 0, -1, 12,
                SkillEffect.COST_REDUCTION, 0.02f, "taijutsu");
        unlock("body_fist", SkillBranch.TAIJUTSU, 0, -2, 15,
                "ability:chakra_fist", "tech_body");
        node("body_balance", SkillBranch.TAIJUTSU, 0, 1, 40,
                SkillEffect.STAMINA_REGEN, 0.12f, "taijutsu");
        unlock("taijutsu_projectile_cut", SkillBranch.TAIJUTSU, 3, -1, 26,
                "ability:projectile_cut", "agility_fury");
        unlock("taijutsu_drunken_fist", SkillBranch.TAIJUTSU, 2, 1, 32,
                "ability:drunken_fist", "agility_power");
        unlock("taijutsu_blade_parry", SkillBranch.KENJUTSU, 2, 3, 30,
                "ability:blade_parry", "ken_stance");
        unlock("taijutsu_vacuum_blade", SkillBranch.KENJUTSU, 3, 0, 32,
                "ability:vacuum_blade", "ken_great_blades");
        unlock("taijutsu_palm_block", SkillBranch.TAIJUTSU, -1, 1, 26,
                "ability:palm_block", "body_balance");
        node("kenjutsu", SkillBranch.KENJUTSU, 1, 0, 10,
                SkillEffect.ATTACK_DAMAGE, 1f);
        node("ken_whetstone", SkillBranch.KENJUTSU, 2, 1, 24,
                SkillEffect.STAMINA_REGEN, 0.12f, "kenjutsu");
        // The blade is mended by one technique now: the old CVCC whetstone duplicated the VBVV field
        // pass exactly, so the VBVV form is the one the tree teaches and the CVCC bind is gone.
        unlock("ken_field_repair", SkillBranch.KENJUTSU, 2, 0, 26,
                "ability:field_repair", "ken_whetstone");
        unlock("ken_kusa_giri", SkillBranch.KENJUTSU, 3, 2, 24,
                "ability:kusa_giri", "ken_whetstone");
        unlock("ken_kesa_giri", SkillBranch.KENJUTSU, 1, 1, 26,
                "ability:kesa_giri", "ken_whetstone");
        node("ken_stance", SkillBranch.KENJUTSU, 2, 2, 28,
                SkillEffect.ATTACK_DAMAGE, 0.5f, "ken_whetstone");
        unlock("ken_kamae", SkillBranch.KENJUTSU, 3, 3, 30,
                "ability:kamae", "ken_stance");
        unlock("ken_bleeding_blade", SkillBranch.KENJUTSU, 1, 2, 34,
                "ability:bleeding_blade", "ken_stance");
        unlock("ken_elemental_edge", SkillBranch.KENJUTSU, 1, 3, 46,
                "ability:elemental_edge", "ken_stance");
        node("ken_great_blades", SkillBranch.KENJUTSU, 4, 1, 40,
                SkillEffect.COOLDOWN_REDUCTION, 0.03f, "ken_whetstone");
        unlock("ken_hiramekarei", SkillBranch.KENJUTSU, 4, 2, 48,
                "ability:hiramekarei", "ken_great_blades");
        unlock("ken_shibuki", SkillBranch.KENJUTSU, 5, 1, 44,
                "ability:shibuki", "ken_great_blades");
        // The other five blades are not techniques of their own: their right-click art lives on
        // the item, so each one is taught by a mechanic node behind the same great-blade training.
        // Without it the blade still cuts and keeps its passive growth, but the art stays shut.
        unlock("ken_samehada", SkillBranch.KENJUTSU, 4, 0, 40,
                "mechanic:samehada_art", "ken_great_blades");
        unlock("ken_kubikiribocho", SkillBranch.KENJUTSU, 5, 0, 40,
                "mechanic:kubikiribocho_art", "ken_great_blades");
        unlock("ken_nuibari", SkillBranch.KENJUTSU, 6, 0, 40,
                "mechanic:nuibari_art", "ken_great_blades");
        unlock("ken_kiba", SkillBranch.KENJUTSU, 5, 2, 40,
                "mechanic:kiba_art", "ken_great_blades");
        unlock("ken_kabutowari", SkillBranch.KENJUTSU, 5, 3, 40,
                "mechanic:kabutowari_art", "ken_great_blades");
        unlock("taijutsu_camellia_dance", SkillBranch.KENJUTSU, -1, 0, 38,
                "ability:camellia_dance", "taijutsu_bone_tools");
        unlock("taijutsu_bone_tools", SkillBranch.KENJUTSU, 0, 0, 24,
                "ability:bone_tools", "kenjutsu");
        node("body_current", SkillBranch.TAIJUTSU, -1, 2, 28,
                SkillEffect.STAMINA_REGEN, 0.08f, "body_balance");
        unlock("taijutsu_flame_fist", SkillBranch.TAIJUTSU, -2, 2, 30,
                "ability:flame_fist", "body_current");
        unlock("taijutsu_water_hand", SkillBranch.TAIJUTSU, -1, 3, 26,
                "ability:water_hand", "body_current");
        unlock("taijutsu_size_expansion", SkillBranch.TAIJUTSU, -1, 0, 44,
                "ability:size_expansion", "body_balance");
        
        
        unlock("taijutsu_bone_bullets", SkillBranch.TAIJUTSU, 1, 1, 34,
                "ability:bone_bullets", "body_balance");
        unlock("taijutsu_chakra_seal_bomb", SkillBranch.TAIJUTSU, -1, -1, 24,
                "ability:chakra_seal_bomb", "tech_body");
        node("taijutsu", SkillBranch.TAIJUTSU, 0, 0, 10,
                SkillEffect.ATTACK_DAMAGE, 1f);
        //
        // MEDICINE - Medicine: feeding, regeneration and the chakra shield.
        node("technique", SkillBranch.MEDICINE, 0, 1, 15,
                SkillEffect.CHAKRA_REGEN, 0.25f);
        unlock("body_feeding", SkillBranch.MEDICINE, 1, 1, 21,
                "ability:chakra_feeding", "technique");
        unlock("body_shield", SkillBranch.MEDICINE, -1, 2, 40,
                "ability:chakra_shield", "technique");
        node("body_flow", SkillBranch.MEDICINE, 0, 2, 37,
                SkillEffect.CHAKRA_REGEN, 0.20f, "technique", "body_shield");
        unlock("body_regen", SkillBranch.MEDICINE, 0, 3, 45,
                "ability:chakra_regeneration", "body_flow", "body_shield");


        // =====================================================================================
        // 1b. EIGHT GATES - the inner gates as their own board inside "Special techniques".
        //
        // The gates are not ordinary taijutsu: they trade the body's own limits for stamina, and the
        // techniques that open them are useless to a caster who has not paid for the stamina to
        // survive them. Their own board keeps the taijutsu tab readable; they are a special
        // technique, not a section of the tree of their own.
        node("gates_core", SkillBranch.GATES, 0, 0, 25,
                SkillEffect.STAMINA_REGEN, 0.12f);
        node("gates_stamina", SkillBranch.GATES, 0, 1, 22,
                SkillEffect.MAX_STAMINA, 30f, "gates_core");
        node("gates_stamina2", SkillBranch.GATES, 0, 2, 30,
                SkillEffect.MAX_STAMINA, 40f, "gates_stamina");
        unlock("body_eight_gates", SkillBranch.GATES, -1, 0, 104,
                "ability:eight_gates", "gates_core");
        unlock("taijutsu_gate_peacock", SkillBranch.GATES, -1, -1, 44,
                "ability:gate_peacock", "body_eight_gates");
        unlock("taijutsu_gate_tiger", SkillBranch.GATES, -1, 1, 52,
                "ability:gate_tiger", "body_eight_gates");
        node("gates_flow", SkillBranch.GATES, -1, 2, 28,
                SkillEffect.STAMINA_REGEN, 0.08f, "taijutsu_gate_tiger");
        unlock("taijutsu_gate_elephant", SkillBranch.GATES, -2, 0, 60,
                "ability:gate_elephant", "body_eight_gates");

        // =====================================================================================
        // 2. NINJUTSU - one board per nature, each with its own centre.
        //
        // FIRE - Fire: the fireball, the campfire and the fire breath.
        node("elem_ember", SkillBranch.FIRE, 0, 0, 10,
                SkillEffect.COST_REDUCTION, 0.02f);
        unlock("elem_fire", SkillBranch.FIRE, 1, 0, 15,
                "ability:fireball", "elem_ember");
        unlock("elem_campfire", SkillBranch.FIRE, 0, 1, 10,
                "ability:campfire", "elem_ember");
        unlock("elem_fire_breath", SkillBranch.FIRE, 2, 1, 20,
                "ability:fire_breath", "elem_kindling");
        node("elem_kindling", SkillBranch.FIRE, 1, 1, 11,
                SkillEffect.COST_REDUCTION, 0.02f, "elem_fire");
        //
        // WATER - Water: the water bullet and the water breath.
        unlock("elem_water", SkillBranch.WATER, 1, 0, 15,
                "ability:water_bullet", "elem_spring");
        node("elem_tide", SkillBranch.WATER, 2, 0, 19,
                SkillEffect.COOLDOWN_REDUCTION, 0.02f, "elem_water");
        unlock("elem_water_breath", SkillBranch.WATER, 2, -1, 34,
                "ability:water_breath", "elem_tide");
        node("elem_spring", SkillBranch.WATER, 0, 0, 10,
                SkillEffect.COST_REDUCTION, 0.02f);
        unlock("elem_irrigation", SkillBranch.WATER, 2, 1, 22,
                "ability:suiton_watering", "elem_tide");
        unlock("elem_lightning_mode", SkillBranch.WIND, 4, 0, 40,
                "ability:lightning_mode", "elem_spiral");
        //
        // EARTH - Earth: ore excavation, the wide dig and ore sense.
        unlock("elem_ore_excavation", SkillBranch.EARTH, 1, 0, 10,
                "ability:ore_excavation", "elem_delving");
        node("elem_prospect", SkillBranch.EARTH, 1, 1, 40,
                SkillEffect.STAMINA_REGEN, 0.08f, "elem_ore_excavation");
        unlock("elem_ore_vein", SkillBranch.EARTH, 1, 2, 70,
                "ability:ore_vein_mining", "elem_prospect");
        node("elem_delving", SkillBranch.EARTH, 0, 0, 20,
                SkillEffect.STAMINA_REGEN, 0.12f);
        unlock("elem_wide_dig", SkillBranch.EARTH, 0, 1, 18,
                "ability:wide_dig", "elem_delving");
        unlock("elem_ore_sense", SkillBranch.EARTH, -1, 0, 18,
                "ability:ore_sense", "elem_delving");
        node("elem_strata", SkillBranch.EARTH, 0, -1, 16,
                SkillEffect.ARMOR, 1f, "elem_delving");
        unlock("elem_earth_wall", SkillBranch.EARTH, 1, -1, 24,
                "ability:earth_wall", "elem_strata");
        //
        // WIND - Wind: the wind breath, the rasengan and the rasenshuriken.
        node("elem_wind_step", SkillBranch.WIND, 0, 0, 20,
                SkillEffect.MOVEMENT_SPEED, 0.02f, "elem_gust");

        node("elem_gust", SkillBranch.WIND, 1, 0, 19,
                SkillEffect.COOLDOWN_REDUCTION, 0.02f);
        unlock("elem_wind_breath", SkillBranch.WIND, 2, 0, 34,
                "ability:wind_breath", "elem_gust");
        node("elem_spiral", SkillBranch.WIND, 3, 0, 28,
                SkillEffect.COST_REDUCTION, 0.02f, "elem_wind_breath");
        unlock("elem_rasengan", SkillBranch.WIND, 3, 1, 66,
                "ability:rasengan", "elem_spiral");
        node("elem_fusion", SkillBranch.WIND, 2, 1, 40,
                SkillEffect.COST_REDUCTION, 0.03f, "elem_rasengan");
        unlock("elem_rasenshuriken", SkillBranch.WIND, 1, 1, 112,
                "ability:rasenshuriken", "elem_fusion");
        //
        // WOOD - Wood: the growth breath.
        node("elem_growth", SkillBranch.WOOD, 1, 0, 18,
                SkillEffect.COST_REDUCTION, 0.02f, "elem_sap");
        unlock("elem_mokuton_growth", SkillBranch.WOOD, 1, -1, 26,
                "ability:mokuton_growth", "elem_growth");
        node("elem_bloom", SkillBranch.WOOD, 0, 1, 32,
                SkillEffect.CHAKRA_REGEN, 0.20f, "elem_sap");
        unlock("elem_wood_breath", SkillBranch.WOOD, 0, 2, 47,
                "ability:wood_breath", "elem_bloom");
        node("elem_sap", SkillBranch.WOOD, 0, 0, 14,
                SkillEffect.CHAKRA_REGEN, 0.10f);

        // =====================================================================================
        // 3. SPECIAL TECHNIQUES - clones, space, the mind and senjutsu.
        //
        // CLONES - Clones: every clone variant, the supply chest and the worker trades.
        node("clone_focus", SkillBranch.CLONES, 2, 1, 8,
                SkillEffect.MAX_CHAKRA, 10f);
        unlock("clone_shadow", SkillBranch.CLONES, 3, 1, 20,
                "ability:shadow_clone", "clone_focus");
        unlock("clone_medic", SkillBranch.CLONES, 3, 3, 30,
                "mechanic:clone_medic", "clone_drill");
        unlock("clone_sparring", SkillBranch.CLONES, 2, 0, 30,
                "ability:clone_sparring", "clone_focus");
        unlock("clone_sacrifice", SkillBranch.CLONES, 1, 4, 34,
                "mechanic:clone_sacrifice", "clone_vitality");
        node("agility_volley", SkillBranch.ATHLETICS, 2, 1, 20,
                SkillEffect.ATTACK_DAMAGE, 0.5f, "agility_swift");
        unlock("agility_blade_rain", SkillBranch.ATHLETICS, 2, 2, 30,
                "ability:blade_rain", "agility_volley");
        unlock("sage_guardian", SkillBranch.SAGE, 3, -1, 14,
                "ability:iron_guardian", "sage_mana");
        unlock("medical_katsuyu", SkillBranch.SAGE, 3, 3, 14,
                "ability:katsuyu_network", "body_enlighten");
        unlock("space_silencer", SkillBranch.SPACE, 0, 0, 34,
                "ability:explosion_silencer", "space_anchor");
        node("clone_drill", SkillBranch.CLONES, 3, 2, 16,
                SkillEffect.MAX_CHAKRA, 12f, "clone_shadow");
        unlock("clone_meditation", SkillBranch.CLONES, 4, 3, 18,
                "ability:chakra_meditation", "clone_drill");
        unlock("clone_multi", SkillBranch.CLONES, 2, 3, 65,
                "ability:multi_shadow_clone", "clone_drill");
        node("clone_vitality", SkillBranch.CLONES, 2, 4, 26,
                SkillEffect.MAX_CHAKRA, 18f, "clone_multi");
        node("clone_orders", SkillBranch.CLONES, 5, 3, 28,
                SkillEffect.COOLDOWN_REDUCTION, 0.02f, "clone_meditation");
        unlock("clone_recall", SkillBranch.CLONES, 5, 4, 24,
                "ability:clone_recall", "clone_orders");
        node("clone_mastery", SkillBranch.CLONES, 4, 4, 40,
                SkillEffect.COOLDOWN_REDUCTION, 0.03f, "clone_recall");
        node("clone_logistics", SkillBranch.CLONES, 6, 4, 37,
                SkillEffect.COST_REDUCTION, 0.02f, "clone_recall");
        unlock("clone_storage", SkillBranch.CLONES, 6, 3, 28,
                "ability:storage_chest", "clone_logistics");
        node("clone_legend", SkillBranch.CLONES, 3, 4, 42,
                SkillEffect.MAX_CHAKRA, 35f, "clone_mastery", "clone_vitality");
        node("clone_lifetime", SkillBranch.CLONES, 4, 5, 36,
                SkillEffect.CLONE_LIFETIME, 0.3f, "clone_mastery");
        node("labour_hands", SkillBranch.CLONES, 4, 1, 12,
                SkillEffect.MAX_STAMINA, 20f, "clone_shadow");
        unlock("labour_worker", SkillBranch.CLONES, 5, 1, 18,
                "worker:farm", "labour_hands");
        node("labour_grit", SkillBranch.CLONES, 6, 1, 13,
                SkillEffect.STAMINA_REGEN, 0.12f, "labour_worker");
        unlock("labour_chop", SkillBranch.CLONES, 7, 1, 18,
                "worker:chop", "labour_grit");
        unlock("labour_mine", SkillBranch.CLONES, 7, 2, 18,
                "worker:mine", "labour_grit");
        unlock("labour_hunt", SkillBranch.CLONES, 6, 0, 18,
                "worker:hunt", "labour_grit");
        // A rod is its own trade: open water is worked differently from a field, a seam or a wood.
        unlock("labour_fish", SkillBranch.CLONES, 6, 2, 18,
                "worker:fish", "labour_grit");
        unlock("labour_guard", SkillBranch.CLONES, 7, 0, 18,
                "worker:guard", "labour_grit");
        node("labour_efficiency", SkillBranch.CLONES, 5, 0, 13,
                SkillEffect.COOLDOWN_REDUCTION, 0.03f, "labour_hunt");
        node("labour_mastery", SkillBranch.CLONES, 8, 2, 12,
                SkillEffect.MAX_CHAKRA, 20f, "labour_mine");
        node("labour_lifetime", SkillBranch.CLONES, 4, 0, 13,
                SkillEffect.WORKER_LIFETIME, 0.3f, "labour_efficiency");
        //
        // SPACE - Space: the marker, the thread, body adaptation and Kamui.
        node("space_anchor", SkillBranch.SPACE, 0, 1, 10,
                SkillEffect.COST_REDUCTION, 0.02f);
        // The field workbench is the most mundane use of a seal: a table folded into chakra.
        // Deliberately cheap and right after the anchor so every build can reach it.
        unlock("space_workbench", SkillBranch.SPACE, 1, 0, 10,
                "ability:chakra_workbench", "space_anchor");
        unlock("space_marker", SkillBranch.SPACE, 1, 1, 10,
                "ability:chakra_marker", "space_anchor");
        unlock("space_thread", SkillBranch.SPACE, 0, 2, 10,
                "ability:chakra_thread", "space_anchor");
        unlock("space_adaptation", SkillBranch.SPACE, -1, 1, 10,
                "ability:body_adaptation", "space_anchor");
        node("space_pull", SkillBranch.SPACE, 1, 2, 19,
                SkillEffect.COST_REDUCTION, 0.02f, "space_anchor");
        node("space_veil", SkillBranch.SPACE, -1, 2, 19,
                SkillEffect.COOLDOWN_REDUCTION, 0.02f, "space_adaptation");
        unlock("space_kamui", SkillBranch.SPACE, 1, 3, 65,
                "ability:kamui", "space_pull");
        unlock("space_phasing", SkillBranch.SPACE, -1, 3, 48,
                "ability:kamui_phasing", "space_veil");
        // Walking between dimensions replaces the old Void Walker node in the same cell, keeping
        // the two horizontal links to Kamui and the phasing body; it opens the eightfold travel
        // rift (Shift+VBVV).
        unlock("space_worldwalk", SkillBranch.SPACE, 0, 3, 100,
                "ability:kamui_travel", "space_kamui", "space_phasing");
        //
        // MIND - Mind: sensing, night vision, genjutsu, henge, smoke and silence.
        node("mind_focus", SkillBranch.MIND, 0, 0, 9,
                SkillEffect.COOLDOWN_REDUCTION, 0.01f);
        unlock("mind_sensing", SkillBranch.MIND, 1, 0, 28,
                "ability:chakra_sensing", "mind_focus");
        unlock("mind_nightvision", SkillBranch.MIND, 1, -2, 20,
                "mechanic:night_vision", "mind_eyes");
        unlock("mind_genjutsu", SkillBranch.MIND, -1, 0, 20,
                "ability:genjutsu", "mind_focus");
        node("mind_shadow_art", SkillBranch.MIND, -1, 1, 26,
                SkillEffect.COST_REDUCTION, 0.02f, "mind_genjutsu");
        unlock("mind_shadow_grab", SkillBranch.MIND, -1, 2, 40,
                "ability:shadow_grab", "mind_shadow_art");
        unlock("mind_kai", SkillBranch.MIND, -2, 1, 22,
                "ability:kai", "mind_shadow_art");
        unlock("mind_transfer", SkillBranch.MIND, 0, 1, 46,
                "ability:mind_transfer", "mind_focus");
        unlock("mind_player_genjutsu", SkillBranch.MIND, -2, -1, 36,
                "ability:player_genjutsu", "mind_deceit");
        unlock("mind_face_swap", SkillBranch.MIND, 2, -1, 38,
                "ability:face_swap", "mind_eyes");
        unlock("mind_henge", SkillBranch.MIND, 0, -1, 20,
                "ability:henge", "mind_focus");
        node("mind_deceit", SkillBranch.MIND, -1, -1, 19,
                SkillEffect.COST_REDUCTION, 0.02f, "mind_genjutsu");
        unlock("mind_smoke", SkillBranch.MIND, -1, -2, 34,
                "ability:smoke_screen", "mind_deceit");
        node("mind_quiet", SkillBranch.MIND, 0, -2, 17,
                SkillEffect.COOLDOWN_REDUCTION, 0.01f, "mind_henge");
        unlock("mind_silence", SkillBranch.MIND, 0, -3, 18,
                "ability:silence", "mind_quiet");
        node("mind_illusion", SkillBranch.MIND, -1, -3, 30,
                SkillEffect.COOLDOWN_REDUCTION, 0.03f, "mind_smoke");
        node("mind_eyes", SkillBranch.MIND, 1, -1, 11,
                SkillEffect.CHAKRA_REGEN, 0.10f, "mind_sensing");
        //
        // SAGE - Senjutsu: nature energy, its gathering and Sage Mode.
        node("sage_core", SkillBranch.SAGE, 1, 0, 10,
                SkillEffect.SENIN_MANA, 25f);
        unlock("body_senjutsu", SkillBranch.SAGE, 2, 0, 24,
                "ability:senjutsu_charging", "sage_core");
        node("sage_mana", SkillBranch.SAGE, 3, 0, 9,
                SkillEffect.SENIN_MANA, 50f, "body_senjutsu");
        node("sage_gather", SkillBranch.SAGE, 2, 1, 8,
                SkillEffect.SENIN_MANA_REGEN, 0.4f, "body_senjutsu");
        node("sage_flow", SkillBranch.SAGE, 1, 2, 16,
                SkillEffect.SENIN_REGEN, 0.25f, "sage_gather");
        node("sage_entry", SkillBranch.SAGE, 2, 2, 10,
                SkillEffect.SAGE_ENTRY, 0.3f, "sage_gather");
        node("body_enlighten", SkillBranch.SAGE, 3, 2, 11,
                SkillEffect.MAX_CHAKRA, 20f, "sage_entry");
        unlock("body_sage_mode", SkillBranch.SAGE, 3, 1, 30,
                "ability:sage_mode", "body_enlighten");
        unlock("body_great_regeneration", SkillBranch.SAGE, 4, 2, 32,
                "ability:great_regeneration", "body_sage_mode");
        unlock("body_impure_resurrection", SkillBranch.SAGE, 4, 1, 44,
                "ability:impure_resurrection", "body_sage_mode");
        unlock("sage_curse_seal_one", SkillBranch.SAGE, 0, 1, 12,
                "ability:curse_seal_one", "sage_core");
        unlock("sage_curse_seal_two", SkillBranch.SAGE, 0, 2, 17,
                "ability:curse_seal_two", "sage_curse_seal_one");
        unlock("sage_chakra_cloak", SkillBranch.SAGE, 0, 0, 20,
                "ability:chakra_cloak", "sage_core");
        unlock("sage_tailed_cloak", SkillBranch.SAGE, 0, -1, 26,
                "ability:tailed_cloak", "sage_chakra_cloak");
        unlock("sage_orochimaru_body", SkillBranch.SAGE, 1, 1, 14,
                "ability:orochimaru_body", "sage_core");
        unlock("sage_seal_vessel", SkillBranch.SAGE, 2, -2, 26,
                "ability:seal_vessel", "sage_perfect_cloak");
        unlock("sage_divided_cloak", SkillBranch.SAGE, 0, -2, 22,
                "ability:divided_cloak", "sage_tailed_cloak");
        unlock("sage_seal_break", SkillBranch.SAGE, 1, -2, 24,
                "ability:seal_break", "sage_seal_vessel");
        unlock("sage_perfect_cloak", SkillBranch.SAGE, 2, -1, 30,
                "ability:perfect_cloak", "sage_tailed_cloak");
        unlock("sage_tailed_ball", SkillBranch.SAGE, 3, -2, 32,
                "ability:tailed_ball", "sage_perfect_cloak");

        // =====================================================================================
        // 4. DOJUTSU - the eye bloodlines.
        //
        // SHARINGAN - the copy wheel: what it reads, its own capacity, and the black flame that
        // hangs off a training node rather than off the eye itself.
        node("sharingan_base", SkillBranch.SHARINGAN, 0, 0, 24,
                SkillEffect.CHAKRA_REGEN, 0.10f);
        unlock("mind_intent_reading", SkillBranch.SHARINGAN, -1, -1, 28,
                "mechanic:intent_reading", "sharingan_base");
        node("sharingan_tomoe", SkillBranch.SHARINGAN, -1, 0, 28,
                SkillEffect.MAX_CHAKRA, 15f, "sharingan_base");
        node("sharingan_insight", SkillBranch.SHARINGAN, 1, 0, 32,
                SkillEffect.COST_REDUCTION, 0.04f, "sharingan_base");
        node("sharingan_read", SkillBranch.SHARINGAN, 1, -1, 34,
                SkillEffect.MAX_CHAKRA, 20f, "sharingan_insight");
        unlock("sharingan_eye", SkillBranch.SHARINGAN, 2, 1, 48,
                "ability:sharingan", "sharingan_insight");
        unlock("sharingan_chakra_trail", SkillBranch.SHARINGAN, 0, -1, 30,
                "ability:chakra_trail", "sharingan_read");
        unlock("sharingan_suggestion", SkillBranch.SHARINGAN, 1, 2, 34,
                "ability:suggestion", "sharingan_genjutsu");
        unlock("sharingan_tsukuyomi", SkillBranch.SHARINGAN, -2, 1, 60,
                "ability:tsukuyomi", "sharingan_mangekyo");
        unlock("sharingan_kurai", SkillBranch.SHARINGAN, 1, 1, 42,
                "ability:kurai", "sharingan_genjutsu");
        unlock("sharingan_izanagi", SkillBranch.SHARINGAN, -2, 0, 64,
                "ability:izanagi", "sharingan_mangekyo");
        unlock("sharingan_izanami", SkillBranch.SHARINGAN, -1, 2, 58,
                "ability:izanami", "sharingan_mangekyo");
        unlock("sharingan_kotoamatsukami", SkillBranch.SHARINGAN, 0, 2, 64,
                "ability:kotoamatsukami", "sharingan_mangekyo");
        unlock("sharingan_susanoo", SkillBranch.SHARINGAN, -2, 2, 70,
                "ability:susanoo", "sharingan_mangekyo");
        // The second stage is pulled over the first: the same combo pressed again deepens the ribs
        // into black fire instead of letting them go.
        unlock("sharingan_susanoo_kagutsuchi", SkillBranch.SHARINGAN, -3, 2, 40,
                "ability:susanoo_kagutsuchi", "sharingan_susanoo");
        unlock("sharingan_illusory_double", SkillBranch.SHARINGAN, 3, 1, 44,
                "ability:illusory_double", "sharingan_shape");
        node("sharingan_flame", SkillBranch.SHARINGAN, 2, -1, 30,
                SkillEffect.MAX_CHAKRA, 15f, "sharingan_read");
        unlock("sharingan_amaterasu", SkillBranch.SHARINGAN, 3, -1, 64,
                "ability:amaterasu", "sharingan_flame");
        node("sharingan_genjutsu", SkillBranch.SHARINGAN, 0, 1, 30,
                SkillEffect.MAX_CHAKRA, 20f, "sharingan_base");
        node("sharingan_mangekyo", SkillBranch.SHARINGAN, -1, 1, 34,
                SkillEffect.CHAKRA_REGEN, 0.08f, "sharingan_genjutsu");
        node("sharingan_shape", SkillBranch.SHARINGAN, 2, 0, 36,
                SkillEffect.COST_REDUCTION, 0.03f, "sharingan_flame");
        unlock("sharingan_kagutsuchi", SkillBranch.SHARINGAN, 3, 0, 72,
                "ability:kagutsuchi", "sharingan_shape");

        // BYAKUGAN - the all-seeing eye: sight first, then the palms that answer what the sight
        // finds. The spin hangs off a training node, as every technique does.
        node("byakugan_base", SkillBranch.BYAKUGAN, 0, 0, 24,
                SkillEffect.CHAKRA_REGEN, 0.10f);
        node("byakugan_veins", SkillBranch.BYAKUGAN, -1, 0, 28,
                SkillEffect.MAX_CHAKRA, 15f, "byakugan_eye");
        node("byakugan_sight", SkillBranch.BYAKUGAN, 2, -1, 30,
                SkillEffect.COST_REDUCTION, 0.04f, "byakugan_eye");
        unlock("byakugan_eye", SkillBranch.BYAKUGAN, 1, -1, 48,
                "ability:byakugan", "byakugan_base");
        // The circle grows with training: the eye is the only one whose picture is drawn from a
        // radius, so widening it is a real upgrade and not a number on a tooltip.
        node("byakugan_wide", SkillBranch.BYAKUGAN, 2, 0, 34,
                SkillEffect.BYAKUGAN_RANGE, 8f, "byakugan_eye");
        node("byakugan_wide2", SkillBranch.BYAKUGAN, 3, 1, 40,
                SkillEffect.BYAKUGAN_RANGE, 8f, "byakugan_wide");
        node("byakugan_palm", SkillBranch.BYAKUGAN, 0, -2, 30,
                SkillEffect.MAX_CHAKRA, 20f, "byakugan_eye");
        unlock("byakugan_rotation", SkillBranch.BYAKUGAN, 1, -2, 56,
                "ability:rotation", "byakugan_palm");
        node("byakugan_tenketsu", SkillBranch.BYAKUGAN, 1, 1, 30,
                SkillEffect.MAX_CHAKRA, 20f, "byakugan_eye");
        // Three passive readings of the body, each behind its own chakra training node.
        unlock("byakugan_scale", SkillBranch.BYAKUGAN, -1, 1, 30,
                "mechanic:anatomical_scale", "byakugan_veins");
        unlock("byakugan_pool", SkillBranch.BYAKUGAN, 0, 1, 35,
                "mechanic:enemy_chakra_pool", "byakugan_tenketsu");
        // A Byakugan's reading cleans the flow it looks at: this node teaches a body to accept
        // that flow from an allied eye, so a weakening effect leaves it faster while the eye holds.
        unlock("byakugan_pure_flow", SkillBranch.BYAKUGAN, 2, 2, 30,
                "mechanic:byakugan_pure_flow", "byakugan_tenketsu");
        unlock("byakugan_surgical", SkillBranch.BYAKUGAN, 0, -3, 40,
                "mechanic:surgical_extraction", "byakugan_palm");
        // The tenketsu line: from the soft fist out to the techniques that strike the channels
        // directly, and the far sight that decides where to stand before the first palm.
        unlock("byakugan_grip", SkillBranch.BYAKUGAN, 1, 2, 34,
                "ability:chakra_grip", "byakugan_tenketsu");
        // The far sight is a way of using the eye, not a technique of its own: the node widens the
        // circle, while the zoom itself rides on the Byakugan stance and its mouse wheel.
        node("byakugan_farsight", SkillBranch.BYAKUGAN, 2, -2, 30,
                SkillEffect.BYAKUGAN_RANGE, 6f, "byakugan_sight");
        unlock("byakugan_sonar", SkillBranch.BYAKUGAN, 3, -1, 30,
                "ability:byakugan_sonar", "byakugan_sight");
        unlock("juken_stance", SkillBranch.BYAKUGAN, 0, -1, 30,
                "ability:juken_stance", "byakugan_palm");
        unlock("juken_purge", SkillBranch.BYAKUGAN, -1, -2, 30,
                "ability:juken_purge", "byakugan_palm");
        unlock("byakugan_sixty_four", SkillBranch.BYAKUGAN, 0, 2, 44,
                "ability:sixty_four_palms", "byakugan_tenketsu");
        unlock("byakugan_air_palm", SkillBranch.BYAKUGAN, -1, -1, 34,
                "ability:air_palm", "byakugan_veins");
        unlock("byakugan_circular_block", SkillBranch.BYAKUGAN, -2, 0, 32,
                "ability:circular_block", "byakugan_veins");
        unlock("byakugan_palm_lance", SkillBranch.BYAKUGAN, 2, 1, 34,
                "ability:palm_lance", "byakugan_tenketsu");
        unlock("byakugan_collapse", SkillBranch.BYAKUGAN, 3, 0, 48,
                "ability:eight_trigrams_collapse", "byakugan_wide");

        unlock("eye_attract", SkillBranch.RINNEGAN, 3, -2, 28,
                "ability:item_attraction", "eye_force");
        unlock("eye_rod", SkillBranch.RINNEGAN, 4, 0, 32,
                "ability:black_rod", "eye_palm");

        // RINNEGAN - Rinnegan: the eye of the sage, its capacity, attraction and Chibaku Tensei.
        // Every technique hangs off a passive rather than off another technique, so the branch
        // reads as training between one secret and the next.
        node("eye_rinn", SkillBranch.RINNEGAN, 0, 0, 24,
                SkillEffect.MAX_CHAKRA, 20f);
        node("eye_pool", SkillBranch.RINNEGAN, -1, 0, 26,
                SkillEffect.MAX_CHAKRA, 25f, "eye_rinn");
        node("eye_senin", SkillBranch.RINNEGAN, -1, -1, 30,
                SkillEffect.SENIN_MANA, 25f, "eye_pool");
        node("eye_focus", SkillBranch.RINNEGAN, 1, 0, 18,
                SkillEffect.CHAKRA_REGEN, 0.10f, "eye_rinn");
        unlock("eye_rinnegan", SkillBranch.RINNEGAN, 2, 0, 64,
                "ability:rinnegan", "eye_focus");
        node("eye_force", SkillBranch.RINNEGAN, 2, -1, 26,
                SkillEffect.MAX_CHAKRA, 15f, "eye_rinnegan");
        unlock("eye_push", SkillBranch.RINNEGAN, 2, -2, 40,
                "ability:universal_force", "eye_force");
        node("eye_gravity", SkillBranch.RINNEGAN, 1, -1, 32,
                SkillEffect.SENIN_MANA, 25f, "eye_rinnegan");
        unlock("eye_tensei", SkillBranch.RINNEGAN, 0, -1, 72,
                "ability:chibaku_tensei", "eye_gravity");
        // The other half of the eye's hand: what it takes it can also give, and what it lifts it can
        // also press down.
        unlock("eye_transfer", SkillBranch.RINNEGAN, 3, -1, 32,
                "ability:chakra_transfer", "eye_palm");
        unlock("eye_residual", SkillBranch.RINNEGAN, 1, -2, 30,
                "mechanic:residual_force", "eye_force");
        unlock("eye_naraka", SkillBranch.RINNEGAN, 0, 1, 44,
                "ability:naraka_path", "eye_rinnegan");

        unlock("eye_asura", SkillBranch.RINNEGAN, 3, 1, 40,
                "ability:asura_missiles", "eye_palm");

        unlock("eye_chains", SkillBranch.RINNEGAN, 1, 1, 42,
                "ability:outer_chains", "eye_rinnegan");
        unlock("eye_shell", SkillBranch.RINNEGAN, 4, 1, 38,
                "ability:outer_armor", "eye_palm");
        // The palm eye hangs off the same eye as the rest of its powers, but on its own side of the
        // board: absorbing is a different answer to a fight than pulling or dropping a mountain.
        node("eye_palm", SkillBranch.RINNEGAN, 3, 0, 30,
                SkillEffect.COST_REDUCTION, 0.03f, "eye_rinnegan");
        unlock("eye_absorb", SkillBranch.RINNEGAN, 4, -1, 64,
                "ability:momoshiki_absorption", "eye_palm");
        unlock("eye_limbo", SkillBranch.RINNEGAN, 2, 1, 70,
                "ability:limbo", "eye_palm");
        unlock("rinnegan_prison", SkillBranch.RINNEGAN, 5, 1, 64,
                "ability:rinnegan_prison", "eye_palm");

        // SIX PATHS - the sage's own branch: the mode and everything that hangs off it.
        node("six_paths_base", SkillBranch.SIX_PATHS, 0, 0, 40,
                SkillEffect.MAX_CHAKRA, 25f);
        node("six_paths_flight", SkillBranch.SIX_PATHS, 1, 0, 46,
                SkillEffect.MOVEMENT_SPEED, 0.01f, "six_paths_base");
        node("six_paths_regen", SkillBranch.SIX_PATHS, 2, 0, 52,
                SkillEffect.MAX_HEALTH, 4f, "six_paths_flight");
        node("six_paths_immunity", SkillBranch.SIX_PATHS, 3, 0, 64,
                SkillEffect.ARMOR, 2f, "six_paths_regen");
        unlock("six_paths_yin_yang", SkillBranch.SIX_PATHS, -1, 0, 68,
                "ability:yin_yang_heal", "six_paths_base");
        node("six_paths_gate", SkillBranch.SIX_PATHS, 0, 1, 60,
                SkillEffect.SENIN_MANA, 50f, "six_paths_base");

        unlock("six_paths_mode", SkillBranch.SIX_PATHS, 0, 2, 120,
                "ability:six_paths_mode", "six_paths_gate");
        node("six_paths_void", SkillBranch.SIX_PATHS, -1, 1, 52,
                SkillEffect.COST_REDUCTION, 0.04f, "six_paths_gate");
        node("six_paths_orbs", SkillBranch.SIX_PATHS, 1, 1, 48,
                SkillEffect.MAX_CHAKRA, 20f, "six_paths_gate");
        unlock("six_paths_launch", SkillBranch.SIX_PATHS, 1, 2, 64,
                "ability:gudodama_launch", "six_paths_orbs");
        unlock("six_paths_guard", SkillBranch.SIX_PATHS, 2, 1, 60,
                "ability:gudodama_guard", "six_paths_orbs");
        unlock("six_paths_form", SkillBranch.SIX_PATHS, 2, 2, 70,
                "ability:gudodama_form", "six_paths_orbs");

        // SENRIGAN - the far eye. It hands out no power, only a viewpoint, so the branch is short:
        // open the eye, train the sight, then learn to step the viewpoint through the caster's own
        // clones and to hold the body in the air on chakra.
        node("senrigan_base", SkillBranch.SENRIGAN, 0, 0, 24,
                SkillEffect.CHAKRA_REGEN, 0.10f);
        node("senrigan_focus", SkillBranch.SENRIGAN, -1, 0, 26,
                SkillEffect.MAX_CHAKRA, 20f, "senrigan_base");
        unlock("senrigan_eye", SkillBranch.SENRIGAN, -2, 0, 48,
                "ability:senrigan", "senrigan_focus");
        node("senrigan_far", SkillBranch.SENRIGAN, 1, 0, 30,
                SkillEffect.MAX_CHAKRA, 20f, "senrigan_base");
        node("senrigan_thread", SkillBranch.SENRIGAN, 1, -1, 34,
                SkillEffect.COST_REDUCTION, 0.03f, "senrigan_far");
        unlock("senrigan_sight", SkillBranch.SENRIGAN, 2, -1, 56,
                "ability:senrigan_sight", "senrigan_thread");
        node("senrigan_levity", SkillBranch.SENRIGAN, 2, 0, 34,
                SkillEffect.COST_REDUCTION, 0.03f, "senrigan_far");
        unlock("senrigan_flight", SkillBranch.SENRIGAN, 3, 0, 56,
                "ability:senrigan_flight", "senrigan_levity");
        unlock("senrigan_evasion", SkillBranch.SENRIGAN, 1, -2, 56,
                "ability:senrigan_evasion", "senrigan_thread");
        unlock("senrigan_guidance", SkillBranch.SENRIGAN, 4, 0, 56,
                "ability:senrigan_guidance", "senrigan_flight");
        unlock("senrigan_pulse", SkillBranch.SENRIGAN, 2, 1, 60,
                "ability:senrigan_pulse", "senrigan_far");
        unlock("senrigan_freecam", SkillBranch.SENRIGAN, 3, 1, 60,
                "ability:senrigan_freecam", "senrigan_pulse");
        unlock("senrigan_deathmark", SkillBranch.SENRIGAN, 1, 1, 56,
                "ability:senrigan_deathmark", "senrigan_far");
        unlock("senrigan_deathstep", SkillBranch.SENRIGAN, 0, 1, 60,
                "ability:senrigan_deathstep", "senrigan_deathmark");
        unlock("senrigan_world", SkillBranch.SENRIGAN, 4, 1, 68,
                "ability:senrigan_world", "senrigan_guidance");

        // =====================================================================================
        // 4b. DHARMA - the matter eye: portals, sewing and size control.
        node("dharma_base", SkillBranch.DHARMA, -1, 0, 24,
                SkillEffect.CHAKRA_REGEN, 0.10f);
        unlock("dharma_eye", SkillBranch.DHARMA, 0, 1, 48,
                "ability:dharma_eye", "dharma_base");
        unlock("dharma_gate", SkillBranch.DHARMA, 1, 0, 56,
                "ability:dimension_step", "dharma_eye");
        unlock("dharma_pocket", SkillBranch.DHARMA, 0, 2, 40,
                "ability:sewing_pocket", "dharma_eye");
        unlock("dharma_lock", SkillBranch.DHARMA, 0, 3, 36,
                "ability:sewing_lock", "dharma_pocket");
        // Three passives, each behind its own chakra training node.
        node("dharma_wheel_focus", SkillBranch.DHARMA, -2, 0, 24,
                SkillEffect.MAX_CHAKRA, 20f, "dharma_base");
        unlock("dharma_wheel", SkillBranch.DHARMA, -3, 0, 30,
                "mechanic:dharma_wheel", "dharma_wheel_focus");
        node("dharma_aura_focus", SkillBranch.DHARMA, -2, -1, 26,
                SkillEffect.MAX_CHAKRA, 20f, "dharma_base");
        unlock("dharma_aura", SkillBranch.DHARMA, -3, -1, 35,
                "mechanic:sukunahikona_aura", "dharma_aura_focus");
        node("dharma_hack_focus", SkillBranch.DHARMA, -1, -1, 28,
                SkillEffect.MAX_CHAKRA, 20f, "dharma_base");
        unlock("dharma_hack", SkillBranch.DHARMA, -1, -2, 40,
                "mechanic:space_hack", "dharma_hack_focus");

        // Size control: a passive focus, then the one dial behind it.
        node("dharma_size_focus", SkillBranch.DHARMA, 0, 0, 24,
                SkillEffect.MAX_CHAKRA, 20f, "dharma_eye");
        unlock("size_shift", SkillBranch.DHARMA, 0, -1, 40,
                "ability:size_shift", "dharma_size_focus");

        node("dharma_banish_focus", SkillBranch.DHARMA, 1, 1, 26,
                SkillEffect.MAX_CHAKRA, 20f, "dharma_eye");
        unlock("dimension_banish", SkillBranch.DHARMA, 2, 1, 46,
                "ability:dimension_banish", "dharma_banish_focus");

        node("dharma_collapse_focus", SkillBranch.DHARMA, -1, 1, 26,
                SkillEffect.MAX_CHAKRA, 20f, "dharma_eye");
        unlock("armor_collapse", SkillBranch.DHARMA, -2, 1, 38,
                "ability:armor_collapse", "dharma_collapse_focus");

        node("dharma_drill_focus", SkillBranch.DHARMA, 1, 2, 26,
                SkillEffect.MAX_CHAKRA, 20f, "dharma_eye");
        unlock("space_drill", SkillBranch.DHARMA, 2, 2, 42,
                "ability:space_drill", "dharma_drill_focus");

        node("dharma_rod_focus", SkillBranch.DHARMA, -1, 2, 28,
                SkillEffect.MAX_CHAKRA, 20f, "dharma_eye");
        unlock("black_rod_throw", SkillBranch.DHARMA, -2, 2, 48,
                "ability:black_rod_throw", "dharma_rod_focus");
        unlock("cube_summon", SkillBranch.DHARMA, -2, 3, 54,
                "ability:cube_summon", "dharma_rod_focus");
        // =====================================================================================
        // 4c. TENSEIGAN - gravity and the chakra mode.
        node("tenseigan_base", SkillBranch.TENSEIGAN, 0, 0, 24,
                SkillEffect.CHAKRA_REGEN, 0.10f);
        unlock("tenseigan_eye", SkillBranch.TENSEIGAN, 1, 0, 48,
                "ability:tenseigan", "tenseigan_base");
        node("tenseigan_traj_focus", SkillBranch.TENSEIGAN, 1, -1, 24,
                SkillEffect.MAX_CHAKRA, 20f, "tenseigan_eye");
        unlock("tenseigan_trajectory", SkillBranch.TENSEIGAN, 1, -2, 30,
                "mechanic:trajectory_distortion", "tenseigan_traj_focus");
        node("tenseigan_jump_focus", SkillBranch.TENSEIGAN, 2, -1, 26,
                SkillEffect.MAX_CHAKRA, 20f, "tenseigan_eye");
        unlock("tenseigan_jump", SkillBranch.TENSEIGAN, 2, -2, 34,
                "mechanic:infinite_jump", "tenseigan_jump_focus");
        node("tenseigan_meteor_focus", SkillBranch.TENSEIGAN, 1, 1, 26,
                SkillEffect.MAX_CHAKRA, 20f, "tenseigan_eye");
        unlock("tenseigan_meteor", SkillBranch.TENSEIGAN, 1, 2, 36,
                "mechanic:meteor_strike", "tenseigan_meteor_focus");
        node("tenseigan_orbs_focus", SkillBranch.TENSEIGAN, 2, 0, 28,
                SkillEffect.MAX_CHAKRA, 20f, "tenseigan_eye");
        unlock("tenseigan_orbs", SkillBranch.TENSEIGAN, 3, 0, 40,
                "mechanic:truth_orbs", "tenseigan_orbs_focus");

        node("tenseigan_gravity_focus", SkillBranch.TENSEIGAN, 0, -1, 24,
                SkillEffect.MAX_CHAKRA, 20f, "tenseigan_eye");
        unlock("gravity_well", SkillBranch.TENSEIGAN, -1, -1, 48,
                "ability:gravity_well", "tenseigan_gravity_focus");
        unlock("telekinesis_loot", SkillBranch.TENSEIGAN, 0, -2, 34,
                "ability:telekinesis_loot", "tenseigan_gravity_focus");

        node("tenseigan_reflect_focus", SkillBranch.TENSEIGAN, 0, 1, 26,
                SkillEffect.MAX_CHAKRA, 20f, "tenseigan_eye");
        unlock("projectile_reflect", SkillBranch.TENSEIGAN, 0, 2, 30,
                "ability:projectile_reflect", "tenseigan_reflect_focus");
        unlock("gravity_press", SkillBranch.TENSEIGAN, -1, 1, 42,
                "ability:gravity_press", "tenseigan_reflect_focus");
        unlock("zero_gravity", SkillBranch.TENSEIGAN, -1, 0, 44,
                "ability:zero_gravity", "tenseigan_reflect_focus");

        node("tenseigan_orbshot_focus", SkillBranch.TENSEIGAN, 3, -1, 26,
                SkillEffect.MAX_CHAKRA, 20f, "tenseigan_eye");
        unlock("orb_shot", SkillBranch.TENSEIGAN, 4, -1, 38,
                "ability:orb_shot", "tenseigan_orbshot_focus");
        unlock("orb_cocoon", SkillBranch.TENSEIGAN, 4, -2, 40,
                "ability:orb_cocoon", "tenseigan_orbshot_focus");
        unlock("golden_wheel", SkillBranch.TENSEIGAN, 3, -2, 52,
                "ability:golden_wheel", "tenseigan_orbshot_focus");

        node("tenseigan_rupture_focus", SkillBranch.TENSEIGAN, 2, 1, 28,
                SkillEffect.MAX_CHAKRA, 20f, "tenseigan_eye");
        unlock("flesh_rupture", SkillBranch.TENSEIGAN, 3, 1, 46,
                "ability:flesh_rupture", "tenseigan_rupture_focus");
        unlock("gravity_drill", SkillBranch.TENSEIGAN, 3, 2, 36,
                "ability:gravity_drill", "tenseigan_rupture_focus");
        unlock("otsutsuki_will", SkillBranch.TENSEIGAN, 2, 2, 56,
                "ability:otsutsuki_will", "tenseigan_rupture_focus");
    }

    private final String path;
    private final SkillBranch branch;
    private final int x;
    private final int y;
    private final int cost;
    private final SkillEffect effect;
    private final float amount;
    private final String unlock;
    private final String[] requires;
    private final ResourceLocation id;

    private Skill(String path, SkillBranch branch, int x, int y, int cost,
                  SkillEffect effect, float amount, String unlock, String... requires) {
        this.path = path;
        this.branch = branch;
        this.x = x;
        this.y = y;
        this.cost = cost;
        this.effect = effect;
        this.amount = amount;
        this.unlock = unlock;
        this.requires = requires;
        this.id = new ResourceLocation("narutomod", path);
    }

    /** A node that hands out a passive bonus. */
    private static void node(String path, SkillBranch branch, int x, int y, int cost,
                             SkillEffect effect, float amount, String... requires) {
        ALL.add(new Skill(path, branch, x, y, cost, effect, amount, null, requires));
    }

    /** A node that teaches a mechanic or a technique, named by its unlock key. */
    private static void unlock(String path, SkillBranch branch, int x, int y, int cost,
                               String unlockKey, String... requires) {
        ALL.add(new Skill(path, branch, x, y, cost, SkillEffect.UNLOCK, 0f, unlockKey, requires));
    }

    /** Every node of the tree, in declaration order. */
    public static List<Skill> all() {
        return ALL;
    }

    /** Registry-style id, also what the unlocked set stores. */
    public ResourceLocation id() {
        return this.id;
    }

    public String path() {
        return this.path;
    }

    public SkillBranch branch() {
        return this.branch;
    }

    /** Horizontal position on the board, in grid steps. */
    public int x() {
        return this.x;
    }

    /** Vertical position on the board, in grid steps. */
    public int y() {
        return this.y;
    }

    /** Price in skill points, bought with experience at {@link SkillPoints#XP_PER_POINT} per point. */
    public int cost() {
        return this.cost;
    }

    public SkillEffect effect() {
        return this.effect;
    }

    public float amount() {
        return this.amount;
    }

    /** The unlock key of an unlock node, or null for a plain bonus. */
    public String unlock() {
        return this.unlock;
    }

    /** Whether this node teaches something rather than granting a number. */
    public boolean isUnlock() {
        return this.unlock != null;
    }

    /**
     * Branch-development tier this unlock node requires before it can be bought.
     * Passive/root nodes return 0 (no branch gate). The actual table lives in
     * {@link SkillBranchTiers}; keeping it out of the constructor keeps all 357
     * existing node declarations unchanged.
     */
    public int requiredBranchTier() {
        return SkillBranchTiers.requiredBranchTier(this);
    }

    /** Paths of the nodes that must be learned before this one. */
    public String[] requires() {
        return this.requires;
    }

    /** Whether this node opens a tab: the one node of its branch that has no prerequisites. */
    public boolean isBranchCentre() {
        return this.requires.length == 0;
    }

    /** Whether this node also needs its scroll to have been found and read before it can be bought. */
    public boolean requiresScroll() {
        return this.unlock != null && SCROLL_GATED.contains(this.unlock);
    }

    /**
     * The technique a scroll for this node teaches, as a registry id, or null when no scroll is
     * needed. The scroll is keyed by the technique itself, so {@code ability:rasengan} asks for a
     * scroll that knows {@code narutoaddon:rasengan}.
     */
    public ResourceLocation scrollKnowledge() {
        if (!this.requiresScroll()) {
            return null;
        }
        // The knowledge is keyed by the technique's own id: Kamui's phasing body has a scroll of
        // its own (scroll_kamui_phasing, narutoaddon:kamui_phasing) and is not taught by the Kamui
        // scroll, so no technique is remapped onto another one here.
        String knowledge = this.unlock.substring("ability:".length());
        return new ResourceLocation("narutoaddon", knowledge);
    }

    public String nameKey() {
        return "naruto.skill." + this.path + ".name";
    }

    public String descriptionKey() {
        return "naruto.skill." + this.path + ".desc";
    }
}
