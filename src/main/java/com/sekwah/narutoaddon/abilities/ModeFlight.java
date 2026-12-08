package com.sekwah.narutoaddon.abilities;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.entity.player.Player;

/**
 * One ledger for every stance that lends the caster wings.
 *
 * <p>The modes used to keep their own save/restore snapshot in their own NBT tag. That works for a
 * single mode and breaks the moment two overlap: opening a second lending mode saved a baseline
 * that was already lent (<em>mayfly</em> true), closing the first restored its stale snapshot, and
 * the last one to close handed back flight the player never had on their own. The symptom was
 * "after the Kamui phase I still fly", and the same shape existed between the Six Paths, the curse
 * seal, the Senrigan flight and the Tenseigan. Tagged leases remove the ordering problem: the first
 * lender records what the body could do before any of them, every mode adds itself by key, and only
 * the last withdraw hands that recorded state back.</p>
 *
 * <p>Stored on the player's persistent data so a relog or a respawn cannot turn a forgotten lease
 * into permanent flight. {@link #clear(Player)} is called on death and login: the modes that are
 * genuinely still up re-assert themselves on their next tick, and anything else is dropped.</p>
 */
public final class ModeFlight {

    /** Root tag: {base:{mayfly,flying,speed}, lenders:["six_paths", ...]}. */
    private static final String ROOT_TAG = "narutoaddon:flightLease";
    private static final String BASE_TAG = "base";
    private static final String LENDERS_TAG = "lenders";
    private static final String MAYFLY_TAG = "mayfly";
    private static final String FLYING_TAG = "flying";
    private static final String SPEED_TAG = "speed";

    private ModeFlight() {
    }

    /** Lends the wings (mayfly) without touching the flying flag; used by most body modes. */
    public static void lend(Player player, String key) {
        lend(player, key, false, 0.0f);
    }

    /**
     * Lends the wings and also holds the body in the air, the way the Kamui phase needs to move in
     * three dimensions. {@code speed} is the flight speed used while this lender is active.
     */
    public static void lendFlying(Player player, String key, float speed) {
        lend(player, key, true, speed);
    }

    private static void lend(Player player, String key, boolean flying, float speed) {
        if (player == null || key == null || player.level().isClientSide) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        CompoundTag root = data.contains(ROOT_TAG) ? data.getCompound(ROOT_TAG) : new CompoundTag();
        if (!root.contains(BASE_TAG)) {
            CompoundTag base = new CompoundTag();
            base.putBoolean(MAYFLY_TAG, player.getAbilities().mayfly);
            base.putBoolean(FLYING_TAG, player.getAbilities().flying);
            base.putFloat(SPEED_TAG, player.getAbilities().getFlyingSpeed());
            root.put(BASE_TAG, base);
        }
        ListTag lenders = root.getList(LENDERS_TAG, StringTag.TAG_STRING);
        if (!contains(lenders, key)) {
            lenders.add(StringTag.valueOf(key));
        }
        root.put(LENDERS_TAG, lenders);
        data.put(ROOT_TAG, root);

        boolean changed = false;
        if (!player.getAbilities().mayfly) {
            player.getAbilities().mayfly = true;
            changed = true;
        }
        if (flying && !player.getAbilities().flying) {
            player.getAbilities().flying = true;
            changed = true;
        }
        if (flying && Math.abs(player.getAbilities().getFlyingSpeed() - speed) > 1.0E-4f) {
            player.getAbilities().setFlyingSpeed(speed);
            changed = true;
        }
        if (changed) {
            player.onUpdateAbilities();
        }
    }

