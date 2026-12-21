package com.sekwah.narutoaddon.loot;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * The loot modifier types and loot conditions the mod registers, and the only place a new one has
 * to be added.
 *
 * <p>Registering the codec makes the {@code type} of a JSON file under
 * {@code data/narutoaddon/loot_modifiers/} resolvable; the files themselves are then listed in
 * {@code data/forge/loot_modifiers/global_loot_modifiers.json}. The condition is registered the same
 * way, and is what lets one modifier cover every chest of every mod instead of a list of exact
 * table ids, see {@link LootTablePathCondition}.</p>
 */
public final class NarutoLootModifiers {

    public static final DeferredRegister<Codec<? extends IGlobalLootModifier>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, "narutoaddon");

    public static final DeferredRegister<LootItemConditionType> CONDITIONS =
            DeferredRegister.create(Registries.LOOT_CONDITION_TYPE, "narutoaddon");

    /** Adds one of a weighted list of the mod's items to a chest. */
    public static final RegistryObject<Codec<AddLootModifier>> ADD_LOOT =
            SERIALIZERS.register("add_loot", () -> AddLootModifier.CODEC);

    /** Roasts a body's food when the black flame killed it, see {@link SmeltBurningDropsModifier}. */
    public static final RegistryObject<Codec<SmeltBurningDropsModifier>> SMELT_BURNING_DROPS =
            SERIALIZERS.register("smelt_burning_drops", () -> SmeltBurningDropsModifier.CODEC);

    /** Matches loot tables by fragments of their id, see {@link LootTablePathCondition}. */
    public static final RegistryObject<LootItemConditionType> TABLE_PATH =
            CONDITIONS.register("table_path", () -> new LootItemConditionType(new LootTablePathCondition.Serializer()));

    /** Matches only the player who has claimed a given boss milestone, see {@link PlayerMilestoneCondition}. */
    public static final RegistryObject<LootItemConditionType> PLAYER_MILESTONE =
            CONDITIONS.register("player_milestone", () -> new LootItemConditionType(new PlayerMilestoneCondition.Serializer()));

    /** Matches only a player who has already unlocked a technique, see {@link AbilityUnlockedCondition}. */
    public static final RegistryObject<LootItemConditionType> ABILITY_UNLOCKED =
            CONDITIONS.register("ability_unlocked", () -> new LootItemConditionType(new AbilityUnlockedCondition.Serializer()));

    private NarutoLootModifiers() {
    }

    public static void register(IEventBus eventBus) {
        SERIALIZERS.register(eventBus);
        CONDITIONS.register(eventBus);
    }
}
