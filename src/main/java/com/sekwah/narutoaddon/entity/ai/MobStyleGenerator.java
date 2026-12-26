package com.sekwah.narutoaddon.entity.ai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Pure logic for the fighting style a mob gets in the test module. One seed decides everything:
 * the archetype, which techniques the mob knows, its elemental nature, how many gates it may open
 * and whether its shadow clone technique leaves one copy or (5%) two.
 *
 * <p>Kept free of Minecraft imports, like {@link CloneStyleGenerator}, so the rules are easy to
 * test and do not depend on class loading. The game adapter in {@code util/MobArts} stores the
 * rolled style in the mob's persistent data so it survives a reload.</p>
 *
 * <p>The entity type shapes the roll: a zombie leans towards the gates and berserker styles, a
 * skeleton towards ranged tricks, a creeper towards the bomber (henge + genjutsu) style, a witch
 * towards illusions, and so on. Bodies that cannot hold a blade never roll a blade class, ranged
 * bodies prefer ranged archetypes/techniques and the Sharingan, and melee bodies prefer close-range
 * archetypes/techniques. The tables below are plain weights, so adding a mob type is one line.</p>
 *
 * <p>An elite mini-boss rolls seven extra techniques instead of the usual two to three, and a
 * pillager patrol captain is much more likely to roll as one.</p>
 */
public final class MobStyleGenerator {

    public static final String CHAKRA_SHIELD = "chakra_shield";
    public static final String GENJUTSU = "genjutsu";
    public static final String KAI = "kai";
    public static final String BODY_ADAPTATION = "body_adaptation";
    public static final String CHAKRA_FIST = "chakra_fist";
    public static final String CHAKRA_DASH = "chakra_dash";
    public static final String KUNAI_THROW = "kunai_throw";
    public static final String CHAKRA_CHARGE = "chakra_charge";
    public static final String WATER_BULLET = "water_bullet";
    public static final String SHADOW_CLONE = "shadow_clone";
    public static final String HENGE = "henge";
    public static final String FLAME_FIST = "flame_fist";
    public static final String WATER_HAND = "water_hand";
    public static final String ELEMENTAL_EDGE = "elemental_edge";
    public static final String PALM_BLOCK = "palm_block";
    public static final String SIZE_EXPANSION = "size_expansion";
    public static final String KAMAE = "kamae";
    public static final String BLEEDING_BLADE = "bleeding_blade";
    public static final String KESA_GIRI = "kesa_giri";
    public static final String VACUUM_BLADE = "vacuum_blade";
    public static final String PROJECTILE_CUT = "projectile_cut";
    public static final String CLONE_SACRIFICE = "clone_sacrifice";
    public static final String SHURIKEN_SHADOW = "shuriken_shadow";
    public static final String EIGHT_GATES = "eight_gates";
    public static final String CURSE_SEAL_ONE = "curse_seal_one";

    // Gates 4-8 actives
    public static final String PEACOCK = "peacock";
    public static final String TIGER = "tiger";
    public static final String GATE_ELEPHANT = "gate_elephant";
    public static final String CURSE_SEAL_TWO = "curse_seal_two";
    public static final String ELEMENTAL_BLAST = "elemental_blast";

    /** Genjutsu branch's player-targeted illusion ("stranger's mind"). */
    public static final String PLAYER_GENJUTSU = "player_genjutsu";

    // Sharingan (base) actives
    public static final String KURAI = "kurai";
    public static final String SUGGESTION = "suggestion";
    public static final String CHAKRA_TRAIL = "chakra_trail";

    // Byakugan actives
    public static final String ROTATION = "rotation";
    public static final String AIR_PALM = "air_palm";
    public static final String PALM_LANCE = "palm_lance";
    public static final String SIXTY_FOUR_PALMS = "sixty_four_palms";
    public static final String MOUNTAIN_COLLAPSE = "mountain_collapse";
    public static final String JUKEN_PURGE = "juken_purge";
    public static final String CIRCULAR_BLOCK = "circular_block";

    // Mangekyo actives
    public static final String AMATERASU = "amaterasu";
    public static final String TSUKUYOMI = "tsukuyomi";
    public static final String SUSANOO = "susanoo";
    public static final String KAMUI = "kamui";
    public static final String IZANAGI = "izanagi";
    public static final String KAGUTSUCHI = "kagutsuchi";
    public static final String BLACK_SHURIKEN = "black_shuriken";
    public static final String KOTOAMATSUKAMI = "kotoamatsukami";

    /** Actives added to a mob's style when it rolls a base Sharingan. */
    public static final List<String> SHARINGAN_MOVES = List.of(GENJUTSU, PLAYER_GENJUTSU, KURAI,
            SUGGESTION, CHAKRA_TRAIL);
    /** Actives added when it rolls a Byakugan. */
    public static final List<String> BYAKUGAN_MOVES = List.of(ROTATION, AIR_PALM, PALM_LANCE,
            SIXTY_FOUR_PALMS, MOUNTAIN_COLLAPSE, JUKEN_PURGE, CIRCULAR_BLOCK);
    /** Actives added when the Sharingan awakens into a Mangekyo. */
    public static final List<String> MANGEKYO_MOVES = List.of(AMATERASU, TSUKUYOMI, SUSANOO, KAMUI,
            IZANAGI, KAGUTSUCHI, BLACK_SHURIKEN, KOTOAMATSUKAMI);

