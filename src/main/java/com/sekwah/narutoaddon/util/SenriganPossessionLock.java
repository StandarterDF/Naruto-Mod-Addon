package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganSightAbility;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

/**
 * Shared answer to "is the Senrigan possession locking the first hotbar slot right now".
 *
 * <p>The server answers from the persisted possession tag on the player. Persistent data is not
 * synced to the client, so the client mirrors both the possession state and whether the main-hand
 * slot is actually locked through {@code ClientboundSenriganPossessionPacket}; this lets the same
 * clicks, drags and drops be refused locally before the client predicts an inventory change the
 * server will never accept.</p>
 */
public final class SenriganPossessionLock {

    /** The borrowed body's weapon lives in the first hotbar slot and must stay there. */
    public static final int LOCKED_HOTBAR_SLOT = 0;

    private static volatile boolean clientPossessing;
    private static volatile boolean clientMainSlotLocked;

    private SenriganPossessionLock() {
    }

    public static void setClientState(boolean possessing, boolean mainSlotLocked) {
        clientPossessing = possessing;
        clientMainSlotLocked = possessing && mainSlotLocked;
    }

    /** @return whether the player is currently wearing a Senrigan-possessed clone body. */
    public static boolean isPossessing(Player player) {
        if (player == null) {
            return false;
        }
        if (player.level().isClientSide) {
            return clientPossessing;
        }
        return SenriganSightAbility.isPossessing(player);
    }

    /**
     * @return whether the borrowed body is currently locking its first hotbar slot. A clone that
     *         was summoned with an empty main hand has nothing to protect, so its first slot stays
     *         usable just like in the caster's own body.
     */
    public static boolean isMainSlotLocked(Player player) {
        if (player == null) {
            return false;
        }
        if (player.level().isClientSide) {
            return clientMainSlotLocked;
        }
        return SenriganSightAbility.isMainSlotLocked(player);
    }

    public static boolean isLockedSlot(Player player, int slot) {
        return slot == LOCKED_HOTBAR_SLOT && isMainSlotLocked(player);
    }

    /** @return whether {@code slot} of {@code container} is the locked first hotbar slot of {@code player}. */
    public static boolean isLockedContainerSlot(Container container, int slot) {
        if (slot != LOCKED_HOTBAR_SLOT || !(container instanceof Inventory inventory)) {
            return false;
        }
        return isMainSlotLocked(inventory.player);
    }
}
