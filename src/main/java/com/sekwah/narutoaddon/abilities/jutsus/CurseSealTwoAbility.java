package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/**
 * The second stage of the curse seal: the body is no longer merely pushed, it is remade, and the
 * price is paid out of the caster's stomach.
 *
 * <p>It can only be worn on top of the first stage, so it is the same decision taken one step
 * further: more strength, a leap the body should not manage and wings that carry it off the ground -
 * while the healing that might undo the damage is cut to a quarter. The hunger is the other half of
 * the trade: a body burning that hot has to be fed, and one that is not fed quickly runs dry.</p>
 *
 * <p>Because the prerequisite is checked on every tick, closing the first stage closes this one with
 * it rather than leaving a stronger seal running on nothing.</p>
 */
public class CurseSealTwoAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** The seal is a quiet thing; nothing about opening it carries through the world. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    /**
     * The second stage has no key of its own: it is reached by pressing the first stage's key again,
     * see {@link CurseSealOneAbility#onRetoggle}.
     */

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "curse_seal_two");

    /** The mark that says the second stage is open, refreshed every active tick. */
    public static final String UNTIL_TAG = "narutomod:curse_seal_two_until";

    /** Tick the flight is kept; the seal's wings lift the bearer while the mark is up. */
    public static final String FLIGHT_TAG = "narutomod:curse_seal_two_flight";
    private static final String MAYFLY_TAG = "mayfly";
    private static final String FLYING_TAG = "flying";

    /**
     * How much of any healing reaches a body holding both stages: a quarter of what it should. As
     * with the first stage, practice softens the price without removing it - the share climbs to
     * one half at full mastery.
     */
    public static final float HEALING_FACTOR = 0.25f;
    public static final float HEALING_FACTOR_MASTERED = 0.5f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /**
     * Hunger taken per tick, in exhaustion. Vanilla charges a quarter of this for a sprinting step,
     * so the seal empties a full hunger bar over a few minutes of use rather than starving its
     * caster in seconds. A practised body burns half as much: the hunger eases to 0.025 per tick at
     * full mastery.
     */
    private static final float HUNGER_PER_TICK = 0.05f;
    private static final float HUNGER_PER_TICK_MASTERED = 0.025f;

    /** How often the boons are handed out again, and how long each hold lasts. */
    private static final int EFFECT_INTERVAL = 20;
    private static final int EFFECT_DURATION = 400;

    /** How far ahead the marks are kept while the seal is held. */
    private static final int MARK_GRACE = 10;

    /**
     * How much of any healing reaches a body holding the second stage right now: a quarter at the
     * first cast, half at full mastery. The first stage's own factor is worse, so while both are up
     * this one is the one that counts.
     */
    public static float healingFactor(INinjaData ninjaData) {
        return lerp(HEALING_FACTOR, HEALING_FACTOR_MASTERED, masteryProgress(ninjaData));
    }

    /** Hunger burned per tick by the second stage, halved by full mastery. */
    public static float hungerPerTick(INinjaData ninjaData) {
        return lerp(HUNGER_PER_TICK, HUNGER_PER_TICK_MASTERED, masteryProgress(ninjaData));
    }

    /** The seal's own progress, 0..1, frozen at zero when mastery is switched off in the config. */
    private static float masteryProgress(INinjaData ninjaData) {
        if (ninjaData == null || !NarutoConfig.masteryEnabled) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, Mastery.level(ninjaData, ID)));
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (player.getPersistentData().getLong(CurseSealOneAbility.UNTIL_TAG) <= player.level().getGameTime()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.curse_seal.one.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }

        ninjaData.useChakra(cost, 0);
        player.causeFoodExhaustion(hungerPerTick(ninjaData));
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A seal is mastered by wearing it, not by opening it.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        long now = player.level().getGameTime();
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= now;
        if (opening || player.tickCount % EFFECT_INTERVAL == 0) {
            applyBoons(player);
        }
        player.getPersistentData().putLong(UNTIL_TAG, now + MARK_GRACE);

        // The seal's wings lift the body: creative flight while the mark is up, shift to descend.
        if (player.isShiftKeyDown()) {
            releaseFlight(player);
        } else {
            grantFlight(player);
        }

        if (player.level() instanceof ServerLevel level) {
            if (opening) {
                level.sendParticles(ParticleTypes.SOUL, player.getX(),
                        player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                        40, 0.6d, 0.9d, 0.6d, 0.03d);
                level.playSound(null, player, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.9f, 0.7f);
            } else if (player.tickCount % 4 == 0) {
                level.sendParticles(ParticleTypes.SOUL, player.getX(),
                        player.getY() + player.getBbHeight() * 0.6d, player.getZ(),
                        3, 0.35d, 0.5d, 0.35d, 0.01d);
            }
        }
    }

    /** The second stage hits harder, moves faster and leaps further than a body should. */
    private static void applyBoons(Player player) {
        // Damage is the mode-wide percent in ModePower now; the second stage keeps speed and jump.
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, EFFECT_DURATION, 1, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.JUMP, EFFECT_DURATION, 1, false, false, true));
    }

    /** A seal is mastered by the time it is worn, so the credit is paid per tick above. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The boons are vanilla effects and the flight is synced; nothing is predicted here.
    }

    /** Closing the seal takes its mark, its boons and its wings back off at once. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        player.getPersistentData().remove(UNTIL_TAG);
        releaseFlight(player);
        player.removeEffect(MobEffects.MOVEMENT_SPEED);
        player.removeEffect(MobEffects.JUMP);
    }

    /**
     * Hands the caster their wings, remembering what they had before so the seal can give it back.
     *
     * <p>Only {@code mayfly} is lent, never the {@code flying} flag: the client raises and drops
     * flight itself on a double jump, exactly the way creative flight works. Forcing the flag on
     * every tick made the seal a body that could not come down, which read as broken flight rather
     * than a gift. The same shape is used by {@link SenriganFlightAbility}.</p>
     */
    private static void grantFlight(Player player) {
        CompoundTag tag = player.getPersistentData();
        if (!tag.contains(FLIGHT_TAG)) {
            CompoundTag saved = new CompoundTag();
            saved.putBoolean(MAYFLY_TAG, player.getAbilities().mayfly);
            saved.putBoolean(FLYING_TAG, player.getAbilities().flying);
            tag.put(FLIGHT_TAG, saved);
        }
        if (!player.getAbilities().mayfly) {
            player.getAbilities().mayfly = true;
            player.onUpdateAbilities();
        }
    }

    /** Puts the flight state back exactly as it was before the seal. Safe when nothing was lent. */
    private static void releaseFlight(Player player) {
        CompoundTag tag = player.getPersistentData();
        if (!tag.contains(FLIGHT_TAG)) {
            return;
        }
        CompoundTag saved = tag.getCompound(FLIGHT_TAG);
        tag.remove(FLIGHT_TAG);
        player.getAbilities().mayfly = saved.getBoolean(MAYFLY_TAG);
        player.getAbilities().flying = saved.getBoolean(FLYING_TAG);
        player.onUpdateAbilities();
    }
}
