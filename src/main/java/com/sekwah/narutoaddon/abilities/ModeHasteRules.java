package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.utility.ChakraFistAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.events.SkillTreeEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;

/**
 * The one summation point for every attack-speed and digging acceleration a ninja wears.
 *
 * <p>Speed used to arrive from unrelated places: a fixed unarmed cap on the chakra cloak, a flat
 * +4 on the Truth-Seeking form, a vanilla {@code DIG_SPEED} effect on the two heavy cloaks, and the
 * skill tree's own attribute modifier. Kept together those multiply the same swing and the same
 * block, so a god-mode caster could reach eight swings a second without paying for the combination.
 * Here each stance contributes one number per channel, the numbers are added, and only then capped:</p>
 *
 * <pre>
 * contribution = base * (0.55 + 0.45 * mastery)
 * attackSpeed  = min(4.0, fist + eye + body + auxiliary + gates + tree)
 * haste        = min(4,   eye + body + auxiliary + gates)
 * totalDig     = min(8,   fistMultiplier * (1 + 0.20 * haste))
 * </pre>
 *
 * <p>The fist is always additive. One body and one eye contribute at a time; Sage is worn over the
 * body and is counted in the body row even though it is a state rather than a toggle. An auxiliary
 * form stands on top, and the gates stand with the fist and the eye but not with a body (opening a
 * cloak closes them in {@code CloakEntry}). Skill-tree attack-speed nodes join the same sum instead
 * of keeping a second attribute modifier of their own. Only {@link #apply(Player, INinjaData)} writes
 * an attribute, and it owns exactly one transient modifier with a fixed id, so no path can stack a
 * second copy. Clones read the same result through {@link #attackSpeedBonus(INinjaData)}.</p>
 *
 * <p>Numbers are from {@code balance-change-plan.md §3.3} and {@code gates-rework.md §7}: fist
 * +0.10 and the code multiplier 1.2→2.5, a simple eye +0.20/+1, a late eye (Tenseigan, Dharma)
 * +0.80/+2, an intermediate body +0.40…0.60/+1 (the tailed cloak +2), a late body +0.80…1.00/+2,
 * Sage as a body +0.80/+2, the Truth-Seeking form +3.00/+1, the Otsutsuki will +2.00/+1.5, and {@code 0.25 * gates} with
 * +1 haste point on gates 1–4 and +2 on 5–8. At full mastery Six Paths plus the form, fist and an
 * eye reach 4.1 raw attack speed and are capped at 4.0; their four haste points give
 * {@code 2.5 * 1.8 = 4.5x} digging.</p>
 */
public final class ModeHasteRules {

    /** Ceiling on the summed attack-speed bonus, in swings per second above the vanilla four. */
    public static final float MAX_ATTACK_SPEED = 4.0f;

    /** Ceiling on the summed haste points; the vanilla effect stays out of this channel. */
    public static final int MAX_HASTE = 4;

    /** Ceiling on the final digging multiplier, applied to the tool's own break speed. */
    public static final float MAX_DIG = 8.0f;

    /**
     * Every active stance gives at least this much action speed, even a stance with no row of its
     * own: an eye, a utility toggle or a form that never claimed a swing speed should still make the
     * hands a little quicker and the bow a little easier to draw. The number is small enough that a
     * real combat mode still dominates the sum.
     */
    private static final float MIN_STANCE_ATTACK = 0.10f;

    /** One shared, fixed id: the only attack-speed modifier this mod writes on a player. */
    public static final UUID ATTACK_SPEED_MODIFIER_ID =
            UUID.fromString("b16f4a0e-6c2d-4a1f-9e7a-3d85c0f2b174");

    private static final String ATTACK_SPEED_MODIFIER_NAME = "narutoaddon:mode_haste";

    /** Every contribution is scaled by this much at zero mastery and fully at one. */
    private static final float MASTERY_FLOOR = 0.55f;
    private static final float MASTERY_RANGE = 0.45f;

