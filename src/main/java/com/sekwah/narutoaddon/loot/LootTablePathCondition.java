package com.sekwah.narutoaddon.loot;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.sekwah.narutoaddon.loot.NarutoLootModifiers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;

import java.util.ArrayList;
import java.util.List;

/**
 * Matches a loot table by what its id looks like rather than by its exact name.
 *
 * <p>Minecraft's own condition ({@code forge:loot_table_id}) only accepts one exact id, so a rule
 * written with it covers the handful of vanilla tables somebody typed out and nothing else. In a
 * pack with a hundred structure mods that is most of the world left empty: those mods ship their own
 * tables under their own namespace, and none of them can be listed ahead of time.</p>
 *
 * <p>This condition matches on the id as text instead: {@code contains} holds fragments of which any
 * one is enough, and {@code not_contains} holds fragments that rule a table out even if one of the
 * positive fragments matched. With {@code "chests/"} a single rule then covers every chest of every
 * mod - vanilla, YUNG's, Structory, the trial chambers backport and whatever gets installed next -
 * while {@code "narutoaddon:"} keeps the mod's own dungeon tables out of it, because those are
 * filled by their own modifiers.</p>
 *
 * <p>Fragments are matched against {@code namespace:path} of the table id, case-sensitively, which
 * is what ids are.</p>
 */
public class LootTablePathCondition implements LootItemCondition {

    private final List<String> contains;
    private final List<String> notContains;

    public LootTablePathCondition(List<String> contains, List<String> notContains) {
        this.contains = List.copyOf(contains);
        this.notContains = List.copyOf(notContains);
    }

    @Override
    public LootItemConditionType getType() {
        return NarutoLootModifiers.TABLE_PATH.get();
    }

    @Override
    public boolean test(LootContext context) {
        ResourceLocation table = context.getQueriedLootTableId();
        if (table == null) {
            return false;
        }
        String id = table.toString();
        for (String fragment : this.notContains) {
            if (id.contains(fragment)) {
                return false;
            }
        }
        for (String fragment : this.contains) {
            if (id.contains(fragment)) {
                return true;
            }
        }
        return false;
    }

    /** Reads and writes the {@code contains} / {@code not_contains} lists. */
    public static class Serializer implements net.minecraft.world.level.storage.loot.Serializer<LootTablePathCondition> {

        @Override
        public void serialize(JsonObject json, LootTablePathCondition instance, JsonSerializationContext context) {
            json.add("contains", toJson(instance.contains));
            if (!instance.notContains.isEmpty()) {
                json.add("not_contains", toJson(instance.notContains));
            }
        }

        @Override
        public LootTablePathCondition deserialize(JsonObject json, com.google.gson.JsonDeserializationContext context) {
            List<String> contains = readList(json, "contains");
            List<String> notContains = readList(json, "not_contains");
            return new LootTablePathCondition(contains, notContains);
        }

        private static List<String> readList(JsonObject json, String key) {
            List<String> values = new ArrayList<>();
            if (!json.has(key)) {
                return values;
            }
            for (JsonElement element : GsonHelper.getAsJsonArray(json, key)) {
                values.add(GsonHelper.convertToString(element, key));
            }
            return values;
        }

        private static JsonArray toJson(List<String> values) {
            JsonArray array = new JsonArray();
            for (String value : values) {
                array.add(value);
            }
            return array;
        }
    }
}
