package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientSupplyChestSync;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Hands the caster the item templates of the supply chest that need a localized search text.
 *
 * <p>Item names and tooltips are translated on the client, not on the server. On a dedicated server
 * the server's own language is English (or untranslated keys), so matching a Russian query against
 * {@code getHoverName().getString()} there never finds anything. This packet sends each newly seen
 * template with a small entry id; the client replies with the localized name and tooltip for that
 * id in {@code ServerSupplyChestTextsPacket}, and the server uses them for search and name sorting.
 * Entry ids stay stable while the same template moves around the chest, so sorting and compaction
 * do not cause another round trip.</p>
 */
public class ClientboundSupplyChestContentsPacket {

    private final int containerId;
    private final int[] entryIds;
    private final ItemStack[] templates;

    public ClientboundSupplyChestContentsPacket(int containerId, int[] entryIds, ItemStack[] templates) {
        this.containerId = containerId;
        this.entryIds = entryIds;
        this.templates = templates;
    }

    public static void encode(ClientboundSupplyChestContentsPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.containerId);
        int count = Math.min(msg.entryIds.length, msg.templates.length);
        buffer.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            buffer.writeVarInt(msg.entryIds[i]);
            buffer.writeItem(msg.templates[i] == null ? ItemStack.EMPTY : msg.templates[i]);
        }
    }

    public static ClientboundSupplyChestContentsPacket decode(FriendlyByteBuf buffer) {
        int containerId = buffer.readVarInt();
        int count = buffer.readVarInt();
        if (count < 0 || count > 65536) {
            count = 0;
        }
        int[] entryIds = new int[count];
        ItemStack[] templates = new ItemStack[count];
        for (int i = 0; i < count; i++) {
            entryIds[i] = buffer.readVarInt();
            templates[i] = buffer.readItem();
        }
        return new ClientboundSupplyChestContentsPacket(containerId, entryIds, templates);
    }

    public static class Handler {
        public static void handle(ClientboundSupplyChestContentsPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientSupplyChestSync.applyContents(msg.containerId, msg.entryIds, msg.templates)));
            context.setPacketHandled(true);
        }
    }
}
