package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.block.SkyBlockEntity;
import com.sekwah.narutoaddon.abilities.jutsus.DimensionStepAbility;
import com.sekwah.narutoaddon.world.DharmaCells;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Drops the per-block sky entities older Dharma rooms were saved with.
 *
 * <p>The room used to hold one {@link SkyBlockEntity} per shell block - about fourteen thousand -
 * because every face was drawn from its own block. The shell is now painted as one box from a single
 * anchor (see {@code SkyBlockRenderer}), so the rest are dead weight: still saved, still loaded, and
 * still walked over by the renderer every frame. This removes them when their chunk loads, on both
 * sides, and marks the chunk unsaved on the server so a visited old room is rewritten without them.
 * </p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DharmaSkyCleanup {

    private DharmaSkyCleanup() {
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof Level level)
                || !level.dimension().equals(DimensionStepAbility.DHARMA_DIMENSION)) {
            return;
        }
        if (!(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        List<BlockPos> stale = null;
        for (BlockEntity blockEntity : new ArrayList<>(chunk.getBlockEntities().values())) {
            if (!(blockEntity instanceof SkyBlockEntity) || DharmaCells.isSkyAnchor(blockEntity.getBlockPos())) {
                continue;
            }
            if (stale == null) {
                stale = new ArrayList<>();
            }
            stale.add(blockEntity.getBlockPos());
        }
        if (stale == null) {
            return;
        }
        for (BlockPos pos : stale) {
            chunk.removeBlockEntity(pos);
        }
        if (level instanceof ServerLevel) {
            chunk.setUnsaved(true);
        }
    }
}
