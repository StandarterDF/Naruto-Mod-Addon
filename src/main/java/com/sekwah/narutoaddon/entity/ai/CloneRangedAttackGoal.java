package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Makes a clone fight with the bow, crossbow or trident it copied from its caster.
 *
 * <p>Vanilla's ranged goals only accept {@code Monster}s, so the charge and strafe logic lives here
 * for {@link ShadowCloneEntity}. Kunai are handled separately by {@link CloneKunaiGoal}: this goal
 * only runs while the clone actually has a usable ranged weapon and the target is outside the
 * melee switch distance.</p>
 *
 * <p>The copy holds a role-dependent firing band instead of one fixed 10-20 block ring. Outside
 * the band it closes in; inside it too close it backs out to the ideal distance; when the band is
 * comfortable it strafes in a per-copy direction determined by its role. A bow or crossbow spends
 * the copied arrows and pops the copy when the quiver runs dry; a trident is thrown and keeps its
 * own life.</p>
 */
public class CloneRangedAttackGoal extends Goal {

    /** A bow has to be drawn to full power before it can be loosed. */
    private static final int BOW_DRAW_TICKS = 20;

    /** The trident's wind up, the same ten ticks a player needs before throwing. */
    private static final int TRIDENT_CHARGE_TICKS = 10;

    /** Speed a crossbow bolt leaves the weapon at, the same 3.15 a player's crossbow uses. */
    private static final float SHOT_VELOCITY = 3.15f;

    private final ShadowCloneEntity clone;
    private final double speedModifier;
    private final int attackInterval;
    private final double attackRadius;
    private final double attackRadiusSqr;

    private int attackTime = -1;
    private int seeTime;
    private boolean strafingClockwise;
    private boolean strafingBackwards;
    private int strafingTime = -1;
    private int repathCooldown;
    private int lineCheckCooldown;
    private boolean shotLineClear = true;

    public CloneRangedAttackGoal(ShadowCloneEntity clone, double speedModifier, int attackInterval,
                                 float attackRadius) {
        this.clone = clone;
        this.speedModifier = speedModifier;
        this.attackInterval = attackInterval;
        this.attackRadius = attackRadius;
        this.attackRadiusSqr = attackRadius * attackRadius;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return this.canShoot();
    }

    @Override
    public boolean canContinueToUse() {
        return this.canShoot();
    }

    /**
     * The goal only runs while the tactical brain wants the ranged weapon. Kunai are no longer
     * handled here; they have their own thrower goal so they do not keep the copy from fighting in
     * melee. Because the goal starts above melee, stopping the shield here is what opens the hands
     * for the bow on the same tick.
     */
    private boolean canShoot() {
        return !this.clone.isMeditating() && this.clone.wantsToShoot()
                && CloneCombatAI.effectiveRole(this.clone) != CloneCombatAI.Role.SUPPORT;
    }

    @Override
    public void start() {
        super.start();
        this.clone.setAggressive(true);
        if (this.clone.isUsingShield()) {
            this.clone.stopUsingItem();
        }
        // Deterministic first strafing direction, so a squad does not all orbit the same way.
        this.strafingClockwise = (this.clone.getId() & 1) == 0;
        this.repathCooldown = 0;
        this.lineCheckCooldown = 0;
        this.shotLineClear = true;
    }

