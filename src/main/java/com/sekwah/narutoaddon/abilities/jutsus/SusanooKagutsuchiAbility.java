package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * The second stage of the Susanoo: the same ribcage, pulled over with the black flame.
 *
 * <p>It is not a separate construct and not a second key: it is opened by pressing the Susanoo combo
 * again while the ribs are up, the way the second curse seal is deepened out of the first. While it
 * is worn the cage is black fire, and the fire answers for the caster - anyone who lands a blow on
 * the body inside is set alight with Amaterasu, and every blow the caster lands with any weapon does
 * the same to what it touches.</p>
 *
 * <p>The stage lives only while the ribs under it do: {@link #handleCost} refuses to keep paying if
 * the first stage is gone, so a burnout, a death or a switch of body mode takes both away together.
 * The ignition itself is enforced in {@code SharinganAdvancedEvents}, where the rest of the eye's
 * consequences live.</p>
 */
public class SusanooKagutsuchiAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A cloak of black fire is heard the way a bonfire is. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "susanoo_kagutsuchi");

    /** Game time at which the black cage stops burning; refreshed every active tick. */
    public static final String UNTIL_TAG = "narutomod:susanoo_kagutsuchi_until";

    /** Chakra paid to pull the flame over the ribs, one time, before mastery. */
    private static final float OPEN_COST = 25.0f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** How far ahead the mark is kept while the stage is worn. */
    private static final int MARK_GRACE = 2;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }


    /**
     * Refuses the start before the stage joins the set when the bare ribs are not up. Without this
     * the flame would sit in the toggle set for one tick and then fall off again.
     */
    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!SusanooAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.susanoo_kagutsuchi.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!SusanooAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.susanoo_kagutsuchi.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= player.level().getGameTime();
        // The opening is a one-off price; the worn stage drains on the shared curve (mastery is
        // already inside it), the same split the ribs under it use.
        float cost = opening ? this.masteryCost(ninjaData, OPEN_COST)
                : ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, opening ? CHAKRA_REGEN_DELAY : 0);
        if (opening) {
            // The black cage is opened over the ribs once: full share to this stage, half to the
            // Susanoo it is worn over (the stage requires Susanoo, so the parent is the ribs, not
            // the eye). The opening price is 25, which the strain scale reads as small.
            ninjaData.addModeStrainSeconds(ID, 0.5f);
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "susanoo"), 0.25f);
        }
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // The stage is mastered by wearing it, like the ribs under it.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        long now = player.level().getGameTime();
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= now;
        player.getPersistentData().putLong(UNTIL_TAG, now + MARK_GRACE);

        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (opening) {
            level.playSound(null, player, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.9f, 0.7f);
        }
    }

    /** @return whether the black cage is up on this caster. */
    public static boolean isActive(INinjaData ninjaData) {
        return ninjaData != null && ToggleState.isActive(ninjaData, ID);
    }

    /** A stance is mastered by the time it is worn, so the credit is paid per tick above. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // Only server-side marks; the aura is drawn from the shared mode shell on the client.
    }

    /** Letting go of the first stage's mark is what ends this one as well. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        player.getPersistentData().remove(UNTIL_TAG);
    }
}
