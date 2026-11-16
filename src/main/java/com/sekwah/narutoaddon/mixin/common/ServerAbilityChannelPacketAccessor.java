package com.sekwah.narutoaddon.mixin.common;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the target and the phase of the base mod's combo-key channel packet. */
@Mixin(com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket.class)
public interface ServerAbilityChannelPacketAccessor {

    @Accessor("abilityResource")
    ResourceLocation narutoaddon$abilityResource();

    @Accessor("status")
    com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket.ChannelStatus narutoaddon$status();
}
