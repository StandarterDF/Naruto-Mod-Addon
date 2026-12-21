package com.sekwah.narutoaddon.loot;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;

/**
 * Passes only for a player who has already unlocked a given technique in the skill tree or scrolls.
 * Used to make late scrolls appear only after their foundation technique is known.
 */
public class AbilityUnlockedCondition implements LootItemCondition {

    private final ResourceLocation ability;

    public AbilityUnlockedCondition(ResourceLocation ability) {
        this.ability = ability;
    }

    @Override
    public LootItemConditionType getType() {
        return NarutoLootModifiers.ABILITY_UNLOCKED.get();
    }

    @Override
    public boolean test(LootContext context) {
        Player player = AddLootModifier.opener(context);
        return player != null && player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .map(data -> AbilityUnlocks.isUnlocked(data, this.ability))
                .orElse(false);
    }

    public static class Serializer implements net.minecraft.world.level.storage.loot.Serializer<AbilityUnlockedCondition> {

        @Override
        public void serialize(JsonObject json, AbilityUnlockedCondition instance, JsonSerializationContext context) {
            json.addProperty("ability", instance.ability.toString());
        }

        @Override
        public AbilityUnlockedCondition deserialize(JsonObject json, JsonDeserializationContext context) {
            ResourceLocation id = ResourceLocation.tryParse(GsonHelper.getAsString(json, "ability"));
            if (id == null) {
                throw new com.google.gson.JsonSyntaxException("Invalid ability id");
            }
            return new AbilityUnlockedCondition(id);
        }
    }
}
