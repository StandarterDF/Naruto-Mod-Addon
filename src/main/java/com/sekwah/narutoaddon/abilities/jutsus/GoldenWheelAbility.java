package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.ScalingDamage;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Tenseigan branch: the Golden Wheel Reincarnation Explosion - a channeled golden blade that cuts
 * through bodies and blocks. Canon swings it through the moon itself, so it reaches further and hits
 * harder than the old 20-per-tick line; the channel price and the block-speed cap keep it honest.
 *
 * <p>Terrain is cut by default; holding shift turns the beam into a bodies-only cut and leaves every
 * block where it is. The damage, range and price are the same in both modes, so the stance can be used
 * inside a base without sawing it in half.</p>
 */
public class GoldenWheelAbility extends Ability implements Ability.Channeled {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "golden_wheel");

    private static final float COST_PER_TICK = 0.8f;
    private static final int CHAKRA_REGEN_DELAY = 20;
    private static final double RANGE = 40.0d;
    private static final double LINE_RADIUS = 1.5d;

    /**
     * Damage delivered by one tick of the beam, at no mastery and at full mastery. The beam runs
     * every tick - a channel that only bit every five ticks read as a slow pulse, not a blade - and
     * its damage type is tagged {@code minecraft:bypasses_cooldown}, so the 20-tick hurt immunity of
     * a target no longer swallows three of every four hits. Nine points a tick is 180 damage per
     * second at full mastery before the health-share part, against 120 for the old line, and the
     * wheel finally feels like the continuous cut it is meant to be.
     */
    private static final float DAMAGE = 6.0f;

    /**
     * Share of the target's maximum health added to each tick: 0.25% at no mastery, 0.4% at full
     * mastery. The flat hit decides on a vanilla mob; the share keeps a five-digit health bar
     * moving without turning a single tick into an execution.
     */
    private static final float SHARE = 0.0025f;

    /** Per-tick ceiling on the health share against non-player bodies. */
    private static final float PVE_CAP = 4.0f;

    /** Per-tick ceiling on the health share against players. */
    private static final float PVP_CAP = 1.5f;

    /** Blocks carved per tick: the old ten every five ticks, spread over every tick instead. */
    private static final int MAX_BLOCKS_PER_TICK = 2;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!TenseiganAbility.requireOpen(player, ninjaData, this)) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST_PER_TICK);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // Channeled: per-tick work lives in handleChannelling.
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        double range = Mastery.scaledBonus(ninjaData, this, (float) RANGE);
        double lineRadius = Mastery.scaledBonus(ninjaData, this, (float) LINE_RADIUS);
        float damage = Mastery.scaledBonus(ninjaData, this, DAMAGE);
        float share = Mastery.scaled(ninjaData, this, SHARE, 0.004f);

        HitResult hit = player.pick(range, 0.0f, true);
        Vec3 start = player.getEyePosition();
        Vec3 end;
        if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult bhr) {
            end = bhr.getLocation();
        } else {
            end = start.add(player.getLookAngle().scale(range));
        }
        double dist = start.distanceTo(end);
        if (dist < 0.01d) {
            return;
        }
        Vec3 dir = end.subtract(start).normalize();

        // Damage every living entity within the line radius.
        AABB box = new AABB(start, end).inflate(lineRadius);
        Set<LivingEntity> toHurt = new HashSet<>();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !e.isRemoved() && !com.sekwah.narutoaddon.friends.Friends.isOwnSide(player, e))) {
            Vec3 center = entity.position().add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
            Vec3 toEntity = center.subtract(start);
            double proj = toEntity.dot(dir);
            proj = Math.max(0.0d, Math.min(dist, proj));
            Vec3 closest = start.add(dir.scale(proj));
            if (center.distanceTo(closest) <= lineRadius) {
                toHurt.add(entity);
            }
        }
        for (LivingEntity entity : toHurt) {
            float amount = ScalingDamage.percentOrFlat(entity, damage, share, PVE_CAP, PVP_CAP);
            entity.hurt(com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes.getDamageSource(
                    level, com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes.GOLDEN_WHEEL, player), amount);
        }

        // Remove soft blocks along the line, capped per tick. Holding shift keeps the landscape
        // intact: the wheel still cuts bodies, but a caster standing in their own courtyard or on a
        // build should not have to erase the ground to use a war technique. The default still carves
        // terrain, as the canon wheel does.
        if (!player.isShiftKeyDown()) {
            int removed = 0;
            Set<BlockPos> seen = new HashSet<>();
            double step = 0.5d;
            for (double t = 0.0d; t <= dist && removed < MAX_BLOCKS_PER_TICK; t += step) {
                Vec3 p = start.add(dir.scale(t));
                BlockPos pos = new BlockPos((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
                if (!seen.add(pos)) {
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                if (state.isAir()) {
                    continue;
                }
                if (state.hasBlockEntity()) {
                    continue;
                }
                if (state.is(Blocks.BEDROCK)) {
                    continue;
                }
                float speed = state.getDestroySpeed(level, pos);
                if (speed < 0.0f || speed > 3.0f) {
                    continue;
                }
                level.removeBlock(pos, false);
                removed++;
            }
        }

        // Particles along the line. The damage runs every tick, but the trail is drawn every third:
        // a full 40-block line at twenty ticks a second is hundreds of packets for no extra look.
        if (ticksChanneled % 3 == 0) {
            for (double t = 0.0d; t <= dist; t += 1.0d) {
                Vec3 p = start.add(dir.scale(t));
                level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z,
                        1, 0.02d, 0.02d, 0.02d, 0.0d);
                if (t % 2.0d == 0.0d) {
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z,
                            1, 0.02d, 0.02d, 0.02d, 0.0d);
                }
            }
        }
    }
}
