package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.ModeHealthDamage;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.weapons.WeaponHealthDamageTable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Adds a percentage component, based on the target's maximum health, to every weapon hit.
 *
 * <p>Runs late ({@link EventPriority#LOW}) so the modes, combos and great-sword chains have already
 * had their say on the flat damage. The percentage part is then <em>added</em> on top of that flat
 * damage - the ordinary blow is never cut - and it is never stacked with the attacker's build, only
 * with the target's size.</p>
 *
 * <p>The share itself comes from {@link WeaponHealthDamageTable}, both for a blow from the hand and
 * for a thrown kunai, shuriken or senbon. Two things keep it fair: a target below
 * {@link WeaponHealthDamageTable#MIN_TARGET_HEALTH} is ignored outright, and the percentage part
 * always leaves {@link WeaponHealthDamageTable#LEAVE_HEALTH} health standing, so it can soften a
 * target but never land the killing blow on its own (the flat damage can still finish it).</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WeaponHealthDamageEvents {

    /**
     * Remembers the target of a real player attack, so the extra percentage is only paid out for
     * blows dealt through {@link AttackEntityEvent} and not for jutsu that reuse
     * {@code player.damageSources().playerAttack(player)}.
     */
    private static final Map<UUID, MeleeMark> MELEE_MARKS = new HashMap<>();

    /** Share of a melee blow that lands when a player strikes one of their friends. */
    private static final float FRIENDLY_MELEE_SHARE = 0.05f;

    private record MeleeMark(UUID target, long tick) {
    }

    private WeaponHealthDamageEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity().level().isClientSide || event.getTarget() == null) {
            return;
        }
        MELEE_MARKS.put(event.getEntity().getUUID(),
                new MeleeMark(event.getTarget().getUUID(), event.getEntity().level().getGameTime()));
    }

    /**
     * Returns {@code true} only when the player has just attacked this very victim with a real blow.
     * The mark is consumed so one swing cannot pay out twice.
     */
    private static boolean consumeMeleeMark(Player player, LivingEntity victim) {
        MeleeMark mark = MELEE_MARKS.get(player.getUUID());
        if (mark == null
                || !mark.target().equals(victim.getUUID())
                || player.level().getGameTime() - mark.tick() > 2L) {
            return false;
        }
        MELEE_MARKS.remove(player.getUUID());
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }

        LivingEntity victim = event.getEntity();
        if (event.getSource().getEntity() instanceof Player player
                && victim instanceof Player friend
                && Friends.areFriends(player, friend)) {
            event.setAmount(event.getAmount() * FRIENDLY_MELEE_SHARE);
            return;
        }
        if (victim.getMaxHealth() < WeaponHealthDamageTable.MIN_TARGET_HEALTH) {
            return;
        }

        float share = 0.0f;
        if (event.getSource().getDirectEntity() instanceof Player player
                && event.getSource().getEntity() == player) {
            if (!consumeMeleeMark(player, victim)) {
                // Damage from a jutsu that reuses playerAttack(player), not a weapon swing.
                return;
            }
            share = WeaponHealthDamageTable.share(player.getMainHandItem(), player);
            INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
            share += ModeHealthDamage.share(player, data, player.getMainHandItem().isEmpty());
        } else if (event.getSource().getDirectEntity() instanceof Projectile projectile
                && (event.getSource().getEntity() instanceof Player
                || projectile.getOwner() instanceof Player)) {
            share = WeaponHealthDamageTable.projectileShare(
                    ForgeRegistries.ENTITY_TYPES.getKey(projectile.getType()));
            Player owner = event.getSource().getEntity() instanceof Player p
                    ? p
                    : (Player) projectile.getOwner();
            INinjaData data = owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
            share += ModeHealthDamage.share(owner, data, false);
        }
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
