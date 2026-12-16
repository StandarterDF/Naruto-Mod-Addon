package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/**
 * The far sight: a held stance that pulls the world closer, registered as its own technique
 * ({@code NarutoAbilities.BYAKUGAN_FARSIGHT}).
 *
 * <p>It is castable on its own: a channelled stance paid tick by tick in {@link #handleCost}, gated
 * on the Byakugan being learned, with an upkeep row in ModeResourceCurve. The eye only has to be
 * known, not open - reading far away is the Byakugan's use, not another eye.</p>
 */
public class ByakuganFarsightAbility extends Ability implements Ability.Channeled, Ability.HandleEnded {

    /** An eye that only looks is quiet. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "byakugan_farsight");

    /** Chakra burnt for every tick the view is pulled in. */
    private static final float CHAKRA_PER_TICK = 0.1f;

    /** Chakra burnt for every tick at full mastery. */
    private static final float CHAKRA_PER_TICK_MAX = 0.07f;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** How often the faint ring around the head is drawn while the stance is up, in ticks. */
    private static final int AURA_INTERVAL = 8;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.byakuganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.byakugan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // Reading far away is still reading with the Byakugan, so the eye has to be known first. The
        // stance itself does not need the eye open; it is the eye's use, not another eye.
        if (!AbilityUnlocks.isUnlocked(ninjaData, ByakuganAbility.ID)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.byakugan.notlearned",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = Mastery.scaled(ninjaData, this, CHAKRA_PER_TICK, CHAKRA_PER_TICK_MAX);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        // The opening tick of the reading feeds the eye once; the upkeep ticks that follow are not.
        if (chargeAmount == 0) {
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "byakugan"), 0.5f);
        }
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // The far sight leaves no mark on the world; the channel's upkeep is paid in handleCost.
        if (player.level() instanceof ServerLevel level && player.tickCount % AURA_INTERVAL == 0) {
            level.sendParticles(ParticleTypes.END_ROD, player.getX(),
                    player.getY() + player.getBbHeight() * 0.92d, player.getZ(),
                    1, 0.12d, 0.04d, 0.12d, 0.002d);
        }
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        // Mastery is earned by holding the view, not by flicking it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
    }

    /**
     * A stance is mastered by holding it, so the credit is paid per active tick from
     * {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /**
     * A channelled technique is mastered by holding it, which {@link #handleChannelling} already
     * paid for, so a tap is not a cast.
     */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        // The stance gave the body nothing, so there is nothing to hand back when it ends.
    }
}
