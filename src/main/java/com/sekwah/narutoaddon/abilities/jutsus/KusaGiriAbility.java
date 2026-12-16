package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * The grass-cutting sweep: a scythe stroke that clears a wide fan of growth in one pass.
 *
 * <p>A sword is a poor harvest tool and a ninja is often a farmer. This is the compromise the scythe
 * teaches: the blade is swung low and flat in an eighty-degree arc, reaching well beyond arm's length,
 * and the stroke is not meant for a body at all but for everything growing in front of the caster -
 * ripe crops, grass and ferns, flowers and leaves, the bushes and vines at head height, and the
 * cobwebs a cave mouth is strung with. The arc follows the gaze: held level it sweeps the field, and
 * raised it climbs, so a curtain of hanging vines above the caster is cut too. It cuts what a hand
 * could pick, drops it as the hand would, and leaves the soil, the stone and the trunks where they
 * were.</p>
 *
 * <p>What it refuses to touch matters as much as what it takes: only crops, bushes, flowers, leaves
 * and cobwebs are cut, so a swing in a store room does not open a chest, and a swing at a wall does
 * not mine it.</p>
 */
public class KusaGiriAbility extends Ability implements Ability.Cooldown, Ability.Channeled {

    /** A sweep through a field is heard across a yard, but not across a village. */
    @Override
    public int noiseRadius() {
        return 8;
    }

