package com.sekwah.narutoaddon.mixin.common;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the target of the base mod's combo-key activate packet. */
@Mixin(com.sekwah.narutomod.network.c2s.ServerAbilityActivatePacket.class)
public interface ServerAbilityActivatePacketAccessor {

    @Accessor("abilityId")
    int narutoaddon$abilityId();
}
