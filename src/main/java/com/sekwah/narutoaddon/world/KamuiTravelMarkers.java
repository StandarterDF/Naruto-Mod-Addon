package com.sekwah.narutoaddon.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player map markers inside the Kamui travel dimension, stored separately for each origin
 * dimension pair ("overworld -> travel", "nether -> travel", ...).
 *
 * <p>A marker belongs to the player who placed it and to the dimension they entered the travel
 * dimension from: the same travel field means a different place in each source world, so markers
 * never bleed across pairs. Deleted and hidden state lives here and survives a relog.</p>
 */
public class KamuiTravelMarkers extends SavedData {

    private static final String DATA_NAME = "narutoaddon_kamui_travel_markers";

    /** Hard ceiling per player and origin dimension. */
    public static final int MAX_PER_PAIR = 64;

    /** Longest marker name accepted from the manager prompt. */
    public static final int MAX_NAME_LENGTH = 32;

    public record Marker(UUID id, double x, double y, double z, boolean visible, String name) {
        public Marker withVisible(boolean shown) {
            return new Marker(this.id, this.x, this.y, this.z, shown, this.name);
        }

        public Marker withName(String newName) {
            return new Marker(this.id, this.x, this.y, this.z, this.visible, newName);
        }
    }

    /** player UUID -> origin dimension id -> markers. */
    private final Map<UUID, Map<String, List<Marker>>> byPlayer = new HashMap<>();

    public static KamuiTravelMarkers get(MinecraftServer server) {
        if (server == null) {
            return new KamuiTravelMarkers();
        }
        return server.overworld().getDataStorage().computeIfAbsent(
                KamuiTravelMarkers::load, KamuiTravelMarkers::new, DATA_NAME);
    }

    public List<Marker> list(UUID player, ResourceLocation origin) {
        Map<String, List<Marker>> perDimension = this.byPlayer.get(player);
        if (perDimension == null || origin == null) {
            return List.of();
        }
        List<Marker> markers = perDimension.get(origin.toString());
        return markers == null ? List.of() : List.copyOf(markers);
    }

    public int count(UUID player, ResourceLocation origin) {
        return this.list(player, origin).size();
    }

    /** Adds a marker at the given travel-dimension position, or returns null when the pair is full. */
    public Marker add(UUID player, ResourceLocation origin, Vec3 position) {
        if (player == null || origin == null || position == null) {
            return null;
        }
        Map<String, List<Marker>> perDimension = this.byPlayer.computeIfAbsent(player, key -> new HashMap<>());
        List<Marker> markers = perDimension.computeIfAbsent(origin.toString(), key -> new ArrayList<>());
        if (markers.size() >= MAX_PER_PAIR) {
            return null;
        }
        Marker marker = new Marker(UUID.randomUUID(), position.x, position.y, position.z, true, "");
        markers.add(marker);
        this.setDirty();
        return marker;
    }

    /** Flips the visible flag of one marker the player owns in this pair. */
    public boolean toggleVisible(UUID player, ResourceLocation origin, UUID markerId) {
        List<Marker> markers = this.mutableList(player, origin);
        if (markers == null || markerId == null) {
            return false;
        }
        for (int i = 0; i < markers.size(); i++) {
            Marker marker = markers.get(i);
            if (marker.id().equals(markerId)) {
                markers.set(i, marker.withVisible(!marker.visible()));
                this.setDirty();
                return true;
            }
        }
        return false;
    }

    /** Renames one marker the player owns in this pair; an empty name resets it to the default. */
    public boolean rename(UUID player, ResourceLocation origin, UUID markerId, String newName) {
        List<Marker> markers = this.mutableList(player, origin);
        if (markers == null || markerId == null) {
            return false;
        }
        String clean = sanitizeName(newName);
        if (clean.isEmpty()) {
            return false;
        }
        for (int i = 0; i < markers.size(); i++) {
            Marker marker = markers.get(i);
            if (marker.id().equals(markerId)) {
                if (marker.name().equals(clean)) {
                    return true;
                }
                markers.set(i, marker.withName(clean));
                this.setDirty();
                return true;
            }
        }
        return false;
    }

    private static String sanitizeName(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            trimmed = trimmed.substring(0, MAX_NAME_LENGTH);
        }
        StringBuilder clean = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c >= ' ' && c != '\u00a7') {
                clean.append(c);
            }
        }
        return clean.toString().trim();
    }

    /** Deletes one marker the player owns in this pair. */
    public boolean remove(UUID player, ResourceLocation origin, UUID markerId) {
        List<Marker> markers = this.mutableList(player, origin);
        if (markers == null || markerId == null) {
            return false;
        }
        boolean removed = markers.removeIf(marker -> marker.id().equals(markerId));
        if (removed) {
            this.setDirty();
        }
        return removed;
    }

    private List<Marker> mutableList(UUID player, ResourceLocation origin) {
        Map<String, List<Marker>> perDimension = this.byPlayer.get(player);
        return perDimension == null || origin == null ? null : perDimension.get(origin.toString());
    }

    public static KamuiTravelMarkers load(CompoundTag tag) {
        KamuiTravelMarkers data = new KamuiTravelMarkers();
        CompoundTag players = tag.getCompound("Players");
        for (String playerKey : players.getAllKeys()) {
            UUID player;
            try {
                player = UUID.fromString(playerKey);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            CompoundTag dimensions = players.getCompound(playerKey);
            for (String dimensionKey : dimensions.getAllKeys()) {
                ListTag list = dimensions.getList(dimensionKey, Tag.TAG_COMPOUND);
                List<Marker> markers = new ArrayList<>();
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag entry = list.getCompound(i);
                    String id = entry.getString("Id");
                    if (id.isEmpty()) {
                        continue;
                    }
                    try {
                        markers.add(new Marker(UUID.fromString(id), entry.getDouble("X"), entry.getDouble("Y"),
                                entry.getDouble("Z"),
                                !entry.contains("Visible") || entry.getBoolean("Visible"),
                                sanitizeName(entry.getString("Name"))));
                    } catch (IllegalArgumentException ignored) {
                        // Damaged entry: skip it rather than losing the rest of the list.
                    }
                }
                data.byPlayer.computeIfAbsent(player, key -> new HashMap<>()).put(dimensionKey, markers);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag players = new CompoundTag();
        this.byPlayer.forEach((player, dimensions) -> {
            CompoundTag dimensionTag = new CompoundTag();
            dimensions.forEach((dimension, markers) -> {
                ListTag list = new ListTag();
                for (Marker marker : markers) {
                    CompoundTag entry = new CompoundTag();
                    entry.putString("Id", marker.id().toString());
                    entry.putDouble("X", marker.x());
                    entry.putDouble("Y", marker.y());
                    entry.putDouble("Z", marker.z());
                    entry.putBoolean("Visible", marker.visible());
                    entry.putString("Name", marker.name());
                    list.add(entry);
                }
                dimensionTag.put(dimension, list);
            });
            players.put(player.toString(), dimensionTag);
        });
        tag.put("Players", players);
        return tag;
    }
}
