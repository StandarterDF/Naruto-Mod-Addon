package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Locale;

/**
 * Appends the mode's remaining time to the base mod's blue chakra number, so the readout becomes
 * e.g. {@code 45/71 (06:00)} in a single line and a single colour instead of a separate white
 * overlay row. The stamina number is left untouched.
 *
 * <p>The forecast is read from the addon's synced ninja data and is only appended while a real
 * countdown is running: zero means no forecast (or an already empty pool) and
 * {@link Integer#MAX_VALUE} means the pool cannot run out or would outlast the timer's horizon, so
 * neither case gets a suffix.</p>
 */
@Mixin(value = com.sekwah.narutomod.client.gui.ChakraAndStaminaGUI.class, remap = false)
public class ChakraBarTimerMixin {

    @ModifyVariable(method = "render", at = @At("STORE"), name = "chakraText", remap = false, ordinal = 0)
    private String narutoaddon$appendModeTimer(String text) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return text;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return text;
        }
        int seconds = data.getModeRemainingSeconds();
        if (seconds <= 0 || seconds == Integer.MAX_VALUE) {
            return text;
        }
        return text + Component.translatable("naruto.gui.mode.chakra_timer", mmss(seconds)).getString();
    }

    /** Same {@code mm:ss} shape the sage bar already uses, so both countdowns read alike. */
    private static String mmss(int total) {
        return String.format(Locale.ROOT, "%02d:%02d", total / 60, total % 60);
    }
}
