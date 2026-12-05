package com.sekwah.narutoaddon.capabilities.size;

import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundSizePacket;
import com.sekwah.narutoaddon.util.MorphScale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.fml.DistExecutor;

import java.util.UUID;

/**
 * Core of the player size system: stores the size scale in persistent data and applies the
 * matching attribute modifiers / hitbox scaling. Scale range is {@link #MIN}..{@link #MAX}.
 *
 * <p>The scale a body is drawn and collided with is not only the size dial: a mind transfer adds
 * the worn mob's body on top. The server is the only place that knows both parts, so every client
 * receives one combined scale per entity id through {@link ClientboundSizePacket}, and
 * {@link #get(Player)} answers that combined value on the client. {@link MorphScale} is what puts
 * the two parts together on the server.</p>
 */
public final class EntitySize {

    public static final float MIN = 0.5f;
    public static final float MAX = 5.0f;
    public static final float DEFAULT = 1.0f;

    /** Persistent key of the size dial itself. */
    public static final String SIZE_KEY = "narutoaddon:size";

    /**
     * Saved share of the health bar (0..1), so a relog at an unusual size comes back with the right
     * bar. It is refreshed whenever the body changes size and again on logout, so it describes the
     * bar the player actually left with instead of the value from the last size step.
     */
    public static final String HEALTH_SHARE_KEY = "narutoaddon:health_share";

    private static final UUID MOVEMENT_SPEED_MODIFIER = UUID.fromString("a1b2c3d4-1111-4000-8000-000000000001");
    private static final UUID ATTACK_DAMAGE_MODIFIER = UUID.fromString("a1b2c3d4-2222-4000-8000-000000000002");
    private static final UUID ATTACK_KNOCKBACK_MODIFIER = UUID.fromString("a1b2c3d4-3333-4000-8000-000000000003");
    private static final UUID STEP_HEIGHT_MODIFIER = UUID.fromString("a1b2c3d4-4444-4000-8000-000000000004");
    private static final UUID ENTITY_REACH_MODIFIER = UUID.fromString("a1b2c3d4-5555-4000-8000-000000000005");
    private static final UUID BLOCK_REACH_MODIFIER = UUID.fromString("a1b2c3d4-6666-4000-8000-000000000006");
    private static final UUID MAX_HEALTH_MODIFIER = UUID.fromString("a1b2c3d4-7777-4000-8000-000000000007");

    private EntitySize() {
    }

    public static float get(Player player) {
        if (player == null) {
            return DEFAULT;
        }
        if (player.level().isClientSide()) {
            // The server broadcasts one scale per entity id - the size dial multiplied by the worn
            // body when there is one - so another player's body is known here just as well as the
            // local one. Coordinates with MorphScale.of(), which stays 1 on the client.
            return DistExecutor.unsafeRunForDist(
                    () -> () -> com.sekwah.narutoaddon.client.ClientSizeData.get(player.getId()),
                    () -> () -> DEFAULT);
        }
        float value = player.getPersistentData().getFloat(SIZE_KEY);
        if (value <= 0.0f) {
            return DEFAULT;
        }
        return value;
    }

    public static float clamp(float value) {
        return Math.max(MIN, Math.min(MAX, value));
    }

    public static void set(Player player, float scale) {
        if (player == null) {
            return;
        }
        float clamped = clamp(scale);
        // The body keeps its share of health across a change: growing from half size (10 hearts)
        // to full size must not leave the caster at 10 out of 20, and shrinking from five times
        // (50 hearts) must not throw away four fifths of the bar. The share is taken before the
        // maximum moves, so no step of the dial can heal or wound the caster on its own.
        float oldMax = player.getMaxHealth();
        float healthShare = oldMax > 0.0f ? player.getHealth() / oldMax : 1.0f;
        if (!player.level().isClientSide()) {
            putHealthShare(player, healthShare);
        }
        player.getPersistentData().putFloat(SIZE_KEY, clamped);
        player.refreshDimensions();
        applyAttributes(player);
        float newMax = player.getMaxHealth();
        if (!player.level().isClientSide() && newMax > 0.0f) {
            player.setHealth(Math.max(1.0f, Math.min(newMax, healthShare * newMax)));
        }
        if (player instanceof ServerPlayer sp) {
            sync(sp);
        }
    }

    /**
     * Remembers the share of the bar the player is on right now. Called when the body changes size,
     * while it stays enlarged and on logout: health is clamped to the plain pool while the player
     * file is being read, so the share is what lets a login put the same bar back on a grown body.
     */
    public static void captureHealthShare(Player player) {
        if (player == null || player.level().isClientSide()) {
            return;
        }
        float max = player.getMaxHealth();
        if (max <= 0.0f) {
            return;
        }
        putHealthShare(player, player.getHealth() / max);
    }

    private static void putHealthShare(Player player, float share) {
        if (!Float.isFinite(share)) {
            share = 1.0f;
        }
        player.getPersistentData().putFloat(HEALTH_SHARE_KEY, Math.max(0.0f, Math.min(1.0f, share)));
    }

