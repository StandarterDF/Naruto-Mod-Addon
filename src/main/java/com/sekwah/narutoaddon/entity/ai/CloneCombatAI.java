package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.CloneSparringAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ParryAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.utility.ChakraDashAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.events.JukenEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.KillCredit;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The tactical brain every fighting clone shares.
 *
 * <p>A clone is not one soldier repeated: the single shadow clone is a duelist, a multi-clone squad
 * splits into vanguards and skirmishers, a chibi copy is a fast hit-and-run fighter, and the copies
 * left by a shadow shuriken are hunters. The role is assigned at summon (and remembered in NBT) and
 * is read here to decide spacing, when to throw a kunai, when a shield is worth raising and how the
 * copy closes on a target.</p>
 *
 * <p>The goals themselves stay small and ask this class for the answer. That keeps the rules in one
 * place: the melee goal, the ranged goal, the shield goal, the blade guard and the kunai thrower
 * cannot drift apart and fight over the clone's hands.</p>
 */
public final class CloneCombatAI {

    /** What kind of fighter a copy is. Assigned at summon; see {@link #effectiveRole}. */
    public enum Role {
        /** Single shadow clone: balanced weapon-and-shield duelist, closes to melee quickly. */
        DUELIST,
        /** Multi-clone front rank: rushes straight in, shield first, uses at most one opening kunai. */
        VANGUARD,
        /** Multi-clone flanker: circles at mid range, throws kunai and darts in when the target is open. */
        SKIRMISHER,
        /** Small unstable copy: fast, erratic, attacks and breaks away instead of standing in reach. */
        CHIBI,
        /** Shadow-shuriken copy: aggressive ambusher that approaches with kunai and finishes in melee. */
        HUNTER,
        /** Adaptive support copy: holds, pulls and debuffs, never attacks while fighters live. */
        SUPPORT
    }

    /** Distance at which a ranged weapon is put away and melee takes over, in blocks. */
    public static final double RANGED_SWAP_RANGE = 3.2d;

    /** Squared helper for the melee switch. */
    private static final double RANGED_SWAP_RANGE_SQR = RANGED_SWAP_RANGE * RANGED_SWAP_RANGE;

    /** Minimum game ticks between two kunai thrown by any clone of the same caster. */
    private static final int SQUAD_KUNAI_COOLDOWN = 22;

    /** Per-clone kunai cooldown by role, in ticks. All are at least 1.5 seconds. */
    private static final int KUNAI_COOLDOWN_DUELIST = 40;
    private static final int KUNAI_COOLDOWN_VANGUARD = 100;
    private static final int KUNAI_COOLDOWN_SKIRMISHER = 34;
    private static final int KUNAI_COOLDOWN_CHIBI = 40;
    private static final int KUNAI_COOLDOWN_HUNTER = 30;

    private static final String KUNAI_READY_TAG = "narutoaddon:clone_kunai_ready";
    private static final String KUNAI_LAST_THROWN_TAG = "narutoaddon:clone_kunai_last";
    private static final String KUNAI_VOLLEY_READY_TAG = "narutoaddon:clone_kunai_volley_ready";

    /** Minato kunai teleport pacing: a short retry when the roll fails, then a real cooldown. */
    private static final String MINATO_TP_READY_TAG = "narutoaddon:clone_minato_tp_ready";
    private static final int MINATO_TP_RETRY = 10;
    private static final int MINATO_TP_COOLDOWN = 120;
    private static final float MINATO_TP_CHANCE = 0.22f;

    /** How long after a blocked shot the clone waits before testing the line again. */
    private static final int KUNAI_BLOCKED_DELAY = 10;

    /** How long a hurt memory keeps a defensive goal up. */
    private static final int HURT_MEMORY_TICKS = 60;

    /** Game time before a copy may spend chakra on another closing dash. */
    private static final String DASH_READY_TAG = "narutoaddon:clone_dash_ready";

    /** Share of the copy's own chakra pool one tactical dash costs. */
    private static final float DASH_CHAKRA_SHARE = 0.06f;

    /** Chakra the self-arts reserve; a dash never eats into it. */
    private static final float CLONE_CHAKRA_RESERVE_SHARE = 0.20f;

    /** Ticks before the same copy may dash again. */
    private static final int DASH_COOLDOWN = 90;

