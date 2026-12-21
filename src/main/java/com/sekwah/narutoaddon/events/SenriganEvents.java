package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganFlightAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganSightAbility;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.util.SenriganPossessionLock;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingSwapItemsEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps the Senrigan's two borrowed states honest.
 *
 * <p>Possession survives being hurt, being carried to another dimension and logging out - that is
 * the point of it - but it does not survive the borrowed body being destroyed. While possessing,
 * the caster wears the clone's body for real: a transient maximum-health modifier makes the player's
 * maximum equal to the clone's maximum and the visible bar shows the clone's real health, drained
 * by damage that gets past armour, enchantments and absorption. A blow that would empty the bar
 * does not kill the caster and does not spend a totem: the blow is cancelled and the caster is sent
 * home instead. Damage that bypasses invulnerability is left alone, because the void and
 * {@code /kill} are exactly the cases where the world is ending rather than a body being broken.</p>
 *
 * <p>Death also has to give the flight of the Senrigan back: the toggle set is copied onto the new
 * player, so without this a respawned caster would still be marked as flying.</p>
 *
 * <p>A borrowed body does not knit itself back together. It arrives with the clone's wounds - usually
 * the single point of health a combat clone has - and natural regeneration is switched off while the
 * caster wears it, so a possession is a short dive that can be ended by a solid hit, not a free
 * refill. Fire, frost and held breath are part of the body and travel with it, see
 * {@code SenriganSightAbility}.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class SenriganEvents {

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.isCanceled()) {
            return;
        }
        if (!SenriganSightAbility.isPossessing(player)) {
            return;
        }
        // Saturation, food regeneration and regeneration effects all go through here. None of them
        // work on a chakra construct: the clone's health is what it is for as long as it is worn.
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isCanceled()) {
            return;
        }
        if (!SenriganSightAbility.isPossessing(player)) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        float damage = event.getAmount();
        if (damage <= 0.0f) {
            return;
        }
        // The borrowed body wears the clone's real health on the vanilla bar: damage that gets
        // through drains it for real. A lethal blow spends a borrowed Totem of Undying if the body
        // entered with one (vanilla effects, caster stays in the clone); without one the blow is
        // cancelled and the caster is sent home.
        if (damage >= player.getHealth()) {
            event.setAmount(0.0f);
            if (!SenriganSightAbility.consumeBorrowedTotem(player)) {
                SenriganSightAbility.endPossession(player);
            }
            return;
        }
        SenriganSightAbility.recordBodyDamage(player, damage);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player player) {
            SenriganSightAbility.clear(player);
            SenriganFlightAbility.release(player);
        }
    }

    /** The first hotbar slot holds the clone's weapon: F must not swap it with the off hand. */
    @SubscribeEvent
    public static void onSwapHands(LivingSwapItemsEvent.Hands event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (SenriganPossessionLock.isLockedSlot(player, player.getInventory().selected)) {
            event.setCanceled(true);
        }
    }

    /**
     * The borrowed kunai copy in the locked second slot is meant to be thrown with right-click
     * only. Left-clicking an entity or a block would swing or chew through it as a melee weapon
     * and block breaker, so those two left-click paths are refused while the copy is selected.
     */
    @SubscribeEvent
    public static void onAttackBorrowedKunai(AttackEntityEvent event) {
        if (isHoldingLockedBorrowedKunai(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLeftClickBlockWithBorrowedKunai(PlayerInteractEvent.LeftClickBlock event) {
        if (isHoldingLockedBorrowedKunai(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static boolean isHoldingLockedBorrowedKunai(Player player) {
        if (player == null || !SenriganPossessionLock.isPossessing(player)) {
            return false;
        }
        int selected = player.getInventory().selected;
        if (selected != SenriganPossessionLock.LOCKED_AMMO_SLOT
                || !SenriganPossessionLock.isAmmoSlotLocked(player)) {
            return false;
        }
        ItemStack held = player.getMainHandItem();
        return !held.isEmpty() && held.is(NarutoItems.KUNAI.get())
                && SenriganSightAbility.isBorrowedCopy(held);
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        syncPossession(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        syncPossession(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        syncPossession(event.getEntity());
    }

    private static void syncPossession(Player player) {
        // Login, respawn and dimension change all rebuild the player entity and drop the transient
        // maximum-health modifier; re-establish the borrowed body's health from the home tag, or
        // make sure a caster who is not possessing wears no modifier at all.
        SenriganSightAbility.resyncPossession(player);
        if (player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            SenriganSightAbility.sendPossessionState(serverPlayer, SenriganSightAbility.isPossessing(serverPlayer));
        }
    }
}
