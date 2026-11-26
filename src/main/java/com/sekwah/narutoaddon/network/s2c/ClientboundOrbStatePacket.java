package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.client.ClientOrbStates;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * The orb halos one player is wearing, for everybody who can see that player.
 *
 * <p>The addon capability snapshot is owner-only, so the orb renderers cannot read another
 * player's toggles, unlocks or orb counts. The server therefore sends the small visual state
 * explicitly. A zero count means that halo is not currently drawn.</p>
 */
public class ClientboundOrbStatePacket {

    private final int entityId;
    private final int sixPathsOrbs;
    private final int tenseiganOrbs;

    public ClientboundOrbStatePacket(int entityId, int sixPathsOrbs, int tenseiganOrbs) {
        this.entityId = entityId;
        this.sixPathsOrbs = Mth.clamp(sixPathsOrbs, 0, SixPathsModeAbility.MAX_ORBS);
        this.tenseiganOrbs = Mth.clamp(tenseiganOrbs, 0, TenseiganAbility.MAX_ORBS);
    }

    public boolean matches(ClientboundOrbStatePacket other) {
        return other != null
                && this.entityId == other.entityId
                && this.sixPathsOrbs == other.sixPathsOrbs
                && this.tenseiganOrbs == other.tenseiganOrbs;
    }

    public static void encode(ClientboundOrbStatePacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.entityId);
        buffer.writeVarInt(msg.sixPathsOrbs);
        buffer.writeVarInt(msg.tenseiganOrbs);
    }

    public static ClientboundOrbStatePacket decode(FriendlyByteBuf buffer) {
        return new ClientboundOrbStatePacket(
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt());
    }

    public static class Handler {
        public static void handle(ClientboundOrbStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            int entityId = msg.entityId;
            int sixPathsOrbs = msg.sixPathsOrbs;
            int tenseiganOrbs = msg.tenseiganOrbs;
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientOrbStates.set(entityId, sixPathsOrbs, tenseiganOrbs)));
            context.setPacketHandled(true);
        }
    }
}
