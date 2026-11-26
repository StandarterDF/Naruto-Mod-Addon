package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.network.s2c.SyncSenriganStructuresPacket;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-side cache of the structures the last Senrigan pulse picked up. The server is the
 * authority; this is only the picture it sent, and it fades on its own after the reveal window so a
 * single pulse is a ping rather than a permanent overlay.
 */
public final class ClientSenriganStructures {

    /** How long a pulse's structures stay on screen, in milliseconds. */
    private static final long REVEAL_MILLIS = 10_000L;

    private ClientSenriganStructures() {
    }

    private static List<SyncSenriganStructuresPacket.StructureInfo> structures = List.of();
    private static long expiresAt = 0L;

    public static void apply(List<SyncSenriganStructuresPacket.StructureInfo> incoming) {
        structures = new ArrayList<>(incoming);
        expiresAt = incoming.isEmpty() ? 0L : System.currentTimeMillis() + REVEAL_MILLIS;
    }

    public static List<SyncSenriganStructuresPacket.StructureInfo> structures() {
        if (structures.isEmpty()) {
            return List.of();
        }
        if (System.currentTimeMillis() >= expiresAt) {
            clear();
            return List.of();
        }
        return structures;
    }

    public static void clear() {
        structures = List.of();
        expiresAt = 0L;
    }
}
