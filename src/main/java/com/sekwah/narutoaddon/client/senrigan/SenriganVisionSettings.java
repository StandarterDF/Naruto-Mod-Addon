package com.sekwah.narutoaddon.client.senrigan;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sekwah.narutoaddon.network.s2c.ClientboundRevealPacket;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * What the far eye is allowed to draw.
 *
 * <p>The general layers are plain switches. Ores are not: the pack may add any number of them, so
 * the screen stores the ids the caster turned <em>off</em> and treats every unknown id as on. That
 * way a modded ore added next month is visible by default, exactly like the ones the pack shipped
 * with, and a datapack reload does not silently remember a switch for a block that no longer exists
 * as "off". The master ore switch stays separate and hides everything at once.</p>
 *
 * <p>Settings live on the client, where every layer they control is drawn, and are saved to
 * {@code config/narutoaddon-senrigan.json}. They hide layers; they never grant anything.</p>
 */
public final class SenriganVisionSettings {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("narutoaddon-senrigan.json");

    private static SenriganVisionSettings instance;
    private static int revision;

    // ---- layers -------------------------------------------------------------------------------

    /** Health, armour, effects and gear over every head. */
    public boolean threats = true;
    /** Structure markers and the pulse's structure list. */
    public boolean structures = true;
    /** Chests, barrels, shulkers and container minecarts. */
    public boolean containers = true;
    /** Levers, buttons, plates, pistons, dispensers, hoppers and spawners. */
    public boolean mechanisms = true;

    /** Master ore switch: turning it off hides every ore at once and keeps the per-ore choices. */
    public boolean ores = true;

    /** Ore ids the caster switched off; anything not in here is on. */
    public Set<String> disabledOres = new HashSet<>();

    private SenriganVisionSettings() {
    }

    /** The live settings, loaded from disk on first use. */
    public static SenriganVisionSettings get() {
        if (instance == null) {
            instance = load();
        }
        return instance;
    }

    private static SenriganVisionSettings load() {
        if (Files.exists(FILE)) {
            try {
                SenriganVisionSettings loaded = GSON.fromJson(
                        Files.readString(FILE, StandardCharsets.UTF_8), SenriganVisionSettings.class);
                if (loaded != null) {
                    return loaded;
                }
            } catch (IOException | RuntimeException ignored) {
                // A broken file must never keep the player out of the eye: fall back to defaults.
            }
        }
        return new SenriganVisionSettings();
    }

    /** Writes the switches back and bumps the revision so the cached enabled set is rebuilt. */
    public void save() {
        if (disabledOres == null) {
            disabledOres = new HashSet<>();
        }
        revision++;
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Failing to persist is not worth a crash; the switches still work for this session.
        }
    }

    /** Changes whenever a switch was saved, so caches can drop their filtered view. */
    public static int revision() {
        return revision;
    }

    public boolean showsThreats() {
        return threats;
    }

    public boolean showsStructures() {
        return structures;
    }

    /** @return whether a pulse marker that is not an ore (container, mechanism) is drawn. */
    public boolean showsMarker(byte kind) {
        return switch (kind) {
            case ClientboundRevealPacket.KIND_CONTAINER -> containers;
            case ClientboundRevealPacket.KIND_MECHANISM -> mechanisms;
            case ClientboundRevealPacket.KIND_PAPER_BOMB -> mechanisms;
            default -> true;
        };
    }

    /** Whether one ore id is allowed by both its own switch and the master switch. */
    public boolean isOreEnabled(String id) {
        if (id == null) {
            return true;
        }
        if (!ores) {
            return false;
        }
        return disabledOres == null || !disabledOres.contains(id);
    }

    public void setOreEnabled(String id, boolean enabled) {
        if (disabledOres == null) {
            disabledOres = new HashSet<>();
        }
        if (enabled) {
            disabledOres.remove(id);
        } else {
            disabledOres.add(id);
        }
    }

    /** Turns every known ore on or off at once. Unknown ores keep the default (on). */
    public void setAllOres(boolean enabled, Collection<String> knownIds) {
        if (disabledOres == null) {
            disabledOres = new HashSet<>();
        }
        disabledOres.clear();
        if (!enabled) {
            disabledOres.addAll(knownIds);
        }
    }
}
