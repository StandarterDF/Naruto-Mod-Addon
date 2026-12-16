package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookCatalog;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookChapters;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookData;
import com.sekwah.narutoaddon.config.NarutoConfig;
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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A page torn out of somebody else's field notes: a hint about the mod found in a chest instead of
 * read in a book.
 *
 * <p>Every scrap carries a page the reader has not seen yet. The journal of pages read is kept in
 * the player's ninja data rather than in the paper: a box of scraps reads like a hundred different
 * hands writing about the same school rather than the same page six times. A page never opens its
 * chapter by itself - it waits in the journal and is printed once the reader's own progression
 * opens that chapter. Once all 388 pages are known a scrap shows a familiar one again and pays more
 * experience, unless the server turns repeat rewards off.</p>
 *
 * <p>Both the title and the pages are translation keys held in the language files, so a scrap found
 * on a Russian server reads in Russian. See {@code narutomod.note.title} and
 * {@code narutomod.note.1} to {@code narutomod.note.N}.</p>
 */
public class NinjaNoteItem extends Item {

    /** How many different notes the language files carry. Keep in step with the {@code .note.N} keys. */
    public static final int NOTES = GuidebookChapters.TOTAL_NOTES;

    /** Where pre-guidebook builds kept the same list; read once, then removed. */
    private static final String LEGACY_READ_TAG = "narutomod:notes_read";

    /** Experience a first reading pays, randomly between these two bounds. */
    private static final int MIN_EXPERIENCE = 5;
    private static final int MAX_EXPERIENCE = 25;

    /** Experience a familiar page pays once every page has been seen (100 +/- 25). */
    private static final int REPEAT_MIN_EXPERIENCE = 75;
    private static final int REPEAT_MAX_EXPERIENCE = 125;

    public NinjaNoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        GuidebookData book = ninjaData == null ? null : ninjaData.getGuidebookData();
        if (book == null) {
            return InteractionResultHolder.fail(stack);
        }
        migrateLegacyReads(player, book);

        boolean firstReading = book.readCount() < NOTES;
        // Turning repeat rewards off restores the old ending: every page read, paper stays in hand.
        if (!firstReading && !NarutoConfig.noteRepeatXpEnabled) {
            player.displayClientMessage(Component.translatable("narutomod.note.all_read")
                    .withStyle(ChatFormatting.GRAY), false);
            return InteractionResultHolder.fail(stack);
        }
        int note = firstReading ? pickUnread(book, player) : pickRead(book, player);
        if (note <= 0) {
            player.displayClientMessage(Component.translatable("narutomod.note.all_read")
                    .withStyle(ChatFormatting.GRAY), false);
            return InteractionResultHolder.fail(stack);
        }

        String chapter = GuidebookChapters.chapterForNote(note);
        boolean chapterOpen = GuidebookCatalog.isOpen(ninjaData, chapter);
        if (firstReading) {
            book.markRead(note);
            // A scrap is worth carrying home: the first reading pays a handful of experience,
            // never a level, and browsing in creative keeps the paper while still learning it.
            int experience = randomBetween(player, MIN_EXPERIENCE, MAX_EXPERIENCE);
            player.giveExperiencePoints(experience);
            player.displayClientMessage(Component.translatable("narutomod.note.experience", experience)
                    .withStyle(ChatFormatting.GREEN), true);
        } else {
            player.displayClientMessage(Component.translatable("narutomod.note.repeat")
                    .withStyle(ChatFormatting.GOLD), false);
            // No paper farm from a creative inventory: repeats pay only to a surviving ninja.
            if (!player.isCreative()) {
                int experience = randomBetween(player, REPEAT_MIN_EXPERIENCE, REPEAT_MAX_EXPERIENCE);
                player.giveExperiencePoints(experience);
                player.displayClientMessage(Component.translatable("narutomod.note.experience", experience)
                        .withStyle(ChatFormatting.GREEN), true);
            }
        }

        player.displayClientMessage(Component.translatable("narutomod.note.title")
                .withStyle(ChatFormatting.GOLD), false);
        player.displayClientMessage(Component.translatable("narutomod.note." + note)
                .withStyle(ChatFormatting.GRAY), false);
        if (firstReading && !chapter.isEmpty()) {
            // A page never opens a chapter by itself: it waits in the journal and is printed when the
            // reader's own progression opens the chapter it belongs to.
            player.displayClientMessage(Component.translatable(chapterOpen
                            ? "narutomod.note.saved_open" : "narutomod.note.saved",
                    Component.translatable("naruto.guide.chapter." + chapter + ".title"))
                    .withStyle(ChatFormatting.AQUA), false);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.0f);
        if (!player.isCreative()) {
            stack.shrink(1);
        }

        // The HUD counter reads the synced copy, and the book in the pack is a view of the same data.
        if (player instanceof ServerPlayer serverPlayer) {
            AddonDataSync.send(serverPlayer);
        }
        NinjaHandbook.refreshOwnedInInventory(player, book);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                 TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.ninja_note.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.ninja_note.journal")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    private static int randomBetween(Player player, int min, int max) {
        return min + player.getRandom().nextInt(max - min + 1);
    }

    /** @return a page this player has not read yet, or 0 when all of them are read. */
    private static int pickUnread(GuidebookData book, Player player) {
        int left = 0;
        for (int page = 1; page <= NOTES; page++) {
            if (!book.isRead(page)) {
                left++;
            }
        }
        if (left <= 0) {
            return 0;
        }
        int pick = 1 + player.getRandom().nextInt(left);
        for (int page = 1; page <= NOTES; page++) {
            if (!book.isRead(page) && --pick == 0) {
                return page;
            }
        }
        return 0;
    }

    /** @return a page already in the journal, or 0 when the journal is empty. */
    private static int pickRead(GuidebookData book, Player player) {
        List<Integer> read = new ArrayList<>(book.getReadNotes());
        if (read.isEmpty()) {
            return 0;
        }
        return read.get(player.getRandom().nextInt(read.size()));
    }

    /**
     * Pre-guidebook saves kept the page numbers in the player's persistent data. Copy them once,
     * derive their chapters and delete the old tag so later reads cannot resurrect a second list.
     */
    private static void migrateLegacyReads(Player player, GuidebookData book) {
        if (!player.getPersistentData().contains(LEGACY_READ_TAG)) {
            return;
        }
        for (int page : player.getPersistentData().getIntArray(LEGACY_READ_TAG)) {
            book.markRead(page);
        }
        player.getPersistentData().remove(LEGACY_READ_TAG);
    }
}
