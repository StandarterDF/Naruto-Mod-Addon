package com.sekwah.narutoaddon.entity.ai;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * Pure logic for clone temperaments and adaptive combat plans.
 *
 * <p>This class deliberately has no Minecraft imports so the exact same rules can be compiled and
 * run by the offline seed simulator ({@code tools/CloneStyleSim.java}). The game adapter fills a
 * {@link StyleContext} from the caster, the copy, the terrain and the squad, calls
 * {@link #plan(StyleContext, Temperament, Plan, long)}, and then applies the returned plan.</p>
 */
public final class CloneStyleGenerator {

    public enum Tempo {
        BRAWLER, VANGUARD, SKIRMISHER, HUNTER, SUPPORT, BERSERKER
    }

    public static final String T_CHAKRA_THREAD = "chakra_thread";
    public static final String T_BONE_TOOLS = "bone_tools";
    public static final String T_CAMELLIA = "camellia_dance";
    public static final String T_RASENGAN = "rasengan";
    public static final String T_FLAME_FIST = "flame_fist";
    public static final String T_WATER_HAND = "water_hand";
    public static final String T_ELEMENTAL_EDGE = "elemental_edge";
    public static final String T_BLEEDING_BLADE = "bleeding_blade";
    public static final String T_WATER_BULLET = "water_bullet";
    public static final String T_SHADOW_GRAB = "shadow_grab";

    public static final String W_KEEP = "keep_weapon";
    public static final String W_UNARMED = "unarmed";
    public static final String W_BONE_TOOL = "bone_tool";
    public static final String W_CAMELLIA = "camellia_blade";
    public static final String W_RANGED = "ranged";

    private CloneStyleGenerator() {
    }

    /** Everything the planner needs to know, already reduced to plain values. */
    public static final class StyleContext {
        public int seed;
        public boolean unlockedThread;
        public boolean unlockedBoneTools;
        public boolean unlockedCamellia;
        public boolean unlockedRasengan;
        public boolean unlockedFlameFist;
        public boolean unlockedWaterHand;
        public boolean unlockedElementalEdge;
        public boolean unlockedBleedingBlade;
        public boolean unlockedWaterBullet;
        public boolean unlockedShadowGrab;
        public boolean rasengan75;
        public boolean natureSet;
        public boolean sharingan;
        public boolean byakugan;
        public boolean rinnegan;
        public boolean sage;
        public boolean kamuiPhase;
        public boolean lightning;
        public int gateCount;
        public boolean hasSword;
        public boolean hasShield;
        public boolean hasRangedWeapon;
        public boolean holdingBoneTool;
        public boolean holdingCamellia;
        public float currentMelee;
        public float boneMelee;
        public float camelliaMelee;
        public boolean inWater;
        public boolean nearFire;
        public boolean nearWarden;
        public boolean narrowSpace;
        public boolean crowd;
        public boolean ownerLowHp;
        public boolean hasTarget;
        public boolean hasWeakTarget;
        public boolean hasTargetAtRange;
        public boolean hasNonBossTarget;
        public boolean hasStamina = true;
        public int squadSize = 1;
        public int helpersAlive;
        public boolean hasOtherFighters = true;
        public boolean chibi;
        public boolean hunter;
        public boolean threadReady;
        public boolean waterBulletReady;
        public boolean rasenganReady;
        public boolean shadowGrabReady;

        public StyleContext copy() {
            StyleContext c = new StyleContext();
            c.seed = seed;
            c.unlockedThread = unlockedThread;
            c.unlockedBoneTools = unlockedBoneTools;
            c.unlockedCamellia = unlockedCamellia;
            c.unlockedRasengan = unlockedRasengan;
            c.unlockedFlameFist = unlockedFlameFist;
            c.unlockedWaterHand = unlockedWaterHand;
            c.unlockedElementalEdge = unlockedElementalEdge;
            c.unlockedBleedingBlade = unlockedBleedingBlade;
            c.unlockedWaterBullet = unlockedWaterBullet;
            c.unlockedShadowGrab = unlockedShadowGrab;
            c.rasengan75 = rasengan75;
            c.natureSet = natureSet;
            c.sharingan = sharingan;
            c.byakugan = byakugan;
            c.rinnegan = rinnegan;
            c.sage = sage;
            c.kamuiPhase = kamuiPhase;
            c.lightning = lightning;
            c.gateCount = gateCount;
            c.hasSword = hasSword;
            c.hasShield = hasShield;
            c.hasRangedWeapon = hasRangedWeapon;
            c.holdingBoneTool = holdingBoneTool;
            c.holdingCamellia = holdingCamellia;
            c.currentMelee = currentMelee;
            c.boneMelee = boneMelee;
            c.camelliaMelee = camelliaMelee;
            c.inWater = inWater;
            c.nearFire = nearFire;
            c.nearWarden = nearWarden;
            c.narrowSpace = narrowSpace;
            c.crowd = crowd;
            c.ownerLowHp = ownerLowHp;
            c.hasTarget = hasTarget;
            c.hasWeakTarget = hasWeakTarget;
            c.hasTargetAtRange = hasTargetAtRange;
            c.hasNonBossTarget = hasNonBossTarget;
            c.hasStamina = hasStamina;
            c.squadSize = squadSize;
            c.helpersAlive = helpersAlive;
            c.hasOtherFighters = hasOtherFighters;
            c.chibi = chibi;
            c.hunter = hunter;
            c.threadReady = threadReady;
            c.waterBulletReady = waterBulletReady;
            c.rasenganReady = rasenganReady;
            c.shadowGrabReady = shadowGrabReady;
            return c;
        }
    }

    /** Persistent personality: weights and flavour, never a hard restriction. */
    public static final class Temperament {
        public int seed;
        public final List<String> affinities = new ArrayList<>();
        public float risk;
        public float patience;
        public float rangeBias;
        public String signature = "CLOUD";

        public Temperament copy() {
            Temperament t = new Temperament();
            t.seed = seed;
            t.affinities.addAll(affinities);
            t.risk = risk;
            t.patience = patience;
            t.rangeBias = rangeBias;
            t.signature = signature;
            return t;
        }
    }

    /** Transient tactical plan, recomputed on the fly. */
    public static final class Plan {
        public Tempo tempo = Tempo.BRAWLER;
        public String weapon = W_UNARMED;
        public final Set<String> stances = new LinkedHashSet<>();
        public String action = "";
        public String reason = "";

        public Plan copy() {
            Plan p = new Plan();
            p.tempo = tempo;
            p.weapon = weapon;
            p.stances.addAll(stances);
            p.action = action;
            p.reason = reason;
            return p;
        }

        public boolean samePlan(Plan other) {
            return other != null && tempo == other.tempo && weapon.equals(other.weapon)
                    && stances.equals(other.stances) && action.equals(other.action);
        }

        public String signatureString() {
            return "tempo=" + tempo.name().toLowerCase(Locale.ROOT)
                    + " weapon=" + weapon
                    + " stances=" + String.join(",", stances)
                    + " action=" + (action.isEmpty() ? "-" : action);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Temperament
    // ---------------------------------------------------------------------------------------------

    public static Temperament generateTemperament(StyleContext ctx, long seed) {
        Random random = new Random(seed ^ (0x9E3779B97F4A7C15L * (ctx.seed + 17)));
        Temperament t = new Temperament();
        t.seed = ctx.seed;

        List<String> pool = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        addAffinity(pool, weights, "blade", (ctx.hasSword ? 3.0 : 0.0)
                + (ctx.unlockedElementalEdge || ctx.unlockedBleedingBlade ? 2.5 : 0.0));
        addAffinity(pool, weights, "fist", 1.5
                + (ctx.unlockedFlameFist || ctx.unlockedWaterHand ? 2.5 : 0.0));
        addAffinity(pool, weights, "fire", ctx.unlockedFlameFist ? 3.0 : 0.0);
        addAffinity(pool, weights, "water", (ctx.unlockedWaterHand || ctx.unlockedWaterBullet) ? 3.0 : 0.0);
        addAffinity(pool, weights, "bone", (ctx.unlockedBoneTools || ctx.unlockedCamellia) ? 3.0 : 0.0);
        addAffinity(pool, weights, "control", (ctx.unlockedThread || ctx.unlockedShadowGrab) ? 3.0 : 0.0);
        addAffinity(pool, weights, "rasengan", (ctx.unlockedRasengan && ctx.rasengan75) ? 2.5 : 0.0);
        addAffinity(pool, weights, "eye", (ctx.sharingan || ctx.byakugan || ctx.rinnegan) ? 2.0 : 0.0);
        addAffinity(pool, weights, "mobility", 1.5);

        int picks = Math.min(2, pool.size());
        for (int i = 0; i < picks; i++) {
            int index = weightedIndex(weights, random);
            t.affinities.add(pool.remove(index));
            weights.remove(index);
        }
        t.risk = random.nextFloat();
        t.patience = random.nextFloat();
        t.rangeBias = random.nextFloat();
        t.signature = signatureFor(t.affinities, random);
        return t;
    }

    private static void addAffinity(List<String> pool, List<Double> weights, String id, double weight) {
        if (weight > 0.0) {
            pool.add(id);
            weights.add(weight);
        }
    }

    private static int weightedIndex(List<Double> weights, Random random) {
        double total = 0.0;
        for (double w : weights) {
            total += w;
        }
        double roll = random.nextDouble() * total;
        double acc = 0.0;
        for (int i = 0; i < weights.size(); i++) {
            acc += weights.get(i);
            if (roll <= acc) {
                return i;
            }
        }
        return weights.size() - 1;
    }

    private static String signatureFor(List<String> affinities, Random random) {
        if (affinities.contains("blade")) {
            return "ENCHANT";
        }
        if (affinities.contains("bone")) {
            return "ASH";
        }
        if (affinities.contains("fire")) {
            return "FLAME";
        }
        if (affinities.contains("water")) {
            return "DRIPPING_WATER";
        }
        if (affinities.contains("control")) {
            return "SOUL";
        }
        if (affinities.contains("rasengan")) {
            return "ENCHANT";
        }
        if (affinities.contains("eye")) {
            return "WITCH";
        }
        if (affinities.contains("fist") || affinities.contains("mobility")) {
            return random.nextBoolean() ? "CRIT" : "CLOUD";
        }
        return "CLOUD";
    }

    // ---------------------------------------------------------------------------------------------
    // Support spawn roll
    // ---------------------------------------------------------------------------------------------

    public static int maxHelpers(int squadSize) {
        if (squadSize >= 8) {
            return 2;
        }
        if (squadSize >= 2) {
            return 1;
        }
        return 0;
    }

    public static double supportChance(StyleContext ctx) {
        if (ctx.squadSize < 2 || !ctx.hasOtherFighters
                || !(ctx.unlockedShadowGrab || ctx.unlockedThread)
                || ctx.helpersAlive >= maxHelpers(ctx.squadSize)) {
            return 0.0;
        }
        double p = switch (Math.min(7, ctx.squadSize)) {
            case 2 -> 0.08;
            case 3 -> 0.16;
            case 4 -> 0.26;
            case 5 -> 0.36;
            case 6 -> 0.46;
            default -> 0.55;
        };
        if (ctx.unlockedShadowGrab) {
            p = Math.min(0.60, p + 0.10);
        }
        return p;
    }

    public static boolean shouldSpawnSupport(StyleContext ctx, long seed) {
        double p = supportChance(ctx);
        if (p <= 0.0) {
            return false;
        }
        return new Random(seed ^ 0xA5A5A5A5A5A5A5A5L).nextDouble() < p;
    }

    // ---------------------------------------------------------------------------------------------
    // Plan
    // ---------------------------------------------------------------------------------------------

    public static Plan plan(StyleContext ctx, Temperament temperament, Plan previous, long now) {
        return plan(ctx, temperament, previous, now, false);
    }

    public static Plan plan(StyleContext ctx, Temperament temperament, Plan previous, long now,
                            boolean forceSupport) {
        Temperament t = temperament == null ? generateTemperament(ctx, ctx.seed) : temperament;
        Plan result = new Plan();
        result.tempo = chooseTempo(ctx, t, previous, forceSupport);
        result.weapon = chooseWeapon(ctx, t, result.tempo, previous);
        chooseStances(ctx, t, result, previous);
        result.action = chooseAction(ctx, t, result, previous);
        result.reason = reasonFor(previous, result);
        return result;
    }

    private static double affinityWeight(Temperament t, String affinity) {
        return t.affinities.contains(affinity) ? 1.0 : 0.0;
    }

    private static Tempo chooseTempo(StyleContext ctx, Temperament t, Plan previous, boolean forceSupport) {
        boolean supportAllowed = (ctx.unlockedThread || ctx.unlockedShadowGrab)
                && ctx.squadSize >= 2 && ctx.hasOtherFighters
                && ctx.helpersAlive < maxHelpers(ctx.squadSize);
        if (forceSupport && supportAllowed) {
            return Tempo.SUPPORT;
        }
        List<Tempo> tempos = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        double berserk = (ctx.gateCount > 0 || ctx.lightning) ? 170.0 : 0.0;
        addTempo(tempos, scores, Tempo.BRAWLER, 30.0 + affinityWeight(t, "fist") * 12.0
                + (1.0 - t.risk) * 6.0);
        addTempo(tempos, scores, Tempo.VANGUARD, 18.0 + t.risk * 16.0
                + (ctx.hasShield ? 15.0 : 0.0) + affinityWeight(t, "fist") * 5.0
                + (ctx.crowd ? 10.0 : 0.0) - (ctx.chibi ? 10.0 : 0.0));
        addTempo(tempos, scores, Tempo.SKIRMISHER, 20.0 + t.rangeBias * 14.0
                + (ctx.hasRangedWeapon ? 18.0 : 0.0)
                + (affinityWeight(t, "water") + affinityWeight(t, "control")) * 8.0
                + (ctx.chibi ? 30.0 : 0.0));
        addTempo(tempos, scores, Tempo.HUNTER, ctx.hunter ? 200.0 : (ctx.hasRangedWeapon ? 6.0 * t.rangeBias : 0.0));
        if (supportAllowed) {
            double support = 95.0 + affinityWeight(t, "control") * 15.0
                    + (ctx.squadSize >= 4 ? 15.0 : 0.0);
            if (previous != null && previous.tempo == Tempo.SUPPORT) {
                support += 30.0;
            }
            addTempo(tempos, scores, Tempo.SUPPORT, support);
        }
        if (berserk > 0.0) {
            addTempo(tempos, scores, Tempo.BERSERKER, berserk + t.risk * 10.0
                    + affinityWeight(t, "fist") * 5.0);
        }
        // Hysteresis: keep the current tempo unless a new one beats it by at least 15%.
        if (previous != null) {
            for (int i = 0; i < tempos.size(); i++) {
                if (tempos.get(i) == previous.tempo) {
                    double boosted = scores.get(i) * 1.15;
                    scores.set(i, boosted);
                    break;
                }
            }
        }
        int best = 0;
        for (int i = 1; i < scores.size(); i++) {
            if (scores.get(i) > scores.get(best)) {
                best = i;
            }
        }
        return tempos.get(best);
    }

    private static void addTempo(List<Tempo> tempos, List<Double> scores, Tempo tempo, double score) {
        if (score > 0.0) {
            tempos.add(tempo);
            scores.add(score);
        }
    }

    private static String chooseWeapon(StyleContext ctx, Temperament t, Tempo tempo, Plan previous) {
        if (tempo == Tempo.SUPPORT) {
            return W_UNARMED;
        }
        if (ctx.holdingCamellia && ctx.gateCount == 0 && ctx.unlockedCamellia) {
            return W_CAMELLIA;
        }
        if (ctx.holdingBoneTool && ctx.gateCount == 0 && ctx.unlockedBoneTools) {
            return W_BONE_TOOL;
        }
        boolean boneAllowed = ctx.gateCount == 0;
        if (boneAllowed && ctx.unlockedCamellia && ctx.camelliaMelee > ctx.currentMelee * 1.02) {
            return W_CAMELLIA;
        }
        if (boneAllowed && ctx.unlockedBoneTools && ctx.boneMelee > ctx.currentMelee * 1.02
                && !(ctx.unlockedCamellia && ctx.camelliaMelee > ctx.boneMelee)) {
            return W_BONE_TOOL;
        }
        if (ctx.hasSword || ctx.hasShield || ctx.currentMelee > 4.0f) {
            return W_KEEP;
        }
        if (ctx.hasRangedWeapon) {
            return W_RANGED;
        }
        if (previous != null && previous.weapon.equals(W_KEEP) && ctx.hasSword) {
            return W_KEEP;
        }
        return W_UNARMED;
    }

    private static boolean swordAvailable(StyleContext ctx, String weapon) {
        return ctx.hasSword || W_CAMELLIA.equals(weapon) || ctx.holdingCamellia;
    }

    private static void chooseStances(StyleContext ctx, Temperament t, Plan result, Plan previous) {
        if (result.tempo == Tempo.SUPPORT) {
            return;
        }
        List<String> ids = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        boolean sword = swordAvailable(ctx, result.weapon);
        if (sword && ctx.unlockedBleedingBlade && ctx.hasStamina) {
            addStance(ids, scores, T_BLEEDING_BLADE, 40.0 + t.risk * 10.0
                    + affinityWeight(t, "blade") * 15.0);
        }
        if (sword && ctx.unlockedElementalEdge && ctx.natureSet) {
            addStance(ids, scores, T_ELEMENTAL_EDGE, 40.0
                    + affinityWeight(t, "blade") * 12.0
                    + (affinityWeight(t, "fire") + affinityWeight(t, "water")) * 6.0);
        }
        // Hand stances: only when the copy is not wielding a blade stance pair? Both can coexist,
        // but flame and water are mutually exclusive.
        double flame = 0.0;
        if (ctx.unlockedFlameFist && !ctx.inWater) {
            flame = 32.0 + affinityWeight(t, "fire") * 22.0 + t.risk * 5.0
                    - (ctx.nearFire ? 15.0 : 0.0);
        }
        double water = 0.0;
        if (ctx.unlockedWaterHand) {
            water = 25.0 + affinityWeight(t, "water") * 22.0
                    + (ctx.inWater ? 20.0 : 0.0) + (ctx.nearFire ? 18.0 : 0.0);
        }
        if (flame > 0.0 || water > 0.0) {
            if (flame >= water) {
                addStance(ids, scores, T_FLAME_FIST, flame);
            } else {
                addStance(ids, scores, T_WATER_HAND, water);
            }
        }
        // Previous stances get a small hysteresis bonus when still valid.
        if (previous != null) {
            for (int i = 0; i < ids.size(); i++) {
                if (previous.stances.contains(ids.get(i))) {
                    scores.set(i, scores.get(i) * 1.15);
                }
            }
        }
        while (result.stances.size() < 2 && !ids.isEmpty()) {
            int best = 0;
            for (int i = 1; i < scores.size(); i++) {
                if (scores.get(i) > scores.get(best)) {
                    best = i;
                }
            }
            result.stances.add(ids.remove(best));
            scores.remove(best);
        }
    }

    private static void addStance(List<String> ids, List<Double> scores, String id, double score) {
        if (score > 0.0) {
            ids.add(id);
            scores.add(score);
        }
    }

    private static String chooseAction(StyleContext ctx, Temperament t, Plan plan, Plan previous) {
        if (plan.tempo == Tempo.SUPPORT) {
            // A helper prioritises control over anything else, but still follows cooldowns.
            if (ctx.unlockedShadowGrab && ctx.shadowGrabReady && ctx.hasNonBossTarget) {
                return T_SHADOW_GRAB;
            }
            if (ctx.unlockedThread && ctx.threadReady && ctx.hasWeakTarget) {
                return T_CHAKRA_THREAD;
            }
            return "";
        }
        List<String> ids = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        if (ctx.unlockedShadowGrab && ctx.shadowGrabReady && ctx.hasNonBossTarget) {
            addAction(ids, scores, T_SHADOW_GRAB, 25.0 + affinityWeight(t, "control") * 20.0
                    + (ctx.squadSize >= 3 ? 10.0 : 0.0));
        }
        if (ctx.unlockedThread && ctx.threadReady && ctx.hasWeakTarget) {
            addAction(ids, scores, T_CHAKRA_THREAD, 20.0 + affinityWeight(t, "control") * 22.0
                    + (plan.tempo == Tempo.SKIRMISHER ? 10.0 : 0.0));
        }
        if (ctx.unlockedWaterBullet && ctx.waterBulletReady && ctx.hasTargetAtRange) {
            addAction(ids, scores, T_WATER_BULLET, 20.0 + affinityWeight(t, "water") * 24.0
                    + (plan.tempo == Tempo.SKIRMISHER ? 10.0 : 0.0) - (ctx.inWater ? 6.0 : 0.0));
        }
        if (ctx.unlockedRasengan && ctx.rasengan75 && ctx.rasenganReady && ctx.hasTarget) {
            addAction(ids, scores, T_RASENGAN, 30.0 + affinityWeight(t, "rasengan") * 35.0
                    + t.risk * 10.0);
        }
        if (ids.isEmpty()) {
            return "";
        }
        int best = 0;
        if (previous != null) {
            for (int i = 0; i < ids.size(); i++) {
                if (ids.get(i).equals(previous.action)) {
                    scores.set(i, scores.get(i) * 1.05);
                }
            }
        }
        for (int i = 1; i < scores.size(); i++) {
            if (scores.get(i) > scores.get(best)) {
                best = i;
            }
        }
        return ids.get(best);
    }

    private static void addAction(List<String> ids, List<Double> scores, String id, double score) {
        if (score > 0.0) {
            ids.add(id);
            scores.add(score);
        }
    }

    private static String reasonFor(Plan previous, Plan next) {
        if (previous == null) {
            return "initial";
        }
        if (previous.tempo != next.tempo) {
            return "tempo_" + previous.tempo.name().toLowerCase(Locale.ROOT)
                    + "_to_" + next.tempo.name().toLowerCase(Locale.ROOT);
        }
        if (!previous.weapon.equals(next.weapon)) {
            return "weapon_" + next.weapon;
        }
        if (!previous.stances.equals(next.stances)) {
            return "stances_changed";
        }
        if (!previous.action.equals(next.action)) {
            return "action_" + (next.action.isEmpty() ? "none" : next.action);
        }
        return "";
    }
}
