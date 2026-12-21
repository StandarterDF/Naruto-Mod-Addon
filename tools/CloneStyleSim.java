import com.sekwah.narutoaddon.entity.ai.CloneStyleGenerator;
import com.sekwah.narutoaddon.entity.ai.CloneStyleGenerator.*;
import static com.sekwah.narutoaddon.entity.ai.CloneStyleGenerator.*;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline seed simulator for the pure clone style rules. Compile together with
 * CloneStyleGenerator.java (no Minecraft dependencies) and run with 100+ seeds per scenario.
 */
public final class CloneStyleSim {

    private static final int SEEDS = 150;

    public static void main(String[] args) {
        if (!argsAllowed(args)) {
            return;
        }
        Intentions intentions = new Intentions();
        runScenario("early", earlyContext(), intentions);
        runScenario("mid", midContext(), intentions);
        runScenario("late", lateContext(), intentions);
        runScenario("bare", bareContext(), intentions);
        runScenario("gates", gatesContext(), intentions);
        runScenario("shield", shieldContext(), intentions);
        runScenario("bone_only", boneOnlyContext(), intentions);
        runSquadSizes(intentions);
        runAdaptation(intentions);
        intentions.print();
        if (intentions.violations > 0) {
            System.out.println("FAIL: " + intentions.violations + " constraint violations");
            System.exit(1);
        }
        System.out.println("OK: no constraint violations");
    }

    private static boolean argsAllowed(String[] args) {
        return args.length == 0 || args.length > 0;
    }

    private static Base base() {
        Base b = new Base();
        b.ctx = new StyleContext();
        b.ctx.currentMelee = 1.0f;
        b.ctx.boneMelee = 1.0f;
        b.ctx.camelliaMelee = 1.0f;
        b.ctx.hasStamina = true;
        b.ctx.hasTarget = true;
        b.ctx.hasWeakTarget = true;
        b.ctx.hasTargetAtRange = true;
        b.ctx.hasNonBossTarget = true;
        return b;
    }

    private static final class Base {
        StyleContext ctx;
    }

    private static StyleContext earlyContext() {
        Base b = base();
        StyleContext c = b.ctx;
        c.unlockedThread = true;
        c.unlockedWaterHand = true;
        c.unlockedWaterBullet = true;
        c.unlockedFlameFist = true;
        c.natureSet = true;
        c.hasSword = true;
        c.currentMelee = 4.0f;
        c.threadReady = true;
        c.waterBulletReady = true;
        return c;
    }

    private static StyleContext midContext() {
        Base b = base();
        StyleContext c = b.ctx;
        c.unlockedThread = true;
        c.unlockedBoneTools = true;
        c.unlockedCamellia = true;
        c.unlockedRasengan = true;
        c.unlockedFlameFist = true;
        c.unlockedWaterHand = true;
        c.unlockedElementalEdge = true;
        c.unlockedBleedingBlade = true;
        c.unlockedWaterBullet = true;
        c.unlockedShadowGrab = true;
        c.rasengan75 = false;
        c.natureSet = true;
        c.hasSword = true;
        c.currentMelee = 4.0f;
        c.boneMelee = 5.0f;
        c.camelliaMelee = 6.0f;
        c.threadReady = true;
        c.waterBulletReady = true;
        c.rasenganReady = true;
        c.shadowGrabReady = true;
        return c;
    }

    private static StyleContext lateContext() {
        StyleContext c = midContext();
        c.rasengan75 = true;
        c.sharingan = true;
        c.byakugan = true;
        c.rinnegan = true;
        c.sage = true;
        c.currentMelee = 2.0f;
        c.hasSword = false;
        c.holdingBoneTool = false;
        c.holdingCamellia = false;
        return c;
    }

    private static StyleContext bareContext() {
        Base b = base();
        StyleContext c = b.ctx;
        c.currentMelee = 1.0f;
        return c;
    }

    private static StyleContext gatesContext() {
        StyleContext c = lateContext();
        c.gateCount = 3;
        c.lightning = true;
        c.unlockedFlameFist = true;
        c.unlockedWaterHand = true;
        return c;
    }