    private static final float FIST_ATTACK = 0.10f;
    private static final float EYE_ATTACK = 0.20f;
    private static final float EYE_HASTE = 1.0f;
    /**
     * Attack speed one open gate adds, before the mastery scale. Raised from 0.125 to 0.25 so the
     * eight gates hand out as much swing speed as the Otsutsuki will does (+2.0 at full mastery);
     * the gates pay for it in their own body instead, and stay the heaviest hitters per blow.
     */
    private static final float GATES_ATTACK_PER_STEP = 0.25f;
    private static final float AUX_ATTACK = 3.0f;
    private static final float AUX_HASTE = 1.0f;
    private static final float TAILED_ATTACK = 0.60f;
    private static final float TAILED_HASTE = 2.0f;
    private static final float LATE_BODY_HASTE = 2.0f;
    /** A late eye (Tenseigan, Dharma) pays like a late source, not like a starting eye. */
    private static final float LATE_EYE_ATTACK = 0.80f;
    private static final float LATE_EYE_HASTE = 2.0f;
    private static final float HASTE_DIG_STEP = 0.20f;

    private static final String FIST = "chakra_fist";
    private static final String GATES = "eight_gates";
    private static final String TAILED = "tailed_cloak";
    private static final String AUX = "gudodama_form";
    private static final String WILL = "otsutsuki_will";
    private static final String SAGE = "sage_mode";

    /**
     * The Otsutsuki will is an auxiliary form over the Tenseigan, the way the Truth-Seeking form is
     * one over Six Paths: the body is rewritten, so the hands move faster and the swing comes round
     * sooner. It is a little lighter than the form because the will is already paid for in melee
     * damage, life and pace; what it was missing was the action speed itself.
     */
    private static final float WILL_ATTACK = 2.00f;
    private static final float WILL_HASTE = 1.5f;

    /** A simple eye goes over any body; the late eyes pay more. */
    private static final Map<String, float[]> EYES = Map.ofEntries(
            Map.entry("sharingan", new float[] {EYE_ATTACK, EYE_HASTE}),
            Map.entry("byakugan", new float[] {EYE_ATTACK, EYE_HASTE}),
            Map.entry("senrigan", new float[] {EYE_ATTACK, EYE_HASTE}),
            Map.entry("tenseigan", new float[] {LATE_EYE_ATTACK, LATE_EYE_HASTE}),
            Map.entry("dharma_eye", new float[] {LATE_EYE_ATTACK, LATE_EYE_HASTE}));

    /** Intermediate bodies: seals, lightning, cloaks and Susanoo, from +0.40 to +0.60. */
    private static final Map<String, Float> INTERMEDIATE = Map.ofEntries(
            Map.entry("chakra_cloak", 0.40f),
            Map.entry(TAILED, TAILED_ATTACK),
            Map.entry("divided_cloak", 0.40f),
            Map.entry("curse_seal_one", 0.40f),
            Map.entry("curse_seal_two", 0.50f),
            Map.entry("lightning_mode", 0.50f),
            Map.entry("kamui_phasing", 0.40f),
            Map.entry("susanoo", 0.60f),
            Map.entry("susanoo_kagutsuchi", 0.60f));

    /** Late bodies: +0.80, with +1.00 on the settled cloak. Sage is a body, not a stance slot. */
    private static final Map<String, Float> LATE = Map.ofEntries(
            Map.entry("perfect_cloak", 1.00f),
            Map.entry("six_paths_mode", 0.80f),
            Map.entry(SAGE, 0.80f));

    /** One part's two channels; only the strongest active part of a slot is ever added. */
    private static final class Body {
        final float attack;
        final float haste;

        Body(float attack, float haste) {
            this.attack = attack;
            this.haste = haste;
        }
    }

    /** The three summed channels, after the caps. */
    public static final class Result {
        public final float attackSpeed;
        public final float haste;
        public final float dig;

        Result(float attackSpeed, float haste, float dig) {
            this.attackSpeed = attackSpeed;
            this.haste = haste;
            this.dig = dig;
        }
    }

    private ModeHasteRules() {
    }

