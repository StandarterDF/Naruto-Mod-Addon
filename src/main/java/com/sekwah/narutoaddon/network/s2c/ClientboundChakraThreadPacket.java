package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientChakraThreadPhysics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The server's side of a chakra thread latched onto a block point.
 *
 * <p>A player's local velocity belongs to their own client: the server can write a movement value
 * every tick, but the next movement packet carries the client's own idea of where the body is
 * going and the correction is lost. So for a block catch the swing, the reel, the slide down and
 * the momentum kept on release are all simulated in {@link ClientChakraThreadPhysics}; this packet
 * hands that client the fixed anchor, the current rope length and the speed scale the server
 * worked out from mastery and the Tenseigan. A second packet with {@code active == false} clears
 * the rope when the server ends the hold for a reason of its own (chakra ran out, another hold
 * started, the client reported the reel finished).</p>
 */
public class ClientboundChakraThreadPacket {

    private final boolean active;
    private final double anchorX;
    private final double anchorY;
    private final double anchorZ;
    private final double ropeLength;
    private final double ropeScale;

    public ClientboundChakraThreadPacket(Vec3 anchor, double ropeLength, double ropeScale) {
        this.active = true;
        this.anchorX = anchor.x;
        this.anchorY = anchor.y;
        this.anchorZ = anchor.z;
        this.ropeLength = ropeLength;
        this.ropeScale = ropeScale;
    }

    private ClientboundChakraThreadPacket() {
        this.active = false;
        this.anchorX = 0.0d;
        this.anchorY = 0.0d;
        this.anchorZ = 0.0d;
        this.ropeLength = 0.0d;
        this.ropeScale = 1.0d;
    }

    /** A packet that tells the client to let go of the rope without changing its momentum. */
    public static ClientboundChakraThreadPacket inactive() {
        return new ClientboundChakraThreadPacket();
    }

    public static void encode(ClientboundChakraThreadPacket msg, FriendlyByteBuf buffer) {
        buffer.writeBoolean(msg.active);
        if (!msg.active) {
            return;
        }
        buffer.writeDouble(msg.anchorX);
        buffer.writeDouble(msg.anchorY);
        buffer.writeDouble(msg.anchorZ);
        buffer.writeDouble(msg.ropeLength);
        buffer.writeDouble(msg.ropeScale);
    }

    public static ClientboundChakraThreadPacket decode(FriendlyByteBuf buffer) {
        if (!buffer.readBoolean()) {
            return new ClientboundChakraThreadPacket();
        }
        Vec3 anchor = new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        return new ClientboundChakraThreadPacket(anchor, buffer.readDouble(), buffer.readDouble());
    }

    public static class Handler {
        public static void handle(ClientboundChakraThreadPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            boolean active = msg.active;
            Vec3 anchor = active ? new Vec3(msg.anchorX, msg.anchorY, msg.anchorZ) : null;
            double ropeLength = msg.ropeLength;
            double ropeScale = msg.ropeScale;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                if (active) {
                    ClientChakraThreadPhysics.begin(anchor, ropeLength, ropeScale);
                } else {
                    ClientChakraThreadPhysics.end();
                }
            }));
            context.setPacketHandled(true);
        }
    }
}
