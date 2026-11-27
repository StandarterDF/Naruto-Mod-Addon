package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * The stance half of a context combo: a technique collected on a shared combo may only start
 * while the eye or mode it belongs to is running.
 */
public final class ComboRequirement {

    private ComboRequirement() {
    }

    /** @return true when the technique needs no mode or the mode it needs is active. */
    public static boolean allows(Player player, INinjaData ninjaData, ResourceLocation abilityId) {
        ResourceLocation required = ComboGroup.requiredFor(abilityId);
        if (ComboGroup.isRunning(required, ninjaData)) {
            return true;
        }
        Ability ability = NarutoAbilities.byId(abilityId);
        Component technique = ability == null ? Component.empty()
                : Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW);
        // The eight gates are a count rather than a technique, so there is no ability to name as the
        // missing mode; they get their own line instead of a message with a blank in the middle.
        if (ComboGroup.EIGHT_GATES.equals(required)) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("jutsu.fail.eight_gates.required", technique)
                        .withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        // The beast's chakra is a family of cloaks rather than one registered technique, so no mode
        // ability can be named here and the generic line would read "requires  to be active". The
        // dedicated line already names the cloak family and is the same one the Tailed Beast Bomb
        // itself answers with.
        if (ComboGroup.BEAST_CHAKRA.equals(required)) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("jutsu.fail.tailed_ball.required", technique)
                        .withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        if (ComboGroup.NO_EYE.equals(required)) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("jutsu.fail.field_repair.eye", technique)
                        .withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        // The Six Paths eye requirement is synthetic (either Rinnegan or Tenseigan), so it cannot be
        // looked up as an ability and would otherwise render "requires  to be active".
        if (ComboGroup.SIX_PATHS_EYE.equals(required)) {
            if (player != null) {
                player.displayClientMessage(Component.translatable(
                        "jutsu.fail.six_paths.eye_required", technique).withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        Ability mode = NarutoAbilities.byId(required);
        Component modeName = mode == null ? Component.empty()
                : Component.translatable(mode.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW);
        MutableComponent message = Component.translatable("jutsu.fail.mode.required", technique, modeName)
                .withStyle(ChatFormatting.RED);
        if (player != null) {
            player.displayClientMessage(message, true);
        }
        return false;
    }
}