package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.block.SentrySealBlockEntity;
import com.sekwah.narutoaddon.client.gui.SentrySealNameScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * Client-only half of naming a sentry seal.
 *
 * <p>The block class cannot mention {@code Minecraft} directly or the dedicated server would try to
 * load a client class, so it goes through this helper behind a {@code DistExecutor} guard.</p>
 */
public final class ClientSentrySeal {

    private ClientSentrySeal() {
    }

    public static void open(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        String name = null;
        if (minecraft.level != null
                && minecraft.level.getBlockEntity(pos) instanceof SentrySealBlockEntity seal) {
            name = seal.getCustomName();
        }
        minecraft.setScreen(new SentrySealNameScreen(pos, name));
    }
}
