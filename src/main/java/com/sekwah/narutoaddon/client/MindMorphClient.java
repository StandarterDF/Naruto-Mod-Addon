package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerboundMindAbilityPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The client half of wearing a mob's body: right-click into the air asks the server to use whatever
 * trick that body has.
 *
 * <p>There is nothing else for the client to do. The body is the player's own entity, so walking,
 * jumping, sprinting, looking, hitting and opening the inventory are ordinary player behaviour; the
 * only missing verb is the mob's special, because a player has no such thing to bind it to.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class MindMorphClient {

    private static boolean lastUse;

    private MindMorphClient() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null
                || !ClientMorphData.has(minecraft.player.getId())) {
            lastUse = false;
            return;
        }
        // Only into the air: right-clicking a block or a creature must keep its ordinary meaning.
        boolean use = minecraft.options.keyUse.isDown()
                && minecraft.screen == null
                && (minecraft.hitResult == null || minecraft.hitResult.getType() == HitResult.Type.MISS);
        if (use && !lastUse) {
            PacketHandler.sendToServer(new ServerboundMindAbilityPacket());
        }
        lastUse = use;
    }

    /** No human arm in first person: the body is a mob, and its hands are not the player's. */
    @SubscribeEvent
    public static void onRenderHand(net.minecraftforge.client.event.RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && ClientMorphData.has(minecraft.player.getId())) {
            event.setCanceled(true);
        }
    }
}