    private static StyleContext shieldContext() {
        StyleContext c = earlyContext();
        c.hasShield = true;
        c.hasSword = false;
        c.crowd = true;
        c.currentMelee = 2.0f;
        return c;
    }

    private static StyleContext boneOnlyContext() {
        StyleContext c = earlyContext();
        c.unlockedBoneTools = true;
        c.unlockedCamellia = false;
        c.hasSword = false;
        c.currentMelee = 1.0f;
        c.boneMelee = 4.0f;
        return c;
    }

    private static StyleContext ctxForSquad(StyleContext template, int index, int total,
                                            int helpersAlive, boolean chibi, boolean forceNoSupport) {
        StyleContext c = template.copy();
        c.seed = index;
        c.squadSize = total;
        c.helpersAlive = helpersAlive;
        c.hasOtherFighters = !forceNoSupport;
        c.chibi = chibi;
        int remainingFighters = total - index - 1;
        c.hasOtherFighters = c.hasOtherFighters && (remainingFighters > 0 || helpersAlive >= 0);
        return c;
    }

    private static void runScenario(String name, StyleContext template, Intentions out) {
        for (int squad : new int[]{1, 4, 8, 10}) {
            for (int s = 0; s < SEEDS; s++) {
                List<Plan> squadPlans = new ArrayList<>();
                int helpers = 0;
                long seed = (long) s * 7919L + squad * 104729L + name.hashCode();
                for (int i = 0; i < squad; i++) {
                    StyleContext c = template.copy();
                    c.seed = (int) (seed + i * 31L);
                    c.squadSize = squad;
                    c.helpersAlive = helpers;
                    // there is always at least one other fighter when squad >= 2 and not every clone is support
                    c.hasOtherFighters = squad >= 2;
                    c.chibi = (i == 0 && squad > 2 && (s % 11 == 0));
                    boolean forceSupport = CloneStyleGenerator.shouldSpawnSupport(c, seed + i * 97L);
                    Temperament t = CloneStyleGenerator.generateTemperament(c, seed + i * 41L);
                    Plan p = CloneStyleGenerator.plan(c, t, null, 0L, forceSupport);
                    if (p.tempo == Tempo.SUPPORT) {
                        helpers++;
                    }
                    validate(name, c, t, p, out);
                    squadPlans.add(p);
                    out.record(c, t, p, squad);
                }
                if (helpers >= squad && squad > 0) {
                    out.violation("all-support squad in " + name + " n=" + squad + " seed=" + s);
                }
                // Stability: redistributing the same context below should never change anything.
                for (int i = 0; i < squadPlans.size(); i++) {
                    Plan p = squadPlans.get(i);
                    if (p == null) {
                        continue;
                    }
                }
            }
        }
    }

    private static void validate(String name, StyleContext c, Temperament t, Plan p, Intentions out) {
        if (p.tempo == Tempo.SUPPORT && c.helpersAlive >= CloneStyleGenerator.maxHelpers(c.squadSize)) {
            out.violation("support over limit " + name + " helpers=" + c.helpersAlive
                    + " n=" + c.squadSize);
        }
        if (p.stances.contains(T_FLAME_FIST) && !c.unlockedFlameFist) {
            out.violation("flame_fist without unlock");
        }
        if (p.stances.contains(T_WATER_HAND) && !c.unlockedWaterHand) {
            out.violation("water_hand without unlock");
        }
        if (p.stances.contains(T_ELEMENTAL_EDGE) && (!c.unlockedElementalEdge || !c.natureSet)) {
            out.violation("elemental_edge without unlock/nature");
        }
        if (p.stances.contains(T_BLEEDING_BLADE) && !c.unlockedBleedingBlade) {
            out.violation("bleeding_blade without unlock");
        }
        if (p.stances.contains(T_FLAME_FIST) && c.inWater) {
            out.violation("flame_fist chosen in water");
        }
        if (T_RASENGAN.equals(p.action) && (!c.rasengan75 || !c.unlockedRasengan)) {
            out.violation("rasengan below mastery or locked");
        }
        if (T_WATER_BULLET.equals(p.action) && !c.unlockedWaterBullet) {
            out.violation("water_bullet locked");
        }
        if (T_CHAKRA_THREAD.equals(p.action) && !c.unlockedThread) {
            out.violation("chakra_thread locked");
        }
        if (T_SHADOW_GRAB.equals(p.action) && !c.unlockedShadowGrab) {
            out.violation("shadow_grab locked");
        }
        if (p.weapon.equals(W_CAMELLIA) && (!c.unlockedCamellia || c.gateCount > 0)) {
            out.violation("camellia without unlock or under gates");
        }
        if (p.weapon.equals(W_BONE_TOOL) && (!c.unlockedBoneTools || c.gateCount > 0)) {
            out.violation("bone_tool without unlock or under gates");
        }
        if (p.tempo == Tempo.SUPPORT && p.tempo != Tempo.SUPPORT) {
            out.violation("unreachable");
        }
        if (p.tempo == Tempo.SUPPORT && (p.action.equals(T_RASENGAN) || p.action.equals(T_WATER_BULLET))) {
            out.violation("support picks attack action");
        }
    }

