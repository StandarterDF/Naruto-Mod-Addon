package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/**
 * The gate stance as one label for the mode line: {@code Gates VIII} while any gate is open.
 *
 * <p>The gates are the one mode a caster cannot read off their own body, so the rank is written
 * where the other stance labels are. The lore name of the individual gate, the count out of eight and
 * the current health drain are deliberately left out (gates-rework.md §4.3): the sound and the
 * particles already grow with the drain, and a number would invite the caster to count seconds
 * instead of watching their health. The eighth rank is red, because at eight it is an irreversible
 * stance whose self-drain will close the gates at the 1 HP safety floor.</p>
 *
 * <p>This used to be an overlay of its own with three lines at fixed rows, which both duplicated the
 * mode line's strain/rest numbers and collided with it as soon as the mode list grew past one line.
 * {@link ModeHudOverlay} now owns the whole top-left block and asks here for the one label.</p>
 */
public final class GateCounterOverlay {

    /** How the open gates are counted out, so the label reads as a rank rather than a number. */
    private static final String[] ROMAN = {
            "", "I", "II", "III", "IV", "V", "VI", "VII", "VIII"
    };

    /** The rank alone, in the same shape the language files use for every other HUD line. */
    private static final String LABEL_KEY = "naruto.gui.gates";

    private GateCounterOverlay() {
    }

    /** @return the rank label for the top-left block, or null when no gate is open. */
    public static Component line(Player player, INinjaData ninjaData) {
        if (player == null || ninjaData == null) {
            return null;
        }
        int gates = gatesOpen(player, ninjaData);
        if (gates <= 0) {
            return null;
        }
        MutableComponent line = Component.translatable(LABEL_KEY, ROMAN[gates]);
        if (gates >= EightGatesAbility.MAX_GATES) {
            line.withStyle(ChatFormatting.RED);
        }
        return line;
    }

    /**
     * How many gates are open, as the client can tell.
     *
     * <p>The synced counter is preferred, since it is the number the server is actually draining
     * from. Only a client that does not receive it reads the body instead, and that read is strict:
     * only when all three gate effects agree on the same rank is it believed, so a stray speed or
     * resistance buff from somewhere else hides the line rather than making it lie.</p>
     */
    static int gatesOpen(Player player, INinjaData ninjaData) {
        int counted = ninjaData.getGateCount();
        if (counted > 0) {
            return Math.min(counted, EightGatesAbility.MAX_GATES);
        }
        return gatesFromBody(player, ninjaData);
    }

    /**
     * The gates as the body shows them. {@code EightGatesAbility#maintain} rewrites speed, jump
     * and resistance from the same number; strength is not applied by the gates at all, so it
     * cannot be part of the read. Sage mode hands out speed with amplifier 0 until mastery grows,
     * and the read returns 0 for a sage before any effect is compared, so a sage caster is never
     * read as having a gate open.
     */
    private static int gatesFromBody(Player player, INinjaData ninjaData) {
        if (ninjaData.isSageMode()) {
            return 0;
        }
        MobEffectInstance speed = player.getEffect(MobEffects.MOVEMENT_SPEED);
        MobEffectInstance jump = player.getEffect(MobEffects.JUMP);
        MobEffectInstance resistance = player.getEffect(MobEffects.DAMAGE_RESISTANCE);
        if (!isGateEffect(speed) || !isGateEffect(jump) || !isGateEffect(resistance)) {
            return 0;
        }
        // The speed amplifier is the rank: the other two cap out at amplifier 3 (rank IV), so
        // only speed separates the higher gates. All three must still agree with the pattern
        // maintain writes.
        int gates = speed.getAmplifier() + 1;
        if (gates < 1 || gates > EightGatesAbility.MAX_GATES
                || jump.getAmplifier() != Math.min(gates - 1, 3)
                || resistance.getAmplifier() != Math.min(3, gates - 1)) {
            return 0;
        }
        return gates;
    }

    /**
     * The gates' effects are applied non-ambient and invisible: no swirl in the world and no
     * beacon glow. A beacon or a bottle of the same kind is ambient or visible and belongs to
     * somebody else, so it cannot be mistaken for a gate.
     */
    private static boolean isGateEffect(MobEffectInstance effect) {
        return effect != null && !effect.isAmbient() && !effect.isVisible();
    }
}