    public static final int ARCHETYPE_BRAWLER = 0;
    public static final int ARCHETYPE_SWORDSMAN = 1;
    public static final int ARCHETYPE_NINJA = 2;
    public static final int ARCHETYPE_GUARDIAN = 3;
    public static final int ARCHETYPE_BERSERKER = 4;
    public static final int ARCHETYPE_ASSASSIN = 5;
    public static final int ARCHETYPE_TRICKSTER = 6;
    public static final int ARCHETYPE_ILLUSIONIST = 7;
    public static final int ARCHETYPE_ELEMENTALIST = 8;
    public static final int ARCHETYPE_DUELIST = 9;
    public static final int ARCHETYPE_TANK = 10;
    public static final int ARCHETYPE_SUMMONER = 11;
    public static final int ARCHETYPE_BOMBER = 12;
    public static final int ARCHETYPE_COUNT = 13;

    public static final String[] ARCHETYPE_NAMES = {
            "brawler", "swordsman", "ninja", "guardian", "berserker", "assassin", "trickster",
            "illusionist", "elementalist", "duelist", "tank", "summoner", "bomber"
    };

    /** Eye kinds mirror the persistent tags stored by {@code util/MobArts}. */
    public static final int EYE_NONE = 0;
    public static final int EYE_SHARINGAN = 1;
    public static final int EYE_BYAKUGAN = 2;
    public static final int EYE_MANGEKYO = 3;

    /** Mob types that naturally fight at range and should prefer ranged styles and eyes. */
    private static final Set<String> RANGED_PATHS = Set.of(
            "skeleton", "stray", "bogged", "pillager", "witch", "evoker", "illusioner",
            "blaze", "ghast", "shulker", "guardian", "elder_guardian", "snow_golem", "wither");

    /** Mob types that have no hands (or no sword-fighting body) and must never roll a blade class. */
    private static final Set<String> NON_BLADE_PATHS = Set.of(
            "spider", "cave_spider", "silverfish", "endermite", "creeper", "enderman",
            "skeleton", "stray", "bogged", "pillager", "witch", "evoker", "illusioner",
            "blaze", "ghast", "slime", "magma_cube", "phantom", "shulker", "guardian",
            "elder_guardian", "ravager", "hoglin", "zoglin", "wither", "ender_dragon",
            "iron_golem", "snow_golem", "warden", "zombie_villager", "giant");

    /** Techniques that make sense for a ranged mob. */
    private static final Set<String> RANGED_MOVES = Set.of(
            KUNAI_THROW, SHURIKEN_SHADOW, WATER_BULLET, ELEMENTAL_BLAST);

    /** Techniques that make sense for a melee mob. */
    private static final Set<String> MELEE_MOVES = Set.of(
            FLAME_FIST, WATER_HAND, SIZE_EXPANSION, EIGHT_GATES, CURSE_SEAL_ONE,
            KAMAE, BLEEDING_BLADE, KESA_GIRI, VACUUM_BLADE, ELEMENTAL_EDGE, PALM_BLOCK);

    /** Gate rarity: 1 rare, 2 very rare, 3 extremely rare (before the entity multiplier). */
    private static final float GATE_ONE_CHANCE = 0.15f;
    private static final float GATE_TWO_CHANCE = 0.05f;
    private static final float GATE_THREE_CHANCE = 0.01f;
    /** Chance the shadow clone technique leaves two copies instead of one. */
    private static final float DOUBLE_CLONE_CHANCE = 0.05f;

    private static final int[] DEFAULT_WEIGHTS = {
            3, 2, 3, 2, 2, 2, 2, 1, 2, 1, 1, 1, 1
    };

    /** Archetype weights per entity path (namespace ignored). */
    private static final Map<String, int[]> ARCHETYPE_WEIGHTS = new HashMap<>();

    /** Extra weight for a technique on a given entity path; absent means 1.0. */
    private static final Map<String, Map<String, Float>> MOVE_WEIGHTS = new HashMap<>();

    /** Multiplier on the gate rarity roll per entity path. */
    private static final Map<String, Float> GATE_MULTIPLIERS = new HashMap<>();

    /** Fixed elemental nature per entity path (index into {@code Nature.values()}). */
    private static final Map<String, Integer> NATURE_BIAS = new HashMap<>();

