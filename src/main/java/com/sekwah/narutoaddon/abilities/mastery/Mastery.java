package com.sekwah.narutoaddon.abilities.mastery;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.mastery.MasteryData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Technique mastery: the more a technique is cast, the cheaper and quicker it becomes, and the
 * better its special extras get.
 *
 * <p>The progress is a plain fraction worked out from a cast count with a curve that never quite
 * reaches one, so a technique is always a little better after every cast but never maxes out with a
 * bang: <pre>level = casts^e / (casts^e + halfway^e)</pre>. The exponent is what keeps the first
 * cast from handing out a chunk of the bar: at one the curve climbs steeply from the word go, at two
 * the first few casts are worth almost nothing and the technique has to actually be lived in before
 * it starts paying off, while half of it still lands at {@code halfway} casts whatever the exponent.
 * Everything else is derived from that one number, so retuning the curve retunes the whole system at
 * once.</p>
 *
 * <p>Mastery grows through practice but a death takes a small, flat slice back: half a percentage
 * point at the very start and one and a half at full mastery, and one death never drops a technique
 * that stood at ninety percent or above below ninety. With the {@code keepInventory} game rule on,
 * dying costs nothing at all. The loss is applied to every technique the caster has practised, not
 * just the one they were using.</p>
 */
public final class Mastery {

    private Mastery() {
    }

    /**
     * Where a technique counts as fully mastered for gameplay gates. The curve only ever approaches
     * one ({@code casts / (casts + halfway)}), so "one hundred percent" has to be a threshold rather
     * than an equality; at the default halfway of 40 casts this is reached somewhere past 350 casts.
     *
     * <p>Kept at 95 rather than 99: a few techniques had their "finished" switch above ninety-five
     * percent, and with cross-technique mastery a death or a weak neighbour could make those
     * switches unreachable. No gameplay threshold should sit above {@link #FULL_LEVEL}.</p>
     */
    public static final float FULL_LEVEL = 0.95f;

    /**
     * The most mastery and skill nodes together may take off a price or cooldown, so a fully built
     * caster still has to pay something for every technique.
     */
    private static final float MAX_REDUCTION = 0.9f;

    /**
     * How fast mastery is earned, as a multiplier on every gain. One is the real pace; the
     * {@code /naruto debug masteryspeed} command turns it up or down so a tester can feel how a
     * technique plays at its early and late values without grinding through the curve twice. It
     * only affects future earnings, never the mastery already on a technique, and it is not saved:
     * a restart puts it back to normal.
     */
    private static volatile float gainMultiplier = 1.0f;

    /**
     * The design pace of every mastery gain, applied at the one funnel all earning passes through
     * (see {@link #award(Player, INinjaData, ResourceLocation, float)}).
     *
     * <p>Halved after launch so the whole ladder takes twice as long: held modes now need thirty
     * seconds of active time per cast-equivalent, and a cast of an instant technique is worth half
     * as much. Kept apart from {@link #gainMultiplier}, which is the unsaved testing speed, because
     * this one is part of the balance and has to reach existing worlds too. Scrolls are not scaled:
     * they name a percentage of the bar and keep giving exactly that.</p>
     *
     * <p>Public because a few techniques quote their pace to the player in real units ("one cast per
     * thirty-two points of food"). Those call sites divide by this factor before handing the credit
     * over, or the number they promise would be halved again at the funnel.</p>
     */
    public static final float PACE = 0.5f;

    /** The current testing multiplier on mastery gains. */
    public static float gainMultiplier() {
        return gainMultiplier;
    }

    /** Sets the testing multiplier on mastery gains; zero freezes progress entirely. */
    public static void setGainMultiplier(float multiplier) {
        gainMultiplier = Math.max(0f, multiplier);
    }

    /** The curve's own shape, not tuned from config here; {@link #level(int)} reads the config. */
    public static float level(int casts) {
        if (casts <= 0) {
            return 0f;
        }
        float halfway = Math.max(1f, NarutoConfig.masteryHalfwayCasts);
        double exponent = exponent();
        double cast = Math.pow(casts, exponent);
        return (float) (cast / (cast + Math.pow(halfway, exponent)));
    }

    public static float rawLevel(INinjaData ninjaData, ResourceLocation ability) {
        if (ninjaData == null || ability == null) {
            return 0f;
        }
        return level(ninjaData.getMasteryData().getCasts(canonical(ability)));
    }

