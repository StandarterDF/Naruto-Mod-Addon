package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.bounty.BountyContract;
import com.sekwah.narutoaddon.bounty.BountyData;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.AddonDataSync;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The ninja tablet: a field journal of bounty contracts, opened with a right-click.
 *
 * <p>With the tablet in the main hand and a bounty note in the offhand, the right-click files the
 * note's contract instead of opening the screen. At most {@link BountyData#MAX_ACTIVE} hunts can
 * be active at once; finished and failed ones stay readable until dismissed from the screen.</p>
 */
public class NinjaTabletItem extends Item {

    public NinjaTabletItem(Properties properties) {
        super(properties);
    }

    public static boolean isTablet(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof NinjaTabletItem;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack tablet = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(tablet, true);
        }
        ItemStack offhand = player.getOffhandItem();
        if (!(offhand.getItem() instanceof BountyNoteItem)) {
            // Plain use: the screen itself is opened by the client-side event.
            return InteractionResultHolder.sidedSuccess(tablet, false);
        }
        BountyContract contract = BountyNoteItem.readContract(offhand);
        if (contract == null) {
            player.displayClientMessage(Component.translatable("naruto.bounty.note.blank")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(tablet);
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (data == null) {
            return InteractionResultHolder.fail(tablet);
        }
        BountyData bounties = data.getBountyData();
        int result = bounties.tryAdd(contract);
        if (result == BountyData.ADDED) {
            offhand.shrink(1);
            if (player instanceof ServerPlayer serverPlayer) {
                AddonDataSync.send(serverPlayer);
            }
            player.displayClientMessage(Component.translatable("naruto.bounty.tablet.added",
                    Component.literal(contract.getName())).withStyle(ChatFormatting.GREEN), false);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7f, 1.2f);
            return InteractionResultHolder.consume(tablet);
        }
        String key = result == BountyData.ADD_DUPLICATE
                ? "naruto.bounty.tablet.duplicate" : "naruto.bounty.tablet.full";
        player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
        return InteractionResultHolder.fail(tablet);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.ninja_tablet.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
