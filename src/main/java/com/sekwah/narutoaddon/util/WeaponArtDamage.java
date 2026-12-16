package com.sekwah.narutoaddon.util;

import net.minecraft.world.entity.LivingEntity;

/**
 * The small share of a target's maximum health a blade's own art adds to its flat damage.
 *
 * <p>A sword swing already carries a percentage slice through {@code WeaponHealthDamageTable}, and
 * a technique carries one through {@link TechniqueDamage}, but the arts a blade fires itself - the
 * Nuibari needle and line, the Kabutowari slam, the Shibuki blast, the Hiramekarei release - deal
 * their damage directly and were left with flat numbers tuned against twenty-point bodies. On a
 * modpack boss with a five-digit health bar those numbers stop mattering, the same way the
 * techniques did before the floor was added.</p>
 *
 * <p>The shares are kept small next to the weapons' own melee slice (0.15-2.5 % by weapon): an art
 * can catch a whole group in one cast, and most of them can be repeated every few seconds. It is paid
 * per target and per hit, so a sweep of ten bodies pays ten small slices rather than one huge one,
 * and the absolute ceiling is the one every other percentage hit uses,
 * {@link ScalingDamage#PERCENT_CAP}. A body below {@link #MIN_TARGET_HEALTH} is left to the flat
 * blow: half a percent of forty health is not worth a special case.</p>
 */
public final class WeaponArtDamage {

    /** A single, heavy art that lands once per cooldown: half a percent of maximum health. */
    public static final float HEAVY_SHARE = 0.005f;

    /** A spammy or multi-target art hit: a quarter of a percent, so the whole sweep stays small. */
    public static final float SPREAD_SHARE = 0.0025f;

    /** Targets below this maximum health take the flat art only; the slice would be noise. */
    public static final float MIN_TARGET_HEALTH = 40.0f;

    private WeaponArtDamage() {
    }

    /**
     * @param target the body the art hit
     * @param flat   the art's own damage for this hit
     * @param share  fraction of the target's maximum health this hit adds
     * @return {@code flat} plus the bounded percentage slice, or {@code flat} for a small body
     */
    public static float hit(LivingEntity target, float flat, float share) {
        if (target == null || share <= 0.0f
                || target.getMaxHealth() < MIN_TARGET_HEALTH) {
            return flat;
        }
        return ScalingDamage.percentPlusFlat(target, flat, share);
    }

    /** @return the flat hit plus {@link #HEAVY_SHARE} of the target's maximum health. */
    public static float heavy(LivingEntity target, float flat) {
        return hit(target, flat, HEAVY_SHARE);
    }

    /** @return the flat hit plus {@link #SPREAD_SHARE} of the target's maximum health. */
    public static float spread(LivingEntity target, float flat) {
        return hit(target, flat, SPREAD_SHARE);
    }
}
