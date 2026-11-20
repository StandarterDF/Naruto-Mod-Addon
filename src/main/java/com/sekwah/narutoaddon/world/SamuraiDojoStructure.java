package com.sekwah.narutoaddon.world;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import java.util.Optional;

public class SamuraiDojoStructure extends Structure {

    /** Half the footprint, used for the site survey and for the piece's bounding box. */
    public static final int RADIUS = 16;

    /**
     * How far a sampled point of the footprint may sit from the ground under the centre.
     *
     * <p>A 32x32 footprint at plus or minus five blocks was the strictest site check in the mod, and
     * in a world of rolling hills it threw away almost every candidate: the dojo was the one structure
     * still sitting nearly two kilometres out while the shrines were within a few hundred. The piece
     * cuts and floors its own footprint anyway, so a gentle slope is not a reason to refuse the site -
     * seven blocks is what the ANBU camp and the Inari shrine already use.</p>
     */
    private static final int MAX_DEVIATION = 7;

    public static final Codec<SamuraiDojoStructure> CODEC = simpleCodec(SamuraiDojoStructure::new);

    public SamuraiDojoStructure(StructureSettings settings) {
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
        builder.addPiece(new SamuraiDojoPiece(center));
    }

    @Override
    public StructureType<?> type() {
        return NarutoWorldGen.SAMURAI_DOJO_STRUCTURE.get();
    }
}
