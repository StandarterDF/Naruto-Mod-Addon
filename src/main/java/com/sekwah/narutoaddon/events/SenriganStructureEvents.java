package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.SyncSenriganStructuresPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Server-side Senrigan structure reveal. Unlike the old five-second scan this runs only when the
 * caster actually uses the pulse: the pulse is the moment the eye reaches out, so structures are a
 * ping that fades, not a permanent overlay. Only already loaded chunks are read - the scan must not
 * generate terrain just because someone tapped the pulse.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenriganStructureEvents {

    /** Radius of the scan in chunks. */
    private static final int CHUNK_RADIUS = 24;

    /** Cap on markers sent at once. */
    private static final int MAX_MARKERS = 64;

    private SenriganStructureEvents() {
    }

    /**
     * Feels out the structures around the caster and ships them to the client, which keeps them for
     * a short reveal window. Called from the pulse itself.
     */
    public static void reveal(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos origin = player.blockPosition();
        ChunkPos center = player.chunkPosition();
        Set<Long> seen = new HashSet<>();
        List<SyncSenriganStructuresPacket.StructureInfo> markers = new ArrayList<>();
        for (int dx = -CHUNK_RADIUS; dx <= CHUNK_RADIUS; dx++) {
            for (int dz = -CHUNK_RADIUS; dz <= CHUNK_RADIUS; dz++) {
                ChunkAccess chunk = level.getChunkSource().getChunkNow(center.x + dx, center.z + dz);
                if (chunk == null) {
                    continue;
                }
                for (Map.Entry<Structure, StructureStart> entry : chunk.getAllStarts().entrySet()) {
                    StructureStart start = entry.getValue();
                    if (start == null || !start.isValid()) {
                        continue;
                    }
                    BlockPos mid = start.getBoundingBox().getCenter();
                    if (!seen.add(mid.asLong())) {
                        continue;
                    }
                    ResourceLocation structureId = level.registryAccess()
                            .registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                            .getKey(entry.getKey());
                    if (structureId == null) {
                        continue;
                    }
                    markers.add(new SyncSenriganStructuresPacket.StructureInfo(structureId, mid));
                }
            }
        }
        markers.sort(Comparator.comparingDouble(m -> m.pos().distSqr(origin)));
        if (markers.size() > MAX_MARKERS) {
            markers = new ArrayList<>(markers.subList(0, MAX_MARKERS));
        }
        PacketHandler.NARUTO_CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new SyncSenriganStructuresPacket(markers));
    }
}
