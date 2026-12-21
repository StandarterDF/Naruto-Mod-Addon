package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientSupplyChestSync;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Hands the supply chest's visible window amounts and result-row count to the caster who has it open.
 *
 * <p>Vanilla writes a stack's size into a single byte and only ships item tags for damageable items,
 * so a slot holding anything past one hundred and twenty-seven of an item - or any custom tag at all -
 * cannot ride along with the normal container update. The chest therefore keeps a count-one
 * <em>template</em> of each item (which vanilla syncs quite happily) and sends the real amounts over
 * here. The amounts are aligned one-to-one with the visible window slots, so search, sorting and
 * scrolling never shift which badge belongs to which slot. {@code resultRows} lets the window size
 * its scrollbar and clamp its scroll offset against the current search result instead of the whole
 * chest grid.</p>
 */
public class ClientboundSupplyChestPacket {

    private final int containerId;
    private final int[] amounts;
    private final int resultRows;

    public ClientboundSupplyChestPacket(int containerId, int[] amounts, int resultRows) {
        this.containerId = containerId;
        this.amounts = amounts;
        this.resultRows = resultRows;
    }

    public static void encode(ClientboundSupplyChestPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.containerId);
        buffer.writeVarInt(msg.amounts.length);
        for (int amount : msg.amounts) {
            buffer.writeVarInt(amount);
        }
        buffer.writeVarInt(msg.resultRows);
    }

    public static ClientboundSupplyChestPacket decode(FriendlyByteBuf buffer) {
        int containerId = buffer.readVarInt();
        int length = buffer.readVarInt();
        int[] amounts = new int[length];
        for (int i = 0; i < length; i++) {
            amounts[i] = buffer.readVarInt();
        }
        int resultRows = buffer.readVarInt();
        return new ClientboundSupplyChestPacket(containerId, amounts, resultRows);
    }

    public static class Handler {
        public static void handle(ClientboundSupplyChestPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientSupplyChestSync.apply(msg.containerId, msg.amounts, msg.resultRows)));
            context.setPacketHandled(true);
        }
    }
}
