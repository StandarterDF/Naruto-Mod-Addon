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

    /** Root tag: {base:{mayfly,flying,speed,creative}, lenders:["six_paths", "f:kamui_phase", ...]}. */
    private static final String ROOT_TAG = "narutoaddon:flightLease";
    private static final String BASE_TAG = "base";
    private static final String LENDERS_TAG = "lenders";
    private static final String MAYFLY_TAG = "mayfly";
    private static final String FLYING_TAG = "flying";
    private static final String SPEED_TAG = "speed";
    /** Whether the caster was in a flight-capable game mode when the baseline was recorded. */
    private static final String CREATIVE_TAG = "creative";

    /** Lender keys that also force the flying flag carry this prefix in the stored list. */
    private static final String FLYING_PREFIX = "f:";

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
            base.putBoolean(CREATIVE_TAG, player.isCreative() || player.isSpectator());
            root.put(BASE_TAG, base);
        }
        ListTag lenders = root.getList(LENDERS_TAG, StringTag.TAG_STRING);
        String storedKey = flying ? FLYING_PREFIX + key : key;
        if (!contains(lenders, storedKey)) {
            lenders.add(StringTag.valueOf(storedKey));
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
        for (int i = lenders.size() - 1; i >= 0; i--) {
            String stored = lenders.getString(i);
            if (key.equals(stored) || (FLYING_PREFIX + key).equals(stored)) {
                lenders.remove(i);
                removed = true;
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
        CompoundTag base = root.getCompound(BASE_TAG);
        // A flying lender that leaves hands the air back to whoever is left. A mayfly-only mode
        // still lets the caster double-jump, but nothing is holding them up any more.
        boolean stillFlying = false;
        for (int i = 0; i < lenders.size(); i++) {
            if (lenders.getString(i).startsWith(FLYING_PREFIX)) {
                stillFlying = true;
                break;
            }
        }
        if (!stillFlying) {
            player.getAbilities().flying = base.getBoolean(FLYING_TAG);
        }
        // Only the flying speed of the departing lender is put back, so a phase that set 0.04 cannot
        // leave the ordinary flight speed changed.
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
        return contains(lenders, key) || contains(lenders, FLYING_PREFIX + key);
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
        boolean nowMode = player.isCreative() || player.isSpectator();
        // Legacy snapshots carry no game mode, and the stance that wrote them re-lends itself on the
        // next tick if it is genuinely still open. Handing `mayfly` back from the snapshot is what
        // used to leave a survival body flying after an old save, so only the current game mode's
        // own flight is trusted here.
        player.getAbilities().mayfly = nowMode;
        player.getAbilities().flying = nowMode && player.getAbilities().flying;
        if (saved.contains("flyingSpeed")) {
            player.getAbilities().setFlyingSpeed(saved.getFloat("flyingSpeed"));
        }
        player.onUpdateAbilities();
    }

    private static void restore(Player player, CompoundTag data, CompoundTag root) {
        CompoundTag base = root.getCompound(BASE_TAG);
        data.remove(ROOT_TAG);
        // A baseline recorded in creative must not hand creative flight to a body that has since
        // become survival: the mode re-asserted mayfly every tick while it ran, but that lent flag is
        // not the player's own. Current game mode wins over the recorded snapshot.
        boolean nowMode = player.isCreative() || player.isSpectator();
        boolean recordedMode = base.getBoolean(CREATIVE_TAG);
        boolean mayfly = nowMode || (base.getBoolean(MAYFLY_TAG) && recordedMode == nowMode);
        player.getAbilities().mayfly = mayfly;
        player.getAbilities().flying = nowMode
                ? player.getAbilities().flying
                : (mayfly && base.getBoolean(FLYING_TAG));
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
