package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.abilities.ModeHasteRules;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws a bow faster while a stance speeds the hands up.
 *
 * <p>Vanilla measures a bow's charge by how many ticks the use has been held, so an attack-speed
 * attribute does nothing for it: a mode that halves the time between sword swings still needs the
 * full twenty ticks to reach a full draw. The countdown is therefore advanced a little further each
 * tick, by the same action-speed multiplier the melee swing uses
 * ({@link ModeHasteRules#drawSpeedMultiplier}). That one field feeds the released shot, the bow
 * pull animation and the model's pull property, so all three agree instead of a full-power arrow
 * leaving a half-drawn bow.</p>
 *
 * <p>Only the player's own bow is affected, and only while its charge is actually running. A
 * fractional multiplier is carried between ticks, so a modest mode speed-up adds up instead of
 * being rounded away every tick.</p>
 */
@Mixin(LivingEntity.class)
public abstract class BowDrawSpeedMixin {

    @Shadow
    protected int useItemRemaining;

    /** Fraction of a tick carried over from the previous draw tick. */
    @Unique
    private float narutoaddon$bowDrawCarry;

    @Inject(method = "updatingUsingItem", at = @At("HEAD"))
    private void narutoaddon$speedUpBowDraw(CallbackInfo ci) {
        if (!((Object) this instanceof Player player) || !player.isUsingItem()) {
            this.narutoaddon$bowDrawCarry = 0.0f;
            return;
        }
        ItemStack stack = player.getUseItem();
        if (!(stack.getItem() instanceof BowItem)) {
            this.narutoaddon$bowDrawCarry = 0.0f;
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        float factor = ModeHasteRules.drawSpeedMultiplier(ninjaData);
        if (factor <= 1.0f) {
            this.narutoaddon$bowDrawCarry = 0.0f;
            return;
        }
        this.narutoaddon$bowDrawCarry += factor - 1.0f;
        int extra = (int) this.narutoaddon$bowDrawCarry;
        if (extra > 0) {
            this.narutoaddon$bowDrawCarry -= extra;
            this.useItemRemaining = Math.max(0, this.useItemRemaining - extra);
        }
    }
}
