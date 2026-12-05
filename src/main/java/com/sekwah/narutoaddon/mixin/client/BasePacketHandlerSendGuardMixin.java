package com.sekwah.narutoaddon.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the base mod from sending a packet after the client has already left the world.
 *
 * <p>The base key handler keeps ticking for the frame (or the few frames) between the disconnect and
 * the menu, and a held charge key asks {@code NarutoAbilities.handleCharging} to send its channel
 * packet. Forge's {@code SimpleChannel.sendToServer} dereferences
 * {@code Minecraft.getInstance().getConnection()} without a null check, so that send becomes an NPE
 * and takes the client down while it is already leaving. Dropping the packet when there is no
 * connection is enough: the state on the server is gone anyway, and nothing is waiting for it.</p>
 */
@Mixin(com.sekwah.narutomod.network.PacketHandler.class)
public class BasePacketHandlerSendGuardMixin {

    @Inject(method = "sendToServer(Ljava/lang/Object;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void narutoaddon$skipSendWithoutConnection(Object message, CallbackInfo ci) {
        if (Minecraft.getInstance().getConnection() == null) {
            ci.cancel();
        }
    }
}
