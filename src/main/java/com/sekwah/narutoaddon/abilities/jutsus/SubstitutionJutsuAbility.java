package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.SubstitutionLogEntity;
import com.sekwah.narutoaddon.skills.SkillEffect;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.sounds.NarutoSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public class SubstitutionJutsuAbility extends Ability implements Ability.Channeled {
    /**
     * How far a cast of this technique carries as a game event. Soft, heard only up close.
     */
    @Override
    public int noiseRadius() {
        return 8;
    }

    public static int MAX_MARKER_DISTANCE = 70;

    /**
     * A mark this close is where the caster already stands: swapping with it is a no-op. Treat it
     * as no mark at all and make the short escape instead.
     */
    private static final double MIN_MARKER_DISTANCE = 4.0d;

    /** Random escape bands, widest first. Radius is half the square the point is drawn from. */
    private static final double[] ESCAPE_RADII = {25.0d, 18.0d, 12.0d, 8.0d};

    /** Deterministic fallback rings, used when the random points all land in stone. */
    private static final double[] SAFE_RADII = {4.0d, 6.0d, 8.0d, 10.0d, 12.0d, 16.0d};

    /** Directions tried on each deterministic ring: eight is too coarse in a corridor. */
    private static final int SAFE_DIRECTIONS = 16;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public long defaultCombo() {
        return 12;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // A tap inside a Shadow Imitation release window hands the hold to a clone instead of
        // substituting: it costs no charge, so the ordinary charge check must not refuse it.
        if (chargeAmount == -1 && ShadowGrabAbility.isHandoffAvailable(player, ninjaData)) {
            return true;
        }
        if (ninjaData.getSubstitutionCount() < 1 && chargeAmount == -1) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughcharges", Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            player.playNotifySound( com.sekwah.narutomod.sounds.NarutoSounds.JUTSU_FAIL.get(), SoundSource.PLAYERS, 0.5f, 1.0f);
            return false;
        }
        return true;
    }

    @Override
    public String getTranslationKey(INinjaData ninjaData, int ticksActive) {
        var mainString = super.getTranslationKey(ninjaData, ticksActive);
        if(ticksActive <= 1) {
            return mainString;
        } else {
            return mainString + ".mark";
        }
    }

    /**
     * Due to the nature of this ability all costs and other things will be handled here.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (ticksActive == -1 && ShadowGrabAbility.tryHandoff(player, ninjaData)) {
            return;
        }
        if(ticksActive == -1) {
            // Activate
            Vec3 loc = ninjaData.getSubstitutionLoc();
            double distance = loc != null ? player.position().distanceTo(loc) : 0;
            int maxDistance = (int) (MAX_MARKER_DISTANCE * (1.0f + 0.5f * Mastery.level(ninjaData, this)));
            Vec3 marker = loc == null ? null : new Vec3(loc.x, loc.y - 2, loc.z);
            boolean markerUsable = marker != null
                    && distance >= MIN_MARKER_DISTANCE
                    && Math.round(distance) <= maxDistance
                    && player.level().dimension().location().equals(ninjaData.getSubstitutionDimension())
                    && canStandAt(player, marker);
            if (markerUsable) {
                if(!player.isCreative()) ninjaData.useSubstitution(1);
                spawnLogAt(player, player.position(), ninjaData);
                player.teleportTo(marker.x, marker.y, marker.z);
                ShadowGrabAbility.breakHoldOn(player);
                ninjaData.setSubstitutionLoc(null, null);
            } else {
                Vec3 originalPosition = player.position();
                if(this.randomTeleportPlayer(player, ninjaData)) {
                    if(!player.isCreative()) ninjaData.useSubstitution(1);
                    spawnLogAt(player, originalPosition, ninjaData);
                    ShadowGrabAbility.breakHoldOn(player);
                } else {
                    // No room to move: do not eat the charge for a substitution that never happened.
                    player.displayClientMessage(Component.translatable("jutsu.fail.substitution.noroom",
                            Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                            .withStyle(ChatFormatting.RED), true);
                    player.playNotifySound(com.sekwah.narutomod.sounds.NarutoSounds.JUTSU_FAIL.get(),
                            SoundSource.PLAYERS, 0.5f, 1.0f);
                }
            }
        } else {
            ninjaData.setSubstitutionLoc(player.position().add(0, 2, 0), player.level().dimension().location());
            // Mark
        }
    }

    /** Whether the caster's body fits at the target spot; a marker under new stone is not usable. */
    private static boolean canStandAt(Player player, Vec3 target) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        BlockPos pos = BlockPos.containing(target);
        return level.isLoaded(pos)
                && level.noCollision(player, player.getBoundingBox().move(target.subtract(player.position())));
    }

    public void spawnLogAt(Player player, Vec3 pos, INinjaData ninjaData) {
        // Five ticks of cover by default; the endurance branch can stretch the veil out a little so
        // a substitution buys enough time to break line of sight and slip away.
        int veil = 5 + (int) SkillTree.bonus(ninjaData.getSkillData().getUnlocked(),
                SkillEffect.SUBSTITUTION_INVISIBILITY);
        ninjaData.setInvisibleTicks(veil);
        player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, veil, 0, false, false));
        SubstitutionLogEntity log = new SubstitutionLogEntity(player.level());
        log.setPos(pos.add(0, 1, 0));
        player.level().addFreshEntity(log);
        if(player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CLOUD,
                    pos.x,
                    pos.y + (player.getBbHeight() / 2),
                    pos.z,
                    100,
                    0.5, 0.7, 0.5, 0);
        }
    }

    public boolean randomTeleportPlayer(Player player, INinjaData ninjaData) {
        // The old single 25-block band failed outright in a cave: every point landed in stone, the
        // player did not move and the charge was gone. Try shorter bands before giving up.
        for (double radius : ESCAPE_RADII) {
            double minDistance = Math.min(10.0d, radius);
            for (int i = 0; i < 16; i++) {
                double x = player.getX() + (player.getRandom().nextDouble() - 0.5D) * 2.0D * radius;
                double y = Mth.clamp(player.getY() + (double)(player.getRandom().nextInt(16) - 8),
                        player.level().getMinBuildHeight(),
                        player.level().getMinBuildHeight() + ((ServerLevel)player.level()).getLogicalHeight() - 1);
                double z = player.getZ() + (player.getRandom().nextDouble() - 0.5D) * 2.0D * radius;
                if(player.distanceToSqr(x, y, z) >= minDistance * minDistance
                        && player.randomTeleport(x, y, z, false)) {
                    return true;
                }
            }
        }
        return deterministicEscape(player);
    }

    /**
     * Last resort for tight caves: walk rings around the caster and take the first spot where the
     * body fits, the feet have ground under them and there is no fluid to land in. The point may
     * be a wall away - substitution is a blink, not a walk - but it is a real displacement instead
     * of a no-op.
     */
    private static boolean deterministicEscape(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        Vec3 from = player.position();
        for (double radius : SAFE_RADII) {
            for (int i = 0; i < SAFE_DIRECTIONS; i++) {
                double angle = (Math.PI * 2.0d * i) / SAFE_DIRECTIONS;
                double x = from.x + Math.cos(angle) * radius;
                double z = from.z + Math.sin(angle) * radius;
                for (int dy = 1; dy >= -3; dy--) {
                    double y = from.y + dy;
                    if (y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight() - 1) {
                        continue;
                    }
                    BlockPos feet = BlockPos.containing(x, y, z);
                    if (!level.isLoaded(feet)
                            || !level.getBlockState(feet).isAir()
                            || !level.getBlockState(feet.above()).isAir()
                            || !level.getBlockState(feet.below()).blocksMotion()
                            || !level.getFluidState(feet).isEmpty()) {
                        continue;
                    }
                    Vec3 target = new Vec3(feet.getX() + 0.5d, feet.getY(), feet.getZ() + 0.5d);
                    if (player.distanceToSqr(target) < MIN_MARKER_DISTANCE * MIN_MARKER_DISTANCE
                            || !level.noCollision(player, player.getBoundingBox().move(target.subtract(from)))) {
                        continue;
                    }
                    player.teleportTo(target.x, target.y, target.z);
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean hideChannelMessages() {
        return false;
    }

    @Override
    public boolean useChargedMessages() {
        return true;
    }
}