    /** @return the same summation the player attribute and the clones use, or zero for nobody. */
    public static Result compute(INinjaData ninjaData) {
        if (ninjaData == null) {
            return new Result(0.0f, 0.0f, 1.0f);
        }
        float attack = 0.0f;
        float haste = 0.0f;
        float fistMultiplier = 1.0f;

        // The fist stacks with everything and is the base of the digging channel.
        if (ChakraFistAbility.isActive(ninjaData)) {
            attack += contribution(FIST_ATTACK, FIST, ninjaData);
            fistMultiplier = ChakraFistAbility.breakSpeedMultiplier(ninjaData);
        }
        // One eye slot: the eyes close each other, but two can be marked for a tick during a swap,
        // so only the strongest active eye contributes instead of both at once.
        Body eye = bestEye(ninjaData);
        attack += eye.attack;
        haste += eye.haste;
        // One body slot, not the sum of every mark still up. The cloaks grow out of each other
        // (chakra -> tailed -> perfect) and Sage is a body under a mode, so several can be marked
        // at once even though ModeBus keeps only one major stance. Counting all of them made one
        // pair of hands swing at two bodies' speed; keep only the strongest active contribution.
        Body body = bestBody(ninjaData);
        attack += body.attack;
        haste += body.haste;
        // The Truth-Seeking form is an auxiliary layer above the body, never a rival to it.
        if (isOn(ninjaData, AUX)) {
            attack += contribution(AUX_ATTACK, AUX, ninjaData);
            haste += contribution(AUX_HASTE, AUX, ninjaData);
        }
        // The Otsutsuki will is the other auxiliary layer: a body rewritten by the Tenseigan.
        if (isOn(ninjaData, WILL)) {
            attack += contribution(WILL_ATTACK, WILL, ninjaData);
            haste += contribution(WILL_HASTE, WILL, ninjaData);
        }
        // Gates stand beside the fist and the eye, not beside a body (CloakEntry closes them).
        int gates = ninjaData.getGateCount();
        if (gates > 0) {
            attack += contribution(GATES_ATTACK_PER_STEP * gates, GATES, ninjaData);
            haste += contribution(gates <= 4 ? EYE_HASTE : LATE_BODY_HASTE, GATES, ninjaData);
        }
        // Tree nodes are learned once and do not carry a mastery curve of their own.
        attack += SkillTreeEvents.attackSpeedBonus(ninjaData);

        // A stance with no row of its own still counts as a stance: every mode lifts the hands a
        // little, so no open mode is left with a swing and a bow exactly as slow as bare hands.
        if (hasAnyStance(ninjaData)) {
            attack = Math.max(attack, MIN_STANCE_ATTACK);
        }

        float cappedAttack = clamp(attack, MAX_ATTACK_SPEED);
        float cappedHaste = Math.min(MAX_HASTE, Math.max(0.0f, haste));
        float dig = Math.min(MAX_DIG, fistMultiplier * (1.0f + HASTE_DIG_STEP * cappedHaste));
        return new Result(cappedAttack, cappedHaste, clamp(dig, MAX_DIG));
    }

    /** @return the whole attack-speed bonus, including the skill tree, for a player or a clone. */
    public static float attackSpeedBonus(INinjaData ninjaData) {
        return compute(ninjaData).attackSpeed;
    }

    /** @return the single digging multiplier used by the break-speed events. */
    public static float totalDig(INinjaData ninjaData) {
        return compute(ninjaData).dig;
    }

    /**
     * How much faster a bow is drawn while a stance speeds the hands up, as a multiplier on the
     * twenty-tick draw: the same action speed that shortens a melee swing, measured against vanilla's
     * four swings per second. A mode worth +0.8 attack speed draws a bow about 20% faster; the
     * Truth-Seeking form on top of Six Paths roughly halves the draw. The multiplier is read on
     * both sides by {@code BowDrawSpeedMixin}, so the shot and the drawn bow agree.
     */
    public static float drawSpeedMultiplier(INinjaData ninjaData) {
        return 1.0f + attackSpeedBonus(ninjaData) / 4.0f;
    }

