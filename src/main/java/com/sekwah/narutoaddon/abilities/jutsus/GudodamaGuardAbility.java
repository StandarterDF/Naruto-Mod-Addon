package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * The Truth-Seeking Orbs held as a plate around the body.
 *
 * <p>The stance no longer eats what is thrown at the caster: an orb is a piece of a god's own body
 * and spending one on an arrow was a poor trade. What it does instead is the defensive half of the
 * mode: the orbs lend the caster their own weight as plate (four armour at no mastery, eight at
 * full), and while the stance is held a killing blow is taken by one orb instead of the body. The
 * spent orb is the whole price of the save - and it also pauses the halo's regrowth for thirty
 * seconds, so the guard cannot be chained through a long fight.</p>
 *
 * <p>The orbs themselves are the mode's shared stock, not a charge of the stance: the mode opens
 * with none and refills one every ten seconds, so a caster who spends them on attacks leaves the
 * guard with nothing to save them with. The stance is ended by the mode closing or by its own
 * chakra upkeep running out; an empty stock does not switch it off, it only leaves the graceful
 * exit unarmed.</p>
 */
public class GudodamaGuardAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A ring of black spheres does not announce itself; the blow it saves is what is heard. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "gudodama_guard");

    /** Ticks before the caster's own regeneration resumes after paying for the ring. */
    private static final int CHAKRA_REGEN_DELAY = 10;

    /** Armour the orbs lend, at no mastery and at full mastery. */
    private static final double ARMOR_BASE = 4.0d;
    private static final double ARMOR_MAX = 8.0d;

    /** A stable id, so re-applying the plate every tick cannot stack it. */
    private static final UUID ARMOR_MODIFIER_ID = UUID.fromString("4a7c2e91-6b3d-4f58-8e21-9c5d0a7f3b67");

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!super.canStartToggle(player, ninjaData)) {
            return false;
        }
        // Raising the plate feeds the stance and the Six Paths that hold it up once. The guard
        // drains per tick, so the opening is read as mid class.
        ninjaData.addModeStrainSeconds(ID, 2.0f);
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "six_paths_mode"), 1.0f);
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.rinneganEnabled && !NarutoConfig.tenseiganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.six_paths.eye.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SixPathsModeAbility.isActive(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.six_paths_mode.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The ring drains on the shared curve (mastery is already inside it).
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
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        applyArmor(player, ninjaData);
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (player.tickCount % 2 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    8, 0.9d, 0.55d, 0.9d, 0.02d);
        }
    }

    /** Re-applied every tick, so mastery growth is applied and a lost plate comes back. */
    private static void applyArmor(Player player, INinjaData ninjaData) {
        AttributeInstance armor = player.getAttribute(Attributes.ARMOR);
        if (armor == null) {
            return;
        }
        double amount = Mastery.scaled(ninjaData, ID, (float) ARMOR_BASE, (float) ARMOR_MAX);
        AttributeModifier existing = armor.getModifier(ARMOR_MODIFIER_ID);
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1.0E-6d) {
            return;
        }
        if (existing != null) {
            armor.removeModifier(ARMOR_MODIFIER_ID);
        }
        armor.addTransientModifier(new AttributeModifier(ARMOR_MODIFIER_ID, "narutoaddon:gudodama_guard",
                amount, AttributeModifier.Operation.ADDITION));
    }

    /** The guard is mastered by the time it is held, so the tick credit is paid from the upkeep. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The plate is synced from the server; there is nothing to hold on the client.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        AttributeInstance armor = player.getAttribute(Attributes.ARMOR);
        if (armor != null) {
            armor.removeModifier(ARMOR_MODIFIER_ID);
        }
    }

    /** @return whether the guard stance is up, asked by the death save in {@code SixPathsEvents}. */
    public static boolean isActive(INinjaData ninjaData) {
        return ninjaData != null && ToggleState.isActive(ninjaData, ID);
    }

    /** @return whether the guard stance is up for this caster. */
    public static boolean isActive(Player player) {
        if (player == null) {
            return false;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return isActive(ninjaData);
    }
}
