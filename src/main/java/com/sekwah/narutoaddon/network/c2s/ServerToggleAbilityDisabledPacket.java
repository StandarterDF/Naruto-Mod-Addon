package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ComboGroup;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.jutsus.HengeJutsuAbility;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.AddonDataSync;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraftforge.network.NetworkEvent;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Supplier;

/**
 * Switches one technique off, or back on, from the jutsu menu.
 *
 * <p>The menu only asks; the server decides. A technique that has not been learned yet cannot be
 * switched off (there is nothing to switch off), and switching one off while it is running ends it
 * rather than leaving a stance burning chakra in the background. The disabled set lives in the
 * player's data (see {@code DisabledAbilityData}), so both cast packets can refuse a technique the
 * menu has put aside.</p>
 */
public class ServerToggleAbilityDisabledPacket {

    private final ResourceLocation ability;
    private final boolean disabled;

    public ServerToggleAbilityDisabledPacket(ResourceLocation ability, boolean disabled) {
        this.ability = ability;
        this.disabled = disabled;
    }

    public static void encode(ServerToggleAbilityDisabledPacket msg, FriendlyByteBuf outBuffer) {
        outBuffer.writeResourceLocation(msg.ability);
        outBuffer.writeBoolean(msg.disabled);
    }

    public static ServerToggleAbilityDisabledPacket decode(FriendlyByteBuf inBuffer) {
        return new ServerToggleAbilityDisabledPacket(inBuffer.readResourceLocation(), inBuffer.readBoolean());
    }

    public static class Handler {
        public static void handle(ServerToggleAbilityDisabledPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                final ServerPlayer player = ctx.get().getSender();
                if (player == null || player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR) {
                    return;
                }
                player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
                    Ability ability = NarutoAbilities.byId(msg.ability);
                    if (ability == null) {
                        return;
                    }
                    // Any learned technique can be put aside from the menu, including one-shot
                    // casts like a fireball. A menu button (the supply chest) is clickable but
                    // has no cast to block.
                    if (!ability.canBeDisabledFromMenu()) {
                        return;
                    }
                    // One menu row stands for a whole combo group (tap, shift, hold), so the switch
                    // has to cover every arm: disabling only the arm named on the row left the
                    // technique castable with another modifier, which read as "this one does not
                    // switch off". A plain technique is simply a group of one.
                    List<ResourceLocation> targets = switchTargets(msg.ability);
                    if (msg.disabled && !anyUnlocked(ninjaData, targets)) {
                        return;
                    }
                    boolean changed = false;
                    for (ResourceLocation target : targets) {
                        Ability targetAbility = NarutoAbilities.byId(target);
                        if (targetAbility == null || !targetAbility.canBeDisabledFromMenu()) {
                            continue;
                        }
                        boolean before = ninjaData.getDisabledAbilityData().contains(target);
                        if (before == msg.disabled) {
                            continue;
                        }
                        ninjaData.getDisabledAbilityData().setDisabled(target, msg.disabled);
                        changed = true;
                        if (msg.disabled) {
                            stopRunning(player, ninjaData, targetAbility, target);
                        }
                    }
                    if (changed) {
                        AddonDataSync.send(player);
                    }
                });
            });
            ctx.get().setPacketHandled(true);
        }

        /**
         * The techniques one switch covers: the whole combo group the row stands for, or the
         * technique itself when it is cast by a combo of its own.
         */
        private static List<ResourceLocation> switchTargets(ResourceLocation abilityId) {
            ComboGroup.Group group = ComboGroup.groupOf(abilityId);
            if (group == null) {
                return List.of(abilityId);
            }
            // A group can name the same technique in two slots (rotation is both the tap and the
            // hold), and a switch needs each arm once. Empty slots carry no technique at all.
            LinkedHashSet<ResourceLocation> targets = new LinkedHashSet<>(3);
            targets.add(group.click());
            targets.add(group.shift());
            targets.add(group.hold());
            targets.remove(null);
            return List.copyOf(targets);
        }

        private static boolean anyUnlocked(INinjaData ninjaData, List<ResourceLocation> targets) {
            for (ResourceLocation target : targets) {
                if (AbilityUnlocks.isUnlocked(ninjaData, target)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * A technique that is switched off mid-cast should stop, not keep draining chakra from behind
         * a greyed-out row. Stances are ended through the normal path so their cleanup still runs.
         */
        private static void stopRunning(ServerPlayer player, INinjaData ninjaData, Ability ability,
                                        ResourceLocation abilityId) {
            if (ToggleState.isActive(ninjaData, abilityId)) {
                // Ends the stance once (its own cleanup runs there) and clears it from both toggle
                // sets. Removing only the addon set used to leave a stance switched on with its key
                // running in the base set, so the row looked off while the chakra kept burning.
                ToggleState.deactivate(player, ninjaData, ability);
            }
            if (holdsChannel(ninjaData, abilityId)) {
                // The technique was switched off from the menu, not released by its caster.
                ChannelEnd.end(player, ninjaData);
            }
            if (ComboGroup.sameId(HengeJutsuAbility.ID, abilityId)) {
                // Henge is an instant cast that keeps a disguise up for a minute, so switching the
                // row off has to take the face off now instead of leaving the morph until it times
                // out (or, worse, until the player casts it again to drop it).
                HengeJutsuAbility.clear(player, ninjaData);
            }
        }

        /**
         * Whether the channel running right now is the one the switch just took away.
         *
         * <p>The addon's own hold stores the exact arm that was held. The base's key handler, however,
         * channels one shared carrier for every combo group, so a bare carrier says nothing about
         * which group started it. In that case the carrier belongs to the disabled row only when the
         * row's group is the one whose eye or mode is up - the same group a hold would pick now.
         * Otherwise it is another mode's hold on the same combo and is left alone.</p>
         */
        private static boolean holdsChannel(INinjaData ninjaData, ResourceLocation abilityId) {
            ResourceLocation current = ninjaData.getCurrentlyChanneledAbility();
            if (current == null || abilityId == null) {
                return false;
            }
            if (ComboGroup.sameId(current, abilityId)) {
                return true;
            }
            if (!ComboGroup.isCarrier(current)) {
                return false;
            }
            ComboGroup.Group group = ComboGroup.groupOf(abilityId);
            if (group == null) {
                return false;
            }
            return group.equals(ComboGroup.runningGroupFor(group.combo(), ninjaData));
        }
    }
}
