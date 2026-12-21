package com.sekwah.narutoaddon.client.senrigan;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.tags.ITagManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The ores the far eye can see, discovered from the {@code forge:ores} tags instead of a list.
 *
 * <p>A fixed switch per vanilla ore breaks the moment a pack adds zinc, osmium or uranium: those
 * blocks either never get a switch or hide behind one vague "other ores" entry. This registry reads
 * what the pack actually registered. Every {@code forge:ores/<material>} subtag becomes one entry
 * (stone, deepslate, nether and end variants of the same metal share it); a block that only carries
 * the general {@code forge:ores} tag becomes an entry of its own keyed by its block id. Each entry
 * keeps the icon, the localised block name and the mod that registered the representative block.</p>
 *
 * <p>The registry is rebuilt only when the tags reload; the renderer asks {@link #idForBlock} and
 * goes through the settings' cached enabled set, so no tag is ever walked inside a frame.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenriganOreRegistry {

    /** One switch in the ore tab: a tag group or a single block. */
    public record OreEntry(String id, ItemStack icon, String name, String modName) {
    }

    private static List<OreEntry> entries;
    private static Map<Block, String> blockIds;
    private static int revision;
    private static boolean dirty = true;

    private SenriganOreRegistry() {
    }

    /** Tags changed (datapack reload, pack switch): the next read rebuilds the table. */
    public static void markDirty() {
        dirty = true;
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        markDirty();
    }

    /** Bumped whenever the table is rebuilt, so caches keyed on it can drop. */
    public static int revision() {
        buildIfNeeded();
        return revision;
    }

    public static List<OreEntry> entries() {
        buildIfNeeded();
        return entries;
    }

    /** @return the settings id for a block, or null when the block is not an ore of this pack. */
    public static String idForBlock(Block block) {
        buildIfNeeded();
        return blockIds.get(block);
    }

    /** @return whether the caster's switches currently allow this ore block. Unknown blocks stay on. */
    public static boolean isEnabled(Block block) {
        String id = idForBlock(block);
        return id == null || SenriganVisionSettings.get().isOreEnabled(id);
    }

    private static void buildIfNeeded() {
        if (!dirty && entries != null) {
            return;
        }
        dirty = false;
        revision++;
        Map<Block, String> assigned = new HashMap<>();
        List<OreEntry> built = new ArrayList<>();
        ITagManager<Block> tags = ForgeRegistries.BLOCKS.tags();

        List<TagKey<Block>> subtags = tags.getTagNames()
                .filter(tag -> com.sekwah.narutoaddon.util.OreBlocks.isOreTag(tag))
                .filter(tag -> tag.location().getPath().startsWith("ores/"))
                .sorted(Comparator.comparing(tag -> tag.location().toString()))
                .toList();

        for (TagKey<Block> tag : subtags) {
            List<Block> fresh = tags.getTag(tag).stream()
                    .filter(block -> block.asItem() != Items.AIR)
                    .filter(block -> !assigned.containsKey(block))
                    .sorted(Comparator.comparing(SenriganOreRegistry::blockId))
                    .toList();
            if (fresh.isEmpty()) {
                continue;
            }
            String id = "tag:" + tag.location();
            Block representative = representative(fresh);
            built.add(entry(id, representative));
            for (Block block : fresh) {
                assigned.put(block, id);
            }
        }

        // Ores that only carry the general forge:ores or c:ores tag: one switch per block id.
        List<Block> general = new ArrayList<>();
        for (Block block : tags.getTag(Tags.Blocks.ORES)) {
            general.add(block);
        }
        for (Block block : tags.getTag(com.sekwah.narutoaddon.util.OreBlocks.COMMON_ORES)) {
            general.add(block);
        }
        for (Block block : general) {
            if (assigned.containsKey(block) || block.asItem() == Items.AIR) {
                continue;
            }
            ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
            if (key == null) {
                continue;
            }
            String id = "block:" + key;
            built.add(entry(id, block));
            assigned.put(block, id);
        }

        built.sort(Comparator.comparing(OreEntry::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(OreEntry::id));
        entries = List.copyOf(built);
        blockIds = Map.copyOf(assigned);
    }

    private static OreEntry entry(String id, Block representative) {
        return new OreEntry(id, new ItemStack(representative.asItem()),
                representative.getName().getString(), modName(representative));
    }

    /** Prefers the plain {@code *_ore} block over the deepslate/nether/end variant for the icon. */
    private static Block representative(List<Block> blocks) {
        for (Block block : blocks) {
            ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
            String path = key == null ? "" : key.getPath();
            if (path.endsWith("_ore") && !path.startsWith("deepslate_")
                    && !path.startsWith("nether_") && !path.startsWith("end_")) {
                return block;
            }
        }
        return blocks.get(0);
    }

    private static String blockId(Block block) {
        ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
        return key == null ? "" : key.toString();
    }

    /** The mod's own display name, so the UI can say "Create" rather than "create". */
    private static String modName(Block block) {
        ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
        String namespace = key == null ? "minecraft" : key.getNamespace();
        return ModList.get().getModContainerById(namespace)
                .map(container -> container.getModInfo().getDisplayName())
                .orElse(namespace);
    }

    /** Currently unused; kept for callers that build a tag key by hand. */
    public static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, new ResourceLocation("forge", path));
    }
}