    /**
     * Writes the summed bonus as one transient modifier. Re-applied on the server tick, but the
     * modifier is only rebuilt when the amount changes so an unchanged stance does not dirty the
     * attribute (and re-sync it to every client) twenty times a second.
     */
    public static void apply(Player player, INinjaData ninjaData) {
        if (player.level().isClientSide) {
            return;
        }
        AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (speed == null) {
            return;
        }
        double amount = attackSpeedBonus(ninjaData);
        AttributeModifier existing = speed.getModifier(ATTACK_SPEED_MODIFIER_ID);
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1.0e-4d) {
            return;
        }
        if (existing != null) {
            speed.removeModifier(ATTACK_SPEED_MODIFIER_ID);
        }
        if (amount > 0.0d) {
            speed.addTransientModifier(new AttributeModifier(ATTACK_SPEED_MODIFIER_ID,
                    ATTACK_SPEED_MODIFIER_NAME, amount, AttributeModifier.Operation.ADDITION));
        }
    }

    /**
     * @return the single eye contribution in play: the highest attack speed wins, and haste breaks a
     *         tie. Every candidate is scaled by its own mastery first, so a poorly practised
     *         Tenseigan can lose to a well practised Sharingan instead of winning on its row alone.
     */
    private static Body bestEye(INinjaData ninjaData) {
        Body best = new Body(0.0f, 0.0f);
        for (Map.Entry<String, float[]> entry : EYES.entrySet()) {
            String path = entry.getKey();
            if (!isOn(ninjaData, path)) {
                continue;
            }
            float[] row = entry.getValue();
            Body candidate = new Body(contribution(row[0], path, ninjaData),
                    contribution(row[1], path, ninjaData));
            best = stronger(best, candidate);
        }
        return best;
    }

    /**
     * @return the single body contribution in play: the highest attack speed wins, and haste breaks
     *         a tie. Every candidate is scaled by its own mastery first, so a poorly practised late
     *         cloak can lose to a well practised early one instead of winning on its row alone.
     */
    private static Body bestBody(INinjaData ninjaData) {
        Body best = new Body(0.0f, 0.0f);
        for (Map.Entry<String, Float> entry : INTERMEDIATE.entrySet()) {
            String path = entry.getKey();
            if (isOn(ninjaData, path)) {
                Body candidate = new Body(contribution(entry.getValue(), path, ninjaData),
                        contribution(path.equals(TAILED) ? TAILED_HASTE : EYE_HASTE, path, ninjaData));
                best = stronger(best, candidate);
            }
        }
        for (Map.Entry<String, Float> entry : LATE.entrySet()) {
            String path = entry.getKey();
            if (isOn(ninjaData, path)) {
                Body candidate = new Body(contribution(entry.getValue(), path, ninjaData),
                        contribution(LATE_BODY_HASTE, path, ninjaData));
                best = stronger(best, candidate);
            }
        }
        return best;
    }

    private static Body stronger(Body current, Body candidate) {
        if (candidate.attack > current.attack
                || (candidate.attack == current.attack && candidate.haste > current.haste)) {
            return candidate;
        }
        return current;
    }

    private static float contribution(float base, String path, INinjaData ninjaData) {
        float mastery = Math.max(0.0f, Math.min(1.0f,
                Mastery.level(ninjaData, new ResourceLocation("narutoaddon", path))));
        return base * (MASTERY_FLOOR + MASTERY_RANGE * mastery);
    }

    private static boolean isOn(INinjaData ninjaData, String path) {
        if (SAGE.equals(path)) {
            return ninjaData.isSageMode();
        }
        return ToggleState.isActive(ninjaData, new ResourceLocation("narutoaddon", path));
    }

    /** @return whether any stance at all is up, including one with no attack-speed row. */
    private static boolean hasAnyStance(INinjaData ninjaData) {
        if (ninjaData == null) {
            return false;
        }
        if (ninjaData.isSageMode() || ninjaData.getGateCount() > 0) {
            return true;
        }
        return !ToggleState.activeToggles(ninjaData).isEmpty();
    }

    private static float clamp(float value, float max) {
        return Math.round(Math.min(max, Math.max(0.0f, value)) * 1.0e4f) / 1.0e4f;
    }
}
