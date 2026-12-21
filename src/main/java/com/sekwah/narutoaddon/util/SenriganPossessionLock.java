package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganSightAbility;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

/**
 * Shared answer to "is the Senrigan possession locking the first two hotbar slots right now".
 *
 * <p>Slot 0 holds the borrowed totem (or the clone's weapon copy) and slot 1 holds the borrowed
 * Curios kunai copy (or the clone's ammo). The server answers from the persisted possession tag on
 * the player; the client mirrors the possession state and both lock flags through
 * {@code ClientboundSenriganPossessionPacket} so the same clicks, drags and drops are refused
 * locally before the client predicts an inventory change the server will never accept.</p>
 */
public final class SenriganPossessionLock {

    /** The borrowed body's totem/weapon lives in the first hotbar slot and must stay there. */
    public static final int LOCKED_HOTBAR_SLOT = 0;
    /** The borrowed body's kunai copy lives in the second hotbar slot. */
    public static final int LOCKED_AMMO_SLOT = 1;

    private static volatile boolean clientPossessing;
    private static volatile boolean clientMainSlotLocked;
    private static volatile boolean clientAmmoSlotLocked;

    private SenriganPossessionLock() {
    }

    public static void setClientState(boolean possessing, boolean mainSlotLocked) {
        setClientState(possessing, mainSlotLocked, false);
    }

    public static void setClientState(boolean possessing, boolean mainSlotLocked, boolean ammoSlotLocked) {
        clientPossessing = possessing;
        clientMainSlotLocked = possessing && mainSlotLocked;
        clientAmmoSlotLocked = possessing && ammoSlotLocked;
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
     *         was summoned with an empty main hand and no borrowed totem has nothing to protect, so
     *         its first slot stays usable just like in the caster's own body.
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

    /** @return whether the borrowed body is currently locking its second hotbar slot. */
    public static boolean isAmmoSlotLocked(Player player) {
        if (player == null) {
            return false;
        }
        if (player.level().isClientSide) {
            return clientAmmoSlotLocked;
        }
        return SenriganSightAbility.isAmmoSlotLocked(player);
    }

    public static boolean isLockedSlot(Player player, int slot) {
        if (slot == LOCKED_HOTBAR_SLOT) {
            return isMainSlotLocked(player);
        }
        if (slot == LOCKED_AMMO_SLOT) {
            return isAmmoSlotLocked(player);
        }
        return false;
    }

    /** @return whether {@code slot} of {@code container} is a locked hotbar slot of {@code player}. */
    public static boolean isLockedContainerSlot(Container container, int slot) {
        if (!(container instanceof Inventory inventory)) {
            return false;
        }
        return isLockedSlot(inventory.player, slot);
    }
}
