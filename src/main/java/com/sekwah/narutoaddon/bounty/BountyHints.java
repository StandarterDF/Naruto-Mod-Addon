package com.sekwah.narutoaddon.bounty;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/** Turns a stored {@link ContractProfile.Hint} into the localized line shown on the note and tablet. */
public final class BountyHints {

    private BountyHints() {
    }

    public static Component describe(ContractProfile.Hint hint) {
        if (hint == null) {
            return Component.empty();
        }
        switch (hint.id()) {
            case "gates":
                return Component.translatable("naruto.bounty.hint.gates", parseInt(hint.arg()));
            case "weapon":
                return Component.translatable("naruto.bounty.hint.weapon", itemName(hint.arg()));
            case "ranged":
                return Component.translatable("naruto.bounty.hint.ranged", itemName(hint.arg()));
            case "nature":
                return Component.translatable("naruto.bounty.hint.nature",
                        Component.translatable("naruto.bounty.nature." + hint.arg()));
            default:
                return Component.translatable("naruto.bounty.hint." + hint.id());
        }
    }

    /** A display name for an item id, falling back to the raw id when the item is unknown. */
    private static Component itemName(String id) {
        Item item = itemOf(id);
        return item == null ? Component.literal(id) : Component.translatable(item.getDescriptionId());
    }

    @Nullable
    private static Item itemOf(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) {
            return null;
        }
        Item item = ForgeRegistries.ITEMS.getValue(key);
        return item == null || item == Items.AIR ? null : item;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }
}
