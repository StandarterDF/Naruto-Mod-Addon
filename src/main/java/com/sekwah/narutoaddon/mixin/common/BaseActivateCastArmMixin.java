package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.bridge.AbilityProxy;
import com.sekwah.narutoaddon.bridge.PendingCastCredit;
import com.sekwah.narutomod.abilities.Ability;
import com.sekwah.narutomod.network.c2s.ServerAbilityActivatePacket;
import com.sekwah.narutomod.registries.NarutoRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Supplier;

/**
 * Arms the mastery credit for an addon technique cast through the base mod's combo keys.
 *
 * <p>The base packet casts the technique but never records mastery, so a technique with its own
 * lone combo (and not a member of a {@code ComboGroup}) could only be trained from the jutsu menu.
 * This arms one credit before the packet's work is queued; the proxy claims it when the cast really
 * runs. Toggles are skipped - the base toggle path is gated and credited by {@code ToggleGate}.</p>
 */
@Mixin(targets = "com.sekwah.narutomod.network.c2s.ServerAbilityActivatePacket$Handler")
public class BaseActivateCastArmMixin {

    @Inject(method = "handle", at = @At("HEAD"), remap = false)
    private static void narutoaddon$armKeyCast(ServerAbilityActivatePacket msg,
                                               Supplier<NetworkEvent.Context> ctx,
                                               CallbackInfo ci) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) {
            return;
        }
        int id = ((ServerAbilityActivatePacketAccessor) msg).narutoaddon$abilityId();
        Ability ability = NarutoRegistries.ABILITIES.getValue(id);
        if (ability instanceof AbilityProxy proxy
                && proxy.activationType() == Ability.ActivationType.INSTANT) {
            PendingCastCredit.arm(player, proxy);
        }
    }
}
