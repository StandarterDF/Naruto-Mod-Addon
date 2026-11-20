package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.util.FrogState;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * The rules every addon technique follows before it may start, wherever the request came from.
 *
 * <p>Cast requests reach the server by two different roads: the addon's own packets (the jutsu
 * menu) and the base mod's packets (a key combo, which the base resolves and casts through
 * {@code AbilityProxy}). The second road used to skip the addon's checks entirely, so the same
 * technique could be refused in the menu and cast anyway by its keys, or - worse - refused in one
 * place with a message that the other place never produced. This helper is called from both.</p>
 */
public final class CastGate {

    /** Persistent-data key of the last refusal, so a per-tick channel cannot flood the action bar. */
    private static final String DENIED_AT = "narutoaddon:cast_denied_at";

    /** How long between two refusal messages, in ticks. */
    private static final int MESSAGE_COOLDOWN = 20;

    private CastGate() {
    }

    /**
     * @return true when the technique may start. A refusal always tells the player why, at most once
     *         per second.
     */
    public static boolean allows(Player player, INinjaData ninjaData, Ability ability) {
        if (player == null || ninjaData == null || ability == null) {
            return true;
        }
        if (FrogState.isFrog(ninjaData)) {
            return deny(player, Component.translatable("jutsu.fail.frog"));
        }
        // A mind held by an illusion cannot draw on its chakra, except to break the illusion.
        if (GenjutsuEvents.isUnderGenjutsu(player)
                && !"KaiAbility".equals(ability.getClass().getSimpleName())) {
            return deny(player, Component.translatable("jutsu.fail.genjutsu.held"));
        }
        ResourceLocation id = NarutoRegistries.ABILITIES.getKey(ability);
        if (id == null) {
            return true;
        }
        if (ninjaData.isAbilityDisabled(id)) {
            return deny(player, Component.translatable("jutsu.fail.techdisabled",
                    Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)));
        }
        if (!AbilityUnlocks.isUnlocked(ninjaData, id)) {
            return deny(player, Component.translatable("jutsu.fail.notunlocked",
                    Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)));
        }
        // A branch technique runs on its eye. This is the road the key combos take (the base mod
        // casts through the proxy), so without the check here a closed eye only stopped the menu
        // and every learned technique still worked from the keys.
        if (!EyeRequirement.eyeIsOpen(ninjaData, id)) {
            return deny(player, EyeRequirement.refusalMessage(ninjaData, id));
        }
        return true;
    }

    /**
     * The cloak's rule, asked only where a technique <em>starts</em>: a full-body shell of chakra has
     * no room to shape another technique, but a stance that is already running is not a new technique
     * and must not be refused by its own upkeep.
     *
     * <p>It lives here, next to the rest of the shared rules, because the addon's own menus checked
     * it while the base mod's combo road did not: a cloak kept a caster from casting from the jutsu
     * menu and let every key combo through.</p>
     */
    public static boolean cloakAllows(Player player, INinjaData ninjaData, Ability ability) {
        if (com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility.leavesRoomFor(player, ability)) {
            return true;
        }
        return deny(player, Component.translatable("jutsu.fail.chakra_cloak.locked",
                Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.RED));
    }

    /**
     * The Byakugan tenketsu seal: a closed palm shuts the caster's channels, so no technique may
     * start while it lasts. Asked only where a cast starts - a stance or hold that is already
     * running is let go normally, which is what keeps a sealed caster from being trapped in one.
     */
    public static boolean sealAllows(Player player, Ability ability) {
        if (!com.sekwah.narutoaddon.events.ByakuganEvents.isSealed(player)) {
            return true;
        }
        return deny(player, Component.translatable("jutsu.fail.tenketsu").withStyle(ChatFormatting.RED));
    }

    /**
     * The stance half of a context combo: a technique collected on a shared combo may only start
     * while the eye or mode it belongs to is running. The addon's own menus check it; the base
     * mod's combo road used to skip it, so the arm of another branch could be started from a shared
     * combination as long as it was learned.
     */
    public static boolean comboAllows(Player player, INinjaData ninjaData, ResourceLocation abilityId) {
        return com.sekwah.narutoaddon.abilities.ComboRequirement.allows(player, ninjaData, abilityId);
    }

    private static boolean deny(Player player, Component message) {
        long now = player.level().getGameTime();
        long last = player.getPersistentData().getLong(DENIED_AT);
        if (now - last >= MESSAGE_COOLDOWN) {
            player.getPersistentData().putLong(DENIED_AT, now);
            player.displayClientMessage(message.copy().withStyle(ChatFormatting.RED), true);
        }
        return false;
    }
}