    static {
        // ---- Archetype weights: brawler, swordsman, ninja, guardian, berserker, assassin,
        // trickster, illusionist, elementalist, duelist, tank, summoner, bomber ----
        // Humanoid undead and illagers can carry a blade; beasts and casters have their blade
        // columns zeroed and their trickster/ninja/elementalist weights raised instead.
        weights("zombie", 4, 2, 1, 2, 5, 1, 1, 1, 1, 1, 3, 1, 1);
        weights("zombie_villager", 3, 0, 1, 2, 3, 0, 2, 2, 1, 0, 2, 1, 1);
        weights("husk", 4, 2, 1, 3, 3, 1, 1, 1, 1, 1, 4, 1, 1);
        weights("drowned", 2, 2, 3, 2, 2, 2, 1, 1, 5, 1, 1, 1, 1);
        weights("skeleton", 1, 0, 4, 1, 1, 0, 3, 1, 1, 0, 1, 3, 1);
        weights("stray", 1, 0, 3, 1, 1, 0, 2, 1, 6, 0, 1, 1, 1);
        weights("wither_skeleton", 1, 5, 1, 2, 4, 2, 1, 1, 2, 4, 2, 1, 1);
        weights("creeper", 1, 0, 2, 1, 1, 0, 5, 4, 1, 0, 1, 2, 9);
        weights("spider", 4, 0, 2, 1, 3, 0, 3, 1, 1, 0, 1, 1, 1);
        weights("cave_spider", 3, 0, 3, 1, 2, 0, 4, 1, 1, 0, 1, 1, 1);
        weights("enderman", 1, 0, 6, 1, 1, 0, 6, 4, 2, 0, 1, 4, 1);
        weights("witch", 1, 0, 2, 1, 1, 0, 2, 6, 5, 0, 1, 2, 4);
        weights("evoker", 1, 0, 2, 1, 1, 0, 2, 4, 4, 0, 1, 7, 1);
        weights("illusioner", 1, 0, 2, 1, 1, 0, 4, 8, 1, 0, 1, 2, 1);
        weights("vindicator", 3, 5, 1, 1, 4, 2, 1, 1, 1, 5, 1, 1, 1);
        weights("pillager", 1, 0, 4, 1, 1, 0, 2, 1, 2, 0, 1, 1, 1);
        weights("ravager", 5, 0, 1, 2, 5, 0, 1, 1, 1, 0, 6, 1, 1);
        weights("vex", 1, 2, 4, 1, 1, 4, 4, 2, 1, 1, 1, 1, 1);
        weights("blaze", 1, 0, 2, 1, 1, 0, 1, 2, 8, 0, 1, 1, 1);
        weights("piglin", 3, 4, 1, 2, 3, 2, 1, 1, 1, 3, 1, 1, 1);
        weights("piglin_brute", 4, 3, 1, 2, 5, 1, 1, 1, 1, 2, 4, 1, 1);
        weights("zombified_piglin", 3, 5, 1, 2, 3, 1, 1, 1, 1, 2, 1, 1, 1);
        weights("hoglin", 5, 0, 1, 1, 5, 0, 1, 1, 1, 0, 4, 1, 1);
        weights("zoglin", 5, 0, 1, 1, 6, 0, 1, 1, 1, 0, 4, 1, 1);
        weights("ghast", 1, 0, 2, 1, 1, 0, 1, 3, 8, 0, 1, 3, 2);
        weights("slime", 4, 0, 1, 2, 1, 0, 2, 1, 1, 0, 5, 1, 1);
        weights("magma_cube", 3, 0, 1, 2, 2, 0, 1, 1, 5, 0, 4, 1, 1);
        weights("phantom", 1, 0, 3, 1, 1, 0, 3, 1, 2, 0, 1, 1, 1);
        weights("shulker", 1, 0, 1, 5, 1, 0, 1, 2, 2, 0, 4, 2, 1);
        weights("guardian", 1, 0, 1, 5, 1, 0, 1, 2, 5, 0, 3, 2, 1);
        weights("elder_guardian", 1, 0, 1, 5, 1, 0, 1, 2, 5, 0, 5, 2, 1);
        weights("warden", 5, 0, 1, 2, 6, 0, 1, 1, 1, 0, 6, 1, 1);
        weights("wither", 1, 0, 2, 2, 1, 0, 1, 5, 5, 0, 2, 5, 1);
        weights("ender_dragon", 1, 0, 1, 1, 4, 0, 1, 4, 7, 0, 4, 4, 1);
        weights("silverfish", 3, 0, 3, 1, 1, 0, 4, 1, 1, 0, 1, 1, 1);
        weights("endermite", 3, 0, 3, 1, 1, 0, 4, 1, 1, 0, 1, 1, 1);
        weights("iron_golem", 4, 0, 1, 6, 2, 0, 1, 1, 3, 0, 6, 2, 1);
        weights("snow_golem", 1, 0, 3, 2, 1, 0, 2, 1, 5, 0, 2, 1, 1);
        weights("giant", 6, 0, 1, 2, 6, 0, 1, 1, 1, 0, 6, 1, 1);

        // ---- Technique weights per entity ----
        moveWeights("creeper", Map.of(
                GENJUTSU, 6.0f, HENGE, 8.0f, SHADOW_CLONE, 2.0f, CHAKRA_DASH, 2.0f,
                CURSE_SEAL_ONE, 1.5f, KAI, 1.5f, CHAKRA_SHIELD, 1.5f));
        moveWeights("skeleton", Map.ofEntries(
                Map.entry(KUNAI_THROW, 4.0f), Map.entry(WATER_BULLET, 3.0f),
                Map.entry(SHURIKEN_SHADOW, 3.0f), Map.entry(PROJECTILE_CUT, 3.0f),
                Map.entry(CHAKRA_DASH, 0.5f), Map.entry(PALM_BLOCK, 0.5f),
                Map.entry(ELEMENTAL_EDGE, 0.3f), Map.entry(KAMAE, 0.3f),
                Map.entry(BLEEDING_BLADE, 0.3f), Map.entry(KESA_GIRI, 0.3f),
                Map.entry(VACUUM_BLADE, 0.3f)));
        moveWeights("stray", Map.of(
                KUNAI_THROW, 3.0f, WATER_BULLET, 4.0f, SHURIKEN_SHADOW, 3.0f,
                PROJECTILE_CUT, 3.0f, WATER_HAND, 2.0f, FLAME_FIST, 0.2f,
                ELEMENTAL_EDGE, 0.3f, KAMAE, 0.3f, KESA_GIRI, 0.3f));
        moveWeights("pillager", Map.of(
                KUNAI_THROW, 3.0f, WATER_BULLET, 2.0f, SHURIKEN_SHADOW, 3.0f,
                PROJECTILE_CUT, 2.0f, CHAKRA_DASH, 1.5f));
        moveWeights("zombie", Map.ofEntries(
                Map.entry(EIGHT_GATES, 2.0f), Map.entry(CURSE_SEAL_ONE, 2.0f),
                Map.entry(CHAKRA_FIST, 2.0f), Map.entry(FLAME_FIST, 1.5f),
                Map.entry(WATER_HAND, 1.5f), Map.entry(SIZE_EXPANSION, 1.5f),
                Map.entry(PALM_BLOCK, 1.5f), Map.entry(ELEMENTAL_EDGE, 0.8f),
                Map.entry(KAMAE, 0.8f), Map.entry(BLEEDING_BLADE, 0.8f),
                Map.entry(KESA_GIRI, 0.8f), Map.entry(VACUUM_BLADE, 0.8f)));
        moveWeights("husk", Map.of(
                EIGHT_GATES, 2.0f, CURSE_SEAL_ONE, 2.0f, SIZE_EXPANSION, 2.0f,
                PALM_BLOCK, 1.5f, CHAKRA_SHIELD, 1.5f));
        moveWeights("spider", Map.of(
                CHAKRA_DASH, 3.0f, CHAKRA_FIST, 2.0f, SHADOW_CLONE, 2.0f,
                HENGE, 2.0f, GENJUTSU, 1.5f, ELEMENTAL_EDGE, 0.4f, KAMAE, 0.4f,
                BLEEDING_BLADE, 0.4f, KESA_GIRI, 0.4f, VACUUM_BLADE, 0.4f));
        moveWeights("cave_spider", Map.of(
                CHAKRA_DASH, 3.0f, CHAKRA_FIST, 2.0f, SHADOW_CLONE, 2.0f,
                HENGE, 2.0f, GENJUTSU, 1.5f));
        moveWeights("enderman", Map.of(
                CHAKRA_DASH, 3.0f, SHADOW_CLONE, 2.0f, GENJUTSU, 2.0f, HENGE, 2.0f,
                SHURIKEN_SHADOW, 2.0f, KAI, 2.0f, CHAKRA_SHIELD, 2.0f,
                ELEMENTAL_EDGE, 0.4f, KAMAE, 0.4f, KESA_GIRI, 0.4f));
        moveWeights("blaze", Map.of(
                FLAME_FIST, 4.0f, ELEMENTAL_EDGE, 2.0f, ELEMENTAL_BLAST, 4.0f,
                WATER_HAND, 0.2f, WATER_BULLET, 0.2f));
        moveWeights("drowned", Map.of(
                WATER_HAND, 4.0f, WATER_BULLET, 3.0f, ELEMENTAL_EDGE, 2.0f,
                ELEMENTAL_BLAST, 3.0f, FLAME_FIST, 0.2f));
        moveWeights("stray", Map.of(
                KUNAI_THROW, 3.0f, WATER_BULLET, 4.0f, SHURIKEN_SHADOW, 3.0f,
                PROJECTILE_CUT, 3.0f, WATER_HAND, 2.0f, ELEMENTAL_BLAST, 3.0f,
                FLAME_FIST, 0.2f, ELEMENTAL_EDGE, 0.3f, KAMAE, 0.3f, KESA_GIRI, 0.3f));
        moveWeights("witch", Map.of(
                GENJUTSU, 4.0f, HENGE, 3.0f, KAI, 3.0f, CHAKRA_SHIELD, 3.0f,
                SHADOW_CLONE, 2.0f, SHURIKEN_SHADOW, 2.0f));
        moveWeights("evoker", Map.of(
                GENJUTSU, 4.0f, HENGE, 3.0f, KAI, 3.0f, CHAKRA_SHIELD, 3.0f,
                SHADOW_CLONE, 3.0f, SHURIKEN_SHADOW, 2.0f));
        moveWeights("illusioner", Map.of(
                GENJUTSU, 5.0f, HENGE, 4.0f, KAI, 3.0f, CHAKRA_SHIELD, 3.0f,
                SHADOW_CLONE, 3.0f, SHURIKEN_SHADOW, 2.0f));
        moveWeights("vindicator", Map.of(
                ELEMENTAL_EDGE, 3.0f, KAMAE, 3.0f, BLEEDING_BLADE, 3.0f,
                KESA_GIRI, 3.0f, VACUUM_BLADE, 3.0f, PROJECTILE_CUT, 2.0f,
                PALM_BLOCK, 0.2f));
        moveWeights("piglin", Map.of(
                ELEMENTAL_EDGE, 3.0f, KAMAE, 2.0f, BLEEDING_BLADE, 2.0f,
                KESA_GIRI, 2.0f, VACUUM_BLADE, 2.0f, PROJECTILE_CUT, 2.0f,
                PALM_BLOCK, 0.3f));
        moveWeights("wither_skeleton", Map.of(
                ELEMENTAL_EDGE, 3.0f, KAMAE, 3.0f, BLEEDING_BLADE, 3.0f,
                KESA_GIRI, 3.0f, VACUUM_BLADE, 3.0f, PROJECTILE_CUT, 2.0f,
                PALM_BLOCK, 0.2f));
        moveWeights("ravager", Map.of(
                SIZE_EXPANSION, 3.0f, CURSE_SEAL_ONE, 3.0f, EIGHT_GATES, 2.0f,
                CHAKRA_SHIELD, 2.0f, PALM_BLOCK, 2.0f, ELEMENTAL_EDGE, 0.2f,
                KAMAE, 0.2f, KESA_GIRI, 0.2f));
        moveWeights("warden", Map.of(
                SIZE_EXPANSION, 3.0f, CURSE_SEAL_ONE, 3.0f, EIGHT_GATES, 2.0f,
                CHAKRA_SHIELD, 3.0f, PALM_BLOCK, 2.0f, GENJUTSU, 1.5f));
        moveWeights("wither", Map.of(
                GENJUTSU, 3.0f, CURSE_SEAL_ONE, 3.0f, EIGHT_GATES, 2.0f,
                CHAKRA_SHIELD, 3.0f, SHADOW_CLONE, 2.0f, ELEMENTAL_EDGE, 2.0f));
        moveWeights("ender_dragon", Map.of(
                GENJUTSU, 2.0f, CURSE_SEAL_ONE, 2.0f, EIGHT_GATES, 2.0f,
                CHAKRA_SHIELD, 3.0f, SHADOW_CLONE, 2.0f, ELEMENTAL_EDGE, 2.0f));
        moveWeights("iron_golem", Map.of(
                CHAKRA_SHIELD, 4.0f, CURSE_SEAL_ONE, 2.0f, EIGHT_GATES, 2.0f,
                SIZE_EXPANSION, 2.0f, PALM_BLOCK, 2.0f, KAI, 2.0f));
        moveWeights("snow_golem", Map.of(
                KUNAI_THROW, 3.0f, WATER_BULLET, 2.0f, CHAKRA_SHIELD, 2.0f,
                CURSE_SEAL_ONE, 1.5f));

        // ---- Gate rarity multipliers ----
        GATE_MULTIPLIERS.put("zombie", 2.5f);
        GATE_MULTIPLIERS.put("husk", 2.0f);
        GATE_MULTIPLIERS.put("piglin_brute", 2.0f);
        GATE_MULTIPLIERS.put("warden", 3.0f);
        GATE_MULTIPLIERS.put("wither", 2.0f);
        GATE_MULTIPLIERS.put("ender_dragon", 2.0f);
        GATE_MULTIPLIERS.put("skeleton", 0.4f);
        GATE_MULTIPLIERS.put("stray", 0.4f);
        GATE_MULTIPLIERS.put("creeper", 0.5f);
        GATE_MULTIPLIERS.put("spider", 0.8f);
        GATE_MULTIPLIERS.put("cave_spider", 0.8f);
        GATE_MULTIPLIERS.put("witch", 0.8f);
        GATE_MULTIPLIERS.put("blaze", 0.8f);
        GATE_MULTIPLIERS.put("ghast", 0.5f);
        GATE_MULTIPLIERS.put("slime", 0.5f);
        GATE_MULTIPLIERS.put("magma_cube", 0.5f);
        GATE_MULTIPLIERS.put("phantom", 0.8f);
        GATE_MULTIPLIERS.put("shulker", 0.8f);
        GATE_MULTIPLIERS.put("silverfish", 0.5f);
        GATE_MULTIPLIERS.put("endermite", 0.5f);
        GATE_MULTIPLIERS.put("vex", 0.8f);
        GATE_MULTIPLIERS.put("iron_golem", 1.5f);

        // ---- Elemental nature bias (Nature ordinals: FIRE, WATER, WIND, EARTH, WOOD) ----
        NATURE_BIAS.put("blaze", 0);
        NATURE_BIAS.put("magma_cube", 0);
        NATURE_BIAS.put("drowned", 1);
        NATURE_BIAS.put("guardian", 1);
        NATURE_BIAS.put("elder_guardian", 1);
        NATURE_BIAS.put("stray", 1);
        NATURE_BIAS.put("enderman", 2);
        NATURE_BIAS.put("phantom", 2);
        NATURE_BIAS.put("ghast", 2);
        NATURE_BIAS.put("zombie", 3);
        NATURE_BIAS.put("husk", 3);
        NATURE_BIAS.put("ravager", 3);
        NATURE_BIAS.put("warden", 3);
        NATURE_BIAS.put("witch", 4);
        NATURE_BIAS.put("evoker", 4);
        NATURE_BIAS.put("iron_golem", 3);
    }