    public static float rawLevel(INinjaData ninjaData, Ability ability) {
        return ninjaData == null ? 0f : rawLevel(ninjaData, idOf(ability));
    }

    /**
     * The mastery a technique fights at: its own casts blended with the techniques it grows out of.
     * See {@link com.sekwah.narutoaddon.abilities.TechniqueDependencies}. Gates and thresholds that
     * ask "has this technique been practised enough" should use {@link #rawLevel}; price, cooldown,
     * duration and effect read this effective level.
     */
    public static float level(INinjaData ninjaData, ResourceLocation ability) {
        if (ninjaData == null || ability == null) {
            return 0f;
        }
        return com.sekwah.narutoaddon.abilities.TechniqueDependencies.effective(ninjaData, ability);
    }

    public static float level(INinjaData ninjaData, Ability ability) {
        return ninjaData == null ? 0f : level(ninjaData, idOf(ability));
    }

    public static ResourceLocation idOf(Ability ability) {
        return NarutoRegistries.ABILITIES.getResourceKey(ability)
                .map(ResourceKey::location)
                .orElse(null);
    }

    /**
     * Adds a fraction of the mastery bar, as a scroll of practice does.
     *
     * <p>Mastery is stored as a cast count and the bar is a curve over it, so "two percent" is not
     * two percent of a number: the cast count that reaches the new level is inverted out of the
     * curve (see {@link #castsForLevel(float)}) and the difference is added. The bar is capped just
     * short of full so the curve can still be inverted safely - a scroll on a mastered technique is
     * worth experience instead, decided by the caller.</p>
     *
     * @return the mastery level after the read.
     */
    public static float addPercent(INinjaData ninjaData, ResourceLocation ability, float fraction) {
        if (!NarutoConfig.masteryEnabled || ninjaData == null || ability == null || fraction <= 0f) {
            return level(ninjaData, ability);
        }
        ResourceLocation id = canonical(ability);
        float current = rawLevel(ninjaData, id);
        float target = Math.min(MAX_LEVEL, current + fraction);
        if (target <= current) {
            return current;
        }
        int needed = castsForLevel(target);
        int casts = ninjaData.getMasteryData().getCasts(id);
        if (needed > casts) {
            ninjaData.getMasteryData().addCasts(id, needed - casts);
        }
        return rawLevel(ninjaData, id);
    }

    /** The highest level the curve is allowed to reach: full, but still invertible. */
    private static final float MAX_LEVEL = 0.999f;

    /**
     * Inverts the mastery curve: how many casts reach {@code level}. Used when a scroll has to add a
     * slice of the bar rather than whole casts.
     */
    public static int castsForLevel(float level) {
        if (level <= 0f) {
            return 0;
        }
        float half = Math.max(1f, NarutoConfig.masteryHalfwayCasts);
        double exponent = exponent();
        double clamped = Math.min(level, MAX_LEVEL);
        double ratio = clamped / (1.0d - clamped);
        double casts = Math.pow(ratio, 1.0d / exponent) * half;
        return (int) Math.ceil(casts);
    }

    /**
     * Takes a little mastery away from every technique when its caster dies.
     *
     * <p>The loss is measured on the bar, not as a fraction of it: 0.5 percentage points at the very
     * start and 1.5 at full mastery, so a finished technique drops to about 98.5 rather than to 85.
     * Every practised technique pays the same slice, and a single death never takes a technique that
     * stood at 90 or above below 90. The caller is responsible for honouring the {@code keepInventory}
     * rule.</p>
     *
     * @return how many techniques actually lost progress
     */
    public static int applyDeathDecay(INinjaData ninjaData, RandomSource random) {
        if (!NarutoConfig.masteryEnabled || ninjaData == null) {
            return 0;
        }
        MasteryData data = ninjaData.getMasteryData();
        int changed = 0;
        for (Map.Entry<ResourceLocation, Integer> entry : new ArrayList<>(data.getCasts().entrySet())) {
            int casts = entry.getValue();
            if (casts <= 0) {
                continue;
            }
            float level = level(casts);
            float loss = 0.005f + 0.01f * level;
            // A single death cannot knock a mastered technique below 90 %.
            float floor = level >= 0.90f ? 0.90f : 0f;
            float target = Math.max(floor, level - loss);
            if (target >= level) {
                continue;
            }
            int remaining = Math.min(casts, castsForLevel(target));
            if (remaining < casts) {
                data.setCasts(entry.getKey(), remaining);
                changed++;
            }
        }
        return changed;
    }

