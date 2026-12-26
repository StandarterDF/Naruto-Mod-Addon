package com.sekwah.narutoaddon.bridge;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.narutoaddon.capabilities.AddonNinjaData;
import com.sekwah.narutoaddon.events.GenjutsuEvents;


import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Proxy that exposes one of our abilities to the base mod's ability pipeline.
 * The base mod only knows about {@link BaseAbility}; this class wraps our
 * {@link Ability} and delegates every call, converting the ninja data along
 * the way.
 */
public class AbilityProxy extends com.sekwah.narutomod.abilities.Ability
        implements com.sekwah.narutomod.abilities.Ability.Toggled, com.sekwah.narutomod.abilities.Ability.Channeled, com.sekwah.narutomod.abilities.Ability.Cooldown, com.sekwah.narutomod.abilities.Ability.HandleEnded, Ability.ShiftCast {

    private static final Map<Ability, AbilityProxy> PROXY_BY_DELEGATE = new HashMap<>();

    /**
     * The holds whose opening upkeep has actually been paid, per caster.
     *
     * <p>The base packet can cast on release without ever charging when START and STOP arrive in
     * one server tick: no upkeep tick happens between them, so the loop that normally buys the
     * opening tick never sees the channel. The mark left by a paid opening tick lets
     * {@link #performServer(Player, com.sekwah.narutomod.capabilities.INinjaData, int)} tell a
     * hold that paid from one that never did, without charging twice.</p>
     */
    private static final Map<Player, Ability> OPENING_PAID = new WeakHashMap<>();

    private final Ability delegate;

    public AbilityProxy(Ability delegate) {
        this.delegate = delegate;
        PROXY_BY_DELEGATE.put(delegate, this);
    }

    public Ability getDelegate() {
        return delegate;
    }

    /**
     * Forwards the Shift the cast was pressed with to a delegate that actually reads it. The proxy
     * stands in the registry in place of the real technique, so the packet handler's
     * {@code instanceof ShiftCast} only ever sees this wrapper.
     */
    @Override
    public void castWithShift(Player player, boolean shift) {
        if (delegate instanceof Ability.ShiftCast shiftCast) {
            shiftCast.castWithShift(player, shift);
        }
    }

    public static AbilityProxy getProxy(Ability ability) {
        return ability == null ? null : PROXY_BY_DELEGATE.get(ability);
    }

    @Override
    public long defaultCombo() {
        return delegate.defaultCombo();
    }

    @Override
    public com.sekwah.narutomod.abilities.Ability.ActivationType activationType() {
        Ability.ActivationType t = delegate.activationType();
        return switch (t) {
            case INSTANT -> com.sekwah.narutomod.abilities.Ability.ActivationType.INSTANT;
            case TOGGLE -> com.sekwah.narutomod.abilities.Ability.ActivationType.TOGGLE;
            case CHANNELED -> com.sekwah.narutomod.abilities.Ability.ActivationType.CHANNELED;
        };
    }

    /**
     * Registry of adapter wrappers around the base mod's ninja data.
     *
     * <p>Stored as a {@link WeakHashMap}: Forge recreates the base capability
     * instance on respawn / clone (and the player object itself can be replaced),
     * so a strong reference would pin the dead capability (and its adapter)
     * in memory forever. With weak keys the entry becomes eligible for
     * collection as soon as no live code holds the base data anymore.
     */
    private static final Map<com.sekwah.narutomod.capabilities.INinjaData, AddonNinjaData> ADAPTERS = new WeakHashMap<>();

    public static void registerAdapter(com.sekwah.narutomod.capabilities.INinjaData base, AddonNinjaData adapter) {
        if (base != null && adapter != null) {
            ADAPTERS.put(base, adapter);
        }
    }

    public static void unregisterAdapter(com.sekwah.narutomod.capabilities.INinjaData base) {
        if (base != null) {
            ADAPTERS.remove(base);
        }
    }

    /**
     * Returns the adapter already registered for a base capability, or {@code null} when that
     * capability has none (not attached yet, or already unregistered).
     *
     * <p>Cheaper than resolving the addon capability off the player, so the base capability's own
     * tick can ask for its addon layer through this. Callers that do have the player at hand should
     * still fall back to {@code player.getCapability(NinjaCapabilityHandler.NINJA_DATA)}.</p>
     */
    public static AddonNinjaData adapterFor(com.sekwah.narutomod.capabilities.INinjaData base) {
        if (base == null) {
            return null;
        }
        return ADAPTERS.get(base);
    }

    private AddonNinjaData adapt(com.sekwah.narutomod.capabilities.INinjaData baseData) {
        if (baseData == null) {
            return null;
        }
        AddonNinjaData cached = ADAPTERS.get(baseData);
        if (cached == null) {
            cached = new AddonNinjaData(baseData, false);
            ADAPTERS.put(baseData, cached);
        }
        return cached;
    }

    /**
     * Whether this technique may start for this caster right now, asked without spending anything.
     *
     * <p>Needed because the base mod opens a channel without asking anything at all: its channel
     * packet goes straight to {@code NinjaData#setCurrentlyChanneledAbility}, and the first upkeep
     * tick is the first time anybody looks at the rules. By then the channel already exists, and the
     * base's loop hands a refused hold to {@code performServer} one tick later - which is how a
     * technique that was never learned, or whose eye was closed, still went off. The same road also
     * asked nothing about the cooldown, so a hold on cooldown opened and died on its first upkeep;
     * {@link Ability#canStartChannel} now answers that before the channel exists. See
     * {@code mixin/common/BaseChannelStartGateMixin}.</p>
     */
    public boolean allowsStart(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData) {
        AddonNinjaData data = adapt(ninjaData);
        if (data == null) {
            return true;
        }
        // A new hold starts with nothing paid, whatever the previous one of the same technique left.
        OPENING_PAID.remove(player);
        return com.sekwah.narutoaddon.abilities.CastGate.allows(player, data, delegate)
                && this.startOnlyGates(player, data)
                && delegate.canStartChannel(player, data);
    }

    /**
     * The rules the addon's own packets ask before a technique may start, gathered in one place:
     * the context combo's arm, the Byakugan tenketsu seal and the chakra cloak. They are start-only
     * on purpose - the same {@code handleCost} carries the upkeep of every running stance and hold,
     * and refusing that would strip a stance the caster is legitimately wearing.
     */
    private boolean startOnlyGates(Player player, AddonNinjaData data) {
        ResourceLocation id = com.sekwah.narutoaddon.registries.NarutoRegistries.ABILITIES.getKey(delegate);
        return com.sekwah.narutoaddon.abilities.CastGate.comboAllows(player, data, id)
                && com.sekwah.narutoaddon.abilities.CastGate.sealAllows(player, delegate)
                && com.sekwah.narutoaddon.abilities.CastGate.sixPathsAllows(player, data, delegate)
                && com.sekwah.narutoaddon.abilities.CastGate.cloakAllows(player, data, delegate);
    }

    /**
     * The cloak rule for a technique being cast from the base mod's combo road. Only an instant cast
     * is a start here: a stance or a hold reaches this method once a tick as its upkeep, and refusing
     * that would strip a stance the caster is legitimately wearing instead of blocking a new one.
     */
    private boolean cloakAllowsStart(Player player, AddonNinjaData data) {
        return delegate.activationType() != Ability.ActivationType.INSTANT
                || this.startOnlyGates(player, data);
    }

    @Override
    public boolean handleCost(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData, int chargeAmount) {
        AddonNinjaData data = adapt(ninjaData);
        // A held mind cannot draw on chakra, but a stance already worn is not a new cast: keep it
        // running without charging or stripping it while the illusion lasts.
        if (delegate.activationType() == Ability.ActivationType.TOGGLE
                && GenjutsuEvents.isUnderGenjutsu(player)) {
            return true;
        }
        if (!com.sekwah.narutoaddon.abilities.CastGate.allows(player, data, delegate)) {
            // A running hold refused on a later tick is closed by the base right after this; that is
            // a server-side end and must not paint "you stopped holding" over the gate's reason.
            if (chargeAmount != 0) {
                ChannelEnd.markSilent(player);
            }
            // A refused opening tick means the hold never paid for anything: close it before the
            // base loop can hand it to performServer. Refusals of a paid hold keep the base's own
            // behaviour.
            this.endUnpaidChannel(player, ninjaData, chargeAmount);
            return false;
        }
        if (data != null && !this.cloakAllowsStart(player, data)) {
            if (chargeAmount != 0) {
                ChannelEnd.markSilent(player);
            }
            this.endUnpaidChannel(player, ninjaData, chargeAmount);
            return false;
        }
        boolean paid = delegate.handleCost(player, data, chargeAmount);
        if (paid) {
            if (chargeAmount == 0) {
                OPENING_PAID.put(player, delegate);
            }
        } else {
            // The base loop closes the channel itself right after a refused upkeep tick and would
            // print "you stopped holding" over the reason the technique just gave. The close is a
            // server-side refusal, not a release, so it is marked silent first.
            if (chargeAmount != 0) {
                ChannelEnd.markSilent(player);
            }
            this.endUnpaidChannel(player, ninjaData, chargeAmount);
        }
        return paid;
    }

    @Override
    public boolean handleCost(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData) {
        AddonNinjaData data = adapt(ninjaData);
        if (delegate.activationType() == Ability.ActivationType.TOGGLE
                && GenjutsuEvents.isUnderGenjutsu(player)) {
            return true;
        }
        if (!com.sekwah.narutoaddon.abilities.CastGate.allows(player, data, delegate)) {
            return false;
        }
        if (data != null && !this.cloakAllowsStart(player, data)) {
            return false;
        }
        return delegate.handleCost(player, data);
    }

    /**
     * Ends a hold whose very first upkeep tick could not be paid for.
     *
     * <p>The base mod reads a refused upkeep as "the chakra ran out" and hands the hold to
     * {@code performServer} one tick later, so a technique that never charged anything was still
     * cast - a free rock, a free wall, a free sweep for a caster standing on an empty bar. Clearing
     * the hold here means there is nothing left to hand over. Later refusals keep the base's
     * behaviour on purpose: a hold that really ran and then ran dry still gets its charged result.</p>
     */
    private void endUnpaidChannel(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData,
                                  int chargeAmount) {
        if (chargeAmount != 0
                || delegate.activationType() != Ability.ActivationType.CHANNELED
                || ninjaData == null || player == null) {
            return;
        }
        // The opening tick was refused, so this is a server-side end and the reason was just
        // printed by the technique: do not paint "you stopped holding" over it.
        ChannelEnd.markSilent(player);
        ninjaData.setCurrentlyChanneledAbility(player, null);
    }

    @Override
    public boolean logInChat() {
        return delegate.logInChat();
    }

    @Override
    public SoundEvent castingSound() {
        return delegate.castingSound();
    }

    @Override
    public SoundEvent castingFailSound() {
        return delegate.castingFailSound();
    }

    @Override
    public String getTranslationKey(com.sekwah.narutomod.capabilities.INinjaData ninjaData) {
        return delegate.getTranslationKey(adapt(ninjaData));
    }

    @Override
    public String getTranslationKey(com.sekwah.narutomod.capabilities.INinjaData ninjaData, int ticksActive) {
        return delegate.getTranslationKey(adapt(ninjaData), ticksActive);
    }

    @Override
    public void performServer(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData, int ticksActive) {
        if (!this.payOpeningTickIfSkipped(player, ninjaData, ticksActive)) {
            OPENING_PAID.remove(player, delegate);
            return;
        }
        com.sekwah.narutoaddon.util.TechniqueDamage.run(player, delegate,
                () -> delegate.performServer(player, adapt(ninjaData), ticksActive));
        OPENING_PAID.remove(player, delegate);
        creditKeyCast(player, ninjaData);
    }

    /**
     * Buys the opening upkeep of a hold that never ran one.
     *
     * <p>The base packet releases a hold without charging when START and STOP arrive inside one
     * server tick: the upkeep tick that would have paid the opening was never executed, so
     * {@code performServer} would hand out the technique for free. Only those releases are asked to
     * pay here; a hold whose opening tick was paid keeps its result untouched, even when the base
     * loop ends it on its first tick. A refused payment closes the hold silently, exactly as a
     * refused opening tick does.</p>
     *
     * @return true when the release may be performed
     */
    private boolean payOpeningTickIfSkipped(Player player,
                                            com.sekwah.narutomod.capabilities.INinjaData ninjaData,
                                            int ticksActive) {
        if (ticksActive != 0 || delegate.activationType() != Ability.ActivationType.CHANNELED
                || OPENING_PAID.get(player) == delegate) {
            return true;
        }
        if (this.handleCost(player, ninjaData, 0)) {
            return true;
        }
        // handleCost already printed the reason and marked the end silent.
        ChannelEnd.markSilent(player);
        return false;
    }

    @Override
    public void performServer(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData) {
        com.sekwah.narutoaddon.util.TechniqueDamage.run(player, delegate,
                () -> delegate.performServer(player, adapt(ninjaData)));
        creditKeyCast(player, ninjaData);
    }

    /**
     * Credits the mastery for a cast that came in through the base mod's combo keys.
     *
     * <p>The base packets run {@code performServer} and stop there - they were written before the
     * addon existed and know nothing about mastery. A mixin arms one credit when such a packet is
     * received (before its work is queued); this consumes the arm. Without it a technique whose
     * combo is not part of a {@code ComboGroup} could only ever be trained from the jutsu menu.</p>
     */
    private void creditKeyCast(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData) {
        if (!PendingCastCredit.claim(player, this)) {
            return;
        }
        AddonNinjaData data = adapt(ninjaData);
        if (data != null) {
            delegate.recordMastery(player, data);
            if (delegate.activationType() == Ability.ActivationType.CHANNELED) {
                NarutoAdvancements.onChanneledCast(player, delegate);
            }
        }
    }

    public boolean canStartToggle(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData) {
        return delegate.canStartToggle(player, adapt(ninjaData));
    }

    // Toggled
    @Override
    public void performToggleClient(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData) {
        if (delegate instanceof Ability.Toggled t) {
            t.performToggleClient(player, adapt(ninjaData));
        }
    }

    // Channeled
    @Override
    public boolean canActivateBelowMinCharge() {
        if (delegate instanceof Ability.Channeled c) {
            return c.canActivateBelowMinCharge();
        }
        return com.sekwah.narutomod.abilities.Ability.Channeled.super.canActivateBelowMinCharge();
    }

    @Override
    public boolean useChargedMessages() {
        if (delegate instanceof Ability.Channeled c) {
            return c.useChargedMessages();
        }
        return com.sekwah.narutomod.abilities.Ability.Channeled.super.useChargedMessages();
    }

    @Override
    public boolean hideChannelMessages() {
        if (delegate instanceof Ability.Channeled c) {
            return c.hideChannelMessages();
        }
        return com.sekwah.narutomod.abilities.Ability.Channeled.super.hideChannelMessages();
    }

    @Override
    public void handleChannelling(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData, int ticksChanneled) {
        if (delegate instanceof Ability.Channeled c) {
            c.handleChannelling(player, adapt(ninjaData), ticksChanneled);
        }
    }

    // Cooldown
    @Override
    public int getCooldown() {
        if (delegate instanceof Ability.Cooldown c) {
            return c.getCooldown();
        }
        return 0;
    }

    @Override
    public boolean checkCooldown(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData, String translationKey) {
        if (delegate instanceof Ability.Cooldown c) {
            return c.checkCooldown(player, adapt(ninjaData), translationKey);
        }
        return com.sekwah.narutomod.abilities.Ability.Cooldown.super.checkCooldown(player, ninjaData, translationKey);
    }

    @Override
    public void registerCooldown(com.sekwah.narutomod.capabilities.INinjaData ninjaData, String translationKey) {
        if (delegate instanceof Ability.Cooldown c) {
            c.registerCooldown(null, adapt(ninjaData), translationKey);
        } else {
            com.sekwah.narutomod.abilities.Ability.Cooldown.super.registerCooldown(ninjaData, translationKey);
        }
    }

    // HandleEnded
    @Override
    public void handleAbilityEnded(Player player, com.sekwah.narutomod.capabilities.INinjaData ninjaData, int ticksActive) {
        AddonNinjaData data = adapt(ninjaData);
        if (delegate instanceof Ability.HandleEnded h) {
            h.handleAbilityEnded(player, data, ticksActive);
        }
        // The base packet only removes the entry in its own set. A stance switched on from the jutsu
        // menu lives in the addon layer's set instead, so the same press would only add it to both
        // sets and the next one would stop paying but never stop showing. Clear this side too.
        com.sekwah.narutoaddon.abilities.ToggleState.clear(
                data, com.sekwah.narutoaddon.abilities.NarutoAbilities.idOf(delegate));
    }
}
