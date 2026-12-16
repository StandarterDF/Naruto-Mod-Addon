package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.ComboSwordItem;
import com.sekwah.narutoaddon.util.ScalingDamage;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutoaddon.util.WeaponArtDamage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Shibuki: the blast sword, a paper bomb on a handle.
 *
 * <p>Where the other great blades cut, this one detonates. The scroll wrapped into the blade is a
 * sealed charge, and the swing that brings it down sets it off in the air in front of the caster:
 * everything within two paces of the point is thrown, and nothing is cut at all. The sword is a
 * delivery, not an edge.</p>
 *
 * <p>Sneaking and right-clicking instead looses the scroll as a thin beam. The beam runs straight
 * from the caster's eyes until it meets a wall or reaches its full range, marks the whole path,
 * and then detonates once across everything caught along it. Nothing is thrown and nothing keeps
 * flying after the blast.</p>
 *
 * <p>The scroll is not the same blade twice: it keeps a tally of everything it has killed, and every
 * one of those makes the charge heavier and, every fifth one, adds another charge to the ring.</p>
 */
public class ShibukiAbility extends Ability {

    /** A detonation is heard across a village. */
    @Override
    public int noiseRadius() {
        return 20;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "shibuki");

    /** Game time before which the scroll cannot be set off again. */
    public static final String READY_TAG = "narutomod:shibuki_ready";

    /** How far in front of the caster the charge is set off, and how far down the look a block is read. */
    private static final double RANGE = 4.0d;
    private static final double FORWARD = 2.0d;

    /** What the swing costs, and how long before the scroll is armed again. */
    private static final float COST = 60.0f;
    private static final int STAMINA_REGEN_DELAY = 10;
    private static final int COOLDOWN = 400;

    /** The burst: its radius and what it does to a body inside it. */
    private static final double BURST_RADIUS = 3.0d;
    private static final double MAX_BURST_RADIUS = 4.0d;
    private static final float DAMAGE = 20.0f;
    public static final float MAX_DAMAGE = 70.0f;
    public static final int KILLS_CAP = 4500;

    /** How many separate charges the scroll carries, and how many kills each new one costs. */
    public static final int BASE_BLASTS = 3;
    public static final int KILLS_PER_BLAST = 5;
    public static final int MAX_BLASTS = 10;

    /** How hard the burst throws what it does not kill. */
    private static final double KNOCKBACK = 0.6d;

    /** How far the sneak beam reaches before it stops on its own, and how wide its blast runs. */
    private static final double BEAM_RANGE = 32.0d;
    private static final double BEAM_RADIUS = 2.0d;

    /** What one beam detonation does to each body caught along the path: flat plus a percent of health. */
    private static final float BEAM_DAMAGE = 15.0f;
    private static final float BEAM_HEALTH_SHARE = 0.01f;

    /** @return what one charge of the scroll is worth after this many kills. */
    public static float burstDamage(int kills) {
        float ratio = Math.min(1.0f, Math.max(0, kills) / (float) KILLS_CAP);
        return DAMAGE + (MAX_DAMAGE - DAMAGE) * ratio;
    }

    /** @return how far the scroll's burst reaches after this many kills. */
    public static double burstRadius(int kills) {
        float ratio = Math.min(1.0f, Math.max(0, kills) / (float) KILLS_CAP);
        return BURST_RADIUS + (MAX_BURST_RADIUS - BURST_RADIUS) * ratio;
    }

    /** @return what one scroll swing costs and how long its cooldown is, for the tooltip. */
    public static float swingCost() {
        return COST;
    }

    public static int swingCooldownSeconds() {
        return COOLDOWN / 20;
    }

    /** @return how many charges of the scroll there are after this many kills. */
    public static int blastCount(int kills) {
        return Math.min(MAX_BLASTS, BASE_BLASTS + Math.max(0, kills) / KILLS_PER_BLAST);
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        return false;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
    }

    /**
     * Sets the scroll off from the sword's right-click: a burst in front, or a flying shell
     * when sneaking. The node on the kenjutsu branch is the gate and stamina is the price.
     *
     * @return true when the charge went off.
     */
    public static boolean swing(Player player) {
        INinjaData ninjaData = player.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !AbilityUnlocks.isUnlocked(ninjaData, ID)) {
            return false;
        }
        long now = player.level().getGameTime();
        if (now < player.getPersistentData().getLong(READY_TAG)) {
            return false;
        }
        float cost = Mastery.cost(ninjaData, NarutoAbilities.SHIBUKI.get(), COST);
        if (ninjaData.getStamina() < cost) {
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        player.getPersistentData().putLong(READY_TAG, now + COOLDOWN);
        // The scroll's rearm also goes on the item itself, the way the Kabutowari's slam does, so
        // the hotbar shows the cooldown sweeping instead of the sword looking ready while it is not.
        player.getCooldowns().addCooldown(player.getMainHandItem().getItem(), COOLDOWN);
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        // Set off from the sword's right-click, never through a packet, so the credit is paid here.
        Mastery.recordCast(player, ninjaData, NarutoAbilities.SHIBUKI.get());
        if (player.level() instanceof ServerLevel level) {
            if (player.isShiftKeyDown()) {
                fireBeam(level, player);
            } else {
                burst(level, player);
            }
        }
        return true;
    }

