package com.sekwah.narutoaddon.client;

import net.minecraft.world.entity.EntityType;

import java.util.HashMap;
import java.util.Map;

/**
 * Client view of the mobs currently wearing a henge disguise.
 *
 * <p>The server broadcasts a {@code ClientboundHengePacket} with the copied player's UUID and
 * nickname for a disguised mob's entity id, plus the original mob's type and custom name. The
 * renderer reads the face to draw a player model with that skin and name tag; seeing eyes read the
 * original identity to pierce the disguise. An empty entry removes both, and the map is cleared
 * whenever the level or connection goes away.</p>
 */
public final class ClientMobHengeData {

    private record Disguise(String targetUuid, String name, String originalType, String originalName) {

        boolean hasFace() {
            return !this.targetUuid.isEmpty();
        }

        boolean hasOriginal() {
            return !this.originalType.isEmpty();
        }
    }

    private static final Map<Integer, Disguise> DISGUISES = new HashMap<>();

    private ClientMobHengeData() {
    }

    /** Compatibility entry point for a plain copied-player face with no original identity. */
    public static void apply(int entityId, String targetUuid, String name) {
        apply(entityId, targetUuid, name, "", "");
    }

    public static void apply(int entityId, String targetUuid, String name,
                             String originalType, String originalName) {
        String target = targetUuid == null ? "" : targetUuid;
        String faceName = name == null ? "" : name;
        String type = originalType == null ? "" : originalType;
        String trueName = originalName == null ? "" : originalName;
        if (target.isEmpty() && type.isEmpty()) {
            DISGUISES.remove(entityId);
            return;
        }
        DISGUISES.put(entityId, new Disguise(target, faceName, type, trueName));
    }

    public static boolean has(int entityId) {
        return DISGUISES.containsKey(entityId);
    }

    public static boolean hasFace(int entityId) {
        Disguise disguise = DISGUISES.get(entityId);
        return disguise != null && disguise.hasFace();
    }

    public static boolean hasOriginal(int entityId) {
        Disguise disguise = DISGUISES.get(entityId);
        return disguise != null && disguise.hasOriginal();
    }

    public static String targetUuid(int entityId) {
        Disguise disguise = DISGUISES.get(entityId);
        return disguise == null ? "" : disguise.targetUuid();
    }

    /** The copied player's nickname, used when the face is drawn as a player model. */
    public static String name(int entityId) {
        Disguise disguise = DISGUISES.get(entityId);
        return disguise == null ? "" : disguise.name();
    }

    /** The original mob's registry id, empty when the body is not a henge disguise. */
    public static String originalType(int entityId) {
        Disguise disguise = DISGUISES.get(entityId);
        return disguise == null ? "" : disguise.originalType();
    }

    /**
     * The original mob's display name: its custom name if it had one, otherwise the client-side
     * localized name of its entity type. Empty when no original identity is known.
     */
    public static String trueName(int entityId) {
        Disguise disguise = DISGUISES.get(entityId);
        if (disguise == null || !disguise.hasOriginal()) {
            return "";
        }
        if (!disguise.originalName().isEmpty()) {
            return disguise.originalName();
        }
        return EntityType.byString(disguise.originalType())
                .map(type -> type.getDescription().getString())
                .orElse(disguise.originalType());
    }

    public static void clearAll() {
        DISGUISES.clear();
    }
}
