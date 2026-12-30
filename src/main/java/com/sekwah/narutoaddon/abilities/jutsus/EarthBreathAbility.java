package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.world.EarthRestoreSavedData;
import com.sekwah.narutoaddon.world.WorldEnvironment;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Earth Breath: a Wood Release breath that mends ground broken by explosions.
 *
 * <p>Every explosion leaves a short-lived memory of where the ground broke (see
 * {@link EarthRestoreSavedData}). Holding this breath sprays the usual cone and fills those spots
 * wherever the cone reaches empty air, so a crater fills from the bottom as the caster breathes
 * over it. The fill is plain earth or stone, not the exact block that stood there: loose soil-like
 * blocks become dirt and everything else becomes stone, so ores, logs and player blocks are never
 * conjured back. Only ordinary full blocks destroyed within the last ten minutes are remembered;
 * plants, flowers, containers and other partial blocks are never restored. Only spots that are
 * still air are filled: fire is left burning and fluids and player builds are left alone.</p>
 *
 * <p>Unlike the other breaths, the price is paid per restored block rather than per tick: four
 * chakra at first, two at full mastery. A breath that finds nothing to mend costs nothing, and
 * holding it over bare air earns no mastery - only the blocks actually restored count as practice.
 * Blocks trickle back one at a time instead of in per-second bursts: one every five ticks (four a
 * second) at first, one every two ticks (ten a second) at full mastery. Reach is the shared breath
 * reach of four to seven blocks.</p>
 */
public class EarthBreathAbility extends AbstractBreathAbility {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "earth_breath");

    /** Chakra paid for each restored block at no mastery, and at full mastery. */
    private static final float COST_PER_BLOCK = 4.0f;
    private static final float COST_PER_BLOCK_MASTERED = 2.0f;

    /** Blocks restored per second at no mastery, and at full mastery. */
    private static final int BLOCKS_PER_SECOND = 4;
    private static final int BLOCKS_PER_SECOND_MASTERED = 10;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** Persistent-data key of the channel tick on which the next single block may be restored. */
    private static final String NEXT_BLOCK_TAG = "narutoaddon:earth_breath_next_block";

    @Override
    protected SoundEvent breathSound() {
        return SoundEvents.ROOTED_DIRT_PLACE;
    }

    @Override
    protected ParticleOptions breathParticle() {
        return ParticleTypes.CLOUD;
    }

    @Override
    protected ParticleOptions secondaryParticle() {
        return ParticleTypes.COMPOSTER;
    }

    @Override
    protected WorldEnvironment.Element element() {
        return WorldEnvironment.Element.WOOD;
    }

    /** This breath belongs to Wood Release, even though what it mends is earth and stone. */
    @Override
    public Nature nature() {
        return Nature.WOOD;
    }

    /** Price of one restored block at this caster's mastery: four chakra, down to two mastered. */
    private float costPerBlock(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, this, COST_PER_BLOCK, COST_PER_BLOCK_MASTERED);
    }

    /** Ticks between two restored blocks: five at first, two at full mastery. */
    private int blockIntervalTicks(INinjaData ninjaData) {
        int perSecond = Mastery.scaledInt(ninjaData, this, BLOCKS_PER_SECOND, BLOCKS_PER_SECOND_MASTERED);
        return Math.max(1, Math.round(20.0f / perSecond));
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // The channel itself is free; the breath pays as it puts blocks back. This only closes the
        // hold once the next block can no longer be afforded, and refuses an opening with no pool.
        float cost = costPerBlock(ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        float mastery = this.masteryLevel(ninjaData);
        if (ticksChanneled == 0) {
            level.playSound(null, player, breathSound(), SoundSource.PLAYERS, 0.7f, 1.0f);
            player.getPersistentData().putInt(NEXT_BLOCK_TAG, 0);
        }
        emitBreath(level, player, mastery);
        // One block at a time on its own short beat, so the crater fills smoothly rather than in a
        // lump once a second. The cadence is re-read from mastery every time, so it tightens as the
        // technique is practised.
        int nextBlock = player.getPersistentData().getInt(NEXT_BLOCK_TAG);
        if (ticksChanneled >= nextBlock) {
            int interval = blockIntervalTicks(ninjaData);
            player.getPersistentData().putInt(NEXT_BLOCK_TAG, ticksChanneled + interval);
            int restored = restoreBlocks(level, player, ninjaData, mastery, 1);
            // A breath that touches nothing is not practice: otherwise a caster could master the
            // technique for free by holding the keys at an empty wall.
            if (restored > 0) {
                this.recordMasteryCredit(player, ninjaData, BREATH_MASTERY_CREDIT_PER_TICK * interval);
            }
        }
    }

    @Override
    protected void affectEntities(ServerLevel level, Player player, float mastery) {
        // Earth breath mends the ground, not the creatures standing on it.
    }

    @Override
    protected void affectBlocks(ServerLevel level, Player player, float mastery) {
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        // A tap that never held the channel is a single short puff: one quick touch of the ground.
        restoreBlocks(level, player, ninjaData, mastery, 1);
    }

    /** Restores up to {@code limit} remembered blocks inside the cone. */
    private int restoreBlocks(ServerLevel level, Player player, INinjaData ninjaData, float mastery,
                              int limit) {
        float cost = costPerBlock(ninjaData);
        if (ninjaData.getChakra() < cost) {
            return 0;
        }
        EarthRestoreSavedData remembered = EarthRestoreSavedData.get(level);
        long now = level.getGameTime();
        int budget = Math.max(1, limit);
        double range = range(player, mastery);
        Vec3 eye = player.getEyePosition();

        List<BlockPos> candidates = new ArrayList<>();
        forEachConeBlock(player, range, pos -> {
            if (!level.isLoaded(pos) || !level.getBlockState(pos).isAir()) {
                return;
            }
            if (remembered.restoreState(pos, now) == null) {
                return;
            }
            candidates.add(pos);
        });
        if (candidates.isEmpty()) {
            return 0;
        }
        // Mend the pit from the bottom up, and within one layer take the farthest block first. Taking
        // the nearest top blocks first only sealed the hole with a lid before the depth underneath
        // was filled; the lowest layer is the real bottom of the crater, and the outer edge fills
        // last so the breath never walls itself off from the rest.
        Comparator<BlockPos> bottomFirst = Comparator
                .comparingInt((BlockPos pos) -> pos.getY())
                .thenComparingDouble((BlockPos pos) -> -pos.distToCenterSqr(eye.x, eye.y, eye.z));
        candidates.sort(bottomFirst);

        int restored = 0;
        for (BlockPos pos : candidates) {
            if (restored >= budget || ninjaData.getChakra() < cost) {
                break;
            }
            if (!level.getBlockState(pos).isAir()) {
                continue;
            }
            BlockState state = remembered.restoreState(pos, now);
            if (state == null) {
                continue;
            }
            if (level.setBlock(pos, state, 3)) {
                ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
                remembered.forget(pos);
                restored++;
                level.sendParticles(ParticleTypes.POOF,
                        pos.getX() + 0.5d, pos.getY() + 0.5d, pos.getZ() + 0.5d,
                        2, 0.3d, 0.2d, 0.3d, 0.0d);
                if (level.random.nextInt(4) == 0) {
                    level.playSound(null, pos, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.BLOCKS,
                            0.25f, 0.6f + level.random.nextFloat() * 0.3f);
                }
            }
        }
        return restored;
    }
}
