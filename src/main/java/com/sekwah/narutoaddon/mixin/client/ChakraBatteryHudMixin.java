package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the chakra battery reserve to the base mod's HUD values without merging it into the chakra
 * pool that abilities spend from or regenerate.
 */
@Mixin(value = com.sekwah.narutomod.client.gui.ChakraAndStaminaGUI.class, remap = false)
public class ChakraBatteryHudMixin {

    @Shadow private float chakra;
    @Shadow private float maxChakra;

    @Inject(method = "tick", at = @At("TAIL"))
    private void narutoaddon$addBattery(Player player, CallbackInfo ci) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }
        float stored = data.getBatteryStored();
        float total = data.getBatteryTotal();
        if (stored > 0) {
            this.chakra += stored;
        }
        if (total > 0) {
            this.maxChakra += total;
        }
    }
}
