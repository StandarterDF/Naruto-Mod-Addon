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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

public class FleshRuptureAbility extends Ability implements Ability.Cooldown {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "flesh_rupture");

    private static final float COST = 40.0f;
    private static final int COOLDOWN = 240;
    private static final double RANGE = 15.0d;

    /**
     * Share of the target's maximum health torn out by the normal hit: 12% at no mastery, 20% at
     * full mastery. Working from maximum rather than current health keeps the hit readable on a
     * wounded body and lets it scale with a modpack's inflated health bars.
     */
    public static final float SHARE = 0.12f;

    /** Damage never drops below this, so a low-health body still takes a real hit. */
    public static final float FLAT_FLOOR = 8.0f;

    /** Ceiling on normal damage against non-player entities: a raid boss is chipped, not deleted. */
    public static final float CAP_PVE = 300.0f;

    /** Ceiling on normal damage against players: percentage damage in duels is decided by one cast. */
    public static final float CAP_PVP = 12.0f;

    /** Below this fraction of its maximum health a body is torn apart outright. */
    public static final double EXECUTE_THRESHOLD = 0.10d;

    /** Radius of the blast left by a body torn apart. */
    public static final float EXPLOSION_RADIUS = 8.0f;

    /** Persistent-data key that tags the next blast as this technique's, so allies are spared. */
    public static final String BLAST_UNTIL = "narutoaddon:flesh_rupture_blast";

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
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        Entity looked = Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity);
        if (!(looked instanceof LivingEntity)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.flesh_rupture.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        if (com.sekwah.narutoaddon.friends.Friends.isOwnSide(player, (LivingEntity) looked)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.flesh_rupture.notarget",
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
        if (!(looked instanceof LivingEntity target)) {
            return;
        }
        if (target.getHealth() < target.getMaxHealth() * EXECUTE_THRESHOLD) {
            target.setLastHurtByPlayer(player);
            Vec3 at = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d);
            // The tag lets ExplosionEvents drop the caster and their friends from the blast.
            player.getPersistentData().putLong(BLAST_UNTIL, level.getGameTime() + 2L);
            float explosionRadius = Mastery.scaled(ninjaData, this, EXPLOSION_RADIUS, 12.0f);
            level.explode(player, at.x, at.y, at.z, explosionRadius, Level.ExplosionInteraction.NONE);
            target.kill();
        } else {
            // A tenth of maximum health before mastery, up to 18%, never below the flat floor and
            // never above the PvE/PvP ceiling.
            float share = Mastery.scaled(ninjaData, this, SHARE, 0.20f);
            float damage = ScalingDamage.percentOrFlat(target, FLAT_FLOOR, share, CAP_PVE, CAP_PVP);
            target.invulnerableTime = 0;
            target.hurt(level.damageSources().indirectMagic(player, player), damage);
        }

        level.sendParticles(ParticleTypes.CRIT, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                12, 0.3d, 0.3d, 0.3d, 0.1d);
        level.sendParticles(ParticleTypes.END_ROD, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                8, 0.2d, 0.2d, 0.2d, 0.1d);

        // Two ticks pulling the target in, then two ticks pushing it away.
        Runnable pull = () -> {
            if (!target.isAlive()) {
                return;
            }
            Vec3 dir = player.position().subtract(target.position());
            if (dir.lengthSqr() > 1.0E-6d) {
                target.setDeltaMovement(dir.normalize().scale(0.8d));
                target.hurtMarked = true;
            }
        };
        pull.run();
        ninjaData.scheduleDelayedTickEvent(delayedPlayer -> {
            if (!target.isAlive()) {
                return;
            }
            Vec3 dir = delayedPlayer.position().subtract(target.position());
            if (dir.lengthSqr() > 1.0E-6d) {
                target.setDeltaMovement(dir.normalize().scale(0.8d));
                target.hurtMarked = true;
            }
        }, 1);
        ninjaData.scheduleDelayedTickEvent(delayedPlayer -> {
            if (!target.isAlive()) {
                return;
            }
            Vec3 dir = target.position().subtract(delayedPlayer.position());
            if (dir.lengthSqr() > 1.0E-6d) {
                target.setDeltaMovement(dir.normalize().scale(1.2d));
                target.hurtMarked = true;
            }
        }, 2);
        ninjaData.scheduleDelayedTickEvent(delayedPlayer -> {
            if (!target.isAlive()) {
                return;
            }
            Vec3 dir = target.position().subtract(delayedPlayer.position());
            if (dir.lengthSqr() > 1.0E-6d) {
                target.setDeltaMovement(dir.normalize().scale(1.2d));
                target.hurtMarked = true;
            }
        }, 3);

        this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
    }
}
