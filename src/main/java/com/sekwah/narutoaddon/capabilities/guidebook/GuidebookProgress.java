package com.sekwah.narutoaddon.capabilities.guidebook;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.ranks.NinjaRank;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Live progression checklist for the ninja handbook, the chapter called "The Shinobi's Path".
 *
 * <p>The book stores only the rendered pages. Every status is recalculated from the reader's ninja
 * capability whenever the handbook is rebuilt, so boss milestones, learned nodes and scroll
 * knowledge never become stale data inside the item.</p>
 *
 * <p>The pages are ordered the way a player meets them: the rank ladder first, then the boss
 * milestones that unlock most of the tree, then eyes, modes and the Six Paths ritual. A line is
 * never just a name - every row also says what it costs or what it opens, so the checklist reads as
 * instructions rather than as a list of nouns.</p>
 */
public final class GuidebookProgress {

    /** The four bosses that count for the rank ladder, the same set {@code NinjaRanks} uses. */
    private static final List<String> RANK_BOSSES = List.of(
            "elder_guardian", "wither", "ender_dragon", "warden");

    /** Boss milestones in the order they gate the tree, with the tree rows each one opens. */
    private static final List<String> GATE_BOSSES = List.of(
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

    /** @return the checklist pages, or no pages when the reader has no ninja capability. */
    public static List<Component> pages(@Nullable INinjaData data) {
        if (data == null) {
            return List.of();
        }
        return List.of(rankPage(data), bossPage(data), eyeAndModePage(data));
    }

    // ---------------------------------------------------------------------------------------------
    // Page 1: the rank ladder
    // ---------------------------------------------------------------------------------------------

    private static MutableComponent rankPage(INinjaData data) {
        int nodes = nodeCount(data);
        int bosses = rankBossCount(data);
        NinjaRank reached = highestRank(nodes, bosses);

        MutableComponent page = title().append(Component.literal("\n"))
                .append(Component.translatable("naruto.guide.progress.your_rank",
                                Component.translatable(reached.translationKey())
                                        .withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.GRAY))
                .append(Component.literal("\n"))
                .append(Component.translatable("naruto.guide.progress.rank_hint")
                        .withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal("\n\n"))
                .append(section("naruto.guide.progress.ranks"))
                .append(Component.literal("\n"));

        for (NinjaRank rank : NinjaRank.values()) {
            // The checklist shows the rank that has actually been earned, never the stored id: the
            // id is server side only and a promotion is one-way, while this row is a live read.
            appendCheck(page,
                    Component.translatable(rank.translationKey())
                            .append(Component.literal(" \u2014 "))
                            .append(rankRequirement(rank)),
                    rank.ordinal() <= reached.ordinal());
        }

        page.append(Component.literal("\n"))
                .append(Component.translatable("naruto.guide.progress.counters", nodes, bosses,
                                RANK_BOSSES.size())
                        .withStyle(ChatFormatting.DARK_GRAY));
        return page;
    }

    private static Component rankRequirement(NinjaRank rank) {
        if (rank.skillNodes() <= 0) {
            return Component.translatable("naruto.guide.progress.req_start")
                    .withStyle(ChatFormatting.GRAY);
        }
        if (rank.bossMilestones() <= 0) {
            return Component.translatable("naruto.guide.progress.req_nodes", rank.skillNodes())
                    .withStyle(ChatFormatting.GRAY);
        }
        return Component.translatable("naruto.guide.progress.req_both",
                        rank.skillNodes(), rank.bossMilestones())
                .withStyle(ChatFormatting.GRAY);
    }

    private static NinjaRank highestRank(int nodes, int bosses) {
        NinjaRank reached = NinjaRank.GENIN;
        for (NinjaRank rank : NinjaRank.values()) {
            if (rank.isReached(nodes, bosses)) {
                reached = rank;
            }
        }
        return reached;
    }

    private static int nodeCount(INinjaData data) {
        if (data.getSkillData() == null || data.getSkillData().getUnlocked() == null) {
            return 0;
        }
        return data.getSkillData().getUnlocked().size();
    }

    private static int rankBossCount(INinjaData data) {
        int count = 0;
        for (String boss : RANK_BOSSES) {
            if (data.hasClaimedBossMilestone(boss)) {
                count++;
            }
        }
        return count;
    }

    // ---------------------------------------------------------------------------------------------
    // Page 2: boss milestones and what each one opens
    // ---------------------------------------------------------------------------------------------

    private static MutableComponent bossPage(INinjaData data) {
        MutableComponent page = section("naruto.guide.progress.bosses");
        page.append(Component.literal("\n"))
                .append(Component.translatable("naruto.guide.progress.boss_hint")
                        .withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal("\n"));

        for (String boss : GATE_BOSSES) {
            appendCheck(page, Component.translatable("naruto.boss.milestone." + boss),
                    data.hasClaimedBossMilestone(boss));
            page.append(indent(Component.translatable("naruto.guide.progress.boss." + boss + ".opens")
                    .withStyle(ChatFormatting.DARK_GRAY)));
        }
        return page;
    }

    // ---------------------------------------------------------------------------------------------
    // Page 3: eyes, modes and the Six Paths ritual
    // ---------------------------------------------------------------------------------------------

    private static MutableComponent eyeAndModePage(INinjaData data) {
        MutableComponent page = section("naruto.guide.progress.eyes");
        page.append(Component.literal("\n"));
        for (String eye : EYES) {
            appendCheck(page, Component.translatable("narutoaddon:" + eye),
                    AbilityUnlocks.isUnlocked(data, ability(eye)));
        }

        page.append(Component.literal("\n"))
                .append(section("naruto.guide.progress.modes"))
                .append(Component.literal("\n"));
        for (String mode : MODES) {
            appendCheck(page, Component.translatable("narutoaddon:" + mode), modeReady(data, mode));
        }

        page.append(Component.literal("\n"))
                .append(section("naruto.guide.progress.six_paths"))
                .append(Component.literal("\n"))
                .append(Component.translatable("naruto.guide.progress.six_paths.hint")
                        .withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal("\n"));
        appendCheck(page,
                Component.translatable("naruto.guide.progress.six_paths.eye"),
                AbilityUnlocks.isUnlocked(data, RINNEGAN) || AbilityUnlocks.isUnlocked(data, TENSEIGAN));
        appendCheck(page,
                Component.translatable("naruto.guide.progress.six_paths.node"),
                SkillTree.hasUnlock(data.getSkillData().getUnlocked(), "ability:six_paths_mode"));
        appendCheck(page,
                Component.translatable("naruto.guide.progress.six_paths.scroll"),
                AbilityUnlocks.hasScroll(data, SIX_PATHS_MODE));
        // The dragon and the warden are claimed twice: once as a rank milestone and once as the
        // Six Paths ritual step, so the ritual rows read the same two bosses under their own ids.
        appendCheck(page,
                Component.translatable("naruto.guide.progress.six_paths.dragon"),
                data.hasClaimedBossMilestone("six_paths_dragon"));
        appendCheck(page,
                Component.translatable("naruto.guide.progress.six_paths.warden"),
                data.hasClaimedBossMilestone("warden_six_paths"));
        float ritualCost = ModeSynergyRules.sixPathsRitualCost(data);
        appendCheck(page,
                Component.translatable("naruto.guide.progress.six_paths.senin")
                        .append(Component.literal(" "))
                        .append(Component.translatable("naruto.guide.progress.value",
                                Math.max(0, (int) data.getSeninMana()), (int) ritualCost)),
                data.getSeninMana() >= ritualCost);
        return page;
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

    // ---------------------------------------------------------------------------------------------
    // Shared row rendering
    // ---------------------------------------------------------------------------------------------

    private static void appendCheck(MutableComponent page, Component name, boolean complete) {
        page.append(status(complete)).append(Component.literal(" ")).append(name).append(Component.literal("\n"));
    }

    /** Second line of a checklist row, aligned under the name rather than under the tick. */
    private static MutableComponent indent(Component text) {
        return Component.literal("    ").append(text).append(Component.literal("\n"));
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
