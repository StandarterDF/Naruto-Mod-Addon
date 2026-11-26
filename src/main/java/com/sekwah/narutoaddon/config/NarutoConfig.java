package com.sekwah.narutoaddon.config;

import com.sekwah.narutoaddon.util.BarDesigns;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public class NarutoConfig {

    public static final String SERVER = "server";
    public static final String CATEGORY_WEAPONS = "weapons";

    // Settings about players
    public static final String CATEGORY_PLAYER = "player";

    public static final String CLIENT = "client";

    public static final String CATEGORY_UI = "ui";
    public static final String ENERGY_BARS = "energy_bars";

    public static final String CATEGORY_KAMUI = "kamui";

    public static final String CATEGORY_DOJUTSU = "dojutsu";

    public static final String CATEGORY_FRIENDS = "friends";

    public static final ForgeConfigSpec MOD_CONFIG;

    private static final ForgeConfigSpec.BooleanValue CONFIG_OVERRIDE_BASE_POOL;
    public static boolean overrideBasePool;

    /**
     * The baked values above are meaningless until {@link #loadVariables()} has run at least once,
     * and the pool override must never write those zeroes into the base mod.
     */
    private static boolean loaded;

    /** The override is logged once: config events fire for every mod's config, many times over. */
    private static boolean poolCopyLogged;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MAX_CHAKRA;
    public static float maxChakra;

    /** Maximum capacity the live chakra meditation pair can add to the pool. */
    private static final ForgeConfigSpec.DoubleValue CONFIG_CLONE_CHAKRA_CAPACITY_CAP;
    public static float cloneChakraCapacityCap = 200.0f;

    /** How much of a second clone's recovery rate reaches the caster: rate * (1 + falloff * (linked - 1)). */
    private static final ForgeConfigSpec.DoubleValue CONFIG_CLONE_RECOVERY_FALLOFF;
    public static float cloneRecoveryFalloff = 0.5f;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MAX_STAMINA;
    public static float maxStamina;

    private static final ForgeConfigSpec.DoubleValue CONFIG_CHAKRA_REGEN;
    public static float chakraRegen;

    private static final ForgeConfigSpec.DoubleValue CONFIG_STAMINA_REGEN;
    public static float staminaRegen;

    private static final ForgeConfigSpec.IntValue CONFIG_MAX_SUBSTITUTIONS;
    public static int maxSubstitutions;

    private static final ForgeConfigSpec.IntValue CONFIG_SUBSTITUTION_REGEN_TIME;
    public static float substitutionRegenRate;

    private static final ForgeConfigSpec.BooleanValue CONFIG_KUNAI_BLOCK_DAMAGE;
    public static boolean kunaiBlockDamage;

    private static final ForgeConfigSpec.DoubleValue CONFIG_KUNAI_EXPLOSION_RADIUS;
    public static float kunaiExplosionRadius;

    private static final ForgeConfigSpec.DoubleValue CONFIG_PAPERBOMB_EXPLOSION_RADIUS;
    public static float paperbombExplosionRadius;

    private static final ForgeConfigSpec.BooleanValue CONFIG_PAPERBOMB_BLOCK_DAMAGE;
    public static boolean paperbombBlockDamage;

    private static final ForgeConfigSpec.BooleanValue CONFIG_TAILED_BALL_BLOCK_DAMAGE;
    public static boolean tailedBallBlockDamage;

    private static final ForgeConfigSpec.IntValue CONFIG_JUTSU_KEYBIND_HOLD_THRESHOLD;
    public static int jutsuKeybindHoldThreshold;

    private static final ForgeConfigSpec.IntValue CONFIG_JUTSU_CAST_DELAY;
    public static int jutsuCastDelay;

    private static final ForgeConfigSpec.IntValue CONFIG_CHAKRA_BAR_DESIGN;
    public static int chakraBarDesign;

    private static final ForgeConfigSpec.BooleanValue CONFIG_MODE_TIMER_HUD_ENABLED;
    public static boolean modeTimerHudEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_KAMUI_ENABLED;
    public static boolean kamuiEnabled;

    private static final ForgeConfigSpec.IntValue CONFIG_KAMUI_TRANSFER_BASE_SECONDS;
    public static int kamuiTransferBaseSeconds;

    private static final ForgeConfigSpec.BooleanValue CONFIG_KAMUI_FRIEND_TRAVEL;
    public static boolean kamuiFriendTravel;

    private static final ForgeConfigSpec.IntValue CONFIG_KAMUI_PHASE_MAX_SECONDS;
    public static int kamuiPhaseMaxSeconds;

    private static final ForgeConfigSpec.BooleanValue CONFIG_RINNEGAN_ENABLED;
    public static boolean rinneganEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_CHIBAKU_TENSEI_ENABLED;
    public static boolean chibakuTenseiEnabled;

    private static final ForgeConfigSpec.IntValue CONFIG_CHIBAKU_TENSEI_RADIUS;
    public static int chibakuTenseiRadius;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SHARINGAN_ENABLED;
    public static boolean sharinganEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_BYAKUGAN_ENABLED;
    public static boolean byakuganEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_BYAKUGAN_SCREEN_FX;
    public static boolean byakuganScreenFx;

    private static final ForgeConfigSpec.BooleanValue CONFIG_DHARMA_EYE_ENABLED;
    public static boolean dharmaEyeEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_TENSEIGAN_ENABLED;
    public static boolean tenseiganEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SENRIGAN_ENABLED;
    public static boolean senriganEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_FRIENDS_ENABLED;
    public static boolean friendsEnabled;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MAX_SENIN_MANA;
    public static float maxSeninMana;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SAGE_MODE_ENABLED;
    public static boolean sageModeEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SAGE_BUFFS_ENABLED;
    public static boolean sageBuffsEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SAGE_KATA_ENABLED;
    public static boolean sageKataEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_HENGE_ENABLED;
    public static boolean hengeEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_HENGE_REACTIONS_ENABLED;
    public static boolean hengeReactionsEnabled;

    // Mastery: the more a technique is used, the cheaper it becomes.

    private static final ForgeConfigSpec.BooleanValue CONFIG_MASTERY_ENABLED;
    public static boolean masteryEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_CROSS_MASTERY_ENABLED;
    public static boolean crossMasteryEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_BRANCH_MASTERY_ENABLED;
    public static boolean branchMasteryEnabled;

    private static final ForgeConfigSpec.DoubleValue CONFIG_BRANCH_MASTERY_WEIGHT;
    public static double branchMasteryWeight;

    private static final ForgeConfigSpec.IntValue CONFIG_BRANCH_MASTERY_MIN_TECHNIQUES;
    public static int branchMasteryMinTechniques;

    private static final ForgeConfigSpec.IntValue CONFIG_MASTERY_HALFWAY_CASTS;
    public static int masteryHalfwayCasts;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MASTERY_EXPONENT;
    public static double masteryExponent;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MASTERY_COST_REDUCTION;
    public static double masteryCostReduction;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MASTERY_COOLDOWN_REDUCTION;
    public static double masteryCooldownReduction;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MASTERY_SEAL_FREE;
    public static double masterySealFree;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MEDITATION_RADIUS_MAX;
    public static double meditationRadiusMax;

    private static final ForgeConfigSpec.DoubleValue CONFIG_SENSING_RADIUS_MAX;
    public static double sensingRadiusMax;

    private static final ForgeConfigSpec.DoubleValue CONFIG_SENSING_NIGHT_VISION_COST;
    public static double sensingNightVisionChakraPerSecond;

    private static final ForgeConfigSpec.BooleanValue CONFIG_WIDE_DIG_ENABLED;
    public static boolean wideDigEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_ORE_SENSE_ENABLED;
    public static boolean oreSenseEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_ADHESION_ENABLED;
    public static boolean adhesionEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_ADAPTATION_ENABLED;
    public static boolean adaptationEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SMOKE_ENABLED;
    public static boolean smokeEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SMOKE_BLIND_PLAYERS;
    public static boolean smokeBlindPlayers;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SILENCE_ENABLED;
    public static boolean silenceEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_ENVIRONMENT_ENABLED;
    public static boolean environmentEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SCROLL_LOOT_ENABLED;
    public static boolean scrollLootEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SLEEP_RESTORES_CHAKRA;
    public static boolean sleepRestoresChakra;

    private static final ForgeConfigSpec.BooleanValue CONFIG_MODE_STRAIN_ENABLED;
    public static boolean modeStrainEnabled;

    private static final ForgeConfigSpec.DoubleValue CONFIG_MODE_STRAIN_TAU_SCALE;
    public static float modeStrainTauScale;

    private static final ForgeConfigSpec.BooleanValue CONFIG_GATE_STRAIN_ENABLED;
    public static boolean gateStrainEnabled;

    private static final ForgeConfigSpec.DoubleValue CONFIG_GATE_STRAIN_TAU_SCALE;
    public static float gateStrainTauScale;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SLEEP_RESETS_STRAIN;
    public static boolean sleepResetsStrain;

    private static final ForgeConfigSpec.DoubleValue CONFIG_RESTED_CHAKRA_REGEN_MULTIPLIER;
    public static float restedChakraRegenMultiplier;

    private static final ForgeConfigSpec.IntValue CONFIG_RESTED_BUFF_SECONDS;
    public static int restedBuffSeconds;

    private static final ForgeConfigSpec.BooleanValue CONFIG_CHAKRA_FLOW_ENABLED;
    public static boolean chakraFlowEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_CHAKRA_EXHAUSTION_ENABLED;
    public static boolean chakraExhaustionEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_JUTSU_LOUDNESS_ENABLED;
    public static boolean jutsuLoudnessEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_MEDITATION_AMBIENCE_ENABLED;
    public static boolean meditationAmbienceEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_LIGHTNING_CHARGES_BATTERIES;
    public static boolean lightningChargesBatteries;

    private static final ForgeConfigSpec.BooleanValue CONFIG_MARKER_RESPAWN_ENABLED;
    public static boolean markerRespawnEnabled;

    private static final ForgeConfigSpec.IntValue CONFIG_SENTRY_SEAL_RADIUS;
    public static int sentrySealRadius;

    private static final ForgeConfigSpec.BooleanValue CONFIG_SENTRY_SEAL_SUPPRESSES_SPAWNS;
    public static boolean sentrySealSuppressesSpawns;

    private static final ForgeConfigSpec.BooleanValue CONFIG_ELEMENTAL_STATES_ENABLED;
    public static boolean elementalStatesEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_NINJA_RANKS_ENABLED;
    public static boolean ninjaRanksEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_GENJUTSU_ON_PLAYERS;
    public static boolean genjutsuOnPlayers;

    private static final ForgeConfigSpec.BooleanValue CONFIG_HARD_PROGRESSION_ENABLED;
    public static boolean hardProgressionEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_BRANCH_NODE_GATING_ENABLED;
    public static boolean branchNodeGatingEnabled;

    private static final ForgeConfigSpec.BooleanValue CONFIG_MOBS_TARGET_CLONES;
    public static boolean mobsTargetClones;

    private static final ForgeConfigSpec.BooleanValue CONFIG_CLONES_PICK_UP_LOOT;
    public static boolean clonesPickUpLoot;

    /** Repeat XP from torn notes after all 388 pages are known; off restores the old "all read" ending. */
    private static final ForgeConfigSpec.BooleanValue CONFIG_NOTE_REPEAT_XP_ENABLED;
    public static boolean noteRepeatXpEnabled = true;

    //private static final ForgeConfigSpec.BooleanValue CONFIG_STARTS_AS_NINJA;
    //public static boolean startsAsNinja;

    static {
        ForgeConfigSpec.Builder configBuilder = new ForgeConfigSpec.Builder();

        // ===========================================================
        // Server Settings
        // ===========================================================
        configBuilder.comment("Server based settings").push(SERVER);

        configBuilder.comment("Player settings").push(CATEGORY_PLAYER);

//        CONFIG_STARTS_AS_NINJA = configBuilder.comment("Does the player start as a ninja by default?")
//                .define("startsAsNinja", true);

        configBuilder.comment("Stuff such as regen rates and maximum (will likely change with updates, e.g. stats system)").push(ENERGY_BARS);

        CONFIG_OVERRIDE_BASE_POOL = configBuilder
                .comment("Do the numbers below define the chakra, stamina and substitution bars?",
                        "The base mod keeps its own numbers in config/naruto-mod.toml, and its defaults are",
                        "the ones from a later, rebalanced build (100 chakra, 3 substitutions), while every",
                        "technique cost and the whole skill tree here are balanced around 25 chakra and one",
                        "substitution. With this on, the addon's maximums AND its regeneration are the ones",
                        "that count: the base's own maximums and trickle are written over on every config",
                        "load, and the bars come back at the rates set below. Turn it off to keep the base",
                        "mod's own numbers - then the addon only adds its bonuses (tree, armour, eyes,",
                        "scrolls) on top of them and this section's regeneration values are ignored.")
                .define("overrideBasePool", true);

        CONFIG_MAX_CHAKRA = configBuilder.comment("Max Chakra")
                .defineInRange("maxChakra",  25F ,  0d, Double.MAX_VALUE);

        CONFIG_CLONE_CHAKRA_CAPACITY_CAP = configBuilder.comment(
                        "Maximum extra pool the living chakra meditation clones can open up, even",
                        "when more than two are linked. Nature-energy meditation is unaffected.")
                .defineInRange("cloneChakraCapacityCap", 200d, 0d, Double.MAX_VALUE);

        CONFIG_CLONE_RECOVERY_FALLOFF = configBuilder.comment(
                        "Recovery from several in-range chakra meditation clones: the second and later",
                        "clones add this share of one clone's rate instead of their full rate.")
                .defineInRange("cloneRecoveryFalloff", 0.5d, 0d, Double.MAX_VALUE);

        CONFIG_CHAKRA_REGEN = configBuilder.comment("Chakra Regen per tick (20 ticks = one second, so 0.05 is 1 point per second)")
                .defineInRange("chakraRegen",  0.05d ,  0d, Double.MAX_VALUE);

        CONFIG_MAX_STAMINA = configBuilder.comment("Max Stamina")
                .defineInRange("maxStamina",  100F ,  0d, Double.MAX_VALUE);

        CONFIG_STAMINA_REGEN = configBuilder.comment(
                        "Stamina Regen per tick (20 ticks = one second, so 0.4 is 8 points per second,",
                        "a full 100 bar in about 13 seconds). A sage, chakra flow and creative mode",
                        "multiply it, armour weight takes up to 30% off it, and a bar taken to zero",
                        "comes back at half rate.")
                .defineInRange("staminaRegen",  0.4d ,  0d, Double.MAX_VALUE);

        CONFIG_MAX_SUBSTITUTIONS = configBuilder.comment("Max Substitutions (base; skill tree nodes add more)")
                .defineInRange("maxSubstitutions",  1 ,  0, Integer.MAX_VALUE);

        CONFIG_SUBSTITUTION_REGEN_TIME = configBuilder.comment("Substitution Regen Time (Seconds)")
                        .defineInRange("substitutionRegenTime",  60 ,  0, Integer.MAX_VALUE);

        CONFIG_MAX_SENIN_MANA = configBuilder.comment("Max nature energy (senin mana) a ninja can gather, and the pool sage mode drains")
                .defineInRange("maxSeninMana",  100F ,  0d, Double.MAX_VALUE);

        CONFIG_SAGE_MODE_ENABLED = configBuilder.comment("Can players gather nature energy and enter sage mode?")
                .define("sageModeEnabled", true);

        CONFIG_SAGE_BUFFS_ENABLED = configBuilder.comment("Do the sage mode body perks apply: hunger stillness,"
                        + " free landings, halved stamina costs, periodic cleansing and senjutsu perception?")
                .define("sageBuffsEnabled", true);

        CONFIG_SAGE_KATA_ENABLED = configBuilder.comment("Does the frog kata strike around a sage's blows, and"
                        + " does sage mode lengthen melee reach?")
                .define("sageKataEnabled", true);

        CONFIG_HENGE_ENABLED = configBuilder.comment("Can players copy another player's skin and name with henge?")
                .define("hengeEnabled", true);

        CONFIG_HENGE_REACTIONS_ENABLED = configBuilder.comment("Do mobs react to a disguise? A face that"
                        + " belongs to a monster scares villagers into running and turns iron golems against"
                        + " the wearer. Off by default: it changes how the world's AI behaves.")
                .define("hengeReactionsEnabled", false);

        configBuilder.comment("Technique mastery: every cast makes a technique a little cheaper, and"
                + " a death takes a small, flat amount back; techniques also grow from the techniques they are built on").push("mastery");

        CONFIG_MASTERY_ENABLED = configBuilder.comment("Should techniques get cheaper and faster the more they are used?")
                .define("masteryEnabled", true);

        CONFIG_CROSS_MASTERY_ENABLED = configBuilder.comment("Should a technique also grow from the techniques it is built on"
                        + " (Amaterasu from the fire breath and the Sharingan, the perfect cloak from both cloaks below it),"
                        + " for learning gates, price, cooldown and effect? Turn off to keep every technique on its own cast count.")
                .define("crossMasteryEnabled", true);

        CONFIG_BRANCH_MASTERY_ENABLED = configBuilder.comment("Should a technique also lean on its whole skill-tree branch?"
                        + " The branch average is mixed in with a small weight, so a caster has to develop the whole"
                        + " discipline instead of perfecting one technique and ignoring its neighbours.")
                .define("branchMasteryEnabled", true);

        CONFIG_BRANCH_MASTERY_WEIGHT = configBuilder.comment("How much of the effective mastery comes from the branch average"
                        + " (0.12 = 12%). The weight is taken from the direct dependencies, so the technique's own share"
                        + " never falls below 40%. Branches with fewer techniques than branchMasteryMinTechniques are skipped.")
                .defineInRange("branchMasteryWeight", 0.12d, 0d, 0.3d);

        CONFIG_BRANCH_MASTERY_MIN_TECHNIQUES = configBuilder.comment("Branches with fewer techniques than this are too small for"
                        + " an average to mean anything, so they are left out of branch mastery.")
                .defineInRange("branchMasteryMinTechniques", 3, 1, 30);

        CONFIG_MASTERY_HALFWAY_CASTS = configBuilder.comment("How many casts of a technique it takes to reach half of its mastery")
                .defineInRange("halfwayCasts", 40, 1, Integer.MAX_VALUE);

        CONFIG_MASTERY_EXPONENT = configBuilder.comment("How slow a technique's mastery is to get going: at 1 the first casts"
                        + " already pay off, higher values make the early casts worth almost nothing while keeping the"
                        + " halfway point at halfwayCasts (2 is the intended default)")
                .defineInRange("exponent", 2.0d, 0.1d, 10.0d);

        CONFIG_MASTERY_COST_REDUCTION = configBuilder.comment("How much cheaper a fully mastered technique gets (0.4 = 40% cheaper)")
                .defineInRange("costReduction", 0.4d, 0d, 0.95d);

        CONFIG_MASTERY_COOLDOWN_REDUCTION = configBuilder.comment("How much shorter a fully mastered technique's cooldown gets (0.4 = 40% shorter)")
                .defineInRange("cooldownReduction", 0.4d, 0d, 0.95d);

        CONFIG_MASTERY_SEAL_FREE = configBuilder.comment("Mastery at which the chakra seal is no longer needed at all, even for the multi shadow clone")
                .defineInRange("sealFreeAt", 0.9d, 0d, 1d);

        CONFIG_MEDITATION_RADIUS_MAX = configBuilder.comment("How far, in blocks, a fully mastered meditation reaches at most, for both the chakra and the senin pair")
                .defineInRange("meditationRadiusMax", 512d, 8d, 100000d);

        configBuilder.pop();

        configBuilder.comment("Chakra sensing: the held sense that shows what is around the caster, and the"
                + " tapped night vision trick").push("sensing");

        CONFIG_SENSING_RADIUS_MAX = configBuilder.comment("How far, in blocks, a fully mastered chakra sense reaches"
                        + " (an untrained sense always reaches 16). 96 is six chunks.")
                .defineInRange("radiusMax", 96d, 16d, 100000d);

        CONFIG_SENSING_NIGHT_VISION_COST = configBuilder.comment("Chakra burnt per second while the night vision trick is up")
                .defineInRange("nightVisionChakraPerSecond", 1.0d, 0d, 100d);

        configBuilder.pop();

        configBuilder.comment("Techniques that work the ground: the wide pick swing, and the ore sense"
                + " that reads the rock for a moment").push("mining");

        CONFIG_WIDE_DIG_ENABLED = configBuilder.comment("Can players hold the wide dig stance and break a"
                        + " 3x3 plane of blocks with every swing?")
                .define("wideDigEnabled", true);

        CONFIG_ORE_SENSE_ENABLED = configBuilder.comment("Can players cast the ore sense pulse? On a public"
                        + " server this is effectively a short-lived x-ray, so it can be turned off here.")
                .define("oreSenseEnabled", true);

        configBuilder.pop();

        configBuilder.comment("Stances and tricks that are not about the ground: sticking to a wall,"
                + " living in places the body should not, hiding in smoke, and running on chakra"
                + " instead of food").push("techniques");

        CONFIG_ADHESION_ENABLED = configBuilder.comment("Can players hold the chakra adhesion stance and"
                        + " climb along a wall they are pressed against?")
                .define("adhesionEnabled", true);

        CONFIG_ADAPTATION_ENABLED = configBuilder.comment("Can players hold the body adaptation stance,"
                        + " breathing water and shrugging off lava and powder snow?")
                .define("adaptationEnabled", true);

        CONFIG_SMOKE_ENABLED = configBuilder.comment("Can players cast the smoke screen?")
                .define("smokeEnabled", true);

        CONFIG_SMOKE_BLIND_PLAYERS = configBuilder.comment("Does the smoke screen also blind players caught"
                        + " in it? Turn this off to keep it a mob-only escape on a PvP server.")
                .define("smokeBlindPlayers", true);

        CONFIG_SILENCE_ENABLED = configBuilder.comment("Can players hold the silence stance, hiding their"
                        + " footsteps and blows from sculk sensors, shriekers, the warden and mob ears?")
                .define("silenceEnabled", true);

        configBuilder.pop();

        configBuilder.pop();

        configBuilder.comment("How the rest of the world treats a shadow clone").push("clones");

        CONFIG_MOBS_TARGET_CLONES = configBuilder.comment("Do hostile mobs see a shadow clone as a player and go"
                        + " for it on their own, instead of only fighting back after the clone hits them? A clone"
                        + " still never starts a fight for no reason; it only answers a mob that marked it.")
                .define("mobsTargetClones", true);

        CONFIG_CLONES_PICK_UP_LOOT = configBuilder.comment("Do shadow clones pick up loose items lying on the"
                        + " ground (and the drops of mobs they kill) and carry them to the caster's supply chest?"
                        + " Turn this off to keep clones out of farms and off the caster's dropped items; worker"
                        + " shifts still hand their own harvest over.")
                .define("clonesPickUpLoot", true);

        CONFIG_NOTE_REPEAT_XP_ENABLED = configBuilder.comment(
                        "Do torn notes pay experience once every page has already been read?",
                        "A familiar page pays 75-125 XP (5-25 for a first reading). Notes only come from",
                        "loot, but turn this off on a server where repeat reading should stay a curiosity.")
                .define("noteRepeatXpEnabled", true);

        configBuilder.pop();

        configBuilder.comment("How the world around the caster changes techniques: weather, biome and"
                + " dimension make a breath reach further or hit softer").push("world");

        CONFIG_ENVIRONMENT_ENABLED = configBuilder.comment("Do weather, biome and dimension affect the"
                        + " elemental breaths (and how fast nature energy gathers)?")
                .define("environmentEnabled", true);

        CONFIG_SCROLL_LOOT_ENABLED = configBuilder.comment("Do the mod's scrolls and kit turn up in vanilla"
                        + " chests? Turn this off to keep chests exactly vanilla and hand scrolls out another way.")
                .define("scrollLootEnabled", true);

        CONFIG_SLEEP_RESTORES_CHAKRA = configBuilder.comment("Does sleeping through the night refill chakra and"
                        + " nature energy? Only a natural morning wake-up counts, never being woken by damage.")
                .define("sleepRestoresChakra", true);

        CONFIG_CHAKRA_FLOW_ENABLED = configBuilder.comment("Does filling the chakra bar by hand grant the short"
                        + " chakra flow effect (a faster passive trickle for a while)?")
                .define("chakraFlowEnabled", true);

        CONFIG_CHAKRA_EXHAUSTION_ENABLED = configBuilder.comment("Does an almost empty chakra pool slow the"
                        + " caster down? It is a soft penalty that removes itself as soon as the pool recovers.")
                .define("chakraExhaustionEnabled", true);

        CONFIG_JUTSU_LOUDNESS_ENABLED = configBuilder.comment("Do technique casts make noise the world can hear"
                        + " (sculk sensors, shriekers, the warden, mob ears)? Silent techniques stay silent.")
                .define("jutsuLoudnessEnabled", true);

        CONFIG_MEDITATION_AMBIENCE_ENABLED = configBuilder.comment("Do meditating clones hum and give off a soft"
                        + " glow while they are feeding their caster? Purely cosmetic.")
                .define("meditationAmbienceEnabled", true);

        CONFIG_LIGHTNING_CHARGES_BATTERIES = configBuilder.comment("Does lightning striking a lightning rod"
                        + " refill the chakra batteries lying or carried nearby? The only free way to charge one.")
                .define("lightningChargesBatteries", true);

        CONFIG_MARKER_RESPAWN_ENABLED = configBuilder.comment("Does a standing chakra marker log act as a respawn"
                        + " point when the ninja has no bed or respawn anchor? Beds and anchors always win.")
                .define("markerRespawnEnabled", true);

        CONFIG_SENTRY_SEAL_RADIUS = configBuilder.comment("How far a sentry seal watches for hostile mobs,"
                        + " in blocks. Also the radius kept clear of spawns when suppression is on.")
                .defineInRange("sentrySealRadius", 16, 4, 64);

        CONFIG_SENTRY_SEAL_SUPPRESSES_SPAWNS = configBuilder.comment("Does a sentry seal stop hostile mobs"
                        + " from spawning inside its radius? Off by default; spawner blocks are never affected.")
                .define("sentrySealSuppressesSpawns", false);

        CONFIG_ELEMENTAL_STATES_ENABLED = configBuilder.comment("Do the breaths leave elemental states behind?"
                        + " A soaked creature cannot catch fire and takes less fire damage; cold water chills"
                        + " a creature, slowing it until it warms up.")
                .define("elementalStatesEnabled", true);

        CONFIG_NINJA_RANKS_ENABLED = configBuilder.comment("Do ninja ranks (Genin, Chunin, Jonin, S-rank) exist?"
                        + " Ranks are milestones worked out from learned skill nodes and boss milestones, and"
                        + " are shown as advancements. Turn off to keep the ladder out of the game entirely.")
                .define("ninjaRanksEnabled", true);

        CONFIG_GENJUTSU_ON_PLAYERS = configBuilder.comment("May genjutsu be turned on players as well as mobs?"
                        + " Off by default: illusions on another player are a PvP tool and many servers do"
                        + " not want them, so the technique refuses a player target unless this is on.")
                .define("genjutsuOnPlayers", true);

        CONFIG_HARD_PROGRESSION_ENABLED = configBuilder.comment("Strict progression gating")
                .define("hardProgressionEnabled", true);

        CONFIG_BRANCH_NODE_GATING_ENABLED = configBuilder.comment("Branch node gating: deep unlock nodes require a developed branch")
                .define("branchNodeGatingEnabled", true);

        configBuilder.pop();

        configBuilder.comment("Lingering mode strain, its cooling time, and the rested window after sleep")
                .push("modes");

        CONFIG_MODE_STRAIN_ENABLED = configBuilder.comment(
                        "Does a mode keep residual strain after it is switched off? Held modes add",
                        "strain every tick, resting modes cool it down with exp(-rest/tau), so a quick",
                        "re-entry starts expensive while a long rest returns to a cheap start.")
                .define("modeStrainEnabled", true);

        CONFIG_MODE_STRAIN_TAU_SCALE = configBuilder.comment(
                        "Multiplier on every mode's cooling time (utility 30 s, eyes 60 s, mid",
                        "90-120 s, late 180 s). Lower values make modes cool down faster.")
                .defineInRange("modeStrainTauScale", 1.0d, 0.01d, Double.MAX_VALUE);

        CONFIG_SLEEP_RESETS_STRAIN = configBuilder.comment(
                        "Does a natural morning wake-up clear every mode's strain and grant the",
                        "rested chakra-regeneration window? Being woken by damage or at night never does.")
                .define("sleepResetsStrain", true);

        CONFIG_RESTED_CHAKRA_REGEN_MULTIPLIER = configBuilder.comment(
                        "Chakra regeneration multiplier during the rested window after a natural",
                        "night's sleep. It multiplies with the chakra flow bonus (x4), so having both",
                        "gives twelve times the ordinary trickle.")
                .defineInRange("restedChakraRegenMultiplier", 3.0d, 0.0d, Double.MAX_VALUE);

        CONFIG_RESTED_BUFF_SECONDS = configBuilder.comment(
                        "How long the rested chakra regeneration window lasts after a natural",
                        "wake-up, in seconds (30 seconds = 600 ticks).")
                .defineInRange("restedBuffSeconds", 30, 0, Integer.MAX_VALUE);

        configBuilder.pop();

        configBuilder.comment("Residual strain of the eight gates after sealing them")
                .push("gates");

        CONFIG_GATE_STRAIN_ENABLED = configBuilder.comment(
                        "Do the gates keep residual strain after they are sealed? Held gates add",
                        "strain every tick, sealed gates cool it down with exp(-rest/tau), and a quick",
                        "re-entry starts further up the rising damage curve. Off means every hold begins fresh.")
                .define("gateStrainEnabled", true);

        CONFIG_GATE_STRAIN_TAU_SCALE = configBuilder.comment(
                        "Multiplier on every gate's cooling time (tiers 1-3: 60 s, 4-5: 120 s,",
                        "6-8: 180 s). Lower values make the afterglow fade faster.")
                .defineInRange("gateStrainTauScale", 1.0d, 0.01d, Double.MAX_VALUE);

        configBuilder.pop();

        configBuilder.comment("Variables for weapons").push(CATEGORY_WEAPONS);

        CONFIG_KUNAI_BLOCK_DAMAGE = configBuilder.comment("Explosive Kunai block damage")
                .define("kunaiExplosionBreakBlocks", true);

        CONFIG_KUNAI_EXPLOSION_RADIUS = configBuilder.comment("Explosive Kunai explosion radius")
                .defineInRange("kunaiExplosionRadius",  3d ,  1d, 100d);

        CONFIG_PAPERBOMB_EXPLOSION_RADIUS = configBuilder.comment("Paper Bomb explosion radius")
                .defineInRange("paperBombExplosionRadius",  4.0F ,  1d, 100d);

        CONFIG_PAPERBOMB_BLOCK_DAMAGE = configBuilder.comment("Paper Bomb block damage")
                .define("paperBombExplosionBreakBlocks", true);

        CONFIG_TAILED_BALL_BLOCK_DAMAGE = configBuilder.comment("Tailed Beast Bomb block damage. Off by default: the bomb wounds but breaks nothing. An operator can flip it mid-game with '/naruto debug bomb'.")
                .define("tailedBallExplosionBreakBlocks", false);

        CONFIG_JUTSU_KEYBIND_HOLD_THRESHOLD = configBuilder.comment("Key hold threshold in ticks (20 per second)")
                .defineInRange("jutsuKeyHoldThreshold", 15, 0, Integer.MAX_VALUE);

        CONFIG_JUTSU_CAST_DELAY = configBuilder.comment("Jutsu activation delay (20 per second)")
                .defineInRange("jutsuActivateDelay", 15, 0, Integer.MAX_VALUE);

        configBuilder.pop();

        configBuilder.comment("Kamui and the pocket dimension it opens").push(CATEGORY_KAMUI);

        CONFIG_KAMUI_ENABLED = configBuilder.comment("Can players use Kamui to step into the pocket dimension, and to drag targets in with them?")
                .define("kamuiEnabled", true);

        CONFIG_KAMUI_TRANSFER_BASE_SECONDS = configBuilder.comment("Scales the Kamui banish. The time is base / (1 + maxHealth / 20), lifted for bodies below 20 HP by (20 / maxHealth) ^ 1.2, then multiplied by the caster's mastery (half at none, double at full). A player, a ravager and a dragon keep the plain curve; a chicken stays for minutes and reaches the 600 s cap around 80-85% mastery. At 95% Kamui mastery ordinary and weak bodies stay in the void forever, but never a boss")
                .defineInRange("kamuiTransferBaseSeconds", 60, 1, 600);

        CONFIG_KAMUI_FRIEND_TRAVEL = configBuilder.comment("When a held Kamui cast finds no creature to drag in at 95% Kamui mastery, open the friends list and let the caster step to an online friend instead. The step costs the same chakra as pulling a target through and still requires an open Sharingan.")
                .define("kamuiFriendTravel", true);

        CONFIG_KAMUI_PHASE_MAX_SECONDS = configBuilder.comment("Longest continuous Kamui phasing, in seconds (default 120 = 2400 ticks). After it ends the body needs one second to materialise before it may phase again. Set 0 for no limit, e.g. for builders.")
                .defineInRange("kamuiPhaseMaxSeconds", 120, 0, 3600);

        configBuilder.pop();

        configBuilder.comment("The eye bloodlines: a stance that is paid for by the tick and opens one eye's powers")
                .push(CATEGORY_DOJUTSU);

        CONFIG_RINNEGAN_ENABLED = configBuilder.comment("Can players open the Rinnegan? It costs chakra every tick and grants extra chakra and nature energy while it is open.")
                .define("rinneganEnabled", true);

        CONFIG_CHIBAKU_TENSEI_ENABLED = configBuilder.comment("Can players cast Chibaku Tensei? It pulls the ground and everything standing on it into a ball in the sky, then brings it down. Requires an open Rinnegan. The ball breaks no blocks - see chibakuTenseiRadius for how big it gets.")
                .define("chibakuTenseiEnabled", true);

        CONFIG_CHIBAKU_TENSEI_RADIUS = configBuilder.comment("How big the Chibaku Tensei ball gets at a full charge, in blocks of radius. A tapped ball is a fifth of this. Only the picture, the reach of the pull and the weight of the landing scale with it: the technique never breaks blocks.")
                .defineInRange("chibakuTenseiRadius", 16, 6, 32);

        CONFIG_SHARINGAN_ENABLED = configBuilder.comment("Can players open the Sharingan? It costs chakra every tick and reads whoever the caster looks at; Amaterasu is built on it.")
                .define("sharinganEnabled", true);

        CONFIG_BYAKUGAN_ENABLED = configBuilder.comment("Can players open the Byakugan? It costs chakra every tick and shows every living body in a short bubble through the walls; Rotation is built on it.")
                .define("byakuganEnabled", true);

        CONFIG_BYAKUGAN_SCREEN_FX = configBuilder.comment("Draw the Byakugan's screen dressing: the cold washed-out grade, the vein overlay and the vignette. The chakra silhouettes and tenketsu are part of the view itself and stay either way.")
                .define("byakuganScreenEffects", true);

        CONFIG_DHARMA_EYE_ENABLED = configBuilder.comment("Can players open the Dharma eye? It costs chakra every tick and is the base of the Dharma techniques (portals, sewing, size).")
                .define("dharmaEyeEnabled", true);

        CONFIG_TENSEIGAN_ENABLED = configBuilder.comment("Can players open the Tenseigan? It costs chakra every tick and grants the chakra mode: damage absorption, strength, flight and walking on water and lava.")
                .define("tenseiganEnabled", true);

        CONFIG_SENRIGAN_ENABLED = configBuilder.comment("Can players open the Senrigan? It is the cheapest eye: it gives no power of its own, but it lets the caster watch through any of their own shadow clones.")
                .define("senriganEnabled", true);

        configBuilder.pop();

        configBuilder.comment("Friendships between players: a two-way pact that keeps the mod's techniques and shadow clones off a friend")
                .push(CATEGORY_FRIENDS);

        CONFIG_FRIENDS_ENABLED = configBuilder.comment("Can players add each other as friends? A friendship is two-way: the mod's techniques and shadow clones spare a friend, and a request can be answered from the friends button in the skill menu.")
                .define("friendsEnabled", true);

        configBuilder.pop();

        configBuilder.pop();

        // ===========================================================
        // Client Settings
        // ===========================================================
        configBuilder.comment("Client based settings").push(CLIENT);

        configBuilder.comment("Variables for UI").push(CATEGORY_UI);
        CONFIG_CHAKRA_BAR_DESIGN = configBuilder.comment("Design for the chara bar")
                .defineInRange("chakraBarDesign", 0, 0,  BarDesigns.BarInfo.values().length - 1);

        // Deprecated: the mode timer overlay was removed. The key stays only so existing config
        // files that still contain modeTimerHudEnabled keep parsing; it no longer controls anything.
        CONFIG_MODE_TIMER_HUD_ENABLED = configBuilder.comment(
                        "Deprecated, no longer used - kept for config compatibility.")
                .define("modeTimerHudEnabled", true);

        configBuilder.pop();

        configBuilder.pop();

        MOD_CONFIG = configBuilder.build();
    }

    public static void loadVariables() {
        overrideBasePool = CONFIG_OVERRIDE_BASE_POOL.get();
        maxChakra = CONFIG_MAX_CHAKRA.get().floatValue();
        cloneChakraCapacityCap = CONFIG_CLONE_CHAKRA_CAPACITY_CAP.get().floatValue();
        cloneRecoveryFalloff = CONFIG_CLONE_RECOVERY_FALLOFF.get().floatValue();
        maxStamina = CONFIG_MAX_STAMINA.get().floatValue();
        staminaRegen = CONFIG_STAMINA_REGEN.get().floatValue();
        chakraRegen = CONFIG_CHAKRA_REGEN.get().floatValue();
        maxSubstitutions = CONFIG_MAX_SUBSTITUTIONS.get();
        substitutionRegenRate = 1f / (CONFIG_SUBSTITUTION_REGEN_TIME.get() * 20f);
        kunaiBlockDamage = CONFIG_KUNAI_BLOCK_DAMAGE.get();
        kunaiBlockDamage = CONFIG_KUNAI_BLOCK_DAMAGE.get();
        kunaiExplosionRadius = CONFIG_KUNAI_EXPLOSION_RADIUS.get().floatValue();
        paperbombExplosionRadius = CONFIG_PAPERBOMB_EXPLOSION_RADIUS.get().floatValue();
        paperbombBlockDamage = CONFIG_PAPERBOMB_BLOCK_DAMAGE.get();
        tailedBallBlockDamage = CONFIG_TAILED_BALL_BLOCK_DAMAGE.get();
        jutsuKeybindHoldThreshold = CONFIG_JUTSU_KEYBIND_HOLD_THRESHOLD.get();
        chakraBarDesign = CONFIG_CHAKRA_BAR_DESIGN.get();
        modeTimerHudEnabled = CONFIG_MODE_TIMER_HUD_ENABLED.get();
        jutsuCastDelay = CONFIG_JUTSU_CAST_DELAY
                .get();
        kamuiEnabled = CONFIG_KAMUI_ENABLED.get();
        kamuiTransferBaseSeconds = CONFIG_KAMUI_TRANSFER_BASE_SECONDS.get();
        kamuiFriendTravel = CONFIG_KAMUI_FRIEND_TRAVEL.get();
        kamuiPhaseMaxSeconds = CONFIG_KAMUI_PHASE_MAX_SECONDS.get();
        rinneganEnabled = CONFIG_RINNEGAN_ENABLED.get();
        chibakuTenseiEnabled = CONFIG_CHIBAKU_TENSEI_ENABLED.get();
        chibakuTenseiRadius = CONFIG_CHIBAKU_TENSEI_RADIUS.get();
        sharinganEnabled = CONFIG_SHARINGAN_ENABLED.get();
        byakuganEnabled = CONFIG_BYAKUGAN_ENABLED.get();
        byakuganScreenFx = CONFIG_BYAKUGAN_SCREEN_FX.get();
        dharmaEyeEnabled = CONFIG_DHARMA_EYE_ENABLED.get();
        tenseiganEnabled = CONFIG_TENSEIGAN_ENABLED.get();
        senriganEnabled = CONFIG_SENRIGAN_ENABLED.get();
        friendsEnabled = CONFIG_FRIENDS_ENABLED.get();
        maxSeninMana = CONFIG_MAX_SENIN_MANA.get().floatValue();
        sageModeEnabled = CONFIG_SAGE_MODE_ENABLED.get();
        sageBuffsEnabled = CONFIG_SAGE_BUFFS_ENABLED.get();
        sageKataEnabled = CONFIG_SAGE_KATA_ENABLED.get();
        hengeEnabled = CONFIG_HENGE_ENABLED.get();
        hengeReactionsEnabled = CONFIG_HENGE_REACTIONS_ENABLED.get();
        masteryEnabled = CONFIG_MASTERY_ENABLED.get();
        crossMasteryEnabled = CONFIG_CROSS_MASTERY_ENABLED.get();
        branchMasteryEnabled = CONFIG_BRANCH_MASTERY_ENABLED.get();
        branchMasteryWeight = CONFIG_BRANCH_MASTERY_WEIGHT.get();
        branchMasteryMinTechniques = CONFIG_BRANCH_MASTERY_MIN_TECHNIQUES.get();
        masteryHalfwayCasts = CONFIG_MASTERY_HALFWAY_CASTS.get();
        masteryExponent = CONFIG_MASTERY_EXPONENT.get();
        masteryCostReduction = CONFIG_MASTERY_COST_REDUCTION.get();
        masteryCooldownReduction = CONFIG_MASTERY_COOLDOWN_REDUCTION.get();
        masterySealFree = CONFIG_MASTERY_SEAL_FREE.get();
        meditationRadiusMax = CONFIG_MEDITATION_RADIUS_MAX.get();
        sensingRadiusMax = CONFIG_SENSING_RADIUS_MAX.get();
        sensingNightVisionChakraPerSecond = CONFIG_SENSING_NIGHT_VISION_COST.get();
        wideDigEnabled = CONFIG_WIDE_DIG_ENABLED.get();
        oreSenseEnabled = CONFIG_ORE_SENSE_ENABLED.get();
        adhesionEnabled = CONFIG_ADHESION_ENABLED.get();
        adaptationEnabled = CONFIG_ADAPTATION_ENABLED.get();
        smokeEnabled = CONFIG_SMOKE_ENABLED.get();
        smokeBlindPlayers = CONFIG_SMOKE_BLIND_PLAYERS.get();
        silenceEnabled = CONFIG_SILENCE_ENABLED.get();
        environmentEnabled = CONFIG_ENVIRONMENT_ENABLED.get();
        scrollLootEnabled = CONFIG_SCROLL_LOOT_ENABLED.get();
        sleepRestoresChakra = CONFIG_SLEEP_RESTORES_CHAKRA.get();
        modeStrainEnabled = CONFIG_MODE_STRAIN_ENABLED.get();
        modeStrainTauScale = CONFIG_MODE_STRAIN_TAU_SCALE.get().floatValue();
        gateStrainEnabled = CONFIG_GATE_STRAIN_ENABLED.get();
        gateStrainTauScale = CONFIG_GATE_STRAIN_TAU_SCALE.get().floatValue();
        sleepResetsStrain = CONFIG_SLEEP_RESETS_STRAIN.get();
        restedChakraRegenMultiplier = CONFIG_RESTED_CHAKRA_REGEN_MULTIPLIER.get().floatValue();
        restedBuffSeconds = CONFIG_RESTED_BUFF_SECONDS.get();
        chakraFlowEnabled = CONFIG_CHAKRA_FLOW_ENABLED.get();
        chakraExhaustionEnabled = CONFIG_CHAKRA_EXHAUSTION_ENABLED.get();
        jutsuLoudnessEnabled = CONFIG_JUTSU_LOUDNESS_ENABLED.get();
        meditationAmbienceEnabled = CONFIG_MEDITATION_AMBIENCE_ENABLED.get();
        lightningChargesBatteries = CONFIG_LIGHTNING_CHARGES_BATTERIES.get();
        markerRespawnEnabled = CONFIG_MARKER_RESPAWN_ENABLED.get();
        sentrySealRadius = CONFIG_SENTRY_SEAL_RADIUS.get();
        sentrySealSuppressesSpawns = CONFIG_SENTRY_SEAL_SUPPRESSES_SPAWNS.get();
        elementalStatesEnabled = CONFIG_ELEMENTAL_STATES_ENABLED.get();
        ninjaRanksEnabled = CONFIG_NINJA_RANKS_ENABLED.get();
        genjutsuOnPlayers = CONFIG_GENJUTSU_ON_PLAYERS.get();
        hardProgressionEnabled = CONFIG_HARD_PROGRESSION_ENABLED.get();
        branchNodeGatingEnabled = CONFIG_BRANCH_NODE_GATING_ENABLED.get();
        mobsTargetClones = CONFIG_MOBS_TARGET_CLONES.get();
        clonesPickUpLoot = CONFIG_CLONES_PICK_UP_LOOT.get();
        noteRepeatXpEnabled = CONFIG_NOTE_REPEAT_XP_ENABLED.get();
        //startsAsNinja = CONFIG_STARTS_AS_NINJA.get();
        loaded = true;
        applyBasePool();
    }

    /**
     * Writes this mod's energy-bar numbers over the ones the base mod baked from its own config:
     * the three maximums and the regeneration of chakra and stamina.
     *
     * <p>The base mod owns the pools (chakra, stamina, substitutions live in its capability and its
     * HUD), and its own defaults come from a later, rebalanced build of the mod: 100 chakra and 3
     * substitutions. Everything in this addon - technique costs, the charge technique's per-point
     * mastery, the "bar is full" checks, the 240 chakra the skill tree hands out - is balanced around
     * 25 chakra and one substitution, so on a fresh install with the base's numbers the pools are
     * four times what the techniques expect and nothing costs anything. Copying the baked values is
     * enough: the base re-reads its static fields every tick ({@code NinjaData#getConfigData}), so
     * the whole pipeline - the pool, the clamps, the getters, the synced bar - follows.</p>
     *
     * <p>Regeneration is copied by switching the base's own rates to zero and paying the whole trickle
     * in from this layer instead ({@code NinjaData#creditBonusRegen}). That was not a choice of
     * style: the base regenerates both bars inside its own tick, so a rate in this mod's config could
     * never slow it down - it could only be added on top, and the brakes the addon wants (the winded
     * half rate after the bar runs dry, the armour weight, the sage's weightlessness, chakra flow and
     * the creative multiplier) have no way to touch the base's arithmetic. With the base's rate at
     * zero those rules live in exactly one place and the config values are the real ones.</p>
     *
     * <p>The base reloads those fields on <em>every</em> config event, whatever mod the event belongs
     * to ({@code NarutoConfig#onLoad/onReload} do not check the event's config), so this has to be
     * re-applied late on every one of them as well - {@code events/BaseEnergyPoolEvents} does exactly
     * that at {@code EventPriority.LOWEST}. Doing it here too covers the case where this mod's own
     * config is what just loaded.</p>
     *
     * <p>Nothing is written to {@code config/naruto-mod.toml}: that file belongs to the base mod and
     * a pack may still want its other settings. The override is only a runtime copy of a few numbers,
     * and it can be switched off in this mod's own config.</p>
     */
    public static void applyBasePool() {
        if (!loaded || !overrideBasePool) {
            return;
        }
        com.sekwah.narutomod.config.NarutoConfig.maxChakra = maxChakra;
        com.sekwah.narutomod.config.NarutoConfig.maxStamina = maxStamina;
        com.sekwah.narutomod.config.NarutoConfig.maxSubstitutions = maxSubstitutions;
        // Regeneration moves with the bars: the base's own trickle is switched off, see the javadoc.
        com.sekwah.narutomod.config.NarutoConfig.staminaRegen = 0.0f;
        com.sekwah.narutomod.config.NarutoConfig.chakraRegen = 0.0f;
        // Substitutions keep their base-side trickle - the base clamps the count against the maximum
        // this mod set, and it has no setter for the count itself - but the interval is this mod's
        // (same units: one charge per configured seconds).
        com.sekwah.narutomod.config.NarutoConfig.substitutionRegenRate = substitutionRegenRate;
        if (!poolCopyLogged) {
            poolCopyLogged = true;
            org.slf4j.LoggerFactory.getLogger("narutoaddon").info(
                    "Energy bars taken from narutoaddon-common.toml: chakra {} (+{}/s), stamina {} "
                            + "(+{}/s), substitutions {} (the base mod's own numbers in "
                            + "config/naruto-mod.toml are ignored while overrideBasePool is on)",
                    maxChakra, chakraRegen, maxStamina, staminaRegen, maxSubstitutions);
        }
    }

    @SubscribeEvent
    public static void onLoad(final ModConfigEvent.Loading configEvent) {
        loadVariables();
    }

    /**
     * Flips the bomb's block damage mid-game, for the '/naruto debug bomb' command. Writes the
     * spec value as well as the baked one, so a later config save keeps the choice.
     */
    public static void setTailedBallBlockDamage(boolean breaksBlocks) {
        CONFIG_TAILED_BALL_BLOCK_DAMAGE.set(breaksBlocks);
        tailedBallBlockDamage = breaksBlocks;
    }

    @SubscribeEvent
    public static void onReload(final ModConfigEvent.Reloading configEvent) {
        loadVariables();
    }
}
