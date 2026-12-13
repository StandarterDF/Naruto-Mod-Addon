package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.weapons.KibaItem;
import com.sekwah.narutoaddon.util.WeaponArtDamage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;
import java.util.List;

/**
 * Kiba's storm side: the blades themselves carry the flat growth of the great swords, and the
 * weather decides how hard the lightning answers.
 *
 * <p>The shock on the primary target is added to the same {@link LivingHurtEvent} as the swing. A
 * second {@code hurt()} in the same tick would be swallowed by the target's i-frames, so only the
 * chain targets around the victim are struck separately.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class KibaEvents {

    private KibaEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (!(event.getSource().getDirectEntity() instanceof Player player)
                || event.getSource().getEntity() != player) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof KibaItem)) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target == player) {
            return;
        }
        if (player.distanceTo(target) > KibaItem.STORM_RANGE) {
            return;
        }

        int kills = KibaItem.getKills(held);
        boolean thundering = player.level().isThundering();
        boolean raining = player.level().isRaining();
        float shock = KibaItem.shockDamage(kills, thundering, raining);
        event.setAmount(event.getAmount() + KibaItem.meleeBonus(kills) + shock);

        int extraTargets;
        double chainRadius;
        if (thundering) {
            extraTargets = KibaItem.maxTargets(kills) - 1;
            chainRadius = 8.0d;
        } else if (raining) {
            extraTargets = 3;
            chainRadius = 8.0d;
        } else {
            extraTargets = 1;
            chainRadius = 6.0d;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        strikeChain(level, player, target, shock, extraTargets, chainRadius);
    }

    /** The discharge reaches a few more bodies around the one the blades actually hit. */
    private static void strikeChain(ServerLevel level, Player player, LivingEntity target,
                                    float shock, int extraTargets, double chainRadius) {
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(chainRadius),
                e -> e.isAlive() && e != target && e != player
                        && !(e instanceof Player other && (other.isCreative() || other.isSpectator()))
                        && !Friends.isOwnSide(player, e));
        candidates.sort(Comparator.comparingDouble(target::distanceTo));

        int taken = 0;
        for (LivingEntity extra : candidates) {
            if (taken >= extraTargets) {
                break;
            }
            if (target.distanceTo(extra) > chainRadius) {
                continue;
            }
            com.sekwah.narutoaddon.util.KillCredit.credit(player, extra);
            // The chain is the blade's passive art: the bodies it reaches away from the swing get
            // the spread slice, while the body that was actually struck already carries the
            // weapon's own melee slice.
            extra.hurt(level.damageSources().lightningBolt(), WeaponArtDamage.spread(extra, shock));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    extra.getX(), extra.getY() + extra.getBbHeight() * 0.5d, extra.getZ(),
                    16, 0.4d, 0.4d, 0.4d, 0.05d);
            taken++;
        }
        if (taken > 0) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 0.6f, 1.5f);
        }
    }
}
