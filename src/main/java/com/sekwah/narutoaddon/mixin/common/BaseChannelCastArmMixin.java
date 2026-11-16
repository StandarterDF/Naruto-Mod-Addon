package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.bridge.AbilityProxy;
import com.sekwah.narutoaddon.bridge.PendingCastCredit;
import com.sekwah.narutomod.abilities.Ability;
import com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket;
import com.sekwah.narutomod.registries.NarutoRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Supplier;

/**
 * Arms the mastery credit for an addon technique released through the base mod's combo-key channel
 * packet (STOP and MIN_ACTIVATE). START is skipped: it only opens the channel, and the ticks are
 * credited by the technique itself.
 */
@Mixin(targets = "com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket$Handler")
public class BaseChannelCastArmMixin {

    @Inject(method = "handle", at = @At("HEAD"), remap = false)
    private static void narutoaddon$armKeyRelease(ServerAbilityChannelPacket msg,
                                                  Supplier<NetworkEvent.Context> ctx,
                                                  CallbackInfo ci) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) {
            return;
        }
        ServerAbilityChannelPacketAccessor accessor = (ServerAbilityChannelPacketAccessor) msg;
        if (accessor.narutoaddon$status() == ServerAbilityChannelPacket.ChannelStatus.START) {
            return;
        }
        Ability ability = NarutoRegistries.ABILITIES.getValue(accessor.narutoaddon$abilityResource());
        if (ability instanceof AbilityProxy proxy) {
            PendingCastCredit.arm(player, proxy);
        }
    }
}
