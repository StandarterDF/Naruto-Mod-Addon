package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.gui.JutsuScreen;
import com.sekwah.narutoaddon.client.senrigan.SenriganMenuInput;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerboundTargetLockPacket;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutomod.client.keybinds.KeyBindingTickHeld;
import com.sekwah.narutomod.client.keybinds.NarutoKeyHandler;
import com.sekwah.narutomod.config.NarutoConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NarutoKeyHandler.class)
public class KeyHandlerMixin {

    @Shadow(remap = false)
    private static KeyBindingTickHeld JUTSU_MENU_KEY;

    @Shadow(remap = false)
    private static KeyBindingTickHeld LEAP_KEY;

    @Shadow(remap = false)
    private static long currentJutsuCombo;

    @Shadow(remap = false)
    private static int ticksSinceLastKey;

    @Shadow(remap = false)
    private static void resetJutsuCasting() {
        throw new AssertionError();
    }

    /**
     * Remember what the player was aiming at when a combo begins.
     *
     * <p>The crosshair pick {@code Minecraft#crosshairPickEntity} only reaches a couple of blocks,
     * which is useless for a technique cast at a distant mob, so the same client-side ray the
     * server uses elsewhere ({@code Targeting#lookedAtEntity}, 48 blocks) is cast here instead. The
     * UUID is only a hint: the server stores it for about two seconds and re-validates it fully
     * before using it as a target.</p>
     */
    @Inject(method = "handleJustuKey", at = @At("HEAD"), remap = false)
    private static void narutoaddon$lockTargetAtComboStart(int i, CallbackInfo ci) {
        if (currentJutsuCombo != 0L) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        Entity target = Targeting.lookedAtEntity(player, 48.0D);
        PacketHandler.sendToServer(new ServerboundTargetLockPacket(target != null ? target.getUUID() : null));
    }

    @Inject(method = "registerKeyBinds", at = @At("TAIL"), remap = false)
    private static void narutoaddon$swapJutsuMenu(CallbackInfo ci) {
        if (JUTSU_MENU_KEY != null) {
            JUTSU_MENU_KEY.registerClickConsumer(() -> Minecraft.getInstance().setScreen(new JutsuScreen()));
        }
        // The jump key used to fire the base mod's own leap, while the addon registers a leap of its
        // own - the one with mastery, the gates' free launch and the cloaks. Two abilities, one key:
        // the addon's was only reachable from the jutsu menu, so pressing X trained nothing and the
        // row stayed at zero. Point the key at the addon's leap.
        if (LEAP_KEY != null) {
            LEAP_KEY.registerClickConsumer(() -> {
                if (Minecraft.getInstance().player != null) {
                    com.sekwah.narutomod.abilities.NarutoAbilities.triggerAbility(
                            new net.minecraft.resources.ResourceLocation("narutoaddon", "leap"));
                }
            });
        }
    }

    /**
     * Holding one jutsu key is not a technique: it is how every combo starts, and for the Byakugan
     * it is also how the far sight is held. The base handler treats an idle combo as a failed cast
     * and scolds the player with "combo not found" once the cast delay runs out; a lone digit is
     * dropped silently so a held key does not spam the action bar. The delay is respected exactly
     * as the base checks it, or a combo in progress would be cut after its first digit.
     *
     * <p>Only an <em>unmapped</em> digit is dropped. A single key is a real combo whenever the
     * layout assigns a technique to it - {@code 1} chakra charge, {@code 2} chakra fist,
     * {@code 3} water walk - and swallowing those here is why toggles on one key did nothing
     * while the same stance worked from the jutsu menu. A channeled technique never reaches this
     * method (the base handler takes the charging path for it), so the check also keeps the
     * original intent for plain keys with nothing behind them.</p>
     */
    @Inject(method = "checkNonCharging", at = @At("HEAD"), cancellable = true, remap = false)
    private static void narutoaddon$dropLoneDigit(CallbackInfo ci) {
        if (currentJutsuCombo <= 0L || currentJutsuCombo >= 10L) {
            return;
        }
        if (ticksSinceLastKey <= NarutoConfig.jutsuCastDelay) {
            return;
        }
        if (com.sekwah.narutomod.abilities.NarutoAbilities.getAbilityFromCombo(currentJutsuCombo) != null) {
            return;
        }
        resetJutsuCasting();
        ci.cancel();
    }

    /**
     * A held eye combo belongs to the far sight, not to the toggle.
     *
     * <p>The Byakugan is a toggle, so typing its combo and keeping the last key down used to switch
     * the eye - usually off, since the caster had just opened it - and the zoom it was meant to ask
     * for never happened. A tap still toggles; a hold past the cast delay leaves the eye exactly as
     * it is and hands the key to the lens.</p>
     */
    @Inject(method = "checkNonCharging", at = @At("HEAD"), cancellable = true, remap = false)
    private static void narutoaddon$holdEyeForFarsight(CallbackInfo ci) {
        if (ticksSinceLastKey <= NarutoConfig.jutsuCastDelay) {
            return;
        }
        if (currentJutsuCombo != ByakuganAbility.combo()) {
            return;
        }
        if (!narutoaddon$eyeOpen() || !narutoaddon$comboKeyHeld()) {
            return;
        }
        // Held, not tapped: the eye stays as it is and the key now drives the zoom.
        resetJutsuCasting();
        ci.cancel();
    }

    /**
     * The same gesture as the far sight, for the far eye's own settings: the Senrigan's combo held
     * past the cast delay does not toggle the eye off, it arms the settings screen, which opens on
     * release. Arm only while the eye is actually open, so the menu can never be reached without it.
     */
    @Inject(method = "checkNonCharging", at = @At("HEAD"), cancellable = true, remap = false)
    private static void narutoaddon$holdSenriganForMenu(CallbackInfo ci) {
        if (ticksSinceLastKey <= NarutoConfig.jutsuCastDelay) {
            return;
        }
        if (currentJutsuCombo != SenriganAbility.combo()) {
            return;
        }
        if (!narutoaddon$senriganOpen() || !narutoaddon$comboKeyHeld(SenriganAbility.combo())) {
            return;
        }
        resetJutsuCasting();
        SenriganMenuInput.arm();
        ci.cancel();
    }

    private static boolean narutoaddon$senriganOpen() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return data != null && SenriganAbility.isActive(data);
    }

    private static boolean narutoaddon$comboKeyHeld(long combo) {
        KeyMapping key = com.sekwah.narutoaddon.client.keybinds.NarutoKeyHandler
                .getJutsuKey((int) (combo % 10L));
        return key != null && key.isDown();
    }

    private static boolean narutoaddon$eyeOpen() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return data != null && ByakuganAbility.isActive(data);
    }

    private static boolean narutoaddon$comboKeyHeld() {
        return narutoaddon$comboKeyHeld(ByakuganAbility.combo());
    }
}