    /**
     * Izanagi burns the Sharingan's memory along with the eye: every practised technique that hangs
     * off the Sharingan branch of the tree loses a little of what it had learned.
     *
     * <p>The loss is a random one to five percentage points per technique, rolled separately for
     * each, so no two techniques (and no two casts of Izanagi) cost the same. It is deliberately
     * smaller than a death's decay and has no 90 % floor: the rewrite is supposed to be a real
     * setback for the eye's whole school, not a scratch. Techniques with no casts on the bar, nodes
     * without an {@code ability:} unlock and duplicate unlocks are all skipped, so a single run
     * never charges the same ability twice.</p>
     *
     * @return how many techniques actually lost progress
     */
    public static int applyIzanagiDecay(INinjaData ninjaData, RandomSource random) {
        if (!NarutoConfig.masteryEnabled || ninjaData == null || random == null) {
            return 0;
        }
        MasteryData data = ninjaData.getMasteryData();
        Set<ResourceLocation> seen = new HashSet<>();
        int changed = 0;
        for (Skill skill : Skill.all()) {
            if (skill.branch() != SkillBranch.SHARINGAN) {
                continue;
            }
            String unlock = skill.unlock();
            if (unlock == null || !unlock.startsWith("ability:")) {
                continue;
            }
            ResourceLocation id = canonical(new ResourceLocation("narutoaddon",
                    unlock.substring("ability:".length())));
            if (!seen.add(id)) {
                continue;
            }
            int casts = data.getCasts(id);
            if (casts <= 0) {
                continue;
            }
            float loss = 0.01f + random.nextFloat() * 0.04f;
            float target = Math.max(0f, level(casts) - loss);
            int remaining = Math.min(casts, castsForLevel(target));
            if (remaining < casts) {
                data.setCasts(id, remaining);
                changed++;
            }
        }
        return changed;
    }

    /**
     * How far chakra meditation reaches before any mastery at all. Fifty blocks is a usable camp
     * radius from the very first cast, because a technique that does nothing until it is half
     * learned is a technique nobody keeps casting.
     */
    private static final double MEDITATION_BASE_RADIUS = 50.0d;

    /** The curve's exponent, read once per call so a config change takes effect without a restart. */
    private static double exponent() {
        return Math.max(0.1d, NarutoConfig.masteryExponent);
    }

    /** Records one successful cast of the technique, the only thing that moves mastery forward. */
    public static void recordCast(Player player, INinjaData ninjaData, Ability ability) {
        // A slow technique's cast is worth more than a fast one's: see Ability#masteryGain.
        award(player, ninjaData, ability, ability == null ? 1.0f : ability.masteryGain());
    }

    /**
     * Records mastery that is measured out as a technique works rather than as a cast - chakra
     * charge paying in chakra it restored, say. The amount is in cast-equivalents and may be a
     * fraction; whatever does not add up to a whole cast is banked and carried into the next one, so
     * a run of short channels is worth the same as one long one.
     */
    public static void recordCredit(Player player, INinjaData ninjaData, Ability ability, float credit) {
        award(player, ninjaData, idOf(ability), credit);
    }

    /**
     * The same, for a mechanic that has its own mastery but is not an ability at all - the
     * Samehada feeding its caster, say. The id is what the progress is filed under.
     */
    public static void recordCredit(Player player, INinjaData ninjaData, ResourceLocation id, float credit) {
        award(player, ninjaData, id, credit);
    }

    /**
     * The whole of mastery earning funnels through here, so the testing speed multiplier applies the
     * same way whether a technique is counted by casts or by the work it did.
     */
    private static void award(Player player, INinjaData ninjaData, Ability ability, float credit) {
        award(player, ninjaData, idOf(ability), credit);
    }

    private static void award(Player player, INinjaData ninjaData, ResourceLocation id, float credit) {
        id = canonical(id);
        if (!NarutoConfig.masteryEnabled || player.isCreative() || id == null) {
            return;
        }
        float scaled = credit * gainMultiplier * PACE;
        if (scaled <= 0f) {
            return;
        }
        MasteryData data = ninjaData.getMasteryData();
        float total = data.getCredit(id) + scaled;
        int whole = (int) total;
        if (whole > 0) {
            data.addCasts(id, whole);
            total -= whole;
        }
        data.setCredit(id, total);
    }