    /** Drops this lender. The recorded state comes back only when nobody else is lending. */
    public static void withdraw(Player player, String key) {
        if (player == null || key == null || player.level().isClientSide) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (!data.contains(ROOT_TAG)) {
            return;
        }
        CompoundTag root = data.getCompound(ROOT_TAG);
        ListTag lenders = root.getList(LENDERS_TAG, StringTag.TAG_STRING);
        boolean removed = false;
        for (int i = 0; i < lenders.size(); i++) {
            if (key.equals(lenders.getString(i))) {
                lenders.remove(i);
                removed = true;
                break;
            }
        }
        if (!removed) {
            return;
        }
        if (lenders.isEmpty()) {
            restore(player, data, root);
            return;
        }
        root.put(LENDERS_TAG, lenders);
        // Somebody else still holds the wings. Only the flying speed of the departing lender is put
        // back, so a phase that set 0.04 cannot leave the ordinary flight speed changed.
        CompoundTag base = root.getCompound(BASE_TAG);
        player.getAbilities().setFlyingSpeed(base.getFloat(SPEED_TAG));
        player.onUpdateAbilities();
    }

    /** @return whether this exact lender currently holds the wings. */
    public static boolean isLent(Player player, String key) {
        if (player == null || key == null) {
            return false;
        }
        CompoundTag data = player.getPersistentData();
        if (!data.contains(ROOT_TAG)) {
            return false;
        }
        ListTag lenders = data.getCompound(ROOT_TAG).getList(LENDERS_TAG, StringTag.TAG_STRING);
        return contains(lenders, key);
    }

    /** @return whether any mode is currently holding the wings on this body. */
    public static boolean hasAnyLender(Player player) {
        if (player == null) {
            return false;
        }
        CompoundTag data = player.getPersistentData();
        return data.contains(ROOT_TAG)
                && !data.getCompound(ROOT_TAG).getList(LENDERS_TAG, StringTag.TAG_STRING).isEmpty();
    }

    /**
     * Drops every lease and puts the recorded state back. Called on death, respawn and login: a
     * stance that is still running re-lends itself on its next tick, and anything that was only
     * remembered cannot survive into the new body.
     */
    public static void clear(Player player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (!data.contains(ROOT_TAG)) {
            return;
        }
        restore(player, data, data.getCompound(ROOT_TAG));
    }

    /**
     * Hands back flight borrowed by a build that still wrote its own snapshot, then forgets it.
     * Called on login and from each mode's own exit path, so an old save cannot keep wings no mode
     * is currently lending.
     */
    public static void dropLegacy(Player player, String tag) {
        if (player == null || tag == null || player.level().isClientSide) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (!data.contains(tag)) {
            return;
        }
        CompoundTag saved = data.getCompound(tag);
        data.remove(tag);
        if (hasAnyLender(player)) {
            return;
        }
        boolean keep = player.isCreative() || player.isSpectator();
        player.getAbilities().mayfly = keep || saved.getBoolean("mayfly");
        player.getAbilities().flying = keep ? player.getAbilities().flying : saved.getBoolean("flying");
        if (saved.contains("flyingSpeed")) {
            player.getAbilities().setFlyingSpeed(saved.getFloat("flyingSpeed"));
        }
        player.onUpdateAbilities();
    }

    private static void restore(Player player, CompoundTag data, CompoundTag root) {
        CompoundTag base = root.getCompound(BASE_TAG);
        data.remove(ROOT_TAG);
        // Creative and spectator flight is the game mode's, not a mode's: a stale snapshot recorded
        // before a game-mode change must not take the wings away from either.
        boolean keep = player.isCreative() || player.isSpectator();
        player.getAbilities().mayfly = keep || base.getBoolean(MAYFLY_TAG);
        player.getAbilities().flying = keep ? player.getAbilities().flying : base.getBoolean(FLYING_TAG);
        player.getAbilities().setFlyingSpeed(base.getFloat(SPEED_TAG));
        player.onUpdateAbilities();
    }

    private static boolean contains(ListTag lenders, String key) {
        for (int i = 0; i < lenders.size(); i++) {
            if (key.equals(lenders.getString(i))) {
                return true;
            }
        }
        return false;
    }
}
