package com.sekwah.narutoaddon.client;

import java.util.HashMap;
import java.util.Map;

/**
 * Client view of the mobs currently wearing a player's face.
 *
 * <p>The server broadcasts a {@code ClientboundHengePacket} with the copied player's UUID and
 * nickname for a disguised mob's entity id; the renderer reads this map to draw a player model
 * with that skin and the player's name tag. An empty entry removes the face, and the map is
 * cleared whenever the level or connection goes away.</p>
 */
public final class ClientMobHengeData {

    private record Face(String targetUuid, String name) {
    }

    private static final Map<Integer, Face> FACES = new HashMap<>();

    private ClientMobHengeData() {
    }

    public static void apply(int entityId, String targetUuid, String name) {
        if (targetUuid == null || targetUuid.isEmpty()) {
            FACES.remove(entityId);
            return;
        }
        FACES.put(entityId, new Face(targetUuid, name == null ? "" : name));
    }

    public static boolean has(int entityId) {
        return FACES.containsKey(entityId);
    }

    public static String targetUuid(int entityId) {
        Face face = FACES.get(entityId);
        return face == null ? "" : face.targetUuid();
    }

    public static String name(int entityId) {
        Face face = FACES.get(entityId);
        return face == null ? "" : face.name();
    }

    public static void clearAll() {
        FACES.clear();
    }
}
