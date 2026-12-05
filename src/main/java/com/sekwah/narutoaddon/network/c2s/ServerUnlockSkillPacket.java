package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.skills.SkillBranchTiers;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.JutsuScrollItem;
import com.sekwah.narutoaddon.item.NinjaHandbook;
import com.sekwah.narutoaddon.network.AddonDataSync;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Buy one node of the skill tree with skill points. The server is the only one that ever spends
 * points or writes a node down; the screen just asks, and a node it should not have asked for is
 * simply refused here.
 */
public class ServerUnlockSkillPacket {

    private final String skill;

    public ServerUnlockSkillPacket(String skill) {
        this.skill = skill;
    }

    public static void encode(ServerUnlockSkillPacket msg, FriendlyByteBuf outBuffer) {
        outBuffer.writeUtf(msg.skill);
    }

    public static ServerUnlockSkillPacket decode(FriendlyByteBuf inBuffer) {
        return new ServerUnlockSkillPacket(inBuffer.readUtf());
    }

    public static class Handler {
        public static void handle(ServerUnlockSkillPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) {
                    return;
                }
                player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
                    Skill skill = SkillTree.byPath(msg.skill);
                    if (skill == null) {
                        return;
                    }
                    if (!ninjaData.isNinjaModeEnabled()) {
                        player.displayClientMessage(Component.translatable("jutsu.not_a_ninja")
                                .withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    if (SkillTree.isUnlocked(ninjaData.getSkillData().getUnlocked(), skill)) {
                        return;
                    }
                    if (!AbilityUnlocks.canPurchaseUnlock(skill, ninjaData)) {
                        AbilityUnlocks.PurchaseBlockReason blockReason =
                                AbilityUnlocks.purchaseBlockReason(skill, ninjaData);
                        if (blockReason == null) {
                            return;
                        }
                        switch (blockReason) {
                            case BRANCH_TIER_TOO_LOW -> {
                                int currentNodes = (ninjaData.getSkillData() == null) ? 0
                                        : ProgressionRules.branchNodeCount(skill.branch(),
                                                ninjaData.getSkillData().getUnlocked());
                                int requiredNodes = SkillBranchTiers.requiredNodeCount(skill);
                                player.displayClientMessage(Component.translatable("naruto.skill.fail.branch_tier",
                                        Component.translatable(skill.branch().translationKey()),
                                        currentNodes, requiredNodes).withStyle(ChatFormatting.RED), true);
                            }
                            case PREREQUISITES_NOT_MET -> player.displayClientMessage(
                                    Component.translatable("naruto.skill.fail.prereq",
                                            Component.translatable(skill.nameKey())).withStyle(ChatFormatting.RED), true);
                            case BASE_REQUIREMENT_MISSING -> {
                                ResourceLocation baseId = AbilityUnlocks.firstMissingBase(ninjaData,
                                        new ResourceLocation("narutoaddon",
                                                skill.unlock().substring("ability:".length())));
                                Skill baseSkill = baseId == null ? null : SkillTree.byUnlock("ability:" + baseId.getPath());
                                Component baseName = baseSkill != null
                                        ? Component.translatable(baseSkill.nameKey())
                                        : (baseId == null ? Component.empty() : JutsuScrollItem.abilityName(baseId));
                                player.displayClientMessage(Component.translatable("naruto.skill.fail.base_required",
                                        baseName).withStyle(ChatFormatting.RED), true);
                            }
                            case SCROLL_MISSING -> player.displayClientMessage(
                                    Component.translatable("naruto.skill.fail.scroll",
                                            Component.translatable(skill.nameKey())).withStyle(ChatFormatting.RED), true);
                            case KAMUI_REQUIRES_SHARINGAN, RINNEGAN_REQUIRES_SHARINGAN ->
                                    player.displayClientMessage(Component.translatable("naruto.skill.fail.sharingan")
                                            .withStyle(ChatFormatting.RED), true);
                            case SIX_PATHS_REQUIRES_EYE -> player.displayClientMessage(
                                    Component.translatable("naruto.skill.fail.six_paths_eye")
                                            .withStyle(ChatFormatting.RED), true);
                            case RINNEGAN_REQUIRES_MANGEKYO -> player.displayClientMessage(
                                    Component.translatable("skill.unlock.reason.mangekyo_required")
                                            .withStyle(ChatFormatting.RED), true);
                            case MANGEKYO_REQUIRES_LOSS -> player.displayClientMessage(
                                    Component.translatable("naruto.skill.fail.mangekyo_loss")
                                            .withStyle(ChatFormatting.RED), true);
                            case BOSS_MILESTONE_REQUIRED -> {
                                String milestone = AbilityUnlocks.firstMissingBossMilestone(skill, ninjaData);
                                player.displayClientMessage(Component.translatable("naruto.skill.fail.boss_milestone",
                                        milestone == null ? Component.empty()
                                                : Component.translatable("naruto.boss.milestone." + milestone))
                                        .withStyle(ChatFormatting.RED), true);
                            }
                        }
                        return;
                    }
                    int held = ninjaData.getSkillData().getPoints();
                    int price = ninjaData.getSkillData().cost(skill);
                    if (held < price) {
                        player.displayClientMessage(Component.translatable("naruto.skill.fail.points",
                                Component.literal(String.format("%,d", price - held))
                                        .withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    buy(player, ninjaData, skill);
                });
            });
            ctx.get().setPacketHandled(true);
        }

        private static void buy(ServerPlayer player, INinjaData ninjaData, Skill skill) {
            if (!ninjaData.getSkillData().spendPoints(ninjaData.getSkillData().cost(skill))) {
                return;
            }
            ninjaData.getSkillData().unlock(skill.id());
            NarutoAdvancements.fireEvent(player, "skill_unlocked", skill.path());
            player.level().playSound(null, player, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
            player.displayClientMessage(Component.translatable("naruto.skill.unlocked",
                    Component.translatable(skill.nameKey()).withStyle(ChatFormatting.GOLD))
                    .withStyle(ChatFormatting.GREEN), false);
            AddonDataSync.send(player);
            NinjaHandbook.refreshOwnedInInventory(player, ninjaData.getGuidebookData());
        }
    }
}