    /** Tells the player and everyone tracking them what scale their body has right now. */
    public static void sync(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PacketHandler.sentToTrackingAndSelf(
                new ClientboundSizePacket(player.getId(), MorphScale.combined(player)), player);
    }

    /** Sends one player's body scale to a single watcher, without touching the rest of the server. */
    public static void sendScale(ServerPlayer watcher, ServerPlayer target) {
        if (watcher == null || target == null) {
            return;
        }
        PacketHandler.sendToPlayer(
                new ClientboundSizePacket(target.getId(), MorphScale.combined(target)), watcher);
    }

    public static void applyAttributes(Player player) {
        if (player == null) {
            return;
        }
        float scale = get(player);
        double s = scale;
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);

        // Movement speed: a small body is quick and a grown one is heavy. Below normal size the
        // factor is the inverse square root (half size moves at about 141%), above it the size
        // raised to 0.8 (five times the body moves at about 3.6 times the speed) - full linear
        // scaling made a giant hard to steer around corners.
        double speedFactor = s >= 1.0d ? Math.pow(s, 0.8d) : 1.0d / Math.sqrt(s);
        AttributeInstance movement = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (movement != null) {
            movement.removeModifier(MOVEMENT_SPEED_MODIFIER);
            movement.addTransientModifier(new AttributeModifier(MOVEMENT_SPEED_MODIFIER, "narutoaddon:size_movement",
                    speedFactor - 1.0d, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }

        // Maximum health: the body is the size, so half size is half the pool and five times the
        // size is five times the pool.
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.removeModifier(MAX_HEALTH_MODIFIER);
            maxHealth.addTransientModifier(new AttributeModifier(MAX_HEALTH_MODIFIER, "narutoaddon:size_health",
                    s - 1.0d, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }

        // Attack damage: (scale - 1) * 2 at no Dharma mastery, growing to * 3 at full mastery.
        // A grown body hits harder and a shrunk one barely at all; growth to 5x therefore adds
        // 8 damage before mastery and 12 once the eye is fully practised.
        AttributeInstance attackDamage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attackDamage != null) {
            attackDamage.removeModifier(ATTACK_DAMAGE_MODIFIER);
            attackDamage.addTransientModifier(new AttributeModifier(ATTACK_DAMAGE_MODIFIER, "narutoaddon:size_attack_damage",
                    DharmaEyeAbility.sizeAttackBonus(ninjaData, scale), AttributeModifier.Operation.ADDITION));
        }

        // Attack knockback: (scale - 1) * 0.5
        AttributeInstance attackKnockback = player.getAttribute(Attributes.ATTACK_KNOCKBACK);
        if (attackKnockback != null) {
            attackKnockback.removeModifier(ATTACK_KNOCKBACK_MODIFIER);
            attackKnockback.addTransientModifier(new AttributeModifier(ATTACK_KNOCKBACK_MODIFIER, "narutoaddon:size_attack_knockback",
                    (s - 1.0d) * 0.5d, AttributeModifier.Operation.ADDITION));
        }

        // Step height: (scale - 1) * 0.6
        Attribute stepAttr = ForgeMod.STEP_HEIGHT_ADDITION.get();
        AttributeInstance stepHeight = player.getAttribute(stepAttr);
        if (stepHeight != null) {
            stepHeight.removeModifier(STEP_HEIGHT_MODIFIER);
            stepHeight.addTransientModifier(new AttributeModifier(STEP_HEIGHT_MODIFIER, "narutoaddon:size_step_height",
                    (s - 1.0d) * 0.6d, AttributeModifier.Operation.ADDITION));
        }

        // Entity reach: (scale - 1) * 2.5. The eye climbs with the whole body (8.1 blocks at 5x),
        // so reach has to grow faster than the eye or a giant aims over every mob at its feet: 13
        // blocks still cover a mob on the ground about 10.9 blocks out. The old 1.5 gave 9 blocks,
        // barely more than the giant's own height, which is why the eye was once lowered to sqrt(s).
        Attribute entityReachAttr = ForgeMod.ENTITY_REACH.get();
        AttributeInstance entityReach = player.getAttribute(entityReachAttr);
        if (entityReach != null) {
            entityReach.removeModifier(ENTITY_REACH_MODIFIER);
            entityReach.addTransientModifier(new AttributeModifier(ENTITY_REACH_MODIFIER, "narutoaddon:size_entity_reach",
                    (s - 1.0d) * 2.5d, AttributeModifier.Operation.ADDITION));
        }

        // Block reach: the same growth, so a giant can still see and touch what its hands are near.
        Attribute blockReachAttr = ForgeMod.BLOCK_REACH.get();
        AttributeInstance blockReach = player.getAttribute(blockReachAttr);
        if (blockReach != null) {
            blockReach.removeModifier(BLOCK_REACH_MODIFIER);
            blockReach.addTransientModifier(new AttributeModifier(BLOCK_REACH_MODIFIER, "narutoaddon:size_block_reach",
                    (s - 1.0d) * 2.5d, AttributeModifier.Operation.ADDITION));
        }
    }
}