    /**
     * A field is cut once and then has to grow back, and a stroke that finds nothing is not practice
     * at all - so real strokes come far more rarely than the five-second cooldown alone suggests,
     * and the ordinary credit would ask for a whole harvest season of swinging. Eight times the
     * ordinary credit brings the bar to ninety percent in about thirty real strokes, which is a few
     * farming trips rather than a grind; the technique only ever grows in reach and price, so this
     * buys convenience, not power.
     */
    @Override
    public float masteryGain() {
        return 8.0f;
    }

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "kusa_giri");

    /** What the stroke costs, and how long the arm needs before the next one. */
    private static final float COST = 12.0f;
    private static final float HOLD_COST = 1.0f;
    private static final int STAMINA_REGEN_DELAY = 10;
    private static final int COOLDOWN = 100;

    /** Base reach of a tap, and the furthest a fully trained caster can reach. */
    private static final int BASE_RANGE = 6;
    private static final int MAX_RANGE = 30;

    /** Ticks of holding needed to extend the slash by one block. */
    private static final int TICKS_PER_BLOCK = 2;

    /** How far the slash reaches below and above the line of the gaze. */
    private static final int VERTICAL_BELOW = 1;
    private static final int VERTICAL_ABOVE = 2;

    /** Half of the 80 degree fan the blade covers. */
    private static final double HALF_ANGLE_DEGREES = 40.0d;

    /** Reserved mote count along the stroke; unused — the visual is drawn by TravellingArcEntity. */
    private static final int SWEEP_PARTICLES = 8;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // Asked once, when the stroke starts: a tap or the first tick of a hold. A hold's cooldown is
        // never asked by the framework, so without this the scythe could be swung again as soon as
        // the arm had stamina for it.
        if (chargeAmount <= 0 && this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        if (chargeAmount < 0) {
            float cost = this.masteryCost(ninjaData, COST);
            if (ninjaData.getStamina() < cost) {
                player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
                return false;
            }
            ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
            return true;
        }
        // Holding the slash open costs a little every tick.
        float cost = this.masteryCost(ninjaData, HOLD_COST);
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
        Vec3 look = player.getViewVector(1.0f);
        double horizontal = Math.hypot(look.x, look.z);
        double dirX;
        double dirZ;
        if (horizontal < 1.0e-4d) {
            Direction facing = player.getDirection();
            dirX = facing.getStepX();
            dirZ = facing.getStepZ();
        } else {
            dirX = look.x / horizontal;
            dirZ = look.z / horizontal;
        }

        int maxRange = BASE_RANGE + Math.round(this.masteryLevel(ninjaData) * (MAX_RANGE - BASE_RANGE));
        int range;
        if (ticksActive < 0) {
            range = BASE_RANGE;
        } else {
            range = Math.min(maxRange, BASE_RANGE + ticksActive / TICKS_PER_BLOCK);
        }
        range = Math.max(BASE_RANGE, range);

        double minDot = Math.cos(Math.toRadians(HALF_ANGLE_DEGREES));
        // The stroke lies in a plane that follows the gaze. Held level it sweeps the field at waist
        // and head height; raised, the same plane climbs with the look, so a curtain of vines above
        // the caster is cut instead of being ignored. Looking straight up or down has no usable
        // slope, so the sweep stays level there and relies on the block under the crosshair.
        double risePerBlock = horizontal < 1.0e-4d ? 0.0d : look.y / horizontal;
        BlockPos origin = player.blockPosition();
        int cut = 0;
        for (int dx = -range; dx <= range; dx++) {
            for (int dz = -range; dz <= range; dz++) {
                double distanceSq = dx * dx + dz * dz;
                if (distanceSq == 0 || distanceSq > range * range) {
                    continue;
                }
                // Outside the fan: the blade never reaches there.
                if ((dx * dirX + dz * dirZ) / Math.sqrt(distanceSq) < minDot) {
                    continue;
                }
                int centre = (int) Math.round(Math.sqrt(distanceSq) * risePerBlock);
                for (int layer = -VERTICAL_BELOW; layer <= VERTICAL_ABOVE; layer++) {
                    BlockPos pos = origin.offset(dx, centre + layer, dz);
                    if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight()) {
                        continue;
                    }
                    if (harvestable(level.getBlockState(pos)) && level.mayInteract(player, pos)) {
                        cut += cutPlant(level, pos, player);
                    }
                }
            }
        }

        TravellingArcEntity wave = new TravellingArcEntity(level, player, range,
                Math.cos(Math.toRadians(HALF_ANGLE_DEGREES)), 0.0f,
                TravellingArcEntity.KIND_VISUAL, false, 0, 0.0f);
        level.addFreshEntity(wave);

        if (cut > 0) {
            // A stroke that actually took something is what the cooldown is for; a swing at air costs
            // nothing but the effort. Registered here because a hold's cooldown is never asked for by
            // the channel framework.
            this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9f, 1.4f);
        } else {
            // A wave that cut nothing is a swing at air, not practice.
            com.sekwah.narutoaddon.bridge.CastResult.failed(player, this);
        }
    }

    private static int cutPlant(ServerLevel level, BlockPos pos, Player player) {
        BlockState state = level.getBlockState(pos);
        if (!harvestable(state)) {
            return 0;
        }
        Block block = state.getBlock();
        int destroyed = 0;
        if (block instanceof DoublePlantBlock) {
            DoubleBlockHalf half = state.getValue(DoublePlantBlock.HALF);
            BlockPos other = half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState otherState = level.getBlockState(other);
            boolean otherHarvestable = harvestable(otherState) && !otherState.isAir();
            // Avoid re-destroying a half the loop will reach on its own.
            if (otherHarvestable && !level.getBlockState(other).isAir()) {
                if (level.destroyBlock(other, true, player)) {
                    destroyed++;
                }
            }
        }
        // Destroy the targeted block itself last so the second half check above stays valid.
        if (!level.getBlockState(pos).isAir()) {
            if (level.destroyBlock(pos, true, player)) {
                destroyed++;
            }
        }
        return destroyed;
    }

    /** @return whether the block is something a hand could take: a ripe crop, a bush or leaves. */
    private static boolean harvestable(BlockState state) {
        if (state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        // Crops come first: they are bushes too, and only a ripe one is worth cutting.
        if (block instanceof CropBlock crop) {
            return crop.isMaxAge(state);
        }
        // Every flower, including the two block tall ones.
        if (block instanceof FlowerBlock || block instanceof DoublePlantBlock) {
            return true;
        }
        if (state.is(Blocks.GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.TALL_GRASS) || state.is(Blocks.LARGE_FERN)
                || state.is(Blocks.DEAD_BUSH) || state.is(Blocks.SUGAR_CANE)
                || state.is(Blocks.BAMBOO) || state.is(Blocks.BAMBOO_SAPLING)
                // Cobwebs are not a plant, but a scythe through a cave mouth is exactly what a
                // ninja wants, and the stroke already refuses chests and walls.
                || state.is(Blocks.COBWEB)
                || state.is(Blocks.VINE) || state.is(Blocks.GLOW_LICHEN)
                || state.is(Blocks.LILY_PAD) || state.is(Blocks.SEAGRASS)
                || state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT)
                || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.NETHER_WART)
                || state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT)
                || state.is(Blocks.WEEPING_VINES) || state.is(Blocks.WEEPING_VINES_PLANT)
                || state.is(Blocks.TWISTING_VINES) || state.is(Blocks.TWISTING_VINES_PLANT)
                || state.is(Blocks.CRIMSON_ROOTS) || state.is(Blocks.WARPED_ROOTS)
                || state.is(Blocks.NETHER_SPROUTS) || state.is(Blocks.HANGING_ROOTS)) {
            return true;
        }
        return block instanceof BushBlock || block instanceof LeavesBlock;
    }
}
