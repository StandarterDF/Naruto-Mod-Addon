package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The neighbours of a technique: what it grows out of, and how much each neighbour matters.
 *
 * <p>Two things are kept here. {@link #unlockRequirements(String)} lists the techniques that must
 * already be learned before a technique can be learned at all - Amaterasu needs the fire breath and
 * the Sharingan, the perfect cloak needs both cloaks under it, and so on. {@link #parts(ResourceLocation)}
 * lists the same neighbours as weighted ingredients of the technique's <em>effective mastery</em>,
 * so training a neighbour makes the technique itself stronger even though its own cast count has not
 * moved.</p>
 *
 * <p>The effective level is a weighted geometric mean, not a product. A product punishes a caster
 * twice for every half-learned neighbour (0.99 x 0.99 = 0.98, and a few of those can drop a finished
 * technique far below 90%); the mean stays between the lowest and highest ingredient and only moves
 * as much as the weights say. Weights sum to one, the technique's own weight is never below 0.4, and
 * a dependency never contributes less than 0.5 - not knowing a neighbour is a reason to train it,
 * not a reason for the technique to stop working.</p>
 *
 * <p>The third ingredient is the technique's whole skill-tree branch, mixed in with a small weight
 * (see {@link #branchWeight}). It is the average of every technique in the branch, an untouched one
 * counting as 0.5, so perfecting a single trick is not the same as mastering the discipline. The
 * branch slice is taken out of the direct dependencies, which keeps the own weight untouched; the
 * branch line in the jutsu menu shows the player where that small loss comes from. Techniques
 * marked with {@link #ownOnly} are left out of the branch entirely: their strength is a piece of
 * equipment grown by the player's own hands, so the discipline of the branch has no say in it.</p>
 */
public final class TechniqueDependencies {

    /** One weighted neighbour. The own weight of a technique is {@code 1 - sum(weights)}. */
    public record Part(ResourceLocation id, float weight) {
    }

    /** Explicit ingredients for the techniques where the blend is worth tuning by hand. */
    private static final Map<ResourceLocation, List<Part>> EXPLICIT = new HashMap<>();

    /** Extra unlock requirements beyond {@link AbilityUnlocks#baseRequirements(String)}. */
    private static final Map<ResourceLocation, List<ResourceLocation>> EXTRA = new HashMap<>();

    /** Derived blends are static too; cache them because toggle upkeep asks every tick. */
    private static final Map<ResourceLocation, List<Part>> DERIVED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Technique -> branch, read from the skill tree on first use. */
    private static volatile Map<ResourceLocation, SkillBranch> BRANCH_OF;

    /** Branch -> every technique in it, read from the skill tree on first use. */
    private static volatile Map<SkillBranch, List<ResourceLocation>> BRANCH_TECHS;

    /** The handful of techniques every ninja starts with; never used as a power ingredient. */
    private static final Set<String> BASIC = Set.of("chakra_charge", "substitution", "leap");

    /**
     * Techniques that answer to nobody: neither a neighbour nor their own skill-tree branch. Their
     * effective mastery is exactly their own practised level.
     */
    private static final Set<ResourceLocation> OWN_ONLY = new java.util.HashSet<>();

    /**
     * Techniques that keep their neighbouring dependencies but are left out of their skill-tree
     * branch. Equipment-gated arts fit here: they cannot be practised without the item, so counting
     * them in the branch average would cap the discipline below 100% until the item is obtained.
     */
    private static final Set<ResourceLocation> BRANCH_EXEMPT = new java.util.HashSet<>();

    private TechniqueDependencies() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("narutoaddon", path);
    }

    /** Declares an explicit power blend; the same ids also become unlock requirements. */
    private static void weight(String path, Object... pairs) {
        List<Part> parts = new ArrayList<>();
        List<ResourceLocation> ids = new ArrayList<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String dep = (String) pairs[i];
            float weight = ((Number) pairs[i + 1]).floatValue();
            ResourceLocation depId = id(dep);
            parts.add(new Part(depId, weight));
            ids.add(depId);
        }
        EXPLICIT.put(id(path), List.copyOf(parts));
        if (!ids.isEmpty()) {
            EXTRA.put(id(path), List.copyOf(ids));
        }
    }

    /** Declares unlock requirements only; the power blend is derived from them. */
    private static void require(String path, String... deps) {
        List<ResourceLocation> ids = new ArrayList<>();
        for (String dep : deps) {
            if (!dep.equals(path)) {
                ids.add(id(dep));
            }
        }
        if (!ids.isEmpty()) {
            EXTRA.put(id(path), List.copyOf(ids));
        }
    }

    /**
     * A technique that grows from nothing but its own practice and its skill-tree branch. Used
     * where a neighbour is a piece of equipment or an unrelated craft rather than a foundation.
     */
    private static void independent(String path) {
        EXTRA.put(id(path), List.of());
    }

    /**
     * A technique that grows from its own practice and nothing else: no neighbour, and no branch
     * either. Meant for equipment-shaped crafts whose gates are passed by the caster's own hands -
     * the bone multitool's tier and Fortune, say. A branch average would hold those gates hostage
     * to techniques the tool has nothing to do with, and a fully practised hand would still stall
     * one tier short because the rest of the branch was never touched.
     */
    private static void ownOnly(String path) {
        ResourceLocation id = id(path);
        OWN_ONLY.add(id);
        EXTRA.put(id, List.of());
    }

    /**
     * Drops a technique from its skill-tree branch while keeping its neighbour dependencies. For
     * arts whose practice requires a specific item: the branch average must not stall on a
     * technique nobody can practise without that item, yet the art still needs the foundations it
     * declares elsewhere.
     */
    private static void branchExempt(String path) {
        BRANCH_EXEMPT.add(id(path));
    }

    static {
        // --- Dojutsu: the eye is the root of its branch. ---
        require("sharingan", "chakra_charge");
        require("byakugan", "chakra_charge");
        require("dharma_eye", "chakra_charge");
        require("tenseigan", "byakugan");
        require("rinnegan", "sharingan");
        independent("senrigan");

        // --- Sharingan arts. ---
        weight("amaterasu", "fire_breath", 0.25f, "sharingan", 0.25f);
        weight("kagutsuchi", "amaterasu", 0.50f);
        weight("tsukuyomi", "sharingan", 0.30f, "genjutsu", 0.20f);
        weight("kotoamatsukami", "sharingan", 0.25f, "genjutsu", 0.25f);
        weight("izanagi", "sharingan", 0.40f);
        weight("susanoo", "sharingan", 0.60f);
        weight("susanoo_kagutsuchi", "susanoo", 0.30f, "amaterasu", 0.30f);
        weight("kurai", "sharingan", 0.25f, "genjutsu", 0.15f);
        weight("suggestion", "sharingan", 0.25f, "genjutsu", 0.25f);
        weight("izanami", "rasenshuriken", 0.25f, "amaterasu", 0.25f);
        require("genjutsu", "chakra_charge");
        require("kai", "genjutsu");
        require("player_genjutsu", "genjutsu");
        require("face_swap", "genjutsu");
        require("illusory_double", "sharingan");
        require("chakra_trail", "sharingan");
        // Kamui is practised as itself: the eye unlocks it (AbilityUnlocks keeps that gate), but its
        // mastery is not blended with the Sharingan technique or the Sharingan branch. This is the
        // same ownOnly route the bone multitool uses so that KENJUTSU does not decide its strength.
        ownOnly("kamui");
        // The travel rift has its own skill-tree node ("Walking Between Dimensions") and grows on
        // its own casts, not on Kamui's mastery.
        ownOnly("kamui_travel");
        require("kamui_phasing", "kamui");

        // --- Late-eye arts. ---
        // The hard eye check lives in AbilityUnlocks because it accepts Rinnegan OR Tenseigan;
        // EXTRA and the base graph can express only AND requirements.
        independent("six_paths_mode");
        require("universal_force", "rinnegan");
        require("chibaku_tensei", "rinnegan");
        require("chakra_transfer", "rinnegan");
        require("naraka_path", "rinnegan");
        require("asura_missiles", "rinnegan");
        require("outer_chains", "rinnegan");
        require("outer_armor", "rinnegan");
        require("momoshiki_absorption", "rinnegan");
        require("limbo", "rinnegan");
        require("rinnegan_prison", "rinnegan");
        require("item_attraction", "rinnegan");
        require("black_rod", "rinnegan");

        // --- Tenseigan arts. ---
        weight("golden_wheel", "tenseigan", 0.50f);
        weight("gravity_well", "tenseigan", 0.50f);
        weight("gravity_press", "tenseigan", 0.50f);
        weight("gravity_drill", "tenseigan", 0.50f);
        weight("zero_gravity", "tenseigan", 0.50f);
        weight("orb_shot", "tenseigan", 0.50f);
        weight("orb_cocoon", "tenseigan", 0.50f);
        weight("telekinesis_loot", "tenseigan", 0.50f);
        weight("projectile_reflect", "tenseigan", 0.50f);
        weight("flesh_rupture", "tenseigan", 0.50f);
        weight("otsutsuki_will", "tenseigan", 0.50f);

        // --- Byakugan arts. ---
        // The far sight is the combo carrier the Byakugan arts are cast through, not an art of its
        // own: it is left out on purpose so it cannot gate them or drag their branch average down.
        for (String art : List.of("rotation", "chakra_grip", "byakugan_sonar", "sixty_four_palms",
                "air_palm", "circular_block", "palm_lance", "eight_trigrams_collapse",
                "juken_stance", "juken_purge")) {
            require(art, "byakugan");
        }

        // --- Dharma arts. ---
        for (String art : List.of("dimension_step", "sewing_pocket", "sewing_lock", "size_shift",
                "dimension_banish", "armor_collapse", "space_drill", "black_rod_throw", "cube_summon")) {
            require(art, "dharma_eye");
        }

        // --- Senrigan arts. ---
        for (String art : List.of("senrigan_sight", "senrigan_flight", "senrigan_evasion",
                "senrigan_guidance", "senrigan_pulse", "senrigan_freecam", "senrigan_deathmark",
                "senrigan_deathstep", "senrigan_world")) {
            require(art, "senrigan");
        }

        // --- Gates, cloaks, modes. ---
        weight("gate_tiger", "eight_gates", 0.60f);
        weight("gate_peacock", "eight_gates", 0.60f);
        weight("gate_elephant", "eight_gates", 0.60f);
        require("great_regeneration", "sage_mode");
        require("impure_resurrection", "sage_mode");
        independent("chakra_seal_bomb");
        require("eight_gates", "chakra_fist");
        weight("perfect_cloak", "chakra_cloak", 0.25f, "tailed_cloak", 0.25f);
        weight("tailed_cloak", "chakra_cloak", 0.30f);
        weight("divided_cloak", "chakra_cloak", 0.20f, "tailed_cloak", 0.20f);
        weight("seal_break", "seal_vessel", 0.40f);
        require("chakra_cloak", "chakra_charge");
        require("tailed_ball", "perfect_cloak");
        require("seal_vessel", "perfect_cloak");
        require("sage_mode", "senjutsu_charging");
        require("senjutsu_charging", "chakra_charge");
        require("curse_seal_one", "chakra_charge");
        require("curse_seal_two", "curse_seal_one");
        require("gudodama_launch", "six_paths_mode");
        require("gudodama_guard", "six_paths_mode");
        require("gudodama_form", "six_paths_mode");
        weight("yin_yang_heal", "six_paths_mode", 0.40f);
        weight("katsuyu_network", "sage_mode", 0.50f);
        weight("iron_guardian", "sage_mode", 0.50f);
        weight("kirin", "lightning_mode", 0.50f);

        // --- Clones. ---
        require("shadow_clone", "chakra_charge");
        require("multi_shadow_clone", "shadow_clone");
        for (String clone : List.of("clone_recall", "clone_sparring")) {
            require(clone, "shadow_clone");
        }
        require("chakra_meditation", "shadow_clone");

        // --- Elements, breaths, body and utility crafts. ---
        require("fireball", "chakra_charge");
        require("fire_breath", "fireball");
        require("water_bullet", "chakra_charge");
        require("water_breath", "water_bullet");
        require("wind_breath", "chakra_charge");
        require("mokuton_growth", "chakra_charge");
        require("wood_breath", "mokuton_growth");
        // Earth Breath is learned from its scroll alone and has no tree node or base technique.
        independent("earth_breath");
        require("rasengan", "chakra_charge");
        require("rasenshuriken", "rasengan");
        require("body_adaptation", "chakra_charge");
        require("chakra_adhesion", "chakra_charge");
        require("chakra_thread", "chakra_adhesion");
        require("chakra_sensing", "chakra_charge");
        require("henge", "substitution");
        require("smoke_screen", "chakra_charge");
        require("silence", "chakra_charge");
        require("chakra_feeding", "chakra_charge");
        require("earth_wall", "chakra_charge");
        require("storage_chest", "chakra_charge");
        require("chakra_marker", "chakra_charge");
        require("chakra_shield", "chakra_charge");
        require("chakra_regeneration", "chakra_charge");
        require("ore_excavation", "chakra_charge");
        require("ore_vein_mining", "ore_excavation");
        require("wide_dig", "ore_excavation");
        require("ore_sense", "chakra_charge");

        // --- Taijutsu and kenjutsu. ---
        require("chakra_fist", "chakra_charge");
        require("drunken_fist", "chakra_fist");
        require("double_jump", "leap");
        require("chakra_dash", "leap");
        require("blade_parry", "chakra_fist");
        require("projectile_cut", "blade_parry");
        require("hiramekarei", "blade_parry");
        require("shibuki", "blade_parry");
        require("mind_transfer", "genjutsu");
        require("shuriken_shadow", "shadow_clone");
    }

    /**
     * Standalone techniques: their own practice and their branch average, nothing else. Listed in
     * one place so it is obvious which neighbours were deliberately removed.
     */
    static {
        independent("beast_carry");
        independent("water_walk");
        independent("orochimaru_body");
        independent("lightning_mode");
        independent("campfire");
        independent("suiton_watering");
        independent("palm_block");
        independent("water_hand");
        independent("water_wave");
        independent("elemental_edge");
        independent("vacuum_blade");
        independent("kamae");
        independent("blade_rain");
        independent("chakra_whetstone");
        independent("field_repair");
        independent("kusa_giri");
        independent("kesa_giri");
        independent("bleeding_blade");
        independent("size_expansion");
        independent("camellia_dance");
        independent("bone_bullets");
        independent("shadow_clone");
        independent("explosion_silencer");
        independent("shadow_grab");
        independent("flame_fist");
        independent("flame_wave");
    }

    /**
     * Equipment crafts that grow from nothing but their own practice. Their strength is a thing
     * they produce - the bone multitool's tier, its life and its Fortune - not a discipline they
     * share with the rest of the branch, so the branch average is left out entirely.
     */
    static {
        ownOnly("bone_tools");
        // The seven swords sit in KENJUTSU. Five of them are mechanic:* nodes and never reach this
        // branch loop; hiramekarei and shibuki are real ability techniques tied to their sword, so
        // without this the branch would stall below 100% until both swords were obtained.
        branchExempt("hiramekarei");
        branchExempt("shibuki");
    }

    /** @return the explicit power ingredients of a technique, or an empty list when it stands alone. */
    public static List<Part> explicitParts(ResourceLocation ability) {
        if (ability == null) {
            return List.of();
        }
        return EXPLICIT.getOrDefault(Mastery.canonical(ability), List.of());
    }

    /**
     * The weighted ingredients of a technique's effective mastery. Explicit blends win; otherwise
     * the unlock requirements themselves are used, with a small shared weight and the basic
     * techniques (charge, substitution, leap) left out - a technique should not grow from the buttons
     * every ninja is born with.
     */
    public static List<Part> parts(ResourceLocation ability) {
        if (ability == null) {
            return List.of();
        }
        ResourceLocation id = Mastery.canonical(ability);
        // ownOnly means exactly that: no neighbour and no branch. The unlock table may still name a
        // base (the eye that opens a technique), but it must not shape the practised strength.
        if (OWN_ONLY.contains(id)) {
            return List.of();
        }
        List<Part> explicit = EXPLICIT.get(id);
        if (explicit != null) {
            return explicit;
        }
        List<Part> cached = DERIVED.get(id);
        if (cached != null) {
            return cached;
        }
        List<String> bases = AbilityUnlocks.baseRequirements(AbilityUnlocks.unlockKey(id));
        List<ResourceLocation> real = new ArrayList<>(bases.size());
        for (String base : bases) {
            String path = base.startsWith("ability:") ? base.substring("ability:".length()) : base;
            if (BASIC.contains(path) || path.equals(id.getPath())) {
                continue;
            }
            ResourceLocation dep = id(path);
            if (!real.contains(dep)) {
                real.add(dep);
            }
            if (real.size() >= 3) {
                break;
            }
        }
        List<Part> result;
        if (real.isEmpty()) {
            result = List.of();
        } else {
            float each = Math.min(0.25f, 0.5f / real.size());
            List<Part> parts = new ArrayList<>(real.size());
            for (ResourceLocation dep : real) {
                parts.add(new Part(dep, each));
            }
            result = List.copyOf(parts);
        }
        DERIVED.put(id, result);
        return result;
    }

    /**
     * The unlock requirements added by this graph. The older
     * {@link AbilityUnlocks#baseRequirements(String)} table is still read on top of this one.
     */
    public static List<String> unlockRequirements(String unlockKey) {
        if (unlockKey == null || !unlockKey.startsWith("ability:")) {
            return List.of();
        }
        String path = unlockKey.substring("ability:".length());
        ResourceLocation id = id(path);
        List<ResourceLocation> explicit = EXTRA.get(id);
        List<ResourceLocation> deps = explicit != null ? explicit : defaultUnlock(path);
        List<String> keys = new ArrayList<>(deps.size());
        for (ResourceLocation dep : deps) {
            if (!dep.getPath().equals(path)) {
                keys.add("ability:" + dep.getPath());
            }
        }
        return keys;
    }

    /** The family rule used when a technique has no hand-written requirements. */
    private static List<ResourceLocation> defaultUnlock(String path) {
        if (path.startsWith("senrigan_")) {
            return List.of(id("senrigan"));
        }
        if (path.startsWith("gudodama_") || path.equals("yin_yang_heal")) {
            return List.of(id("six_paths_mode"));
        }
        if (path.startsWith("orb_") || path.startsWith("gravity_")
                || Set.of("golden_wheel", "telekinesis_loot", "projectile_reflect", "flesh_rupture",
                        "otsutsuki_will", "zero_gravity").contains(path)) {
            return List.of(id("tenseigan"));
        }
        if (path.startsWith("sewing_") || path.startsWith("dimension_") || path.startsWith("size_")
                || Set.of("space_drill", "cube_summon", "armor_collapse", "black_rod_throw").contains(path)) {
            return List.of(id("dharma_eye"));
        }
        if (path.startsWith("gate_")) {
            return List.of(id("eight_gates"));
        }
        if (path.startsWith("curse_seal_") && !path.equals("curse_seal_one")) {
            return List.of(id("curse_seal_one"));
        }
        if (path.endsWith("_cloak") && !path.equals("chakra_cloak")) {
            return List.of(id("chakra_cloak"));
        }
        if (path.startsWith("clone_") && !path.equals("shadow_clone")) {
            return List.of(id("shadow_clone"));
        }
        return List.of(id("chakra_charge"));
    }

    /**
     * The skill-tree branch a technique belongs to, or null for the basics that no board owns. The
     * tree is the source of truth: a node says where it sits, and every registered ability has one.
     * The only additions are the scroll-only techniques with no node (kirin, earth_breath).
     */
    public static SkillBranch branchOf(ResourceLocation ability) {
        if (ability == null) {
            return null;
        }
        ensureBranches();
        return BRANCH_OF.get(Mastery.canonical(ability));
    }

    /** @return the branch average as a whole percentage, or -1 when the branch is not counted. */
    public static int branchPercent(INinjaData ninjaData, ResourceLocation ability) {
        if (ninjaData == null) {
            return -1;
        }
        float weight = branchWeight(ability);
        if (weight <= 0f) {
            return -1;
        }
        return Math.round(branchAverage(ninjaData, branchOf(ability)) * 100f);
    }

    /**
     * How much of a technique's effective mastery comes from its whole branch. Zero when the branch
     * is switched off, when the technique has no branch, or when the branch is too small for an
     * average to say anything.
     */
    private static float branchWeight(ResourceLocation ability) {
        if (!NarutoConfig.branchMasteryEnabled) {
            return 0f;
        }
        ResourceLocation id = Mastery.canonical(ability);
        if (OWN_ONLY.contains(id)) {
            return 0f;
        }
        SkillBranch branch = branchOf(id);
        if (branch == null) {
            return 0f;
        }
        List<ResourceLocation> techniques = techniquesOf(branch);
        if (techniques == null || techniques.size() < Math.max(1, NarutoConfig.branchMasteryMinTechniques)) {
            return 0f;
        }
        return (float) Math.max(0d, Math.min(0.3d, NarutoConfig.branchMasteryWeight));
    }

    /**
     * The average development of a branch: every technique counts, and an untouched one is worth a
     * half, exactly like an unmet neighbour. A branch can only reach one when every technique in it
     * has been practised, which is the point: mastering one trick is not mastering the discipline.
     */
    private static float branchAverage(INinjaData ninjaData, SkillBranch branch) {
        List<ResourceLocation> techniques = techniquesOf(branch);
        if (techniques == null || techniques.isEmpty()) {
            return 1f;
        }
        float sum = 0f;
        for (ResourceLocation technique : techniques) {
            sum += clampDependency(Mastery.rawLevel(ninjaData, technique));
        }
        return sum / techniques.size();
    }

    /** Builds the branch map once, from the skill tree plus the scroll-only exceptions. */
    private static void ensureBranches() {
        if (BRANCH_OF != null) {
            return;
        }
        synchronized (TechniqueDependencies.class) {
            if (BRANCH_OF == null) {
                buildBranches();
            }
        }
    }

    private static List<ResourceLocation> techniquesOf(SkillBranch branch) {
        ensureBranches();
        return BRANCH_TECHS.get(branch);
    }

    private static void buildBranches() {
        Map<ResourceLocation, SkillBranch> of = new HashMap<>();
        Map<SkillBranch, List<ResourceLocation>> techniques = new EnumMap<>(SkillBranch.class);
        for (Skill skill : Skill.all()) {
            String unlock = skill.unlock();
            if (unlock == null || !unlock.startsWith("ability:")) {
                continue;
            }
            ResourceLocation id = id(unlock.substring("ability:".length()));
            if (BRANCH_EXEMPT.contains(id)) {
                continue;
            }
            SkillBranch branch = skill.branch();
            if (branch == null || of.putIfAbsent(id, branch) != null) {
                continue;
            }
            techniques.computeIfAbsent(branch, key -> new ArrayList<>()).add(id);
        }
        // Kirin is learned from a scroll and has no node of its own; without this it would stand
        // outside every branch and never feel the discipline it belongs to. The Byakugan far sight
        // is deliberately not added: it is the combo carrier the Byakugan arts ride on, and its own
        // casts are not practice of the discipline, so counting it only pulled the branch average
        // down (it counted as an untouched 0.5 in every Byakugan technique).
        addToBranch(of, techniques, "kirin", SkillBranch.WIND);
        // Earth Breath is scroll-only too, and feels the Wood Release discipline it belongs to.
        addToBranch(of, techniques, "earth_breath", SkillBranch.WOOD);

        Map<SkillBranch, List<ResourceLocation>> frozen = new EnumMap<>(SkillBranch.class);
        techniques.forEach((branch, list) ->
                frozen.put(branch, List.copyOf(new LinkedHashSet<>(list))));
        BRANCH_TECHS = frozen;
        BRANCH_OF = of;
    }

    private static void addToBranch(Map<ResourceLocation, SkillBranch> of,
                                    Map<SkillBranch, List<ResourceLocation>> techniques,
                                    String path, SkillBranch branch) {
        ResourceLocation id = id(path);
        if (of.putIfAbsent(id, branch) == null) {
            techniques.computeIfAbsent(branch, key -> new ArrayList<>()).add(id);
        }
    }

    /** @return whether the graph is switched on for this server. */
    public static boolean enabled() {
        return NarutoConfig.crossMasteryEnabled;
    }

    /**
     * The mastery a technique actually fights at: its own casts blended with the mastery of its
     * neighbours. When the graph is off, or the technique has no real neighbours, this is simply the
     * raw level.
     */
    public static float effective(INinjaData ninjaData, ResourceLocation ability) {
        if (ability == null) {
            return 0f;
        }
        ResourceLocation id = Mastery.canonical(ability);
        float own = Mastery.rawLevel(ninjaData, id);
        if (!enabled()) {
            return own;
        }
        List<Part> parts = parts(id);
        float branch = branchWeight(id);
        if (parts.isEmpty() && branch <= 0f) {
            return own;
        }
        float weightSum = 0f;
        for (Part part : parts) {
            weightSum += part.weight;
        }
        weightSum = Math.min(0.6f, weightSum);
        // A branch may never outweigh the entire dependency slice. The config allows a branch
        // weight up to 0.3, while a single non-basic dependency contributes only 0.25; clamping the
        // branch here keeps the three shares at exactly one even at that config extreme.
        float appliedBranch = parts.isEmpty() ? branch : Math.min(branch, weightSum);
        double log;
        if (parts.isEmpty()) {
            log = (1.0d - appliedBranch) * Math.log(Math.max(0.01d, own));
        } else {
            // The technique keeps its own share exactly as before; the branch's slice comes out of
            // its neighbours instead, so the weights still add up to one and the own weight never
            // falls below the documented 0.4. Scaling the dependencies by what is left of their own
            // sum keeps the total at one instead of over-weighting a fully trained branch.
            log = (1.0d - weightSum) * Math.log(Math.max(0.01d, own));
            float dependencyScale = weightSum <= 0f
                    ? 0f
                    : Math.max(0f, weightSum - appliedBranch) / weightSum;
            for (Part part : parts) {
                float dep = Mastery.rawLevel(ninjaData, part.id());
                log += part.weight * dependencyScale * Math.log(clampDependency(dep));
            }
        }
        if (appliedBranch > 0f) {
            log += appliedBranch * Math.log(branchAverage(ninjaData, branchOf(id)));
        }
        return (float) Math.max(0d, Math.min(1d, Math.exp(log)));
    }

    /** The effective level as a whole percentage, for menus. */
    public static int effectivePercent(INinjaData ninjaData, ResourceLocation ability) {
        return Math.round(effective(ninjaData, ability) * 100f);
    }

    /** The effective level split into a readable list of ingredients, largest first. */
    public static List<Part> breakdown(INinjaData ninjaData, ResourceLocation ability) {
        return parts(ability);
    }

    /** A dependency contributes at least half: not knowing it is a reason to train, not to fail. */
    private static float clampDependency(float level) {
        return Math.max(0.5f, Math.min(1.0f, level));
    }

    /** Deduplicated union of the old table and this graph, for callers that need the whole list. */
    public static List<String> allUnlockRequirements(String unlockKey, List<String> old) {
        Set<String> merged = new LinkedHashSet<>(old);
        merged.addAll(unlockRequirements(unlockKey));
        return List.copyOf(merged);
    }
}
