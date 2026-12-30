package com.sekwah.narutoaddon.bridge;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.CastGate;
import com.sekwah.narutoaddon.abilities.ModeBus;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.abilities.jutsus.AbstractDojutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.capabilities.AddonNinjaData;
import com.sekwah.narutoaddon.events.ByakuganEvents;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.narutoaddon.util.FrogState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Re-applies the addon's toggle entry gates on the base mod's combo-key path.
 *
 * <p>The base mod's {@code ServerAbilityActivatePacket} (combo keys 1..3) only adds/removes the
 * ability in {@code ToggleAbilityData} and never runs {@code handleCost}, {@code canStartToggle} or
 * the unlock/disabled/seal/cloak gates. This helper repeats exactly the same chain that
 * {@code com.sekwah.narutoaddon.network.c2s.ServerAbilityActivatePacket}'s handler runs (the frog,
 * genjutsu, combo, unlock, disabled, eye, Six Paths, tenketsu and cloak gates, then the toggle-on
 * branch with {@code canStartToggle}, the eye hand-off and {@code ModeBus.closeOthers}), in the same
 * order and with the same messages, so a toggle started through combo keys is subject to the same
 * rules as one started through the jutsu menu.</p>
 */
public final class ToggleGate {

    private ToggleGate() {
    }

    /**
     * @return {@code true} when the toggle may start (and the dojutsu switch / mode close have been
     *         applied); {@code false} when a gate refused it (the player has already been told why).
     */
    public static boolean tryStart(Player player, AddonNinjaData ninjaData, Ability ability) {
        // The proxy is what lives in the base registry; resolve it from the delegate.
        AbilityProxy proxyAbility = AbilityProxy.getProxy(ability);
        ResourceLocation abilityId = null;
        if (proxyAbility != null) {
            abilityId = com.sekwah.narutomod.registries.NarutoRegistries.ABILITIES.getResourceKey(proxyAbility)
                    .map(ResourceKey::location).orElse(null);
        }

        // 0. A body worn as a toad has no hands for seals, and a mind held by an illusion cannot draw
        // on its chakra. Both are checked by the jutsu menu's packet; the base's combo road never
        // looked at either, so a frog or an illusioned caster could still switch stances on.
        if (FrogState.isFrog(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.frog")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (GenjutsuEvents.isUnderGenjutsu(player)
                && !"KaiAbility".equals(ability.getClass().getSimpleName())) {
            player.displayClientMessage(Component.translatable("jutsu.fail.genjutsu.held")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        // 1. Unlock gate (matches the packet's AbilityUnlocks.isUnlocked check).
        if (!AbilityUnlocks.isUnlocked(ninjaData, abilityId)) {
            String failKey = AbilityUnlocks.isScrollOnly(abilityId)
                    ? "jutsu.fail.scroll_required" : "jutsu.fail.notunlocked";
            player.displayClientMessage(Component.translatable(failKey,
                    Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // 2. Disabled in the jutsu menu (matches the packet's isAbilityDisabled check).
        if (ninjaData.isAbilityDisabled(abilityId)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.techdisabled",
                    Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // 3. Body/stage gates (matches the packet's ModeSynergyRules.gatesAllowToggle check),
        // waived when closing an already running toggle.
        boolean closesRunningToggle = ability.activationType() == Ability.ActivationType.TOGGLE
                && abilityId != null
                && ToggleState.isActive(ninjaData, abilityId);
        if (!closesRunningToggle && !ModeSynergyRules.gatesAllowToggle(ninjaData, abilityId)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.gates.body",
                    Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // 3a. Context combo's arm (matches the packet's ComboRequirement.allows check): a shared
        // combination only means the technique of
        // the eye or mode that is running, never the other branch's arm.
        if (!closesRunningToggle && !CastGate.comboAllows(player, ninjaData, abilityId)) {
            return false;
        }
        // 3b. The Six Paths mode supersedes the eye (matches the addon packet's check): the eye's
        // own arts may not start while the mode is up, but switching one of them off is still let through.
        if (!closesRunningToggle && !CastGate.sixPathsAllows(player, ninjaData, ability)) {
            return false;
        }
        if (ByakuganEvents.isSealed(player) && !closesRunningToggle) {
            player.displayClientMessage(Component.translatable("jutsu.fail.tenketsu")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // 4. Chakra cloak (matches the packet's ChakraCloakAbility.leavesRoomFor check), waived
        // when closing an already running toggle.
        if (!ChakraCloakAbility.leavesRoomFor(player, ability) && !closesRunningToggle) {
            player.displayClientMessage(Component.translatable("jutsu.fail.chakra_cloak.locked",
                    Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // 5. Toggle entry price / stance rules (matches the packet's ability.canStartToggle call).
        if (!ability.canStartToggle(player, ninjaData)) {
            return false;
        }
        // Success: eye hand-off and single-mode enforcement (matches the packet's switchFrom and
        // ModeBus.closeOthers calls).
        if (ability instanceof AbstractDojutsuAbility eye) {
            eye.switchFrom(player, ninjaData);
        }
        ModeBus.closeOthers(player, ninjaData, abilityId);
        // Same auxiliary arbitration as the jutsu menu: one line at a time, with the flame stage
        // keeping the ribs under it. Retoggle is handled before tryStart is called, so a stage
        // change is never mistaken for a fresh stance here.
        ModeSynergyRules.closeConflictingAux(player, ninjaData, abilityId);
        // The jutsu menu path credits the cast too (the packet's toggle-on branch records mastery);
        // without this
        // a stance switched on with the combo keys would earn no mastery for it.
        ability.recordMastery(player, ninjaData);
        if (player instanceof ServerPlayer serverPlayer) {
            NarutoAdvancements.onToggleActivated(serverPlayer, ability, abilityId);
        }
        return true;
    }
}
