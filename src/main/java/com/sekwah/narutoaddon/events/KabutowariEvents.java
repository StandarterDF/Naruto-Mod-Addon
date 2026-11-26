package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.item.weapons.KabutowariItem;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * Kabutowari: the hammer that cracks guards.
 *
 * <p>Every landed blow leaves a Shatter stack on the victim that lets a share of the armour's
 * reduction be bypassed, so the hammer gets stronger the longer it is swung at the same target.
 * A raised shield does not stop it: the block is emptied and the shield is put on a short cooldown.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class KabutowariEvents {

    private KabutowariEvents() {
    }

    /**
     * @return the player who both caused the damage and was its direct source, so a real swing or
     *         ground slam. A projectile keeps the shooter as {@code getEntity()} but the arrow as
     *         {@code getDirectEntity()}, so an arrow loosed before the hammer was drawn never counts
     *         as a hammer hit.
     */
    @Nullable
    private static Player meleeAttacker(DamageSource source) {
        if (source.getDirectEntity() instanceof Player player && source.getEntity() == player) {
            return player;
        }
        return null;
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        LivingEntity victim = event.getEntity();
        Player attacker = meleeAttacker(event.getSource());
        if (attacker == null) {
            return;
        }
        ItemStack held = attacker.getMainHandItem();
        if (!(held.getItem() instanceof KabutowariItem)) {
            return;
        }

        KabutowariItem.applyShatter(victim, 1);

        float raw = event.getAmount() + KabutowariItem.damageBonus(held);
        float pierce = KabutowariItem.shatterPierce(victim);
        event.setAmount(piercedAmount(raw, victim, event.getSource(), pierce));

        // Only a properly charged swing teaches the hammer anything; click spam must not.
        if (attacker.getAttackStrengthScale(0.5f) >= 0.9f) {
            KabutowariItem.addBreak(held, victim.getArmorValue() >= 15 ? 3 : 1);
        }
    }

    /**
     * Turns a pre-armour hit into the amount that leaves only {@code (1 - pierce)} of the armour's
     * reduction standing.
     *
     * <p>{@link LivingHurtEvent} fires inside {@code LivingEntity#actuallyHurt} before
     * {@code getDamageAfterArmorAbsorb}, so whatever is set here is reduced again by the vanilla
     * formula, and that reduction shrinks as the incoming amount grows. Scaling the amount by a
     * fixed factor (the old {@code min(0.8, armor * 0.04)} guess, which also ignored armour
     * toughness) overshoots badly once toughness is in play. Instead the vanilla result is computed
     * first, the declared share is added back to it, and the pre-armour amount that the vanilla
     * formula turns into exactly that result is found by inverting it.</p>
     */
    private static float piercedAmount(float raw, LivingEntity victim, DamageSource source, float pierce) {
        if (raw <= 0.0f || pierce <= 0.0f || source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            return raw;
        }
        float armor = victim.getArmorValue();
        float toughness = (float) victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        float absorbed = CombatRules.getDamageAfterAbsorb(raw, armor, toughness);
        // Bare target: there is nothing for the armour to peel off.
        if (absorbed >= raw) {
            return raw;
        }
        // What the blow keeps of the armour's bite, plus the declared share of what it took.
        float kept = absorbed + pierce * (raw - absorbed);
        return preArmorAmount(kept, armor, toughness);
    }

    /**
     * @return the pre-armour amount that {@link CombatRules#getDamageAfterAbsorb} turns into
     *         {@code target}. The vanilla function is monotonic in the incoming amount, so a short
     *         bisection is enough; no closed form is needed and the clamp is handled for free.
     */
    private static float preArmorAmount(float target, float armor, float toughness) {
        float low = 0.0f;
        float high = Math.max(target, 1.0f);
        while (CombatRules.getDamageAfterAbsorb(high, armor, toughness) < target) {
            low = high;
            high *= 2.0f;
            if (high > 1.0e7f) {
                return high;
            }
        }
        for (int i = 0; i < 32; i++) {
            float mid = (low + high) * 0.5f;
            if (CombatRules.getDamageAfterAbsorb(mid, armor, toughness) < target) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return high;
    }

    /**
     * A raised shield is not a wall for this hammer: the block is emptied, so the normal (armour
     * respecting) hit goes through, and the shield is put on a short cooldown.
     */
    @SubscribeEvent
    public static void onShieldBlock(ShieldBlockEvent event) {
        Player attacker = meleeAttacker(event.getDamageSource());
        if (attacker == null) {
            return;
        }
        ItemStack held = attacker.getMainHandItem();
        if (!(held.getItem() instanceof KabutowariItem)) {
            return;
        }
        event.setBlockedDamage(0.0f);
        event.setShieldTakesDamage(false);
        KabutowariItem.addBreak(held, 5);
        KabutowariItem.breakShield(event.getEntity());
    }

    /** Every kill teaches the hammer a little, even without armour. */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        Player killer = meleeAttacker(event.getSource());
        if (killer == null) {
            return;
        }
        ItemStack held = killer.getMainHandItem();
        if (held.getItem() instanceof KabutowariItem) {
            KabutowariItem.addBreak(held, 2);
        }
    }
}
