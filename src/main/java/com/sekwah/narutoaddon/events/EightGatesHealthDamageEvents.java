package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.weapons.WeaponHealthDamageTable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Adds the Eight Gates percentage component to an unarmed hit.
 *
 * <p>The gates are a taijutsu mode, so their signature percentage only applies when the main hand
 * is empty; a weapon or any other item in hand gets its own share from
 * {@link WeaponHealthDamageTable} instead. With gates open the share is a slice of the target's
 * maximum health: a fifth of that when only the seventh gate is open and the full slice at the
 * eighth. The same fairness rules as the weapon component apply - small targets are skipped and
 * the percentage part always leaves {@link WeaponHealthDamageTable#LEAVE_HEALTH} health standing,
 * so it can soften a target but never land the killing blow on its own.</p>
 *
 * <p>Runs late ({@link EventPriority#LOW}) so the modes and the herald {@code +180%} attack bonus
 * have already shaped the flat damage; the gates part is then <em>added</em> on top of it, never
 * replacing the ordinary blow.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EightGatesHealthDamageEvents {

    private EightGatesHealthDamageEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }

        LivingEntity victim = event.getEntity();
        if (victim.getMaxHealth() < WeaponHealthDamageTable.MIN_TARGET_HEALTH) {
            return;
        }

        if (!(event.getSource().getDirectEntity() instanceof Player player)
                || event.getSource().getEntity() != player) {
            return;
        }
        if (victim instanceof Player friend && Friends.areFriends(player, friend)) {
            return;
        }
        if (!player.getMainHandItem().isEmpty()) {
            return;
        }

        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }

        int gates = data.getGateCount();
        float share = gates >= 8 ? 0.05f : gates >= 7 ? 0.01f : 0.0f;
        if (share <= 0.0f) {
            return;
        }

        float percentPart = victim.getMaxHealth() * share;
        float cap = victim instanceof Player
                ? WeaponHealthDamageTable.PVP_CAP
                : WeaponHealthDamageTable.PVE_CAP;
        if (cap > 0.0f) {
            percentPart = Math.min(percentPart, cap);
        }
        percentPart = Math.min(percentPart, Math.max(0.0f, victim.getHealth() - WeaponHealthDamageTable.LEAVE_HEALTH));
        if (percentPart > 0.0f) {
            event.setAmount(event.getAmount() + percentPart);
        }
    }
}
