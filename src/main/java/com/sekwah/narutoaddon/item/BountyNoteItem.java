package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.bounty.BountyContract;
import com.sekwah.narutoaddon.bounty.BountyHints;
import com.sekwah.narutoaddon.bounty.BountyTier;
import com.sekwah.narutoaddon.bounty.ContractProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A cartographer's bounty note: one named shinobi, marked coordinates, a reward and a couple of
 * rumours about the target. The whole contract lives in the stack's NBT under {@code Bounty}.
 *
 * <p>The note is not used on its own. Hold it in the offhand with the ninja tablet in the main
 * hand and right-click to file the contract into the tablet.</p>
 */
public class BountyNoteItem extends Item {

    private static final String CONTRACT_TAG = "Bounty";
    private static final String SEALED_TIER_TAG = "BountyTier";

    public BountyNoteItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(BountyContract contract) {
        ItemStack stack = new ItemStack(NarutoItems.BOUNTY_NOTE.get());
        stack.getOrCreateTag().put(CONTRACT_TAG, contract.serializeNBT());
        return stack;
    }

    /** A shop-stock note that carries only its tier and opens into a contract on pickup. */
    public static ItemStack createSealed(int tier) {
        ItemStack stack = new ItemStack(NarutoItems.BOUNTY_NOTE.get());
        stack.getOrCreateTag().putInt(SEALED_TIER_TAG, BountyTier.byId(tier).id());
        return stack;
    }

    private static int sealedTier(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return -1;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(SEALED_TIER_TAG, Tag.TAG_INT)) {
            return -1;
        }
        return tag.getInt(SEALED_TIER_TAG);
    }

    @Nullable
    public static BountyContract readContract(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(CONTRACT_TAG, Tag.TAG_COMPOUND)) {
            return null;
        }
        return BountyContract.deserializeNBT(tag.getCompound(CONTRACT_TAG));
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        super.inventoryTick(stack, level, entity, slotId, isSelected);
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel)
                || !(entity instanceof ServerPlayer player)) {
            return;
        }
        int tier = sealedTier(stack);
        if (tier <= 0) {
            return;
        }
        BountyContract contract = BountyContract.createFor(serverLevel.random, BountyTier.byId(tier),
                serverLevel, player.blockPosition());
        if (contract == null) {
            return;
        }
        CompoundTag tag = stack.getOrCreateTag();
        tag.remove(SEALED_TIER_TAG);
        tag.put(CONTRACT_TAG, contract.serializeNBT());
        player.inventoryMenu.broadcastChanges();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        player.displayClientMessage(Component.translatable("naruto.bounty.note.hint")
                .withStyle(ChatFormatting.GRAY), true);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        BountyContract contract = readContract(stack);
        if (contract == null) {
            boolean sealed = sealedTier(stack) > 0;
            tooltip.add(Component.translatable(sealed
                            ? "naruto.bounty.note.sealed" : "naruto.bounty.note.blank")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        BountyTier tier = BountyTier.byId(contract.getTier());
        tooltip.add(Component.translatable("naruto.bounty.note.rank",
                        Component.translatable(tier.titleKey()))
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("naruto.bounty.note.target",
                        Component.literal(contract.getName()))
                .withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable("naruto.bounty.note.coords",
                        contract.getX(), contract.getY(), contract.getZ())
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("naruto.bounty.note.xp", contract.getExperienceReward())
                .withStyle(ChatFormatting.GREEN));
        ResourceLocation rewardId = ResourceLocation.tryParse(contract.getRewardItem());
        var reward = rewardId == null ? null : ForgeRegistries.ITEMS.getValue(rewardId);
        if (reward != null && reward != Items.AIR) {
            int percent = Math.round(tier.dropChance() * 100.0f);
            tooltip.add(Component.translatable("naruto.bounty.note.reward",
                            Component.translatable(reward.getDescriptionId()), percent)
                    .withStyle(ChatFormatting.YELLOW));
        }
        tooltip.add(Component.translatable("naruto.bounty.note.intel")
                .withStyle(ChatFormatting.DARK_GRAY));
        for (ContractProfile.Hint hint : contract.getHints()) {
            tooltip.add(Component.literal("  \u2022 ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(BountyHints.describe(hint).copy().withStyle(ChatFormatting.GRAY)));
        }
        tooltip.add(Component.translatable("naruto.bounty.note.use")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return readContract(stack) != null;
    }
}
