package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

public class GravityPressAbility extends Ability implements Ability.Cooldown {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "gravity_press");

    private static final float COST = 35.0f;
    private static final int COOLDOWN = 160;
    private static final int CHAKRA_REGEN_DELAY = 20;
    /** Slam damage: 14 base, 21 at full mastery (see {@link Mastery#scaledBonus}). */
    private static final float DAMAGE = 14.0f;
    /**
     * Share of the target's maximum health added to the slam: 2.5% at no mastery, 4% at full
     * mastery. The flat hit still decides on vanilla mobs; the share keeps a big health bar honest.
     */
    private static final float SHARE = 0.025f;
    /** Ceiling on the share against non-player bodies. */
    private static final float PVE_CAP = 130.0f;
    /** Ceiling on the share against players. */
    private static final float PVP_CAP = 8.0f;
    private static final double RANGE = 8.0d;
    private static final int SLOWDOWN_DURATION = 300;

    @Override
    public int noiseRadius() {
        return 16;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!TenseiganAbility.requireOpen(player, ninjaData, this)) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("jutsu.fail.notenoughchakra",
                    net.minecraft.network.chat.Component.translatable(this.getTranslationKey(ninjaData)).withStyle(net.minecraft.ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        double range = Mastery.scaledBonus(ninjaData, this, (float) RANGE);
        float damage = Mastery.scaledBonus(ninjaData, this, DAMAGE);
        float share = Mastery.scaled(ninjaData, this, SHARE, 0.04f);
        int slowdownDuration = Mastery.scaledTicks(ninjaData, this, SLOWDOWN_DURATION);

        AABB box = new AABB(
                player.getX() - range, player.getY() - range, player.getZ() - range,
                player.getX() + range, player.getY() + range, player.getZ() + range);

        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !e.isRemoved() && !e.isSpectator()
                        && !(e instanceof Player other && (other.isCreative() || other.isSpectator()))
                        && !com.sekwah.narutoaddon.friends.Friends.isOwnSide(player, e))) {
            float amount = ScalingDamage.percentOrFlat(entity, damage, share, PVE_CAP, PVP_CAP);
            entity.hurt(player.damageSources().playerAttack(player), amount);
            entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowdownDuration, 4));
            entity.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, slowdownDuration, 0));
            entity.setDeltaMovement(0.0d, -0.5d, 0.0d);
            entity.hurtMarked = true;
            level.sendParticles(ParticleTypes.POOF, entity.getX(), entity.getY() + entity.getBbHeight() * 0.5d, entity.getZ(),
                    8, 0.3d, 0.3d, 0.3d, 0.02d);
        }
        level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                20, range * 0.25d, 0.5d, range * 0.25d, 0.02d);
    }
}
