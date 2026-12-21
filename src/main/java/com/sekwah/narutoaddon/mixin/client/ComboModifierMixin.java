package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ComboGroup;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerAbilityActivatePacket;
import com.sekwah.narutoaddon.network.c2s.ServerAbilityChannelPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Turns the base mod's single-ability combos into modifier groups.
 *
 * <p>The base key handler resolves one ability per combo and then either casts it (a tap) or drives
 * a channel (held key). The addon registers one channeled carrier per group, so the handler always
 * comes here; the actual technique is chosen by the modifier: plain press, shift held, or the last
 * key kept down.</p>
 *
 * <p>A press that cannot pick a technique is answered instead of ignored: a bought shift arm must
 * not swallow its combo, and an empty slot must not look like a broken key. See
 * {@link ComboGroup#resolveForCast} for the order the arm is chosen in.</p>
 */
@Mixin(com.sekwah.narutomod.abilities.NarutoAbilities.class)
public class ComboModifierMixin {

    /** The arm the current hold started, so the release can always stop it even if the eye closed. */
    private static ResourceLocation narutoaddon$holdArm;

    /** A Shift-held lone channel that was turned into a ShiftCast press; its release is swallowed. */
    private static boolean narutoaddon$shiftedLoneHold;

    /** A tap that the base handler resolved before the hold threshold: click or shift technique. */
    @Inject(method = "triggerAbility(J)Z", at = @At("HEAD"), cancellable = true, remap = false)
    private static void narutoaddon$trigger(long combo, CallbackInfoReturnable<Boolean> ci) {
        if (ComboGroup.byCombo(combo) == null) {
            // A lone-combo stance with a shift reading (the curse seal) normally travels in the base
            // packet, which has no modifier field. Its Shift press goes through the addon packet
            // instead, so the server closes the stance on the key the player actually held.
            if (narutoaddon$shiftClosesLoneStance(combo) || narutoaddon$shiftedLoneCast(combo)) {
                ci.setReturnValue(true);
                return;
            }
            // A silent lone instant (Chakra Seal Bomb) must travel through the addon packet:
            // the base packet fires the default jutsu-casting game event regardless of noiseRadius.
            ResourceLocation silentId = com.sekwah.narutomod.abilities.NarutoAbilities.COMBO_MAP.get(combo);
            Ability silentAbility = silentId == null ? null : NarutoAbilities.byId(silentId);
            if (silentAbility != null
                    && silentAbility.activationType() == Ability.ActivationType.INSTANT
                    && silentAbility.noiseRadius() == 0) {
                PacketHandler.sendToServer(new ServerAbilityActivatePacket(silentId, false));
                ci.setReturnValue(true);
            }
            return;
        }
        ResourceLocation id = resolveOrFallback(combo, modifier());
        if (id != null) {
            sendTap(id, modifier() == ComboGroup.Modifier.SHIFT);
        } else {
            noArm();
        }
        ci.setReturnValue(true);
    }

    /** Hold start, hold release and the tap that never became a hold all arrive here. */
    @Inject(method = "handleCharging(JLcom/sekwah/narutomod/network/c2s/ServerAbilityChannelPacket$ChannelStatus;)Z",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void narutoaddon$channel(long combo,
                                            com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket.ChannelStatus status,
                                            CallbackInfoReturnable<Boolean> ci) {
        if (ComboGroup.byCombo(combo) == null) {
            // A lone channeled technique (genjutsu and similar) normally travels in the base
            // packet, whose MIN_ACTIVATE branch prints the generic "you stopped holding" without
            // asking logInChat(). Route a technique that opted out of that line through the
            // addon packet instead: it checks logInChat() and keeps the technique's own message
            // (genjutsu names the mind it took) as the only one on the action bar.
            ResourceLocation loneId = com.sekwah.narutomod.abilities.NarutoAbilities.COMBO_MAP.get(combo);
            Ability loneAbility = loneId == null ? null : NarutoAbilities.byId(loneId);
            if (loneAbility != null
                    && loneAbility.activationType() == Ability.ActivationType.CHANNELED) {
                // A Shift+combo press of a channeled technique with a shift reading (Impure
                // Resurrection's force recall) is a one-shot activate, not a hold: send it with
                // the modifier and swallow the following release.
                boolean shift = Minecraft.getInstance().player != null
                        && Minecraft.getInstance().player.isShiftKeyDown();
                if (status == com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket.ChannelStatus.STOP) {
                    if (narutoaddon$shiftedLoneHold) {
                        narutoaddon$shiftedLoneHold = false;
                        ci.setReturnValue(true);
                        return;
                    }
                } else {
                    if (shift && loneAbility instanceof Ability.ShiftCast) {
                        PacketHandler.sendToServer(new ServerAbilityActivatePacket(loneId, true));
                        narutoaddon$shiftedLoneHold =
                                status == com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket.ChannelStatus.START;
                        ci.setReturnValue(true);
                        return;
                    }
                    // A normal press must never inherit a stale Shift hold flag (e.g. after a
                    // logout that skipped the release), or its STOP would be swallowed.
                    narutoaddon$shiftedLoneHold = false;
                }
                if (!loneAbility.logInChat()) {
                    PacketHandler.sendToServer(new ServerAbilityChannelPacket(loneId,
                            ServerAbilityChannelPacket.ChannelStatus.valueOf(status.name())));
                    ci.setReturnValue(true);
                }
            }
            return;
        }
        switch (status) {
            case START -> {
                ResourceLocation id = ComboGroup.resolveForCast(combo, ComboGroup.Modifier.HOLD, data());
                if (id != null && isChanneled(id)) {
                    narutoaddon$holdArm = id;
                    PacketHandler.sendToServer(new ServerAbilityChannelPacket(id,
                            ServerAbilityChannelPacket.ChannelStatus.START));
                } else if (id != null) {
                    // A held technique that is not a channel (the final will) is a toggle: the hold
                    // switches it on, and the release below leaves it running. A HoldRelease stance is
                    // kept back so the caster can aim while the keys are down; START remembers it and
                    // STOP casts it.
                    if (isHoldRelease(id)) {
                        narutoaddon$holdArm = id;
                    } else {
                        PacketHandler.sendToServer(new ServerAbilityActivatePacket(id));
                    }
                } else {
                    noArm();
                }
            }
            case STOP -> {
                // Always release the arm the hold actually started. Re-resolving here lost the
                // release when the eye closed mid-hold and left the channel running for good.
                ResourceLocation id = narutoaddon$holdArm;
                narutoaddon$holdArm = null;
                if (id == null) {
                    id = ComboGroup.resolveForCast(combo, ComboGroup.Modifier.HOLD, data());
                }
                if (id != null) {
                    if (isHoldRelease(id)) {
                        PacketHandler.sendToServer(new ServerAbilityActivatePacket(id));
                    } else {
                        PacketHandler.sendToServer(new ServerAbilityChannelPacket(id,
                                ServerAbilityChannelPacket.ChannelStatus.STOP));
                    }
                }
            }
            case MIN_ACTIVATE -> {
                // A short hold on a HoldRelease arm must not leave it armed for the release, or the
                // same press would cast both the click technique and the stance.
                if (narutoaddon$holdArm != null && isHoldRelease(narutoaddon$holdArm)) {
                    narutoaddon$holdArm = null;
                }
                ResourceLocation id = resolveOrFallback(combo, modifier());
                if (id != null) {
                    sendTap(id, modifier() == ComboGroup.Modifier.SHIFT);
                } else {
                    noArm();
                }
            }
        }
        ci.setReturnValue(true);
    }

    /**
     * Sends a tap. An instant or toggle technique goes through the activate packet; a channeled one
     * has no instant form at all, so it is sent as a below-minimum channel instead - otherwise the
     * server silently ignored the cast and the technique did nothing.
     */
    private static void sendTap(ResourceLocation id, boolean shift) {
        if (isChanneled(id)) {
            PacketHandler.sendToServer(new ServerAbilityChannelPacket(id,
                    ServerAbilityChannelPacket.ChannelStatus.MIN_ACTIVATE));
        } else {
            PacketHandler.sendToServer(new ServerAbilityActivatePacket(id, shift));
        }
    }

    /**
     * A combo that has no technique for the way it was pressed (the eye running has an empty slot)
     * is said out loud. A learned arm that is not available yet still travels to the server, which
     * answers with the exact technique to unlock or the eye to open.
     */
    private static void noArm() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.translatable("jutsu.fail.combo.noarm").withStyle(ChatFormatting.RED), true);
        }
    }

    private static ComboGroup.Modifier modifier() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.player.isShiftKeyDown()
                ? ComboGroup.Modifier.SHIFT
                : ComboGroup.Modifier.CLICK;
    }

    /**
     * Whether this tap is Shift on a lone ShiftCast technique (Impure Resurrection's force recall
     * is normally channeled, so this only covers a stray non-channeled tap path).
     */
    private static boolean narutoaddon$shiftedLoneCast(long combo) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.isShiftKeyDown()) {
            return false;
        }
        ResourceLocation id = com.sekwah.narutomod.abilities.NarutoAbilities.COMBO_MAP.get(combo);
        Ability ability = id == null ? null : NarutoAbilities.byId(id);
        if (ability instanceof Ability.ShiftCast && ability.activationType() == Ability.ActivationType.CHANNELED) {
            PacketHandler.sendToServer(new ServerAbilityActivatePacket(id, true));
            return true;
        }
        return false;
    }

    /**
     * Whether this press is Shift on a lone-combo stance that closes with it (the curse seal). Such a
     * press is sent through the addon's own activate packet, which carries the modifier, and reported
     * as handled so the base packet does not cast it a second time. The server stays the authority on
     * whether the stance was running: a Shift press while it is off simply opens it, as before.
     */
    private static boolean narutoaddon$shiftClosesLoneStance(long combo) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.isShiftKeyDown()) {
            return false;
        }
        ResourceLocation id = com.sekwah.narutomod.abilities.NarutoAbilities.COMBO_MAP.get(combo);
        if (id == null || !(NarutoAbilities.byId(id) instanceof Ability.ShiftCloses)) {
            return false;
        }
        PacketHandler.sendToServer(new ServerAbilityActivatePacket(id, true));
        return true;
    }

    /**
     * Shift is a modifier for alternate arms, not a lock; a combo without a shift arm falls back to
     * its click arm so sneaking does not disable techniques.
     */
    private static ResourceLocation resolveOrFallback(long combo, ComboGroup.Modifier modifier) {
        INinjaData data = data();
        ResourceLocation id = ComboGroup.resolveForCast(combo, modifier, data);
        if (id == null && modifier == ComboGroup.Modifier.SHIFT) {
            id = ComboGroup.resolveForCast(combo, ComboGroup.Modifier.CLICK, data);
        }
        return id;
    }

    private static com.sekwah.narutoaddon.capabilities.INinjaData data() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null ? null
                : minecraft.player.getCapability(
                        com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA)
                        .orElse(null);
    }

    private static boolean isChanneled(ResourceLocation id) {
        Ability ability = NarutoAbilities.byId(id);
        return ability != null && ability.activationType() == Ability.ActivationType.CHANNELED;
    }

    /** A stance that starts when the hold is let go rather than when it begins. */
    private static boolean isHoldRelease(ResourceLocation id) {
        Ability ability = NarutoAbilities.byId(id);
        return ability instanceof Ability.HoldRelease;
    }
}