    /** Shared with {@code CloneModes.mitigateBlow}: one Kamui phase action per six seconds. */
    private static final String KAMUI_PHASE_TAG = "narutoaddon:clone_kamui_phase";
    private static final int KAMUI_PHASE_COOLDOWN = 120;
    private static final float KAMUI_STEP_CHAKRA_SHARE = 0.06f;
    private static final double KAMUI_STEP_MIN_RANGE = 4.0d;
    private static final double KAMUI_STEP_MAX_RANGE = 12.0d;
    private static final double KAMUI_STEP_BEHIND = 1.4d;

    /** Per-copy ram after a block. */
    private static final String RAM_READY_TAG = "narutoaddon:clone_ram_ready";
    private static final int RAM_COOLDOWN = 60;
    private static final float RAM_STAMINA_COST = 4.0f;
    private static final double RAM_MAX_DISTANCE = 4.0d;
    private static final float RAM_DAMAGE = 2.0f;

    private CloneCombatAI() {
    }

    /**
     * A support copy normally lays no blows, but one that is already holding a body still has a
     * free hand: while it channels its hold (Shadow Grab, or reeling a weak mob with the chakra
     * thread) it may strike the held target in melee. It never throws kunai or shoots while doing
     * so and stops as soon as the hold ends.
     */
    public static boolean supportStrikesWhileHolding(ShadowCloneEntity clone) {
        if (clone == null) {
            return false;
        }
        return clone.getPersistentData().getBoolean(
                com.sekwah.narutoaddon.util.CloneAdaptiveArts.TAG_HOLDING_SHADOW)
                || clone.getPersistentData().contains(
                com.sekwah.narutoaddon.util.CloneAdaptiveArts.TAG_THREAD_TARGET);
    }

    /** @return whether a support copy is allowed to use melee right now. */
    public static boolean supportMayMelee(ShadowCloneEntity clone) {
        return effectiveRole(clone) != Role.SUPPORT || supportStrikesWhileHolding(clone);
    }

    /**
     * The role the clone actually fights as right now. The persisted role covers normal copies;
     * the chibi flag and the shadow-shuriken hunter flag are physical facts about the body and win
     * over it. Sparring is handled separately because it is a temporary state.
     */
    public static Role effectiveRole(ShadowCloneEntity clone) {
        if (clone.getCombatRole() == Role.SUPPORT) {
            return Role.SUPPORT;
        }
        if (clone.isHunter()) {
            return Role.HUNTER;
        }
        if (clone.isChibi()) {
            return Role.CHIBI;
        }
        Role role = clone.getCombatRole();
        return role == null ? Role.DUELIST : role;
    }

    /** @return whether the copy is an explosive paper-bomb clone that should rush in and pop. */
    public static boolean isRushOnly(ShadowCloneEntity clone) {
        return clone.isExplosive() || CloneSparringAbility.isSparring(clone);
    }

