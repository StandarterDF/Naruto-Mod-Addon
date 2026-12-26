package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.enemychakra.EnemyChakra;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundEnemyChakraPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class EnemyChakraEvents {

    private EnemyChakraEvents() {
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide()) {
            return;
        }
        if (e.tickCount % 20 != 0) {
            return;
        }
        if (!(e instanceof Player)) {
            if (e.level().getGameTime() - EnemyChakra.lastHitAt(e) > 100) {
                EnemyChakra.restore(e, EnemyChakra.max(e) * 0.01f);
            }
        }
        // Consequences of a drained pool belong to a body whose chakra was taken by somebody else.
        // A mob that spent its own pool on a technique is exhausted in its own way (its next cast
        // is refused), but it is not show as a victim: no slow, blindness, weakness or silence.
        if (!EnemyChakra.isExternallyDrained(e)) {
            return;
        }
        int tier = EnemyChakra.tier(EnemyChakra.ratio(e));
        if (tier >= 1) {
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0, false, true));
        }
        if (tier >= 2) {
            e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 200, 0, false, true));
            e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 2, false, true));
        }
        if (tier >= 3) {
            e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0, false, true));
        }
        if (tier >= 4) {
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 3, false, true));
        }
        if (tier >= 5) {
            EnemyChakra.silence(e, 80);
            if (e.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.ENCHANT, e.getX(), e.getEyeY(), e.getZ(),
                        3, 0.2d, 0.2d, 0.2d, 0.0d);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide()) {
            return;
        }
        if (EnemyChakra.isExternallyDrained(e)
                && EnemyChakra.tier(EnemyChakra.ratio(e)) >= 5) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof Player)) {
            return;
        }
        if (!(event.getEntity() instanceof Mob mob)) {
            return;
        }
        if (!EnemyChakra.isExternallyDrained(mob)
                || EnemyChakra.tier(EnemyChakra.ratio(mob)) < 4) {
            return;
        }
        if (mob.getRandom().nextFloat() >= 0.15f) {
            return;
        }
        if (mob.getMainHandItem().isEmpty()) {
            return;
        }
        mob.spawnAtLocation(mob.getMainHandItem().copy());
        mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    /**
     * Sends the current reserve ratio when a player starts tracking a body, so a Byakugan opened
     * after the drain (or after reconnecting) already knows the pool is low or empty.
     */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getTarget() instanceof LivingEntity living) {
            PacketHandler.sendToPlayer(
                    new ClientboundEnemyChakraPacket(living.getId(), EnemyChakra.ratio(living)), player);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            EnemyChakra.reset(event.getEntity());
        }
    }
}