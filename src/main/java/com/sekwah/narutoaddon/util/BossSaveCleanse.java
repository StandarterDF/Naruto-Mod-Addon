package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.jutsus.BlackRodThrowAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KotoamatsukamiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KuraiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TsukuyomiAbility;
import com.sekwah.narutoaddon.capabilities.enemychakra.EnemyChakra;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.events.BlackRodEvents;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.item.weapons.NuibariItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;

/**
 * Removes lingering hostile statuses when a boss is saved or slips away.
 *
 * <p>Only bosses use this: a boss's own death saves (Izanagi, clone sacrifice) and substitutions
 * clear black flame and hostile effects. The same events on a player, a clone or an ordinary mob
 * leave those statuses alone. Effects kept in persistent data (Amaterasu, Tsukuyomi, genjutsu,
 * Kotoamatsukami, Black Rod pin, bleeding, silence) are cleared explicitly, because removing
 * MobEffects alone would leave them behind. Positive effects are left alone.</p>
 */
public final class BossSaveCleanse {

    /** Sleep marker owned by the base mod / genjutsu; it also switches a mob's AI off. */
    private static final String SLEEP_TAG = "narutomod:nemuri_until";

    /** Tsukuyomi stun put on a mob by the mob-jutsu copy of the technique. */
    private static final String MOB_TSUKUYOMI_TAG = "narutoaddon:mob_tsukuyomi_until";

    private BossSaveCleanse() {
    }

    /**
     * Clears black flame and every hostile status from a boss saved or substituted.
     * Players, clones and ordinary mobs are ignored.
     */
    public static void cleanseBoss(LivingEntity entity) {
        if (!(entity instanceof Mob mob) || mob.level().isClientSide || !isBoss(mob)) {
            return;
        }
        CompoundTag data = mob.getPersistentData();

        // Black flame lives in persistent data, not in MobEffects.
        AmaterasuEvents.extinguish(mob);
        mob.clearFire();
        mob.setRemainingFireTicks(0);

        // Genjutsu holds and their chains. A mob with no illusion is left alone here:
        // GenjutsuEvents.clear also drops the mob's current attack target.
        if (GenjutsuEvents.isUnderGenjutsu(mob)) {
            GenjutsuEvents.clear(mob);
        }
        // Kotoamatsukami and Kurai have their own tags besides the shared genjutsu hold.
        data.remove(KotoamatsukamiAbility.UNTIL_TAG);
        data.remove(KotoamatsukamiAbility.SOURCE_TAG);
        data.remove(MobArts.TAG_KOTO_UNTIL);
        data.remove(MobArts.TAG_KOTO_SOURCE);
        data.remove(KuraiAbility.UNTIL_TAG);

        // Tsukuyomi: the timestamp blocks healing and, on mobs, the AI flag freezes them.
        boolean hadStun = data.contains(TsukuyomiAbility.STUN_TAG);
        data.remove(TsukuyomiAbility.STUN_TAG);
        boolean hadMobStun = data.contains(MOB_TSUKUYOMI_TAG);
        data.remove(MOB_TSUKUYOMI_TAG);
        if (hadStun || hadMobStun) {
            mob.setNoAi(false);
        }

        // Sleep from the base mod wears the same "no AI while the tag lives" shape.
        boolean wasAsleep = data.contains(SLEEP_TAG);
        data.remove(SLEEP_TAG);
        if (wasAsleep) {
            mob.setNoAi(false);
        }

        // Black Rod pin anchors the body in place and must go with the rest of the hostile state.
        if (data.contains(BlackRodThrowAbility.PIN_UNTIL_KEY)) {
            BlackRodEvents.clearPin(data);
        }

        // Persistent bleed and Nuibari thread feeding their damage ticks.
        data.remove(CamelliaDanceAbility.BLEED_TAG);
        data.remove(CamelliaDanceAbility.BLEED_BY_TAG);
        data.remove(NuibariItem.THREAD_BY_TAG);

        // The hidden-pool silence is another persistent hostile state.
        EnemyChakra.silence(mob, 0);

        // Ordinary negative MobEffects (blindness, slowness, poison, wither, weakness, ...).
        for (MobEffectInstance effect : new ArrayList<>(mob.getActiveEffects())) {
            if (effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                mob.removeEffect(effect.getEffect());
            }
        }
    }

    /** True for vanilla bosses, large bodies and cartographer bounty targets. */
    public static boolean isBoss(Mob mob) {
        return MobArts.isContractTarget(mob) || MobArts.isBossBody(mob);
    }
}
