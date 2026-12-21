package com.sekwah.narutoaddon.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Curios, if it is installed, without depending on it.
 *
 * <p>Theaddon ships without Curios in its own dependency list: the mod is a pack extra, and a build
 * that hard-requires it would not compile or run anywhere else. Everything here is reflective and
 * guarded, so with Curios absent the calls simply answer "not equipped" and the items fall back to
 * the inventory - which is exactly how they behaved before the slots existed.</p>
 *
 * <p>No item implements {@code ICurioItem} on purpose: a class that implements an interface from an
 * optional mod cannot even be loaded without that mod. Slot eligibility is expressed with item tags
 * under {@code data/curios/tags/items/}, which is data and costs nothing when Curios is missing.</p>
 */
public final class CuriosCompat {

    private static final String API = "top.theillusivec4.curios.api.CuriosApi";

    /** The public handler interface; looking the method up here avoids package-private impl classes. */
    private static final String HANDLER = "top.theillusivec4.curios.api.type.capability.ICuriosItemHandler";
    private static final String STACKS_HANDLER =
            "top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler";

    /** Cached lookups; a failure is remembered, so a missing or renamed API is not retried every tick. */
    private static Method inventoryMethod;
    private static Method equippedMethod;
    private static Method stacksHandlerMethod;
    private static Method stacksMethod;
    private static boolean broken;

    private CuriosCompat() {
    }

    /** @return whether Curios is present in this instance. */
    public static boolean isLoaded() {
        return ModList.get().isLoaded("curios");
    }

