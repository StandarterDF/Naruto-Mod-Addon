package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.MindTransferProjectileEntity;
import com.sekwah.narutoaddon.skills.Skill;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * The Yamanaka mind transfer: the caster throws their mind at a body and, if it lands, wears it.
 *
 * <p>The technique is a charge rather than a stance. The seal is held (or tapped for a snapshot),
 * and on release a pulse of chakra flies straight ahead at a constant speed - slow enough to be
 * side-stepped, so hitting with it is a read rather than a formality. A living body that is not on
 * the caster's side becomes the new body; a wall, an ally or a wasted shot snaps the mind back with
 * a few seconds of blindness and a shorter cooldown.</p>
 *
 * <p>The hold itself lives in {@link MindTransferManager}: the caster is free to move the worn body
 * (or to just stand in it until the target's will throws them out), and no channel state is involved
 * - which is what used to let another channel overwrite the transfer and strand the body.</p>
 */
public class MindTransferAbility extends Ability implements Ability.Channeled, Ability.Cooldown {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "mind_transfer");

    private static final float COST = 35.0f;

    private static final int COOLDOWN = 600;

    /** Debuff left by a missed shot, shortening from fifty ticks to thirty with mastery. */
    private static final int MISS_DEBUFF_TICKS = 50;

    /** Mastery may stretch a successful control to thirty per cent longer, not the usual fifty. */
    private static final float CONTROL_MASTERY_BONUS = 0.3f;

    /** Base hold against a body as healthy as the caster, before mastery and bonuses. */
    private static final int BASE_TICKS = 120;

    /** Even a boss body gives way for a moment before bonuses. */
    private static final int MIN_TICKS = 30;

    /** Hard ceiling so a frail body cannot be worn indefinitely. */
    private static final int MAX_TICKS = 2400;

    /** How steeply the caster-to-body health ratio bends the hold (ratio ^ 0.75). */
    private static final double HEALTH_RATIO_EXPONENT = 0.75d;

    /** Chakra pool where the chakra stretch starts, and the pool that reaches its cap. */
    private static final float CHAKRA_BASE = 25.0f;
    private static final float CHAKRA_REFERENCE = 1000.0f;

    /** A full chakra pool stretches the hold by thirty per cent; full tree by twenty-five. */
    private static final float CHAKRA_DURATION_BONUS = 0.30f;
    private static final float NODE_DURATION_BONUS = 0.25f;

    /**
     * How long this body can be worn, before mastery: the caster's max health against the body's
     * max health, stretched by the caster's chakra pool and the number of purchased tree nodes.
     */
    public static int controlTicks(INinjaData ninjaData, float targetMaxHealth, float casterMaxHealth) {
        float target = Math.max(1.0f, targetMaxHealth);
        float caster = Math.max(1.0f, casterMaxHealth);
        double ratio = caster / target;
        int baseTicks = (int) Math.round(Mth.clamp(
                BASE_TICKS * Math.pow(ratio, HEALTH_RATIO_EXPONENT), MIN_TICKS, MAX_TICKS));
        int ticks = Math.round(baseTicks * chakraDurationFactor(ninjaData) * nodeDurationFactor(ninjaData));
        return Mth.clamp(scaledControlTicks(ninjaData, ticks), MIN_TICKS, MAX_TICKS);
    }

    /** Chakra pool stretches the hold logarithmically from x1 at the minimum pool to x1.3 at 1000. */
    private static float chakraDurationFactor(INinjaData ninjaData) {
        if (ninjaData == null) {
            return 1.0f;
        }
        float pool = Math.max(CHAKRA_BASE, ninjaData.getMaxChakra());
        double progress = Math.log(pool / CHAKRA_BASE) / Math.log(CHAKRA_REFERENCE / CHAKRA_BASE);
        return 1.0f + CHAKRA_DURATION_BONUS * (float) Mth.clamp(progress, 0.0d, 1.0d);
    }

    /** Every purchased tree node adds a little, with a square-root curve up to x1.25 for the whole tree. */
    private static float nodeDurationFactor(INinjaData ninjaData) {
        if (ninjaData == null || ninjaData.getSkillData() == null) {
            return 1.0f;
        }
        int total = Math.max(1, Skill.all().size());
        int unlocked = ninjaData.getSkillData().getUnlocked().size();
        double progress = Math.sqrt(Mth.clamp((double) unlocked / total, 0.0d, 1.0d));
        return 1.0f + NODE_DURATION_BONUS * (float) progress;
    }

    /** @return a body-resistant control duration stretched by this caster's mastery. */
    public static int scaledControlTicks(INinjaData ninjaData, int baseTicks) {
        return Math.round(Mastery.scaled(ninjaData, ID, baseTicks,
                baseTicks * (1.0f + CONTROL_MASTERY_BONUS)));
    }

    /** @return the blindness and slow left by a missed shot. */
    public static int missDebuffTicks(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, MISS_DEBUFF_TICKS, 30);
    }

    /** A mind leaving its body is a quiet thing; only the body it leaves behind is worth noticing. */
    @Override
    public int noiseRadius() {
        return 8;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /** A tap throws the mind too: the hold is only there to line the shot up. */
    @Override
    public boolean canActivateBelowMinCharge() {
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // A second cast while wearing a body is the way back out.
        if (MindTransferManager.isControlling(player)) {
            if (chargeAmount <= 0) {
                MindTransferManager.end(player.getUUID());
                // The press must not leave a charge running behind it.
                ChannelEnd.end(player, ninjaData);
            }
            return false;
        }
        if (chargeAmount < 0) {
            if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
                return false;
            }
            float cost = this.masteryCost(ninjaData, COST);
            if (ninjaData.getChakra() < cost) {
                player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
                return false;
            }
            return true;
        }
        if (chargeAmount == 0 && this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        // Aiming is free: the shot is what costs chakra, see performServer.
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (MindTransferManager.isControlling(player)) {
            MindTransferManager.end(player.getUUID());
            return;
        }
        if (!(player.level() instanceof ServerLevel)) {
            return;
        }
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            ChannelEnd.markSilent(player);
            return;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            ChannelEnd.markSilent(player);
            return;
        }
        ninjaData.useChakra(cost, 20);
        player.level().addFreshEntity(MindTransferProjectileEntity.launch(player, MindTransferProjectileEntity.SPEED));
        this.emitNoise(player);
    }
}
