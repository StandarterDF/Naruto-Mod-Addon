package com.sekwah.narutoaddon.client;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Localized display names for structure markers, with a readable fallback for modded ids. */
public final class ClientStructureNames {

    private ClientStructureNames() {
    }

    public static Component of(ResourceLocation structureId) {
        if (structureId == null) {
            return Component.empty();
        }
        String key = "naruto.structure." + structureId.getPath();
        if (Language.getInstance().has(key)) {
            return Component.translatable(key);
        }
        return Component.literal(fallback(structureId.getPath()));
    }

    private static String fallback(String path) {
        StringBuilder name = new StringBuilder();
        for (String word : path.split("_")) {
            if (word.isEmpty()) {
                continue;
            }
            if (name.length() > 0) {
                name.append(' ');
            }
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    }
}
