package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.item.weapons.NuibariItem;
import com.sekwah.narutoaddon.util.KillCredit;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NuibariEvents {

    private NuibariEvents() {
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof NuibariItem)) {
            return;
        }
        // A sharp click must not become a full-damage line pierce: the swing has to be charged like
        // any other attack, or the blade ignores its own attack speed entirely.
        if (player.getAttackStrengthScale(0.5F) < 0.9F) {
            return;
        }
        if (!(event.getTarget() instanceof LivingEntity)) {
            return;
        }
        event.setCanceled(true);
        NuibariItem.performAttack(player);
    }

    /**
     * Counts a kill on the blade the blow was struck with.
     *
     * <p>This is the only place the kill counter is fed, for every way the blade can kill: the line
     * swing, the single needle, the volley and the bleed of a thread. Only a body that was actually
     * struck by Nuibari carries the mark ({@link NuibariItem#BLOW_BY_TAG}), and it is written only
     * for the duration of that blow, so a death from fire, fall damage, another player or another
     * mod's technique is never counted here even while the victim is threaded and bleeding.</p>
     */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.isCanceled()) {
            return;
        }
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = victim.getPersistentData();
        if (!data.hasUUID(NuibariItem.BLOW_BY_TAG)) {
            return;
        }
        UUID casterId = data.getUUID(NuibariItem.BLOW_BY_TAG);
        Player caster = level.getServer().getPlayerList().getPlayer(casterId);
        if (caster == null) {
            return;
        }
        // A blow that carries an attacker of its own must be that attacker's kill: only the thread
        // bleeds anonymously, so a mob or another player finishing a marked body is not counted.
        LivingEntity sourceKiller = event.getSource().getEntity() instanceof LivingEntity living
                ? living
                : null;
        if (sourceKiller != null && sourceKiller != caster) {
            return;
        }
        // The blade must still be in the caster's hands: a blow the caster struck with something
        // else is not the thread's kill.
        ItemStack held = caster.getMainHandItem();
        if (!(held.getItem() instanceof NuibariItem)) {
            held = caster.getOffhandItem();
            if (!(held.getItem() instanceof NuibariItem)) {
                return;
            }
        }
        NuibariItem.addKill(held);
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(NuibariItem.THREAD_TAG)) {
            return;
        }
        long now = entity.level().getGameTime();
        long until = data.getLong(NuibariItem.THREAD_TAG);
        if (until <= now) {
            data.remove(NuibariItem.THREAD_TAG);
            data.remove(NuibariItem.THREAD_DMG_TAG);
            data.remove(NuibariItem.THREAD_BY_TAG);
            return;
        }
        if (now % 20 == 0L && entity.isAlive() && !entity.isSpectator()) {
            float bleed = data.contains(NuibariItem.THREAD_DMG_TAG)
                    ? data.getFloat(NuibariItem.THREAD_DMG_TAG)
                    : NuibariItem.BLEED_DAMAGE;
            Player owner = null;
            if (entity.level() instanceof ServerLevel level && data.hasUUID(NuibariItem.THREAD_BY_TAG)) {
                owner = level.getServer().getPlayerList()
                        .getPlayer(data.getUUID(NuibariItem.THREAD_BY_TAG));
            }
            if (owner != null) {
                // The thread bleeds through an anonymous magic source, so the owner written down
                // when it was set has to be credited for the wound to count as their kill.
                KillCredit.credit(owner, entity);
                NuibariItem.strike(owner, entity, entity.damageSources().magic(), bleed);
            } else {
                // Nobody to pay for it: the thread still bleeds, it just pays no one.
                entity.hurt(entity.damageSources().magic(), bleed);
            }
        }
        if (entity.level() instanceof ServerLevel level && entity.tickCount % 10 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, entity.getX(),
                    entity.getY() + entity.getBbHeight() * 0.5d, entity.getZ(),
                    2, 0.25d, 0.25d, 0.25d, 0.01d);
        }
    }
}