    /** The charge set off in front of the caster: bodies thrown, the world left as it was. */
    private static void burst(ServerLevel level, Player player) {
        // The sword's kill count is what makes the scroll heavier: each one adds power to the blast
        // and, every fifth one, another charge to the ring it throws out.
        int kills = ComboSwordItem.getKills(player.getMainHandItem());
        float damage = burstDamage(kills);
        double radius = burstRadius(kills);
        int blasts = blastCount(kills);

        Vec3 centre = burstCentre(player);
        AABB box = new AABB(centre.x - radius, centre.y - radius, centre.z - radius,
                centre.x + radius, centre.y + radius, centre.z + radius);
        for (Entity entity : level.getEntities(player, box)) {
            if (!(entity instanceof LivingEntity target) || !canHit(player, target)) {
                continue;
            }
            if (target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d).distanceToSqr(centre)
                    > radius * radius) {
                continue;
            }
            target.hurt(player.damageSources().playerAttack(player),
                    WeaponArtDamage.heavy(target,
                            com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(player, damage)));
            Vec3 away = target.position().subtract(centre);
            if (away.lengthSqr() < 1.0E-4d) {
                away = player.getViewVector(1.0f);
            }
            away = away.normalize().scale(KNOCKBACK);
            target.setDeltaMovement(away.x, Math.max(0.35d, target.getDeltaMovement().y + 0.35d), away.z);
            target.hurtMarked = true;
        }

        // The explosion is drawn rather than made: nothing in the world is touched, so no explosion
        // entity is spawned and no griefing rule has to be consulted. One charge per kill-bracket is
        // drawn on a ring around the point of impact.
        for (int i = 0; i < blasts; i++) {
            double angle = 2.0d * Math.PI * i / blasts;
            double x = centre.x + Math.cos(angle) * radius * 0.7d;
            double z = centre.z + Math.sin(angle) * radius * 0.7d;
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, centre.y, z,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
            level.sendParticles(ParticleTypes.EXPLOSION, x, centre.y, z,
                    1, 0.2d, 0.2d, 0.2d, 0.0d);
        }
        level.sendParticles(ParticleTypes.EXPLOSION, centre.x, centre.y, centre.z,
                3, 0.4d, 0.4d, 0.4d, 0.0d);
        level.sendParticles(ParticleTypes.SMOKE, centre.x, centre.y, centre.z,
                18, 0.6d, 0.6d, 0.6d, 0.02d);
        level.playSound(null, centre.x, centre.y, centre.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.0f, 1.1f);
    }

    /** Where the charge goes off: the face the caster is looking at, or two paces ahead of the eyes. */
    private static Vec3 burstCentre(Player player) {
        BlockHitResult hit = Targeting.lookedAtBlock(player, RANGE);
        Vec3 eye = player.getEyePosition();
        if (hit != null && hit.getLocation().distanceToSqr(eye) > 0.25d) {
            return hit.getLocation();
        }
        return eye.add(player.getViewVector(1.0f).scale(FORWARD));
    }

    /**
     * Looses the scroll as a beam: the path is traced to the first wall or the full range, then
     * every enemy near that line takes one detonation together. The trail is drawn and the blast
     * lands in the same tick; there is no flying shell to wait for or sidestep.
     */
    private static void fireBeam(ServerLevel level, Player player) {
        Vec3 start = player.getEyePosition();
        Vec3 direction = player.getViewVector(1.0f).normalize();
        Vec3 end = start.add(direction.scale(BEAM_RANGE));
        BlockHitResult wall = level.clip(new ClipContext(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (wall.getType() != HitResult.Type.MISS) {
            end = wall.getLocation();
        }

        AABB box = new AABB(start, end).inflate(BEAM_RADIUS);
        for (Entity entity : level.getEntities(player, box)) {
            if (!(entity instanceof LivingEntity target) || !canHit(player, target)) {
                continue;
            }
            Vec3 centre = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d);
            if (distanceToSegmentSqr(centre, start, end) > BEAM_RADIUS * BEAM_RADIUS) {
                continue;
            }
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().playerAttack(player),
                    ScalingDamage.percentPlusFlat(target,
                            com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(player, BEAM_DAMAGE),
                            BEAM_HEALTH_SHARE));
        }

        drawBeam(level, start, end);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.8f, 0.9f);
    }

    /** @return squared distance from a point to the beam segment, clamped to its ends. */
    private static double distanceToSegmentSqr(Vec3 point, Vec3 from, Vec3 to) {
        Vec3 along = to.subtract(from);
        double lengthSqr = along.lengthSqr();
        if (lengthSqr < 1.0E-7d) {
            return point.distanceToSqr(from);
        }
        double t = Mth.clamp(point.subtract(from).dot(along) / lengthSqr, 0.0d, 1.0d);
        return point.distanceToSqr(from.add(along.scale(t)));
    }

    /** Draws the traced line and its single end detonation. */
    private static void drawBeam(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 along = to.subtract(from);
        double length = along.length();
        if (length < 1.0E-4d) {
            return;
        }
        Vec3 step = along.scale(1.0d / length);
        for (double travelled = 0.4d; travelled < length; travelled += 0.45d) {
            Vec3 point = from.add(step.scale(travelled));
            level.sendParticles(ParticleTypes.END_ROD, point.x, point.y, point.z,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, to.x, to.y, to.z,
                1, 0.0d, 0.0d, 0.0d, 0.0d);
        level.sendParticles(ParticleTypes.EXPLOSION, to.x, to.y, to.z,
                3, 0.3d, 0.3d, 0.3d, 0.0d);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, to.x, to.y, to.z,
                8, 0.45d, 0.45d, 0.45d, 0.01d);
        level.sendParticles(ParticleTypes.SMOKE, to.x, to.y, to.z,
                18, 0.6d, 0.6d, 0.6d, 0.02d);
        level.playSound(null, to.x, to.y, to.z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 1.0f, 1.1f);
    }

    /** Anything alive is fair game except the caster, their allies and the untouchable. */
    private static boolean canHit(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !target.isAlliedTo(caster) && !Friends.areFriends(caster, target);
    }
}
