package com.sekwah.narutoaddon.commands;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.mastery.MasteryData;
import com.sekwah.narutoaddon.capabilities.skills.SkillData;
import com.sekwah.narutoaddon.network.AddonDataSync;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Global operator presets for character progression.
 *
 * <p>A preset is a deliberately small snapshot, not a player NBT copy: skill nodes, scroll knowledge
 * and discounts, banked points, mastery cast counts, boss milestones, permanent stat bonuses and the
 * selected nature affinity. An empty affinity is saved too and clears the current one on load. Loading
 * refills chakra, stamina and senin mana to their maxima and resets the shield to zero. Current health
 * and resource amounts, inventory, supply chest, cooldowns and other live session state are not saved.
 * Rank is excluded, so the player's current rank is retained. Files live in the shared config directory,
 * so one preset can be loaded in any world on the server.</p>
 */
public final class PresetStore {

    public static final String DEFAULT_NAME = "default";
    public static final int FORMAT_VERSION = 1;

    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,40}");

    private static final String VERSION = "version";
    private static final String SAVED_AT = "savedAt";
    private static final String SKILLS = "skills";
    private static final String SCROLLS = "scrolls";
    private static final String POINTS = "points";
    private static final String DISCOUNTS = "discounts";
    private static final String MASTERY = "mastery";
    private static final String MILESTONES = "milestones";
    private static final String NATURE = "nature";
    private static final String STATS = "stats";

    private PresetStore() {
    }

    /** Counts reported after saving a preset, together with its wall-clock save time. */
    public record SaveResult(int nodes, int scrolls, int points, long savedAt) {
    }

    /** Counts reported after loading a preset or reading it for the preset list. */
    public record ApplyResult(int nodes, int scrolls, int points) {
    }

    public static boolean isValidName(String name) {
        return name != null && NAME_PATTERN.matcher(name).matches();
    }

    public static Path directory() {
        return FMLPaths.CONFIGDIR.get().resolve("narutoaddon").resolve("presets");
    }

    public static Path file(String name) {
        return directory().resolve(name + ".nbt");
    }

    /** Existing preset names in alphabetical order; an unreadable directory looks empty. */
    public static List<String> names() {
        try (Stream<Path> files = Files.list(directory())) {
            return files.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".nbt"))
                    .map(name -> name.substring(0, name.length() - 4))
                    .filter(PresetStore::isValidName)
                    .sorted()
                    .toList();
        } catch (IOException | SecurityException ignored) {
            return List.of();
        }
    }

    public static boolean exists(String name) {
        return Files.exists(file(name));
    }

    /** Captures only the progression fields listed in the preset format. */
    public static CompoundTag capture(ServerPlayer player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .orElseThrow(() -> new IllegalStateException("Player is missing ninja data"));
        SkillData skills = data.getSkillData();
        MasteryData mastery = data.getMasteryData();

        CompoundTag tag = new CompoundTag();
        tag.putInt(VERSION, FORMAT_VERSION);
        tag.putLong(SAVED_AT, System.currentTimeMillis());
        tag.put(SKILLS, stringList(skills.getUnlocked().stream().map(ResourceLocation::toString)));
        tag.put(SCROLLS, stringList(skills.getScrolls().stream().map(ResourceLocation::toString)));
        tag.putInt(POINTS, skills.getPoints());

        CompoundTag discounts = new CompoundTag();
        skills.getScrollDiscounts().forEach(discounts::putFloat);
        tag.put(DISCOUNTS, discounts);

        CompoundTag masteryTag = new CompoundTag();
        mastery.getCasts().forEach((ability, casts) -> masteryTag.putInt(ability.toString(), casts));
        tag.put(MASTERY, masteryTag);
        tag.put(MILESTONES, stringList(data.getClaimedBossMilestones().stream()));
        String nature = data.getNatureAffinity();
        tag.putString(NATURE, nature == null ? "" : nature);

        CompoundTag stats = new CompoundTag();
        stats.putFloat("chakra", data.getChakraBonus());
        stats.putFloat("stamina", data.getStaminaBonus());
        stats.putFloat("chakraRegen", data.getChakraRegenBonus());
        stats.putFloat("staminaRegen", data.getStaminaRegenBonus());
        stats.putInt("vitality", data.getVitalityBonus());
        stats.putInt("strength", data.getStrengthBonus());
        tag.put(STATS, stats);
        return tag;
    }

    /** Creates or overwrites a preset and returns the counts stored in it. */
    public static SaveResult save(ServerPlayer player, String name) throws IOException {
        CompoundTag tag = capture(player);
        Files.createDirectories(directory());
        NbtIo.writeCompressed(tag, file(name).toFile());
        ApplyResult counts = counts(tag);
        return new SaveResult(counts.nodes(), counts.scrolls(), counts.points(), tag.getLong(SAVED_AT));
    }

    public static CompoundTag read(String name) throws IOException {
        return NbtIo.readCompressed(file(name).toFile());
    }

    /**
     * Replaces the player's saved progression with the preset, then clears live stances and syncs.
     * Six Paths progression is intentionally not re-run: the snapshot is restored exactly as saved.
     */
    public static ApplyResult apply(ServerPlayer player, String name) throws IOException {
        CompoundTag tag = read(name);
        if (tag.getInt(VERSION) != FORMAT_VERSION) {
            throw new IOException("Unsupported preset format version: " + tag.getInt(VERSION));
        }

        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .orElseThrow(() -> new IllegalStateException("Player is missing ninja data"));

        SkillData skills = data.getSkillData();
        skills.reset();
        for (Tag entry : tag.getList(SKILLS, Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(((StringTag) entry).getAsString());
            if (id != null) {
                skills.unlock(id);
            }
        }
        for (Tag entry : tag.getList(SCROLLS, Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(((StringTag) entry).getAsString());
            if (id != null) {
                skills.learnScroll(id);
            }
        }
        CompoundTag discounts = tag.getCompound(DISCOUNTS);
        for (String key : discounts.getAllKeys()) {
            skills.addScrollDiscount(key, discounts.getFloat(key));
        }
        skills.addPoints(tag.getInt(POINTS));

        MasteryData mastery = data.getMasteryData();
        mastery.reset();
        CompoundTag masteryTag = tag.getCompound(MASTERY);
        for (String key : masteryTag.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null) {
                mastery.setCasts(id, masteryTag.getInt(key));
            }
        }

        data.clearBossMilestones();
        for (Tag entry : tag.getList(MILESTONES, Tag.TAG_STRING)) {
            data.claimBossMilestone(((StringTag) entry).getAsString());
        }

        String nature = tag.getString(NATURE);
        // A preset is an exact snapshot, so an empty nature clears the selected affinity instead of
        // inheriting one from the character that happened to load it.
        data.setNatureAffinity(nature);

        CompoundTag stats = tag.getCompound(STATS);
        data.addChakraBonus(stats.getFloat("chakra") - data.getChakraBonus());
        data.addStaminaBonus(stats.getFloat("stamina") - data.getStaminaBonus());
        data.addChakraRegenBonus(stats.getFloat("chakraRegen") - data.getChakraRegenBonus());
        data.addStaminaRegenBonus(stats.getFloat("staminaRegen") - data.getStaminaRegenBonus());
        data.addVitalityBonus(stats.getInt("vitality") - data.getVitalityBonus());
        data.addStrengthBonus(stats.getInt("strength") - data.getStrengthBonus());

        // A preset restores a built body, not the wounds it had when it was saved: fill the pools so
        // the loaded character is ready to test instead of standing at 1 chakra.
        data.setChakra(data.getMaxChakra());
        data.setStamina(data.getMaxStamina());
        data.setSeninMana(data.getMaxSeninMana());
        data.setShieldPoints(0f);

        // Use the same shutdown path as /naruto debug untoggle: known abilities return borrowed
        // state through handleAbilityEnded, while stale registry keys are simply removed.
        for (ResourceLocation id : new LinkedHashSet<>(ToggleState.activeToggles(data))) {
            Ability ability = NarutoAbilities.byId(id);
            if (ability == null) {
                ToggleState.clear(data, id);
            } else {
                ToggleState.deactivate(player, data, ability);
            }
        }

        AddonDataSync.send(player);
        return counts(tag);
    }

    public static boolean delete(String name) throws IOException {
        return Files.deleteIfExists(file(name));
    }

    private static ApplyResult counts(CompoundTag tag) {
        return new ApplyResult(tag.getList(SKILLS, Tag.TAG_STRING).size(),
                tag.getList(SCROLLS, Tag.TAG_STRING).size(), tag.getInt(POINTS));
    }

    /** Stable ordering keeps repeated saves of the same character easy to compare. */
    private static ListTag stringList(Stream<String> values) {
        ListTag list = new ListTag();
        values.sorted().forEach(value -> list.add(StringTag.valueOf(value)));
        return list;
    }
}
