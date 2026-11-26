package com.sekwah.narutoaddon.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * A page torn out of somebody else's field notes: a hint about the mod found in a chest instead of
 * read in a book.
 *
 * <p>Every scrap carries a page the reader has not seen yet. The list of pages read is kept on the
 * player, so a box of scraps reads like a hundred different hands writing about the same school
 * rather than the same page six times - and once a page is read it never comes back out of another
 * chest. A reader in creative keeps the paper, since they are browsing rather than surviving.</p>
 *
 * <p>Both the title and the pages are translation keys held in the language files, so a scrap found
 * on a Russian server reads in Russian. See {@code narutomod.note.title} and
 * {@code narutomod.note.1} to {@code narutomod.note.N}.</p>
 */
public class NinjaNoteItem extends Item {

    /** How many different notes the language files carry. Keep in step with the {@code .note.N} keys. */
    public static final int NOTES = 388;

    /** Persistent key holding the page numbers this player has already read. */
    private static final String READ_TAG = "narutomod:notes_read";

    /** Experience a scrap pays for the reading, randomly between these two bounds. */
    private static final int MIN_EXPERIENCE = 5;
    private static final int MAX_EXPERIENCE = 25;

    public NinjaNoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }

        int note = pickUnread(player);
        if (note <= 0) {
            // Every page has been read already: keep the paper rather than eating it for nothing.
            player.displayClientMessage(Component.translatable("narutomod.note.all_read")
                    .withStyle(ChatFormatting.GRAY), false);
            return InteractionResultHolder.fail(stack);
        }
        markRead(player, note);
        // A scrap is worth carrying home: reading it pays a handful of experience, never a level.
        int experience = MIN_EXPERIENCE + player.getRandom().nextInt(MAX_EXPERIENCE - MIN_EXPERIENCE + 1);
        player.giveExperiencePoints(experience);
        player.displayClientMessage(Component.translatable("narutomod.note.experience", experience)
                .withStyle(ChatFormatting.GREEN), true);
        player.displayClientMessage(Component.translatable("narutomod.note.title")
                .withStyle(ChatFormatting.GOLD), false);
        player.displayClientMessage(Component.translatable("narutomod.note." + note)
                .withStyle(ChatFormatting.GRAY), false);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.0f);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.ninja_note.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    /** @return a page this player has not read yet, or 0 when all of them are read. */
    private static int pickUnread(Player player) {
        boolean[] read = readPages(player);
        int left = 0;
        for (boolean seen : read) {
            if (!seen) {
                left++;
            }
        }
        if (left <= 0) {
            return 0;
        }
        int pick = 1 + player.getRandom().nextInt(left);
        for (int page = 1; page <= NOTES; page++) {
            if (!read[page - 1] && --pick == 0) {
                return page;
            }
        }
        return 0;
    }

    /** The pages this player has read, as a flag per page; a missing entry is simply unread. */
    private static boolean[] readPages(Player player) {
        boolean[] read = new boolean[NOTES];
        for (int page : player.getPersistentData().getIntArray(READ_TAG)) {
            if (page >= 1 && page <= NOTES) {
                read[page - 1] = true;
            }
        }
        return read;
    }

    /** Records one page as read, keeping the stored list sorted and free of duplicates. */
    private static void markRead(Player player, int page) {
        boolean[] read = readPages(player);
        read[page - 1] = true;
        int[] pages = new int[NOTES];
        int size = 0;
        for (int i = 0; i < NOTES; i++) {
            if (read[i]) {
                pages[size++] = i + 1;
            }
        }
        int[] stored = new int[size];
        System.arraycopy(pages, 0, stored, 0, size);
        player.getPersistentData().putIntArray(READ_TAG, stored);
    }
}
