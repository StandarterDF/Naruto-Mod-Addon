package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.size.EntitySize;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The body the Dharma Eye lends its caster.
 *
 * <p>Canon's Kokugan belongs to Isshiki, who out-fought both Naruto's Six Paths Sage Mode and
 * Sasuke's Sharingan: the eye is not only a toolbox of shrinking and storing, it is worn by a body
 * that moves and hits like an Ōtsutsuki. This class gives the stance that body:</p>
 *
 * <ul>
 *   <li>{@link MobEffects#DAMAGE_BOOST} I and {@link MobEffects#MOVEMENT_SPEED} I, re-applied while
 *       the eye is open (Isshiki's physicality, and the flat +3 that keeps the stance from being a
 *       4-DPS body at normal size);</li>
 *   <li>incoming damage ×0.90, or ×0.85 once the caster has grown past 3× - Sukunahikona shrinks
 *       part of the blow as it arrives;</li>
 *   <li>one health every four seconds at 3× or larger: a body of that mass simply closes small
 *       wounds.</li>
 * </ul>
 *
 * <p>The Wheel of Dharma's per-type adaptation stays in {@link DharmaWheelEvents}; the two
 * reductions multiply, and the shared incoming-damage floor still applies underneath.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DharmaEyeEvents {

    /** Incoming multiplier while the eye is open at an ordinary size. */
    private static final float DAMAGE_TAKEN_BASE = 0.90f;

    /** Incoming multiplier while the caster is at 3× or larger. */
    private static final float DAMAGE_TAKEN_LARGE = 0.85f;

    /** Size from which the grown body also knits small wounds. */
    private static final float REGEN_SIZE = 3.0f;

    /** Ticks between one point of grown-body regeneration. */
    private static final int REGEN_INTERVAL = 80;

    private DharmaEyeEvents() {
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null || !DharmaEyeAbility.isActive(data)) {
            return;
        }
        if (player.tickCount % 10 == 0) {
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 200, 0, false, false, false));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200, 0, false, false, false));
        }
        if (player.tickCount % REGEN_INTERVAL == 0
                && EntitySize.get(player) >= REGEN_SIZE
                && player.getHealth() < player.getMaxHealth()) {
            player.heal(1.0f);
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null || !DharmaEyeAbility.isActive(data)) {
            return;
        }
        float multiplier = EntitySize.get(player) >= REGEN_SIZE ? DAMAGE_TAKEN_LARGE : DAMAGE_TAKEN_BASE;
        event.setAmount(event.getAmount() * multiplier);
    }
}
