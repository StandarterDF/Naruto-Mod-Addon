package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import com.sekwah.narutoaddon.capabilities.size.EntitySize;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SizeShiftAbility;
import com.sekwah.narutoaddon.bridge.ChannelEnd;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SizeEvents {

    private SizeEvents() {
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        EntitySize.applyAttributes(player);
        // The health saved in the player file was clamped to the plain pool while it was read, so
        // a grown body has to put its share of the bar back on the enlarged maximum.
        restoreHealthShare(player);
        EntitySize.sync(player);
    }

    /**
     * A caster who logs out enlarged comes back with the same share of the bar: the saved health is
     * read against the normal pool before the size modifier is applied, so without this a five-times
     * body would log in at a fifth of its health. The share is refreshed on logout and while the
     * body stays enlarged, so this puts back the bar the player actually left with rather than the
     * value from the last size step - a relog neither heals nor wounds.
     */
    private static void restoreHealthShare(Player player) {
        if (EntitySize.get(player) == EntitySize.DEFAULT) {
            return;
        }
        float share = player.getPersistentData().getFloat(EntitySize.HEALTH_SHARE_KEY);
        if (share <= 0.0f) {
            return;
        }
        if (share > 1.0f) {
            share = 1.0f;
        }
        float max = player.getMaxHealth();
        player.setHealth(Math.max(1.0f, Math.min(max, share * max)));
    }

    /**
     * The share of the bar is written when the player leaves, after the mind transfer (if any) has
     * put the real body's health back. Without this the file keeps the share from the last size
     * change, and taking damage or dying before a relog could be undone by it.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        EntitySize.captureHealthShare(event.getEntity());
    }

    /**
     * A different level means a fresh client-side body: the client recomputes its hitbox and its
     * camera eye height from its per-entity size cache, and that cache is filled by the size packet.
     * Without a resend the server keeps the tall hitbox while the client camera and box snap back to
     * normal size - the "camera breaks after travelling" bug.
     */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) {
            return;
        }
        float size = EntitySize.get(sp);
        // Re-applying the same size re-sends the packet and rebuilds the bounding box on both sides.
        EntitySize.set(sp, size);
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        Player clone = event.getEntity();
        // ForgeData survives neither death nor the return from the End by itself (only the
        // PlayerPersisted subtree is copied), so the body and the share of its bar are taken over
        // by hand. The body keeps its size through death.
        float size = original.getPersistentData().getFloat(EntitySize.SIZE_KEY);
        if (size > 0.0f) {
            clone.getPersistentData().putFloat(EntitySize.SIZE_KEY, size);
        }
        float share = original.getPersistentData().getFloat(EntitySize.HEALTH_SHARE_KEY);
        if (share <= 0.0f) {
            // A save from before the share was kept (or a body that never changed size this
            // session): the live bar is the honest fallback.
            float originalMax = original.getMaxHealth();
            share = originalMax > 0.0f ? original.getHealth() / originalMax : 1.0f;
        }
        clone.getPersistentData().putFloat(EntitySize.HEALTH_SHARE_KEY,
                Math.max(0.0f, Math.min(1.0f, share)));
        EntitySize.applyAttributes(clone);
        if (event.isWasDeath()) {
            // A respawn starts with a full bar, and the full bar of a grown body is its enlarged pool.
            clone.setHealth(clone.getMaxHealth());
        } else {
            restoreHealthShare(clone);
        }
        // The sync itself waits for PlayerRespawnEvent: Clone runs before ServerPlayer#setId and
        // before the respawn packet, so a packet sent here would carry an id no client ever sees.
    }

    /**
     * The body's scale after a respawn. The hook is deliberately not {@code PlayerEvent.Clone}: that
     * one runs before the new {@code ServerPlayer} gets the old entity id, and a resized body
     * arriving with a throwaway id would leave the client's per-entity cache pointing at nothing.
     */
    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            EntitySize.sync(sp);
        }
    }

    /**
     * A player who starts being tracked needs the body scale of the target right away; without it
     * a foreign body is drawn and hit at normal size until it changes its own size again.
     */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target
                && event.getEntity() instanceof ServerPlayer watcher) {
            EntitySize.sendScale(watcher, target);
        }
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.level().isClientSide()) {
            return;
        }
        enforceEye(player);
        if (player.tickCount % 40 != 0) {
            return;
        }
        if (EntitySize.get(player) == EntitySize.DEFAULT) {
            return;
        }
        EntitySize.applyAttributes(player);
        // Keep the saved share close to the real bar, so even a crash or a lost logout hook cannot
        // turn the next login into a heal. While a body is worn the maximum is the mob's, and the
        // share would describe the borrowed body, so the real one is captured when the hold ends.
        if (!MindTransferManager.isControlling(player)) {
            EntitySize.captureHealthShare(player);
        }
    }

    /**
     * The size dial is a Dharma technique, so it may not keep running after the eye that pays for it
     * closes. A hold that outlives its eye is simply dropped, leaving the body at whatever size the
     * dial last set.
     */
    private static void enforceEye(Player player) {
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (!SizeShiftAbility.isDialOpen(ninjaData) || DharmaEyeAbility.isActive(ninjaData)) {
                return;
            }
            ChannelEnd.end(player, ninjaData);
        });
    }
}
