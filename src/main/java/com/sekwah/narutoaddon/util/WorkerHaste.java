package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.item.weapons.SamehadaItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * How much of the caster's open stances a working copy carries into its shift.
 *
 * <p>A worker is still a copy of the body: when the caster holds the gates, a cloak or Six Paths, the
 * copy is made of the same chakra and should swing faster than a bare one. It used to work at the
 * exact same pace whatever the caster was wearing, because the worker branch skipped
 * {@code CloneModes} entirely. This class is that missing half: two multipliers, worked out from the
 * caster's stances on their own beat and cached on the clone.</p>
 *
 * <ul>
 *     <li><b>Work speed</b> scales the shift's timers - the walk-up-and-take loop, the pause between
 *     swings, the walk to the next spot - so a buffed worker really brings in more per minute. Every
 *     stance has its own price in the table below: the gates climb their own per-gate ladder (a
 *     fully mastered eighth gate is worth over three times a bare shift, a fifth gate about seventy
 *     percent more), while Six Paths and the perfect cloak are one big body each.</li>
 *     <li><b>Movement</b> copies the caster's actual speed ratio (attribute plus effects, so Speed
 *     from the gates and the cloaks is included) onto the worker's own movement attribute, capped at
 *     three quarters again of the copy's own pace so a twenty-strong squad does not outrun its own
 *     pathfinding.</li>
 * </ul>
 *
 * <p>Both are scaled by how well the technique that raised the worker is mastered: a fresh copy
 * carries half of what the caster is wearing, a fully practised one carries all of it. The stance's
 * own mastery is read too, so the cheap beginner bonuses are not the finished ones. Great shells
 * that do nothing with their hands - Susanoo and the Susanoo-kagutsuchi - deliberately contribute
 * nothing to the work speed: a giant ribcage is not a tool.</p>
 */
public final class WorkerHaste {

    /** Ticks between two reads of the caster's stances. The shift timers never need faster. */
    public static final int UPDATE_INTERVAL = 20;

    /** A copy that has barely practised the summoning carries half of what its caster wears. */
    private static final float CARRY_MIN = 0.5f;

    /** A fully practised summoning carries the whole stance. */
    private static final float CARRY_MAX = 1.0f;

    /**
     * How much of the caster's speed ratio is allowed onto a worker. The clone's base pace is already
     * three times a player's walk, so a worker takes the caster's stance as a multiplier of its own
     * pace - a fully carried stance at full speed can nearly double it, and no further: past that
     * the pathfinder starts overshooting its own nodes.
     */
    private static final float MAX_MOVE_MULTIPLIER = 1.75f;

    /** Where the caster's speed is read from, and its base, to build the ratio without a mode. */
    private static final float MAX_CASTER_RATIO = 3.0f;

    private static final UUID MOVE_MODIFIER_ID =
            UUID.fromString("4c82b7a1-6d3e-4f80-9a15-2e7b8c0d3f64");
    private static final String MOVE_MODIFIER_NAME = "narutoaddon:worker_haste";

    /**
     * How much each newly opened gate adds to the work-speed bonus, indexed by gate number minus one.
     * The steps are summed as gates open, so the ladder is cumulative: the first gate is a nudge, the
     * last three are worth more than the first five together. The shape follows the gates' own melee
     * bonus - the last gates are a different body - and the sum is scaled by {@link #GATE_BASE} +
     * {@link #GATE_GROWTH} times the gates' mastery.
     *
     * <p>At full mastery the eight gates are worth about {@code +223%} work speed before the copy's
     * own share, and even a fresh caster at the eighth gate is worth {@code +123%}: the gates are the
     * one stance that is supposed to turn a worker into a machine. Five gates at full mastery are
     * about {@code +69%}, so the ladder is felt at every step instead of only at the top.</p>
     */
    private static final float[] GATE_WORK_BONUS = {
            0.05f, 0.08f, 0.12f, 0.18f, 0.26f, 0.36f, 0.50f, 0.68f
    };
    private static final float GATE_BASE = 0.55f;
    private static final float GATE_GROWTH = 0.45f;

    private WorkerHaste() {
    }

    /**
     * Reads the caster's stances and writes the two multipliers onto the worker: the work speed on
     * the entity and the movement bonus as an attribute modifier. Called once a second per worker.
     */
    public static void update(ShadowCloneEntity worker) {
        if (worker == null || worker.level().isClientSide || !worker.isWorker()) {
            return;
        }
        Player caster = worker.getOwner();
        INinjaData data = caster == null ? null
                : caster.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (!NarutoConfig.workerModeHasteEnabled || caster == null || data == null) {
            worker.setWorkerHaste(1.0f);
            clearMove(worker);
            return;
        }
        float carry = carry(worker, data);
        float workBonus = workBonus(caster, data) * carry;
        float cap = Math.max(0.0f, NarutoConfig.workerModeHasteMaxPercent) / 100.0f;
        worker.setWorkerHaste(1.0f + Math.min(workBonus, cap));

        float ratio = casterSpeedRatio(caster);
        float wanted = 1.0f + Math.max(0.0f, Math.min(ratio, MAX_CASTER_RATIO) - 1.0f) * carry;
        applyMove(worker, Math.min(wanted, MAX_MOVE_MULTIPLIER));

        // A fast worker snags on the same lips as its caster: the copies already walk with the
        // stance's step height for fighters, so a working body gets it from the same ladder.
        worker.setMaxUpStep(ModeStepAssist.stepHeight(caster, data));
    }