    /** @return how many of this item the player has in curio slots, zero without Curios. */
    public static int count(Player player, Item item) {
        IItemHandler equipped = equipped(player);
        if (equipped == null) {
            return 0;
        }
        int total = 0;
        for (int slot = 0; slot < equipped.getSlots(); slot++) {
            ItemStack stack = equipped.getStackInSlot(slot);
            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** @return whether one of this item is worn in a curio slot. */
    public static boolean has(Player player, Item item) {
        return count(player, item) > 0;
    }

    /**
     * @return whether one of this item is worn in a specific curio slot type, such as {@code charm}
     *     (the amulet slot) or {@code necklace}.
     */
    public static boolean hasInSlot(Player player, String slotId, Item item) {
        if (broken || player == null || slotId == null || item == null || !isLoaded()) {
            return false;
        }
        try {
            Object handler = handler(player);
            if (handler == null) {
                return false;
            }
            if (stacksHandlerMethod == null) {
                stacksHandlerMethod = Class.forName(HANDLER).getMethod("getStacksHandler", String.class);
            }
            Object optional = stacksHandlerMethod.invoke(handler, slotId);
            if (!(optional instanceof java.util.Optional<?> found) || found.isEmpty()) {
                return false;
            }
            if (stacksMethod == null) {
                stacksMethod = Class.forName(STACKS_HANDLER).getMethod("getStacks");
            }
            Object stacks = stacksMethod.invoke(found.get());
            if (!(stacks instanceof IItemHandler inventory)) {
                return false;
            }
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                ItemStack stack = inventory.getStackInSlot(slot);
                if (!stack.isEmpty() && stack.is(item)) {
                    return true;
                }
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            broken = true;
            return false;
        }
    }

    /** @return how many of this item are worn in a specific curio slot type, zero without Curios. */
    public static int countInSlot(Player player, String slotId, Item item) {
        IItemHandler inventory = slotInventory(player, slotId);
        if (inventory == null) {
            return 0;
        }
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * Takes up to {@code count} of an item out of one curio slot type. Returns how many were taken.
     * Used as the fallback deduction when a borrowed item came from Curios rather than the saved
     * inventory.
     */
    public static int consumeInSlot(Player player, String slotId, Item item, int count) {
        if (count <= 0) {
            return 0;
        }
        IItemHandler inventory = slotInventory(player, slotId);
        if (inventory == null) {
            return 0;
        }
        int removed = 0;
        if (inventory instanceof IItemHandlerModifiable modifiable) {
            for (int slot = 0; slot < inventory.getSlots() && removed < count; slot++) {
                ItemStack stack = inventory.getStackInSlot(slot);
                if (!stack.isEmpty() && stack.is(item)) {
                    int take = Math.min(count - removed, stack.getCount());
                    ItemStack taken = modifiable.extractItem(slot, take, false);
                    removed += taken.getCount();
                }
            }
        } else {
            for (int slot = 0; slot < inventory.getSlots() && removed < count; slot++) {
                ItemStack stack = inventory.getStackInSlot(slot);
                if (!stack.isEmpty() && stack.is(item)) {
                    int take = Math.min(count - removed, stack.getCount());
                    stack.shrink(take);
                    removed += take;
                }
            }
        }
        return removed;
    }

    /** @return the live stack handler of one curio slot type, or null when absent. */
    private static IItemHandler slotInventory(Player player, String slotId) {
        if (broken || player == null || slotId == null || !isLoaded()) {
            return null;
        }
        try {
            Object handler = handler(player);
            if (handler == null) {
                return null;
            }
            if (stacksHandlerMethod == null) {
                stacksHandlerMethod = Class.forName(HANDLER).getMethod("getStacksHandler", String.class);
            }
            Object optional = stacksHandlerMethod.invoke(handler, slotId);
            if (!(optional instanceof java.util.Optional<?> found) || found.isEmpty()) {
                return null;
            }
            if (stacksMethod == null) {
                stacksMethod = Class.forName(STACKS_HANDLER).getMethod("getStacks");
            }
            Object stacks = stacksMethod.invoke(found.get());
            return stacks instanceof IItemHandler inventory ? inventory : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            broken = true;
            return null;
        }
    }

    /**
     * Hands each non-empty stack worn in a curio slot to {@code action}. The stacks are the live ones
     * held by the capability, so writing to a stack here changes the item the player is wearing. With
     * Curios absent - or a version whose API moved - this is a no-op, which lets callers walk the same
     * list on every installation without ever importing Curios themselves.
     */
    public static void forEachEquipped(Player player, Consumer<ItemStack> action) {
        IItemHandler equipped = equipped(player);
        if (equipped == null) {
            return;
        }
        for (int slot = 0; slot < equipped.getSlots(); slot++) {
            ItemStack stack = equipped.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                action.accept(stack);
            }
        }
    }

    /** Takes exactly one of this item out of the curio slots, if there is one. */
    public static boolean consumeOne(Player player, Item item) {
        IItemHandler equipped = equipped(player);
        if (!(equipped instanceof IItemHandlerModifiable slots)) {
            return false;
        }
        for (int slot = 0; slot < slots.getSlots(); slot++) {
            ItemStack stack = slots.getStackInSlot(slot);
            if (!stack.isEmpty() && stack.is(item)) {
                ItemStack taken = slots.extractItem(slot, 1, false);
                return !taken.isEmpty();
            }
        }
        return false;
    }

    /** Human-readable state for {@code /naruto debug curios}: is the mod there and what is worn. */
    public static java.util.List<String> describe(Player player) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        lines.add("curios loaded: " + isLoaded());
        IItemHandler equipped = equipped(player);
        lines.add("handler: " + (equipped != null ? "yes" : "no"));
        if (equipped != null) {
            lines.add("slots: " + equipped.getSlots());
            for (int slot = 0; slot < equipped.getSlots(); slot++) {
                ItemStack stack = equipped.getStackInSlot(slot);
                lines.add(slot + ": " + (stack.isEmpty() ? "-" : stack.getCount() + "x " + stack.getItem()));
            }
        }
        for (Item item : new Item[]{com.sekwah.narutoaddon.item.NarutoItems.TONERI_SCARF.get(),
                com.sekwah.narutoaddon.item.NarutoItems.KUNAI.get(),
                com.sekwah.narutoaddon.item.NarutoItems.CHAKRA_SEAL.get(),
                com.sekwah.narutoaddon.item.NarutoItems.TRAINING_WEIGHTS.get()}) {
            lines.add("worn " + item + ": " + count(player, item));
        }
        net.minecraft.tags.TagKey<Item> chakraTag = net.minecraft.tags.TagKey.create(
                net.minecraft.core.registries.Registries.ITEM,
                new net.minecraft.resources.ResourceLocation("curios", "chakra_seal"));
        lines.add("chakra tag: " + new ItemStack(
                com.sekwah.narutoaddon.item.NarutoItems.CHAKRA_SEAL.get()).is(chakraTag));
        try {
            Class<?> api = Class.forName(API);
            Method slotsFor = api.getMethod("getItemStackSlots", ItemStack.class, boolean.class);
            lines.add("seal slots: " + slotsFor.invoke(null,
                    new ItemStack(com.sekwah.narutoaddon.item.NarutoItems.CHAKRA_SEAL.get()), false));
            Method allSlots = api.getMethod("getSlots", boolean.class);
            Object map = allSlots.invoke(null, false);
            if (map instanceof java.util.Map<?, ?> slotMap && slotMap.get("chakra_seal") != null) {
                Object slot = slotMap.get("chakra_seal");
                Method validators = slot.getClass().getMethod("getValidators");
                lines.add("chakra validators: " + validators.invoke(slot));
            } else {
                lines.add("chakra slot definition: missing");
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            lines.add("curios debug failed: " + failure);
        }
        return lines;
    }

    /** @return the equipped-curios inventory, or null when Curios is absent or the lookup failed. */
    private static IItemHandler equipped(Player player) {
        if (broken || player == null || !isLoaded()) {
            return null;
        }
        try {
            Object handler = handler(player);
            if (handler == null) {
                return null;
            }
            if (equippedMethod == null) {
                equippedMethod = Class.forName(HANDLER).getMethod("getEquippedCurios");
            }
            Object slots = equippedMethod.invoke(handler);
            return slots instanceof IItemHandler equipped ? equipped : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            // A different Curios major version is not worth a crash: the items keep working from the
            // pack, they just do not get their slots.
            broken = true;
            return null;
        }
    }

    /** @return the Curios item handler capability on the player, or null when Curios is absent. */
    private static Object handler(Player player) throws ReflectiveOperationException {
        if (inventoryMethod == null) {
            Class<?> api = Class.forName(API);
            inventoryMethod = api.getMethod("getCuriosInventory", LivingEntity.class);
        }
        Object optional = inventoryMethod.invoke(null, player);
        if (!(optional instanceof LazyOptional<?> lazy)) {
            return null;
        }
        return lazy.resolve().orElse(null);
    }
}
