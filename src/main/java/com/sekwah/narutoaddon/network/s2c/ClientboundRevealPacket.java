package com.sekwah.narutoaddon.network.s2c;

import com.sekwah.narutoaddon.client.ClientRevealData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Hands the caster of an eye technique the blocks the server found behind the stone.
 *
 * <p>The Byakugan sees what the client cannot: a hollow chamber, a lake under a mountain, a slab of
 * lava, a pressure plate on the other side of a wall. The scan runs on the server because the chunks
 * may not even be loaded on the client, and only the result crosses over. The client owns the fade,
 * exactly like the ore pulse it is modelled on.</p>
 *
 * <p>Besides the blocks themselves the packet carries a small table of representative items, so the
 * client can label a vein with the real ore name and icon instead of a guessed colour, and the few
 * best stacks from every container the pulse found. The contents are read, never generated: a chest
 * that still holds its loot table is not unpacked here, and is sent with an empty contents list.</p>
 */
public class ClientboundRevealPacket {

    /** Air pockets and cave mouths. */
    public static final byte KIND_VOID = 0;
    /** Water behind the stone. */
    public static final byte KIND_WATER = 1;
    /** Lava behind the stone. */
    public static final byte KIND_LAVA = 2;
    /** Plates, tripwires, levers, redstone parts, spawners and containers. */
    public static final byte KIND_MECHANISM = 3;
    public static final byte KIND_ORE_COAL = 4;
    public static final byte KIND_ORE_IRON = 5;
    public static final byte KIND_ORE_COPPER = 6;
    public static final byte KIND_ORE_GOLD = 7;
    public static final byte KIND_ORE_REDSTONE = 8;
    public static final byte KIND_ORE_LAPIS = 9;
    public static final byte KIND_ORE_DIAMOND = 10;
    public static final byte KIND_ORE_EMERALD = 11;
    public static final byte KIND_ORE_QUARTZ = 12;
    public static final byte KIND_ORE_DEBRIS = 13;
    public static final byte KIND_ORE_OTHER = 14;
    /** A chest, barrel, shulker box, furnace or any other block with a Container block entity. */
    public static final byte KIND_CONTAINER = 15;
    /** A placed paper-bomb trap, drawn in its own warning colour. */
    public static final byte KIND_PAPER_BOMB = 16;

    /** Caps on decode: a bad packet must never be able to grow the client's memory. */
    private static final int MAX_MARKERS = 4096;
    private static final int MAX_KIND_ICONS = 32;
    private static final int MAX_CONTAINERS = 64;
    private static final int MAX_ITEMS_PER_CONTAINER = 8;

    private final List<Marker> markers;
    private final int duration;
    private final List<KindIcon> kindIcons;
    private final List<ContainerInfo> containers;

    public ClientboundRevealPacket(List<Marker> markers, int duration) {
        this(markers, duration, List.of(), List.of());
    }

    public ClientboundRevealPacket(List<Marker> markers, int duration,
                                   List<KindIcon> kindIcons, List<ContainerInfo> containers) {
        this.markers = markers;
        this.duration = Math.max(1, duration);
        this.kindIcons = kindIcons;
        this.containers = containers;
    }

    public List<Marker> markers() {
        return this.markers;
    }

    public int duration() {
        return this.duration;
    }

    public List<KindIcon> kindIcons() {
        return this.kindIcons;
    }

    public List<ContainerInfo> containers() {
        return this.containers;
    }

    public static void encode(ClientboundRevealPacket msg, FriendlyByteBuf buffer) {
        buffer.writeVarInt(msg.markers.size());
        for (Marker marker : msg.markers) {
            buffer.writeBlockPos(marker.pos());
            buffer.writeByte(marker.kind());
        }
        buffer.writeVarInt(msg.kindIcons.size());
        for (KindIcon kindIcon : msg.kindIcons) {
            buffer.writeByte(kindIcon.kind());
            buffer.writeItem(kindIcon.icon());
        }
        buffer.writeVarInt(msg.containers.size());
        for (ContainerInfo container : msg.containers) {
            buffer.writeBlockPos(container.pos());
            buffer.writeItem(container.icon());
            buffer.writeVarInt(container.items().size());
            for (ItemStack item : container.items()) {
                buffer.writeItem(item);
            }
        }
        buffer.writeVarInt(msg.duration);
    }

    public static ClientboundRevealPacket decode(FriendlyByteBuf buffer) {
        int markerCount = Math.max(0, buffer.readVarInt());
        int storedMarkers = Math.min(markerCount, MAX_MARKERS);
        List<Marker> markers = new ArrayList<>(storedMarkers);
        for (int i = 0; i < markerCount; i++) {
            BlockPos pos = buffer.readBlockPos();
            byte kind = buffer.readByte();
            if (i < storedMarkers) {
                markers.add(new Marker(pos, kind));
            }
        }
        // Every announced entry is read even when it is dropped over the cap, otherwise the rest of
        // the buffer would be parsed at the wrong offset and the whole packet would desync.
        int kindIconCount = Math.max(0, buffer.readVarInt());
        int storedIcons = Math.min(kindIconCount, MAX_KIND_ICONS);
        List<KindIcon> kindIcons = new ArrayList<>(storedIcons);
        for (int i = 0; i < kindIconCount; i++) {
            byte kind = buffer.readByte();
            ItemStack icon = buffer.readItem();
            if (i < storedIcons) {
                kindIcons.add(new KindIcon(kind, icon));
            }
        }
        int containerCount = Math.max(0, buffer.readVarInt());
        int storedContainers = Math.min(containerCount, MAX_CONTAINERS);
        List<ContainerInfo> containers = new ArrayList<>(storedContainers);
        for (int i = 0; i < containerCount; i++) {
            BlockPos pos = buffer.readBlockPos();
            ItemStack icon = buffer.readItem();
            int itemCount = Math.max(0, buffer.readVarInt());
            int storedItems = Math.min(itemCount, MAX_ITEMS_PER_CONTAINER);
            List<ItemStack> items = new ArrayList<>(storedItems);
            for (int j = 0; j < itemCount; j++) {
                ItemStack item = buffer.readItem();
                if (j < storedItems) {
                    items.add(item);
                }
            }
            if (i < storedContainers) {
                containers.add(new ContainerInfo(pos, icon, items));
            }
        }
        return new ClientboundRevealPacket(markers, buffer.readVarInt(), kindIcons, containers);
    }

    public static class Handler {
        public static void handle(ClientboundRevealPacket msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientRevealData.apply(msg.markers, msg.duration,
                            msg.kindIcons, msg.containers)));
            context.setPacketHandled(true);
        }
    }

    /** One block the eye found, and which colour it should be drawn in. */
    public record Marker(BlockPos pos, byte kind) {
    }

    /** The representative item of a marker kind, so the client can show its real name and icon. */
    public record KindIcon(byte kind, ItemStack icon) {
    }

    /** One container found by the pulse and the few most valuable stacks inside it. */
    public record ContainerInfo(BlockPos pos, ItemStack icon, List<ItemStack> items) {
    }
}
