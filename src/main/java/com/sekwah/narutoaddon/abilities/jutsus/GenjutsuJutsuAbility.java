package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutoaddon.world.WorldEnvironment;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Genjutsu: the illusion that turns a hostile mob into a friend, or at least into somebody else's
 * problem.
 *
 * <p>It is cast at whatever the ninja is looking at, within a short range, and it takes hold of the
 * mob's senses for half a minute. For that half minute the victim cannot see players at all - it will
 * not acquire them as targets and any target it already has on one is dropped - and it is instead
 * pointed at the nearest other mob, which it attacks with whatever it normally attacks with. The
 * actual behaviour lives in {@link GenjutsuEvents}; this class is only the cast.</p>
 *
 * <p>A mastered genjutsu is no longer a single target: once half the technique has been learned the
 * seal can be held, and everything inside the caster's cone of sight is caught at once. The hold also
 * deepens the illusion, so a long seal leaves its victims confused for longer after it is released.</p>
 *
 * <p>It is deliberately not a combat technique on its own: a genjutsu ninja does not kill with it,
 * they make a fight break out somewhere else and walk away from it.</p>
 */
public class GenjutsuJutsuAbility extends Ability implements Ability.Channeled {
    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }


    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "genjutsu");

    /** Chakra for one cast. */
    public static final float CHAKRA_COST = 35.0f;

    /**
     * How much of the caster's own health a victim may still have and be taken. A mind is easier to
     * bend than a body is to break, but not without a limit: a fresh genjutsu reaches a victim with
     * five quarters of the caster's health at most. The old three quarters left a novice unable to
     * take even a zombie or a pillager (20-24 health against a 20-health caster), which read as the
     * technique simply not working on the first raiders they met.
     */
    public static final float HP_CAP_START = 1.25f;

    /** The same ceiling at full mastery: an illusionist can take something three times their size. */
    public static final float HP_CAP_MAX = 3.0f;

    /**
     * An open eye multiplies the whole curve rather than just its end: a Sharingan reads a mind
     * four thirds as deep at any level of practice, a Rinnegan five thirds.
     */
    public static final float SHARINGAN_HP_CAP_MULTIPLIER = 4.0f / 3.0f;
    public static final float RINNEGAN_HP_CAP_MULTIPLIER = 5.0f / 3.0f;

    /**
     * How much longer an illusion holds under an open eye. The eye's own mastery lengthens it: a
     * fresh Sharingan doubles the duration and a mastered one triples it; a fresh Rinnegan triples
     * it and a mastered one makes it five times as long.
     */
    public static final float SHARINGAN_DURATION_START = 2.0f;
    public static final float SHARINGAN_DURATION_MAX = 3.0f;
    public static final float RINNEGAN_DURATION_START = 3.0f;
    public static final float RINNEGAN_DURATION_MAX = 5.0f;

    /** How far the ninja can reach with the technique. */
    public static final double RANGE = 24.0d;

    /** How much further a full moon lets an illusion reach. */
    public static final double MOON_RANGE_BONUS = 0.25d;

    /** How long the illusion lasts, in ticks. */
    public static final int DURATION = 20 * 30;

    /** Mastery from which the seal can be held to catch everything in the caster's sight. */
    public static final float MASS_MASTERY = 0.5f;

    /** Extra duration a held mass illusion earns per tick, and the ceiling it can reach. */
    private static final int HELD_BONUS_PER_TICK = 5;
    private static final int HELD_BONUS_MAX = 20 * 20;

    /** The most minds one mass cast will hold at once. */
    private static final int MAX_MASS_TARGETS = 8;

    /** Chakra burnt for every tick past the opening one. */
    private static final float UPKEEP = 0.8f;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    /**
     * The technique announces itself on the action bar with the name of the mind it took
     * ({@code jutsu.genjutsu.cast}). The generic "Вы применили %s" line would land on top of that and
     * replace the only useful part of the message, so the generic one is switched off here.
     */
    @Override
    public boolean logInChat() {
        return false;
    }

    /**
     * The hold itself is silent too: the technique only speaks when it actually takes a mind.
     * Without this the base channel messages would print "Вы начинаете удерживать Гендзюцу!"
     * and "Вы прекратили удерживать Гендзюцу!" around the target line.
     */
    @Override
    public boolean hideChannelMessages() {
        return true;
    }

    /**
     * A non-mastered cast is aimed at a mind, not at the air: without a victim in the crosshair the
     * hold never opens, so no cast can be paid for and announced while it does nothing. A mastered
     * caster may open the seal with nothing in sight and sweep whatever walks into view later.
     */
    @Override
    public boolean canStartChannel(Player player, INinjaData ninjaData) {
        if (!super.canStartChannel(player, ninjaData)) {
            return false;
        }
        if (this.masteryLevel(ninjaData) >= MASS_MASTERY) {
            return true;
        }
        if (findTarget(player) != null || findPlayerTarget(player) != null) {
            return true;
        }
        LivingEntity friend = aimedFriend(player);
        Component refusal = friend != null
                ? Component.translatable("jutsu.fail.genjutsu.friend",
                        friend.getDisplayName().copy().withStyle(ChatFormatting.YELLOW))
                : Component.translatable("jutsu.fail.genjutsu.notarget",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW));
        player.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
        return false;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        boolean mass = this.masteryLevel(ninjaData) >= MASS_MASTERY;
        Mob target = findTarget(player);
        // Null while the server refuses illusions on players, see findPlayerTarget.
        Player playerTarget = findPlayerTarget(player);
        boolean opening = chargeAmount <= 0;
        // A tap asks for an illusion right now, a hold (chargeAmount 0 or more) keeps sweeping
        // afterwards. Only a mastered caster may open an empty hold; a tap always needs a victim,
        // otherwise it would be paid for and announced while it does nothing.
        boolean tap = chargeAmount < 0;
        // A cast needs something to take hold of. `opening` also covers a hold that opens and is
        // released inside one tick: that path never went through the tap branch and used to pay for
        // an empty cast. A mastered (mass) caster is the exception - the seal may be opened and
        // swept across whatever enters their sight afterwards.
        if (opening && (tap || !mass) && target == null && playerTarget == null) {
            // Three different reasons can leave the caster with nothing to take, and they deserve
            // three different answers: a friend under the gaze is not a missing target, and a player
            // under the gaze may be refused by the server rather than by the absence of a body.
            LivingEntity friend = aimedFriend(player);
            net.minecraft.network.chat.MutableComponent refusal;
            if (friend != null) {
                refusal = Component.translatable("jutsu.fail.genjutsu.friend",
                        friend.getDisplayName().copy().withStyle(ChatFormatting.YELLOW));
            } else if (!NarutoConfig.genjutsuOnPlayers && aimedPlayer(player) != null) {
                refusal = Component.translatable("jutsu.fail.genjutsu.players_disabled");
            } else {
                refusal = Component.translatable("jutsu.fail.genjutsu.notarget",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW));
            }
            player.displayClientMessage(refusal.withStyle(ChatFormatting.RED), true);
            return false;
        }
        LivingEntity activeTarget = playerTarget != null ? playerTarget : target;
        // A mind that sits on more life than the illusion can hold is out of reach: the ceiling grows
        // with practice and further still with an open eye, see hpCap.
        if (activeTarget != null && !canHold(player, activeTarget, ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.genjutsu.toostrong",
                    activeTarget.getDisplayName().copy().withStyle(ChatFormatting.YELLOW),
                    formatHpCap(ninjaData)).withStyle(ChatFormatting.RED), true);
            return false;
        }
        // A mind that GenjutsuEvents#apply will refuse must be refused here, before the chakra is
        // spent: paying for a cast that then returns false used to be a silent no-op.
        if (activeTarget instanceof Mob mob && GenjutsuEvents.isIllusionImmune(mob)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.genjutsu.immune",
                    mob.getDisplayName().copy().withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (activeTarget != null && GenjutsuEvents.isKaiShielded(activeTarget)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.genjutsu.kai_shield",
                    activeTarget.getDisplayName().copy().withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // A fresh tap on a mind this caster already holds is refused. A mass caster tapping the menu
        // is the same single-mind cast, so the refusal covers it too; only an opened hold may keep
        // sweeping, and even then the aimed mind is left alone by GenjutsuEvents#apply.
        if (activeTarget != null && opening && (tap || !mass)) {
            boolean under = (activeTarget instanceof Mob mob && GenjutsuEvents.isHeldBy(mob, player))
                    || (activeTarget instanceof Player p && GenjutsuEvents.isHeldBy(p, player));
            if (under) {
                player.displayClientMessage(Component.translatable("jutsu.fail.genjutsu.active",
                        activeTarget.getDisplayName().copy().withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
                return false;
            }
        }
        // Holding the seal to sweep several minds is a mastered technique.
        if (!mass && !opening) {
            player.displayClientMessage(Component.translatable("jutsu.fail.genjutsu.hold_locked")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, opening ? CHAKRA_COST : UPKEEP);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    /**
     * The illusion is laid while the seal is held. A caster below half mastery only reaches the one
     * mob under the crosshair; a mastered caster holds the seal and catches everything in the cone
     * of their sight, and the longer the seal is kept the longer the illusion clings afterwards.
     */
    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        if (ticksChanneled % 10 != 0) {
            return;
        }
        boolean mass = this.masteryLevel(ninjaData) >= MASS_MASTERY;
        int limit = mass ? MAX_MASS_TARGETS : 1;
        int duration = DURATION + (mass ? Math.min(HELD_BONUS_MAX, ticksChanneled * HELD_BONUS_PER_TICK) : 0);
        // Practice makes the hold last longer; the eye multipliers below still apply on top.
        duration = Math.round(duration * Mastery.durationFactor(ninjaData, this));
        // An open eye reads the mind it is taking hold of far more deeply, and the eye's own
        // practice deepens that reach: Sharingan x2 at the first cast up to x3, Rinnegan x3 up to x5.
        boolean rinnegan = RinneganAbility.isActive(ninjaData);
        duration = Math.round(duration * this.eyeDurationMultiplier(ninjaData));
        for (Mob target : findTargets(player, hpCap(ninjaData), limit)) {
            if (!GenjutsuEvents.apply(player, target, duration, rinnegan)) {
                // Already held (or immune): the illusion did not land, so nothing is announced.
                continue;
            }
            tryTame(player, target);
            player.displayClientMessage(Component.translatable("jutsu.genjutsu.cast",
                    target.getDisplayName().copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
            level.sendParticles(ParticleTypes.ENCHANT, target.getX(),
                    target.getY() + target.getBbHeight(), target.getZ(),
                    30, 0.5d, 0.4d, 0.5d, 0.4d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
        if (NarutoConfig.genjutsuOnPlayers) {
            Player playerVictim = findPlayerTarget(player);
            if (playerVictim != null && !canHold(player, playerVictim, ninjaData)) {
                // Too much life in the mind to be held: the sweep simply passes over it.
                playerVictim = null;
            }
            if (playerVictim != null && GenjutsuEvents.apply(player, playerVictim, duration)) {
                player.displayClientMessage(Component.translatable("jutsu.genjutsu.cast",
                        playerVictim.getDisplayName().copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                        .withStyle(ChatFormatting.DARK_PURPLE), true);
                level.sendParticles(ParticleTypes.ENCHANT, playerVictim.getX(),
                        playerVictim.getY() + playerVictim.getBbHeight(), playerVictim.getZ(),
                        30, 0.5d, 0.4d, 0.5d, 0.4d);
                level.playSound(null, playerVictim.getX(), playerVictim.getY(), playerVictim.getZ(),
                        SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
        }
    }

    /**
     * A mob that just cut down one of the caster's shadow clones is caught in the same illusion the
     * caster could have laid with Genjutsu: the same health ceiling, mastery- and eye-scaled
     * duration, Rinnegan aftereffects, taming of animals and visible/audible feedback. The caller
     * rolls the eye's chance and checks that the caster knows Genjutsu.
     *
     * @return whether the illusion actually landed
     */
    public boolean subdueCloneKiller(Player caster, INinjaData ninjaData, Mob victim) {
        if (!(caster.level() instanceof ServerLevel level)) {
            return false;
        }
        if (!this.canHold(caster, victim, ninjaData)) {
            return false;
        }
        int duration = Math.round(DURATION * Mastery.durationFactor(ninjaData, this));
        duration = Math.round(duration * this.eyeDurationMultiplier(ninjaData));
        boolean rinnegan = RinneganAbility.isActive(ninjaData);
        if (!GenjutsuEvents.apply(caster, victim, duration, rinnegan)) {
            return false;
        }
        GenjutsuEvents.markChainSource(victim, rinnegan);
        tryTame(caster, victim);
        caster.displayClientMessage(Component.translatable("jutsu.genjutsu.cast",
                victim.getDisplayName().copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                .withStyle(ChatFormatting.DARK_PURPLE), true);
        level.sendParticles(ParticleTypes.ENCHANT, victim.getX(),
                victim.getY() + victim.getBbHeight(), victim.getZ(),
                30, 0.5d, 0.4d, 0.5d, 0.4d);
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.7f);
        return true;
    }

    /** A tap lays one illusion; a hold is handled tick by tick. */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (ticksActive < 0) {
            handleChannelling(player, ninjaData, 0);
        }
    }

    /** How many minds a mass cast may take at this mastery: three at first, ten when mastered. */
    public static int massTargetLimit(float mastery) {
        return 3 + Math.round(Mth.clamp(mastery, 0.0f, 1.0f) * 7.0f);
    }

    /** Mass-genjutsu reach grows from five blocks at the start to fifteen when mastered. */
    public static double massRange(float mastery) {
        return 5.0d + 10.0d * Mth.clamp(mastery, 0.0f, 1.0f);
    }

    /**
     * Eligible bodies in proximity-weighted random order, without replacement.
     *
     * <p>This is the sweep used by the Rinnegan's mass-genjutsu technique: no ray and no cone, just
     * living monsters that are not on the caster's side. A close mob carries more weight than a far
     * one, so a nearby crowd collectively dominates a distant singleton. The caller takes the first
     * mastery-dependent number of entries; every selected body is removed before the next draw.</p>
     */
    public static List<Mob> massTargets(Player caster, float mastery) {
        double range = massRange(mastery);
        double rangeSqr = range * range;
        List<Mob> remaining = new ArrayList<>();
        for (LivingEntity candidate : caster.level().getEntitiesOfClass(LivingEntity.class,
                caster.getBoundingBox().inflate(range))) {
            if (candidate instanceof Mob mob && isMassTarget(caster, candidate, rangeSqr)) {
                remaining.add(mob);
            }
        }
        List<Mob> ordered = new ArrayList<>(remaining.size());
        while (!remaining.isEmpty()) {
            double totalWeight = 0.0d;
            for (Mob candidate : remaining) {
                totalWeight += massWeight(candidate.distanceTo(caster));
            }
            double roll = caster.getRandom().nextDouble() * totalWeight;
            int chosen = remaining.size() - 1;
            for (int i = 0; i < remaining.size(); i++) {
                roll -= massWeight(remaining.get(i).distanceTo(caster));
                if (roll <= 0.0d) {
                    chosen = i;
                    break;
                }
            }
            ordered.add(remaining.remove(chosen));
        }
        return ordered;
    }

    /** Inverse-distance weight: nearby bodies are much more likely than the edge of the sweep. */
    private static double massWeight(double distance) {
        return 1.0d / (0.5d + Math.max(0.0d, distance));
    }

    /**
     * Lays the illusion on several minds at once without the seal. Reach and count come from this
     * technique's mastery; duration remains the ordinary genjutsu duration under the open eye.
     *
     * @param mastery the mass-genjutsu mastery that sizes the sweep
     * @return how many minds were taken
     */
    public int massIllusion(Player caster, INinjaData ninjaData, float mastery) {
        if (!(caster.level() instanceof ServerLevel level)) {
            return 0;
        }
        int limit = massTargetLimit(mastery);
        int duration = Math.round(DURATION * Mastery.durationFactor(ninjaData, this)
                * this.eyeDurationMultiplier(ninjaData));
        boolean rinnegan = RinneganAbility.isActive(ninjaData);
        int taken = 0;
        for (Mob target : massTargets(caster, mastery)) {
            if (taken >= limit) {
                break;
            }
            if (!GenjutsuEvents.apply(caster, target, duration, rinnegan)) {
                continue;
            }
            tryTame(caster, target);
            level.sendParticles(ParticleTypes.ENCHANT, target.getX(),
                    target.getY() + target.getBbHeight(), target.getZ(),
                    30, 0.5d, 0.4d, 0.5d, 0.4d);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.7f);
            taken++;
        }
        if (taken > 0) {
            caster.displayClientMessage(Component.translatable("jutsu.genjutsu.mass_cast",
                    Component.literal(Integer.toString(taken)).withStyle(ChatFormatting.LIGHT_PURPLE))
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
        }
        return taken;
    }

    /** Whether one body is a sensible victim of a mass sweep: hostile, close, and not an ally. */
    private static boolean isMassTarget(Player caster, LivingEntity candidate, double rangeSqr) {
        if (candidate == caster || !candidate.isAlive() || candidate.isSpectator()) {
            return false;
        }
        if (candidate instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        if (!(candidate instanceof Mob mob) || mob.getType().getCategory() != MobCategory.MONSTER) {
            return false;
        }
        if (candidate.distanceToSqr(caster) > rangeSqr || Friends.isOwnSide(caster, candidate)
                || isOwnClone(caster, mob)) {
            return false;
        }
        // The sweep passes over minds that cannot be taken instead of paying for them: an
        // illusionist archetype is immune, a fresh Kai shields its victim for a short window.
        return !GenjutsuEvents.isIllusionImmune(mob) && !GenjutsuEvents.isKaiShielded(mob);
    }

    /** Only the mob the caster is actually looking at: a raycast, not the whole view. */
    private static java.util.List<Mob> findTargets(Player player, float hpCap, int limit) {
        java.util.List<Mob> found = new java.util.ArrayList<>();
        Mob aimed = findTarget(player);
        if (aimed != null && !Friends.isOwnSide(player, aimed)
                && aimed.getMaxHealth() <= player.getMaxHealth() * hpCap + 1.0E-4d) {
            found.add(aimed);
        }
        return found;
    }

    /**
     * How much of the caster's own maximum health a victim may have at this mastery, as a fraction
     * of the caster's health: five quarters at the first cast, three times their own at full
     * mastery, and further still with an open eye.
     */
    public float hpCap(INinjaData ninjaData) {
        float mastery = NarutoConfig.masteryEnabled ? this.masteryLevel(ninjaData) : 1.0f;
        float curve = HP_CAP_START + (HP_CAP_MAX - HP_CAP_START) * mastery;
        if (RinneganAbility.isActive(ninjaData)) {
            return curve * RINNEGAN_HP_CAP_MULTIPLIER;
        }
        if (SharinganAbility.isActive(ninjaData)) {
            return curve * SHARINGAN_HP_CAP_MULTIPLIER;
        }
        return curve;
    }

    /** Whether the illusion has enough reach for this victim's life. */
    public boolean canHold(Player caster, LivingEntity victim, INinjaData ninjaData) {
        return victim.getMaxHealth() <= caster.getMaxHealth() * this.hpCap(ninjaData) + 1.0E-4d;
    }

    /** The ceiling as a whole number percentage of the caster's health, for the refusal message. */
    private String formatHpCap(INinjaData ninjaData) {
        return Integer.toString(Math.round(this.hpCap(ninjaData) * 100.0f));
    }

    /**
     * How much longer the illusion holds while an eye is open, scaled by that eye's own mastery.
     *
     * <p>The eye is a technique of its own and is practised by holding it open, so the multiplier
     * creeps from its first value to its last as the eye is used: a Sharingan starts at x2 and
     * reaches x3, a Rinnegan starts at x3 and reaches x5. With mastery turned off the eye counts as
     * fully practised, which is the same rule {@link #hpCap} follows.</p>
     */
    private float eyeDurationMultiplier(INinjaData ninjaData) {
        if (RinneganAbility.isActive(ninjaData)) {
            return lerp(RINNEGAN_DURATION_START, RINNEGAN_DURATION_MAX,
                    eyeMastery(ninjaData, RinneganAbility.ID));
        }
        if (SharinganAbility.isActive(ninjaData)) {
            return lerp(SHARINGAN_DURATION_START, SHARINGAN_DURATION_MAX,
                    eyeMastery(ninjaData, SharinganAbility.ID));
        }
        return 1.0f;
    }

    /** @return the eye's own mastery, or full when the server does not use mastery. */
    private static float eyeMastery(INinjaData ninjaData, ResourceLocation eye) {
        return NarutoConfig.masteryEnabled ? Mastery.level(ninjaData, eye) : 1.0f;
    }

    private static float lerp(float start, float end, float t) {
        return start + (end - start) * t;
    }

    /** Same as {@code Targeting.lookedAtEntity}, inlined so the cast never depends on that class. */
    private static Entity lookedAtEntity(Player player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 reach = eye.add(look.scale(range));
        BlockHitResult blockHit = player.level().clip(new ClipContext(eye, reach,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double limit = blockHit.getType() == HitResult.Type.MISS
                ? range
                : blockHit.getLocation().distanceTo(eye);
        Vec3 end = eye.add(look.scale(limit));
        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(limit)).inflate(1.0D);
        EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(
                player, eye, end, searchBox,
                entity -> !entity.isSpectator() && entity.isPickable(), limit * limit);
        return hit != null ? hit.getEntity() : null;
    }

    /**
     * The exact inline ray first, then the forgiving cone from {@link Targeting#softTarget}. The
     * inline ray is kept so the cast does not lose its precision to the fallback.
     */
    private static Entity softLookedAt(Player player, double range, Predicate<Entity> filter) {
        Entity exact = lookedAtEntity(player, range);
        if (exact != null && filter.test(exact)) {
            return exact;
        }
        return Targeting.softTarget(player, range, filter);
    }

    /** @return the mob the ninja is looking at, or null when they are looking at anything else. */
    public static Mob findTarget(Player player) {
        // The full moon makes an illusion reach further; by day or on a new moon it is the plain range.
        double range = RANGE * (1.0d + MOON_RANGE_BONUS * WorldEnvironment.moonClarity(player));
        Entity lookedAt = softLookedAt(player, range, e -> e instanceof Mob);
        // A ninja does not fool their own shadow clone: it is their own mind in duplicate. A friend's
        // body - or their own pet - is on their side for the same reason and is refused here so that a
        // tap on it is not silently paid for and then wasted.
        if (lookedAt instanceof Mob mob && mob.isAlive() && !isOwnClone(player, mob)
                && !Friends.isOwnSide(player, mob)) {
            return mob;
        }
        return null;
    }

    /**
     * @return a body under the caster's gaze that the illusion must not touch because it is on the
     *         caster's side - a friend, a teammate or a pet whose owner is the caster - or null.
     *
     * <p>Kept apart from {@link #findTarget} so the refusal can name the real reason. Saying "there
     * is nobody in front of you" while a friend stands there reads like a bug, which is exactly what
     * it looked like.</p>
     */
    private static LivingEntity aimedFriend(Player caster) {
        double range = RANGE * (1.0d + MOON_RANGE_BONUS * WorldEnvironment.moonClarity(caster));
        Entity lookedAt = softLookedAt(caster, range, e -> e instanceof LivingEntity);
        if (lookedAt instanceof LivingEntity living && living != caster && living.isAlive()
                && (Friends.isOwnSide(caster, living))) {
            return living;
        }
        return null;
    }

    /** @return whether the mob is a shadow clone made by the caster. */
    private static boolean isOwnClone(Player caster, Mob mob) {
        return mob instanceof ShadowCloneEntity clone && clone.isOwnedBy(caster);
    }

    /**
     * @return the player under the caster's gaze who could be a victim, whether or not the config
     *         allows illusions on players.
     */
    private static Player aimedPlayer(Player caster) {
        double range = RANGE * (1.0d + MOON_RANGE_BONUS * WorldEnvironment.moonClarity(caster));
        Entity lookedAt = softLookedAt(caster, range, e -> e instanceof Player);
        if (lookedAt instanceof Player other && other != caster
                && !other.isCreative() && !other.isSpectator()
                && !Friends.isOwnSide(caster, other)
                && !other.getTags().contains("narutomod:genjutsu_resistant")) {
            return other;
        }
        return null;
    }

    /** @return the player to lay the illusion on, or null when illusions on players are off. */
    private static Player findPlayerTarget(Player caster) {
        return NarutoConfig.genjutsuOnPlayers ? aimedPlayer(caster) : null;
    }

    /**
     * Takes an animal that is nobody's pet as the caster's own.
     *
     * <p>A beast whose mind has just been taken over is a beast that comes out of the illusion as the
     * ninja's own: it is tamed to the caster, so it follows (and can be told to sit, like any tamed
     * animal) once the illusion itself has worn off. It is deliberately <em>not</em> put on a lead -
     * a lead is a carried object, not a part of taming, and hanging one on the animal was never
     * asked for. The genjutsu stays on it as it was - the whole technique still happens, this only
     * makes the result the ninja's. Pets that already belong to somebody else are left alone: this is
     * a claiming, not a theft.</p>
     */
    static void tryTame(Player player, Mob target) {
        if (!(target instanceof TamableAnimal animal)) {
            return;
        }
        if (animal.isTame() && !player.getUUID().equals(animal.getOwnerUUID())) {
            return;
        }
        animal.tame(player);
        animal.setOrderedToSit(false);
        player.displayClientMessage(Component.translatable("jutsu.genjutsu.tame",
                animal.getDisplayName().copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                .withStyle(ChatFormatting.DARK_PURPLE), true);
    }
}
