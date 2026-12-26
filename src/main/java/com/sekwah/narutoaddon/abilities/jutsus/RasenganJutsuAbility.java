package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutoaddon.util.TechniqueDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * The spinning sphere of chakra, shaped in the hand and driven into whatever is in front.
 *
 * <p>It is a channelled technique. For the first ticks the sphere only grows; once it is worth
 * pressing into a body, the first creature in front is caught and <em>stays</em> caught: it is pinned
 * just outside the caster's own hitbox, its own mind is switched off, its knockback is cancelled and
 * the chakra tears at it in spinning streams. Letting go is the finish: the sphere goes off and throws
 * everything caught in it clear. A tap that never got going still does nothing.</p>
 *
 * <p>The pin is not cosmetic. The first version dragged the body to the hand, which sits inside the
 * caster's hitbox and at shoulder height: the collision resolver and the victim's own AI fought the
 * grip every tick, and the body was left hanging a block off the ground. On top of that every pulse
 * of damage called {@code hurt}, whose vanilla knockback threw the victim out of the sphere between
 * pulses. A fast caster (the gates double their speed) made all of it worse, which is why the hold
 * looked like a shove.</p>
 *
 * <p>Everything the hold changes is a mark on the victim ({@link #GRIP_UNTIL_TAG}), refreshed every
 * tick, and undone by {@link #releaseGrip(LivingEntity)}. {@code RasenganGripEvents} repeats that
 * release when the mark expires, so a caster who dies, logs out or changes dimension cannot leave a
 * mob with no mind and no knockback.</p>
 */
public class RasenganJutsuAbility extends Ability implements Ability.Channeled {

    /** Registry id, shared with the visual broadcaster that stamps the sphere onto viewers. */
    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "rasengan");

    /**
     * How far a cast of this technique carries as a game event. A blast, heard a long way off.
     */
    @Override
    public int noiseRadius() {
        return 40;
    }

    /** Ticks of channelling before the sphere is worth using against a body. */
    private static final int MIN_CHARGE = 20;

    /** Ticks at which the sphere is as big as it gets. */
    private static final int FULL_CHARGE = 60;

    /** Chakra burned for every tick it is held. */
    private static final float CHAKRA_PER_TICK = 0.6f;

    private static final float MIN_DAMAGE = 4.0f;
    private static final float MAX_DAMAGE = 16.0f;

    /** How far in front of the caster the sphere reaches at its smallest and at full size, before mastery. */
    private static final double MIN_REACH = 2.0d;
    private static final double MAX_REACH = 3.5d;

    /** Ticks of channel before the sphere starts holding the body it is pressed against. */
    private static final int GRIP_FROM_TICK = 5;

    /** Ticks between two tearing pulses while a body is held. */
    private static final int GRIP_PULSE_TICKS = 10;

    /** How much of the distance to the pin is closed each tick, as a blend factor. */
    private static final double GRIP_PULL = 0.6d;

    /** Damage one tearing pulse does before the charge and mastery multipliers. */
    private static final float GRIP_PULSE_DAMAGE = 2.0f;

    /** How hard the release throws what it catches: horizontal and upward. */
    private static final double RELEASE_PUSH_MIN = 1.8d;
    private static final double RELEASE_PUSH_MAX = 3.2d;
    private static final double RELEASE_LIFT = 0.7d;

    /** Ticks a victim stays marked as held after the last refresh. */
    private static final int GRIP_GRACE = 3;

    /** How far a caught body may drift from the caster before the grip gives up on it. */
    private static final double GRIP_LEASH = 3.0d;

    /** Free space kept between the two hitboxes so the collision resolver never fights the grip. */
    private static final double GRIP_CLEARANCE = 0.2d;

    /** Radius searched for bodies this caster was holding when the hold ends. */
    private static final double GRIP_SWEEP = 16.0d;

    /** The caster holding the body. */
    public static final String GRIP_SOURCE_TAG = "narutomod:rasengan_grip_source";

    /** Game time until which the body is held; refreshed every active tick. */
    public static final String GRIP_UNTIL_TAG = "narutomod:rasengan_grip_until";

    /** The mob's own {@code NoAI} flag before the hold, so it is restored exactly. */
    public static final String GRIP_AI_TAG = "narutomod:rasengan_grip_ai";

    /** Full immunity to the vanilla knockback that every {@code hurt} call applies. */
    private static final UUID GRIP_RESISTANCE_ID = UUID.fromString("6f0d3f5a-8c1e-4b0a-9d6b-2a7c4e1f8b93");

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!player.getMainHandItem().isEmpty()) {
            // handleCost runs on every tick of the channel: report the occupied hand once, on the
            // first tick, instead of flashing the same action bar line every tick.
            if (chargeAmount <= 0) {
                player.displayClientMessage(Component.translatable("jutsu.fail.item_in_main_hand",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        int coatingFlags = com.sekwah.narutoaddon.abilities.RasenganCoatings.coatingFlags(ninjaData);
        float perTick = CHAKRA_PER_TICK
                + com.sekwah.narutoaddon.abilities.RasenganCoatings.extraUpkeepPerTick(coatingFlags);
        float cost = this.masteryCost(ninjaData, perTick);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    /**
     * The sphere spinning in the caster's hands while it is being held - and, once it is close
     * enough, the body it is pressed into.
     */
    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 hand = JutsuEffects.handPosition(player);
        level.sendParticles(ParticleTypes.CLOUD, hand.x, hand.y, hand.z, 2, 0.12d, 0.12d, 0.12d, 0.02d);
        if (ticksChanneled % 5 == 0) {
            level.sendParticles(ParticleTypes.ENCHANT, hand.x, hand.y, hand.z, 3, 0.15d, 0.15d, 0.15d, 0.05d);
        }
        com.sekwah.narutoaddon.abilities.RasenganCoatings.emitCoatingParticles(level, hand,
                com.sekwah.narutoaddon.abilities.RasenganCoatings.coatingFlags(ninjaData), 2);
        if (ticksChanneled < GRIP_FROM_TICK) {
            return;
        }

        float power = Math.min(ticksChanneled, FULL_CHARGE) / (float) FULL_CHARGE;
        float mastery = Mastery.level(ninjaData, this);
        double reach = (MIN_REACH + (MAX_REACH - MIN_REACH) * power)
                * Mastery.scaled(ninjaData, this, 1.0f, 1.3f);
        LivingEntity target = holdTarget(player, level, reach);
        if (target == null) {
            return;
        }

        pin(player, level, target);
        contactParticles(level, player, target);

        if (ticksChanneled % GRIP_PULSE_TICKS == 0) {
            // The stream is not a hit, it is the chakra grinding the body: a small pulse that the
            // shared technique attribution still counts, so the floor of maximum health applies to it.
            float pulse = GRIP_PULSE_DAMAGE * (0.5f + power) * (1.0f + 0.5f * mastery);
            TechniqueDamage.hurtAs(target, player.damageSources().playerAttack(player),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData, pulse), "rasengan");
            target.setLastHurtByMob(player);
            // The resistance makes this a no-op, but a body that lost the modifier (respawn, another
            // mod clearing attributes) must not be thrown out of the grip by its own pulse.
            target.setDeltaMovement(Vec3.ZERO);
            target.hurtMarked = true;
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6f, 1.4f);
        }
    }

    /**
     * The body the sphere is holding: the one already caught, otherwise the first suitable body in
     * front. Keeping the caught body instead of re-picking every tick is what stops two neighbours
     * from pulling the grip back and forth.
     */
    @Nullable
    private LivingEntity holdTarget(Player player, ServerLevel level, double reach) {
        LivingEntity latched = latchedTarget(player, level, reach + GRIP_LEASH);
        if (latched != null) {
            return latched;
        }
        if (Targeting.softTarget(player, reach + 0.5d, 25.0d,
                entity -> entity instanceof LivingEntity living && canGrip(player, living))
                instanceof LivingEntity fresh) {
            // A new body means the old one is done with (dead, carried away, out of the leash):
            // it gets its own mind back before the sphere moves on to someone else.
            releaseHeld(player, level, fresh);
            return fresh;
        }
        return null;
    }

    /** The nearest body this caster marked as held and is still allowed to hold. */
    @Nullable
    private LivingEntity latchedTarget(Player player, ServerLevel level, double leash) {
        String caster = player.getStringUUID();
        long now = level.getGameTime();
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(leash),
                entity -> caster.equals(entity.getPersistentData().getString(GRIP_SOURCE_TAG))
                        && entity.getPersistentData().getLong(GRIP_UNTIL_TAG) > now
                        && canGrip(player, entity))) {
            double distance = candidate.distanceToSqr(player);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Presses the caught body against the sphere: it is put in front of the caster at a distance
     * that cannot overlap either hitbox, at the caster's own foot level, and its movement and
     * knockback are taken away.
     */
    private void pin(Player player, ServerLevel level, LivingEntity target) {
        applyGrip(player, level, target);

        Vec3 forward = horizontalLook(player);
        double gap = 0.5d * (player.getBbWidth() + target.getBbWidth()) + GRIP_CLEARANCE;
        Vec3 wanted = new Vec3(player.getX() + forward.x * gap, player.getY(), player.getZ() + forward.z * gap);
        Vec3 current = target.position();
        Vec3 step = wanted.subtract(current);
        if (!(target instanceof Player) && step.lengthSqr() > 1.0E-4d) {
            // Mob positions are the server's to set. A player's own client owns their position, so a
            // player only gets the cancelled movement below. The destination is checked against
            // collision first: a held body must not be dragged into a wall or through it.
            Vec3 next = current.add(step.scale(GRIP_PULL));
            if (level.noCollision(target, target.getBoundingBox().move(next.subtract(current)))) {
                target.setPos(next.x, next.y, next.z);
            }
        }
        target.setDeltaMovement(Vec3.ZERO);
        target.fallDistance = 0.0f;
        target.hurtMarked = true;
    }

    /** Marks the body as held this tick and takes away its own mind and its knockback. */
    private static void applyGrip(Player caster, ServerLevel level, LivingEntity target) {
        CompoundTag data = target.getPersistentData();
        if (!data.contains(GRIP_UNTIL_TAG)) {
            if (target instanceof Mob mob) {
                data.putBoolean(GRIP_AI_TAG, mob.isNoAi());
            }
            AttributeInstance resistance = target.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
            if (resistance != null && resistance.getModifier(GRIP_RESISTANCE_ID) == null) {
                resistance.addTransientModifier(new AttributeModifier(GRIP_RESISTANCE_ID,
                        "narutoaddon:rasengan_grip", 1.0d, AttributeModifier.Operation.ADDITION));
            }
        }
        data.putLong(GRIP_UNTIL_TAG, level.getGameTime() + GRIP_GRACE);
        data.putString(GRIP_SOURCE_TAG, caster.getStringUUID());
        if (target instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setTarget(null);
        }
    }

    /** Gives every body this caster was holding its own mind and knockback back, except {@code keep}. */
    public static void releaseHeld(Player caster, ServerLevel level, @Nullable LivingEntity keep) {
        String source = caster.getStringUUID();
        List<LivingEntity> held = level.getEntitiesOfClass(LivingEntity.class,
                caster.getBoundingBox().inflate(GRIP_SWEEP),
                entity -> source.equals(entity.getPersistentData().getString(GRIP_SOURCE_TAG)));
        for (LivingEntity body : held) {
            if (body != keep) {
                releaseGrip(body);
            }
        }
    }

    /**
     * Undoes the hold: the mark goes, the mob gets back exactly the {@code NoAI} value it had before
     * it was caught, and the knockback immunity is removed. Safe to call on a body that was never
     * held, which is what lets the expiry hook run once per tick.
     */
    public static void releaseGrip(LivingEntity target) {
        CompoundTag data = target.getPersistentData();
        boolean wasHeld = data.contains(GRIP_UNTIL_TAG);
        data.remove(GRIP_UNTIL_TAG);
        data.remove(GRIP_SOURCE_TAG);
        if (target instanceof Mob mob) {
            boolean hadAi = data.getBoolean(GRIP_AI_TAG);
            data.remove(GRIP_AI_TAG);
            mob.setNoAi(hadAi);
        }
        AttributeInstance resistance = target.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            resistance.removeModifier(GRIP_RESISTANCE_ID);
        }
        if (wasHeld) {
            target.hurtMarked = true;
        }
    }

    /** The spinning streams around the caught body and the collar of dust where it meets the sphere. */
    private static void contactParticles(ServerLevel level, Player player, LivingEntity target) {
        double spin = player.tickCount * 0.45d;
        double midY = target.getY() + target.getBbHeight() * 0.5d;
        for (int i = 0; i < 5; i++) {
            double angle = spin + i * (Math.PI * 2.0d / 5.0d);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    target.getX() + Math.cos(angle) * 0.75d, midY + Math.sin(angle * 1.5d) * 0.25d,
                    target.getZ() + Math.sin(angle) * 0.75d, 1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
        level.sendParticles(ParticleTypes.CLOUD, target.getX(), midY, target.getZ(),
                3, 0.35d, 0.35d, 0.35d, 0.02d);
    }

    /** The caster's facing flattened to the ground plane, with a stable fallback for straight up/down. */
    private static Vec3 horizontalLook(Player player) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0d, look.z);
        return flat.lengthSqr() < 1.0E-4d ? new Vec3(0.0d, 0.0d, 1.0d) : flat.normalize();
    }

    private static boolean canGrip(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || target.isSpectator() || !target.isAlive()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !Friends.isOwnSide(caster, target);
    }

    /**
     * Where the sphere sits: at the caster's right hand, worked out from the body rather than from
     * the gaze. See {@link JutsuEffects#handPosition(net.minecraft.world.entity.player.Player)}.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // The channel ends on every path - release, a hand that filled up, a tap, a dry pool - and
        // every one of them has to give the held body back before the blast. Doing it first also
        // covers the early returns below.
        releaseHeld(player, level, null);

        // A channel that slipped past handleCost (for example a stale client packet) must still not
        // fire with an occupied main hand.
        if (!player.getMainHandItem().isEmpty()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.item_in_main_hand",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        // A tap that never charged: nothing to throw.
        if (ticksActive < MIN_CHARGE) {
            level.playSound(null, player, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5f, 1.4f);
            com.sekwah.narutoaddon.bridge.CastResult.failed(player, this);
            return;
        }

        float power = Math.min(ticksActive, FULL_CHARGE) / (float) FULL_CHARGE;
        float mastery = Mastery.level(ninjaData, this);
        float damage = (MIN_DAMAGE + (MAX_DAMAGE - MIN_DAMAGE) * power) * (1.0f + 0.5f * mastery);
        float reachMultiplier = Mastery.scaled(ninjaData, this, 1.0f, 1.3f);
        double reach = (MIN_REACH + (MAX_REACH - MIN_REACH) * power) * reachMultiplier;

        Vec3 look = player.getLookAngle();
        Vec3 centre = player.position()
                .add(look.scale(reach * 0.7d))
                .add(0.0d, player.getBbHeight() * 0.5d, 0.0d);
        AABB area = new AABB(centre, centre).inflate(reach);

        double push = RELEASE_PUSH_MIN + (RELEASE_PUSH_MAX - RELEASE_PUSH_MIN) * power;
        int coatingFlags = com.sekwah.narutoaddon.abilities.RasenganCoatings.coatingFlags(ninjaData);
        float coatingMultiplier = com.sekwah.narutoaddon.abilities.RasenganCoatings.flatMultiplier(coatingFlags);
        boolean tailedCoating = (coatingFlags & com.sekwah.narutoaddon.abilities.ModeSynergyRules.EMPOWER_TAILED) != 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity != player && !Friends.isOwnSide(player, entity)
                        && !(entity instanceof Player other
                        && (other.isCreative() || other.isSpectator())))) {
            float hit = com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData, damage)
                    * coatingMultiplier;
            if (tailedCoating) {
                hit = com.sekwah.narutoaddon.util.ScalingDamage.percentPlusFlat(target, hit,
                        com.sekwah.narutoaddon.abilities.RasenganCoatings.TAILED_SHARE);
            }
            boolean struck = target.hurt(player.damageSources().playerAttack(player), hit);
            if (struck) {
                com.sekwah.narutoaddon.abilities.RasenganCoatings.applyStatuses(level, target, player, coatingFlags);
            }
            Vec3 away = target.position().subtract(player.position());
            if (away.lengthSqr() > 0.0001d) {
                away = away.normalize().scale(push);
                // Strong, and the upward half is what sells it as a throw rather than a shove.
                target.push(away.x, RELEASE_LIFT, away.z);
                target.hurtMarked = true;
            }
        }

        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, centre.x, centre.y, centre.z,
                1, 0.0d, 0.0d, 0.0d, 0.0d);
        com.sekwah.narutoaddon.abilities.RasenganCoatings.emitCoatingParticles(level, centre,
                coatingFlags, 24);
        level.playSound(null, player, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS,
                0.7f, 1.0f + (1.0f - power));
    }
}