    /** @return the share of the caster's stances a copy can carry, from its summoning technique. */
    private static float carry(ShadowCloneEntity worker, INinjaData data) {
        ResourceLocation source = worker.getSourceAbility();
        float mastery = source == null ? 0.0f
                : Math.max(0.0f, Math.min(1.0f, Mastery.level(data, source)));
        return CARRY_MIN + (CARRY_MAX - CARRY_MIN) * mastery;
    }

    /**
     * The fractional work-speed bonus the caster's stances are worth, before the clone's own share.
     *
     * <p>Every row is {@code base + growth * mastery} of its own technique, so the numbers are the
     * real ones at every level of practice rather than a flat bonus. The rows are deliberately
     * different: the gates climb a per-gate ladder that is worth a little at the first gate and a
     * whole second body at the eighth, while Six Paths and the perfect cloak are one big body each.
     * The cloaks that only exist to be a shell (Susanoo, kagutsuchi) are absent, and so are the eyes
     * - an eye does not make a hand faster.</p>
     *
     * <p>Two stances live outside the capability and are read from the caster's hands and flags
     * instead: Samehada's cloak (an item tag on the blade) and the Truth-Seeking form (a toggle of
     * its own). Both are checked here so a worker carries the same body the caster is wearing.</p>
     */
    private static float workBonus(Player caster, INinjaData data) {
        float bonus = 0.0f;
        int gates = data.getGateCount();
        if (gates > 0) {
            float mastery = Mastery.level(data, com.sekwah.narutoaddon.abilities.NarutoAbilities.EIGHT_GATES.getId());
            int open = Math.min(GATE_WORK_BONUS.length, Math.max(1, gates));
            float ladder = 0.0f;
            for (int i = 0; i < open; i++) {
                ladder += GATE_WORK_BONUS[i];
            }
            bonus += ladder * (GATE_BASE + GATE_GROWTH * mastery);
        }
        bonus += stance(data, LightningModeAbility.ID, 0.25f, 0.25f);
        bonus += stance(data, SixPathsModeAbility.ID, 0.40f, 0.35f);
        bonus += stance(data, GudodamaFormAbility.ID, 0.20f, 0.15f);
        bonus += stance(data, PerfectCloakAbility.ID, 0.30f, 0.30f);
        bonus += stance(data, TailedCloakAbility.ID, 0.15f, 0.15f);
        bonus += stance(data, ChakraCloakAbility.ID, 0.10f, 0.10f);
        bonus += stance(data, OtsutsukiWillAbility.ID, 0.30f, 0.20f);
        // Both seals are worn at once once the second is learned, so they stack like a ladder.
        bonus += stance(data, CurseSealOneAbility.ID, 0.10f, 0.08f);
        bonus += stance(data, CurseSealTwoAbility.ID, 0.15f, 0.12f);
        // Samehada's cloak is an item tag, not a toggle: the blade lends the body its stolen chakra.
        if (samehadaCloak(caster)) {
            bonus += 0.25f + 0.15f * Mastery.level(data, SamehadaItem.FEEDING_MASTERY);
        }
        if (data.isSageMode()) {
            bonus += 0.20f + 0.15f * Mastery.level(data, com.sekwah.narutoaddon.abilities.NarutoAbilities.SAGE_MODE.getId());
        }
        return bonus;
    }

    /** @return whether the caster is wearing Samehada's cloak on either hand. */
    private static boolean samehadaCloak(Player caster) {
        return SamehadaItem.isCloakActive(caster.getMainHandItem())
                || SamehadaItem.isCloakActive(caster.getOffhandItem());
    }

    /** One stance row: nothing while it is off, {@code base + growth * mastery} while it is up. */
    private static float stance(INinjaData data, ResourceLocation id, float base, float growth) {
        if (!ToggleState.isActive(data, id)) {
            return 0.0f;
        }
        return base + growth * Mastery.level(data, id);
    }

    /**
     * The caster's movement speed relative to their own base. Reading the attribute rather than a
     * table keeps this honest with every source at once: the Speed effect the gates and the cloaks
     * hand out, the lightning charge's own modifier, the will's pace and anything the skill tree
     * added. A caster who is not faster than their bare body gives the worker nothing.
     */
    private static float casterSpeedRatio(Player caster) {
        AttributeInstance speed = caster.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || speed.getBaseValue() <= 0.0d) {
            return 1.0f;
        }
        return (float) (speed.getValue() / speed.getBaseValue());
    }

    private static void applyMove(ShadowCloneEntity worker, float multiplier) {
        AttributeInstance speed = worker.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        if (multiplier <= 1.0001f) {
            clearMove(worker);
            return;
        }
        AttributeModifier existing = speed.getModifier(MOVE_MODIFIER_ID);
        double amount = multiplier - 1.0f;
        if (existing != null && Math.abs(existing.getAmount() - amount) < 0.001d) {
            return;
        }
        if (existing != null) {
            speed.removeModifier(MOVE_MODIFIER_ID);
        }
        speed.addTransientModifier(new AttributeModifier(MOVE_MODIFIER_ID, MOVE_MODIFIER_NAME, amount,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private static void clearMove(ShadowCloneEntity worker) {
        AttributeInstance speed = worker.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(MOVE_MODIFIER_ID) != null) {
            speed.removeModifier(MOVE_MODIFIER_ID);
        }
    }
}
