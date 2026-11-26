package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

/**
 * The gate stance written where the mode line already is: one short rank line under it while a
 * gate is open, and a separate recovery line while the body is still paying for an earlier hold.
 *
 * <p>The gates are the one mode a caster cannot read off their own body, so the rank is drawn as a
 * label alone - {@code Gates VIII}. The lore name of the individual gate, the count out of eight
 * and the current health drain are deliberately left out (gates-rework.md §4.3): the sound and
 * particles already grow with the drain, and a number would invite the caster to count seconds
 * instead of watching their health. The eighth line is red, because at eight it is an irreversible
 * stance whose self-drain will close the gates at the 1 HP safety floor.</p>
 *
 * <p>The count is read from the synced capability first. Only a client that never receives that
 * field falls back to the effects on the body - the three hidden effects the technique refreshes
 * in lock step, which agree on one rank only when they are the gates' own. The recovery line is
 * kept apart from the mode HUD's strain and rest: gate strain cools on its own time constant after
 * the gates close, and folding it into the mode numbers would make a gate caster read the wrong
 * clock.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GateCounterOverlay {

    /** The same left edge as the mode line, see {@code ModeHudOverlay}. */
    private static final int X = 8;

    /** One line below the mode line, which starts at the top row of the HUD. */
    private static final int Y = 8 + 12;

    private static final int LINE_HEIGHT = 12;

    private static final int LABEL_COLOUR = 0xFFF2F2F2;

    /** The eighth gate can never be sealed again, so the line turns the colour of a warning. */
    private static final int FINAL_GATE_COLOUR = 0xFFFF5555;

    /** The rank alone, in the same shape the language files use for every other HUD line. */
    private static final String LABEL_KEY = "naruto.gui.gates";

    /** Gate strain and the rested window get their own keys, not the mode HUD's ones. */
    private static final String STRAIN_KEY = "naruto.gui.gates.strain";
    private static final String REST_KEY = "naruto.gui.gates.rest";

    /** How the open gates are counted out, so the line reads as a rank rather than a number. */
    private static final String[] ROMAN = {
            "", "I", "II", "III", "IV", "V", "VI", "VII", "VIII"
    };

    private GateCounterOverlay() {
    }

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null || minecraft.options.hideGui) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }

        int y = Y;
        int gates = gatesOpen(player, ninjaData);
        if (gates > 0) {
            Component line = Component.translatable(LABEL_KEY, ROMAN[gates]);
            int colour = gates >= EightGatesAbility.MAX_GATES ? FINAL_GATE_COLOUR : LABEL_COLOUR;
            event.getGuiGraphics().drawString(minecraft.font, line, X, y, colour, true);
            y += LINE_HEIGHT;
        }

        // The recovery clock outlives the stance: after the gates close the strain keeps cooling
        // and the rested window keeps running. Both come from their own synced fields, never from
        // the mode strain the mode HUD reads.
        float strain = Math.max(0.0f, ninjaData.getGateStrainSeconds());
        if (strain > 0.0f) {
            event.getGuiGraphics().drawString(minecraft.font,
                    Component.translatable(STRAIN_KEY, oneDecimal(strain)),
                    X, y, LABEL_COLOUR, true);
            y += LINE_HEIGHT;
        }
        int rested = Math.max(0, ninjaData.getRestedTimer());
        if (rested > 0) {
            event.getGuiGraphics().drawString(minecraft.font,
                    Component.translatable(REST_KEY, rested / 20),
                    X, y, LABEL_COLOUR, true);
        }
    }

    /** One decimal keeps the residual seconds readable without a tail of float artifacts. */
    private static String oneDecimal(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    /**
     * How many gates are open, as the client can tell.
     *
     * <p>The synced counter is preferred, since it is the number the server is actually draining
     * from. Only a client that does not receive it reads the body instead, and that read is strict:
     * only when all three gate effects agree on the same rank is it believed, so a stray speed or
     * resistance buff from somewhere else hides the line rather than making it lie.</p>
     */
    private static int gatesOpen(Player player, INinjaData ninjaData) {
        int counted = ninjaData.getGateCount();
        if (counted > 0) {
            return Math.min(counted, EightGatesAbility.MAX_GATES);
        }
        return gatesFromBody(player, ninjaData);
    }

    /**
     * The gates as the body shows them. {@code EightGatesAbility#maintain} rewrites speed, jump
     * and resistance from the same number; strength is not applied by the gates at all, so it
     * cannot be part of the read. Sage mode hands out the same effects at low mastery with exactly
     * one gate of amplifier, so a sage caster is never read as having a gate open.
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
        // The speed amplifier is the rank: the other two cap out at III, so only speed separates
        // the higher gates. All three must still agree with the pattern maintain writes.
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
