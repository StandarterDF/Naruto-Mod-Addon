package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutoaddon.util.KillCredit;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Evening Elephant: three expanding shockwaves of compressed air.
 *
 * <p>Six gates open, and the arm can move so fast that the air ahead of it is compressed into a
 * step of a stair. The fist lands and the shockwave follows it outward three times in quick
 * succession, each ring wider than the last (8, 9 and 10 paces). A body at the centre is caught by
 * all three waves; a body at the edge only by the outer one.</p>
 *
 * <p>The price is the caster's own body: the caster loses 12% to 5% of their max health (reduced
 * by mastery), never below 1 HP. It breaks no blocks: the shockwave is aimed at bodies, and the
 * ground is only where they were standing.</p>
 */
public class GateElephantAbility extends Ability implements Ability.Cooldown {

    /** The last of the three is heard across a valley. */
    @Override
    public int noiseRadius() {
        return 40;
    }

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "gate_elephant");

    /** How many of the inner gates have to be open before the arm can carry this much force. */
    private static final int GATES_REQUIRED = 6;

    /** The innermost shockwave radius, its growth per wave, and timing between waves. */
    private static final double BASE_RADIUS = 8.0d;
    private static final int WAVES = 3;
    private static final int PULSE_INTERVAL_TICKS = 5;

    private static final float COST = 50.0f;
    private static final int STAMINA_REGEN_DELAY = 20;
    private static final int COOLDOWN = 400;

    /** Each wave: 24 damage or 4% max health, whichever is higher, scaled by gates/mastery. */
    private static final float DAMAGE = 24.0f;
    private static final float SHARE_PER_SCALE = 0.04f;
    private static final double LIFT = 0.8d;
    private static final double PUSH = 2.0d;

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
        if (ninjaData.getGateCount() < GATES_REQUIRED) {
            player.displayClientMessage(Component.translatable("jutsu.fail.gate_elephant.gates",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 centre = player.position().add(0.0d, player.getBbHeight() * 0.5d, 0.0d);
        float scale = EightGatesAbility.techniqueScale(ninjaData);

        pulse(level, player, centre, 0, scale);
        for (int wave = 1; wave < WAVES; wave++) {
            schedulePulse(level, player, centre, wave, scale);
        }

        // The body is spent by the technique, not wounded by anything the target did: nothing may
        // soak this up, which is why it goes straight onto the health bar. Cost scales with mastery.
        float mastery = Mastery.level(ninjaData, NarutoAbilities.EIGHT_GATES.getId());
        float costRatio = 0.12f - 0.07f * mastery;
        if (costRatio < 0.0f) {
            costRatio = 0.0f;
        }
        float healthCost = player.getMaxHealth() * costRatio;
        float newHealth = Math.min(player.getHealth(), Math.max(1.0f, player.getHealth() - healthCost));
        player.setHealth(newHealth);
    }

    private static void schedulePulse(ServerLevel level, Player caster, Vec3 centre, int wave, float scale) {
        MinecraftServer server = level.getServer();
        if (server == null) {
            return;
        }
        int delay = wave * PULSE_INTERVAL_TICKS;
        try {
            server.tell(new TickTask(server.getTickCount() + delay, () -> {
                if (caster.isRemoved() || !caster.isAlive() || caster.level() != level) {
                    return;
                }
                pulse(level, caster, centre, wave, scale);
            }));
        } catch (RuntimeException ignored) {
            // Never let a shutting-down server throw out of a technique.
        }
    }

    /** One expanding ring: hurts, lifts and throws every enemy inside its radius. */
    private static void pulse(ServerLevel level, Player caster, Vec3 centre, int wave, float scale) {
        double radius = BASE_RADIUS + wave;
        float flat = ChakraScaling.scaleFlat(caster, DAMAGE * scale);
        float share = SHARE_PER_SCALE * scale;

        List<LivingEntity> caught = level.getEntitiesOfClass(LivingEntity.class,
                new AABB(centre, centre).inflate(radius), target -> canStrike(caster, target));
        for (LivingEntity target : caught) {
            if (target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d)
                    .distanceToSqr(centre) > radius * radius) {
                continue;
            }
            KillCredit.credit(caster, target);
            target.invulnerableTime = 0;
            target.hurt(caster.damageSources().playerAttack(caster),
                    ScalingDamage.percentOrFlat(target, flat, share));
            target.knockback(PUSH, target.getX() - centre.x, target.getZ() - centre.z);
            Vec3 momentum = target.getDeltaMovement();
            target.setDeltaMovement(momentum.x, Math.max(momentum.y, LIFT), momentum.z);
            target.hurtMarked = true;

            level.sendParticles(ParticleTypes.CLOUD, target.getX(),
                    target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                    10, 0.3d, 0.4d, 0.3d, 0.06d);
        }

        for (int point = 0; point < 48; point++) {
            double angle = Math.PI * 2.0d * point / 48.0d;
            double x = centre.x + Math.cos(angle) * radius;
            double z = centre.z + Math.sin(angle) * radius;
            level.sendParticles(ParticleTypes.CLOUD, x, centre.y - 0.4d, z,
                    1, 0.1d, 0.1d, 0.1d, 0.02d);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, centre.x, centre.y, centre.z,
                1, 0.0d, 0.0d, 0.0d, 0.0d);
        level.sendParticles(ParticleTypes.CLOUD, centre.x, centre.y, centre.z,
                60, radius * 0.5d, radius * 0.35d, radius * 0.5d, 0.1d);
        level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 1.4f, 0.7f + 0.1f * wave);
    }

    /** Anything alive is fair game except the caster, their allies and the untouchable. */
    private static boolean canStrike(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !Friends.isOwnSide(caster, target);
    }
}
