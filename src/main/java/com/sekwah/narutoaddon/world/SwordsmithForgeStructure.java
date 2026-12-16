package com.sekwah.narutoaddon.world;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import java.util.Optional;

public class SwordsmithForgeStructure extends Structure {

    /** Radius used for the site survey and the piece's bounding box; the built footprint is 13x9. */
    public static final int RADIUS = 10;

    /** How far a sampled point of the footprint may sit from the ground under the centre. */
    private static final int MAX_DEVIATION = 6;

    public static final Codec<SwordsmithForgeStructure> CODEC = simpleCodec(SwordsmithForgeStructure::new);

    public SwordsmithForgeStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        Optional<Integer> surface = StructureSite.find(context, RADIUS, MAX_DEVIATION);
        if (surface.isEmpty()) {
            return Optional.empty();
        }
        BlockPos center = context.chunkPos().getMiddleBlockPosition(surface.get());
        return Optional.of(new GenerationStub(center, builder -> addPieces(builder, center)));
    }

    private static void addPieces(StructurePiecesBuilder builder, BlockPos center) {
        builder.addPiece(new SwordsmithForgePiece(center));
    }

    @Override
    public StructureType<?> type() {
        return NarutoWorldGen.SWORDSMITH_FORGE_STRUCTURE.get();
    }
}
