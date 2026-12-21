package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.events.GreatRegenerationEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Great Regeneration: a long hold (or a Shift toggle) drains the chakra pool into an unlimited
 * reserve, and a tap spends that reserve to mend the body at a steady, powerful rate while the
 * body swells far past its normal limits. The bank survives between holds and relogs, and only
 * runs dry on its own when the caster releases it.
 */
public class GreatRegenerationAbility extends Ability
        implements Ability.Channeled, Ability.Cooldown, Ability.ShiftCast {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "great_regeneration");

    /** Persistent-data key for the Shift-toggled automatic bank without holding. */
    public static final String AUTO_TAG = "narutoaddon:great_regen_auto";

    /** Chakra taken from the pool each held/toggled tick: 1/tick = 20/s. */
    public static final float POOL_COST_PER_TICK = 1.0f;

    /** Reserve chakra added per tick: kept at the old 0.5/tick (10/s) rate. */
    public static final float BANK_PER_TICK = 0.5f;

    /**
     * Reserve chakra released per tick during the healing phase: 10/tick = 200/s. A full 20-second
     * accumulation (20 s * 10/s = 200 chakra) therefore funds exactly one second of release.
     */
    public static final float RELEASE_PER_TICK = 10.0f;

    /** Health restored per point of released chakra: 2 health per 10 chakra (40 HP/s at 10/tick). */
    public static final float HEALTH_PER_CHAKRA = 0.2f;

    /** Raw ten-minute cooldown started when the bank runs dry; no discount shortens it. */
    public static final int COOLDOWN_TICKS = 12000;

    public static boolean isAutoBankEnabled(Player player) {
        return player.getPersistentData().getBoolean(AUTO_TAG);
    }

    public static void setAutoBankEnabled(Player player, boolean enabled) {
        if (enabled) {
            player.getPersistentData().putBoolean(AUTO_TAG, true);
        } else {
            player.getPersistentData().remove(AUTO_TAG);
        }
    }

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean logInChat() {
        return false;
    }

    @Override
    public boolean canActivateBelowMinCharge() {
        return true;
    }

    @Override
    public boolean canStartChannel(Player player, INinjaData ninjaData) {
        if (ninjaData.isGreatRegenActive()) {
            failActive(player, ninjaData);
            return false;
        }
        if (isAutoBankEnabled(player)) {
            failAutoActive(player, ninjaData);
            return false;
        }
        // The cooldown only gates the release tap (checked in handleCost); opening an accumulation
        // hold must stay possible while the bank is dry, so the base cooldown check is skipped here.
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (ninjaData.isGreatRegenActive()) {
            if (chargeAmount <= 0) {
                failActive(player, ninjaData);
            }
            return false;
        }
        if (chargeAmount < 0) {
            // A tap is the release arm. It only needs a bank to spend and no running cooldown.
            if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
                return false;
            }
            if (ninjaData.getGreatRegenBuffer() <= 0.0f) {
                player.displayClientMessage(Component.translatable("jutsu.fail.great_regeneration.empty",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
                return false;
            }
            return true;
        }
        if (isAutoBankEnabled(player)) {
            if (chargeAmount <= 0) {
                failAutoActive(player, ninjaData);
            }
            return false;
        }
        // Holding only banks while the pool still has something to give, so running dry simply
        // stops the accumulation instead of turning the hold into a release. The cooldown does not
        // block accumulation: it only gates the release tap above.
        return true;
    }

    @Override
    public void castWithShift(Player player, boolean shift) {
        if (!shift || player.level().isClientSide) {
            return;
        }
        if (isAutoBankEnabled(player)) {
            setAutoBankEnabled(player, false);
            sendAutoMessage(player, null, "jutsu.great_regeneration.auto_off", ChatFormatting.AQUA);
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        if (ninjaData.isGreatRegenActive()) {
            failActive(player, ninjaData);
            return;
        }
        // The Shift toggle only starts/keeps accumulation, so a running cooldown does not block it.
        setAutoBankEnabled(player, true);
        sendAutoMessage(player, ninjaData, "jutsu.great_regeneration.auto_on", ChatFormatting.GREEN);
        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.5f, 1.3f);
            level.sendParticles(ParticleTypes.ENCHANT, player.getX(),
                    player.getY() + player.getBbHeight() * 0.55d, player.getZ(),
                    10, 0.5d, 0.5d, 0.5d, 0.02d);
        }
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (isAutoBankEnabled(player)) {
            return;
        }
        bankChakra(player, ninjaData, ticksChanneled);
    }

    /** Runs every server tick while the Shift auto-bank toggle is on. */
    public void tickAutoBank(Player player, INinjaData ninjaData) {
        if (!isAutoBankEnabled(player) || ninjaData.isGreatRegenActive()) {
            return;
        }
        if (!player.isAlive()) {
            setAutoBankEnabled(player, false);
            return;
        }
        bankChakra(player, ninjaData, player.tickCount);
    }

    private void bankChakra(Player player, INinjaData ninjaData, int animationTick) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        float before = ninjaData.getActualChakra();
        if (before >= POOL_COST_PER_TICK) {
            ninjaData.useChakra(POOL_COST_PER_TICK, 20);
            // Bank at the old rate regardless of the larger pool cost, and only bank what the pool
            // actually paid: the Hundred Strength Seal's free-cast window suspends the deduction,
            // and turning that into a permanent reserve would be free chakra.
            float spent = Math.max(0.0f, before - ninjaData.getActualChakra());
            if (spent > 0.0f) {
                float banked = spent * (BANK_PER_TICK / POOL_COST_PER_TICK);
                ninjaData.setGreatRegenBuffer(ninjaData.getGreatRegenBuffer() + banked);
                this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
            }
        }
        if (animationTick % 4 == 0) {
            double angle = animationTick * 0.45d;
            double radius = 0.8d;
            level.sendParticles(ParticleTypes.ENCHANT,
                    player.getX() + Math.cos(angle) * radius,
                    player.getY() + player.getBbHeight() * 0.55d,
                    player.getZ() + Math.sin(angle) * radius,
                    2, 0.1d, 0.2d, 0.1d, 0.02d);
        }
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // STOP (ticksActive >= 0) closes an accumulation hold; MIN_ACTIVATE (-1) is the tap that
        // releases the whole bank.
        if (ticksActive >= 0) {
            return;
        }
        if (ninjaData.isGreatRegenActive() || ninjaData.getGreatRegenBuffer() <= 0.0f) {
            return;
        }
        // Releasing the bank ends a Shift auto-bank so the reserve cannot be refilled mid-heal.
        setAutoBankEnabled(player, false);
        ninjaData.setGreatRegenActive(true);
        GreatRegenerationEvents.applyHealthModifier(player, this.masteryLevel(ninjaData));
        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.6f, 1.4f);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    24, 0.5d, 0.7d, 0.5d, 0.05d);
        }
    }

    private void failActive(Player player, INinjaData ninjaData) {
        player.displayClientMessage(Component.translatable("jutsu.fail.great_regeneration.active",
                Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.RED), true);
    }

    private void failAutoActive(Player player, INinjaData ninjaData) {
        player.displayClientMessage(Component.translatable("jutsu.fail.great_regeneration.auto_active",
                Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.RED), true);
    }

    private void sendAutoMessage(Player player, INinjaData ninjaData, String key, ChatFormatting color) {
        MutableComponent name = ninjaData == null
                ? Component.translatable("narutoaddon:great_regeneration")
                : Component.translatable(this.getTranslationKey(ninjaData));
        player.displayClientMessage(Component.translatable(key,
                name.withStyle(ChatFormatting.YELLOW)).withStyle(color), true);
    }

    /** Mastery is earned while channelling the bank in, not per press. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public int getCooldown() {
        return COOLDOWN_TICKS;
    }

    /**
     * Raw ten minutes: neither mastery, Six Paths mode nor the skill tree's cooldown nodes
     * shorten this wait.
     */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        ninjaData.getCooldownEvents().put(translationKey, new CooldownTickEvent(COOLDOWN_TICKS));
    }
}