    /**
     * A caster in the Eight Gates or Lightning Mode fills its copies with momentum: those clones
     * stop kiting and flanking, charge straight in and use their dash whenever it is ready.
     */
    public static boolean isRelentless(ShadowCloneEntity clone) {
        if (clone == null) {
            return false;
        }
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null) {
            return false;
        }
        return data.getGateCount() > 0 || ToggleState.isActive(data, LightningModeAbility.ID);
    }

    /**
     * Sage Mode with empty hands turns a palm into Frog Kata: the natural energy around the body
     * extends the strike a little past the arm and shoves the target on impact.
     */
    public static boolean isFrogKata(ShadowCloneEntity clone) {
        if (clone == null || !clone.getMainHandItem().isEmpty()) {
            return false;
        }
        INinjaData data = CloneModes.dataOf(clone);
        return data != null && data.isSageMode();
    }

    /**
     * @return whether the target is a creeper already hissing/fusing. A one-health clone must not
     *     stand next to it: even a strike that pops the creeper would take the copy with the blast.
     *     This is checked by the melee goal before closing and by the ranged goal's distance logic
     *     naturally (it keeps firing from outside the blast).
     */
    public static boolean isFusingCreeper(LivingEntity target) {
        return target instanceof Creeper creeper && creeper.getSwellDir() > 0;
    }

    /**
     * A point directly away from the target at the desired distance, for backing out of reach or
     * escaping a fusing creeper.
     */
    public static Vec3 retreatPoint(ShadowCloneEntity clone, LivingEntity target, double distance) {
        Vec3 away = clone.position().subtract(target.position());
        away = new Vec3(away.x, 0.0d, away.z);
        if (away.lengthSqr() < 1.0E-4d) {
            double angle = clone.getRandom().nextDouble() * Math.PI * 2.0d;
            away = new Vec3(Math.cos(angle), 0.0d, Math.sin(angle));
        }
        return target.position().add(away.normalize().scale(distance));
    }

    /** @return whether two combat copies may act on the same target at once without conflicting. */
    public static boolean wantsRangedCombat(ShadowCloneEntity clone) {
        LivingEntity target = clone.getTarget();
        if (target == null || !target.isAlive() || !clone.canAttack(target)) {
            return false;
        }
        if (clone.isMeditating() || clone.isWorker() || isRushOnly(clone)
                || effectiveRole(clone) == Role.SUPPORT) {
            return false;
        }
        return clone.distanceToSqr(target) > RANGED_SWAP_RANGE_SQR;
    }

    /** Ideal distance a ranged clone tries to hold from its target. */
    public static double rangedIdealDistance(Role role) {
        return switch (role) {
            case SKIRMISHER, HUNTER -> 9.0d;
            case CHIBI -> 6.0d;
            case VANGUARD -> 7.0d;
            case DUELIST -> 8.0d;
            case SUPPORT -> 10.0d;
        };
    }

    /**
     * A kunai is a tactical tool, not the clone's whole fight:
     * <ul>
     *     <li>the squad shares one volley timer, so several copies of the same caster do not all
     *     throw on the same tick and fill the screen with blades;</li>
     *     <li>each copy keeps its own cooldown (at least 1.5 s, longer for a duelist);</li>
     *     <li>a vanguard only throws an opening knife from far away and then closes with melee;</li>
     *     <li>a sparring, explosive or ranged-weapon copy never throws one.</li>
     * </ul>
     */
    public static boolean shouldThrowKunai(ShadowCloneEntity clone) {
        if (clone.level().isClientSide || clone.isMeditating() || clone.isWorker()
                || clone.isExplosive() || CloneSparringAbility.isSparring(clone)
                || effectiveRole(clone) == Role.SUPPORT) {
            return false;
        }
        // A Minato kunai held in either hand is its own throwable: it is not spent and needs no
        // copied kunai pouch.
        boolean minatoKunai = clone.isHoldingMinatoKunai();
        if (!minatoKunai && !clone.hasThrowableKunai()) {
            return false;
        }
        // A bow, crossbow or trident in usable shape is the ranged weapon of choice, unless a
        // Minato kunai is already in one of the clone's hands.
        if (!minatoKunai && clone.getRangedWeaponHand() != null && clone.hasUsableRangedWeapon()) {
            return false;
        }
        LivingEntity target = clone.getTarget();
        if (target == null || !target.isAlive() || !clone.canAttack(target)) {
            return false;
        }
        if (!clone.hasLineOfSight(target)) {
            return false;
        }
        Role role = effectiveRole(clone);
        double distanceSqr = clone.distanceToSqr(target);
        double min = switch (role) {
            case VANGUARD -> 10.0d;
            case SKIRMISHER, HUNTER -> 4.5d;
            case CHIBI -> 5.0d;
            case DUELIST -> 5.5d;
            case SUPPORT -> 99.0d;
        };
        double max = switch (role) {
            case VANGUARD -> 20.0d;
            case SKIRMISHER -> 18.0d;
            case HUNTER -> 16.0d;
            case CHIBI -> 14.0d;
            case DUELIST -> 18.0d;
            case SUPPORT -> 0.0d;
        };
        if (distanceSqr < min * min || distanceSqr > max * max) {
            return false;
        }
        long now = clone.level().getGameTime();
        CompoundTag data = clone.getPersistentData();
        if (data.getLong(KUNAI_READY_TAG) > now) {
            return false;
        }
        if (role == Role.VANGUARD) {
            long last = data.getLong(KUNAI_LAST_THROWN_TAG);
            if (last != 0L && now - last < 200L) {
                return false;
            }
        }
        Player owner = clone.getOwner();
        if (owner != null && owner.getPersistentData().getLong(KUNAI_VOLLEY_READY_TAG) > now) {
            return false;
        }
        return true;
    }

    /** Records a throw and starts both the per-clone and the squad cooldowns. */
    public static void onKunaiThrown(ShadowCloneEntity clone) {
        long now = clone.level().getGameTime();
        Role role = effectiveRole(clone);
        int cooldown = switch (role) {
            case VANGUARD -> KUNAI_COOLDOWN_VANGUARD;
            case SKIRMISHER -> KUNAI_COOLDOWN_SKIRMISHER;
            case CHIBI -> KUNAI_COOLDOWN_CHIBI;
            case HUNTER -> KUNAI_COOLDOWN_HUNTER;
            case DUELIST -> KUNAI_COOLDOWN_DUELIST;
            case SUPPORT -> 200;
        };
        CompoundTag data = clone.getPersistentData();
        data.putLong(KUNAI_READY_TAG, now + cooldown + clone.getRandom().nextInt(8));
        data.putLong(KUNAI_LAST_THROWN_TAG, now);
        Player owner = clone.getOwner();
        if (owner != null) {
            owner.getPersistentData().putLong(KUNAI_VOLLEY_READY_TAG, now + SQUAD_KUNAI_COOLDOWN);
        }
        LivingEntity target = clone.getTarget();
        WorkerTrace.event(clone, "KUNAI_THROW",
                "technique=kunai role=" + role.name()
                        + " cooldown=" + cooldown + "t"
                        + " target=" + (target == null ? "?" : target.getName().getString()));
    }

    /** Puts the thrower on a short pause after it sees a friendly body in its line. */
    public static void delayKunaiAfterBlockedShot(ShadowCloneEntity clone) {
        long now = clone.level().getGameTime();
        clone.getPersistentData().putLong(KUNAI_READY_TAG, now + KUNAI_BLOCKED_DELAY);
    }

    /**
     * Whether a clone holding Minato's kunai may consider flying to a kunai it already planted.
     * The geometry lives on the entity (a stuck blade closer to the target than the clone is),
     * while pacing is kept here so the teleport does not fire on every throw.
     */
    public static boolean canConsiderMinatoTeleport(ShadowCloneEntity clone) {
        if (clone.level().isClientSide || !clone.isHoldingMinatoKunai()
                || clone.isMeditating() || clone.isWorker()
                || clone.isExplosive() || CloneSparringAbility.isSparring(clone)
                || effectiveRole(clone) == Role.SUPPORT) {
            return false;
        }
        if (!clone.hasStuckMinatoKunaiNearTarget()) {
            return false;
        }
        return clone.getPersistentData().getLong(MINATO_TP_READY_TAG) <= clone.level().getGameTime();
    }

    /** Rolls the teleport chance and writes either the long cooldown or a short retry pause. */
    public static boolean rollMinatoTeleport(ShadowCloneEntity clone) {
        long now = clone.level().getGameTime();
        CompoundTag data = clone.getPersistentData();
        if (clone.getRandom().nextFloat() >= MINATO_TP_CHANCE) {
            data.putLong(MINATO_TP_READY_TAG, now + MINATO_TP_RETRY);
            return false;
        }
        data.putLong(MINATO_TP_READY_TAG,
                now + MINATO_TP_COOLDOWN + clone.getRandom().nextInt(40));
        return true;
    }

    /** Records a Minato-kunai teleport in the clone trace. */
    public static void onMinatoTeleported(ShadowCloneEntity clone) {
        LivingEntity target = clone.getTarget();
        WorkerTrace.event(clone, "MINATO_TELEPORT",
                "technique=minato_kunai target="
                        + (target == null ? "?" : target.getName().getString()));
    }

    /**
     * Checks the ballistic lane for the caster, siblings and friends, so a clone does not throw a
     * kunai or loose an arrow into the back of the ninja it is protecting. Shared by the kunai
     * thrower and the bow/trident goal.
     */
    public static boolean isShotLineClear(ShadowCloneEntity clone, LivingEntity target) {
        Player owner = clone.getOwner();
        if (owner == null || target == null) {
            return true;
        }
        Vec3 from = clone.getEyePosition();
        Vec3 to = target.getEyePosition();
        Vec3 line = to.subtract(from);
        double lengthSqr = line.lengthSqr();
        if (lengthSqr < 1.0E-4d) {
            return true;
        }
        double range = Math.sqrt(lengthSqr);
        AABB box = clone.getBoundingBox().inflate(range + 1.5d);
        List<LivingEntity> nearby = clone.level().getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate != clone && candidate != target && candidate.isAlive()
                        && (candidate == owner
                        || (candidate instanceof ShadowCloneEntity other && other.isOwnedBy(owner))
                        || Friends.isOwnSide(owner, candidate)));
        for (LivingEntity ally : nearby) {
            Vec3 centre = ally.getBoundingBox().getCenter();
            double along = centre.subtract(from).dot(line) / lengthSqr;
            if (along <= 0.05d || along >= 0.95d) {
                continue;
            }
            Vec3 closest = from.add(line.scale(along));
            if (closest.distanceToSqr(centre) <= 1.0d) {
                return false;
            }
        }
        return true;
    }

    /**
     * A shield is worth raising while the enemy is close enough to matter, or right after a blow.
     * It is dropped for a bow/crossbow draw because both hands cannot hold a use action at once,
     * but it may stay up while throwing a kunai: a thrown knife does not need a use animation.
     */
    public static boolean wantsShieldUp(ShadowCloneEntity clone) {
        if (clone.isMeditating() || clone.isWorker() || isRushOnly(clone)
                || effectiveRole(clone) == Role.SUPPORT) {
            return false;
        }
        if (!(clone.getOffhandItem().getItem() instanceof ShieldItem)) {
            return false;
        }
        if (clone.wantsToShoot() || clone.isUsingRangedWeapon()) {
            return false;
        }
        LivingEntity target = clone.getTarget();
        if (target != null && target.isAlive()) {
            double distanceSqr = clone.distanceToSqr(target);
            if (distanceSqr <= 12.0d * 12.0d) {
                return true;
            }
            // A skeleton, pillager or archer player is dangerous long before it is in sword reach:
            // walk in behind the shield rather than taking the first arrow bare-handed.
            if (distanceSqr <= 20.0d * 20.0d && targetUsesProjectiles(target)) {
                return true;
            }
        }
        return recentlyHurt(clone);
    }

    /** @return whether the target is a mob or player that shoots arrows, bolts or tridents. */
    private static boolean targetUsesProjectiles(LivingEntity target) {
        if (target instanceof RangedAttackMob) {
            return true;
        }
        ItemStack held = target.getMainHandItem();
        return held.getItem() instanceof ProjectileWeaponItem || held.getItem() instanceof TridentItem;
    }

    /** A sword is held in guard only when a blow is close and the clone is not shooting. */
    public static boolean wantsBladeGuard(ShadowCloneEntity clone) {
        if (clone.isMeditating() || isRushOnly(clone)
                || effectiveRole(clone) == Role.SUPPORT) {
            return false;
        }
        if (clone.isUsingRangedWeapon() || clone.wantsToShoot()) {
            return false;
        }
        if (!ParryAbility.hasSword(clone)) {
            return false;
        }
        LivingEntity target = clone.getTarget();
        if (target != null && target.isAlive()
                && clone.distanceToSqr(target) <= 3.5d * 3.5d) {
            return true;
        }
        return recentlyHurt(clone);
    }

    private static boolean recentlyHurt(ShadowCloneEntity clone) {
        return clone.getLastHurtByMob() != null
                && clone.tickCount - clone.getLastHurtByMobTimestamp() <= HURT_MEMORY_TICKS;
    }

    /**
     * How far a copy can reach a target with its hand or blade. Slightly longer than the vanilla
     * mob formula so a clone holding a sword fights like a swordfighter rather than stopping short
     * of the target; chibi copies have a shorter arm.
     */
    public static double meleeReach(ShadowCloneEntity clone, LivingEntity target) {
        double reach = 2.0d + Math.max(0.0d, target.getBbWidth() - 0.6d) * 0.5d;
        if (clone.isChibi()) {
            reach *= 0.8d;
        }
        if (isFrogKata(clone)) {
            reach += 0.35d;
        }
        if (JukenEvents.isCloneGentleFist(clone)) {
            reach += 0.25d;
        }
        return reach;
    }

    /** Ticks between melee swings; base is one second and open-mode attack speed shortens it. */
    public static int meleeAttackCooldown(ShadowCloneEntity clone) {
        Role role = effectiveRole(clone);
        int base = role == Role.CHIBI ? 16 : 20;
        double speed = clone.getAttributeValue(Attributes.ATTACK_SPEED);
        double scale = Math.max(1.0d, speed / 4.0d);
        return Math.max(8, Mth.ceil(base / scale));
    }

    /**
     * The point a melee copy paths to. Far away it simply chases the target; inside nine blocks it
     * aims for a point on a ring around the target, with a per-copy angle, so a squad surrounds
     * its prey instead of forming a queue straight behind the first clone. A rush-only copy
     * (explosive or sparring) ignores the ring and runs straight in.
     *
     * <p>Skirmishers, hunters and chibi copies prefer the target's back; any copy facing a target
     * that has its shield raised does the same. Vanguards and duelists otherwise take a golden-angle
     * sector around the target so the front rank spreads out.</p>
     */
    public static Vec3 meleeApproachPoint(ShadowCloneEntity clone, LivingEntity target,
                                          double distanceSqr) {
        if (isRushOnly(clone) || isRelentless(clone) || distanceSqr > 81.0d) {
            return target.position();
        }
        double angle = baseApproachAngle(clone, target);
        if (effectiveRole(clone) == Role.CHIBI) {
            // The unstable small copy zigzags: each repath picks a slightly different arc.
            angle += (clone.getRandom().nextDouble() - 0.5d) * 1.4d;
        }
        double radius = 0.85d + target.getBbWidth() * 0.35d;
        return target.position().add(Math.cos(angle) * radius, 0.0d, Math.sin(angle) * radius);
    }

    /** The direction around the target from which this copy should approach. */
    private static double baseApproachAngle(ShadowCloneEntity clone, LivingEntity target) {
        Role role = effectiveRole(clone);
        boolean backstab = target.isBlocking()
                || (!isRelentless(clone)
                && (role == Role.SKIRMISHER || role == Role.HUNTER || role == Role.CHIBI));
        double golden = clone.getId() * 2.399963229728653d;
        if (!backstab) {
            return golden;
        }
        Vec3 look = target.getLookAngle();
        double base = look.horizontalDistanceSqr() < 1.0E-4d
                ? golden
                : Math.atan2(look.z, look.x) + Math.PI;
        // Three flank angles behind the target, spread by copy id so two flankers do not stack.
        double spread = ((clone.getId() % 3) - 1) * 0.4d;
        return base + spread;
    }

    /**
     * Spends a little of the copy's own chakra on a real Instant Dash (Shunshin) toward its target:
     * the copy slips along a straight line toward the target, stopping at the first solid obstacle
     * or within melee range, the way {@link ChakraDashAbility} does for its caster. The caster must
     * have unlocked the dash node. The reserve the self-arts keep is never touched, there is a
     * mastery-reduced cooldown, and the copy does not dash while holding up a shield, charging a
     * weapon, in liquid or in the air.
     *
     * @return whether a dash was started
     */
    public static boolean tryChakraDash(ShadowCloneEntity clone, LivingEntity target) {
        if (clone.level().isClientSide || target == null || !target.isAlive()) {
            return false;
        }
        if (clone.isMeditating() || clone.isWorker() || isRushOnly(clone)
                || clone.isPassenger() || clone.isInWater() || clone.isInLava()
                || !clone.onGround()) {
            return false;
        }
        if (clone.isUsingItem() || !clone.hasLineOfSight(target)) {
            return false;
        }
        if (Math.abs(target.getY() - clone.getY()) > 3.0d) {
            return false;
        }
        INinjaData ninjaData = CloneModes.dataOf(clone);
        if (ninjaData == null || !AbilityUnlocks.isUnlocked(ninjaData, ChakraDashAbility.ID)) {
            return false;
        }
        long now = clone.level().getGameTime();
        if (clone.getPersistentData().getLong(DASH_READY_TAG) > now) {
            return false;
        }
        double distanceSqr = clone.distanceToSqr(target);
        double distance = Math.sqrt(distanceSqr);
        if (distance < 4.0d || distance > 12.0d) {
            return false;
        }
        // Aim to land just inside melee reach rather than through the target; mastery lengthens the
        // dash exactly like the player technique.
        double maxDistance = Mastery.scaledBonus(ninjaData, ChakraDashAbility.ID, 6.0f);
        double wanted = Math.min(maxDistance, distance - 1.5d);
        if (wanted < 1.0d) {
            return false;
        }
        Vec3 toward = new Vec3(target.getX() - clone.getX(), 0.0d, target.getZ() - clone.getZ());
        if (toward.lengthSqr() < 1.0E-4d) {
            return false;
        }
        toward = toward.normalize();
        // Slide a few tenths at a time and stop at the first solid block, same step size as the
        // player dash; a dash blocked after less than a block is not worth any chakra.
        Vec3 start = clone.position();
        Vec3 cursor = start;
        double travelled = 0.0d;
        while (travelled < wanted) {
            double step = Math.min(0.45d, wanted - travelled);
            Vec3 next = cursor.add(toward.scale(step));
            AABB box = clone.getBoundingBox().move(next.subtract(start));
            if (!clone.level().noCollision(clone, box)) {
                break;
            }
            cursor = next;
            travelled += step;
        }
        if (travelled < 0.75d) {
            return false;
        }
        float max = Math.max(1.0f, clone.getMaxCloneChakra());
        float cost = Math.max(2.0f, max * DASH_CHAKRA_SHARE);
        if (clone.getCloneChakra() - cost < max * CLONE_CHAKRA_RESERVE_SHARE) {
            return false;
        }
        if (!clone.useCloneChakra(cost)) {
            return false;
        }
        clone.getNavigation().stop();
        clone.teleportTo(cursor.x, cursor.y, cursor.z);
        Vec3 velocity = clone.getDeltaMovement();
        clone.setDeltaMovement(velocity.x + toward.x * 0.4d, velocity.y,
                velocity.z + toward.z * 0.4d);
        clone.hasImpulse = true;
        clone.hurtMarked = true;
        clone.fallDistance = 0.0f;
        int cooldown = Mastery.reduceCooldown(ninjaData, ChakraDashAbility.ID.toString(), DASH_COOLDOWN);
        clone.getPersistentData().putLong(DASH_READY_TAG,
                now + cooldown + clone.getRandom().nextInt(30));
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CLOUD, start.x, start.y + 0.4d, start.z,
                    12, 0.3d, 0.4d, 0.3d, 0.02d);
            level.sendParticles(ParticleTypes.CLOUD, cursor.x, cursor.y + 0.4d, cursor.z,
                    12, 0.3d, 0.4d, 0.3d, 0.02d);
            level.playSound(null, start.x, start.y, start.z, SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.PLAYERS, 0.5f, 1.7f);
        }
        WorkerTrace.event(clone, "CHAKRA_DASH",
                "technique=chakra_dash cost=" + String.format(java.util.Locale.ROOT, "%.1f", cost)
                        + " travelled=" + String.format(java.util.Locale.ROOT, "%.2f", travelled)
                        + " target=" + target.getName().getString());
        return true;
    }

    /**
     * A copy whose caster wears the Kamui phasing stance slips through its target and reappears
     * behind it. The step shares the six-second phasing budget with the copy's phase dodge, stops
     * short of solid blocks, and is paid out of the copy's own chakra above the self-arts reserve.
     *
     * @return whether the copy stepped through
     */
    public static boolean tryKamuiPhaseStep(ShadowCloneEntity clone, LivingEntity target) {
        if (clone == null || target == null || clone.level().isClientSide
                || !(clone.level() instanceof ServerLevel level)) {
            return false;
        }
        if (!target.isAlive() || !clone.isAlive()) {
            return false;
        }
        if (clone.isWorker() || clone.isMeditating() || clone.isPassenger()
                || clone.isUsingItem() || clone.isInWater() || clone.isInLava()
                || !clone.onGround() || !clone.hasLineOfSight(target)) {
            return false;
        }
        double distanceSqr = clone.distanceToSqr(target);
        if (distanceSqr < KAMUI_STEP_MIN_RANGE * KAMUI_STEP_MIN_RANGE
                || distanceSqr > KAMUI_STEP_MAX_RANGE * KAMUI_STEP_MAX_RANGE) {
            return false;
        }
        if (Math.abs(target.getY() - clone.getY()) > 3.0d) {
            return false;
        }
        INinjaData ninjaData = CloneModes.dataOf(clone);
        if (ninjaData == null || !KamuiPhaseAbility.isActive(ninjaData)) {
            return false;
        }
        long now = level.getGameTime();
        if (clone.getPersistentData().getLong(KAMUI_PHASE_TAG) > now) {
            return false;
        }
        float max = Math.max(1.0f, clone.getMaxCloneChakra());
        float cost = Math.max(3.0f, max * KAMUI_STEP_CHAKRA_SHARE);
        if (clone.getCloneChakra() - cost < max * CLONE_CHAKRA_RESERVE_SHARE) {
            return false;
        }
        Vec3 look = target.getLookAngle();
        Vec3 flatLook = new Vec3(look.x, 0.0d, look.z);
        if (flatLook.lengthSqr() < 1.0e-4d) {
            Vec3 fromTarget = clone.position().subtract(target.position());
            flatLook = new Vec3(fromTarget.x, 0.0d, fromTarget.z);
        }
        if (flatLook.lengthSqr() < 1.0e-4d) {
            return false;
        }
        flatLook = flatLook.normalize();
        Vec3 behind = target.position().subtract(flatLook.scale(KAMUI_STEP_BEHIND));
        Vec3 side = new Vec3(-flatLook.z, 0.0d, flatLook.x);
        Vec3[] candidates = {
                behind,
                behind.add(side.scale(0.9d)),
                behind.add(side.scale(-0.9d))
        };
        for (Vec3 candidate : candidates) {
            AABB moved = clone.getBoundingBox().move(candidate.subtract(clone.position()));
            if (!level.noCollision(clone, moved)) {
                continue;
            }
            if (!clone.useCloneChakra(cost)) {
                return false;
            }
            Vec3 start = clone.position();
            clone.getNavigation().stop();
            clone.teleportTo(candidate.x, candidate.y, candidate.z);
            clone.setDeltaMovement(0.0d, 0.0d, 0.0d);
            clone.hasImpulse = true;
            clone.hurtMarked = true;
            clone.fallDistance = 0.0f;
            clone.getPersistentData().putLong(KAMUI_PHASE_TAG, now + KAMUI_PHASE_COOLDOWN);
            double startY = start.y + clone.getBbHeight() * 0.5d;
            double endY = candidate.y + clone.getBbHeight() * 0.5d;
            level.sendParticles(ParticleTypes.PORTAL, start.x, startY, start.z,
                    14, 0.3d, 0.45d, 0.3d, 0.04d);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, start.x, startY, start.z,
                    6, 0.25d, 0.35d, 0.25d, 0.01d);
            level.sendParticles(ParticleTypes.PORTAL, candidate.x, endY, candidate.z,
                    14, 0.3d, 0.45d, 0.3d, 0.04d);
            level.sendParticles(ParticleTypes.SMOKE, candidate.x, endY, candidate.z,
                    8, 0.25d, 0.3d, 0.25d, 0.02d);
            level.playSound(null, start.x, start.y, start.z, SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.PLAYERS, 0.55f, 1.5f);
            WorkerTrace.event(clone, "KAMUI_PHASE_STEP",
                    "technique=kamui_phase cost=" + String.format(java.util.Locale.ROOT, "%.1f", cost)
                            + " target=" + target.getName().getString());
            return true;
        }
        return false;
    }

    /**
     * A copy that just caught a blow on its shield or open palms answers with a short ram: the
     * attacker is shoved back, slowed to its knees for a moment and takes a small credited blow.
     * Paid from the copy's own stamina with a per-copy cooldown.
     */
    public static void ramBlockedAttacker(ShadowCloneEntity clone, LivingEntity attacker) {
        if (clone == null || attacker == null || clone.level().isClientSide
                || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        if (!clone.isAlive() || !attacker.isAlive() || attacker == clone) {
            return;
        }
        Player caster = clone.getOwner();
        if (caster == null || attacker == caster || Friends.isOwnSide(caster, attacker)) {
            return;
        }
        if (attacker instanceof ShadowCloneEntity other && other.isOwnedBy(caster)) {
            return;
        }
        if (clone.distanceToSqr(attacker) > RAM_MAX_DISTANCE * RAM_MAX_DISTANCE) {
            return;
        }
        long now = level.getGameTime();
        CompoundTag tag = clone.getPersistentData();
        if (tag.getLong(RAM_READY_TAG) > now) {
            return;
        }
        if (clone.getCloneStamina() < RAM_STAMINA_COST
                || !clone.useCloneStamina(RAM_STAMINA_COST)) {
            return;
        }
        tag.putLong(RAM_READY_TAG, now + RAM_COOLDOWN);
        Vec3 dir = attacker.position().subtract(clone.position());
        dir = new Vec3(dir.x, 0.0d, dir.z);
        if (dir.lengthSqr() < 1.0e-4d) {
            Vec3 look = clone.getLookAngle();
            dir = new Vec3(look.x, 0.0d, look.z);
        }
        if (dir.lengthSqr() < 1.0e-4d) {
            double angle = clone.getRandom().nextDouble() * Math.PI * 2.0d;
            dir = new Vec3(Math.cos(angle), 0.0d, Math.sin(angle));
        } else {
            dir = dir.normalize();
        }
        attacker.push(dir.x * 0.95d, 0.25d, dir.z * 0.95d);
        attacker.hurtMarked = true;
        attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2, false, true));
        float damage = ChakraScaling.scaleFlat(CloneModes.dataOf(clone), RAM_DAMAGE);
        KillCredit.creditHelper(clone, attacker);
        attacker.hurt(clone.damageSources().magic(), damage);
        double y = attacker.getY() + attacker.getBbHeight() * 0.55d;
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, attacker.getX(), y, attacker.getZ(),
                3, 0.3d, 0.25d, 0.3d, 0.0d);
        level.sendParticles(ParticleTypes.CRIT, attacker.getX(), y, attacker.getZ(),
                8, 0.3d, 0.3d, 0.3d, 0.05d);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.7f, 1.2f);
        WorkerTrace.event(clone, "SHIELD_RAM",
                "target=" + attacker.getName().getString()
                        + " damage=" + String.format(java.util.Locale.ROOT, "%.1f", damage));
    }
}
