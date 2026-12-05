package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Keeps a player's incoming damage from collapsing below a fixed share of the blow that arrived.
 *
 * <p>Six Paths, the Gudodama shell, Resistance and further addon listeners can each multiply an
 * incoming hit. Left alone they stack into a near-immune late-game body: a 20 point blow reduced
 * three times over (0.5 x 0.8 x 0.4) lands for 3.2, which is 16% of what was swung. This pair of
 * listeners puts a floor under that stack. It is an <em>incoming</em> guard only: nothing here reads
 * or changes the damage the player deals, and vanilla armour, Resistance and Protection still apply
 * afterwards to whatever survives.</p>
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
        if (event.getSource().getEntity() instanceof Player attacker
                && event.getEntity() instanceof Player victim
                && Friends.areFriends(attacker, victim)) {
            return;
        }
        float floor = raw * DR_FLOOR;
        if (event.getAmount() < floor) {
            event.setAmount(floor);
        }
    }
}
