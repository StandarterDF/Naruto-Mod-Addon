package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Shadow Imitation: the caster's shadow runs out to a body and holds it still.
 *
 * <p>It is a held technique, not a strike. While the seal is kept and the caster stands still, the
 * looked-at creature is rooted where it stands: its own goals are switched off, its legs are heavy,
 * and it cannot turn on the caster. The price grows with how much stronger the body being held is
 * than the caster - a chicken costs almost nothing, an equal costs a steady trickle, and a brute
 * many times the caster's own size is what empties a pool - so the technique is a question of
 * whether the caster can afford to keep the thing they caught.</p>
 *
 * <p>The hold is a mark on the victim, refreshed every tick. {@code ShadowGrabEvents} gives the body
 * its own mind back when the mark expires, which is what keeps a stopped server or a caster who
 * logged out from leaving a mob frozen forever.</p>
 */
public class ShadowGrabAbility extends Ability implements Ability.Channeled {

    /** A shadow moving across the ground is quiet; the strain is in the caster, not the air. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "shadow_grab");

    /** Game time until which the victim is held. Refreshed every active tick. */
    public static final String UNTIL_TAG = "narutomod:shadow_grab_until";

    /** UUID of the caster holding the shadow. */
    public static final String SOURCE_TAG = "narutomod:shadow_grab_source";

    /** How far the shadow can reach. */
    private static final double RANGE = 16.0d;

    /** Chakra paid to open the hold; the upkeep then scales with the victim's health relative to the caster's. */
    private static final float OPEN_COST = 15.0f;

    /**
     * Upkeep per tick: a small base plus a share for every multiple of the caster's own maximum health
     * the victim carries. A body of the same size as the caster is cheap to hold; a brute three times
     * the caster's size costs a few points a tick; a boss of twenty times the caster's health hits the
     * ceiling. The old formula read the victim's absolute health, so a modpack mob with three hundred
     * health drained a thousand-point pool in seconds no matter how strong the caster was.
     */
    private static final float BASE_UPKEEP = 0.2f;
    private static final float UPKEEP_PER_HEALTH_RATIO = 0.25f;

    /** The comparison stops here: past this many times the caster's health the extra bulk is free. */
    private static final float MAX_HEALTH_RATIO = 20.0f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** How far ahead the mark is kept. */
    private static final int MARK_GRACE = 5;

    /** A stunned body is also slowed so the pose reads as a hold rather than a frozen mob. */
    private static final int SLOW_AMPLIFIER = 6;
    private static final int SLOW_TICKS = 15;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }


    /** A tap has nothing to hold: the seal has to be kept. */
    @Override
    public boolean canActivateBelowMinCharge() {
        return false;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        Mob target = findTarget(player);
        if (target == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.shadow_grab.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float base = chargeAmount == 0 ? OPEN_COST : upkeepFor(player, target);
        float cost = this.masteryCost(ninjaData, base);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    /**
     * @return chakra per tick the hold costs: the base plus the victim's health measured against the
     *         caster's own, so a strength difference is what the price reflects rather than the raw
     *         health bar of the target
     */
    private static float upkeepFor(Player caster, Mob target) {
        float ratio = Mth.clamp(target.getMaxHealth() / Math.max(1.0f, caster.getMaxHealth()),
                0.0f, MAX_HEALTH_RATIO);
        return BASE_UPKEEP + UPKEEP_PER_HEALTH_RATIO * ratio;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Mob target = findTarget(player);
        if (target == null) {
            return;
        }
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        hold(target, player, level);
        drawShadow(level, player, target);
    }

    /** Stamps the hold on the victim and reads the stance from it. */
    private static void hold(Mob target, Player caster, ServerLevel level) {
        CompoundTag data = target.getPersistentData();
        data.putLong(UNTIL_TAG, level.getGameTime() + MARK_GRACE);
        data.putString(SOURCE_TAG, caster.getStringUUID());
        target.setNoAi(true);
        target.setTarget(null);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOW_TICKS,
                SLOW_AMPLIFIER, false, false));
    }

    /** The shadow on the ground between the two bodies, so the hold is visible from either side. */
    private static void drawShadow(ServerLevel level, Player caster, Mob target) {
        Vec3 from = caster.position();
        Vec3 to = target.position();
        int points = 12;
        for (int i = 1; i <= points; i++) {
            Vec3 at = from.add(to.subtract(from).scale(i / (double) (points + 1)));
            level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.05d, at.z,
                    1, 0.05d, 0.0d, 0.05d, 0.0d);
        }
        if (caster.tickCount % 10 == 0) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 0.35f, 0.7f);
        }
    }

    /** The looked-at mob, if it is alive and not on the caster's side. */
    private static Mob findTarget(Player player) {
        if (Targeting.softTarget(player, RANGE, e -> e instanceof Mob) instanceof Mob mob
                && mob.isAlive() && !mob.isSpectator() && !mob.isRemoved()
                && !mob.isAlliedTo(player) && !Friends.areFriends(player, mob)) {
            return mob;
        }
        return null;
    }

    /**
     * Releasing the seal (or running dry) gives every body this caster was holding its own mind back.
     * The lookup is by the mark rather than by a remembered reference, so a target that was swapped
     * or unloaded mid-hold is still cleaned up.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        List<Mob> held = level.getEntitiesOfClass(Mob.class,
                player.getBoundingBox().inflate(RANGE * 2.0d),
                mob -> player.getStringUUID().equals(mob.getPersistentData().getString(SOURCE_TAG)));
        for (Mob mob : held) {
            mob.getPersistentData().remove(UNTIL_TAG);
            mob.getPersistentData().remove(SOURCE_TAG);
            mob.setNoAi(false);
        }
    }

    /** A held technique is credited per tick, not per activation. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }
}
