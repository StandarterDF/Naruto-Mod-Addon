package com.sekwah.narutoaddon.world;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * World generation registries. Chunk generator codecs are registered by hand because the dimension
 * that uses them is hand written too (datagen never runs for this project). The same is true of the
 * mod's structures: their block layouts are code, and only the placement lives in JSON.
 */
public final class NarutoWorldGen {

    private NarutoWorldGen() {
    }

    public static final DeferredRegister<Codec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, "narutoaddon");

    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, "narutoaddon");

    public static final DeferredRegister<StructurePieceType> STRUCTURE_PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, "narutoaddon");

    /** The pillar grid of the Kamui pocket dimension. */
    public static final RegistryObject<Codec<? extends ChunkGenerator>> KAMUI_PILLARS =
            CHUNK_GENERATORS.register("kamui_pillars", () -> KamuiChunkGenerator.CODEC);

    /** The hollow bedrock cube of the Dharma pocket dimension. */
    public static final RegistryObject<Codec<? extends ChunkGenerator>> DHARMA_CUBE =
            CHUNK_GENERATORS.register("dharma_cube", () -> DharmaCubeChunkGenerator.CODEC);

    /** The overworld-like stone landscape with ores of the Kamui travel dimension. */
    public static final RegistryObject<Codec<? extends ChunkGenerator>> KAMUI_TRAVEL =
            CHUNK_GENERATORS.register("kamui_travel", () -> KamuiTravelChunkGenerator.CODEC);

    /** A giant tree in a clearing where nature energy gathers faster. */
    public static final RegistryObject<StructureType<SacredTreeStructure>> SACRED_TREE_STRUCTURE =
            STRUCTURE_TYPES.register("sacred_tree", () -> () -> SacredTreeStructure.CODEC);

    /** The two ruined sites, chosen by the {@code variant} field of the structure JSON. */
    public static final RegistryObject<StructureType<NarutoDungeonStructure>> DUNGEON_STRUCTURE =
            STRUCTURE_TYPES.register("dungeon", () -> () -> NarutoDungeonStructure.CODEC);

    /** Small hand-built places of interest scattered over the overworld. */
    public static final RegistryObject<StructureType<InariShrineStructure>> INARI_SHRINE_STRUCTURE =
            STRUCTURE_TYPES.register("inari_shrine", () -> () -> InariShrineStructure.CODEC);

    public static final RegistryObject<StructureType<SwordsmithForgeStructure>> SWORDSMITH_FORGE_STRUCTURE =
            STRUCTURE_TYPES.register("swordsmith_forge", () -> () -> SwordsmithForgeStructure.CODEC);

    public static final RegistryObject<StructureType<AnbuCampStructure>> ANBU_CAMP_STRUCTURE =
            STRUCTURE_TYPES.register("anbu_camp", () -> () -> AnbuCampStructure.CODEC);

    public static final RegistryObject<StructureType<RamenStandStructure>> RAMEN_STAND_STRUCTURE =
            STRUCTURE_TYPES.register("ramen_stand", () -> () -> RamenStandStructure.CODEC);

    public static final RegistryObject<StructureType<NakaShrineStructure>> NAKA_SHRINE_STRUCTURE =
            STRUCTURE_TYPES.register("naka_shrine", () -> () -> NakaShrineStructure.CODEC);

    public static final RegistryObject<StructureType<SamuraiDojoStructure>> SAMURAI_DOJO_STRUCTURE =
            STRUCTURE_TYPES.register("samurai_dojo", () -> () -> SamuraiDojoStructure.CODEC);

    public static final RegistryObject<StructurePieceType> SACRED_TREE_PIECE =
            STRUCTURE_PIECES.register("sacred_tree",
                    () -> (context, tag) -> new SacredTreePiece(tag));

    public static final RegistryObject<StructurePieceType> DUNGEON_PIECE =
            STRUCTURE_PIECES.register("dungeon",
                    () -> (context, tag) -> new NarutoDungeonPiece(tag));

    public static final RegistryObject<StructurePieceType> INARI_SHRINE_PIECE =
            STRUCTURE_PIECES.register("inari_shrine",
                    () -> (context, tag) -> new InariShrinePiece(tag));

    public static final RegistryObject<StructurePieceType> SWORDSMITH_FORGE_PIECE =
            STRUCTURE_PIECES.register("swordsmith_forge",
                    () -> (context, tag) -> new SwordsmithForgePiece(tag));

    public static final RegistryObject<StructurePieceType> ANBU_CAMP_PIECE =
            STRUCTURE_PIECES.register("anbu_camp",
                    () -> (context, tag) -> new AnbuCampPiece(tag));

    public static final RegistryObject<StructurePieceType> RAMEN_STAND_PIECE =
            STRUCTURE_PIECES.register("ramen_stand",
                    () -> (context, tag) -> new RamenStandPiece(tag));

    public static final RegistryObject<StructurePieceType> NAKA_SHRINE_PIECE =
            STRUCTURE_PIECES.register("naka_shrine",
                    () -> (context, tag) -> new NakaShrinePiece(tag));

    public static final RegistryObject<StructurePieceType> SAMURAI_DOJO_PIECE =
            STRUCTURE_PIECES.register("samurai_dojo",
                    () -> (context, tag) -> new SamuraiDojoPiece(tag));

    /**
     * Structure keys used by gameplay code, e.g. the faster nature energy of the sacred tree.
     * The addon owns these structures, so the ids live in the addon namespace — the JSON files
     * are under {@code data/narutoaddon/worldgen/structure/}.
     */
    public static final ResourceKey<Structure> SACRED_TREE_KEY =
            ResourceKey.create(Registries.STRUCTURE, new ResourceLocation("narutoaddon", "sacred_tree"));

    /** Tag holding every site a treasure map may point to, including the mod's own ruins. */
    public static final TagKey<Structure> TREASURE_MAP_TARGETS =
            TagKey.create(Registries.STRUCTURE, new ResourceLocation("narutoaddon", "treasure_maps"));

    public static void register(IEventBus eventBus) {
        CHUNK_GENERATORS.register(eventBus);
        STRUCTURE_TYPES.register(eventBus);
        STRUCTURE_PIECES.register(eventBus);
    }
}
