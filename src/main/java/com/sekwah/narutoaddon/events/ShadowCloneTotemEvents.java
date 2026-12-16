package com.sekwah.narutoaddon.events;

/**
 * Retired duplicate of the clone totem-of-undying handler.
 *
 * <p>The behaviour used to live here and in {@link ShadowCloneEvents#onLethalDamage} at the same
 * time: two HIGHEST handlers on the same {@code LivingDamageEvent}, each with its own totem spending
 * code, and this one also sent its own particles and sound on top of the vanilla totem event byte.
 * The single implementation is now {@link ShadowCloneEvents#onLethalDamage} together with
 * {@code ShadowCloneEntity#useTotemOfUndying}.</p>
 *
 * <p>The class is kept as an empty placeholder on purpose: deleting the source would leave the old
 * compiled class in {@code build/classes} until a clean build, and Forge would keep registering the
 * stale duplicate handler.</p>
 */
public final class ShadowCloneTotemEvents {

    private ShadowCloneTotemEvents() {
    }
}