    private MobStyleGenerator() {
    }

    /** The rolled style, stored on the mob as text and numbers. */
    public static final class Style {
        public final List<String> moves = new ArrayList<>();
        public int archetype;
        public int gateLevel;
        public int cloneCount;
        public int nature;
        public int hengeKind;
        public int kamaeStance;
    }

    public static Style generate(long seed, float maxHealth, boolean hasSword, String entityPath) {
        return generate(seed, maxHealth, hasSword, entityPath, false, false);
    }

    public static Style generate(long seed, float maxHealth, boolean hasSword, String entityPath,
                                 boolean hasRangedWeapon, boolean miniboss) {
        Random rng = new Random(seed);
        Style style = new Style();
        String path = normalizePath(entityPath);
        boolean ranged = isRangedMob(path, hasRangedWeapon);
        boolean bladeCapable = canUseBlade(path, ranged);

        // The four basics every mob with a chakra pool can fall back on.
        style.moves.add(CHAKRA_FIST);
        style.moves.add(CHAKRA_DASH);
        style.moves.add(BODY_ADAPTATION);
        style.moves.add(CHAKRA_CHARGE);

        float pool = Math.max(0.0f, maxHealth) * 4.0f;
        int tier = pool < 100.0f ? 1 : (pool < 250.0f ? 2 : 3);
        // A mini-boss knows the full top-tier set: seven extra techniques instead of the usual
        // two or three a small mob rolls.
        int extras = miniboss ? 7 : (tier == 1 ? 3 : (tier == 2 ? 5 : 7));

        style.archetype = pickArchetype(rng, path, ranged);
        // Blade styles are armed after the roll (the game adapter gives them a katana when
        // needed), so their technique pool is chosen as if they already hold a sword.
        boolean armed = hasSword || (isBladeArchetype(style.archetype) && bladeCapable);
        List<String> poolList = archetypePool(style.archetype, armed);
        Set<String> chosen = new LinkedHashSet<>(style.moves);
        while (chosen.size() < 4 + extras && !poolList.isEmpty()) {
            String picked = pickWeighted(rng, poolList, path, ranged);
            poolList.remove(picked);
            chosen.add(picked);
        }
        // A sacrifice with nothing to sacrifice is a dead technique: pair it with a way to get a copy.
        if (chosen.contains(CLONE_SACRIFICE)
                && !chosen.contains(SHADOW_CLONE)
                && !chosen.contains(SHURIKEN_SHADOW)) {
            chosen.add(SHADOW_CLONE);
        }
        // A creeper's whole trick is sneaking up disguised and stopping the escape with an illusion.
        if ("creeper".equals(path)) {
            chosen.add(HENGE);
            chosen.add(GENJUTSU);
        }

        // Gates: rolled independently of the archetype so any strong enough mob may be one of the
        // few gate users. The rarity ladder is 1 (rare) / 2 (very rare) / 3 (extremely rare),
        // scaled by the entity's own multiplier (zombies are keen on them, skeletons are not).
        float gateMult = GATE_MULTIPLIERS.getOrDefault(path, 1.0f);
        float gateRoll = rng.nextFloat();
        if (gateRoll < GATE_THREE_CHANCE * gateMult) {
            style.gateLevel = 3;
        } else if (gateRoll < GATE_TWO_CHANCE * gateMult) {
            style.gateLevel = 2;
        } else if (gateRoll < GATE_ONE_CHANCE * gateMult) {
            style.gateLevel = 1;
        }
        if (style.gateLevel > 0) {
            chosen.add(EIGHT_GATES);
        }

        style.cloneCount = chosen.contains(SHADOW_CLONE)
                ? (rng.nextFloat() < DOUBLE_CLONE_CHANCE ? 2 : 1)
                : 0;
        style.nature = NATURE_BIAS.getOrDefault(path, rng.nextInt(5));
        // Kind 4 wears the face of the player it is fighting (skin and nickname); the other kinds
        // are the harmless animals a mob turns into for its stalking disguise.
        style.hengeKind = rng.nextInt(100) < 5 ? 4 : rng.nextInt(4);
        style.kamaeStance = rng.nextInt(3);
        style.moves.clear();
        style.moves.addAll(chosen);
        return style;
    }

