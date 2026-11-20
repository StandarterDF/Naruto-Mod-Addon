package com.sekwah.narutoaddon.world;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import java.util.Optional;

/**
 * A natural place of power: one enormous tree standing in a clearing, with old stones and a chest at
 * its roots.
 *
 * <p>It is a worldgen structure rather than a feature because the tree is larger than a chunk, and
 * because a structure can be looked up from a position later: {@code SenjutsuChargingAbility} asks
 * the structure index whether the caster is standing inside this one and gathers nature energy twice
 * as fast there. That lookup is the whole mechanical meaning of the place - everything else is
 * decoration out of vanilla blocks, so no custom block or renderer is involved.</p>
 */
public class SacredTreeStructure extends Structure {

    /** Horizontal reach of the tree, in blocks from the trunk. */
    public static final int RADIUS = 9;

    /** How far the tree reaches above the ground. */
    public static final int HEIGHT = 24;

    public static final Codec<SacredTreeStructure> CODEC = simpleCodec(SacredTreeStructure::new);

    /**
     * How far a sampled point of the footprint may sit from the ground under the trunk.
     *
     * <p>Five blocks over an eighteen-wide footprint is a strict demand in taiga and hilly country:
     * the tree was the last structure still sitting more than a kilometre out in a world of exactly
     * that terrain. The piece cuts and floors its own clearing, so a gentle slope is not a reason to
     * refuse the site - seven is what the shrines and the camp already use.</p>
     */
    private static final int MAX_DEVIATION = 7;

    /**
     * How far the tree is set into the ground relative to the sampled surface. The surface is measured
     * under the middle of the footprint and the piece lays its own clearing, so no extra sink is
     * needed - a raised or sunken base just reads as a badly placed structure.
     */
    private static final int SITE_SINK = 0;

    public SacredTreeStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        // The tree stands on the ground under its trunk, so the roots meet the grass instead of
        // floating over it. Cliffs and hillsides inside the footprint are refused (see StructureSite).
        Optional<Integer> surface = StructureSite.find(context, RADIUS, MAX_DEVIATION);
        if (surface.isEmpty()) {
            return Optional.empty();
        }
        BlockPos center = context.chunkPos().getMiddleBlockPosition(surface.get() - SITE_SINK);
        return Optional.of(new GenerationStub(center, builder -> addPieces(builder, center)));
    }

    private static void addPieces(StructurePiecesBuilder builder, BlockPos center) {
        builder.addPiece(new SacredTreePiece(center));
    }

    @Override
    public StructureType<?> type() {
        return NarutoWorldGen.SACRED_TREE_STRUCTURE.get();
    }
}
