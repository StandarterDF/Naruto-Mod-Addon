package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DrunkenFistAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.ForgeMod;

import java.util.UUID;

/**
 * Step assist for the stances: a body wrapped in a cloak or standing in an open gate walks over a
 * one-block lip without jumping, and the heavier stances carry it higher.
 *
 * <p>The heights are the same for the caster and for their shadow clones - {@link CloneModes} asks
 * this class for the number - so a copy in a cloak moves exactly like the body it came from.</p>
 *
 * <p>A gate is a speed stance, and a fast body stumbles on every lip it cannot stride. So the gate
 * ladder is front-loaded: any gate already clears a full block, the third gate clears a block and a
 * slab (the terraced ground a sprint catches on), and from the fourth gate the stride is two blocks
 * - the same as the great modes, a whole speed tier before them. Waiting for the seventh gate for a
 * two-block stride meant the first thing a fast body did was jump. The great modes keep two blocks
 * from the start; the seventh and eighth gates are no longer special, because the fourth already
 * reaches the same height.</p>
 *
 * <p>The player cannot use {@code setMaxUpStep}: in 1.20.1 the step height the client predicts with
 * is the {@code forge:step_height_addition} attribute, and only the attribute is synced, so a plain
 * field would leave the client at the vanilla 0.6 and rubber-band on every lip. The modifier is
 * therefore kept on the attribute for as long as the stance is up and removed the moment it is not.</p>
 */
public final class ModeStepAssist {

    /** Vanilla walking height; every bonus here is measured against it. */
    public static final float STEP_NONE = 0.6f;

    /** A cloak, a seal or a lesser gate is light enough to step over one block without breaking stride. */
    public static final float STEP_MODE = 1.0f;

    /** The third gate clears a block plus a slab: the low terraces a sprint snags on. */
    public static final float STEP_GATE_STRIDE = 1.5f;

    /** The great modes and the fourth gate on carry the body: two blocks are a stride, not a climb. */
    public static final float STEP_GREAT_MODE = 2.0f;

    /**
     * From this gate the body strides two blocks. It used to be the seventh; four is where the speed
     * of the gates turns into real ground speed, so it is also where the stride has to keep up.
     */
    private static final int STRIDE_GATE = 4;

    /** The gate before the full stride clears a block and a slab, so the climb is gradual. */
    private static final int HALF_STRIDE_GATE = 3;

    private static final UUID STEP_MODIFIER_ID =
            UUID.fromString("b7c0e2f6-1a3d-4a58-9c2e-5d6f8a1b2c3d");
    private static final String STEP_MODIFIER_NAME = "narutoaddon:mode_step";

    private ModeStepAssist() {
    }

    /** How high a body in these stances steps right now, in blocks. */
    public static float stepHeight(INinjaData data) {
        if (data == null) {
            return STEP_NONE;
        }
        int gates = data.getGateCount();
        if (gates >= STRIDE_GATE
                || ToggleState.isActive(data, SixPathsModeAbility.ID)
                || ToggleState.isActive(data, PerfectCloakAbility.ID)
                || ToggleState.isActive(data, SusanooAbility.ID)
                || ToggleState.isActive(data, SusanooKagutsuchiAbility.ID)) {
            return STEP_GREAT_MODE;
        }
        if (gates >= HALF_STRIDE_GATE) {
            return STEP_GATE_STRIDE;
        }
        if (gates > 0
                || ToggleState.isActive(data, ChakraCloakAbility.ID)
                || ToggleState.isActive(data, TailedCloakAbility.ID)
                || ToggleState.isActive(data, LightningModeAbility.ID)
                || ToggleState.isActive(data, CurseSealOneAbility.ID)
                || ToggleState.isActive(data, CurseSealTwoAbility.ID)
                || ToggleState.isActive(data, DrunkenFistAbility.ID)
                || ToggleState.isActive(data, OtsutsukiWillAbility.ID)
                || data.isSageMode()) {
            return STEP_MODE;
        }
        return STEP_NONE;
    }

