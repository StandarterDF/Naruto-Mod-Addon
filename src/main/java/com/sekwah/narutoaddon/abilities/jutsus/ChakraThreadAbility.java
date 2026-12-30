package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundChakraThreadPacket;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A line of chakra thrown out of the hand: latch it onto something and it reels the caster in, or
 * reels the thing it caught out towards the caster.
 *
 * <p>What it catches is whatever the caster is looking at, worked out the same way the rest of the
 * mod does it (see {@link Targeting}): a living thing first, otherwise the face of a block. The catch
 * is made once, at the start of the hold, and then held onto - looking away does not change what the
 * thread is tied to, which is the whole point of latching rather than dragging the aim around.</p>
 *
 * <p>What the thread caught decides how the caster moves. A caught creature is reeled towards the
 * caster the same way, aimed at the caster's chest, and the hold ends once it arrives. A caught
 * block turns the thread into a rope the caster hangs and swings on. That rope is simulated on the
 * caster's own client ({@code ClientChakraThreadPhysics}): a player's velocity is theirs to send,
 * so a nudge written only on the server is thrown away by the next movement packet. The server
 * holds the catch, bills chakra, draws the line for everyone and validates the end; this packet
 * hands the client the anchor, the initial rope length and the mastery/Tenseigan speed scale. The
 * rope is one-sided (slack rope never pushes), jump reels in while keeping the swing's tangential
 * momentum, sneak pays the rope out for a steady descent, and movement input pumps the swing.
 * Letting go of the thread mid-swing keeps the momentum of the arc; releasing while reeling or
 * arriving still slows the caster down so they do not slam into the wall.</p>
 *
 * <p>The thread lets go on its own when a reeled caster arrives or runs into something, when the
 * caught creature is gone, or when the caster lets go; either way the fall it caused is forgotten,
 * so a hard landing after a pull is not a death sentence.</p>
 *
 * <p>Mastery gently quickens the caster's own reel and slide down the rope, by up to a tenth
 * again at full mastery; it is deliberately a small nudge because a faster reel at full mastery
 * left no time to release or aim mid-flight. A learned Tenseigan lengthens the thread and still
 * speeds the rope up by its own multiplier. A creature pull keeps the full mastery bonus.</p>
 */