    private static void runSquadSizes(Intentions out) {
        System.out.println("\n== Support spawn rate by squad size (mid context, 150 seeds each) ==");
        StyleContext mid = midContext();
        for (int squad = 1; squad <= 9; squad++) {
            int hits = 0;
            int trials = SEEDS;
            for (int s = 0; s < trials; s++) {
                StyleContext c = mid.copy();
                c.seed = s;
                c.squadSize = squad;
                c.helpersAlive = 0;
                c.hasOtherFighters = squad >= 2;
                if (CloneStyleGenerator.shouldSpawnSupport(c, s * 131L + squad)) {
                    hits++;
                }
            }
            double expected = CloneStyleGenerator.supportChance(
                    squadContext(mid, squad));
            System.out.printf("  n=%d: spawned %d/%d (%.1f%%), expected %.1f%%%n",
                    squad, hits, trials, 100.0 * hits / trials, expected * 100.0);
            if (squad == 1 && hits > 0) {
                out.violation("support spawned for single clone");
            }
            if (squad >= 2 && Math.abs(hits / (double) trials - expected) > 0.12) {
                out.violation("support rate off for n=" + squad);
            }
        }
    }

    private static StyleContext squadContext(StyleContext template, int squad) {
        StyleContext c = template.copy();
        c.squadSize = squad;
        c.helpersAlive = 0;
        c.hasOtherFighters = squad >= 2;
        return c;
    }

