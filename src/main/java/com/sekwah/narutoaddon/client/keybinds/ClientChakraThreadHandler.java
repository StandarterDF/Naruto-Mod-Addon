package com.sekwah.narutoaddon.client.keybinds;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerAbilityChannelPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Drives the chakra thread from its own key.
 *
 * <p>The thread is a channel, so the key is read as two edges rather than as a cast: the first tick
 * it is down starts the hold, and the tick it comes back up stops it. The server validates the
 * unlock, the eye and the current channel exactly as it does for the combo path, so this handler
 * only translates a key into the same packets the combo used to send. Opening a screen releases the
 * key on the client, which is why the held state is tracked separately from {@code isDown()}: a
 * caster who presses the inventory key mid-throw should not keep paying for a thread they can no
 * longer aim.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientChakraThreadHandler {

    private static final ResourceLocation CHAKRA_THREAD = new ResourceLocation(NarutoAddonMod.MOD_ID, "chakra_thread");

    /** Whether the previous tick saw the key held with no screen open. */
    private static boolean wasHeld;

    private ClientChakraThreadHandler() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            wasHeld = false;
            return;
        }
        boolean held = minecraft.screen == null && AddonKeyMappings.CHAKRA_THREAD.isDown();
        if (held == wasHeld) {
            return;
        }
        wasHeld = held;
        PacketHandler.sendToServer(new ServerAbilityChannelPacket(CHAKRA_THREAD,
                held ? ServerAbilityChannelPacket.ChannelStatus.START
                        : ServerAbilityChannelPacket.ChannelStatus.STOP));
    }
}
