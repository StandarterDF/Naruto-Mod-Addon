package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientSenriganStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class SyncSenriganStructuresPacket {

    private final List<StructureInfo> structures;

    public SyncSenriganStructuresPacket(List<StructureInfo> structures) {
        this.structures = structures;
    }

    public static SyncSenriganStructuresPacket empty() {
        return new SyncSenriganStructuresPacket(List.of());
    }

    public static void encode(SyncSenriganStructuresPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.structures.size());
        for (StructureInfo info : msg.structures) {
            buffer.writeResourceLocation(info.structureId());
            buffer.writeBlockPos(info.pos());
        }
    }

    public static SyncSenriganStructuresPacket decode(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        List<StructureInfo> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new StructureInfo(buffer.readResourceLocation(), buffer.readBlockPos()));
        }
        return new SyncSenriganStructuresPacket(list);
    }

    public static class Handler {
        public static void handle(SyncSenriganStructuresPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientSenriganStructures.apply(msg.structures)));
            context.setPacketHandled(true);
        }
    }

    public record StructureInfo(ResourceLocation structureId, BlockPos pos) {
    }
}