    /**
     * The price of a technique after mastery, for the check and the payment alike so they can never
     * disagree about what fits in the bar.
     *
     * <p>Skill tree nodes that cheapen techniques stack on top of mastery, and the two together are
     * capped just short of free so no technique ever ends up costing nothing (or less).</p>
     */
    public static float cost(INinjaData ninjaData, Ability ability, float baseCost) {
        float mastery = masteryReduction(ninjaData, ability, NarutoConfig.masteryCostReduction);
        float skills = ninjaData.getSkillData().costReduction();
        return baseCost * (1.0f - Math.min(MAX_REDUCTION, mastery + skills));
    }

    /**
     * The mastery-only price multiplier for a resource id, without skill-node discounts.
     *
     * <p>Flat upkeep rows pay through their technique's normal mastery cost path rather than the
     * percentage curve, so forecasts use this to show the same discounted price.</p>
     */
    public static float costMultiplier(INinjaData ninjaData, ResourceLocation id) {
        if (!NarutoConfig.masteryEnabled || ninjaData == null || id == null) {
            return 1.0f;
        }
        float multiplier = 1.0f - (float) NarutoConfig.masteryCostReduction
                * level(ninjaData, id);
        return Math.max(0.0f, Math.min(1.0f, multiplier));
    }

    /** The cooldown of a technique after mastery and skill nodes, keyed by the ability's resource id. */
    public static int reduceCooldown(INinjaData ninjaData, String abilityId, int baseCooldown) {
        if (baseCooldown <= 0) {
            return baseCooldown;
        }
        ResourceLocation id = ResourceLocation.tryParse(abilityId);
        float mastery = masteryReduction(ninjaData, id, NarutoConfig.masteryCooldownReduction);
        float skills = ninjaData.getSkillData().cooldownReduction();
        float reduction = Math.min(MAX_REDUCTION, mastery + skills);
        return Math.max(0, Math.round(baseCooldown * (1.0f - reduction)));
    }

    /**
     * Applies the skill tree's cooldown discount to a wait a technique has already worked out for
     * itself.
     *
     * <p>A few techniques override {@code registerCooldown} to give their wait a shape of its own -
     * a flat ten minutes, an exact halving, a fifth while Six Paths mode is open - and skipped the
     * tree on the way out, so the control nodes promised a saving those techniques never paid. The
     * tree's share is taken last, on top of whatever the technique decided, and capped at
     * {@link #MAX_REDUCTION} like everywhere else, which leaves at least a tenth of the wait rather
     * than nothing at all.</p>
     */
    public static int applySkillCooldown(INinjaData ninjaData, int cooldown) {
        if (cooldown <= 0) {
            return cooldown;
        }
        float reduction = Math.min(MAX_REDUCTION, ninjaData.getSkillData().cooldownReduction());
        if (reduction <= 0f) {
            return cooldown;
        }
        return Math.max(1, Math.round(cooldown * (1.0f - reduction)));
    }

    private static float masteryReduction(INinjaData ninjaData, Ability ability, double factor) {
        if (!NarutoConfig.masteryEnabled || ability == null) {
            return 0f;
        }
        return (float) (factor * level(ninjaData, ability));
    }

    private static float masteryReduction(INinjaData ninjaData, ResourceLocation id, double factor) {
        id = canonical(id);
        if (!NarutoConfig.masteryEnabled || id == null) {
            return 0f;
        }
        return (float) (factor * level(ninjaData, id));
    }

    /**
     * How much longer a timed effect lasts at full mastery, as a fraction of its base duration.
     *
     * <p>Duration is the one axis where mastery does not take something off the caster but gives
     * something to the technique: a mastered illusion clings longer, a mastered clone stays on the
     * field longer. Half again at full mastery keeps it worth practising without turning a
     * thirty-second illusion into a fight-long lock.</p>
     */
    public static final float DURATION_BONUS = 0.5f;

    /**
     * Duration multiplier from a technique's mastery alone. Everything else that stretches a
     * duration - skill nodes, held channels, an open eye - is applied on top of this.
     */
    public static float durationFactor(INinjaData ninjaData, Ability ability) {
        return durationFactor(ninjaData, idOf(ability));
    }

    /** @see #durationFactor(INinjaData, Ability) */
    public static float durationFactor(INinjaData ninjaData, ResourceLocation id) {
        id = canonical(id);
        if (!NarutoConfig.masteryEnabled || ninjaData == null || id == null) {
            return 1.0f;
        }
        return 1.0f + DURATION_BONUS * level(ninjaData, id);
    }

