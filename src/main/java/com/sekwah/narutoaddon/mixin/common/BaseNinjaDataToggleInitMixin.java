package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutomod.capabilities.DoubleJumpData;
import com.sekwah.narutomod.capabilities.toggleabilitydata.ToggleAbilityData;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the base mod's nested sync objects non-null on the client.
 *
 * <p>On a fresh join sekclib's capability sync collects fields before their trackers have ticked
 * and sends a null value for them. The client handler still calls the field setter, so the base
 * capability's reference fields - {@code toggleAbilityData} and {@code doubleJumpData} - can be
 * overwritten with null. Both the base tick loop and every reader immediately dereference them,
 * which crashed the client in {@code SixPathsOrbRenderer} and in {@code NinjaData#updateDataClient}.</p>
 *
 * <p>The getters recreate an empty object lazily, and the tick methods repair the field before the
 * base code dereferences it directly. Only the base's own types are touched: the addon layer keeps
 * its own DoubleJumpData and ToggleAbilityData in {@code narutoaddon.capabilities.NinjaData}.</p>
 */
@Mixin(com.sekwah.narutomod.capabilities.NinjaData.class)
public class BaseNinjaDataToggleInitMixin {

    @Shadow(remap = false)
    private ToggleAbilityData toggleAbilityData;

    @Shadow(remap = false)
    private DoubleJumpData doubleJumpData;

    @Inject(method = "getToggleAbilityData", at = @At("RETURN"), cancellable = true, remap = false)
    private void narutoaddon$ensureToggleData(CallbackInfoReturnable<ToggleAbilityData> cir) {
        if (cir.getReturnValue() == null) {
            this.toggleAbilityData = new ToggleAbilityData();
            cir.setReturnValue(this.toggleAbilityData);
        }
    }

    @Inject(method = "getDoubleJumpData", at = @At("RETURN"), cancellable = true, remap = false)
    private void narutoaddon$ensureDoubleJumpData(CallbackInfoReturnable<DoubleJumpData> cir) {
        if (cir.getReturnValue() == null) {
            this.doubleJumpData = new DoubleJumpData(false);
            cir.setReturnValue(this.doubleJumpData);
        }
    }

    @Inject(method = {"updateDataClient", "updateDataServer"}, at = @At("HEAD"), remap = false)
    private void narutoaddon$ensureNestedSyncData(Player player, CallbackInfo ci) {
        if (this.doubleJumpData == null) {
            this.doubleJumpData = new DoubleJumpData(false);
        }
        if (this.toggleAbilityData == null) {
            this.toggleAbilityData = new ToggleAbilityData();
        }
    }
}
