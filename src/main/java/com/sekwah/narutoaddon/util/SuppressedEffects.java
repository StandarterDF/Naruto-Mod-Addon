package com.sekwah.narutoaddon.util;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Lends effects to a body and gives back whatever they had to cover.
 *
 * <p>Vanilla only remembers a covered effect when the newcomer is <em>stronger</em>: a plain
 * {@link MobEffectInstance#update(MobEffectInstance)} of the same level with a longer duration just
 * rewrites the timer, and {@link Player#removeEffect(MobEffect)} then deletes the whole slot. A
 * potion with ten seconds left, or another mode's buff, is silently swallowed by a temporary
 * twenty-second application and never comes back.</p>
 *
 * <p>This keeps a copy of whatever a source found in the slot the first time it applied, and hands
 * it back when the source lets go. The copy keeps its original duration but loses the time it spent
 * covered: an effect that would already have run out is not resurrected. Only a slot that still
 * carries this source's own application - its very instance, or a copy another source handed back
 * with the same signature - is taken off, so a potion or a mode that replaced it in the meantime is
 * left alone. Sources are independent, so several modes may cover the same effect without one
 * release stealing another's claim.</p>
 *
 * <p>Claims are shell state, not body state: they are keyed by player UUID but are dropped on
 * logout, on a clone (respawn or any other new body) and when the server stops, so a snapshot can
 * never be restored onto a body or a world it was not taken from. Dropping a claim is bookkeeping
 * only; the effects themselves are still cleaned up by the source's own release path.</p>
 */
public final class SuppressedEffects {

    /** One source's hold on one effect slot. */
    private record Slot(String source, MobEffect effect) {
    }

    /**
     * What a source found in the slot, what it applied, and the live instance it left there.
     *
     * <p>Package-private, together with {@link #isOwnSlot}, so the regression harness in {@code tmp}
     * can exercise the ownership rule without a running game.</p>
     */
    static final class Claim {
        @Nullable
        private final MobEffectInstance covered;
        private final long coveredAt;
        private final int amplifier;
        private final int duration;
        private final boolean ambient;
        private final boolean visible;
        private final boolean showIcon;
        @Nullable
        MobEffectInstance own;

        Claim(@Nullable MobEffectInstance covered, long coveredAt, MobEffectInstance applied) {
            this.covered = covered;
            this.coveredAt = coveredAt;
            this.amplifier = applied.getAmplifier();
            this.duration = applied.getDuration();
            this.ambient = applied.isAmbient();
            this.visible = applied.isVisible();
            this.showIcon = applied.showIcon();
        }

        /** Full signature: level, display flags and the duration ceiling of this application. */
        private boolean matchesSignature(MobEffectInstance current) {
            return SuppressedEffects.matchesSignature(current, amplifier, duration, ambient,
                    visible, showIcon);
        }

        /** Level and time only: a display flag may have been nudged without a takeover. */
        private boolean matchesCore(MobEffectInstance current) {
            return current.getAmplifier() == amplifier && withinDuration(current, duration);
        }
    }

    /**
     * Server-side only, keyed by player UUID rather than by entity: an entity id is recycled and
     * would let a fresh body inherit a stale claim. A claim lives for the few seconds a mode holds
     * its effects and is dropped as soon as the source lets go.
     */
    private static final Map<UUID, Map<Slot, Claim>> CLAIMS = new HashMap<>();

    private SuppressedEffects() {
    }

    /**
     * Applies an effect on behalf of a source, remembering what it covered the first time.
     *
     * <p>Repeated calls while the source is up only refresh the live instance; the remembered
     * effect is never overwritten by the source's own effect. An effect that already carries the
     * exact signature of this application (the body kept it through a relog or a reload) counts as
     * the source's own, not as somebody else's buff to give back later.</p>
     */
    public static void apply(Player player, String source, MobEffectInstance instance) {
        if (player.level().isClientSide) {
            return;
        }
        MobEffect effect = instance.getEffect();
        Map<Slot, Claim> claims = CLAIMS.computeIfAbsent(player.getUUID(),
                ignored -> new HashMap<>());
        Slot slot = new Slot(source, effect);
        Claim claim = claims.get(slot);
        boolean fresh = claim == null;
        if (fresh) {
            MobEffectInstance current = player.getEffect(effect);
            MobEffectInstance covered = current == null || looksLikeOwn(current, instance)
                    ? null : new MobEffectInstance(current);
            claim = new Claim(covered, player.level().getGameTime(), instance);
            claims.put(slot, claim);
        }
        if (player.addEffect(instance)) {
            claim.own = player.getEffect(effect);
        } else if (fresh) {
            // The slot already held something the application could not beat, so nothing was
            // covered and nothing is owed back.
            claims.remove(slot);
            if (claims.isEmpty()) {
                CLAIMS.remove(player.getUUID());
            }
        }
    }

    /**
     * Hands the slot back: this source's application is taken off (while the slot still carries it,
     * by instance or by signature) and the effect it covered is restored with only the time it
     * actually had left.
     *
     * <p>When no claim is remembered - a relog or a reload dropped it - all that can be done
     * safely is to take off an instance that still matches this source's exact signature, so the
     * mode does not leave its buffs behind.</p>
     */
    public static void release(Player player, String source, MobEffectInstance prototype) {
        if (player.level().isClientSide) {
            return;
        }
        MobEffect effect = prototype.getEffect();
        Map<Slot, Claim> claims = CLAIMS.get(player.getUUID());
        Claim claim = claims == null ? null : claims.remove(new Slot(source, effect));
        if (claims != null && claims.isEmpty()) {
            CLAIMS.remove(player.getUUID());
        }
        MobEffectInstance current = player.getEffect(effect);
        if (claim == null) {
            if (current != null && looksLikeOwn(current, prototype)) {
                player.removeEffect(effect);
            }
            return;
        }
        if (current != null) {
            if (!isOwnSlot(current, claim)) {
                // Something else holds the slot now; taking it off would steal that effect.
                return;
            }
            player.removeEffect(effect);
        }
        restore(player, claim);
    }

    /**
     * Forgets everything remembered for a player without touching the body. Called when the player
     * leaves and when a clone makes them a new body: a claim belongs to the shell that took it, not
     * to the account.
     */
    public static void forget(Player player) {
        if (player != null) {
            CLAIMS.remove(player.getUUID());
        }
    }

    /**
     * Forgets every claim. A stopped server must not carry snapshots into the next world, even for
     * the same account.
     */
    public static void forgetAll() {
        CLAIMS.clear();
    }

    /**
     * Whether the slot still carries this source's own application.
     *
     * <p>Identity alone is not enough and not always available. A stronger source can take over the
     * very same instance through {@link MobEffectInstance#update(MobEffectInstance)}, and a source
     * that covered this effect can hand back a <em>copy</em> with a new identity. So the very
     * instance is accepted while its core (level and time) is intact - display flags may have been
     * nudged by another application without a real takeover - and any other instance is accepted
     * only when it carries the full signature this source applied. A foreign effect that differs in
     * level, duration or flags is never taken off.</p>
     */
    static boolean isOwnSlot(MobEffectInstance current, Claim claim) {
        return current == claim.own ? claim.matchesCore(current) : claim.matchesSignature(current);
    }

    /**
     * Whether an effect looks exactly like the one this source applies: same level, same display
     * flags and no longer than the application itself. A player's potion is visible, so it does not
     * pass; a leftover or a restored copy of this very source does.
     */
    private static boolean looksLikeOwn(MobEffectInstance current, MobEffectInstance applied) {
        return matchesSignature(current, applied.getAmplifier(), applied.getDuration(),
                applied.isAmbient(), applied.isVisible(), applied.showIcon());
    }

    /** @return whether {@code current} carries the level, flags and duration ceiling given. */
    private static boolean matchesSignature(MobEffectInstance current, int amplifier, int duration,
                                            boolean ambient, boolean visible, boolean showIcon) {
        if (current.getAmplifier() != amplifier
                || current.isAmbient() != ambient
                || current.isVisible() != visible
                || current.showIcon() != showIcon) {
            return false;
        }
        return withinDuration(current, duration);
    }

    /** @return whether the effect is no longer than the application (or infinite when it was). */
    private static boolean withinDuration(MobEffectInstance current, int duration) {
        return duration < 0
                ? current.isInfiniteDuration()
                : !current.isInfiniteDuration() && current.getDuration() <= duration;
    }

    /** Gives back a covered effect, minus the time it was covered, unless it has run out. */
    private static void restore(Player player, Claim claim) {
        MobEffectInstance covered = claim.covered;
        if (covered == null) {
            return;
        }
        int duration = covered.getDuration();
        if (!covered.isInfiniteDuration()) {
            long elapsed = Math.max(0L, player.level().getGameTime() - claim.coveredAt);
            duration -= (int) Math.min(Integer.MAX_VALUE, elapsed);
            if (duration <= 0) {
                return;
            }
        }
        player.addEffect(new MobEffectInstance(covered.getEffect(), duration,
                covered.getAmplifier(), covered.isAmbient(), covered.isVisible(),
                covered.showIcon()));
    }
}