    /** @return the path part of an entity key such as {@code minecraft:zombie}. */
    public static String normalizePath(String entityKey) {
        if (entityKey == null) {
            return "";
        }
        int colon = entityKey.indexOf(':');
        return colon >= 0 ? entityKey.substring(colon + 1) : entityKey;
    }

    /** The fighting classes that wield a blade and must be given one when the style rolls them. */
    public static boolean isBladeArchetype(int archetype) {
        return archetype == ARCHETYPE_SWORDSMAN
                || archetype == ARCHETYPE_DUELIST
                || archetype == ARCHETYPE_ASSASSIN;
    }

    /** Whether this mob body can actually carry a blade at all. */
    public static boolean canUseBlade(String entityPath, boolean ranged) {
        if (ranged) {
            return false;
        }
        return !NON_BLADE_PATHS.contains(normalizePath(entityPath));
    }

    /** True for mob types that naturally shoot, throw or cast at range. */
    public static boolean isRangedMob(String entityPath, boolean hasRangedWeapon) {
        if (hasRangedWeapon) {
            return true;
        }
        return RANGED_PATHS.contains(normalizePath(entityPath));
    }

    /** Share of eye rolls that become a Sharingan: ranged mobs lean to it, melee mobs lean away. */
    public static float sharinganShare(boolean ranged) {
        return ranged ? 0.75f : 0.35f;
    }

