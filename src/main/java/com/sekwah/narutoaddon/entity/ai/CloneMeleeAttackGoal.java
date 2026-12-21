package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.events.JukenEvents;
import com.sekwah.narutoaddon.item.ComboSwordItem;
import com.sekwah.narutoaddon.util.CloneByakuganArts;
import com.sekwah.narutoaddon.util.KillCredit;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * The close-combat half of a clone's fighting style.
 *
 * <p>It replaces vanilla's {@link net.minecraft.world.entity.ai.goal.MeleeAttackGoal}, which has
 * three problems for a copy: it always swings once a second regardless of the clone's attack speed,
 * it stops just short of sword reach, and all clones of one caster run into the same spot in a
 * straight line. This goal instead:</p>
 *
 * <ul>
 *     <li>uses {@link CloneCombatAI#meleeReach} and {@link CloneCombatAI#meleeAttackCooldown}, so
 *     blades connect and open-mode haste actually speeds the swings up;</li>
 *     <li>approaches a ring around the target with a per-copy angle, so a squad surrounds rather
 *     than queues;</li>
 *     <li>lets skirmishers and chibi copies step out after a blow while their attack recovers,
 *     then dart back in, while vanguards and duelists stay on the target;</li>
 *     <li>yields the movement and look flags the moment a ranged weapon should be used, because
 *     the ranged goal sits above this one.</li>
 * </ul>
 */
public class CloneMeleeAttackGoal extends Goal {

    /** How far a clone can start a melee chase from before vanilla pathfinding takes over. */
    private static final double RUSH_RANGE_SQR = 36.0d;

    private final ShadowCloneEntity clone;
    private final double speedModifier;

    private int attackCooldown;
    private int pathCooldown;
    private int swordComboStep;
    private int swordComboLeft;
    private long swordComboUntil;

    public CloneMeleeAttackGoal(ShadowCloneEntity clone, double speedModifier) {
        this.clone = clone;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (this.clone.isMeditating() || !CloneCombatAI.supportMayMelee(this.clone)) {
            return false;
        }
        LivingEntity target = this.clone.getTarget();
        if (target == null || !target.isAlive() || !this.clone.canAttack(target)) {
            return false;
        }
        // A usable bow/crossbow/trident at range belongs to the ranged goal at priority 1.
        return !this.clone.wantsToShoot();
    }

    @Override
    public boolean canContinueToUse() {
        if (this.clone.isMeditating() || !CloneCombatAI.supportMayMelee(this.clone)) {
            return false;
        }
        LivingEntity target = this.clone.getTarget();
        if (target == null || !target.isAlive() || !this.clone.canAttack(target)) {
            return false;
        }
        return !this.clone.wantsToShoot();
    }

    @Override
    public void start() {
        this.clone.setAggressive(true);
        this.attackCooldown = 0;
        this.pathCooldown = 0;
    }

    @Override
    public void stop() {
        this.clone.setAggressive(false);
        this.clone.getNavigation().stop();
        this.swordComboStep = 0;
        this.swordComboLeft = 0;
        this.swordComboUntil = 0L;
        // The target is deliberately left in place: ClonePickupLootGoal only temporarily borrows
        // movement and expects the fight to resume when it returns the flag.
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = this.clone.getTarget();
        if (target == null) {
            return;
        }
        this.clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        this.attackCooldown = Math.max(0, this.attackCooldown - 1);
        this.pathCooldown = Math.max(0, this.pathCooldown - 1);

        double distanceSqr = this.clone.distanceToSqr(target);
        double reach = CloneCombatAI.meleeReach(this.clone, target);
        double reachSqr = reach * reach;
        CloneCombatAI.Role role = CloneCombatAI.effectiveRole(this.clone);
        WorkerTrace.state(this.clone, "MELEE",
                "target=" + target.getName().getString() + " role=" + role.name());
        boolean skirmisher = !CloneCombatAI.isRelentless(this.clone)
                && (role == CloneCombatAI.Role.SKIRMISHER || role == CloneCombatAI.Role.CHIBI);

        // A hissing creeper is about to explode: a one-health copy backs out of the blast instead
        // of trading a swing it cannot survive even if the blow lands first.
        if (CloneCombatAI.isFusingCreeper(target)) {
            if (this.pathCooldown <= 0) {
                Vec3 escape = CloneCombatAI.retreatPoint(this.clone, target,
                        Math.max(8.0d, target.getBbWidth() + 7.0d));
                this.clone.getNavigation().moveTo(escape.x, target.getY(), escape.z,
                        this.speedModifier);
                this.pathCooldown = 8;
            }
            return;
        }

        // Gentle Fist: an unarmed copy with the Byakugan open does not have to wait until it is in
        // arm's reach. If the target is beyond the hands but inside the palm wave's reach, the copy
        // plants its feet, turns to the target and sends the crescent of chakra across the gap.
        if (distanceSqr > reachSqr && this.attackCooldown <= 0
                && this.clone.hasLineOfSight(target)
                && JukenEvents.canCloneCastPalmWave(this.clone)) {
            double waveRange = JukenEvents.cloneWaveRange(this.clone);
            if (distanceSqr <= waveRange * waveRange) {
                this.clone.getNavigation().stop();
                this.clone.lookAt(target, 30.0f, 30.0f);
                this.clone.swing(InteractionHand.MAIN_HAND);
                if (JukenEvents.tryClonePalmWave(this.clone, -1)) {
                    this.attackCooldown = CloneCombatAI.meleeAttackCooldown(this.clone) + 6;
                    this.pathCooldown = 0;
                    return;
                }
            }
        }

        // Byakugan: an open eye lets the copy throw an Air Palm along the target's line, piercing
        // up to three enemies. The Gentle Fist crescent above comes first when it is available.
        if (distanceSqr > reachSqr && this.attackCooldown <= 0
                && this.clone.hasLineOfSight(target)
                && CloneByakuganArts.tryAirPalm(this.clone, target)) {
            this.attackCooldown = CloneCombatAI.meleeAttackCooldown(this.clone) + 6;
            this.pathCooldown = 0;
            return;
        }

        // Close the gap with a short chakra lunge when the target is in the 4-12 block window and
        // the copy has a clean line. Hit-and-run roles only dash when their swing is ready again.
        boolean wantsDash = !skirmisher || this.attackCooldown <= 4;
        if (wantsDash && distanceSqr >= 4.0d * 4.0d && distanceSqr <= 12.0d * 12.0d) {
            // Kamui phasing slips through the target and reappears behind it when the stance is up.
            if (CloneCombatAI.tryKamuiPhaseStep(this.clone, target)) {
                this.pathCooldown = 10;
                return;
            }
            if (CloneCombatAI.tryChakraDash(this.clone, target)) {
                this.pathCooldown = 10;
                return;
            }
        }

        if (distanceSqr <= reachSqr && this.attackCooldown <= 0 && this.clone.canAttack(target)) {
            this.clone.lookAt(target, 30.0f, 30.0f);
            this.clone.swing(InteractionHand.MAIN_HAND);
            boolean hit = this.clone.doHurtTarget(target);
            WorkerTrace.event(this.clone, "MELEE_ATTACK",
                    "technique=" + (CloneCombatAI.isFrogKata(this.clone)
                            ? "frog_kata" : this.clone.getMainHandItem().isEmpty()
                            ? "unarmed" : "melee")
                            + " target=" + target.getName().getString()
                            + " hit=" + hit);
            if (hit && CloneCombatAI.isFrogKata(this.clone)) {
                // Frog Kata: the natural energy around a Sage's palm shoves the struck body back.
                Vec3 push = target.position().subtract(this.clone.position());
                push = new Vec3(push.x, 0.0d, push.z);
                if (push.lengthSqr() > 1.0E-4d) {
                    push = push.normalize().scale(0.35d);
                    target.push(push.x, 0.12d, push.z);
                    target.hurtMarked = true;
                }
                if (this.clone.level() instanceof ServerLevel level) {
                    level.sendParticles(ParticleTypes.CLOUD,
                            target.getX(), target.getY() + target.getBbHeight() * 0.5d,
                            target.getZ(), 5, 0.2d, 0.2d, 0.2d, 0.01d);
                }
            }
            JukenEvents.tryClonePalmWave(this.clone, hit ? target.getId() : -1);
            int cooldown = CloneCombatAI.meleeAttackCooldown(this.clone)
                    + this.clone.getRandom().nextInt(3);
            if (hit && this.handleGreatSwordCombo(target)) {
                cooldown = Math.max(8, CloneCombatAI.meleeAttackCooldown(this.clone) / 2);
            }
            this.attackCooldown = cooldown;
            this.pathCooldown = 0;
        }

        // Hit-and-run: skirmishers and chibi copies break away for the recovery part of their swing
        // instead of standing still in reach of a counter-blow, then come back in for the next one.
        int fullCooldown = CloneCombatAI.meleeAttackCooldown(this.clone);
        if (skirmisher && this.attackCooldown > Math.max(6, fullCooldown / 2)
                && distanceSqr < 4.5d * 4.5d) {
            if (this.pathCooldown <= 0) {
                Vec3 away = this.clone.position().subtract(target.position());
                away = new Vec3(away.x, 0.0d, away.z);
                if (away.lengthSqr() < 1.0E-4d) {
                    double angle = this.clone.getRandom().nextDouble() * Math.PI * 2.0d;
                    away = new Vec3(Math.cos(angle), 0.0d, Math.sin(angle));
                }
                double desired = role == CloneCombatAI.Role.CHIBI ? 3.5d : 4.5d;
                Vec3 spot = target.position().add(away.normalize().scale(desired));
                this.clone.getNavigation().moveTo(spot.x, target.getY(), spot.z,
                        this.speedModifier);
                this.pathCooldown = 8;
            }
            return;
        }

        if (distanceSqr <= reachSqr) {
            this.clone.getNavigation().stop();
            // A duelist keeps its feet moving between swings, circling the target instead of
            // standing like a statue in reach and eating the counter-attack.
            if (role == CloneCombatAI.Role.DUELIST && this.attackCooldown > 4) {
                float side = (this.clone.getId() & 1) == 0 ? 0.25f : -0.25f;
                this.clone.getMoveControl().strafe(0.0f, side);
            }
            return;
        }

        // Target above a lip while the copy is pressed against it: hop rather than stand there.
        if (this.clone.onGround() && this.clone.horizontalCollision && distanceSqr < 16.0d
                && target.getY() > this.clone.getY() + 0.4d) {
            this.clone.getJumpControl().jump();
        }

        if (this.pathCooldown > 0) {
            return;
        }
        this.pathCooldown = 8 + this.clone.getRandom().nextInt(5);
        Vec3 approach = distanceSqr > RUSH_RANGE_SQR
                ? target.position()
                : CloneCombatAI.meleeApproachPoint(this.clone, target, distanceSqr);
        if (!this.clone.getNavigation().moveTo(approach.x, approach.y, approach.z,
                this.speedModifier)) {
            this.clone.getNavigation().moveTo(target, this.speedModifier);
            this.pathCooldown += 8;
        }
    }

    /**
     * A great sword sometimes turns a copy's hit into the start of a short series of two or three
     * blows. The second blow shoves the target back with a sweep, the third lands extra credited
     * damage with a critical crack, and the series swings faster than the normal cooldown.
     *
     * @return whether the copy is still in a series, so its next swing should come sooner
     */
    private boolean handleGreatSwordCombo(LivingEntity target) {
        ItemStack held = this.clone.getMainHandItem();
        if (!(held.getItem() instanceof ComboSwordItem)) {
            this.swordComboStep = 0;
            this.swordComboLeft = 0;
            this.swordComboUntil = 0L;
            return false;
        }
        long now = this.clone.level().getGameTime();
        if (now > this.swordComboUntil) {
            this.swordComboStep = 0;
            this.swordComboLeft = 0;
        }
        if (this.swordComboLeft > 0) {
            this.swordComboLeft--;
            this.swordComboStep++;
            this.swordComboUntil = now + 40L;
            if (this.swordComboStep == 2) {
                WorkerTrace.event(this.clone, "GREAT_SWORD_COMBO",
                        "technique=great_sword_combo step=2 target=" + target.getName().getString());
                Vec3 push = target.position().subtract(this.clone.position());
                push = new Vec3(push.x, 0.0d, push.z);
                if (push.lengthSqr() > 1.0E-4d && target.isAlive()) {
                    push = push.normalize().scale(0.45d);
                    target.push(push.x, 0.15d, push.z);
                    target.hurtMarked = true;
                }
                if (this.clone.level() instanceof ServerLevel level) {
                    level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                            target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                            2, 0.3d, 0.3d, 0.3d, 0.0d);
                    level.playSound(null, this.clone.getX(), this.clone.getY(), this.clone.getZ(),
                            SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6f, 1.1f);
                }
            } else if (this.swordComboStep >= 3) {
                WorkerTrace.event(this.clone, "GREAT_SWORD_COMBO",
                        "technique=great_sword_combo step=3 target=" + target.getName().getString());
                float bonus = (float) this.clone.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.5f;
                if (bonus > 0.0f && target.isAlive()) {
                    KillCredit.creditHelper(this.clone, target);
                    target.hurt(this.clone.damageSources().magic(), bonus);
                }
                if (this.clone.level() instanceof ServerLevel level) {
                    level.sendParticles(ParticleTypes.CRIT, target.getX(),
                            target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                            16, 0.4d, 0.4d, 0.4d, 0.08d);
                    level.playSound(null, this.clone.getX(), this.clone.getY(), this.clone.getZ(),
                            SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.8f, 1.0f);
                }
            }
            boolean continues = this.swordComboLeft > 0;
            if (!continues) {
                this.swordComboStep = 0;
            }
            return continues;
        }
        if (this.clone.getRandom().nextFloat() < 0.35f) {
            this.swordComboStep = 1;
            this.swordComboLeft = 1 + this.clone.getRandom().nextInt(2);
            this.swordComboUntil = now + 40L;
            WorkerTrace.event(this.clone, "GREAT_SWORD_COMBO",
                    "technique=great_sword_combo step=1 left=" + this.swordComboLeft
                            + " target=" + target.getName().getString());
            return true;
        }
        return false;
    }
}
