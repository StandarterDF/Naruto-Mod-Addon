package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraThreadAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.keybinds.AddonKeyMappings;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerAbilityChannelPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * Client half of the chakra thread's block catch: the caster's own rope physics.
 *
 * <p>A player's velocity is theirs to send. The server may write a movement value every tick, but
 * the next movement packet carries the client's own idea of where the body is going and the server
 * correction is thrown away. That is why the thread used to ignore the jump key entirely on a
 * server-side player (vanilla only mirrors {@code LivingEntity#jumping} for a player who is riding)
 * and why the rope never actually held the body. Here the local player is moved before
 * {@code aiStep} runs, on {@link LivingEvent.LivingTickEvent}, exactly like the adhesion handler.</p>
 *
 * <p>The rope is a one-sided distance constraint: it only stops the body from getting farther from
 * the anchor than the rope's current length, and a slack rope never pushes. A constraint step keeps
 * the tangential displacement of the velocity and only adds the radial part needed to land on the
 * rope's sphere; projecting the whole velocity onto the sphere instead loses energy every tick and
 * made a swing sink lower each pass. Air drag on the rope is softened to a slow 0.995 per tick,
 * so a pure pendulum visibly settles over a few arcs instead of dying in one pass or swinging
 * forever; movement input pumps energy back in. Nothing replaces the velocity wholesale: reeling
 * only sets the radial component inward while the tangential swing is kept, and the climb speed
 * ramps on the rope itself so gravity cannot cancel the pull. Letting go while swinging starts
 * {@link #MOMENTUM_CARRY_TICKS} ticks of the same lightly damped flight so the released momentum
 * carries the caster up the far side; releasing or finishing a reel bleeds the speed to 30 % so
 * the caster does not slam into the anchor.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientChakraThreadPhysics {

    /** How far from the anchor counts as having arrived during a reel. */
    private static final double ARRIVE_RANGE = 1.8d;

    /**
     * How many reeling ticks are watched before requiring the rope to have actually shortened.
     * Touching a wall while climbing along it keeps {@code horizontalCollision} set, so that flag
     * cannot end the pull on its own; a reel only ends when the caster arrives or stops making
     * progress toward the anchor (blocked by geometry) for a whole window.
     */
    private static final int REEL_STALL_WINDOW = 20;

    /** Minimum blocks of closing distance expected over one stall window. */
    private static final double REEL_STALL_MIN_PROGRESS = 0.25d;

    /**
     * Pulling on the rope is a steady climb, not a grapple launch: a constant pull speed reached
     * through a short acceleration ramp. The old distance-scaled speed snapped the body to 0.6-0.9
     * blocks per tick in one step and felt like a violent yank.
     */
    private static final double REEL_SPEED = 0.28d;
    private static final double REEL_ACCEL = 0.02d;

    /** Steady drop speed while sneak is held in the air, before the rope speed scale. */
    private static final double DESCEND_SPEED = 0.2d;

    /** Sideways damping while sliding down the rope on sneak. */
    private static final double DESCEND_SIDEWAYS_DAMPING = 0.8d;

    /** Tangential push from movement input while swinging, blocks per tick squared. */
    private static final double SWING_PUMP_ACCEL = 0.03d;

    /** Ceiling on swing speed so pumping cannot run away with the caster. */
    private static final double MAX_SWING_SPEED = 1.2d;

    /**
     * How long a swing release keeps its momentum drag-free. Vanilla air drag (0.91 horizontal)
     * kills a launched arc in a dozen ticks; this window lets the released body rise back to the
     * height it would have reached on the rope.
     */
    private static final int MOMENTUM_CARRY_TICKS = 40;

    /**
     * Fraction of the stored speed kept per tick on the rope and during a released swing's
     * momentum carry. 1.0 made a swing perpetual; 0.96 (the old value) killed it within a single
     * pass. This keeps roughly 70 % of the energy over a typical half-swing, so the arc visibly
     * settles without dying at once, and pumping can still feed it back.
     */
    private static final double AIR_RETENTION = 0.995d;

    /** Drag values vanilla applies after its move step. */
    private static final double AIR_HORIZONTAL_DRAG = 0.91d;
    private static final double AIR_VERTICAL_DRAG = 0.98d;

    /**
     * Vanilla stores the velocity already multiplied by the drag above. Scaling it back by
     * retention / drag leaves the wanted net retention for the next move.
     */
    private static final double HORIZONTAL_COMPENSATION = AIR_RETENTION / AIR_HORIZONTAL_DRAG;
    private static final double VERTICAL_COMPENSATION = AIR_RETENTION / AIR_VERTICAL_DRAG;

    /**
     * The channel tracker can arrive a tick or two after the start packet. The rope is allowed to
     * run for this many ticks without seeing {@code chakra_thread} as the channel, then it is dropped.
     */
    private static final int SYNC_GRACE_TICKS = 5;

    /**
     * How long a rope started locally from the press-frame raycast may run before the server's
     * active/inactive answer arrives. A normal answer confirms or drops it much sooner; this is
     * only the fallback for a lost or delayed packet.
     */
    private static final int PROVISIONAL_GRACE_TICKS = 10;

    /** The caught point and the rope state that belongs to it, local to this client's caster. */
    private static final class Rope {
        private final Vec3 anchor;
        private double ropeLength;
        private double ropeScale;
        private boolean reeling;
        /** Current climb speed along the rope, ramped separately from gravity. */
        private double reelSpeed;
        /** Distance to the anchor at the start of the current stall-check window; negative = unset. */
        private double reelCheckDistance = -1.0d;
        /** Reeling ticks spent in the current stall-check window. */
        private int reelCheckTicks;
        private int ageTicks;
        private boolean channelConfirmed;
        /** True until the server's active packet confirms the locally predicted anchor. */
        private boolean provisional;

        private Rope(Vec3 anchor, double ropeLength, double ropeScale) {
            this.anchor = anchor;
            this.ropeLength = ropeLength;
            this.ropeScale = ropeScale;
        }
    }

    @Nullable
    private static Rope rope;

    /** Remaining ticks of drag-free flight after a swing release. */
    private static int momentumCarryTicks;

    /**
     * Ceiling on horizontal speed during the carry, seeded from the actual release speed and decayed
     * with the same retention. Without it the retained vanilla air control is no longer damped and
     * holding a movement key in flight speeds the caster up past the speed they left the rope with.
     */
    private static double momentumSpeedCap = -1.0d;

    private ClientChakraThreadPhysics() {
    }

    /** Called from the server packet when a block catch starts or confirms the local prediction. */
    public static void begin(Vec3 anchor, double ropeLength, double ropeScale) {
        if (anchor == null) {
            momentumCarryTicks = 0;
            momentumSpeedCap = -1.0d;
            rope = null;
            return;
        }
        Rope current = rope;
        if (current != null && current.provisional && sameAnchor(current.anchor, anchor)) {
            // Confirmation of the press-frame anchor: keep the locally started rope, its already
            // accurate length and any reel/swing state, and take the server's mastery/eye speed.
            current.provisional = false;
            current.ropeScale = Math.max(0.01d, ropeScale);
            current.ageTicks = 0;
            current.channelConfirmed = false;
            return;
        }
        momentumCarryTicks = 0;
        momentumSpeedCap = -1.0d;
        rope = new Rope(anchor, Math.max(0.1d, ropeLength), Math.max(0.01d, ropeScale));
    }

    /**
     * Starts a rope on the key-press frame from the client's own raycast, before the server has
     * answered. The rope is provisional: it is either confirmed by the server's active packet or
     * dropped without leaving any swing momentum.
     */
    public static void beginLocal(Vec3 anchor, double ropeLength, double ropeScale) {
        momentumCarryTicks = 0;
        momentumSpeedCap = -1.0d;
        if (anchor == null) {
            rope = null;
            return;
        }
        Rope created = new Rope(anchor, Math.max(0.1d, ropeLength), Math.max(0.01d, ropeScale));
        created.provisional = true;
        rope = created;
    }

    private static boolean sameAnchor(Vec3 first, Vec3 second) {
        return first.distanceToSqr(second) <= 1.0e-4d;
    }

    /** Called from the server packet when the server ends the hold for a reason of its own. */
    public static void end() {
        Rope current = rope;
        if (current == null) {
            return;
        }
        if (current.provisional) {
            // The server refused or replaced the local anchor: a provisional rope owes no momentum.
            rope = null;
            momentumCarryTicks = 0;
            momentumSpeedCap = -1.0d;
            return;
        }
        if (current.reeling) {
            Player player = Minecraft.getInstance().player;
            if (player != null) {
                player.setDeltaMovement(player.getDeltaMovement().scale(0.3d));
                player.fallDistance = 0.0f;
            }
            momentumCarryTicks = 0;
            momentumSpeedCap = -1.0d;
        } else {
            momentumCarryTicks = MOMENTUM_CARRY_TICKS;
            momentumSpeedCap = -1.0d;
        }
        rope = null;
    }

    /**
     * Called when the caster's key comes up or a screen opens. A swing release gets a window of
     * drag-free flight so the momentum carries; a reel still bleeds it so the caster does not hit
     * the wall they were being pulled into.
     */
    public static void onKeyReleased(@Nullable Player player) {
        Rope current = rope;
        if (current == null) {
            return;
        }
        if (current.provisional) {
            // Released before the server answered: drop the prediction without granting momentum.
            rope = null;
            momentumCarryTicks = 0;
            momentumSpeedCap = -1.0d;
            return;
        }
        if (current.reeling) {
            if (player != null) {
                player.setDeltaMovement(player.getDeltaMovement().scale(0.3d));
                player.fallDistance = 0.0f;
            }
            momentumCarryTicks = 0;
            momentumSpeedCap = -1.0d;
        } else {
            momentumCarryTicks = MOMENTUM_CARRY_TICKS;
            momentumSpeedCap = -1.0d;
        }
        rope = null;
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) {
            return;
        }
        if (player != Minecraft.getInstance().player) {
            return;
        }
        Rope current = rope;
        if (current == null) {
            tickMomentumCarry(player);
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null || !AddonKeyMappings.CHAKRA_THREAD.isDown()) {
            boolean wasSwinging = !current.reeling;
            onKeyReleased(player);
            if (wasSwinging) {
                // The release happened before this tick's move: carry the still-stored momentum
                // immediately instead of letting vanilla drag eat a tick first.
                tickMomentumCarry(player);
            }
            return;
        }
        if (player.level() == null || !player.level().isClientSide || player.isSpectator() || !player.isAlive()) {
            rope = null;
            momentumCarryTicks = 0;
            momentumSpeedCap = -1.0d;
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (current.provisional) {
            if (current.ageTicks >= PROVISIONAL_GRACE_TICKS) {
                rope = null;
                momentumCarryTicks = 0;
                momentumSpeedCap = -1.0d;
                return;
            }
        } else if (ninjaData != null && ChakraThreadAbility.ID.equals(ninjaData.getCurrentlyChanneledAbility())) {
            current.channelConfirmed = true;
        } else if (current.channelConfirmed || current.ageTicks >= SYNC_GRACE_TICKS) {
            boolean wasSwinging = !current.reeling;
            onKeyReleased(player);
            if (wasSwinging) {
                tickMomentumCarry(player);
            }
            return;
        }
        current.ageTicks++;

        Vec3 centre = player.position().add(0.0d, player.getBbHeight() * 0.5d, 0.0d);
        Vec3 relative = centre.subtract(current.anchor);
        double distance = relative.length();
        if (distance < 1.0e-4d) {
            complete(player);
            return;
        }
        Vec3 outward = relative.scale(1.0d / distance);
        Vec3 velocity = player.getDeltaMovement();
        boolean onGround = player.onGround();
        Input input = player.input;
        boolean jumping = input != null && input.jumping;
        boolean sneaking = input != null ? input.shiftKeyDown : player.isShiftKeyDown();
        player.fallDistance = 0.0f;

        if (jumping) {
            boolean starting = !current.reeling;
            current.reeling = true;
            if (distance <= ARRIVE_RANGE) {
                complete(player);
                return;
            }
            // Being pressed against a wall is normal while reeling up along it: horizontalCollision
            // stays set the whole climb, so ending on it cancelled the pull the moment it started.
            // Instead watch whether the rope actually shortens; if geometry blocks the caster, the
            // distance stops closing and the hold ends after a full window.
            if (current.reelCheckDistance < 0.0d) {
                current.reelCheckDistance = distance;
                current.reelCheckTicks = 0;
            } else {
                current.reelCheckTicks++;
                if (current.reelCheckTicks >= REEL_STALL_WINDOW) {
                    if (distance >= current.reelCheckDistance - REEL_STALL_MIN_PROGRESS) {
                        complete(player);
                        return;
                    }
                    current.reelCheckDistance = distance;
                    current.reelCheckTicks = 0;
                }
            }
            if (!onGround) {
                velocity = compensateAirDrag(velocity);
            }
            double radial = velocity.dot(outward);
            double targetReelSpeed = Math.max(0.0d, REEL_SPEED * current.ropeScale);
            double maxStep = Math.max(0.0d, REEL_ACCEL * current.ropeScale);
            if (starting) {
                // A jump or swing already carrying the body towards the anchor gives a head start;
                // gravity pulling away from it does not.
                current.reelSpeed = Math.min(targetReelSpeed, Math.max(0.0d, -radial));
            }
            // The climb speed lives on the rope rather than in the stored velocity, so gravity
            // cannot cancel the ramp: with only a per-tick velocity step gravity (0.08) was larger
            // than the acceleration and holding jump did not start a pull at all.
            current.reelSpeed = Math.min(targetReelSpeed, current.reelSpeed + maxStep);
            Vec3 tangential = velocity.subtract(outward.scale(radial));
            velocity = tangential.subtract(outward.scale(current.reelSpeed));
            // The rope shortens with the actual climb; from slack it first catches up to the real
            // distance.
            current.ropeLength = Math.max(ARRIVE_RANGE,
                    Math.min(current.ropeLength, distance) - current.reelSpeed);
            velocity = constrainToRope(relative, velocity, current.ropeLength);
            player.setDeltaMovement(velocity);
            return;
        }

        boolean wasReeling = current.reeling;
        current.reeling = false;
        current.reelSpeed = 0.0d;
        current.reelCheckDistance = -1.0d;
        current.reelCheckTicks = 0;

        if (sneaking && !onGround) {
            double descendSpeed = DESCEND_SPEED * current.ropeScale;
            velocity = new Vec3(velocity.x * DESCEND_SIDEWAYS_DAMPING, -descendSpeed,
                    velocity.z * DESCEND_SIDEWAYS_DAMPING);
            current.ropeLength = Math.max(current.ropeLength, distance + descendSpeed);
            velocity = constrainToRope(relative, velocity, current.ropeLength);
            player.setDeltaMovement(velocity);
            return;
        }

        if (!onGround) {
            velocity = compensateAirDrag(velocity);
        }
        if (wasReeling) {
            // When the climb stops the rope holds the radial position: drop the inward chord speed
            // the reel added, or it would keep dragging the body into the anchor after release.
            double radial = velocity.dot(outward);
            velocity = velocity.subtract(outward.scale(radial));
        }
        if (!onGround) {
            Vec3 wish = wishDirection(player, input);
            if (wish.lengthSqr() > 1.0e-6d) {
                Vec3 tangentWish = wish.subtract(outward.scale(wish.dot(outward)));
                double length = tangentWish.length();
                if (length > 1.0e-4d) {
                    velocity = velocity.add(tangentWish.scale(SWING_PUMP_ACCEL / length));
                }
            }
            double speed = velocity.length();
            if (speed > MAX_SWING_SPEED) {
                velocity = velocity.scale(MAX_SWING_SPEED / speed);
            }
        }

        velocity = constrainToRope(relative, velocity, current.ropeLength);
        player.setDeltaMovement(velocity);
    }

    /**
     * Keeps a released swing's momentum for a short airtime window: the same drag cancellation used
     * on the rope, stopped as soon as the caster lands, enters a fluid, or starts flying another way.
     */
    private static void tickMomentumCarry(LocalPlayer player) {
        if (momentumCarryTicks <= 0) {
            return;
        }
        if (player.onGround() || player.onClimbable() || player.isInWater() || player.isInLava()
                || player.isFallFlying() || player.isPassenger() || player.isSpectator()
                || !player.isAlive() || player.getAbilities().flying) {
            momentumCarryTicks = 0;
            momentumSpeedCap = -1.0d;
            return;
        }
        // An external launch (Leap, a dash) replaces the carried swing velocity outright. The old
        // momentum cap would clamp that launch back down to the release speed and leave only its
        // vertical part, so the carry stops here and the new velocity is left untouched.
        if (player.getDeltaMovement().length() > MAX_SWING_SPEED * 1.1d) {
            momentumCarryTicks = 0;
            momentumSpeedCap = -1.0d;
            return;
        }
        Vec3 velocity = compensateAirDrag(player.getDeltaMovement());
        double horizontalSpeed = Math.hypot(velocity.x, velocity.z);
        if (momentumSpeedCap < 0.0d) {
            // First tick of the carry: the compensated velocity is the speed the caster actually
            // left the rope with.
            momentumSpeedCap = horizontalSpeed;
        } else {
            momentumSpeedCap *= AIR_RETENTION;
            if (horizontalSpeed > momentumSpeedCap && horizontalSpeed > 1.0e-6d) {
                // Vanilla air control adds a little speed every tick; the drag compensation above
                // would otherwise preserve it and let the caster outrun their own release speed.
                double scale = momentumSpeedCap / horizontalSpeed;
                velocity = new Vec3(velocity.x * scale, velocity.y, velocity.z * scale);
            }
        }
        player.setDeltaMovement(velocity);
        player.fallDistance = 0.0f;
        momentumCarryTicks--;
    }

    /**
     * Keeps the tangential displacement of the move and solves only the radial part needed to land
     * on the sphere of {@code ropeLength} around the anchor. Unlike projecting the whole velocity
     * onto the sphere, this does not shrink the tangential speed each tick, so a swing conserves
     * energy and returns to the height it started from. Triggers only when the free move would
     * stretch the rope past its length; a slack rope never pushes.
     */
    private static Vec3 constrainToRope(Vec3 relative, Vec3 velocity, double ropeLength) {
        Vec3 predicted = relative.add(velocity);
        double predictedDistance = predicted.length();
        if (predictedDistance <= ropeLength || predictedDistance < 1.0e-9d) {
            return velocity;
        }
        double distance = relative.length();
        if (distance < 1.0e-6d) {
            return velocity;
        }
        Vec3 normal = relative.scale(1.0d / distance);
        double radial = velocity.dot(normal);
        Vec3 tangential = velocity.subtract(normal.scale(radial));
        double tangentialSquared = tangential.lengthSqr();
        double ropeSquared = ropeLength * ropeLength;
        if (tangentialSquared >= ropeSquared) {
            // Too fast for a very short rope: fall back to a plain projection onto the sphere.
            Vec3 constrained = predicted.scale(ropeLength / predictedDistance);
            return constrained.subtract(relative);
        }
        double radialOffset = Math.sqrt(ropeSquared - tangentialSquared) - distance;
        return tangential.add(normal.scale(radialOffset));
    }

    /**
     * Cancels the vanilla air drag on a stored velocity: the previous move already multiplied the
     * horizontal part by 0.91 and the vertical part by 0.98, so scaling by the compensation factors
     * recovers the drag-free velocity (with this tick's gravity still included).
     */
    private static Vec3 compensateAirDrag(Vec3 velocity) {
        return new Vec3(velocity.x * HORIZONTAL_COMPENSATION, velocity.y * VERTICAL_COMPENSATION,
                velocity.z * HORIZONTAL_COMPENSATION);
    }

    /** World-space horizontal direction of the movement keys, or zero when no key is held. */
    private static Vec3 wishDirection(LocalPlayer player, @Nullable Input input) {
        if (input == null) {
            return Vec3.ZERO;
        }
        float forward = input.forwardImpulse;
        float strafe = input.leftImpulse;
        if (Math.abs(forward) < 1.0e-4f && Math.abs(strafe) < 1.0e-4f) {
            return Vec3.ZERO;
        }
        double yaw = Math.toRadians(player.getYRot());
        Vec3 forwardDirection = new Vec3(-Math.sin(yaw), 0.0d, Math.cos(yaw));
        Vec3 leftDirection = new Vec3(Math.cos(yaw), 0.0d, Math.sin(yaw));
        Vec3 wish = forwardDirection.scale(forward).add(leftDirection.scale(strafe));
        double length = wish.length();
        return length > 1.0e-4d ? wish.scale(1.0d / length) : Vec3.ZERO;
    }

    /** The reel arrived or hit something: bleed the speed and tell the server the pull completed. */
    private static void complete(Player player) {
        if (rope == null) {
            return;
        }
        player.setDeltaMovement(player.getDeltaMovement().scale(0.3d));
        player.fallDistance = 0.0f;
        rope = null;
        momentumCarryTicks = 0;
        momentumSpeedCap = -1.0d;
        PacketHandler.sendToServer(new ServerAbilityChannelPacket(ChakraThreadAbility.ID,
                ServerAbilityChannelPacket.ChannelStatus.COMPLETE));
    }
}
