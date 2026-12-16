package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Izanagi: the eye spending itself to say that a moment did not happen.
 *
 * <p>Every other Sharingan technique acts on somebody else's mind. This one acts on the caster's
 * own death: the cast hangs a mark on the caster with no timer on it, and the next blow that would
 * finish them simply does not land, whenever it comes - even ten minutes later. The body is left
 * standing with a little less than half of itself - hurt, but alive. The price is not chakra alone.
 * Closing the eye on a moment that has already happened burns it out: the Sharingan slams shut and
 * stays shut for ten minutes, five when mastered, and the caster walks away blind for forty-five
 * seconds at first, down to twenty-two and a half when mastered. That blindness cannot be shaken
 * off - milk, Kai and commands are re-applied over - and only death ends it early.</p>
 *
 * <p>The mark is a flag in the caster's persistent data rather than a stored reference to the blow
 * that has not happened yet, so it survives a relog and cannot outlive the world it was written in.
 * {@code SharinganIllusionEvents} is the half that reads it and spends it; the cast only writes the
 * promise and shows the eye turning.</p>
 */
public class IzanagiAbility extends Ability implements Ability.Cooldown {

    /** The moment being rewritten belongs to the caster alone: the world hears nothing. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "izanagi");

    /** Persistent-data flag: the eye holds one rewritten moment, with no timer on it. */
    public static final String ARMED_TAG = "narutomod:izanagi_armed";

    /**
     * Game time until which a body that just had a killing blow rewritten cannot be hurt at all.
     * This is the shield that follows the rewrite, not the blindness price ({@link #BLIND_TICKS}):
     * the two are separate marks with separate timers.
     */
    public static final String INVULNERABLE_UNTIL_TAG = "narutomod:izanagi_invulnerable_until";

    /** Thirty seconds of full immunity after a killing blow is refused. */
    public static final int INVULNERABLE_TICKS = 600;

    /**
     * Game time until which the Sharingan that paid for the rewrite cannot be opened at all.
     * Ten minutes at zero mastery, five when the eye is mastered: the rewrite burns the eye out,
     * it is not merely tired.
     */
    public static final String SHARINGAN_LOCK_UNTIL_TAG = "narutomod:izanagi_sharingan_lock_until";

    /**
     * Game time until which the caster stays blind whatever they do. The blindness is re-applied
     * every tick while this mark lives, so no milk bucket, Kai or command can end it early.
     */
    public static final String BLIND_UNTIL_TAG = "narutomod:izanagi_blind_until";

    /** What it costs and how long before the eye can hold another moment. */
    private static final float COST = 120.0f;

    /** Five minutes at zero mastery, three minutes when the eye is mastered, before the tree's share. */
    private static final int COOLDOWN_START = 6000;
    private static final int COOLDOWN_MASTERED = 3600;

    /** Ten minutes at zero mastery, five when mastered, before the Sharingan can be opened again. */
    private static final int SHARINGAN_LOCK_START = 12000;
    private static final int SHARINGAN_LOCK_MASTERED = 6000;

    /** Forty-five seconds of blindness at zero mastery, down to twenty-two and a half when mastered. */
    public static final int BLIND_TICKS = 900;

    /** @return the blindness paid for spending Izanagi at this caster's current mastery. */
    public static int blindTicks(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, BLIND_TICKS, BLIND_TICKS / 2);
    }

    /** @return how long the Sharingan stays burnt out after this caster spends Izanagi. */
    public static int sharinganLockoutTicks(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, SHARINGAN_LOCK_START, SHARINGAN_LOCK_MASTERED);
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN_START;
    }

    /**
     * Five minutes down to three along the mastery curve, a fifth of that while Six Paths mode is
     * open, and only then the skill tree's share on top: the special rules keep their shape and the
     * control nodes still pay out.
     */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        float mastery = Mastery.level(ninjaData, this);
        int cooldown = (int) Math.round(COOLDOWN_START + (COOLDOWN_MASTERED - COOLDOWN_START) * mastery);
        // Called through the bridge with a null player, so the mode check has to tolerate it.
        if (player != null && SixPathsModeAbility.isActive(player)) {
            cooldown = Math.max(1, cooldown / 5);
        }
        cooldown = Mastery.applySkillCooldown(ninjaData, cooldown);
        if (cooldown > 0) {
            ninjaData.getCooldownEvents().put(translationKey, new CooldownTickEvent(cooldown));
        }
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.sharinganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SharinganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The eye already holds one moment: a second cast would only burn chakra for nothing.
        if (player.getPersistentData().getBoolean(ARMED_TAG)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.izanagi.armed"), true);
            return false;
        }

        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        // The eye spends itself on a moment that did not happen: full share to Sharingan (120,
        // large class), and half again to the Six Paths body when that mode is also up.
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 5.0f);
        if (SixPathsModeAbility.isActive(player)) {
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "six_paths_mode"), 2.5f);
        }
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // No timer: the mark waits until a blow would finish the caster, however long that takes.
        player.getPersistentData().putBoolean(ARMED_TAG, true);

        // The eye's chakra folding back on itself: a column of dark light and a single note of a
        // body arriving somewhere it was not a moment ago.
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(),
                player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                40, 0.35d, 0.6d, 0.35d, 0.02d);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.5f);
    }
}
