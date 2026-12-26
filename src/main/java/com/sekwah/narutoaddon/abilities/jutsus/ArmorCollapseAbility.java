package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.events.ArmorCollapseEvents;
import com.sekwah.narutoaddon.util.Targeting;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Dharma: collapses the armour off a looked-at body and leaves it open to the caster.
 */
public class ArmorCollapseAbility extends Ability implements Ability.Cooldown {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "armor_collapse");

    private static final float COST = 45.0f;
    private static final int COOLDOWN = 200;
    private static final int CHAKRA_REGEN_DELAY = 20;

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
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        Entity looked = Targeting.softTarget(player, 4.0d, e -> e instanceof LivingEntity);
        if (!(looked instanceof LivingEntity target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.armor_collapse.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        // An ally is refused before any chakra is spent, so a mis-aim never costs the caster.
        if (com.sekwah.narutoaddon.friends.Friends.isOwnSide(player, target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.armor_collapse.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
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
        Entity looked = Targeting.softTarget(player, 4.0d, e -> e instanceof LivingEntity);
        if (!(looked instanceof LivingEntity target)) {
            return;
        }
        if (com.sekwah.narutoaddon.friends.Friends.isOwnSide(player, target)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "jutsu.fail.armor_collapse.notarget",
                    net.minecraft.network.chat.Component.translatable(this.getTranslationKey(ninjaData))
                            .withStyle(ChatFormatting.YELLOW)), true);
            return;
        }
        int armorBefore = ArmorCollapseEvents.collapseArmor(target, player);
        float damage = ArmorCollapseEvents.damageForArmor(armorBefore);
        if (damage > 0.0f) {
            target.hurt(level.damageSources().playerAttack(player), damage);
        }
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300, 1));
        level.sendParticles(ParticleTypes.CRIT, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                16, 0.3d, 0.3d, 0.3d, 0.1d);
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                16, 0.3d, 0.3d, 0.3d, 0.1d);
    }
}