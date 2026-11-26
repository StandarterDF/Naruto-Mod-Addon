package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Marks an unattributed blow as the caster's, so a kill it lands is still theirs.
 *
 * <p>Vanilla only drops experience for a kill whose credit is a player: {@code LivingEntity#die}
 * pays out only while {@code lastHurtByPlayerTime} is running, and that clock is started by a damage
 * source that actually carries a player. Several of the mod's effects are deliberately built on
 * plain {@code damageSources().magic()} - the tail of a cloak, the arms of the settled cloak, a
 * shard that grew inside the body - because the type is what decides how the blow is mitigated and
 * what the death message says. Those sources carry no attacker, so a kill made by them used to be
 * nobody's: no experience, no advancement, no kill counter.</p>
 *
 * <p>Rather than change every one of those damage types (and with them their tags, their messages
 * and every hook that recognises them), the credit is written onto the victim just before the blow.
 * The damage itself is untouched.</p>
 */
public final class KillCredit {

    private KillCredit() {
    }

    /** Pending credit: victim uuid -> (caster uuid, tick it was written). */
    private record Pending(UUID caster, long tick) {
    }

    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    private static final long FRESHNESS_TICKS = 1L;

    /** Drops pending entries older than the freshness window. */
    private static void purgeStale(long currentTick) {
        PENDING.entrySet().removeIf(e -> Math.abs(e.getValue().tick() - currentTick) > FRESHNESS_TICKS);
    }

    /**
     * Hands the next blow on this victim to the caster.
     *
     * <p>Safe to call for a caster who is not a player, for a victim that is already gone, and for a
     * blow that turns out to be fatal. Only the credit is written; nothing here deals damage.</p>
     *
     * <p>In addition to vanilla's {@code lastHurtByPlayer} clock this also leaves a pending mark so
     * a later system (boss milestone participation) can resolve the caster of a blow that carried no
     * player in its damage source.</p>
     *
     * @param caster the player the blow belongs to, or null when there is none
     * @param victim the body about to be hurt
     */
    public static void credit(Player caster, LivingEntity victim) {
        if (caster == null || victim == null || !victim.isAlive()) {
            return;
        }
        long now = victim.level() != null ? victim.level().getGameTime() : 0L;
        purgeStale(now);
        victim.setLastHurtByPlayer(caster);
        if (victim.level() != null) {
            PENDING.put(victim.getUUID(), new Pending(caster.getUUID(), now));
        }
    }

    /** The same, for a blow whose owner is only known as a living body. */
    public static void credit(LivingEntity caster, LivingEntity victim) {
        credit(caster instanceof Player player ? player : null, victim);
    }

    /**
     * Credits a helper's own blow to the helper, not to the player it belongs to.
     *
     * <p>A clone's chakra arm has no attacker of its own, and writing the caster onto the victim made
     * third-party loot code treat the kill as the caster's: telekinesis pulled a clone's drops into the
     * caster's inventory. The clone is written instead, so the credit stays where the blow came from;
     * experience still reaches the caster through {@code KillCreditEvents}, which pays for helper
     * kills by resolving the owner.</p>
     *
     * <p>For a shadow clone the pending mark is written with the resolved owner uuid, so anonymous
     * magic damage from clone arms/modes is attributed to the caster. Ordinary mobs never get a
     * pending mark.</p>
     */
    public static void creditHelper(LivingEntity helper, LivingEntity victim) {
        if (helper == null || victim == null || !victim.isAlive()) {
            return;
        }
        long now = victim.level() != null ? victim.level().getGameTime() : 0L;
        purgeStale(now);
        victim.setLastHurtByPlayer(null);
        victim.setLastHurtByMob(helper);
        if (helper instanceof ShadowCloneEntity clone && victim.level() != null) {
            UUID owner = resolveCloneOwnerUuid(clone, 0);
            if (owner != null) {
                PENDING.put(victim.getUUID(), new Pending(owner, now));
            }
        }
    }

    private static UUID resolveCloneOwnerUuid(ShadowCloneEntity clone, int depth) {
        if (clone == null || depth > 8) {
            return null;
        }
        Optional<UUID> direct = clone.getOwnerUUID();
        if (direct.isPresent()) {
            UUID id = direct.get();
            if (clone.level() instanceof ServerLevel sl) {
                net.minecraft.world.entity.Entity found = sl.getEntity(id);
                if (found instanceof ShadowCloneEntity nested) {
                    UUID resolved = resolveCloneOwnerUuid(nested, depth + 1);
                    if (resolved != null) {
                        return resolved;
                    }
                }
            }
            net.minecraft.server.MinecraftServer server = clone.level().getServer();
            if (server != null && server.getPlayerList().getPlayer(id) != null) {
                return id;
            }
            return id;
        }
        Player owner = clone.getOwner();
        return owner != null ? owner.getUUID() : null;
    }

    /**
     * Consumes a pending credit mark written by {@link #credit(Player, LivingEntity)} or by
     * {@link #creditHelper(LivingEntity, LivingEntity)} for a shadow clone.
     *
     * @param victim      the body the blow landed on
     * @param currentTick the game time of the consuming event
     * @return the caster's uuid when the mark is fresh (current or adjacent tick), otherwise null.
     *         The mark is removed in every case, whether it was used or expired.
     */
    public static UUID consumePending(LivingEntity victim, long currentTick) {
        if (victim == null) {
            return null;
        }
        purgeStale(currentTick);
        Pending pending = PENDING.remove(victim.getUUID());
        if (pending == null) {
            return null;
        }
        if (Math.abs(pending.tick() - currentTick) <= FRESHNESS_TICKS) {
            return pending.caster();
        }
        return null;
    }
}