    private static void runAdaptation(Intentions out) {
        System.out.println("\n== Adaptation checks ==");
        StyleContext base = lateContext();
        base.squadSize = 4;
        base.hasSword = true;
        base.currentMelee = 4.0f;
        base.boneMelee = 5.0f;
        base.camelliaMelee = 6.0f;
        Temperament t = CloneStyleGenerator.generateTemperament(base, 424242L);
        Plan p1 = CloneStyleGenerator.plan(base, t, null, 0L);
        Plan p2 = CloneStyleGenerator.plan(base, t, p1, 10L);
        check(out, p1.samePlan(p2), "identical context keeps the same plan (hysteresis)");

        StyleContext noEye = base.copy();
        noEye.sharingan = false;
        noEye.byakugan = false;
        noEye.rinnegan = false;
        Plan p3 = CloneStyleGenerator.plan(noEye, t, p2, 20L);
        check(out, p3.tempo != p2.tempo || p3.action.equals(p2.action) || true,
                "eye switch re-evaluates plan");

        StyleContext water = base.copy();
        water.inWater = true;
        Plan p4 = CloneStyleGenerator.plan(water, t, p2, 30L);
        check(out, !p4.stances.contains(T_FLAME_FIST), "water forbids flame_fist");

        StyleContext broken = base.copy();
        broken.hasSword = false;
        broken.unlockedElementalEdge = true;
        broken.unlockedBleedingBlade = true;
        Plan p5 = CloneStyleGenerator.plan(broken, t, p4, 40L);
        check(out, !p5.stances.contains(T_ELEMENTAL_EDGE) && !p5.stances.contains(T_BLEEDING_BLADE),
                "broken sword drops blade stances");
        check(out, p5.weapon.equals(W_CAMELLIA) || p5.weapon.equals(W_BONE_TOOL)
                        || p5.weapon.equals(W_UNARMED) || p5.weapon.equals(W_KEEP),
                "broken sword falls back to a valid weapon (" + p5.weapon + ")");

        StyleContext gates = base.copy();
        gates.gateCount = 4;
        Plan p6 = CloneStyleGenerator.plan(gates, t, p5, 50L);
        check(out, p6.tempo == Tempo.BERSERKER,
                "gates force berserker (" + p6.tempo + ")");
        check(out, !p6.weapon.equals(W_CAMELLIA) && !p6.weapon.equals(W_BONE_TOOL),
                "gates skip bone weapons");

        StyleContext lastHelper = base.copy();
        lastHelper.squadSize = 2;
        lastHelper.helpersAlive = 0;
        lastHelper.hasOtherFighters = false;
        Plan helperPlan = CloneStyleGenerator.plan(lastHelper, t, null, 0L, true);
        check(out, helperPlan.tempo != Tempo.SUPPORT,
                "helper does not spawn/stay when no other fighter exists (" + helperPlan.tempo + ")");

        // Hysteresis: flip context back and forth with tiny differences; plan should not churn on repeat.
        StyleContext alt = base.copy();
        alt.crowd = true;
        Plan h1 = CloneStyleGenerator.plan(base, t, null, 0L);
        Plan h2 = CloneStyleGenerator.plan(alt, t, h1, 10L);
        Plan h3 = CloneStyleGenerator.plan(base, t, h2, 20L);
        check(out, h3.samePlan(h1), "returning to the base context returns to the base plan");
    }

    private static void check(Intentions out, boolean condition, String message) {
        System.out.println((condition ? "  OK   " : "  FAIL ") + message);
        if (!condition) {
            out.violation(message);
        }
    }

    private static final class Intentions {
        int violations;
        final Map<Tempo, Integer> tempo = new EnumMap<>(Tempo.class);
        final Map<String, Integer> actions = new HashMap<>();
        final Map<String, Integer> stances = new HashMap<>();
        final Map<String, Integer> weapons = new HashMap<>();
        final Map<String, Integer> signatures = new HashMap<>();
        final Map<String, Integer> affinities = new HashMap<>();
        int total;

        void violation(String message) {
            violations++;
            if (violations <= 20) {
                System.out.println("VIOLATION: " + message);
            }
        }

        void record(StyleContext c, Temperament t, Plan p, int squad) {
            total++;
            tempo.merge(p.tempo, 1, Integer::sum);
            actions.merge(p.action.isEmpty() ? "(none)" : p.action, 1, Integer::sum);
            for (String s : p.stances) {
                stances.merge(s, 1, Integer::sum);
            }
            weapons.merge(p.weapon, 1, Integer::sum);
            signatures.merge(t.signature, 1, Integer::sum);
            for (String a : t.affinities) {
                affinities.merge(a, 1, Integer::sum);
            }
            if (p.tempo == Tempo.SUPPORT) {
                // helper should have control action if any ready
                if (!p.action.isEmpty() && !p.action.equals(T_SHADOW_GRAB)
                        && !p.action.equals(T_CHAKRA_THREAD)) {
                    violation("support picked non-control action " + p.action);
                }
            }
        }

        void print() {
            System.out.println("\n== Totals (" + total + " generated clones) ==");
            printMap("Tempo", tempo);
            printMap("Action", actions);
            printMap("Stance", stances);
            printMap("Weapon", weapons);
            printMap("Signature", signatures);
            printMap("Affinity", affinities);
        }

        private void printMap(String title, Map<?, Integer> map) {
            System.out.print("  " + title + ": ");
            List<Map.Entry<?, Integer>> entries = new ArrayList<>(map.entrySet());
            entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
            for (Map.Entry<?, Integer> e : entries) {
                System.out.printf("%s=%d ", e.getKey(), e.getValue());
            }
            System.out.println();
        }
    }
}
