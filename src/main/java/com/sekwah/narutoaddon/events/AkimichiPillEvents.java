package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.effect.NarutoEffects;
import com.sekwah.narutoaddon.item.AkimichiPillItem;
import com.sekwah.narutoaddon.item.MilitaryPillItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class AkimichiPillEvents {

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        if (!player.isAlive()) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();

        // The pill's edge simply stops when its window ends: nothing is left behind but the marks
        // of its aftermath.
        if (data.contains(AkimichiPillItem.BOOST_UNTIL_TAG)
                && now >= data.getLong(AkimichiPillItem.BOOST_UNTIL_TAG)) {
            data.remove(AkimichiPillItem.BOOST_UNTIL_TAG);
            data.remove(AkimichiPillItem.BOOST_FACTOR_TAG);
        }

        // Green pill: delayed nausea after the strength window.
        if (data.contains(AkimichiPillItem.SPINACH_NAUSEA_AT_TAG)) {
            long at = data.getLong(AkimichiPillItem.SPINACH_NAUSEA_AT_TAG);
            if (now >= at) {
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 200, 0));
                data.remove(AkimichiPillItem.SPINACH_NAUSEA_AT_TAG);
            }
        }

        // Red pill: timed flight, then collapse into critical exhaustion.
        if (data.contains(AkimichiPillItem.CHILI_UNTIL_TAG)) {
            long until = data.getLong(AkimichiPillItem.CHILI_UNTIL_TAG);
            if (now < until) {
                if (!player.getAbilities().mayfly) {
                    player.getAbilities().mayfly = true;
                    player.onUpdateAbilities();
                }
            } else {
                if (data.contains(AkimichiPillItem.CHILI_SAVED_TAG)) {
                    CompoundTag saved = data.getCompound(AkimichiPillItem.CHILI_SAVED_TAG);
                    player.getAbilities().mayfly = saved.getBoolean("mayfly");
                    player.getAbilities().flying = saved.getBoolean("flying");
                    player.onUpdateAbilities();
                    data.remove(AkimichiPillItem.CHILI_SAVED_TAG);
                } else {
                    player.getAbilities().mayfly = false;
                    player.getAbilities().flying = false;
                    player.onUpdateAbilities();
                }
                player.setHealth(1.0f);
                player.addEffect(new MobEffectInstance(NarutoEffects.CRITICAL_EXHAUSTION.get(), 20 * 30, 0));
                data.remove(AkimichiPillItem.CHILI_UNTIL_TAG);
            }
        }
    }

    /**
     * The pill's edge, applied last so the promised percentages mean what they say.
     *
     * <p>A vanilla strength effect adds a flat handful of attack points, which a pack whose weapon
     * reads thousands of damage never feels; the tooltips promise +100/+300/+1000 %. The boost is
     * therefore a multiplier on the blow as the weapon, the crit and the technique already worked
     * it out - and only on blows the eater <b>lands</b>, never on the damage they take.</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        Entity source = event.getSource().getEntity();
        if (!(source instanceof Player player) || player == event.getEntity()) {
            return;
        }
        float factor = boostFactor(player);
        if (factor > 0f) {
            event.setAmount(event.getAmount() * (1.0f + factor));
        }
    }

    /** @return the share the eater's active pill adds to their damage, or zero outside a window. */
    public static float boostFactor(Player player) {
        CompoundTag data = player.getPersistentData();
        if (data.getLong(AkimichiPillItem.BOOST_UNTIL_TAG) <= player.level().getGameTime()) {
            return 0f;
        }
        return Math.max(0f, data.getFloat(AkimichiPillItem.BOOST_FACTOR_TAG));
    }

    private static boolean isPill(ItemStack stack) {
        return stack.getItem() instanceof AkimichiPillItem
                || stack.getItem() instanceof MilitaryPillItem;
    }

    /**
     * Pills are medicine, not a meal.
     *
     * <p>A pack-side race/diet rule may cancel {@code RightClickItem} before the item's own
     * {@code use} is ever reached, and other mods cancel the use at its start, on both sides.
     * The handler runs last and with cancelled events visible, so it can put the swallow back on
     * the rails: the item is started directly as well, which also covers a cancel between the
     * event and {@code ItemStack#use}.</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onPillRightClick(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (!isPill(stack) || player.isSpectator()) {
            return;
        }
        if (event.isCanceled()) {
            event.setCanceled(false);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
        if (!player.isUsingItem() && !player.getCooldowns().isOnCooldown(stack.getItem())) {
            player.startUsingItem(event.getHand());
        }
    }

    /**
     * A diet rule aimed at "food" can also cancel the block click before the item-use branch is
     * reached (a player eating while looking at the ground is the common case). The block use
     * stays blocked, but the swallow still starts.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onPillRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.isCanceled()) {
            return;
        }
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (!isPill(stack) || player.isSpectator()) {
            return;
        }
        if (!player.isUsingItem() && !player.getCooldowns().isOnCooldown(stack.getItem())) {
            player.startUsingItem(event.getHand());
        }
    }

    /** A diet rule may also cancel the use action itself, not just the right click. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onPillUseStart(LivingEntityUseItemEvent.Start event) {
        if (!isPill(event.getItem())) {
            return;
        }
        if (event.isCanceled()) {
            event.setCanceled(false);
        }
        // A rule can also zero the duration instead of cancelling: the pill's own use time has
        // already been fixed by the item, so restore it.
        if (event.getDuration() <= 0) {
            event.setDuration(event.getItem().getUseDuration());
        }
    }

    /** Same for a rule that tries to stop the swallow tick by tick. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onPillUseTick(LivingEntityUseItemEvent.Tick event) {
        if (event.isCanceled() && isPill(event.getItem())) {
            event.setCanceled(false);
        }
    }
}