    /**
     * Hidden chakra multiplier for a styled mob. It stacks on top of the health-derived base pool:
     * an ordinary styled body starts at 2x, Byakugan 3x, Sharingan 4x, Mangekyo 6x, gates add
     * +25% per open gate, elite mini-bosses multiply the whole pool by 3x and a trait adds 10%.
     * A body without any Naruto style keeps the plain 1x pool.
     */
    public static float chakraMultiplier(boolean styled, int eye, int gates, boolean elite,
                                         boolean trait) {
        if (!styled && eye == EYE_NONE && gates <= 0 && !elite) {
            return 1.0f;
        }
        float multiplier = 1.0f;
        if (styled) {
            multiplier *= 2.0f;
        }
        if (eye == EYE_BYAKUGAN) {
            multiplier *= 1.5f;
        } else if (eye == EYE_SHARINGAN) {
            multiplier *= 2.0f;
        } else if (eye == EYE_MANGEKYO) {
            multiplier *= 3.0f;
        }
        if (gates > 0) {
            multiplier *= 1.0f + Math.min(8, gates) * 0.25f;
        }
        if (elite) {
            multiplier *= 3.0f;
        }
        if (trait) {
            multiplier *= 1.1f;
        }
        return multiplier;
    }

    /**
     * Experience multiplier for a mob that carries a Naruto style. An ordinary styled mob is worth
     * 1.5x, a Sharingan 3.5x, a Mangekyo 4.5x, and the Eight Gates 9.5x (plus one more step per
     * extra gate level). Elite mini-bosses and trait holders add a small further bonus, and a mob
     * with no style at all stays at the vanilla 1x.
     */
    public static float experienceMultiplier(boolean styled, int eye, int gates, boolean elite,
                                             boolean trait) {
        if (!styled && eye == EYE_NONE && gates <= 0 && !elite) {
            return 1.0f;
        }
        float multiplier = 1.0f;
        if (styled) {
            multiplier += 0.5f;
        }
        if (eye == EYE_BYAKUGAN) {
            multiplier += 1.0f;
        } else if (eye == EYE_SHARINGAN) {
            multiplier += 2.0f;
        } else if (eye == EYE_MANGEKYO) {
            multiplier += 3.0f;
        }
        if (gates > 0) {
            multiplier += Math.min(8, gates);
        }
        if (elite) {
            multiplier += 1.0f;
        }
        if (trait) {
            multiplier += 0.25f;
        }
        return multiplier;
    }

