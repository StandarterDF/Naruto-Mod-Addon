package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.menu.SupplyChestMenu;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerSupplyChestTextsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/**
 * Client end of the supply chest's sync packets: stashes the chest's visible amounts and result
 * row count on the open menu so the screen can draw them, and answers the server's template
 * requests with localized item names and tooltips for the caster's language. Kept out of the packet
 * classes so a dedicated server never loads it.
 */
public final class ClientSupplyChestSync {

    private ClientSupplyChestSync() {
    }

    public static void apply(int containerId, int[] amounts, int resultRows) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null
                && minecraft.player.containerMenu instanceof SupplyChestMenu menu
                && menu.containerId == containerId) {
            menu.applyAmounts(amounts, resultRows);
        }
    }

    public static void applyContents(int containerId, int[] entryIds, ItemStack[] templates) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || entryIds == null || templates == null
                || !(minecraft.player.containerMenu instanceof SupplyChestMenu menu)
                || menu.containerId != containerId) {
            return;
        }
        int count = Math.min(entryIds.length, templates.length);
        int[] ids = new int[count];
        String[] names = new String[count];
        String[] descriptions = new String[count];
        for (int i = 0; i < count; i++) {
            ids[i] = entryIds[i];
            ItemStack stack = templates[i] == null ? ItemStack.EMPTY : templates[i];
            if (stack.isEmpty()) {
                names[i] = "";
                descriptions[i] = "";
            } else {
                names[i] = clip(stack.getHoverName().getString(), ServerSupplyChestTextsPacket.MAX_NAME);
                descriptions[i] = clip(SupplyChestMenu.tooltipDescription(stack, minecraft.player),
                        ServerSupplyChestTextsPacket.MAX_DESCRIPTION);
            }
        }
        PacketHandler.sendToServer(new ServerSupplyChestTextsPacket(containerId, ids, names, descriptions));
    }

    private static String clip(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }
}
