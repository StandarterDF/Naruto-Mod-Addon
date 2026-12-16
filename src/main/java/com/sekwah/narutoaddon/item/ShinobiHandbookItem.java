package com.sekwah.narutoaddon.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The shinobi's own field handbook: an item that opens a book screen instead of a vanilla written
 * book.
 *
 * <p>The item carries nothing but its identity. Everything that used to be baked into a hundred
 * written pages - the introduction, the thirty chapters, the progression checklist and every torn
 * note the reader has found - is read from {@code GuidebookData} when the screen opens. That means
 * the handbook never goes stale, can be passed around without dragging somebody else's journal with
 * it, and can hold far more text than a written book's hundred-page limit.</p>
 *
 * <p>The screen itself lives in the client package; {@code HandbookOpenEvents} opens it from the
 * right-click event, so this item never has to reference a client-only class on a dedicated
 * server.</p>
 */
public class ShinobiHandbookItem extends Item {

    public ShinobiHandbookItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // The screen is opened by HandbookOpenEvents on the client; the server only acknowledges use.
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.shinobi_handbook.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
