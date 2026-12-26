package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.enemychakra.EnemyChakra;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Dharma: hurls a black rod at the body under the caster's gaze, pinning it in place.
 */
public class BlackRodThrowAbility extends Ability implements Ability.Cooldown {

    /** A short, sharp strike is heard at most across a courtyard. */
    @Override
    public int noiseRadius() {
        return 12;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "black_rod_throw");

    /** How long the rod holds a body to the ground at no mastery, in ticks (30 seconds). */
    public static final int PIN_TICKS = 20 * 30;

    /** Persistent keys shared with the pin/death handler. */
    public static final String PIN_UNTIL_KEY = "narutoaddon:rod_pinned_until";
    public static final String PIN_OWNER_KEY = "narutoaddon:rod_pin_owner";
    public static final String PIN_X_KEY = "narutoaddon:rod_pin_x";
    public static final String PIN_Y_KEY = "narutoaddon:rod_pin_y";
    public static final String PIN_Z_KEY = "narutoaddon:rod_pin_z";
    public static final String PIN_DIMENSION_KEY = "narutoaddon:rod_pin_dimension";

    private static final float COST = 25.0f;
    private static final int COOLDOWN = 120;
    private static final double RANGE = 20.0d;
    /** Base hit; mastery raises it to twenty-four. */
    private static final float DAMAGE = 8.0f;
    private static final float DAMAGE_MAX = 24.0f;
    /** Share of the target's max health, 1-1.5%; the hit takes the larger of it and the flat part. */
    private static final float SHARE_BASE = 0.01f;
    private static final float SHARE_MAX = 0.015f;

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
        Entity looked = Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity);
        if (!(looked instanceof LivingEntity target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.black_rod_throw.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                            .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // An ally is refused before any chakra is spent, so a mis-aim never costs the caster.
        if (com.sekwah.narutoaddon.friends.Friends.isOwnSide(player, target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.black_rod_throw.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                            .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Entity looked = Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity);
        if (!(looked instanceof LivingEntity target) || target == player) {
            return;
        }
        if (com.sekwah.narutoaddon.friends.Friends.isOwnSide(player, target)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "jutsu.fail.black_rod_throw.notarget",
                    net.minecraft.network.chat.Component.translatable(this.getTranslationKey(ninjaData))
                            .withStyle(ChatFormatting.YELLOW)), true);
            return;
        }
        float damage = Mastery.scaled(ninjaData, this, DAMAGE, DAMAGE_MAX);
        float share = Mastery.scaled(ninjaData, this, SHARE_BASE, SHARE_MAX);
        int pinTicks = Mastery.scaledTicks(ninjaData, this, PIN_TICKS);
        target.hurt(level.damageSources().playerAttack(player),
                com.sekwah.narutoaddon.util.ScalingDamage.percentOrFlat(target,
                        com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData, damage), share));
        // The rod strikes the inner pool only for a caster who has learned to read it.
        if (EnemyChakra.canReach(ninjaData)) {
            EnemyChakra.drain(target, 20.0f);
            EnemyChakra.silence(target, 100);
        }
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, pinTicks, 5));
        // The rod itself is the pin: the mixin cancels AI and keeps the body on this ground anchor,
        // while the death handler waits for it to be killed while nailed down.
        CompoundTag pin = target.getPersistentData();
        pin.putLong(PIN_UNTIL_KEY, level.getGameTime() + pinTicks);
        pin.putUUID(PIN_OWNER_KEY, player.getUUID());
        pin.putDouble(PIN_X_KEY, target.getX());
        pin.putDouble(PIN_Y_KEY, groundY(level, target));
        pin.putDouble(PIN_Z_KEY, target.getZ());
        pin.putString(PIN_DIMENSION_KEY, level.dimension().location().toString());
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("jutsu.black_rod.pinned",
                target.getDisplayName().copy().withStyle(ChatFormatting.YELLOW)), true);
        target.setNoGravity(false);
        target.setDeltaMovement(0.0d, -0.4d, 0.0d);
        target.hurtMarked = true;
        level.sendParticles(ParticleTypes.CRIT, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                8, 0.2d, 0.2d, 0.2d, 0.1d);
        level.sendParticles(ParticleTypes.SMOKE, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                8, 0.2d, 0.2d, 0.2d, 0.05d);
        this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
    }

    /** Surface below the target, so the rod nails it to the ground instead of leaving it mid-air. */
    private static double groundY(ServerLevel level, LivingEntity target) {
        Vec3 start = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d);
        Vec3 end = new Vec3(target.getX(), level.getMinBuildHeight() - 1.0d, target.getZ());
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, target));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().y + 0.01d : target.getY();
    }
}