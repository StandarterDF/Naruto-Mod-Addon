package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.util.ElementalStates;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutoaddon.world.WorldEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * A cold jet of water chakra breathed out in front of the caster.
 *
 * <p>It is the quiet, practical counterpart to the fire breath: it burns nothing, but it puts things
 * out and waters things down. A creature caught in it has its fire put out and is nudged back a
 * little by the pressure; water-born creatures that fear water are hurt by it. A spread of flame is
 * snuffed out, a lit campfire is put out, a dry sponge is soaked back into a wet one, farmland is
 * watered, dirt turns to mud, cauldrons fill up, concrete powder sets, copper weathers faster and a
 * cauldron (or ice) never stays the way it was. In the Nether the water turns to steam before it can
 * touch the ground, so only the creatures feel it. Mastery is spent on how far the jet reaches and
 * how hard it presses.</p>
 */
public class WaterBreathAbility extends AbstractBreathAbility {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "water_breath");

    /** How hard the jet presses a creature back, from untrained to mastered. */
    private static final float PUSH_MIN = 0.12f;
    private static final float PUSH_MAX = 0.3f;

    /** How many blocks one pulse may change, so a jet does not rewrite a whole field at once. */
    private static final int MAX_BLOCK_CHANGES = 64;

    /** Fire is put out first and on its own budget, so a field of dirt cannot starve it. */
    private static final int MAX_FIRE_CHANGES = 48;

    /** Damage dealt to creatures that are naturally hurt by water (blazes, magma cubes, endermen). */
    private static final float WATER_DAMAGE_MIN = 2.0f;
    private static final float WATER_DAMAGE_MAX = 8.0f;

    /** Chance for a block of copper in the jet to weather one step further. */
    private static final float COPPER_WEATHER_CHANCE = 0.12f;

    /**
     * The jet washes one shovelful out of the sand or gravel under the crosshair per pulse, so a
     * beach is panned deliberately rather than erased at random.
     */

    /** How many pieces one pile of raw ore becomes, from untrained to mastered. */
    private static final int ORE_ENRICH_MIN = 5;
    private static final int ORE_ENRICH_MAX = 18;

    /** Iron and gold break down into nuggets: one ore gives an ingot's worth, a mastered jet more. */
    private static final int NUGGETS_PER_ORE = 9;
    private static final int NUGGET_BONUS_MAX = 9;

    /** Marks an item already washed by a jet, so the same pile is not inflated twice. */
    private static final String WASHED_TAG = "narutomod:ore_washed";

    /** What a washed block of sand or gravel can give up, and how often each is found. */
    private static final Item[] WASH_FINDS = {
            Items.COAL, Items.RAW_COPPER, Items.RAW_IRON, Items.RAW_GOLD,
            Items.REDSTONE, Items.LAPIS_LAZULI, Items.QUARTZ, Items.EMERALD, Items.DIAMOND
    };
    private static final int[] WASH_WEIGHTS = {22, 20, 18, 10, 8, 6, 5, 2, 1};

    @Override
    protected SoundEvent breathSound() {
        return SoundEvents.PLAYER_SPLASH;
    }

    @Override
    protected ParticleOptions breathParticle() {
        return ParticleTypes.SPLASH;
    }

    @Override
    protected ParticleOptions secondaryParticle() {
        return ParticleTypes.BUBBLE;
    }

    @Override
    protected WorldEnvironment.Element element() {
        return WorldEnvironment.Element.WATER;
    }

    /**
     * The jet reaches further than the other breaths. It is the one breath aimed at the world -
     * putting out a spreading fire, panning a beach, soaking a field - and a four-block puff could
     * not reach the fire it was pointed at.
     */
    @Override
    protected double rangeMin() {
        return 6.0d;
    }

    @Override
    protected double rangeMax() {
        return 12.0d;
    }

    /** A dense, wide spray: the old six-point jet read as a thin line of splashes. */
    @Override
    protected int visualSteps() {
        return 10;
    }

    @Override
    protected int particlesPerStep() {
        return 6;
    }

    /** Water puts out what it touches the moment it touches it, so the jet ticks faster than fire. */
    @Override
    protected int affectInterval() {
        return 10;
    }

    @Override
    protected int blockInterval() {
        // Twice a second is enough to snuff a spreading fire and keeps the cone walk (a 25-block
        // cube at full reach) from running every other tick.
        return 10;
    }

    @Override
    protected void affectEntities(ServerLevel level, Player player, float mastery) {
        // A caster standing in their own fire breathes water too: the jet starts at the mouth.
        if (player.isOnFire()) {
            player.clearFire();
        }
        float push = Mth.lerp(mastery, PUSH_MIN, PUSH_MAX);
        double range = range(player, mastery);
        float baseDamage = Mth.lerp(mastery, WATER_DAMAGE_MIN, WATER_DAMAGE_MAX);
        Vec3 look = player.getViewVector(1.0f);
        for (LivingEntity target : coneEntities(level, player, range)) {
            // The water factor has to see the fire before it is put out, so the +15% for a burning
            // body lands; the state change itself is applied next to the hurt, not inside the read.
            boolean burning = target.isOnFire();
            float factor = ElementalPower.damageFactor(player, target, Nature.WATER);
            if (burning) {
                target.clearFire();
                // Water meeting flame is a burst of steam, not a silent snuff: the hiss and the cloud
                // are the point, and the creature is left soaked rather than merely unlit.
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.8f, 0.8f);
                level.sendParticles(ParticleTypes.CLOUD,
                        target.getX(), target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                        12, 0.4d, 0.4d, 0.4d, 0.03d);
            }
            if (target.isSensitiveToWater()) {
                com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
                target.hurt(level.damageSources().drown(),
                        com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(player, baseDamage * factor));
                level.sendParticles(ParticleTypes.CLOUD,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                        6, 0.3d, 0.3d, 0.3d, 0.02d);
            }
            ElementalPower.applyStateEffects(target, Nature.WATER);
            ElementalStates.setWet(target, ElementalStates.wetTicksAt(level, target.blockPosition()));
            if (ElementalStates.freezingAt(level, target.blockPosition())) {
                ElementalStates.setChilled(target, ElementalStates.CHILLED_TICKS);
            }
            target.push(look.x * push, 0.0d, look.z * push);
            target.hurtMarked = true;
        }
    }

    /**
     * Puts out every flame the jet reaches, on a budget of its own, before anything else is touched.
     *
     * <p>Fire, soul fire, lit campfires and candles are the things the owner aims the jet at; the old
     * single pass walked the cone from its corner and could spend all of its changes on mud and
     * concrete before reaching the fire. The stream is wider than its cone, too: a block on the
     * ground under the crosshair or at the caster's feet is at a steeper angle than the cone's
     * half-angle, so the walk is the jet's own shape ({@link BreathCone#forEachJetBlock}) rather
     * than the plain cone. The Nether is skipped: water boils away before it lands.</p>
     */
    private void extinguishFire(ServerLevel level, Player player, double range) {
        if (level.dimension() == Level.NETHER) {
            return;
        }
        int[] remaining = {MAX_FIRE_CHANGES};
        BreathCone.forEachJetBlock(player, range, CONE_COS, pos -> {
            if (remaining[0] <= 0) {
                return;
            }
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) {
                level.removeBlock(pos, false);
                extinguishEffects(level, pos);
                remaining[0]--;
                return;
            }
            if (state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) {
                level.setBlockAndUpdate(pos, state.setValue(CampfireBlock.LIT, false));
                extinguishEffects(level, pos);
                remaining[0]--;
                return;
            }
            if (state.getBlock() instanceof AbstractCandleBlock && AbstractCandleBlock.isLit(state)) {
                level.setBlockAndUpdate(pos, state.setValue(AbstractCandleBlock.LIT, false));
                extinguishEffects(level, pos);
                remaining[0]--;
            }
        });
    }

    @Override
    protected void affectBlocks(ServerLevel level, Player player, float mastery) {
        double range = range(player, mastery);
        // Water cannot reach the ground in the Nether: it boils away in the air before it lands, so
        // the breath still puts out burning creatures but changes no blocks there.
        boolean nether = level.dimension() == Level.NETHER;
        // Fire first and on its own budget: the conversion pass below can spend every change on
        // dirt and farmland, which is exactly how a burning field survived a jet aimed at it. The
        // fire pass keeps the full visible reach: it used to stop at eight blocks while the stream
        // was drawn out to twelve, so a fire the water visibly reached was left burning.
        this.extinguishFire(level, player, range);
        // The material work stays on the shorter reach: walking the whole cube at the jet's far end
        // for a shovelful of dirt is not worth the server time.
        double effectRange = Math.min(range, 8.0d);
        int[] remaining = {MAX_BLOCK_CHANGES};
        // Only the block under the crosshair is panned. A jet that removes a random shovelful from
        // the whole cone is not something the caster can aim, and it makes a beach disappear without
        // ever touching the block being looked at.
        BlockHitResult lookedAt = Targeting.lookedAtBlock(player, effectRange);
        BlockPos target = lookedAt == null ? null : lookedAt.getBlockPos();
        boolean[] washed = {false};
        forEachConeBlock(player, effectRange, pos -> {
            if (nether || remaining[0] <= 0) {
                return;
            }
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.SPONGE)) {
                level.setBlockAndUpdate(pos, Blocks.WET_SPONGE.defaultBlockState());
                extinguishEffects(level, pos);
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) {
                level.removeBlock(pos, false);
                extinguishEffects(level, pos);
                remaining[0]--;
                return;
            }
            if (state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) {
                level.setBlockAndUpdate(pos, state.setValue(CampfireBlock.LIT, false));
                extinguishEffects(level, pos);
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.CAULDRON)) {
                level.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState()
                        .setValue(LayeredCauldronBlock.LEVEL, LayeredCauldronBlock.MAX_FILL_LEVEL));
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.WATER_CAULDRON)
                    && state.getValue(LayeredCauldronBlock.LEVEL) < LayeredCauldronBlock.MAX_FILL_LEVEL) {
                level.setBlockAndUpdate(pos, state.setValue(LayeredCauldronBlock.LEVEL,
                        LayeredCauldronBlock.MAX_FILL_LEVEL));
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.FARMLAND) && state.getValue(FarmBlock.MOISTURE) < FarmBlock.MAX_MOISTURE) {
                level.setBlockAndUpdate(pos, state.setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE));
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.DIRT)) {
                level.setBlockAndUpdate(pos, Blocks.MUD.defaultBlockState());
                remaining[0]--;
                return;
            }
            Optional<Block> concrete = concreteFor(state);
            if (concrete.isPresent()) {
                level.setBlockAndUpdate(pos, concrete.get().defaultBlockState());
                remaining[0]--;
                return;
            }
            if (state.getBlock() instanceof WeatheringCopper copper
                    && level.random.nextFloat() < COPPER_WEATHER_CHANCE) {
                Optional<BlockState> next = copper.getNext(state);
                if (next.isPresent()) {
                    level.setBlockAndUpdate(pos, next.get());
                    remaining[0]--;
                    return;
                }
            }
            // The jet pans the ground it falls on: sand and gravel under the crosshair give up a
            // nugget now and then, one shovelful per pulse, and that block is washed away with it.
            if (!washed[0] && target != null && pos.equals(target)
                    && (state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL))) {
                washed[0] = true;
                level.removeBlock(pos, false);
                Block.popResource(level, pos, new ItemStack(this.washFind(level), 1));
                washEffects(level, pos);
                remaining[0]--;
            }
        });
        // Items are washed only up to the first block in the way, so a jet cannot enrich a pile
        // through a wall it is pointed at, and never in the Nether where the water boils away.
        if (nether) {
            return;
        }
        double reach = effectRange;
        if (lookedAt != null) {
            reach = Math.min(effectRange, player.getEyePosition().distanceTo(lookedAt.getLocation()));
        }
        this.enrichDroppedOre(level, player, mastery, reach);
    }

    /** Rolls what a washed block of sand or gravel gives up, by weight. */
    private Item washFind(ServerLevel level) {
        int total = 0;
        for (int weight : WASH_WEIGHTS) {
            total += weight;
        }
        int roll = level.random.nextInt(total);
        for (int i = 0; i < WASH_FINDS.length; i++) {
            roll -= WASH_WEIGHTS[i];
            if (roll < 0) {
                return WASH_FINDS[i];
            }
        }
        return WASH_FINDS[0];
    }

    /**
     * Rich ore on the ground is washed richer: a jet that plays over a dropped pile of raw ore breaks
     * it down and leaves more of it behind than it found, the way silting a pan brings up the heavy
     * grains. One wash per pile, so a single heap cannot be inflated over and over.
     */
    private void enrichDroppedOre(ServerLevel level, Player player, float mastery, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 centre = eye.add(look.scale(range * 0.5d));
        AABB area = new AABB(centre, centre).inflate(range);
        int richer = Math.round(Mth.lerp(mastery, ORE_ENRICH_MIN, ORE_ENRICH_MAX));
        for (net.minecraft.world.entity.item.ItemEntity drop
                : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area)) {
            ItemStack stack = drop.getItem();
            if (stack.isEmpty() || drop.getPersistentData().getBoolean(WASHED_TAG)
                    || !isOreItem(stack)) {
                continue;
            }
            // A jet is a corridor, not a narrow cone: a pile on the ground at the caster's feet is
            // still in the water, and the old angle test rejected anything steeply below the eye.
            // The same rule the fire pass uses lives in BreathCone.inCorridor.
            if (!BreathCone.inCorridor(eye, look, drop.position(), range)) {
                continue;
            }
            if (isNuggetOre(stack)) {
                // Iron and gold do not just become a bigger pile: one ore breaks down into nuggets.
                // A stack is worked one piece per pulse, so nothing is lost when it is larger than
                // the nugget stack can hold.
                Item nugget = isIronNuggetOre(stack) ? Items.IRON_NUGGET : Items.GOLD_NUGGET;
                int perOre = NUGGETS_PER_ORE + Math.round(mastery * NUGGET_BONUS_MAX);
                if (stack.getCount() > 1) {
                    stack.shrink(1);
                    drop.setItem(stack);
                    Block.popResource(level, drop.blockPosition(), new ItemStack(nugget, perOre));
                } else {
                    drop.setItem(new ItemStack(nugget, perOre));
                    drop.getPersistentData().putBoolean(WASHED_TAG, true);
                }
            } else {
                if (stack.getCount() >= richer) {
                    // Already a richer pile than this jet can make: leave it, but do not keep
                    // counting it.
                    continue;
                }
                ItemStack washed = stack.copy();
                washed.setCount(Math.min(64, richer));
                drop.setItem(washed);
                drop.getPersistentData().putBoolean(WASHED_TAG, true);
            }
            level.sendParticles(ParticleTypes.SPLASH,
                    drop.getX(), drop.getY() + 0.15d, drop.getZ(), 8, 0.25d, 0.1d, 0.25d, 0.02d);
            level.playSound(null, drop.getX(), drop.getY(), drop.getZ(),
                    SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 0.35f, 1.2f);
        }
    }

    private static boolean isNuggetOre(ItemStack stack) {
        return isIronNuggetOre(stack) || isGoldNuggetOre(stack);
    }

    private static boolean isIronNuggetOre(ItemStack stack) {
        return stack.is(Items.RAW_IRON) || stack.is(Items.IRON_ORE)
                || stack.is(Items.DEEPSLATE_IRON_ORE);
    }

    private static boolean isGoldNuggetOre(ItemStack stack) {
        return stack.is(Items.RAW_GOLD) || stack.is(Items.GOLD_ORE)
                || stack.is(Items.DEEPSLATE_GOLD_ORE) || stack.is(Items.NETHER_GOLD_ORE);
    }

    /**
     * @return whether the pile is raw metal or a gem a wash would enrich. Ore <b>blocks</b> are
     * deliberately not included: turning one diamond ore item into eighteen was a duplication
     * exploit, and a block is not a pan of heavy grains.
     */
    private static boolean isOreItem(ItemStack stack) {
        return stack.is(net.minecraftforge.common.Tags.Items.RAW_MATERIALS)
                || stack.is(Items.COAL) || stack.is(Items.REDSTONE)
                || stack.is(Items.LAPIS_LAZULI) || stack.is(Items.QUARTZ)
                || stack.is(Items.DIAMOND) || stack.is(Items.EMERALD);
    }

    /** The splash of a shovelful being panned out of the ground. */
    private static void washEffects(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, 0.5f, 1.25f);
        level.sendParticles(ParticleTypes.SPLASH,
                pos.getX() + 0.5d, pos.getY() + 0.4d, pos.getZ() + 0.5d,
                10, 0.3d, 0.2d, 0.3d, 0.02d);
        level.sendParticles(ParticleTypes.BUBBLE,
                pos.getX() + 0.5d, pos.getY() + 0.3d, pos.getZ() + 0.5d,
                4, 0.2d, 0.1d, 0.2d, 0.01d);
    }

    private static void extinguishEffects(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 1.0f);
        level.sendParticles(ParticleTypes.CLOUD,
                pos.getX() + 0.5d, pos.getY() + 0.5d, pos.getZ() + 0.5d,
                6, 0.3d, 0.3d, 0.3d, 0.02d);
    }

    /**
     * The concrete a block of powder would set into, or empty for anything else. Vanilla turns powder
     * into concrete on contact with water; the name is the only link between the two blocks, which
     * keeps every colour working without a table.
     */
    private static Optional<Block> concreteFor(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = id.getPath();
        if (!path.endsWith("_concrete_powder")) {
            return Optional.empty();
        }
        ResourceLocation concreteId = new ResourceLocation(id.getNamespace(),
                path.substring(0, path.length() - "_powder".length()));
        return BuiltInRegistries.BLOCK.getOptional(concreteId);
    }

    /** The element this technique belongs to, for the caster's innate affinity. */
    @Override
    public com.sekwah.narutoaddon.abilities.Nature nature() {
        return com.sekwah.narutoaddon.abilities.Nature.WATER;
    }
}
