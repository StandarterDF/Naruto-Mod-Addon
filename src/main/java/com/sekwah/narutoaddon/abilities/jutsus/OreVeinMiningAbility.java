package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * The mastered form of {@link OreExcavationJutsuAbility}: a stance that follows the pickaxe instead
 * of being cast at a seam.
 *
 * <p>While it is on, every ore the caster breaks by hand takes its whole vein with it. The first
 * block is the ordinary swing - the world breaks it, the pickaxe wears, the drop falls - and the
 * rest of the connected seam is pulled out for chakra per block. That is the difference between the
 * two techniques: the older one is a spell that pays an opening price and then charges per block
 * for the one seam it reaches, this one is a
 * habit that costs nothing until a vein actually opens.</p>
 *
 * <p>The stance has no visible body of its own and is not tied to the pickaxe in hand: it stays
 * switched on when the tool is put away and starts working again when a pickaxe comes back. The
 * work is done by {@code OreVeinEvents} on the block break, and the only cost here is a trickle of
 * chakra to keep the stance alive.</p>
 */
public class OreVeinMiningAbility extends Ability implements Ability.Toggled, Ability.HoldRelease {

    /** Silent: the pickaxe is what is heard. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "ore_vein_mining");

    private static final int CHAKRA_REGEN_DELAY = 20;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // The stance stays on without a pickaxe in hand: the tool is only needed at the moment an
        // ore is actually broken (OreVeinEvents checks the held pickaxe there).
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
    }

    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The stance is synced; all the work happens on the server when a block breaks.
    }

    /** @return whether the caster is mining whole veins right now. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    @Override
    public com.sekwah.narutoaddon.abilities.Nature nature() {
        return com.sekwah.narutoaddon.abilities.Nature.EARTH;
    }
}
