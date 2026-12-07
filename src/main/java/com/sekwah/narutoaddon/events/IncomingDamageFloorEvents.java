package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.ModeHealthDamage;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Two guards on a player's incoming damage: a floor under addon-side mitigation and a ceiling
 * against a single blow deleting a caster who is wearing a stance.
 *
 * <p>Six Paths, the Gudodama shell, Resistance and further addon listeners can each multiply an
 * incoming hit. Left alone they stack into a near-immune late-game body: a 20 point blow reduced
 * three times over (0.5 x 0.8 x 0.4) lands for 3.2, which is 16% of what was swung. This pair of
 * listeners puts a floor under that stack. It is an <em>incoming</em> guard only: nothing here reads
 * or changes the damage the player deals, and vanilla armour, Resistance and Protection still apply
 * afterwards to whatever survives.</p>
 *
 * <p>The second guard is the opposite problem: a modpack that levels mobs (AutoLeveling adds flat
 * attack damage per level, L2 Hostility multiplies it again) can make a normal enderman swing for
 * hundreds. No percentage reduction saves a 20 HP body from that, because the floor below still
 * leaves 35% of the raw blow at the event stage and magic skips armour. While a stance is up, a
 * single hit from another entity is therefore capped at
 * {@link NarutoConfig#modeIncomingDamageCapPercent} of the caster's maximum health, on both the
 * hurt and the post-armour damage event. It is not immunity: several blows still kill, and a
 * caster's own costs and anonymous scripted damage are left alone.</p>
 *
 * <p>The raw amount is captured at HIGHEST, before any reducer runs, and compared at LOWEST, after
 * every reducer has run. Entries are keyed by the event instance rather than by the victim: a listener
 * in the middle of the chain may deal another blow to the same player (a cloak's counter-swing, for
 * example), and a map keyed by player would let that nested event overwrite the outer amount. Each
 * event object makes exactly one HIGHEST-to-LOWEST pass, so a nested event gets its own entry.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class IncomingDamageFloorEvents {

    /** The smallest share of the incoming blow addon-side mitigation may leave, before armour. */
    public static final float DR_FLOOR = 0.35f;

    /** Per-event raw amounts; identity keys keep reentrant blows from sharing one value. */
    private static final Map<LivingHurtEvent, Float> RAW_AMOUNTS =
            Collections.synchronizedMap(new IdentityHashMap<LivingHurtEvent, Float>());

    private IncomingDamageFloorEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void rememberRaw(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        RAW_AMOUNTS.put(event, event.getAmount());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void applyFloor(LivingHurtEvent event) {
        Float raw = RAW_AMOUNTS.remove(event);
        if (raw == null || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getSource().getEntity() instanceof Player attacker
                && Friends.areFriends(attacker, player)) {
            return;
        }
        float floor = raw * DR_FLOOR;
        if (event.getAmount() < floor) {
            event.setAmount(floor);
        }
        applyModeDamageCap(event, player);
    }

    /**
     * Stops a single external blow from deleting a caster who is wearing a stance. Heavy modpack
     * scaling (AutoLeveling adds a flat attack-damage bonus per level, L2 Hostility multiplies it by
     * its own level) can push a normal mob past the point where a percentage reduction matters: at
     * eight gates the event stage still leaves 35% of the raw hit, and Resistance 80% then leaves
     * 7%, so anything above roughly 286 raw damage still kills a 20 HP body. The cap makes the
     * promise of a mode a promise: from full health, one blow cannot kill. It is applied after the
     * floor above so it always wins, and only to a blow that has another entity behind it, which
     * leaves a caster's own scripted costs and anonymous magic untouched.
     */
    private static void applyModeDamageCap(LivingHurtEvent event, Player player) {
        applyModeDamageCap(player, event.getSource().getEntity(), event.getAmount(),
                event::setAmount);
    }

    /**
     * The same cap on the post-armour event: L2 Damage Tracker rewrites the amount again at
     * {@code LivingDamageEvent}, so a caster whose stance already ate the blow must not be handed a
     * fresh raw number one stage later. Both hooks are idempotent - the smaller value wins.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void applyDamageCap(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.isCanceled()) {
            return;
        }
        if (event.getSource().getEntity() instanceof Player attacker
                && Friends.areFriends(attacker, player)) {
            return;
        }
        applyModeDamageCap(player, event.getSource().getEntity(), event.getAmount(),
                event::setAmount);
    }

    private static void applyModeDamageCap(Player player, Entity attacker, float amount,
                                           AmountSetter setter) {
        float capFraction = NarutoConfig.modeIncomingDamageCap;
        if (capFraction <= 0.0f || amount <= 0.0f) {
            return;
        }
        if (attacker == null || attacker == player) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        if (ninjaData.getGateCount() <= 0 && !ModeHealthDamage.anyMode(player, ninjaData)) {
            return;
        }
        float cap = player.getMaxHealth() * capFraction;
        if (amount > cap) {
            setter.set(cap);
        }
    }

    /** Primitive setter so the per-hit cap does not box a float on every blow. */
    @FunctionalInterface
    private interface AmountSetter {
        void set(float amount);
    }
}
