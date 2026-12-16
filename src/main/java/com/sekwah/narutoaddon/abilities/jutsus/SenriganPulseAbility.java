package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.events.SenriganStructureEvents;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundRevealPacket;
import com.sekwah.narutomod.block.weapons.PaperBombBlock;
import net.minecraftforge.network.PacketDistributor;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecartContainer;
import net.minecraft.world.entity.vehicle.MinecartHopper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DropperBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Senrigan Pulse: one sweep of the far eye that lights up containers, spawners and mechanisms
 * through the stone for ten seconds.
 */
public class SenriganPulseAbility extends Ability implements Ability.Cooldown {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "senrigan_pulse");

    /** Chakra paid for the pulse. */
    private static final float PULSE_COST = 80.0f;

    /** Cooldown in ticks: fifteen seconds. */
    private static final int COOLDOWN = 20 * 15;

    /** Base pulse radius in blocks. */
    private static final int PULSE_RADIUS = 32;

    /** Base reveal duration in ticks. */
    private static final int REVEAL_TICKS = 200;

    private static final int CHAKRA_REGEN_DELAY = 20;

    private static final TagKey<Block> FORGE_ORES = BlockTags.create(new ResourceLocation("forge", "ores"));

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        if (!NarutoConfig.senriganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SenriganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                            .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, PULSE_COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                            .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        // The pulse is a real spend on the eye: mid share to Senrigan (80).
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "senrigan"), 2.0f);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        ServerLevel level = serverPlayer.serverLevel();
        BlockPos center = serverPlayer.blockPosition();

        float radius = Mastery.scaledBonus(ninjaData, this, PULSE_RADIUS);
        int scanExtent = (int) Math.ceil(radius);
        int revealTicks = Mastery.scaledTicks(ninjaData, this, REVEAL_TICKS);
        List<ClientboundRevealPacket.Marker> mechanisms = new ArrayList<>();
        List<ClientboundRevealPacket.Marker> ores = new ArrayList<>();
        List<ClientboundRevealPacket.ContainerInfo> containers = new ArrayList<>();
        Set<Long> seenContainerPos = new HashSet<>();
        Map<Byte, ItemStack> icons = new LinkedHashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-scanExtent, -scanExtent, -scanExtent),
                center.offset(scanExtent, scanExtent, scanExtent))) {
            if (center.distSqr(pos) > radius * radius) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof Container container) {
                BlockPos immutable = pos.immutable();
                seenContainerPos.add(immutable.asLong());
                mechanisms.add(new ClientboundRevealPacket.Marker(immutable, ClientboundRevealPacket.KIND_CONTAINER));
                ItemStack icon = level.getBlockState(pos).getBlock().asItem().getDefaultInstance();
                List<ItemStack> stacks = containerContents(container);
                stacks.sort((a, b) -> {
                    int byValue = Integer.compare(valueOf(b), valueOf(a));
                    if (byValue != 0) {
                        return byValue;
                    }
                    return Integer.compare(b.getCount(), a.getCount());
                });
                if (stacks.size() > 4) {
                    stacks = new ArrayList<>(stacks.subList(0, 4));
                }
                containers.add(new ClientboundRevealPacket.ContainerInfo(immutable, icon, stacks));
                continue;
            }
            if (be instanceof SpawnerBlockEntity) {
                mechanisms.add(new ClientboundRevealPacket.Marker(pos.immutable(), ClientboundRevealPacket.KIND_MECHANISM));
                icons.putIfAbsent(ClientboundRevealPacket.KIND_MECHANISM,
                        level.getBlockState(pos).getBlock().asItem().getDefaultInstance());
                continue;
            }
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            if (block instanceof PaperBombBlock) {
                // Placed paper bombs are deliberately translucent and visually near-invisible for
                // other players; the pulse marks them as traps in their own warning colour.
                mechanisms.add(new ClientboundRevealPacket.Marker(pos.immutable(), ClientboundRevealPacket.KIND_PAPER_BOMB));
                icons.putIfAbsent(ClientboundRevealPacket.KIND_PAPER_BOMB, block.asItem().getDefaultInstance());
                continue;
            }
            if (block instanceof LeverBlock || block instanceof ButtonBlock
                    || block instanceof PressurePlateBlock || block instanceof TripWireHookBlock
                    || block instanceof PistonBaseBlock || block instanceof PistonHeadBlock
                    || block instanceof DispenserBlock || block instanceof DropperBlock
                    || block instanceof ObserverBlock || block instanceof HopperBlock
                    || block instanceof RedstoneLampBlock || block instanceof ComparatorBlock
                    || block instanceof RepeaterBlock || block instanceof DaylightDetectorBlock
                    || block instanceof TargetBlock) {
                mechanisms.add(new ClientboundRevealPacket.Marker(pos.immutable(), ClientboundRevealPacket.KIND_MECHANISM));
                icons.putIfAbsent(ClientboundRevealPacket.KIND_MECHANISM, block.asItem().getDefaultInstance());
                continue;
            }
            if (state.is(FORGE_ORES) || block == Blocks.ANCIENT_DEBRIS) {
                byte kind = (byte) oreKind(block);
                ores.add(new ClientboundRevealPacket.Marker(pos.immutable(), kind));
                icons.putIfAbsent(kind, block.asItem().getDefaultInstance());
            }
        }

        // Container minecarts are entities, so the block scan above cannot see them.
        AABB search = new AABB(center).inflate(radius);
        for (AbstractMinecartContainer minecart : level.getEntitiesOfClass(AbstractMinecartContainer.class, search)) {
            if (center.distSqr(minecart.blockPosition()) > radius * radius) {
                continue;
            }
            if (minecart.isRemoved()) {
                continue;
            }
            BlockPos pos = minecart.blockPosition().immutable();
            if (!seenContainerPos.add(pos.asLong())) {
                continue;
            }
            mechanisms.add(new ClientboundRevealPacket.Marker(pos, ClientboundRevealPacket.KIND_CONTAINER));
            ItemStack icon = minecart instanceof MinecartHopper
                    ? Items.HOPPER_MINECART.getDefaultInstance()
                    : Items.CHEST_MINECART.getDefaultInstance();
            List<ItemStack> stacks = containerContents(minecart);
            stacks.sort((a, b) -> {
                int byValue = Integer.compare(valueOf(b), valueOf(a));
                if (byValue != 0) {
                    return byValue;
                }
                return Integer.compare(b.getCount(), a.getCount());
            });
            if (stacks.size() > 4) {
                stacks = new ArrayList<>(stacks.subList(0, 4));
            }
            containers.add(new ClientboundRevealPacket.ContainerInfo(pos, icon, stacks));
        }

        List<ClientboundRevealPacket.Marker> markers = new ArrayList<>(mechanisms.size() + ores.size());
        markers.addAll(mechanisms);
        markers.addAll(ores);
        // Nearest first, so the cap keeps what the caster can actually use instead of whatever
        // the Y-slice iteration happened to visit last.
        markers.sort(Comparator.comparingDouble(marker -> center.distSqr(marker.pos())));
        if (markers.size() > 1024) {
            markers = new ArrayList<>(markers.subList(0, 1024));
        }
        Set<Long> kept = new HashSet<>(markers.size() * 2);
        for (ClientboundRevealPacket.Marker marker : markers) {
            kept.add(marker.pos().asLong());
        }
        containers.removeIf(info -> !kept.contains(info.pos().asLong()));
        containers.sort(Comparator.comparingDouble(entry -> center.distSqr(entry.pos())));
        if (containers.size() > 24) {
            containers = new ArrayList<>(containers.subList(0, 24));
        }
        List<ClientboundRevealPacket.KindIcon> kindIcons = new ArrayList<>(icons.size());
        for (Map.Entry<Byte, ItemStack> entry : icons.entrySet()) {
            kindIcons.add(new ClientboundRevealPacket.KindIcon(entry.getKey(), entry.getValue()));
        }

        // Always answer, even with nothing found: the empty reply is what tells the client to drop
        // the previous pulse's markers instead of letting them fade on their own.
        PacketHandler.INSTANCE.send(PacketDistributor.PLAYER.with(() -> serverPlayer),
                new ClientboundRevealPacket(markers, revealTicks, kindIcons, containers));

        level.playSound(null, center, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.6f);

        for (int i = 0; i < 24; i++) {
            double angle = i * Math.PI / 12.0;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            level.sendParticles(ParticleTypes.END_ROD,
                    serverPlayer.getX() + cos * 2.0d,
                    serverPlayer.getY() + 1.0d,
                    serverPlayer.getZ() + sin * 2.0d,
                    1, 0.0d, 0.05d, 0.0d, 0.0d);
        }

        serverPlayer.displayClientMessage(Component.translatable("jutsu.senrigan.pulse"), true);

        // Nearby structures are shown as world markers only. There used to be a chat line listing
        // the five closest ones, but it duplicated the overlay and spammed the chat on every pulse.
        // The pulse is a ping,
        // not a permanent overlay.
        SenriganStructureEvents.reveal(serverPlayer);
    }

    /**
     * Reads what a container currently holds. A container that still carries a loot table has not
     * been opened yet, and the only way to read it is to unpack it: {@code LootTable#fill} runs the
     * pack's global loot modifiers, which may act on the world, and the result depends on the
     * opener's luck and entity, which the pulse does not have. Any preview built here would either
     * mutate pack state or disagree with the real opening, so the sealed container is shown empty
     * and the caster reads nothing into it.
     */
    private static List<ItemStack> containerContents(Container container) {
        if (container instanceof RandomizableContainerBlockEntity randomizable) {
            CompoundTag tag = randomizable.saveWithoutMetadata();
            if (tag.contains(RandomizableContainerBlockEntity.LOOT_TABLE_TAG, Tag.TAG_STRING)) {
                return new ArrayList<>();
            }
        }
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                stacks.add(displayCopy(stack));
            }
        }
        return stacks;
    }

    /** A copy safe to send for display: nested shulker contents can multiply the packet size. */
    private static ItemStack displayCopy(ItemStack stack) {
        ItemStack copy = stack.copy();
        CompoundTag tag = copy.getTag();
        if (tag != null) {
            tag.remove("BlockEntityTag");
        }
        return copy;
    }

    /**
     * Rough worth of a stack so the pulse can show the best contents first.
     * Netherite and debris outrank everything, then precious gear, then books,
     * then loose gems and metals down to coal; rarity breaks near ties.
     */
    private static int valueOf(ItemStack stack) {
        int base;
        if (stack.is(Items.NETHERITE_INGOT) || stack.is(Items.NETHERITE_SCRAP)
                || stack.is(Items.NETHERITE_BLOCK) || stack.is(Items.ANCIENT_DEBRIS)) {
            base = 100;
        } else if (isPreciousGear(stack)) {
            base = 90;
        } else if (stack.is(Items.ENCHANTED_BOOK)) {
            base = 80;
        } else if (stack.is(Items.DIAMOND) || stack.is(Items.DIAMOND_ORE)
                || stack.is(Items.DEEPSLATE_DIAMOND_ORE) || stack.is(Items.DIAMOND_BLOCK)) {
            base = 60;
        } else if (stack.is(Items.EMERALD) || stack.is(Items.EMERALD_ORE)
                || stack.is(Items.DEEPSLATE_EMERALD_ORE) || stack.is(Items.EMERALD_BLOCK)) {
            base = 50;
        } else if (stack.is(Items.GOLD_INGOT) || stack.is(Items.GOLD_ORE)
                || stack.is(Items.DEEPSLATE_GOLD_ORE) || stack.is(Items.NETHER_GOLD_ORE)
                || stack.is(Items.GOLD_BLOCK) || stack.is(Items.RAW_GOLD)) {
            base = 30;
        } else if (stack.is(Items.IRON_INGOT) || stack.is(Items.IRON_ORE)
                || stack.is(Items.DEEPSLATE_IRON_ORE) || stack.is(Items.IRON_BLOCK)
                || stack.is(Items.RAW_IRON)) {
            base = 20;
        } else if (stack.is(Items.LAPIS_LAZULI) || stack.is(Items.LAPIS_ORE)
                || stack.is(Items.DEEPSLATE_LAPIS_ORE) || stack.is(Items.LAPIS_BLOCK)) {
            base = 15;
        } else if (stack.is(Items.REDSTONE) || stack.is(Items.REDSTONE_ORE)
                || stack.is(Items.DEEPSLATE_REDSTONE_ORE) || stack.is(Items.REDSTONE_BLOCK)) {
            base = 10;
        } else if (stack.is(Items.COAL) || stack.is(Items.COAL_ORE)
                || stack.is(Items.DEEPSLATE_COAL_ORE) || stack.is(Items.COAL_BLOCK)) {
            base = 8;
        } else {
            base = 1;
        }
        return base * stack.getCount() + stack.getRarity().ordinal() * 10;
    }

    /** Diamond and netherite tools and armour; emerald has no vanilla gear. */
    private static boolean isPreciousGear(ItemStack stack) {
        return stack.is(Items.DIAMOND_SWORD) || stack.is(Items.DIAMOND_PICKAXE)
                || stack.is(Items.DIAMOND_AXE) || stack.is(Items.DIAMOND_SHOVEL)
                || stack.is(Items.DIAMOND_HOE) || stack.is(Items.DIAMOND_HELMET)
                || stack.is(Items.DIAMOND_CHESTPLATE) || stack.is(Items.DIAMOND_LEGGINGS)
                || stack.is(Items.DIAMOND_BOOTS) || stack.is(Items.NETHERITE_SWORD)
                || stack.is(Items.NETHERITE_PICKAXE) || stack.is(Items.NETHERITE_AXE)
                || stack.is(Items.NETHERITE_SHOVEL) || stack.is(Items.NETHERITE_HOE)
                || stack.is(Items.NETHERITE_HELMET) || stack.is(Items.NETHERITE_CHESTPLATE)
                || stack.is(Items.NETHERITE_LEGGINGS) || stack.is(Items.NETHERITE_BOOTS);
    }

    /** Maps an ore block to its reveal kind so the colour tells the caster what it is. */
    private static int oreKind(Block block) {
        if (block == Blocks.COAL_ORE || block == Blocks.DEEPSLATE_COAL_ORE) {
            return ClientboundRevealPacket.KIND_ORE_COAL;
        }
        if (block == Blocks.IRON_ORE || block == Blocks.DEEPSLATE_IRON_ORE) {
            return ClientboundRevealPacket.KIND_ORE_IRON;
        }
        if (block == Blocks.COPPER_ORE || block == Blocks.DEEPSLATE_COPPER_ORE) {
            return ClientboundRevealPacket.KIND_ORE_COPPER;
        }
        if (block == Blocks.GOLD_ORE || block == Blocks.DEEPSLATE_GOLD_ORE || block == Blocks.NETHER_GOLD_ORE) {
            return ClientboundRevealPacket.KIND_ORE_GOLD;
        }
        if (block == Blocks.REDSTONE_ORE || block == Blocks.DEEPSLATE_REDSTONE_ORE) {
            return ClientboundRevealPacket.KIND_ORE_REDSTONE;
        }
        if (block == Blocks.LAPIS_ORE || block == Blocks.DEEPSLATE_LAPIS_ORE) {
            return ClientboundRevealPacket.KIND_ORE_LAPIS;
        }
        if (block == Blocks.DIAMOND_ORE || block == Blocks.DEEPSLATE_DIAMOND_ORE) {
            return ClientboundRevealPacket.KIND_ORE_DIAMOND;
        }
        if (block == Blocks.EMERALD_ORE || block == Blocks.DEEPSLATE_EMERALD_ORE) {
            return ClientboundRevealPacket.KIND_ORE_EMERALD;
        }
        if (block == Blocks.NETHER_QUARTZ_ORE) {
            return ClientboundRevealPacket.KIND_ORE_QUARTZ;
        }
        if (block == Blocks.ANCIENT_DEBRIS) {
            return ClientboundRevealPacket.KIND_ORE_DEBRIS;
        }
        return ClientboundRevealPacket.KIND_ORE_OTHER;
    }
}
