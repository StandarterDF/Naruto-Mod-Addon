package com.sekwah.narutoaddon.client.senrigan;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.gui.SenriganVisionScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Opens the Senrigan's vision settings on the release of its own combo.
 *
 * <p>The eye is opened with a combo (the same keys the base mod uses). While it is open, the same
 * combo held past the cast delay arms this watcher instead of toggling the eye off; the menu opens
 * when the last key is actually let go. That keeps the gesture the caster already knows and makes
 * the settings unreachable with the eye closed, because the arming happens in the key handler only
 * when the eye is active.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenriganMenuInput {

    private static boolean armed;

    private SenriganMenuInput() {
    }

    /** Called by the key handler once the held eye combo has passed the cast delay. */
    public static void arm() {
        armed = true;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !armed) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null) {
            armed = false;
            return;
        }
        KeyMapping key = com.sekwah.narutoaddon.client.keybinds.NarutoKeyHandler
                .getJutsuKey((int) (SenriganAbility.combo() % 10L));
        if (key == null) {
            armed = false;
            return;
        }
        if (key.isDown()) {
            // Still holding: the caster asked for the hold, the release is the trigger.
            return;
        }
        armed = false;
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData != null && SenriganAbility.isActive(ninjaData) && minecraft.screen == null) {
            minecraft.setScreen(new SenriganVisionScreen());
        }
    }
}
