package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutoaddon.util.TechniqueDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The spinning sphere of chakra, shaped in the hand and driven into whatever is in front.
 *
 * <p>It is a channelled technique, and holding it against a body is half of the technique: while the
 * keys are down the sphere is pressed into the victim, the victim is stopped in place, and the
 * chakra tears at them in spinning streams. Letting go is the finish: the sphere goes off, exactly as
 * before, and throws everything caught in it clear. A tap that never got going still does nothing.</p>
 */
public class RasenganJutsuAbility extends Ability implements Ability.Channeled, Ability.HandleEnded {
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

    /** How hard the held body is dragged toward the hand each tick, as a blend factor. */
    private static final double GRIP_PULL = 0.45d;

    /** Damage one tearing pulse does before the charge and mastery multipliers. */
    private static final float GRIP_PULSE_DAMAGE = 2.0f;

    /** How hard the release throws what it catches: horizontal and upward. */
    private static final double RELEASE_PUSH_MIN = 1.8d;
    private static final double RELEASE_PUSH_MAX = 3.2d;
    private static final double RELEASE_LIFT = 0.7d;

    /** The body this caster is currently pressing the sphere into, if any. */
    private final Map<UUID, UUID> gripped = new HashMap<>();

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
        float cost = this.masteryCost(ninjaData, CHAKRA_PER_TICK);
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
        level.sendParticles(ParticleTypes.CLOUD, hand.x, hand.y, hand.z, 4, 0.12d, 0.12d, 0.12d, 0.02d);
        if (ticksChanneled % 5 == 0) {
            level.sendParticles(ParticleTypes.ENCHANT, hand.x, hand.y, hand.z, 3, 0.15d, 0.15d, 0.15d, 0.05d);
        }
        if (ticksChanneled < GRIP_FROM_TICK) {
            return;
        }

        float power = Math.min(ticksChanneled, FULL_CHARGE) / (float) FULL_CHARGE;
        float mastery = Mastery.level(ninjaData, this);
        double reach = (MIN_REACH + (MAX_REACH - MIN_REACH) * power)
                * Mastery.scaled(ninjaData, this, 1.0f, 1.3f);
        LivingEntity target = gripTarget(player, ninjaData, reach);
        if (target == null) {
            this.gripped.remove(player.getUUID());
            return;
        }

        this.gripped.put(player.getUUID(), target.getUUID());
        hold(player, level, target, hand);
        if (ticksChanneled % GRIP_PULSE_TICKS == 0) {
            // The stream is not a hit, it is the chakra grinding the body: a small pulse that the
            // shared technique attribution still counts, so the floor of maximum health applies to it.
            float pulse = GRIP_PULSE_DAMAGE * (0.5f + power) * (1.0f + 0.5f * mastery);
            TechniqueDamage.hurtAs(target, player.damageSources().playerAttack(player), pulse, "rasengan");
            target.setLastHurtByMob(player);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6f, 1.4f);
        }
    }

    /** A body in front of the caster, within reach, that is not on the caster's own side. */
    @Nullable
    private LivingEntity gripTarget(Player player, INinjaData ninjaData, double reach) {
        if (!(Targeting.softTarget(player, reach + 0.5d, 25.0d,
                entity -> entity instanceof LivingEntity living && canGrip(player, living))
                instanceof LivingEntity target)) {
            return null;
        }
        return target;
    }

    /**
     * Presses the victim into the sphere: their movement is cancelled and they are dragged to the
     * hand. Only the movement is touched - gravity, AI and pose are left alone - so letting go can
     * never leave a body floating.
     */
    private void hold(Player player, ServerLevel level, LivingEntity target, Vec3 hand) {
        target.setDeltaMovement(Vec3.ZERO);
        target.fallDistance = 0.0f;
        Vec3 wanted = hand.add(player.getViewVector(1.0f).scale(0.35d));
        Vec3 current = target.position();
        Vec3 next = current.add(wanted.subtract(current).scale(GRIP_PULL));
        if (!(target instanceof Player)) {
            // Mobs are moved directly; a player's own client owns their position, so they only get
            // the cancelled movement and the pull in their velocity.
            target.setPos(next.x, next.y, next.z);
        }
        target.hurtMarked = true;

        // Spinning streams: a ring of sweep particles that turns with the sphere.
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

    private static boolean canGrip(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || target.isSpectator() || !target.isAlive()) {
            return false;
        }
        if (target instanceof Player other && other.isCreative()) {
            return false;
        }
        return !target.isAlliedTo(caster) && !Friends.areFriends(caster, target);
    }

    /**
     * Where the sphere sits: at the caster's right hand, worked out from the body rather than from
     * the gaze. See {@link JutsuEffects#handPosition(net.minecraft.world.entity.player.Player)}.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A hold that is ending never leaves a pinned body behind: the flag below is only ever set
        // by the channel itself.
        this.gripped.remove(player.getUUID());
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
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
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity != player && !entity.isAlliedTo(player)
                        && !Friends.areFriends(player, entity))) {
            target.hurt(player.damageSources().playerAttack(player), damage);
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
        level.playSound(null, player, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS,
                0.7f, 1.0f + (1.0f - power));
    }

    /** A stance is ended without a release here; make sure the map cannot hold a stale body. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        this.gripped.remove(player.getUUID());
    }
}
