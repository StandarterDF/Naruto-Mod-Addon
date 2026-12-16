package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeFlight;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/**
 * The Senrigan's levitation: chakra held under the caster so an eye-wielder is not nailed to the
 * ground.
 *
 * <p>Every Doujutsu technique until now was a way of seeing or a way of striking, with no way to
 * move through the air; this is the missing half. While the stance is up the caster can fly, and it
 * is paid for by the tick like any other eye power. It needs the <b>Senrigan</b> open: the flight is
 * a trick of that eye, not a property of any bloodline, so it is taught on the Senrigan board where
 * the eye's utility lives.</p>
 *
 * <p>The flight state the caster started with is written onto them and put back when the stance
 * ends, so a creative caster keeps their wings and a survival one does not keep them either. The
 * same rule as {@link KamuiPhaseAbility}: a stance must leave the body exactly as it found it.</p>
 */
public class SenriganFlightAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "senrigan_flight");

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** Legacy per-mode snapshot tag; only read once so old saves cannot keep flight behind. */
    private static final String FLIGHT_TAG = "narutomod:senriganFlight";

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!super.canStartToggle(player, ninjaData)) {
            return false;
        }
        // Switching flight on feeds the stance and the eye that wears it once. The stance drains per
        // tick while airborne, so the opening is read as mid class.
        ninjaData.addModeStrainSeconds(ID, 2.0f);
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "senrigan"), 1.0f);
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.senriganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The eye only pays while it is actually holding the body up. Standing on the ground with
        // the stance switched on is free, and so is every other way of not flying: jumping, falling,
        // swimming, levitation from a potion. Only the vanilla flight flag being on *and* the body
        // being off the ground counts as levitation, which also covers the creative-like case of
        // hovering with flight engaged right above a block. Charging for "flying" while the caster
        // merely rests on the ground would drain the bar for nothing.
        if (!isHoldingUp(player)) {
            return true;
        }
        // The eye drains on the shared curve (mastery is already inside it), and only while it is
        // actually holding the body up - the free-when-grounded rule above stays.
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility.isActive(ninjaData)) {
            ninjaData.getToggleAbilityData().removeAbilityEndedSilently(player, ninjaData, this);
            return;
        }
        // Mastery is earned by holding the body up, not by flicking the stance on while standing
        // on the ground or while falling past it.
        if (isHoldingUp(player)) {
            this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        }
        // The eye lends wings like creative: mayfly is kept on, and the client toggles flying on a
        // double jump on its own. Sneaking lands again.
        if (player.isShiftKeyDown()) {
            release(player);
        } else {
            grantFlight(player);
        }
        if (player.level() instanceof ServerLevel level && player.tickCount % 5 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, player.getX(),
                    player.getY() + 0.1d, player.getZ(),
                    1, 0.2d, 0.05d, 0.2d, 0.005d);
        }
    }

    /**
     * A stance is mastered by holding it, not by switching it on, so the credit is paid per active
     * tick from {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // Only the state is synced; the abilities themselves are server-authoritative.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        release(player);
    }

    /** @return whether the caster is being held up by the eye right now. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    /**
     * Whether the eye is actually carrying the body: flight mode is engaged <em>and</em> the feet are
     * off the ground. Both halves matter. The vanilla flag alone stays on while a creative-like body
     * rests right on top of a block, and "standing on the ground" alone would start charging a
     * caster who merely jumped or stepped off a ledge without any flight at all.
     *
     * <p>Everything that is not levitation is free: walking, jumping, falling, swimming, potion
     * levitation, and hovering with the stance on but the flight flag off.</p>
     */
    public static boolean isHoldingUp(Player player) {
        return player != null && player.getAbilities().flying && !player.onGround();
    }

    /**
     * Hands the caster their wings through the shared ledger.
     *
     * <p>Only {@code mayfly} is lent, never the {@code flying} flag: the client raises and drops
     * flight itself on a double jump, the same way creative flight works.</p>
     */
    private static void grantFlight(Player player) {
        ModeFlight.lend(player, "senrigan_flight");
    }

    /**
     * Puts the flight state back through the shared ledger. Safe to call when nothing is being held
     * up, and it also drops the snapshot older builds wrote.
     */
    public static void release(Player player) {
        ModeFlight.withdraw(player, "senrigan_flight");
        ModeFlight.dropLegacy(player, FLIGHT_TAG);
    }

    /**
     * Called when a caster dies: the toggle set is copied onto the new player, so the stance has to
     * be taken out of it or a respawned caster would still be marked as flying without paying.
     */
    public static void clearOnDeath(Player player, INinjaData ninjaData) {
        release(player);
        ninjaData.getToggleAbilityData().removeAbility(ID);
    }
}
