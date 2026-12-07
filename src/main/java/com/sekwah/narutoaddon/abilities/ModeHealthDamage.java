package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.size.EntitySize;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.util.ModePower;
import net.minecraft.world.entity.player.Player;
import javax.annotation.Nullable;

/**
 * The percentage of a target's maximum health a caster's blow adds on top of the ordinary damage,
 * when a mode or a dojutsu is open.
 *
 * <p>Dojutsu have their own weight: the higher the eye in its school, the larger the base slice.
 * Tenseigan (the Byakugan's continuation) pays 0.75&nbsp;%, Byakugan 0.60&nbsp;%, Rinnegan 0.50&nbsp;%,
 * Sharingan 0.30&nbsp;% and Senrigan 0.25&nbsp;%. A body mode with no eye (Susanoo, Kamui phase) uses
 * the plain 0.25&nbsp;% base. On top of that base the remaining {@link ModePower} weight adds
 * {@code 0.5 % × power}, so a capped stack reaches 1.5&nbsp;%.</p>
 *
 * <p>The Dharma Eye is different: its slice follows the caster's body size, from 0.25&nbsp;% at
 * 0.5&times; to 3.5&nbsp;% at 5&times;, and is hard-capped at 3.5&nbsp;%.</p>
 *
 * <p>The Eight Gates already scale a blow through their own events: 1&ndash;6 gates here give the base
 * 0.25&nbsp;%, but the 7th and 8th gate <em>with an empty hand</em> return 0 so the dedicated
 * {@code EightGatesHealthDamageEvents} (1&nbsp;% / 5&nbsp;%) is the only source. With a weapon in hand
 * the gates pay the base 0.25&nbsp;% like any other mode.</p>
 */
public final class ModeHealthDamage {

    private ModeHealthDamage() {
    }

    /**
     * @param player    the attacker whose modes are being read
     * @param data      the attacker's ninja data
     * @param emptyHand whether the blow is struck with an empty main hand
     * @return the fraction of the target's maximum health to add (0.0025 = 0.25 %)
     */
    public static float share(@Nullable Player player, @Nullable INinjaData data, boolean emptyHand) {
        if (player == null || data == null) {
            return 0.0f;
        }
        int gates = data.getGateCount();
        if (emptyHand && gates >= 7) {
            // The 7th and 8th gate pay their own 1 % / 5 % through EightGatesHealthDamageEvents.
            return 0.0f;
        }
        if (gates > 0) {
            return 0.0025f;
        }
        if (!anyMode(player, data)) {
            return 0.0f;
        }

        // Each eye school has its own base slice; no eye (body modes, Susanoo, Kamui phase) keeps 0.25 %.
        boolean dharma = false;
        float eyeBase;
        if (TenseiganAbility.isActive(data)) {
            eyeBase = 0.0075f;
        } else if (ByakuganAbility.isActive(data)) {
            eyeBase = 0.0060f;
        } else if (RinneganAbility.isActive(data)) {
            eyeBase = 0.0050f;
        } else if (DharmaEyeAbility.isActive(data)) {
            float scale = EntitySize.get(player);
            float t = Math.max(0.0f, Math.min(1.0f,
                    (scale - EntitySize.MIN) / (EntitySize.MAX - EntitySize.MIN)));
            eyeBase = 0.0025f + t * (0.035f - 0.0025f);
            dharma = true;
        } else if (SharinganAbility.isActive(data)) {
            eyeBase = 0.0030f;
        } else if (SenriganAbility.isActive(data)) {
            eyeBase = 0.0025f;
        } else {
            eyeBase = 0.0025f;
        }

        // Strip the eye's own contribution from ModePower so its weight is not counted twice.
        float power = ModePower.bonus(player, data);
        if (TenseiganAbility.isActive(data)) {
            power -= NarutoConfig.modeDamageTenseigan;
        }
        if (DharmaEyeAbility.isActive(data)) {
            power -= NarutoConfig.modeDamageDharma;
        }
        power = Math.max(0.0f, power);

        float share = eyeBase + power * 0.005f;
        if (dharma) {
            share = Math.min(0.035f, share);
        }
        return share;
    }

    /**
     * @return whether any protective stance is currently up: a body mode, an eye, Sage, Susanoo,
     *         the Truth-Seeking form or the Will. The eight gates are a counter rather than a
     *         toggle and are checked by the caller with {@code getGateCount()}; this method is
     *         shared with the incoming-damage cap so both places read the same list of modes.
     */
    public static boolean anyMode(Player player, INinjaData data) {
        return data.isSageMode()
                || ModeBus.hasMajor(data)
                || SharinganAbility.isActive(data)
                || RinneganAbility.isActive(data)
                || ByakuganAbility.isActive(data)
                || TenseiganAbility.isActive(data)
                || DharmaEyeAbility.isActive(data)
                || SenriganAbility.isActive(data)
                || SusanooAbility.isActive(data)
                || OtsutsukiWillAbility.isActive(data)
                || GudodamaFormAbility.isActive(data);
    }
}
