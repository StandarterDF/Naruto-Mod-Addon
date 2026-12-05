package com.sekwah.narutoaddon.network.s2c;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Tells clients where a Kamui vortex post-effect should play.
 *
 * <p>Three anchoring modes are supported: full-screen swirl on the caster's own view, a vortex
 * anchored to a live entity (a body being dragged in) and one anchored to a fixed world position
 * (an arrival or departure point).</p>
 *
 * <p>Three phases decide how the swirl moves: {@link #PHASE_ABSORB} tightens over its lifetime,
 * {@link #PHASE_EMERGE} unwinds (the same swirl played backwards) and {@link #PHASE_HOLD} stays open
 * at full strength for as long as the caster keeps the technique up, refreshed by keepalive packets,
 * and fades out by itself once they stop.</p>
 */
public class KamuiVortexS2CPacket {

    /** The caster's own screen: the screen centre swirls, radius covers the whole view. */
    public static final int TYPE_SELF_FULLSCREEN = 0;
    /** Anchored to a live entity (a body being swallowed), offset up to its eye/body centre. */
    public static final int TYPE_ENTITY_ANCHORED = 1;
    /** Anchored to a fixed world position (an arrival or departure point). */
    public static final int TYPE_WORLD_POS = 2;

    /** A swirl that tightens and darkens over its lifetime - a body being pulled in. */
    public static final int PHASE_ABSORB = 0;
    /** The same swirl played backwards: it unfolds and lets the scene go. */
    public static final int PHASE_EMERGE = 1;
    /** A swirl held open at full strength while the caster keeps the technique up. */
    public static final int PHASE_HOLD = 2;

    private final int type;
    private final int entityId;
    private final double x;
    private final double y;
    private final double z;
    private final float yOffset;
    private final float worldRadius;
    private final float maxStrength;
    private final int durationTicks;
    private final int phase;

    public KamuiVortexS2CPacket(int type, int entityId, double x, double y, double z, float yOffset,
                                float worldRadius, float maxStrength, int durationTicks, int phase) {
        this.type = type;
        this.entityId = entityId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yOffset = yOffset;
        this.worldRadius = worldRadius;
        this.maxStrength = maxStrength;
        this.durationTicks = durationTicks;
        this.phase = phase;
    }

    public static void encode(KamuiVortexS2CPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.type);
        buffer.writeVarInt(msg.entityId);
        buffer.writeDouble(msg.x);
        buffer.writeDouble(msg.y);
        buffer.writeDouble(msg.z);
        buffer.writeFloat(msg.yOffset);
        buffer.writeFloat(msg.worldRadius);
        buffer.writeFloat(msg.maxStrength);
        buffer.writeVarInt(msg.durationTicks);
        buffer.writeVarInt(msg.phase);
    }

    public static KamuiVortexS2CPacket decode(FriendlyByteBuf buffer) {
        return new KamuiVortexS2CPacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readVarInt(),
                buffer.readVarInt()
        );
    }

    // Accessors (record-style, no "get" prefix) — both callers and the handler can also read
    // the private fields directly because Handler is a nested class.
    public int type() { return type; }
    public int entityId() { return entityId; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }
    public float yOffset() { return yOffset; }
    public float worldRadius() { return worldRadius; }
    public float maxStrength() { return maxStrength; }
    public int durationTicks() { return durationTicks; }
    public int phase() { return phase; }

    public static class Handler {
        public static void handle(KamuiVortexS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                com.sekwah.narutoaddon.client.vortex.KamuiVortexManager.add(
                        msg.type, msg.entityId, msg.x, msg.y, msg.z,
                        msg.yOffset, msg.worldRadius, msg.maxStrength, msg.durationTicks, msg.phase);
            }));
            context.setPacketHandled(true);
        }
    }
}
