package com.sekwah.narutoaddon.util;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Marks the damage sources of automatic area bursts so ModePower does not inflate them.
 *
 * <p>{@link com.sekwah.narutoaddon.events.ModePowerEvents} scales any blow it can trace back to a
 * player. That is right for a hand, a blade or a technique the player aimed: the mode is chakra in
 * the caster's body. It is wrong for a burst that simply happens around them - the Gudodama shock,
 * the Tenseigan meteor, the Dharma splash. Those already carry their own numbers, and multiplying
 * each extra victim by the caster's modes makes a crowd fight scale faster than a duel.</p>
 *
 * <p>The mark lives on the source object, never on the player: the same player also swings a sword
 * and casts aimed techniques, and neither of those may be exempted. Sources are created per hit, so
 * identity is enough. Ordinary {@code playerAttack} and {@code indirectMagic} techniques are left
 * untouched, as are cloak strikes whose source has no attributer at all.</p>
 */
public final class AutoBurstSources {

    private static final Set<DamageSource> MARKED = Collections.newSetFromMap(
            Collections.synchronizedMap(new IdentityHashMap<DamageSource, Boolean>()));

    private AutoBurstSources() {
    }

    /** @return whether this exact source belongs to an automatic burst being dealt right now. */
    public static boolean isMarked(DamageSource source) {
        return source != null && MARKED.contains(source);
    }

    /**
     * Deals one hit from a marked source. Use only for automatic area bursts; aimed attacks must keep
     * a plain {@code hurt} call. The mark is removed in a finally block, so a canceled or throwing hit
     * cannot leave later blows exempt by accident.
     */
    public static boolean hurt(LivingEntity target, DamageSource source, float amount) {
        MARKED.add(source);
        try {
            return target.hurt(source, amount);
        } finally {
            MARKED.remove(source);
        }
    }
}