    private static int pickArchetype(Random rng, String path, boolean ranged) {
        int[] base = ARCHETYPE_WEIGHTS.getOrDefault(path, DEFAULT_WEIGHTS);
        int[] weights = base.clone();
        boolean bladeAllowed = canUseBlade(path, ranged);
        for (int i = 0; i < weights.length; i++) {
            int value = Math.max(0, weights[i]);
            if (isBladeArchetype(i) && !bladeAllowed) {
                value = 0;
            }
            if (ranged) {
                if (i == ARCHETYPE_BRAWLER || i == ARCHETYPE_BERSERKER) {
                    value = value / 2;
                } else if (i == ARCHETYPE_GUARDIAN || i == ARCHETYPE_TANK) {
                    value = Math.max(0, value - 1);
                } else if (i == ARCHETYPE_NINJA) {
                    value += 2;
                } else if (i == ARCHETYPE_TRICKSTER || i == ARCHETYPE_ILLUSIONIST
                        || i == ARCHETYPE_ELEMENTALIST || i == ARCHETYPE_SUMMONER
                        || i == ARCHETYPE_BOMBER) {
                    value += 1;
                }
            } else if (i == ARCHETYPE_BRAWLER || i == ARCHETYPE_BERSERKER
                    || i == ARCHETYPE_GUARDIAN || i == ARCHETYPE_DUELIST
                    || i == ARCHETYPE_TANK || (i == ARCHETYPE_SWORDSMAN && bladeAllowed)) {
                value += 1;
            } else if (i == ARCHETYPE_ILLUSIONIST || i == ARCHETYPE_SUMMONER
                    || i == ARCHETYPE_NINJA || i == ARCHETYPE_TRICKSTER) {
                value = value / 2;
            }
            weights[i] = value;
        }
        int total = 0;
        for (int weight : weights) {
            total += Math.max(0, weight);
        }
        if (total <= 0) {
            return ARCHETYPE_BRAWLER;
        }
        int roll = rng.nextInt(total);
        for (int i = 0; i < weights.length; i++) {
            roll -= Math.max(0, weights[i]);
            if (roll < 0) {
                return i;
            }
        }
        return ARCHETYPE_BRAWLER;
    }

    private static String pickWeighted(Random rng, List<String> pool, String path, boolean ranged) {
        float total = 0.0f;
        for (String move : pool) {
            total += moveWeight(path, move, ranged);
        }
        float roll = rng.nextFloat() * total;
        for (String move : pool) {
            roll -= moveWeight(path, move, ranged);
            if (roll <= 0.0f) {
                return move;
            }
        }
        return pool.get(pool.size() - 1);
    }

