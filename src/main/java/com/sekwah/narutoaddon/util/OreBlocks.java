package com.sekwah.narutoaddon.util;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

/**
 * One definition of "this block is an ore" for every addon system that looks for ore.
 *
 * <p>Forge's {@code forge:ores} block tag only names the ten vanilla material subtags
 * ({@code forge:ores/iron}, {@code forge:ores/diamond} ...). A mod that tags its ore as
 * {@code forge:ores/tin} or {@code forge:ores/uranium} without also adding it to the parent
 * {@code forge:ores} tag is therefore invisible to {@code state.is(Tags.Blocks.ORES)} - which is
 * why some modded ores worked with the mining techniques and others did not. The same split exists
 * for the cross-loader {@code c:ores} / {@code c:ores/<material>} tags.</p>
 *
 * <p>This helper accepts the parent tag and every material subtag in both namespaces, so an ore
 * is recognised whichever of those conventions its author followed. Tags are reloaded with the
 * datapack, and reading them from the block holder means no stale cache has to be invalidated.</p>
 */
public final class OreBlocks {

    /** Fabric-style common ore parent tag, present in packs that follow the common tag convention. */
    public static final TagKey<Block> COMMON_ORES =
            TagKey.create(Registries.BLOCK, new ResourceLocation("c", "ores"));

    private OreBlocks() {
    }

    public static boolean isOre(BlockState state) {
        return state.is(Tags.Blocks.ORES)
                || state.is(COMMON_ORES)
                || state.getTags().anyMatch(tag -> isOreTag(tag.location()));
    }

    public static boolean isOre(Block block) {
        return block.builtInRegistryHolder().is(Tags.Blocks.ORES)
                || block.builtInRegistryHolder().is(COMMON_ORES)
                || block.builtInRegistryHolder().tags().anyMatch(tag -> isOreTag(tag.location()));
    }

    /**
     * Whether a tag key is an ore tag: the parent {@code ores} or any {@code ores/<material>}
     * subtag in the {@code forge} or {@code c} namespace.
     */
    public static boolean isOreTag(TagKey<Block> tag) {
        return isOreTag(tag.location());
    }

    public static boolean isOreTag(ResourceLocation id) {
        String namespace = id.getNamespace();
        if (!"forge".equals(namespace) && !"c".equals(namespace)) {
            return false;
        }
        String path = id.getPath();
        return path.equals("ores") || path.startsWith("ores/");
    }
}
