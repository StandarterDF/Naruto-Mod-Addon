package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.ScalingDamage;
import com.sekwah.narutoaddon.util.Targeting;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Dharma: collapses the armour off a looked-at body.
 */
public class ArmorCollapseAbility extends Ability implements Ability.Cooldown {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "armor_collapse");

    private static final float COST = 45.0f;
    private static final int COOLDOWN = 200;
    private static final int CHAKRA_REGEN_DELAY = 20;
    /** Base hit on top of the armour strip; mastery raises it to twenty-seven. */
    private static final float DAMAGE = 18.0f;

    /** Share of the target's max health, and the ceilings that keep the scaled part sane. */
    private static final float SHARE_BASE = 0.04f;
    private static final float SHARE_MAX = 0.06f;
    private static final float PVE_CAP = 150.0f;
    private static final float PVP_CAP = 10.0f;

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
        if (!(looked instanceof LivingEntity)) {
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
        float damage = Mastery.scaledBonus(ninjaData, this, DAMAGE);
        float share = Mastery.scaled(ninjaData, this, SHARE_BASE, SHARE_MAX);
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = target.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                target.spawnAtLocation(stack.copy());
                target.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        target.hurt(level.damageSources().playerAttack(player),
                ScalingDamage.percentOrFlat(target, damage, share, PVE_CAP, PVP_CAP));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300, 1));
        level.sendParticles(ParticleTypes.CRIT, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                16, 0.3d, 0.3d, 0.3d, 0.1d);
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                16, 0.3d, 0.3d, 0.3d, 0.1d);
    }
}