package com.sekwah.narutoaddon.capabilities.guidebook;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Live progression checklist for the ninja handbook.
 *
 * <p>The book stores only the rendered pages. Every status is recalculated from the reader's ninja
 * capability whenever the handbook is rebuilt, so boss milestones, learned nodes and scroll
 * knowledge never become stale data inside the item.</p>
 */
public final class GuidebookProgress {

    private static final List<String> BOSSES = List.of(
            "elder_guardian", "wither", "ender_dragon", "warden");
    private static final List<String> EYES = List.of(
            "sharingan", "byakugan", "rinnegan", "tenseigan", "dharma_eye", "senrigan");
    private static final List<String> MODES = List.of(
            "sage_mode", "perfect_cloak", "tailed_cloak", "chakra_cloak");

    private static final ResourceLocation RINNEGAN = ability("rinnegan");
    private static final ResourceLocation TENSEIGAN = ability("tenseigan");
    private static final ResourceLocation SIX_PATHS_MODE = ability("six_paths_mode");

    private GuidebookProgress() {
    }

    /** @return two checklist pages, or no pages when the reader has no ninja capability. */
    public static List<Component> pages(@Nullable INinjaData data) {
        if (data == null) {
            return List.of();
        }

        MutableComponent bossesAndEyes = title();
        bossesAndEyes.append(Component.literal("\n"))
                .append(section("naruto.guide.progress.bosses"))
                .append(Component.literal("\n"));
        for (String boss : BOSSES) {
            appendCheck(bossesAndEyes, Component.translatable("naruto.boss.milestone." + boss),
                    data.hasClaimedBossMilestone(boss));
        }
        bossesAndEyes.append(section("naruto.guide.progress.eyes"))
                .append(Component.literal("\n"));
        for (String eye : EYES) {
            appendCheck(bossesAndEyes, Component.translatable("narutoaddon:" + eye),
                    AbilityUnlocks.isUnlocked(data, ability(eye)));
        }

        MutableComponent modesAndSixPaths = title().append(Component.literal("\n"))
                .append(section("naruto.guide.progress.modes"))
                .append(Component.literal("\n"));
        for (String mode : MODES) {
            appendCheck(modesAndSixPaths, Component.translatable("narutoaddon:" + mode), modeReady(data, mode));
        }
        modesAndSixPaths.append(section("naruto.guide.progress.six_paths"))
                .append(Component.literal("\n"));
        appendCheck(modesAndSixPaths,
                Component.translatable("naruto.guide.progress.six_paths.eye"),
                AbilityUnlocks.isUnlocked(data, RINNEGAN) || AbilityUnlocks.isUnlocked(data, TENSEIGAN));
        appendCheck(modesAndSixPaths,
                Component.translatable("naruto.guide.progress.six_paths.node"),
                SkillTree.hasUnlock(data.getSkillData().getUnlocked(), "ability:six_paths_mode"));
        appendCheck(modesAndSixPaths,
                Component.translatable("naruto.guide.progress.six_paths.scroll"),
                AbilityUnlocks.hasScroll(data, SIX_PATHS_MODE));
        appendCheck(modesAndSixPaths,
                Component.translatable("naruto.guide.progress.six_paths.dragon"),
                data.hasClaimedBossMilestone("six_paths_dragon"));
        appendCheck(modesAndSixPaths,
                Component.translatable("naruto.guide.progress.six_paths.warden"),
                data.hasClaimedBossMilestone("warden_six_paths"));
        float ritualCost = ModeSynergyRules.sixPathsRitualCost(data);
        appendCheck(modesAndSixPaths,
                Component.translatable("naruto.guide.progress.six_paths.senin")
                        .append(Component.literal(" "))
                        .append(Component.translatable("naruto.guide.progress.value",
                                Math.max(0, (int) data.getSeninMana()), (int) ritualCost)),
                data.getSeninMana() >= ritualCost);

        return List.of(bossesAndEyes, modesAndSixPaths);
    }

    private static boolean modeReady(INinjaData data, String mode) {
        if (!AbilityUnlocks.isUnlocked(data, ability(mode))) {
            return false;
        }
        if ("chakra_cloak".equals(mode)) {
            return ProgressionRules.canActivateChakraCloak(data);
        }
        for (String milestone : ProgressionRules.requiredBossMilestones(mode)) {
            if (!data.hasClaimedBossMilestone(milestone)) {
                return false;
            }
        }
        return true;
    }

    private static void appendCheck(MutableComponent page, Component name, boolean complete) {
        page.append(status(complete)).append(Component.literal(" ")).append(name).append(Component.literal("\n"));
    }

    private static MutableComponent status(boolean complete) {
        return Component.translatable(complete
                ? "naruto.guide.progress.yes" : "naruto.guide.progress.no")
                .withStyle(complete ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private static MutableComponent title() {
        return Component.translatable("naruto.guide.progress.title").withStyle(ChatFormatting.BOLD);
    }

    private static MutableComponent section(String key) {
        return Component.translatable(key).withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD);
    }

    private static ResourceLocation ability(String path) {
        return new ResourceLocation("narutoaddon", path);
    }
}