public class ChakraThreadAbility extends Ability implements Ability.Channeled {

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "chakra_thread");

    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }

    /** How far the thread can be thrown, in blocks. */
    private static final double RANGE = 32.0d;

    /** The Tenseigan turns the plain line into a gravity line: farther and faster. */
    private static final double UPGRADED_RANGE = 48.0d;
    private static final double UPGRADED_LEASH_RANGE = 72.0d;
    private static final double UPGRADED_SPEED = 1.4d;

    /** Most the caster's own rope speed grows with mastery; a full reel must stay controllable. */
    private static final float ROPE_MASTERY_BONUS = 0.10f;

    /** Chakra burnt for every tick the thread is held. */
    private static final float CHAKRA_PER_TICK = 0.25f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** The same two numbers for a creature being reeled in, which is a little slower than the caster. */
    private static final double MIN_ENTITY_PULL_SPEED = 0.3d;
    private static final double MAX_ENTITY_PULL_SPEED = 0.85d;
    private static final double ENTITY_PULL_SPEED_PER_BLOCK = 0.025d;

    /** A small lift so a dragged creature does not plough into every bump in the ground. */
    private static final double ENTITY_LIFT = 0.06d;

    /** How close a caught creature has to be before the thread is done with it. */
    private static final double ENTITY_ARRIVE_RANGE = 2.0d;

    /**
     * How far a caught creature may get from the caster before the thread loses it. Deliberately
     * wider than the throw so the caster can step back without the line snapping immediately.
     */
    private static final double LEASH_RANGE = 48.0d;

    /** Most motes drawn along the thread at once. */
    private static final int MAX_THREAD_POINTS = 10;

    /** How long a block anchor hint from the start packet stays worth using. */
    private static final int ANCHOR_HINT_TTL_TICKS = 10;

    /** How long after letting go of the thread the caster may still leap from the air, in ticks. */
    public static final long RELEASE_LEAP_WINDOW_TICKS = 20L;

    /** Persistent-data key holding the game time the release leap window closes at. */
    private static final String RELEASE_LEAP_UNTIL_TAG = "narutoaddon:chakra_thread_leap_until";

    /** Extra blocks of range allowed for the server's lagging eye when checking a client hint. */
    private static final double HINT_RANGE_SLACK = 12.0d;

    /** How close the server's own ray must land to the client point for the face to count. */
    private static final double HINT_FACE_TOLERANCE = 0.5d;

    /** A short-lived block point the caster's client raycast hit on the key-press frame. */
    private static final class AnchorHint {
        private final Vec3 anchor;
        private final long expiresAt;

        private AnchorHint(Vec3 anchor, long expiresAt) {
            this.anchor = anchor;
            this.expiresAt = expiresAt;
        }
    }

    /** The catch of one hold: either a creature or a point on a block, never both. */
    private static final class Pull {
        @Nullable
        private final LivingEntity entity;
        @Nullable
        private final Vec3 anchor;
        /** Initial reach of the rope for a block anchor; the client updates its copy while swinging. */
        private double ropeLength;

        private Pull(@Nullable LivingEntity entity, @Nullable Vec3 anchor) {
            this.entity = entity;
            this.anchor = anchor;
        }
    }

    /**
     * The catch of every caster currently holding the thread. The ability is a registry singleton,
     * so this is the one place the state of a hold lives; it is removed when the hold ends.
     */
    private final Map<UUID, Pull> pulls = new HashMap<>();

    /**
     * The client raycast points that came with a START packet. The server uses them on the first
     * upkeep tick instead of resolving the aim from its own, latency-lagged eye; they expire fast
     * and are always re-checked against the world before use.
     */
    private final Map<UUID, AnchorHint> anchorHints = new HashMap<>();

    /** Records the block point the caster's client hit on the press frame; null clears it. */
    public void hintAnchor(Player player, @Nullable Vec3 anchor) {
        if (anchor == null) {
            this.anchorHints.remove(player.getUUID());
            return;
        }
        long expiresAt = player.level().getGameTime() + ANCHOR_HINT_TTL_TICKS;
        this.anchorHints.put(player.getUUID(), new AnchorHint(anchor, expiresAt));
    }

    @Nullable
    private Vec3 takeAnchorHint(Player player) {
        AnchorHint hint = this.anchorHints.remove(player.getUUID());
        if (hint == null || player.level().getGameTime() > hint.expiresAt) {
            return null;
        }
        return hint.anchor;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    /** The thread has to be held: a tap never has the time to catch anything. */
    @Override
    public boolean canActivateBelowMinCharge() {
        return false;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (chargeAmount < 0) {
            return false;
        }
        // The price is agreed before anything is caught, so a caster who cannot pay does not leave a
        // stale catch behind for the next attempt to pick up.
        float cost = this.masteryCost(ninjaData, CHAKRA_PER_TICK);
        if (ninjaData.getChakra() < cost) {
            if (this.takeAnchorHint(player) != null) {
                sendInactive(player);
            }
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (chargeAmount == 0) {
            Vec3 hinted = this.takeAnchorHint(player);
            Pull pull = this.resolve(player, ninjaData, hinted);
            if (pull == null) {
                if (hinted != null) {
                    sendInactive(player);
                }
                player.displayClientMessage(Component.translatable("jutsu.fail.thread.notarget",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
                return false;
            }
            this.pulls.put(player.getUUID(), pull);
            if (pull.anchor != null && player instanceof ServerPlayer serverPlayer) {
                PacketHandler.sendToPlayer(new ClientboundChakraThreadPacket(pull.anchor, pull.ropeLength,
                        ropeScaleFor(ninjaData)), serverPlayer);
            } else if (hinted != null) {
                // The server caught a creature while the client had latched a block; drop the local
                // provisional rope so it does not fight the real pull.
                sendInactive(player);
            }
        } else if (!this.pulls.containsKey(player.getUUID())) {
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        Pull pull = this.pulls.get(player.getUUID());
        if (pull == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        // A hold is deliberate vertical travel; the ground it ends over is not a fall.
        player.fallDistance = 0.0f;
        if (pull.entity != null) {
            if (!stillLatched(player, pull.entity, enhanced(ninjaData))) {
                this.finish(player, ninjaData, false);
                return;
            }
            if (this.reelIn(player, pull.entity, pullScale(ninjaData))) {
                this.finish(player, ninjaData, true);
                return;
            }
            drawThread(level, player, centreOf(pull.entity));
        } else {
            // The caster's own client owns the rope: it reads the local jump/sneak/movement keys
            // and writes the velocity before vanilla moves the body. The server only keeps the
            // catch alive and draws the line for the caster and everyone watching.
            drawThread(level, player, pull.anchor);
        }
    }

    /**
     * Called when the caster's client reports that a reel arrived at the anchor or hit a wall. The
     * client has already bled the velocity so the body does not slam into the block; the server
     * closes the hold and credits the successful pull.
     */
    public void completeChannel(Player player, INinjaData ninjaData, int ticksChanneled) {
        Pull pull = this.pulls.get(player.getUUID());
        if (pull == null || pull.anchor == null) {
            return;
        }
        this.finish(player, ninjaData, true);
    }

    /**
     * Reels a caught creature towards the caster's chest. Returns whether it has arrived, at which
     * point the hold is over and it is left standing in front of the caster.
     */
    private boolean reelIn(Player caster, LivingEntity target, double pullScale) {
        Vec3 chest = caster.position().add(0.0d, 1.0d, 0.0d);
        Vec3 to = chest.subtract(centreOf(target));
        double distance = to.length();
        if (distance <= ENTITY_ARRIVE_RANGE) {
            // Caught: stop the reel rather than carry the creature past the caster.
            target.setDeltaMovement(target.getDeltaMovement().scale(0.2d));
            target.hurtMarked = true;
            return true;
        }
        target.fallDistance = 0.0f;
        double speed = Math.min(MAX_ENTITY_PULL_SPEED,
                MIN_ENTITY_PULL_SPEED + distance * ENTITY_PULL_SPEED_PER_BLOCK) * pullScale;
        target.setDeltaMovement(to.normalize().scale(speed).add(0.0d, ENTITY_LIFT, 0.0d));
        target.hurtMarked = true;
        return false;
    }

    /** Works out what the thread catches: the press-frame block hint, a living thing, otherwise a block face. */
    @Nullable
    private Pull resolve(Player player, INinjaData ninjaData, @Nullable Vec3 hintedAnchor) {
        double range = rangeFor(ninjaData);
        if (hintedAnchor != null && isAnchorVisible(player, hintedAnchor, range)) {
            Pull pull = new Pull(null, hintedAnchor);
            pull.ropeLength = centreOf(player).distanceTo(hintedAnchor);
            return pull;
        }
        Entity looked = Targeting.softTarget(player, range, e -> e instanceof LivingEntity);
        if (looked instanceof LivingEntity living && canCatch(player, living)) {
            return new Pull(living, null);
        }
        BlockHitResult block = Targeting.lookedAtBlock(player, range);
        if (block != null) {
            Vec3 anchor = block.getLocation();
            Pull pull = new Pull(null, anchor);
            pull.ropeLength = centreOf(player).distanceTo(anchor);
            return pull;
        }
        return null;
    }

    /**
     * Trusts a client-reported anchor only when it is a point on a collision face the server can
     * still see from the caster's (possibly lagging) eye and within the thread's range.
     */
    private static boolean isAnchorVisible(Player player, Vec3 anchor, double range) {
        if (!Double.isFinite(anchor.x) || !Double.isFinite(anchor.y) || !Double.isFinite(anchor.z)) {
            return false;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        Vec3 eye = player.getEyePosition();
        double limit = range + HINT_RANGE_SLACK;
        if (eye.distanceToSqr(anchor) > limit * limit) {
            return false;
        }
        Vec3 away = anchor.subtract(eye);
        double length = away.length();
        if (length < 1.0e-4d) {
            return false;
        }
        Vec3 reach = anchor.add(away.scale(0.05d / length));
        BlockHitResult hit = level.clip(new ClipContext(eye, reach,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK
                && hit.getLocation().distanceToSqr(anchor) <= HINT_FACE_TOLERANCE * HINT_FACE_TOLERANCE;
    }

    /** Anything alive is fair game except the caster, their allies and untouchable players. */
    public static boolean canCatch(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || target.isSpectator() || Friends.isOwnSide(caster, target)) {
            return false;
        }
        return !(target instanceof Player player) || (!player.isCreative() && !player.isSpectator());
    }

    private static boolean enhanced(INinjaData ninjaData) {
        return AbilityUnlocks.isUnlocked(ninjaData, TenseiganAbility.ID);
    }

    /** Throw range for the current caster, used by both the client raycast and the server check. */
    public static double rangeFor(INinjaData ninjaData) {
        return enhanced(ninjaData) ? UPGRADED_RANGE : RANGE;
    }

    /** Mastery quickens a caught creature by up to half again; a learned Tenseigan stacks on top. */
    private double pullScale(INinjaData ninjaData) {
        double scale = Mastery.scaledBonus(ninjaData, this, 1.0f);
        if (enhanced(ninjaData)) {
            scale *= UPGRADED_SPEED;
        }
        return scale;
    }

    /**
     * Speed multiplier for the caster's own rope (client-side reel and descent). Mastery only adds
     * up to a tenth so a full-mastery caster still has time to react before the anchor arrives;
     * the Tenseigan keeps its own faster-line multiplier.
     */
    public static double ropeScaleFor(INinjaData ninjaData) {
        double scale = 1.0d + ROPE_MASTERY_BONUS * Mastery.level(ninjaData, ID);
        if (enhanced(ninjaData)) {
            scale *= UPGRADED_SPEED;
        }
        return scale;
    }

    private static boolean stillLatched(Player caster, LivingEntity target, boolean enhanced) {
        double leash = enhanced ? UPGRADED_LEASH_RANGE : LEASH_RANGE;
        return !target.isRemoved()
                && !target.isSpectator()
                && target.level() == caster.level()
                && target.distanceToSqr(caster) <= leash * leash;
    }

    /**
     * Ends a hold that ran its course on its own: the caster arrived, hit a wall, or lost the catch.
     * Chakra stops being paid at once rather than waiting for the keys to come up, and the hold is
     * credited as a use if it actually pulled something.
     */
    private void finish(Player player, INinjaData ninjaData, boolean mastered) {
        Pull pull = this.pulls.remove(player.getUUID());
        boolean blockAnchor = pull != null && pull.anchor != null;
        player.fallDistance = 0.0f;
        grantReleaseWindow(player, ninjaData);
        if (blockAnchor) {
            // The client already bled its velocity when it reported the arrival; only drop the rope.
            sendInactive(player);
        } else {
            // Do not keep the momentum of a pull that ended on the server.
            player.setDeltaMovement(player.getDeltaMovement().scale(0.3d));
            player.hurtMarked = true;
        }
        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player, SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 0.5f, 1.5f);
        }
        if (mastered) {
            // A completed pull is one cast's worth of practice. recordMastery is kept empty so an
            // early release cannot earn anything, so the credit goes straight through the credit
            // funnel here, where a successful pull actually ended.
            this.recordMasteryCredit(player, ninjaData, 1.0f);
        }
        ChannelEnd.end(player, ninjaData);
    }

    /**
     * Letting go of the thread re-arms the caster's double jump and opens a short window to leap
     * straight from the air with the momentum the rope left them.
     */
    private static void grantReleaseWindow(Player player, INinjaData ninjaData) {
        ninjaData.getDoubleJumpData().canDoubleJumpServer = true;
        player.getPersistentData().putLong(RELEASE_LEAP_UNTIL_TAG,
                player.level().getGameTime() + RELEASE_LEAP_WINDOW_TICKS);
    }

    /**
     * @return whether the caster is still inside the one second after letting go of Chakra Thread,
     *         during which Leap may be taken from the air.
     */
    public static boolean hasReleaseLeapWindow(Player player) {
        long until = player.getPersistentData().getLong(RELEASE_LEAP_UNTIL_TAG);
        return until > 0L && player.level().getGameTime() <= until;
    }

    /** Spends the release leap window, so one thread release grants exactly one air Leap. */
    public static void consumeReleaseLeapWindow(Player player) {
        player.getPersistentData().remove(RELEASE_LEAP_UNTIL_TAG);
    }

    private static void sendInactive(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            PacketHandler.sendToPlayer(ClientboundChakraThreadPacket.inactive(), serverPlayer);
        }
    }

    /**
     * A guard that catches nothing is not practice: only a successful pull (see {@link #finish})
     * earns anything through {@link #recordMasteryCredit}, so releasing the thread early cannot
     * train it.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        Pull pull = this.pulls.remove(player.getUUID());
        boolean blockAnchor = pull != null && pull.anchor != null;
        boolean held = ticksActive > 0 || pull != null;
        player.fallDistance = 0.0f;
        if (held) {
            grantReleaseWindow(player, ninjaData);
        }
        if (blockAnchor) {
            // The client owns the caster's momentum and has already kept or bled it on release;
            // just drop the rope there.
            sendInactive(player);
        }
        if (ticksActive > 0) {
            // Letting go mid-swing keeps the momentum of the arc on the client. A creature catch
            // still stops the caster short the old way instead of carrying them on.
            if (pull != null && !blockAnchor) {
                player.setDeltaMovement(player.getDeltaMovement().scale(0.3d));
                player.hurtMarked = true;
            }
            if (player.level() instanceof ServerLevel level) {
                level.playSound(null, player, SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 0.4f, 1.4f);
            }
        }
    }

    /** A line of sparks from the caster's hand to whatever the thread is tied to. */
    private static void drawThread(ServerLevel level, Player caster, Vec3 end) {
        Vec3 hand = JutsuEffects.handPosition(caster);
        Vec3 span = end.subtract(hand);
        int points = Math.max(2, Math.min(MAX_THREAD_POINTS, (int) (span.length() * 1.5d)));
        for (int i = 1; i <= points; i++) {
            Vec3 at = hand.add(span.scale(i / (double) (points + 1)));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z,
                    1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
    }

    private static Vec3 centreOf(Entity entity) {
        return entity.position().add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
    }
}
