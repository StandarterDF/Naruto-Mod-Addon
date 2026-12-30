package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.FrogState;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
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
        if (FrogState.isFrog(ninjaData)
                && !(ability instanceof com.sekwah.narutoaddon.abilities.utility.LeapAbility)) {
            // A frog has no hands for seals: every sealed technique and stance is refused. The leap
            // is the only exception - it needs legs - and the waiver covers that refusal alone. The
            // checks below still run, so a disabled, unlearned or illusion-held leap is refused on
            // this road exactly as it is on the addon's own packets, and a frog still pays for the
            // leap in LeapAbility#handleCost.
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
            return deny(player, missingUnlockMessage(ninjaData, id, ability));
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

    /**
     * The Six Paths mode supersedes the late eye that opened it: while the ritual holds, the own
     * techniques of that eye - the Rinnegan's or the Tenseigan's - may not start.
     *
     * <p>Both branches share the same base combos, so with the eye still open (it has to be - the
     * mode is held by it) a key press could shape an eye technique instead of the mode's own. The
     * menu already hides the eye's section while the mode runs; this is the server half, asked on
     * every cast road so a hidden row is also a refused cast.</p>
     *
     * <p>The mode itself is exempt: its row is how the caster leaves it. Closing a stance that is
     * already running is never asked here - the callers waive it, so nobody is trapped inside one.</p>
     */
    public static boolean sixPathsAllows(Player player, INinjaData ninjaData, Ability ability) {
        if (player == null || ninjaData == null || ability == null) {
            return true;
        }
        ResourceLocation id = NarutoRegistries.ABILITIES.getKey(ability);
        if (id == null || "six_paths_mode".equals(id.getPath())) {
            return true;
        }
        if (!ToggleState.isActive(ninjaData,
                com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility.ID)) {
            return true;
        }
        ResourceLocation required = ComboGroup.requiredFor(id);
        if (required == null) {
            return true;
        }
        String requiredPath = required.getPath();
        if (!"rinnegan".equals(requiredPath) && !"tenseigan".equals(requiredPath)) {
            return true;
        }
        return deny(player, Component.translatable("jutsu.fail.rinnegan.six_paths",
                Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)));
    }

    /**
     * The message for a technique the caster has not learned. When the node itself is learned but a
     * cross-technique base is not, name the base instead of telling the caster to learn the same node
     * again: the tree node alone is not enough for those techniques.
     */
    public static MutableComponent missingUnlockMessage(INinjaData ninjaData, ResourceLocation id, Ability ability) {
        MutableComponent technique = Component.translatable(ability.getTranslationKey(ninjaData))
                .withStyle(ChatFormatting.YELLOW);
        // Scroll-only techniques have no node at all: telling the caster to unlock them in the tree
        // sends them looking for a row that does not exist. Point at the scroll instead.
        if (AbilityUnlocks.isScrollOnly(id)) {
            return Component.translatable("jutsu.fail.scroll_required", technique);
        }
        boolean nodeLearned = SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(),
                AbilityUnlocks.unlockKey(id));
        if (nodeLearned) {
            for (String base : AbilityUnlocks.baseRequirements(AbilityUnlocks.unlockKey(id))) {
                String path = base.startsWith("ability:") ? base.substring("ability:".length()) : base;
                ResourceLocation baseId = new ResourceLocation("narutoaddon", path);
                if (!AbilityUnlocks.isUnlocked(ninjaData, baseId)) {
                    Skill baseNode = SkillTree.byUnlock("ability:" + path);
                    Component baseName = baseNode != null
                            ? Component.translatable(baseNode.nameKey())
                            : Component.translatable("narutoaddon:" + path);
                    return Component.translatable("naruto.skill.fail.base_required", baseName);
                }
            }
        }
        return Component.translatable("jutsu.fail.notunlocked", technique);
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
