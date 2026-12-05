package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The ninja's call: every clone that can hear it snaps back to the caster's side.
 *
 * <p>Clones are meant to be left behind - a worker posted at a mine or a treeline - and the one thing
 * that makes leaving them behind annoying is not knowing where they wandered off to. This pulls them
 * all home in one cast, fighters and workers alike. Meditating clones are deliberately left where they
 * are: they are sitting still by design, and dragging them across the map would only undo the
 * meditation.</p>
 *
 * <p>A clone in a chunk nobody has loaded is not reachable - there is no entity there to move, it is
 * only remembered by the save - so the call reaches as far as the loaded world does. Anything nearer
 * than that answers at once.</p>
 */
public class CloneRecallAbility extends Ability implements Ability.Cooldown {
    /**
     * How far a cast of this technique carries as a game event. An ordinary cast.
     */
    @Override
    public int noiseRadius() {
        return 24;
    }



    /** Chakra for one call. */
    private static final float CHAKRA_COST = 30.0f;

    private static final int COOLDOWN = 20 * 5;

    /** How far away a clone can be and still hear the call, in blocks. */
    private static final double CALL_RANGE = 256.0d;

    /** How far out from the caster a returning clone is placed, in blocks. */
    private static final double ARRIVE_RADIUS = 2.5d;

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
        float cost = this.masteryCost(ninjaData, CHAKRA_COST);
        // Nothing to call home: the cast is refused here so the caster is not charged for a shout
        // that no clone hears.
        if (!hasClones(player, ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.recall.none")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        Level level = player.level();
        List<ShadowCloneEntity> clones = findClones(player, ninjaData);
        if (clones.isEmpty()) {
            player.displayClientMessage(Component.translatable("jutsu.recall.none")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        int index = 0;
        double arriveRadius = Mastery.scaledBonus(ninjaData, this, (float) ARRIVE_RADIUS);
        for (ShadowCloneEntity clone : clones) {
            Vec3 arrival = findArrival(level, player, clone, index, clones.size(), arriveRadius);
            clone.getNavigation().stop();
            clone.setTarget(null);
            clone.teleportTo(arrival.x, arrival.y, arrival.z);
            clone.setDeltaMovement(Vec3.ZERO);
            clone.fallDistance = 0.0f;
            index++;
        }
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2d, player.getZ(),
                    20, arriveRadius, 0.3d, arriveRadius, 0.02d);
        }
        player.displayClientMessage(Component.translatable("jutsu.recall.count", clones.size())
                .withStyle(ChatFormatting.AQUA), true);
    }

    /**
     * The clones a call would actually reach: own, awake and inside the shout's range. Chunks that
     * are not loaded have no entity to move, so they cannot answer either.
     */
    private static List<ShadowCloneEntity> findClones(Player player, INinjaData ninjaData) {
        double callRange = Mastery.scaledBonus(ninjaData, NarutoAbilities.CLONE_RECALL.getId(), (float) CALL_RANGE);
        return player.level().getEntitiesOfClass(ShadowCloneEntity.class,
                player.getBoundingBox().inflate(callRange),
                clone -> clone.isOwnedBy(player) && !clone.isMeditating());
    }

    private static boolean hasClones(Player player, INinjaData ninjaData) {
        return !findClones(player, ninjaData).isEmpty();
    }

    /**
     * Finds an open spot for a returning clone: a ring around the caster, widening out until somewhere
     * the clone's own body fits is found, so a recalled clone is not dropped inside a wall to pop.
     */
    private static Vec3 findArrival(Level level, Player player, ShadowCloneEntity clone, int index, int total,
            double arriveRadius) {
        int steps = Math.max(1, total);
        for (int ring = 1; ring <= 3; ring++) {
            double radius = arriveRadius * ring;
            for (int step = 0; step < steps; step++) {
                double angle = (Math.PI * 2.0d / steps) * (index + step);
                Vec3 candidate = new Vec3(player.getX() + Math.cos(angle) * radius, player.getY(),
                        player.getZ() + Math.sin(angle) * radius);
                AABB box = clone.getBoundingBox().move(candidate.subtract(clone.position()));
                if (level.noCollision(clone, box)) {
                    return candidate;
                }
            }
        }
        return player.position();
    }
}
