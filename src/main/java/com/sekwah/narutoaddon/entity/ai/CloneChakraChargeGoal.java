package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.abilities.utility.ChakraChargeAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.skills.SkillEffect;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.Locale;

/**
 * A clone that has run its chakra pool down stops for a moment and gathers more, the way its
 * caster holds Chakra Charge.
 *
 * <p>The goal sits at priority 0 with the movement flag, so it can pull a worker off its shift or
 * a fighter off a chase while charging and then let the interrupted goal restart after it. It only
 * starts when the copy is below {@link #START_SHARE} of its own pool and is not in an active fight
 * ({@link ShadowCloneEntity#isEngagedInFight()}), and stops once the pool has recovered to
 * {@code min(max * 0.6, start + 40)} or a threat appears. The rate is the same standing rate as
 * {@link ChakraChargeAbility#STAND_RATE}, improved by the caster's chakra charge skill node.</p>
 *
 * <p>This is how workers refill between thematic techniques and how fighting copies recover for the
 * next exchange without waiting for the slow passive trickle. Workers report the pause through
 * {@link WorkerTrace} ({@code CHARGING} / {@code CHARGE_DONE}).</p>
 */
public class CloneChakraChargeGoal extends Goal {

    /** Start charging when the copy is below this share of its own maximum chakra. */
    private static final float START_SHARE = 0.20f;

    /** Never charge past this share of the pool in one session. */
    private static final float TARGET_SHARE = 0.60f;

    /** Cap how much one charge session restores, so a huge pool does not mean a long pause. */
    private static final float MAX_RESTORE = 40.0f;

    private static final int PARTICLE_INTERVAL = 4;

    private final ShadowCloneEntity clone;

    /** Chakra level at which this charge session ends. */
    private float targetChakra;

    public CloneChakraChargeGoal(ShadowCloneEntity clone) {
        this.clone = clone;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (this.clone.level().isClientSide || this.clone.isMeditating()) {
            return false;
        }
        if (!this.calmingEnvironment() || this.clone.isEngagedInFight()) {
            return false;
        }
        float max = this.clone.getMaxCloneChakra();
        if (max <= 0.0f) {
            return false;
        }
        float chakra = this.clone.getCloneChakra();
        if (chakra >= max * START_SHARE
                && !(this.clone.isWorker() && chakra < 5.0f)) {
            return false;
        }
        return Math.min(max * TARGET_SHARE, chakra + MAX_RESTORE) > chakra + 0.5f;
    }

    @Override
    public boolean canContinueToUse() {
        if (this.clone.level().isClientSide || this.clone.isMeditating()) {
            return false;
        }
        if (!this.calmingEnvironment() || this.clone.isEngagedInFight()) {
            return false;
        }
        return this.clone.getCloneChakra() < this.targetChakra;
    }

    /** Safe-standing conditions: on solid ground, not in liquid, snow or fire. */
    private boolean calmingEnvironment() {
        return !this.clone.isPassenger()
                && this.clone.onGround()
                && !this.clone.isInWater()
                && !this.clone.isInLava()
                && !this.clone.isInPowderSnow
                && !this.clone.isOnFire()
                && this.clone.getRemainingFireTicks() <= 0;
    }

    @Override
    public void start() {
        float max = this.clone.getMaxCloneChakra();
        float chakra = this.clone.getCloneChakra();
        this.targetChakra = Math.min(max * TARGET_SHARE, chakra + MAX_RESTORE);
        this.clone.getNavigation().stop();
        WorkerTrace.state(this.clone, "CHARGING", "low chakra");
    }

    @Override
    public void stop() {
        float max = Math.max(1.0f, this.clone.getMaxCloneChakra());
        float chakra = this.clone.getCloneChakra();
        WorkerTrace.event(this.clone, "CHARGE_DONE",
                "chakra=" + String.format(Locale.ROOT, "%.1f", chakra) + "/"
                        + String.format(Locale.ROOT, "%.1f", max));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        this.clone.getNavigation().stop();
        float rate = this.chargeRate();
        if (rate > 0.0f) {
            this.clone.addCloneChakra(rate);
        }
        if (this.clone.level() instanceof ServerLevel level
                && this.clone.tickCount % PARTICLE_INTERVAL == 0) {
            level.sendParticles(ParticleTypes.ENCHANT,
                    this.clone.getX(), this.clone.getY() + this.clone.getBbHeight() * 0.6d,
                    this.clone.getZ(), 3, 0.3d, 0.4d, 0.3d, 0.01d);
        }
    }

    /** Standing gather rate, improved by the caster's Chakra Charge skill node. */
    private float chargeRate() {
        INinjaData data = CloneModes.dataOf(this.clone);
        float rate = ChakraChargeAbility.STAND_RATE;
        if (data != null) {
            rate *= 1.0f + SkillTree.bonus(data.getSkillData().getUnlocked(),
                    SkillEffect.CHAKRA_CHARGE_RATE);
        }
        return rate;
    }
}