    @Override
    public void stop() {
        super.stop();
        this.clone.setAggressive(false);
        this.seeTime = 0;
        this.attackTime = -1;
        this.strafingTime = -1;
        // Only ever put the ranged weapon away, the shield is handled by its own goal.
        if (this.clone.isUsingRangedWeapon()) {
            this.clone.stopUsingItem();
        }
        this.clone.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    /**
     * How long the clone has to hold the trigger before the weapon is ready: the full draw for a
     * bow, the crossbow's own charge time (which Quick Charge shortens) and the trident's wind up.
     */
    private int requiredChargeTicks(ItemStack weapon) {
        if (weapon.getItem() instanceof CrossbowItem) {
            return CrossbowItem.getChargeDuration(weapon);
        }
        if (weapon.getItem() instanceof TridentItem) {
            return TRIDENT_CHARGE_TICKS;
        }
        return BOW_DRAW_TICKS;
    }

    /**
     * How hard the shot is: a bow's power depends on how far it was drawn, a crossbow bolt and a
     * thrown trident always leave at the same speed.
     */
    private float releaseVelocity(ItemStack weapon, int chargeTicks) {
        if (weapon.getItem() instanceof CrossbowItem || weapon.getItem() instanceof TridentItem) {
            return SHOT_VELOCITY;
        }
        // Any bow-like weapon - vanilla or modded, as long as it shoots arrows - reads its power
        // from how far it was drawn, exactly like a player's bow would.
        return BowItem.getPowerForTime(chargeTicks);
    }

    @Override
    public void tick() {
        LivingEntity target = this.clone.getTarget();
        if (target == null) {
            return;
        }

        double distanceSqr = this.clone.distanceToSqr(target.getX(), target.getY(), target.getZ());
        boolean canSee = this.clone.getSensing().hasLineOfSight(target);
        this.seeTime = canSee ? Math.min(60, this.seeTime + 1) : Math.max(-60, this.seeTime - 1);
        if (this.repathCooldown > 0) {
            this.repathCooldown--;
        }
        // Check the firing lane a little less often than the entity lookup itself; a friendly body
        // wandering in front of the shot cancels the draw rather than eating an arrow.
        if (this.lineCheckCooldown > 0) {
            this.lineCheckCooldown--;
        }
        if (!canSee) {
            this.shotLineClear = true;
        } else if (this.lineCheckCooldown <= 0) {
            this.shotLineClear = CloneCombatAI.isShotLineClear(this.clone, target);
            this.lineCheckCooldown = 4;
        }
        boolean canFire = canSee && this.shotLineClear;

        CloneCombatAI.Role role = CloneCombatAI.effectiveRole(this.clone);
        double ideal = CloneCombatAI.rangedIdealDistance(role);
        double tooFar = ideal + 3.0d;
        double tooClose = Math.max(CloneCombatAI.RANGED_SWAP_RANGE + 0.8d, ideal - 2.0d);

        if (!canSee) {
            // No line of sight: close in to regain it instead of standing behind a corner.
            if (distanceSqr > 9.0d && this.repathCooldown <= 0) {
                this.clone.getNavigation().moveTo(target, this.speedModifier);
                this.repathCooldown = 10;
            }
            this.strafingTime = -1;
        } else if (distanceSqr > tooFar * tooFar && distanceSqr > 0.0d) {
            if (this.repathCooldown <= 0) {
                this.clone.getNavigation().moveTo(target, this.speedModifier);
                this.repathCooldown = 10;
            }
            this.strafingTime = -1;
        } else if (distanceSqr < tooClose * tooClose) {
            // Back out to the firing band, but never past the melee switch: the melee goal takes
            // over there instead of the copy running backwards forever.
            if (this.repathCooldown <= 0) {
                Vec3 away = this.clone.position().subtract(target.position());
                away = new Vec3(away.x, 0.0d, away.z);
                if (away.lengthSqr() < 1.0E-4d) {
                    double angle = this.clone.getRandom().nextDouble() * Math.PI * 2.0d;
                    away = new Vec3(Math.cos(angle), 0.0d, Math.sin(angle));
                }
                Vec3 spot = target.position().add(away.normalize().scale(ideal));
                this.clone.getNavigation().moveTo(spot.x, target.getY(), spot.z,
                        this.speedModifier);
                this.repathCooldown = 8;
            }
            this.strafingTime = -1;
        } else if (distanceSqr <= this.attackRadiusSqr) {
            // Comfortable band: stand and strafe, facing the target.
            this.clone.getNavigation().stop();
            if (this.strafingTime < 0) {
                this.strafingTime = 0;
            }
            if (++this.strafingTime >= 20) {
                if ((double) this.clone.getRandom().nextFloat() < 0.35d) {
                    this.strafingClockwise = !this.strafingClockwise;
                }
                if ((double) this.clone.getRandom().nextFloat() < 0.25d) {
                    this.strafingBackwards = !this.strafingBackwards;
                }
                this.strafingTime = 0;
            }
            if (distanceSqr > tooFar * tooFar * 0.75d) {
                this.strafingBackwards = false;
            } else if (distanceSqr < tooClose * tooClose * 1.5d) {
                this.strafingBackwards = true;
            }
            this.clone.getMoveControl().strafe(this.strafingBackwards ? -0.35f : 0.35f,
                    this.strafingClockwise ? 0.5f : -0.5f);
        } else {
            // Beyond the goal's outer radius as a final guard; close in.
            if (this.repathCooldown <= 0) {
                this.clone.getNavigation().moveTo(target, this.speedModifier);
                this.repathCooldown = 12;
            }
            this.strafingTime = -1;
        }
        this.clone.getLookControl().setLookAt(target, 30.0f, 30.0f);

        InteractionHand hand = this.clone.getRangedWeaponHand();
        if (hand == null) {
            if (this.clone.isUsingRangedWeapon()) {
                this.clone.stopUsingItem();
            }
            return;
        }
        ItemStack weapon = this.clone.getItemInHand(hand);

        if (this.clone.isUsingRangedWeapon()) {
            if (!this.shotLineClear) {
                // A friendly body crossed the lane: lower the weapon and wait for a clean shot.
                this.clone.stopUsingItem();
            } else if (!canSee && this.seeTime < -20) {
                this.clone.stopUsingItem();
            } else if (canFire) {
                int chargeTicks = this.clone.getTicksUsingItem();
                if (chargeTicks >= this.requiredChargeTicks(weapon)) {
                    this.clone.stopUsingItem();
                    this.clone.performRangedAttack(target, this.releaseVelocity(weapon, chargeTicks));
                    this.attackTime = this.attackInterval;
                    WorkerTrace.event(this.clone, "RANGED_SHOT",
                            "technique=" + BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath()
                                    + " chargeTicks=" + chargeTicks
                                    + " target=" + target.getName().getString());
                }
            }
        } else if (this.attackTime > 0) {
            this.attackTime--;
        } else if (canFire) {
            this.clone.startUsingItem(hand);
        }
    }
}
