package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Kurai: the eye putting out the lights in one mind.
 *
 * <p>It is the smallest thing a Sharingan can do to somebody and still be called a technique. There
 * is no illusion to live through and nothing to walk away from: the world simply goes dark and
 * starts turning, and the victim is a body with a broken sense of where anything is. No wound is
 * left, so nothing gives the caster away and nothing marks the victim afterwards - which is exactly
 * why it is used before the strike rather than instead of it.</p>
 *
 * <p>What mastery buys here is not a heavier hit but a longer night: half a minute of darkness at
 * first, two minutes when the eye is lived in. The wait between casts runs the other way and is
 * gone entirely from half mastery on, so from that point the caster can keep a mind dark for as long
 * as they keep paying for it - the price, not the timer, is what limits the technique.</p>
 *
 * <p>The mark it leaves is only a timestamp: whoever draws the victim's panel can read
 * {@link #UNTIL_TAG} and blank it, the way the victim's own eyes are blanked, so the caster never
 * sees numbers the victim cannot.</p>
 */
public class KuraiAbility extends Ability implements Ability.Cooldown {

    /** Nothing here makes a sound of its own: the eye is doing the work. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "kurai");

    /** Game time at which the darkness lifts. Read by whoever blanks the victim's panel. */
    public static final String UNTIL_TAG = "narutomod:kurai_until";

    /** How far down the look ray the darkness can be laid. Walls stop it, as they stop every eye. */
    private static final double RANGE = 12.0d;

    /** What it costs. The wait is a curve of its own - see {@link #COOLDOWN_START}. */
    private static final float COST = 45.0f;

    /**
     * The wait before the eye can put the lights out again: five seconds at first, then gone. Half
     * mastery is where the technique stops having a cooldown at all, so the base value here is only
     * the starting point of the curve and the floor of the display; the cast registers its own wait.
     */
    private static final int COOLDOWN_START = 100;
    private static final float COOLDOWN_GONE_AT_MASTERY = 0.5f;

    /**
     * How long the darkness stays: thirty seconds at first, two minutes when the eye is lived in.
     * Mastery is the only thing that stretches it - there is no second multiplier on top.
     */
    private static final int BLIND_START = 600;
    private static final int BLIND_MASTERED = 2400;

    /** The spinning follows the darkness and keeps the old three-to-four ratio to it. */
    private static final int CONFUSION_START = 450;
    private static final int CONFUSION_MASTERED = 1800;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN_START;
    }

    /**
     * The wait shrinks to nothing long before the eye is mastered: five seconds at first, then two
     * and a half at a quarter, and zero from half mastery on. The technique's own share is taken
     * first, then the Six Paths mode's fifth and only then the tree's discount, so the control
     * nodes still pay out. The bridge calls this with a null player, hence the guard.
     */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        float gone = Math.min(1.0f,
                Mastery.level(ninjaData, this) / COOLDOWN_GONE_AT_MASTERY);
        int cooldown = Math.round(COOLDOWN_START * (1.0f - gone));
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
        if (!(Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity) instanceof LivingEntity target)
                || !isValidTarget(player, target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.kurai.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        // The eye puts out the lights: full share to Sharingan (45, mid class), half again to the
        // Six Paths body when that mode is also up.
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 2.0f);
        if (SixPathsModeAbility.isActive(player)) {
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "six_paths_mode"), 1.0f);
        }
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!(Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity) instanceof LivingEntity target)) {
            return;
        }
        // The look was paid for a moment ago; the body can have died or been swapped since.
        if (!isValidTarget(player, target)) {
            return;
        }
        if (target instanceof Player victim && !GenjutsuEvents.playerFallsForIllusion(victim)) {
            return;
        }

        int blind = Mastery.scaledInt(ninjaData, ID, BLIND_START, BLIND_MASTERED);
        int confusion = Mastery.scaledInt(ninjaData, ID, CONFUSION_START, CONFUSION_MASTERED);
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, blind, 0, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, confusion, 0, false, true));
        // Informational only: the lightness of this technique is that it needs no upkeep at all, and
        // the tag exists so a view can agree with the effects rather than guess from them.
        target.getPersistentData().putLong(UNTIL_TAG, level.getGameTime() + blind);

        // The ink is the picture of a light going out, thrown where the victim's eyes are so the
        // caster sees the exact moment it lands - and the sound is the only noise in the exchange.
        Vec3 eyes = target.getEyePosition();
        level.sendParticles(ParticleTypes.SQUID_INK, eyes.x, eyes.y, eyes.z,
                18, 0.2d, 0.2d, 0.2d, 0.01d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.INK_SAC_USE, SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    /** The darkness is for a living mind, and never for an ally or a friend. */
    private boolean isValidTarget(Player caster, LivingEntity target) {
        if (target == caster || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && other.isCreative()) {
            return false;
        }
        return !Friends.isOwnSide(caster, target);
    }
}