    /**
     * The height for a body whose player object is at hand.
     *
     * <p>The lightning charge and the Samehada cloak each keep their own mark while they run
     * ({@link LightningModeAbility#isActive(Player)}, {@code SamehadaItem#isCloakActive} on either
     * hand). The toggle set is the normal source of truth, but a mode can be held through the base
     * mod's pipeline while the addon layer has no entry, and a body that is visibly crackling or
     * wearing a cloak should still walk over a block. Asking the marks as well makes the step follow
     * the mode rather than the bookkeeping; they are checked together and only the one-block tier
     * is added here, so no other stance is raised by this.</p>
     */
    public static float stepHeight(Player player, INinjaData data) {
        float height = stepHeight(data);
        if (player == null || height >= STEP_MODE) {
            return height;
        }
        if (LightningModeAbility.isActive(player)
                || com.sekwah.narutoaddon.item.weapons.SamehadaItem
                        .isCloakActive(player.getMainHandItem())
                || com.sekwah.narutoaddon.item.weapons.SamehadaItem
                        .isCloakActive(player.getOffhandItem())) {
            return STEP_MODE;
        }
        return height;
    }

    /**
     * One read-only line for {@code /naruto debug state}.
     *
     * <p>Step height is the one stance effect with no visual of its own: a body that climbs a lip
     * without jumping looks the same whether the bonus came from a mode, from a size change, from a
     * trinket in the pack or from a modifier that never came off. This prints the attribute as it
     * stands, the part this class owns and the height the current stances ask for, so the source is
     * visible without guessing.</p>
     */
    public static String debugLine(Player player, INinjaData data) {
        AttributeInstance step = player.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get());
        if (step == null) {
            return "step: attribute forge:step_height_addition is missing";
        }
        AttributeModifier ours = step.getModifier(STEP_MODIFIER_ID);
        double addition = step.getValue();
        double total = Math.max(0.0d, STEP_NONE + addition);
        return String.format(java.util.Locale.ROOT,
                "step: %.3f total (vanilla %.2f + attribute %.3f, ours %s, stance asks %.2f, lightning mark %s)",
                total, STEP_NONE, addition,
                ours == null ? "none" : String.format(java.util.Locale.ROOT, "%.3f", ours.getAmount()),
                stepHeight(player, data),
                LightningModeAbility.isActive(player) ? "on" : "off");
    }

    /**
     * Keeps the player's step attribute at whatever their stances allow.
     *
     * <p>The bonus is measured against the attribute as it stands without this modifier, so other
     * sources (a speed stance, a size change, another mod) are not overwritten or stacked past the
     * stance's own height: the stance sets a ceiling, it does not add on top of everything else.</p>
     */
    public static void maintain(Player player, INinjaData data) {
        AttributeInstance step = player.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get());
        if (step == null) {
            return;
        }
        AttributeModifier existing = step.getModifier(STEP_MODIFIER_ID);
        // The attribute is an *addition* to the vanilla 0.6, so the height without us is that base
        // plus everything else already on the attribute; the stance is a ceiling, not a stack.
        double withoutUs = STEP_NONE + step.getValue()
                - (existing == null ? 0.0d : existing.getAmount());
        float wanted = (float) Math.max(0.0d, stepHeight(player, data) - withoutUs);

        if (wanted < 0.001f) {
            if (existing != null) {
                step.removeModifier(STEP_MODIFIER_ID);
            }
            return;
        }
        if (existing != null && Math.abs(existing.getAmount() - wanted) < 0.001f) {
            return;
        }
        if (existing != null) {
            step.removeModifier(STEP_MODIFIER_ID);
        }
        step.addTransientModifier(new AttributeModifier(STEP_MODIFIER_ID, STEP_MODIFIER_NAME, wanted,
                AttributeModifier.Operation.ADDITION));
    }
}