    private static float moveWeight(String path, String move, boolean ranged) {
        Map<String, Float> map = MOVE_WEIGHTS.get(path);
        float weight = map == null ? 1.0f : map.getOrDefault(move, 1.0f);
        if (ranged) {
            if (RANGED_MOVES.contains(move)) {
                weight *= 1.4f;
            } else if (MELEE_MOVES.contains(move)) {
                weight *= 0.5f;
            }
        } else if (MELEE_MOVES.contains(move)) {
            weight *= 1.15f;
        } else if (RANGED_MOVES.contains(move)) {
            weight *= 0.75f;
        }
        return weight;
    }

    private static List<String> archetypePool(int archetype, boolean hasSword) {
        List<String> moves = new ArrayList<>();
        switch (archetype) {
            case ARCHETYPE_SWORDSMAN -> moves.addAll(Arrays.asList(
                    ELEMENTAL_EDGE, KAMAE, BLEEDING_BLADE, KESA_GIRI, VACUUM_BLADE,
                    PROJECTILE_CUT, SHURIKEN_SHADOW, CLONE_SACRIFICE, SHADOW_CLONE,
                    KUNAI_THROW));
            case ARCHETYPE_NINJA -> moves.addAll(Arrays.asList(
                    GENJUTSU, HENGE, SHADOW_CLONE, SHURIKEN_SHADOW, WATER_BULLET,
                    KUNAI_THROW, KAI, CHAKRA_SHIELD, CLONE_SACRIFICE));
            case ARCHETYPE_GUARDIAN -> moves.addAll(Arrays.asList(
                    CHAKRA_SHIELD, KAI, GENJUTSU, CLONE_SACRIFICE, SIZE_EXPANSION,
                    CURSE_SEAL_ONE, SHADOW_CLONE, SHURIKEN_SHADOW, KUNAI_THROW,
                    WATER_BULLET));
            case ARCHETYPE_BERSERKER -> moves.addAll(Arrays.asList(
                    EIGHT_GATES, CURSE_SEAL_ONE, FLAME_FIST, SIZE_EXPANSION,
                    CLONE_SACRIFICE, PALM_BLOCK, CHAKRA_SHIELD, KAI, WATER_HAND));
            case ARCHETYPE_ASSASSIN -> moves.addAll(Arrays.asList(
                    CHAKRA_DASH, KUNAI_THROW, SHURIKEN_SHADOW, SHADOW_CLONE, HENGE,
                    BLEEDING_BLADE, KESA_GIRI, VACUUM_BLADE, ELEMENTAL_EDGE, KAMAE,
                    CLONE_SACRIFICE));
            case ARCHETYPE_TRICKSTER -> moves.addAll(Arrays.asList(
                    HENGE, GENJUTSU, SHADOW_CLONE, SHURIKEN_SHADOW, CLONE_SACRIFICE,
                    KAI, CHAKRA_SHIELD, KUNAI_THROW, WATER_BULLET));
            case ARCHETYPE_ILLUSIONIST -> moves.addAll(Arrays.asList(
                    GENJUTSU, KAI, HENGE, SHADOW_CLONE, CHAKRA_SHIELD, SHURIKEN_SHADOW,
                    KUNAI_THROW));
            case ARCHETYPE_ELEMENTALIST -> moves.addAll(Arrays.asList(
                    FLAME_FIST, WATER_HAND, ELEMENTAL_EDGE, WATER_BULLET, PROJECTILE_CUT,
                    ELEMENTAL_BLAST, CHAKRA_SHIELD, KAI, SIZE_EXPANSION));
            case ARCHETYPE_DUELIST -> moves.addAll(Arrays.asList(
                    KAMAE, BLEEDING_BLADE, KESA_GIRI, VACUUM_BLADE, ELEMENTAL_EDGE,
                    PROJECTILE_CUT, PALM_BLOCK, CHAKRA_DASH, SHURIKEN_SHADOW));
            case ARCHETYPE_TANK -> moves.addAll(Arrays.asList(
                    CHAKRA_SHIELD, PALM_BLOCK, SIZE_EXPANSION, CURSE_SEAL_ONE, KAI,
                    CLONE_SACRIFICE, EIGHT_GATES, BODY_ADAPTATION));
            case ARCHETYPE_SUMMONER -> moves.addAll(Arrays.asList(
                    SHADOW_CLONE, SHURIKEN_SHADOW, CLONE_SACRIFICE, GENJUTSU, KAI,
                    CHAKRA_SHIELD, HENGE, WATER_BULLET));
            case ARCHETYPE_BOMBER -> moves.addAll(Arrays.asList(
                    HENGE, GENJUTSU, SHADOW_CLONE, CHAKRA_DASH, CURSE_SEAL_ONE, KAI,
                    CHAKRA_SHIELD, SHURIKEN_SHADOW));
            default -> moves.addAll(Arrays.asList(
                    FLAME_FIST, WATER_HAND, SIZE_EXPANSION, CURSE_SEAL_ONE, CHAKRA_SHIELD,
                    KAI, CLONE_SACRIFICE, SHADOW_CLONE, KUNAI_THROW, WATER_BULLET,
                    EIGHT_GATES));
        }
        if (!hasSword) {
            moves.add(PALM_BLOCK);
        } else {
            moves.remove(PALM_BLOCK);
        }
        return moves;
    }

    private static void weights(String path, int... values) {
        ARCHETYPE_WEIGHTS.put(path, values);
    }

    private static void moveWeights(String path, Map<String, Float> weights) {
        MOVE_WEIGHTS.put(path, weights);
    }
}
