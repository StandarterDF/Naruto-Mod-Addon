package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookChapters;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookData;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookProgress;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;

/**
 * The little book a new ninja wakes up with, now a live view of the player's journal.
 *
 * <p>It is a vanilla written book, so it reads in the normal book screen and can be kept, copied or
 * thrown away - no custom GUI, no menu to remember. The first six pages are the guide itself, followed
 * by a live progression checklist; every chapter opened by a torn note adds one page with the full
 * explanation. The text lives in the language files, so the book reads in the player's own language
 * instead of being frozen in whichever one the server happened to use.</p>
 *
 * <p>The pages are only a view. Rebuilding them from {@link GuidebookData} and the reader's ninja
 * capability on craft, on right click and after reading a note means a lost or overwritten book never
 * loses the journal, while a book somebody else picked up is never filled with the wrong player's
 * notes.</p>
 */
public final class NinjaHandbook {

    /** Introductory pages that are always present, see {@code naruto.book.pageN}. */
    public static final int STATIC_PAGES = 6;

    /** Vanilla refuses to open a written book with more than a hundred pages. */
    public static final int MAX_PAGES = 100;

    private static final String OWNER_TAG = "Owner";
    private static final String OWNER_NAME_TAG = "OwnerName";

    /** Marker the recraft recipe carries, so the craft handler only rewrites our own book. */
    public static final String GUIDEBOOK_TAG = "Guidebook";

    private NinjaHandbook() {
    }

    /** Creates a fresh, owner-bound handbook from the reader's journal. */
    public static ItemStack create(GuidebookData data, Player player) {
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString("title", "Shinobi Handbook");
        tag.putString("author", "The Village");
        tag.putInt("generation", 0);
        tag.putBoolean(GUIDEBOOK_TAG, true);
        if (player != null) {
            tag.putString(OWNER_TAG, player.getUUID().toString());
            tag.putString(OWNER_NAME_TAG, player.getName().getString());
        }
        writePages(tag, data, ninjaData(player));
        return stack;
    }

    /**
     * Rewrites the pages of a handbook the player actually owns. Older books with no owner tag are
     * claimed by the reader, the same way the chakra battery binds itself on first use.
     *
     * @return true when anything was rewritten
     */
    public static boolean refresh(ItemStack stack, GuidebookData data, Player player) {
        if (!stack.is(Items.WRITTEN_BOOK) || player == null) {
            return false;
        }
        CompoundTag current = stack.getTag();
        if (current == null || (!current.getBoolean(GUIDEBOOK_TAG)
                && !"Shinobi Handbook".equals(current.getString("title")))) {
            return false;
        }
        CompoundTag tag = stack.getOrCreateTag();
        if (tag.contains(OWNER_TAG) && !tag.getString(OWNER_TAG).equals(player.getUUID().toString())) {
            return false;
        }
        if (!tag.contains(OWNER_TAG)) {
            tag.putString(OWNER_TAG, player.getUUID().toString());
            tag.putString(OWNER_NAME_TAG, player.getName().getString());
        }
        tag.putBoolean(GUIDEBOOK_TAG, true);
        ListTag before = tag.getList("pages", Tag.TAG_STRING);
        writePages(tag, data, ninjaData(player));
        return !before.equals(tag.getList("pages", Tag.TAG_STRING));
    }

    /** Rebuilds every owned handbook in the pack and ender chest after journal or progression changes. */
    public static void refreshOwnedInInventory(Player player, GuidebookData data) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty()) {
                refresh(stack, data, player);
            }
        }
        refresh(player.getOffhandItem(), data, player);
        Container enderChest = player.getEnderChestInventory();
        for (int slot = 0; slot < enderChest.getContainerSize(); slot++) {
            ItemStack stack = enderChest.getItem(slot);
            if (!stack.isEmpty()) {
                refresh(stack, data, player);
            }
        }
    }

    private static void writePages(CompoundTag tag, GuidebookData data, @Nullable INinjaData ninjaData) {
        ListTag pages = new ListTag();
        for (int i = 1; i <= STATIC_PAGES && pages.size() < MAX_PAGES; i++) {
            pages.add(page(Component.translatable("naruto.book.page" + i)));
        }
        for (Component progressPage : GuidebookProgress.pages(ninjaData)) {
            if (pages.size() >= MAX_PAGES) {
                break;
            }
            pages.add(page(progressPage));
        }
        if (data != null) {
            for (String chapter : GuidebookChapters.CHAPTERS) {
                if (pages.size() >= MAX_PAGES) {
                    break;
                }
                if (!data.hasChapter(chapter)) {
                    continue;
                }
                net.minecraft.network.chat.MutableComponent heading =
                        Component.translatable("naruto.guide.chapter." + chapter + ".title")
                                .copy().withStyle(net.minecraft.ChatFormatting.BOLD);
                pages.add(page(heading.append(Component.literal("\n\n"))
                        .append(Component.translatable("naruto.guide.chapter." + chapter + ".text"))));
            }
        }
        tag.put("pages", pages);
    }

    private static StringTag page(Component content) {
        return StringTag.valueOf(Component.Serializer.toJson(content));
    }

    @Nullable
    private static INinjaData ninjaData(@Nullable Player player) {
        return player == null ? null
                : player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
    }

}
