package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.CloneSparringAbility;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Wires the friends list into the world: it arrives when a player joins, and it is the last line of
 * defence against a technique landing on a friend.
 *
 * <p>Most techniques ask {@link Friends} before picking a target, so this handler should rarely see
 * anything. It exists for the cases that are hard to ask at the source - a disc already in flight, a
 * clone swinging at somebody who became a friend a moment ago - and it only ever cancels the mod's
 * own techniques and its clones, never an ordinary sword blow between two friends.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class FriendEvents {

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Friends.onLogin(player);
        }
    }

    /**
     * The client drops its picture when its body is replaced, which is exactly what a respawn or a
     * dimension change does, so the server sends it again.
     */
    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Friends.sendState(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Friends.sendState(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        DamageSource source = event.getSource();
        // A clone's blow is its caster's blow.
        Entity attacker = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
        if (attacker == null) {
            return;
        }
        if (attacker instanceof ShadowCloneEntity clone) {
            // A sparring copy is allowed to land on its caster: that is the whole point of a spar.
            // Every other clone of the caster's is on their side as usual.
            boolean sparringOnCaster = victim instanceof Player
                    && CloneSparringAbility.isSparring(clone) && clone.isOwnedBy((Player) victim);
            if (!sparringOnCaster && Friends.areFriends(attacker, victim)) {
                event.setCanceled(true);
            }
            return;
        }
        if (attacker instanceof Player && victim instanceof Player
                && Friends.isTechniqueDamage(source) && Friends.areFriends(attacker, victim)) {
            event.setCanceled(true);
        }
    }
}