    /**
     * Maximum effect bonus at full effective mastery: 0% keeps the base and 100% gives base * 1.5.
     * Effects grow linearly with mastery; disabling it in the config always leaves the base unchanged.
     */
    public static final float EFFECT_BONUS = 0.5f;

    /**
     * Linearly scales an effect from its base at 0% mastery to {@code max} at full mastery.
     * A {@code max} below {@code base} makes mastery reduce the value, for penalties.
     */
    public static float scaled(INinjaData ninjaData, Ability ability, float base, float max) {
        return scaled(ninjaData, ability == null ? null : idOf(ability), base, max);
    }

    /**
     * Id overload for linear effect scaling; missing data or disabled mastery returns {@code base}.
     */
    public static float scaled(INinjaData ninjaData, ResourceLocation id, float base, float max) {
        id = canonical(id);
        if (!NarutoConfig.masteryEnabled || ninjaData == null || id == null) {
            return base;
        }
        return base + (max - base) * level(ninjaData, id);
    }

    /**
     * Applies the shared effect bonus to a base value; 0% mastery keeps it unchanged.
     */
    public static float scaledBonus(INinjaData ninjaData, Ability ability, float base) {
        return scaledBonus(ninjaData, ability == null ? null : idOf(ability), base);
    }

    /** @see #scaledBonus(INinjaData, Ability, float) */
    public static float scaledBonus(INinjaData ninjaData, ResourceLocation id, float base) {
        return scaled(ninjaData, id, base, base * (1f + EFFECT_BONUS));
    }

    /**
     * Scales a tick duration from its base at 0% mastery, with a hard floor of one tick.
     * Other duration multipliers are applied by the caller on top of this factor.
     */
    public static int scaledTicks(INinjaData ninjaData, Ability ability, int base) {
        return scaledTicks(ninjaData, ability == null ? null : idOf(ability), base);
    }

    /** @see #scaledTicks(INinjaData, Ability, int) */
    public static int scaledTicks(INinjaData ninjaData, ResourceLocation id, int base) {
        return Math.max(1, Math.round(base * durationFactor(ninjaData, id)));
    }

    /**
     * Rounds a linearly scaled integer effect; 0% mastery returns {@code base}.
     * The result is clamped so reversed endpoints or out-of-range levels cannot escape them.
     */
    public static int scaledInt(INinjaData ninjaData, Ability ability, int base, int max) {
        return scaledInt(ninjaData, ability == null ? null : idOf(ability), base, max);
    }

    /** @see #scaledInt(INinjaData, Ability, int, int) */
    public static int scaledInt(INinjaData ninjaData, ResourceLocation id, int base, int max) {
        int scaled = Math.round(scaled(ninjaData, id, base, max));
        return Math.max(Math.min(base, max), Math.min(Math.max(base, max), scaled));
    }

    /**
     * Puts a mastery id into the namespace the progress is actually filed under.
     *
     * <p>Mastery keys are the ability registry's ids, and the addon's registry lives in
     * {@code narutoaddon}. A number of technique classes still declare their {@code ID} constant in
     * the base mod's namespace, and every read or write that went through such a constant silently
     * landed on an id nobody has ever written - the technique's mastery then stayed at zero forever.
     * The call sites were corrected one by one; this is the safety net that keeps a future one from
     * failing the same silent way.</p>
     */
    public static ResourceLocation canonical(ResourceLocation id) {
        if (id == null || !"narutomod".equals(id.getNamespace())) {
            return id;
        }
        return new ResourceLocation("narutoaddon", id.getPath());
    }

    /** Whether the technique is mastered enough that the chakra seal is no longer needed at all. */
    public static boolean sealFree(INinjaData ninjaData, Ability ability) {
        return NarutoConfig.masteryEnabled && rawLevel(ninjaData, idOf(ability)) >= NarutoConfig.masterySealFree;
    }

    /**
     * How far a meditating pair reaches at this mastery: fifty blocks at the start, growing hard
     * towards the end so a finished ninja can sit anywhere while their clones work.
     */
    public static float meditationRadius(INinjaData ninjaData, Ability ability) {
        float level = level(ninjaData, ability);
        double max = Math.max(MEDITATION_BASE_RADIUS, NarutoConfig.meditationRadiusMax);
        return (float) (MEDITATION_BASE_RADIUS
                + (max - MEDITATION_BASE_RADIUS) * Math.pow(level, 1.5d));
    }
}
