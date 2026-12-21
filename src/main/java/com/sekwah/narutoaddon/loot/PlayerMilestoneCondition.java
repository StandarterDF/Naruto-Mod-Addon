package com.sekwah.narutoaddon.loot;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;

/**
 * Passes only for the player who has already claimed a given boss milestone.
 *
 * <p>Some rewards are not handed out at the kill but unlocked: the scroll of the tailed cloak is
 * worth nothing before the Wither falls, and the village would not have one to lose. Rather than
 * pay the scroll at the corpse and turn a story beat into a vending machine, this condition lets
 * the scroll start appearing in ordinary chest loot - but only in the chests that player opens,
 * and only once their own milestone is claimed. Every other player still sees an empty slot.</p>
 *
 * <p>The chest loot context carries the opening player as {@code this_entity}, which is optional
 * in {@code LootContextParamSets.CHEST}; a chest rolled at world generation has no player at all
 * and therefore never matches.</p>
 */
public class PlayerMilestoneCondition implements LootItemCondition {

    private final String milestone;

    public PlayerMilestoneCondition(String milestone) {
        this.milestone = milestone;
    }

    @Override
    public LootItemConditionType getType() {
        return NarutoLootModifiers.PLAYER_MILESTONE.get();
    }

    @Override
    public boolean test(LootContext context) {
        // Fishing puts the hook or fishing clone in THIS_ENTITY and the angler in KILLER_ENTITY,
        // while containers put the opener directly in THIS_ENTITY; resolve both the same way the
        // loot modifier itself does so boss-gated fishing works for players and workers alike.
        Player player = AddLootModifier.opener(context);
        return player != null && player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .map(data -> data.hasClaimedBossMilestone(this.milestone))
                .orElse(false);
    }

    /** Reads and writes the single {@code milestone} id. */
    public static class Serializer implements net.minecraft.world.level.storage.loot.Serializer<PlayerMilestoneCondition> {

        @Override
        public void serialize(JsonObject json, PlayerMilestoneCondition instance, JsonSerializationContext context) {
            json.addProperty("milestone", instance.milestone);
        }

        @Override
        public PlayerMilestoneCondition deserialize(JsonObject json, JsonDeserializationContext context) {
            return new PlayerMilestoneCondition(GsonHelper.getAsString(json, "milestone"));
        }
    }
}
