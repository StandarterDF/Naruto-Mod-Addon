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
 * one-block lip without jumping, and the heaviest modes carry it over two.
 *
 * <p>The heights are the same for the caster and for their shadow clones - {@link CloneModes} asks
 * this class for the number - so a copy in a cloak moves exactly like the body it came from.</p>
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

    /** The great modes carry the body: two blocks are a stride, not a climb. */
    public static final float STEP_GREAT_MODE = 2.0f;

    /**
     * The seventh and eighth gates are the ones that open the body enough to stride two blocks; the
     * first six only take the edge off a lip.
     */
    private static final int GREAT_GATE = 7;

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
        if (gates >= GREAT_GATE
                || ToggleState.isActive(data, SixPathsModeAbility.ID)
                || ToggleState.isActive(data, PerfectCloakAbility.ID)
                || ToggleState.isActive(data, SusanooAbility.ID)
                || ToggleState.isActive(data, SusanooKagutsuchiAbility.ID)) {
            return STEP_GREAT_MODE;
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
        float wanted = (float) Math.max(0.0d, stepHeight(data) - withoutUs);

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
