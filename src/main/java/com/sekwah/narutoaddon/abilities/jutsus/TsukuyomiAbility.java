package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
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
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Tsukuyomi: the eye lending a mind a lifetime it has no time to live.
 *
 * <p>The other Sharingan techniques move a body or cloud a sense; this one takes the mind itself.
 * Whoever is caught by the look spends what feels like days inside an illusion of the caster's
 * making while a second passes outside, and comes back to a body that cannot see, cannot tell up
 * from down, cannot find the strength to lift a hand and - above all - cannot heal. It is the
 * heaviest thing a Sharingan can do to somebody, and it is priced like it: the deepest bite of
 * chakra the eye has, and a cooldown long enough that it decides one exchange rather than a fight.</p>
 *
 * <p>The longer the eye has trained, the further the look reaches: twelve blocks at first, thirty
 * when the technique is lived in. The aura of debuffs grows the same way - the weakness, the
 * heaviness of the limbs, the hunger and the nausea deepen with mastery - while the victim is rooted
 * outright for as long as the illusion holds. A creature with a simple mind is switched off entirely;
 * a player keeps their own mind but loses the use of their legs, and neither of them can regenerate
 * a single point of health until the mark expires.</p>
 */
public class TsukuyomiAbility extends Ability implements Ability.Cooldown {

    /** The whole technique happens inside the victim's head: the world hears nothing of it. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "tsukuyomi");

    /** Game time at which a held creature gets its mind back. Read by the parent's upkeep hook. */
    public static final String STUN_TAG = "narutomod:tsukuyomi_until";

    /** How far down the look ray the eye can reach, from untrained to mastered. Walls still stop it. */
    private static final double RANGE_MIN = 12.0d;
    private static final double RANGE_MAX = 30.0d;

    /** What it costs and how long before the eye can do it again. */
    private static final float COST = 90.0f;
    private static final int COOLDOWN = 800;

    /** How long the victim is held - three seconds at first, thirty at full mastery (60 -> 600 ticks). */
    private static final int DURATION = 60;
    private static final int DURATION_MAX = 600;

    /** The little the body takes while the mind is away, in half-hearts: six at first, up to nine. */
    private static final float DAMAGE = 6.0f;

    /**
     * The heaviest slow the body can take: speed VII is a speed attribute of zero, so the victim is
     * rooted in place. It does not scale because being unable to move is the floor of the effect;
     * everything around it (the weakness, the fatigue, the nausea, the hunger) deepens with mastery.
     */
    private static final int ROOT_AMPLIFIER = 6;

    /** Amplifier ceilings at full mastery, for the debuffs that do grow (0 = level I). */
    private static final int WEAKNESS_MAX_AMPLIFIER = 1;
    private static final int FATIGUE_MAX_AMPLIFIER = 2;
    private static final int NAUSEA_MAX_AMPLIFIER = 1;
    private static final int HUNGER_MAX_AMPLIFIER = 1;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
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
        if (!(Targeting.softTarget(player, range(ninjaData), e -> e instanceof LivingEntity) instanceof LivingEntity target)
                || !isValidTarget(player, target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.tsukuyomi.notarget",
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
        // The cast feeds the eye's fatigue once (90 chakra, mid class).
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 2.0f);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!(Targeting.softTarget(player, range(ninjaData), e -> e instanceof LivingEntity) instanceof LivingEntity target)) {
            return;
        }
        // The look was paid for a moment ago; the body can have died or been swapped since.
        if (!isValidTarget(player, target)) {
            return;
        }
        if (target instanceof Player victim && !GenjutsuEvents.playerFallsForIllusion(victim)) {
            return;
        }

        // The mind goes first: no sight, no bearings, no strength, no food, and for a creature with
        // a simple mind no decision at all. Held is not the same as dead, so the tag is what brings
        // it back - and the same tag is what stops the body knitting itself together meanwhile.
        float mastery = NarutoConfig.masteryEnabled ? masteryOf(ninjaData) : 0.0f;
        int duration = Math.round(Mth.lerp(mastery, DURATION, DURATION_MAX));
        applyDebuffs(target, duration, masteryOf(ninjaData));
        target.getPersistentData().putLong(STUN_TAG, level.getGameTime() + duration);
        if (target instanceof Mob mob) {
            mob.setNoAi(true);
        }
        com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
        target.hurt(player.damageSources().magic(),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData,
                        Mastery.scaledBonus(ninjaData, this, DAMAGE)));

        // The illusion itself has no shape outside the victim's head, so the only thing to see is
        // the chakra of the eye pouring into it: a dark violet crown over the body.
        level.sendParticles(ParticleTypes.WITCH, target.getX(),
                target.getY() + target.getBbHeight() * 0.9d, target.getZ(),
                24, 0.3d, 0.3d, 0.3d, 0.01d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 1.0f, 0.5f);
    }

    /** How far the look reaches at this caster's mastery: twelve blocks at first, thirty at the end. */
    private double range(INinjaData ninjaData) {
        return Mth.lerp((double) masteryOf(ninjaData), RANGE_MIN, RANGE_MAX);
    }

    /** The technique's own effective mastery, the one price, cooldown and duration already read. */
    private float masteryOf(INinjaData ninjaData) {
        return Mastery.level(ninjaData, this);
    }

    /**
     * The whole heaviness of the illusion: sight, balance, strength, limbs, food and warmth. The
     * slow is always at its floor because being rooted is the point; the rest deepens with mastery,
     * so a mastered eye leaves a body that can barely lift its own arms when the hold ends - which is
     * three seconds at first and thirty at full mastery.
     */
    private static void applyDebuffs(LivingEntity target, int duration, float mastery) {
        float level = Mth.clamp(mastery, 0.0f, 1.0f);
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, duration, 0, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, duration, 0, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, duration,
                Math.round(level * NAUSEA_MAX_AMPLIFIER), false, true));
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration,
                ROOT_AMPLIFIER, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration,
                Math.round(level * WEAKNESS_MAX_AMPLIFIER), false, true));
        target.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, duration,
                Math.round(level * FATIGUE_MAX_AMPLIFIER), false, true));
        target.addEffect(new MobEffectInstance(MobEffects.HUNGER, duration,
                Math.round(level * HUNGER_MAX_AMPLIFIER), false, true));
    }

    /** A mind worth breaking is a living one, and never an ally or a friend. */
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
