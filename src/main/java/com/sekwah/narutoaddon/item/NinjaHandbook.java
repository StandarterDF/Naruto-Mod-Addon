package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookCatalog;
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
 * Factory and migration helper for the handbook item.
 *
 * <p>The handbook itself is {@link ShinobiHandbookItem}: a mod item that opens
 * {@code HandbookScreen}, where every chapter is rebuilt from {@link GuidebookData} on the client.
 * This class only creates the stack and keeps old saves working.</p>
 *
 * <p>Books from older builds are vanilla written books with the {@link #GUIDEBOOK_TAG} marker and
 * the whole journal frozen into their pages. They are still recognised and refreshed - a lost
 * journal cannot be restored from a book that no longer receives new pages - and the guidebook
 * recipe converts them: written book plus a feather gives the new item, so a legacy handbook is one
 * craft away from the real screen.</p>
 */
public final class NinjaHandbook {

    /** Introductory paragraphs shown in the handbook's introduction chapter. */
    public static final int STATIC_PAGES = 6;

    /** Vanilla refuses to open a written book with more than a hundred pages. */
    public static final int MAX_PAGES = 100;

    private static final String OWNER_TAG = "Owner";
    private static final String OWNER_NAME_TAG = "OwnerName";

    /** Marker the legacy written book carried, so the craft and refresh handlers only touch our book. */
    public static final String GUIDEBOOK_TAG = "Guidebook";

    /** Title the legacy written book was created with; older saves have no marker but do have this. */
    private static final String LEGACY_TITLE = "Shinobi Handbook";

    private NinjaHandbook() {
    }

    /** Creates a fresh handbook for the reader. */
    public static ItemStack create(GuidebookData data, Player player) {
        ItemStack stack = new ItemStack(NarutoItems.SHINOBI_HANDBOOK.get());
        bindOwner(stack, player);
        return stack;
    }

    /** @return true when the stack is the mod's own handbook item. */
    public static boolean isHandbook(ItemStack stack) {
        return stack.is(NarutoItems.SHINOBI_HANDBOOK.get());
    }

    /** @return true when the stack is a handbook written by a build before the custom screen. */
    public static boolean isLegacyHandbook(ItemStack stack) {
        if (!stack.is(Items.WRITTEN_BOOK)) {
            return false;
        }
        CompoundTag tag = stack.getTag();
        return tag != null && (tag.getBoolean(GUIDEBOOK_TAG) || LEGACY_TITLE.equals(tag.getString("title")));
    }

    /**
     * Brings a handbook the player owns up to date. The new item needs nothing - its screen reads
     * the journal live - so only legacy written books still have their pages rewritten.
     *
     * @return true when anything was rewritten
     */
    public static boolean refresh(ItemStack stack, GuidebookData data, Player player) {
        if (player == null) {
            return false;
        }
        if (isHandbook(stack)) {
            bindOwner(stack, player);
            return false;
        }
        if (!isLegacyHandbook(stack)) {
            return false;
        }
        CompoundTag tag = stack.getOrCreateTag();
        if (tag.contains(OWNER_TAG) && !tag.getString(OWNER_TAG).equals(player.getUUID().toString())) {
            return false;
        }
        bindOwner(stack, player);
        tag.putBoolean(GUIDEBOOK_TAG, true);
        ListTag before = tag.getList("pages", Tag.TAG_STRING);
        writePages(tag, data, ninjaData(player));
        return !before.equals(tag.getList("pages", Tag.TAG_STRING));
    }

    /** Rebuilds every legacy handbook in the pack and ender chest after journal or progression changes. */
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

    /** Writes the owner tags on a stack; a handbook without an owner is simply unbound. */
    private static void bindOwner(ItemStack stack, @Nullable Player player) {
        if (player == null) {
            return;
        }
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(OWNER_TAG, player.getUUID().toString());
        tag.putString(OWNER_NAME_TAG, player.getName().getString());
    }

    /** Legacy only: renders the old written-book pages, so old saves keep a readable fallback. */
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
            for (GuidebookCatalog.Chapter chapter : GuidebookCatalog.visible(ninjaData)) {
                if (pages.size() >= MAX_PAGES) {
                    break;
                }
                net.minecraft.network.chat.MutableComponent heading =
                        Component.translatable(chapter.titleKey())
                                .copy().withStyle(net.minecraft.ChatFormatting.BOLD);
                pages.add(page(heading.append(Component.literal("\n\n"))
                        .append(Component.translatable(chapter.summaryKey()))));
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
