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

import java.util.List;

/**
 * The ninja's dismissal: every clone that can hear it is popped where it stands.
 *
 * <p>Clones are meant to be left behind - a worker posted at a mine or a treeline - and the one thing
 * that makes leaving them behind annoying is not knowing where they wandered off to. This dismisses
 * them all in one cast, fighters, workers and meditating clones alike: they puff into smoke, a worker
 * hands its harvest straight to the caster, and a meditating clone drops its link and settles into the
 * rest that follows a meditation, so nothing is lost by calling them off.</p>
 *
 * <p>A clone in a chunk nobody has loaded is not reachable - there is no entity there to pop, it is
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

    /** How wide the smoke ring around the caster is, in blocks. */
    private static final double PUFF_RADIUS = 2.5d;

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
        // Nothing to dismiss: the cast is refused here so the caster is not charged for a shout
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
        for (ShadowCloneEntity clone : clones) {
            // dispel() is the same pop a timed-out clone gets: smoke, the poof, a worker's harvest
            // handed over, and a meditating clone's link dropped and rest started.
            clone.getNavigation().stop();
            clone.setTarget(null);
            clone.dispel();
        }
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2d, player.getZ(),
                    20, PUFF_RADIUS, 0.3d, PUFF_RADIUS, 0.02d);
        }
        player.displayClientMessage(Component.translatable("jutsu.recall.count", clones.size())
                .withStyle(ChatFormatting.AQUA), true);
    }

    /**
     * The clones a call would actually reach: own, alive and inside the shout's range. Meditating
     * clones answer as well - the call dismisses them rather than dragging them anywhere. Chunks that
     * are not loaded have no entity to pop, so they cannot answer either.
     */
    private static List<ShadowCloneEntity> findClones(Player player, INinjaData ninjaData) {
        double callRange = Mastery.scaledBonus(ninjaData, NarutoAbilities.CLONE_RECALL.getId(), (float) CALL_RANGE);
        return player.level().getEntitiesOfClass(ShadowCloneEntity.class,
                player.getBoundingBox().inflate(callRange),
                clone -> clone.isOwnedBy(player) && clone.isAlive());
    }

    private static boolean hasClones(Player player, INinjaData ninjaData) {
        return !findClones(player, ninjaData).isEmpty();
    }
}
