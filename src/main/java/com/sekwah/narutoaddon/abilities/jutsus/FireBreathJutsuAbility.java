package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.util.ElementalStates;
import com.sekwah.narutoaddon.util.FurnaceHeat;
import com.sekwah.narutoaddon.mixin.common.CampfireAccessor;
import com.sekwah.narutoaddon.world.WorldEnvironment;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * A jet of burning chakra breathed out in front of the caster: a cone of flame held open for as long
 * as the keys stay down.
 *
 * <p>It is a channelled technique, and the whole thing is the channel: every tick it costs chakra,
 * sprays flame and scorches whatever is caught in the cone. Holding it longer reaches further and
 * burns hotter, up to a point, and it pays for its mastery by the time it is actually lit rather than
 * by the act of starting it.</p>
 *
 * <p>It is a breath of hot chakra, and it lights what it touches: anything caught in the cone that
 * is not naturally fire-proof is set alight for a few seconds and takes the burn. It never spreads
 * through the world by itself, and a soaked creature is dried by it rather than ignited - see
 * {@link #scorch(ServerLevel, Player, float)}. What it does to the world in front of it - a wet
 * sponge dries, candles and campfires catch, snow and ice melt, a cauldron dries out, food on the
 * ground cooks, and a furnace or a campfire is driven along without fuel - is described in
 * {@link #applyBlockHeat(ServerLevel, Player, float)}.</p>
 */
public class FireBreathJutsuAbility extends Ability implements Ability.Channeled {


    /** A breath is paid by the second; a tick is a twentieth of that share. */
    private static final int COST_SHARE_TICKS = 20;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** How far the breath reaches, and the cosine of half the cone it fills; both grow with mastery. */
    private static final double RANGE_MIN = 4.0d;
    private static final double RANGE_MAX = 7.0d;
    private static final double CONE_COS = 0.55d;

    /**
     * Damage every {@link #DAMAGE_INTERVAL} ticks to anything caught in the cone, by mastery. The
     * floor is deliberately high: at 0% the breath already hits for 8, so a fresh technique does not
     * read as a tickle, while the ceiling still rewards practice.
     */
    private static final float DAMAGE_MIN = 8.0f;
    private static final float DAMAGE_MAX = 22.5f;
    private static final int DAMAGE_INTERVAL = 20;

    /** How long a struck, not-soaked creature keeps burning. */
    private static final int BURN_SECONDS = 4;

    /**
     * How hard one breath pulse drives a furnace along, and how long it keeps it lit when the furnace
     * has no fuel of its own. Both grow with mastery: a ninja who has lived in the technique can run
     * a furnace at more than twice vanilla speed, which is the reason the breath is worth practising
     * even without a fight.
     *
     * <p>{@link #FURNACE_COOK_BOOST_MIN}/{@link #FURNACE_COOK_BOOST_MAX} are the no-fuel amounts.
     * A furnace with real fuel waiting is bellows-driven instead: the cook gets twice this much and
     * the fuel is spent twice as fast, so the coal buys speed rather than being saved.</p>
     */
    private static final int FURNACE_COOK_BOOST_MIN = 2;
    private static final int FURNACE_COOK_BOOST_MAX = 6;
    private static final int FURNACE_LIT_BOOST_MIN = 40;
    private static final int FURNACE_LIT_BOOST_MAX = 100;

    /** How often the world in the cone is touched, and how many blocks one touch may change. */
    private static final int HEAT_INTERVAL = 5;
    private static final int MAX_BLOCK_CHANGES = 24;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float perSecond = ElementalPower.chakraCost(ninjaData, this);
        float cost = chargeAmount < 0 ? perSecond : perSecond / COST_SHARE_TICKS;
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        float mastery = this.masteryLevel(ninjaData);
        if (ticksChanneled == 0) {
            level.playSound(null, player, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.7f, 1.0f);
        }
        emitFlame(level, player, mastery);
        if (ticksChanneled % HEAT_INTERVAL == 0) {
            applyBlockHeat(level, player, mastery);
        }
        if (ticksChanneled % DAMAGE_INTERVAL == 0) {
            scorch(level, player, mastery);
            cookDroppedFood(level, player, mastery);
        }
        // Fire breath is lived in, not cast: its mastery comes from the time the flame is actually on.
        // The breath rate is faster than the general channel credit because the caster has to hold
        // and aim it, see Ability#BREATH_MASTERY_CREDIT_PER_TICK.
        this.recordMasteryCredit(player, ninjaData, BREATH_MASTERY_CREDIT_PER_TICK);
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // On release there is nothing left to do; the flame has already done its work tick by tick.
        // A tap that never held the keys is a short puff instead, enough to dry or fan a block.
        if (ticksActive < 0 && player.level() instanceof ServerLevel level) {
            float mastery = this.masteryLevel(ninjaData);
            emitFlame(level, player, mastery);
            applyBlockHeat(level, player, mastery);
            scorch(level, player, mastery);
            cookDroppedFood(level, player, mastery);
        }
    }

    /**
     * How far the flame reaches, after the weather and the biome have had their say: further in the
     * Nether and in hot places, shorter in rain and cold.
     */
    private static double range(Player player, float mastery) {
        return Mth.lerp(mastery, RANGE_MIN, RANGE_MAX)
                * WorldEnvironment.rangeMultiplier(player, WorldEnvironment.Element.FIRE);
    }

    /** The cone of flame itself, purely for looks - it lights nothing. */
    private static void emitFlame(ServerLevel level, Player player, float mastery) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        double range = range(player, mastery);
        for (int step = 1; step <= 6; step++) {
            double dist = range * step / 6.0d;
            double spread = 0.08d * step;
            Vec3 point = eye.add(look.scale(dist));
            level.sendParticles(ParticleTypes.FLAME, point.x, point.y, point.z,
                    3, spread, spread, spread, 0.01d);
            if (step % 2 == 0) {
                level.sendParticles(ParticleTypes.SMOKE, point.x, point.y, point.z,
                        1, spread, spread, spread, 0.0d);
            }
        }
    }

    /**
     * Burns everything alive caught in the cone, except creatures that are naturally immune to fire
     * (blazes, magma cubes, striders, zoglins...), and sets the rest of them alight for a few
     * seconds. A soaked target is dried by the flame instead of catching: water and fire cancel out,
     * which is the same trade the water breath works the other way round.
     */
    private static void scorch(ServerLevel level, Player player, float mastery) {
        double range = range(player, mastery);
        float baseDamage = Mth.lerp(mastery, DAMAGE_MIN, DAMAGE_MAX);
        int burnSeconds = Math.round(Mth.lerp(mastery, BURN_SECONDS, BURN_SECONDS * 2.0f));
        for (LivingEntity target : BreathCone.entities(level, player, range, CONE_COS)) {
            if (target.fireImmune()) {
                continue;
            }
            // Fire and water are rock-paper-scissors: a soaked target takes less of the burn and is
            // dried by it, while a chilled one is warmed through and takes extra. The shared helper
            // also folds in the caster's leaning, an open Sharingan, the weather and the burning
            // target bonus, so every fire technique reads the same numbers.
            boolean soaked = ElementalStates.isWet(target);
            float dealt = baseDamage * ElementalPower.damageFactor(player, target, Nature.FIRE);
            target.hurt(NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.FIRE_BREATH, player),
                    dealt);
            ElementalPower.applyStateEffects(target, Nature.FIRE);
            if (target.isAlive() && !soaked) {
                // The breath is flame, so it clings: longer as the technique is mastered.
                target.setSecondsOnFire(burnSeconds);
            }
        }
    }

    /**
     * Cooks food that is lying on the ground in the cone, using the vanilla smelting recipes rather
     * than a hardcoded list: anything that a furnace would turn into something else and that is
     * edible to begin with gets roasted, with the stack size preserved.
     */
    private static void cookDroppedFood(ServerLevel level, Player player, float mastery) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        double range = range(player, mastery);
        Vec3 centre = eye.add(look.scale(range * 0.5d));
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class,
                new net.minecraft.world.phys.AABB(centre, centre).inflate(range),
                entity -> entity.isAlive() && !entity.getItem().isEmpty()
                        && entity.getItem().isEdible()
                        && BreathCone.insideCone(eye, look, entity.position(), range, CONE_COS))) {
            ItemStack stack = item.getItem();
            Optional<SmeltingRecipe> recipe = level.getRecipeManager()
                    .getRecipeFor(RecipeType.SMELTING, new SimpleContainer(stack), level);
            if (recipe.isEmpty()) {
                continue;
            }
            ItemStack cooked = recipe.get().getResultItem(level.registryAccess()).copy();
            if (cooked.isEmpty()) {
                continue;
            }
            cooked.setCount(stack.getCount());
            item.setItem(cooked);
            level.playSound(null, item.getX(), item.getY(), item.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.4f, 1.4f);
            level.sendParticles(ParticleTypes.SMOKE, item.getX(), item.getY() + 0.2d, item.getZ(),
                    4, 0.15d, 0.15d, 0.15d, 0.01d);
        }
    }

    /**
     * What the breath does to the world in its cone: a wet sponge is dried back into a sponge, candles
     * and campfires are lit, snow and ice are melted, a cauldron is dried out, and a furnace or a
     * campfire is driven along as if the flame itself were stoking it - the cook is nudged forward and
     * a furnace is kept lit, so a furnace with no fuel can still be worked with nothing but the breath.
     * A furnace that does have fuel is bellows-driven instead: twice the cook and twice the fuel burn.
     *
     * <p>Blocks are touched in small batches ({@link #MAX_BLOCK_CHANGES} per pulse) so a single breath
     * warms the things in front of the caster instead of rewriting the whole hillside at once.</p>
     */
    private static void applyBlockHeat(ServerLevel level, Player player, float mastery) {
        double range = range(player, mastery);
        int cookBoost = Math.round(Mth.lerp(mastery, FURNACE_COOK_BOOST_MIN, FURNACE_COOK_BOOST_MAX));
        int litBoost = Math.round(Mth.lerp(mastery, FURNACE_LIT_BOOST_MIN, FURNACE_LIT_BOOST_MAX));
        int[] remaining = {MAX_BLOCK_CHANGES};
        // A world with fire spread turned off does not want its candles and campfires lit either;
        // melting snow and driving furnaces is still allowed, those are not fire spread.
        boolean fireAllowed = level.getGameRules()
                .getBoolean(net.minecraft.world.level.GameRules.RULE_DOFIRETICK);
        BreathCone.forEachBlock(player, range, CONE_COS, pos -> {
            if (remaining[0] <= 0) {
                return;
            }
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.WET_SPONGE)) {
                level.setBlockAndUpdate(pos, Blocks.SPONGE.defaultBlockState());
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 1.0f);
                level.sendParticles(ParticleTypes.CLOUD,
                        pos.getX() + 0.5d, pos.getY() + 1.0d, pos.getZ() + 0.5d,
                        8, 0.4d, 0.2d, 0.4d, 0.02d);
                remaining[0]--;
                return;
            }
            if (fireAllowed && state.getBlock() instanceof AbstractCandleBlock && !AbstractCandleBlock.isLit(state)) {
                level.setBlockAndUpdate(pos, state.setValue(AbstractCandleBlock.LIT, true));
                level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.6f, 1.0f);
                remaining[0]--;
                return;
            }
            if (fireAllowed && state.getBlock() instanceof CampfireBlock && !state.getValue(CampfireBlock.LIT)) {
                level.setBlockAndUpdate(pos, state.setValue(CampfireBlock.LIT, true));
                level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.8f, 1.0f);
                remaining[0]--;
            }
            if (state.is(Blocks.SNOW)) {
                level.removeBlock(pos, false);
                level.sendParticles(ParticleTypes.CLOUD,
                        pos.getX() + 0.5d, pos.getY() + 0.2d, pos.getZ() + 0.5d,
                        4, 0.3d, 0.1d, 0.3d, 0.01d);
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)) {
                level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.4f);
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.WATER_CAULDRON) || state.is(Blocks.POWDER_SNOW_CAULDRON)) {
                level.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.2f);
                level.sendParticles(ParticleTypes.CLOUD,
                        pos.getX() + 0.5d, pos.getY() + 0.8d, pos.getZ() + 0.5d,
                        6, 0.3d, 0.2d, 0.3d, 0.02d);
                remaining[0]--;
                return;
            }
            if (level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity furnace) {
                // HEAT_INTERVAL is the span the breath was applied over, so the bellows know how many
                // burn ticks vanilla has already taken from real fuel since the previous pulse.
                FurnaceHeat.stoke(furnace, cookBoost, litBoost, HEAT_INTERVAL);
                remaining[0]--;
            }
            if (level.getBlockEntity(pos) instanceof CampfireBlockEntity campfire) {
                CampfireAccessor accessor = (CampfireAccessor) campfire;
                int[] progress = accessor.naruto$cookingProgress();
                int[] time = accessor.naruto$cookingTime();
                boolean changed = false;
                for (int slot = 0; slot < progress.length && slot < time.length; slot++) {
                    // A slot with nothing cooking has a total of zero, and the campfire only
                    // completes when its own tick reaches the total, so we stop one short of it.
                    if (time[slot] > 1 && progress[slot] < time[slot]) {
                        progress[slot] = Math.min(time[slot] - 1, progress[slot] + cookBoost);
                        changed = true;
                    }
                }
                if (changed) {
                    campfire.setChanged();
                }
            }
        });
    }

    /** The element this technique belongs to, for the caster's innate affinity. */
    @Override
    public com.sekwah.narutoaddon.abilities.Nature nature() {
        return com.sekwah.narutoaddon.abilities.Nature.FIRE;
    }
}
