package com.sekwah.narutoaddon.world;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import java.util.Optional;

public class AnbuCampStructure extends Structure {

    /** Radius used for the site survey and the piece's bounding box; the built clearing is a circle of radius ~9. */
    public static final int RADIUS = 12;

    /** How far a sampled point of the footprint may sit from the ground under the centre. */
    private static final int MAX_DEVIATION = 7;

    public static final Codec<AnbuCampStructure> CODEC = simpleCodec(AnbuCampStructure::new);

    public AnbuCampStructure(StructureSettings settings) {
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
        builder.addPiece(new AnbuCampPiece(center));
    }

    @Override
    public StructureType<?> type() {
        return NarutoWorldGen.ANBU_CAMP_STRUCTURE.get();
    }
}
