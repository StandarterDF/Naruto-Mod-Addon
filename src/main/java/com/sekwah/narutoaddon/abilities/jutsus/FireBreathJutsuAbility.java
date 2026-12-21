package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.ElementalStates;
import com.sekwah.narutoaddon.util.FireIgnition;
import com.sekwah.narutoaddon.util.FireLight;
import com.sekwah.narutoaddon.util.FurnaceHeat;
import com.sekwah.narutoaddon.util.GroundCooking;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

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
 * sponge dries, candles, campfires and soul variants catch, TNT, paper bombs and seal traps go
 * off, an obsidian portal frame lights at mid mastery, snow, powder snow and ice melt, mud dries
 * to clay, cobwebs, vines and hives burn away, blocks smelt at high mastery, a cauldron boils dry,
 * food on the ground browns a piece at a time, and a furnace or a campfire is driven along without
 * fuel - is described in {@link #applyBlockHeat(ServerLevel, Player, float)}.</p>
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

    /**
     * Block smelting comes online at mid mastery and stays slow and bounded: every pulse earns a
     * fraction of a conversion, never more than a few whole blocks, and the unfinished fraction
     * carries across the breath pulses.
     */
    private static final float SMELT_BLOCK_MASTERY_MIN = 0.75f;
    private static final float SMELT_BLOCK_RATE_MIN = 0.5f;
    private static final float SMELT_BLOCK_RATE_MAX = 2.0f;
    private static final int SMELT_BLOCK_MAX_PER_PULSE = 4;
    private static final Map<Player, Double> SMELT_BLOCK_BUDGET = new WeakHashMap<>();

    /** How long the temporary light of the breath lives after the flame moves on. */
    private static final int LIGHT_TICKS = 60;

    /**
     * How often food on the ground is considered, and how fast the breath roasts it, in items per
     * second: one item every five seconds at the lowest mastery, three a second at the highest.
     * The budget is fractional, so the slow end still lands one item after five seconds of flame.
     */
    private static final int SMELT_INTERVAL = 10;
    private static final float COOK_RATE_MIN = 0.2f;
    private static final float COOK_RATE_MAX = 3.0f;

    /** Each caster's fractional cooking budget, so a slow roast carries across the breath pulses. */
    private static final Map<Player, Double> COOK_BUDGET = new WeakHashMap<>();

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
            COOK_BUDGET.remove(player);
            SMELT_BLOCK_BUDGET.remove(player);
        }
        // The breath is a fire the caster holds close: it keeps the caster thawed as well.
        ElementalStates.warm(player);
        emitFlame(level, player, mastery);
        if (ticksChanneled % HEAT_INTERVAL == 0) {
            applyBlockHeat(level, player, mastery);
            igniteSensitiveEntities(level, player, mastery);
            warmAlliesAndAnimals(level, player, mastery);
        }
        if (ticksChanneled % DAMAGE_INTERVAL == 0) {
            scorch(level, player, mastery);
        }
        if (ticksChanneled % SMELT_INTERVAL == 0) {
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
            igniteSensitiveEntities(level, player, mastery);
            warmAlliesAndAnimals(level, player, mastery);
            scorch(level, player, mastery);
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
        // A short-lived glow along the jet so the flame lights the space it fills without leaving
        // real fire blocks behind. Refreshed while the breath is held, gone a few seconds after.
        if (player.tickCount % 10 == 0) {
            for (int step = 2; step <= 6; step += 2) {
                double dist = range * step / 6.0d;
                FireLight.place(level, BlockPos.containing(eye.add(look.scale(dist))), LIGHT_TICKS);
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
            // Fire thaws even a frozen target: the powder-snow slow is cleared before the blow.
            ElementalStates.warm(target);
            float dealt = baseDamage * ElementalPower.damageFactor(player, target, Nature.FIRE);
            // The flame clings before the blow lands, not after it: when the breath takes the last
            // of the health, the body still carries the vanilla fire flag while its loot table is
            // rolled, and the furnace_smelt function there turns meat into steaks. Setting it after
            // the hurt is too late - a corpse is no longer alive, so the guard skipped it and a
            // one-hit kill dropped raw meat. A soaked target is dried instead and never catches.
            if (!soaked) {
                target.setSecondsOnFire(burnSeconds);
            }
            target.hurt(NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.FIRE_BREATH, player),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(player, dealt));
            ElementalPower.applyStateEffects(target, Nature.FIRE);
        }
    }

    /**
     * Browns the food lying on the ground in the cone, one piece at a time. Ore and sand are left
     * alone - this is the breath of a fire, and a fire cooks a meal, while the black flame of
     * Amaterasu is the one that smelts anything a furnace would. The pace grows with mastery: one
     * item every five seconds at the lowest, three a second at the highest, and the unfinished
     * fraction is kept so a slow roast does not reset between pulses. Items under the crosshair are
     * caught too, through the same jet shape the water breath uses, because a pile at the caster's
     * feet sits below the angle of the cone.
     */
    private static void cookDroppedFood(ServerLevel level, Player player, float mastery) {
        float rate = Mth.lerp(mastery, COOK_RATE_MIN, COOK_RATE_MAX);
        double perPass = rate * SMELT_INTERVAL / 20.0d;
        double budget = GroundCooking.accrue(COOK_BUDGET.getOrDefault(player, 0.0d), perPass);
        int allowance = (int) Math.floor(budget);
        if (allowance <= 0) {
            COOK_BUDGET.put(player, budget);
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        double range = range(player, mastery);
        Vec3 centre = eye.add(look.scale(range * 0.5d));
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class,
                new AABB(centre, centre).inflate(range),
                entity -> entity.isAlive() && !entity.getItem().isEmpty()
                        && BreathCone.inJet(eye, look, entity.position(), range, CONE_COS));
        int cooked = GroundCooking.cook(level, items, allowance, true);
        COOK_BUDGET.put(player, budget - cooked);
        if (cooked > 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.35f, 1.4f);
        }
    }

    /**
     * What the breath does to the world in its cone: a wet sponge is dried back into a sponge,
     * candles and campfires (soul variants included) are lit, TNT, TNT minecarts, paper bombs and
     * seal traps are set off, an obsidian portal frame lights at mid mastery, snow layers are
     * melted one layer at a time, powder snow evaporates, mud dries into clay, ice melts into water
     * and a cauldron boils dry with steam, cobwebs and vines burn away without drops, beehives and
     * bee nests catch fire, sand/clay/cobblestone slowly smelt at high mastery, and a furnace or a
     * campfire is driven along as if the flame itself were stoking it - the cook is nudged forward
     * and a furnace is kept lit, so a furnace with no fuel can still be worked with nothing but the
     * breath. A furnace that does have fuel is bellows-driven instead: twice the cook and twice
     * the fuel burn.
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
        double smeltRate = smeltBlockRate(mastery);
        double perPass = smeltRate * HEAT_INTERVAL / 20.0d;
        double[] smeltBudget = {GroundCooking.accrue(SMELT_BLOCK_BUDGET.getOrDefault(player, 0.0d), perPass)};
        int[] smeltAllowance = {Math.min(SMELT_BLOCK_MAX_PER_PULSE, (int) Math.floor(smeltBudget[0]))};
        int smeltStart = smeltAllowance[0];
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
            if (fireAllowed && FireIgnition.isTnt(state)) {
                FireIgnition.igniteTnt(level, pos, player);
                remaining[0]--;
                return;
            }
            if (fireAllowed && FireIgnition.isPaperBombBlock(state)) {
                FireIgnition.ignitePaperBombBlock(level, pos, state, player);
                remaining[0]--;
                return;
            }
            if (fireAllowed && mastery >= FireIgnition.PORTAL_MASTERY_MIN && FireIgnition.ignitePortal(level, pos)) {
                remaining[0]--;
                return;
            }
            if (fireAllowed && FireIgnition.igniteCandleOrCampfire(level, pos, state)) {
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.SNOW)) {
                int layers = state.getValue(SnowLayerBlock.LAYERS);
                if (layers > 1) {
                    level.setBlockAndUpdate(pos, state.setValue(SnowLayerBlock.LAYERS, layers - 1));
                } else {
                    level.removeBlock(pos, false);
                }
                level.sendParticles(ParticleTypes.CLOUD,
                        pos.getX() + 0.5d, pos.getY() + 0.2d, pos.getZ() + 0.5d,
                        4, 0.3d, 0.1d, 0.3d, 0.01d);
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.POWDER_SNOW)) {
                level.removeBlock(pos, false);
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7f, 1.3f);
                level.sendParticles(ParticleTypes.CLOUD,
                        pos.getX() + 0.5d, pos.getY() + 0.3d, pos.getZ() + 0.5d,
                        8, 0.35d, 0.2d, 0.35d, 0.02d);
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.MUD)) {
                level.setBlockAndUpdate(pos, Blocks.CLAY.defaultBlockState());
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.2f);
                level.sendParticles(ParticleTypes.CLOUD,
                        pos.getX() + 0.5d, pos.getY() + 0.6d, pos.getZ() + 0.5d,
                        6, 0.3d, 0.2d, 0.3d, 0.02d);
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)) {
                level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.4f);
                level.sendParticles(ParticleTypes.CLOUD,
                        pos.getX() + 0.5d, pos.getY() + 0.6d, pos.getZ() + 0.5d,
                        6, 0.3d, 0.2d, 0.3d, 0.02d);
                level.sendParticles(ParticleTypes.SMOKE,
                        pos.getX() + 0.5d, pos.getY() + 0.7d, pos.getZ() + 0.5d,
                        3, 0.25d, 0.2d, 0.25d, 0.01d);
                remaining[0]--;
                return;
            }
            if (state.is(Blocks.WATER_CAULDRON) || state.is(Blocks.POWDER_SNOW_CAULDRON)) {
                level.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.2f);
                level.sendParticles(ParticleTypes.CLOUD,
                        pos.getX() + 0.5d, pos.getY() + 0.8d, pos.getZ() + 0.5d,
                        8, 0.3d, 0.2d, 0.3d, 0.02d);
                level.sendParticles(ParticleTypes.SMOKE,
                        pos.getX() + 0.5d, pos.getY() + 0.9d, pos.getZ() + 0.5d,
                        4, 0.25d, 0.2d, 0.25d, 0.01d);
                remaining[0]--;
                return;
            }
            if (fireAllowed && (state.is(Blocks.COBWEB) || isBurnableVine(state))) {
                // Burnt away, not harvested: no drops, just smoke and a low hiss.
                level.removeBlock(pos, false);
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.35f, 1.3f);
                level.sendParticles(ParticleTypes.SMOKE,
                        pos.getX() + 0.5d, pos.getY() + 0.5d, pos.getZ() + 0.5d,
                        6, 0.3d, 0.3d, 0.3d, 0.02d);
                level.sendParticles(ParticleTypes.FLAME,
                        pos.getX() + 0.5d, pos.getY() + 0.5d, pos.getZ() + 0.5d,
                        3, 0.25d, 0.25d, 0.25d, 0.01d);
                remaining[0]--;
                return;
            }
            if (fireAllowed && (state.is(Blocks.BEEHIVE) || state.is(Blocks.BEE_NEST))) {
                burnHive(level, pos, state, player);
                remaining[0]--;
                return;
            }
            if (smeltAllowance[0] > 0) {
                BlockState smelted = smeltedBlock(state);
                if (smelted != null) {
                    level.setBlockAndUpdate(pos, smelted);
                    level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.35f, 1.5f);
                    level.sendParticles(ParticleTypes.CLOUD,
                            pos.getX() + 0.5d, pos.getY() + 0.8d, pos.getZ() + 0.5d,
                            4, 0.25d, 0.2d, 0.25d, 0.01d);
                    smeltAllowance[0]--;
                    remaining[0]--;
                    return;
                }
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
        int used = smeltStart - smeltAllowance[0];
        if (smeltRate > 0.0d) {
            SMELT_BLOCK_BUDGET.put(player, Math.max(0.0d, smeltBudget[0] - used));
        } else {
            SMELT_BLOCK_BUDGET.remove(player);
        }
    }

    /** Blocks per second a breath can smelt; zero below the mastery gate, slow at first. */
    private static double smeltBlockRate(float mastery) {
        if (mastery < SMELT_BLOCK_MASTERY_MIN) {
            return 0.0d;
        }
        float stretch = Mth.clamp((mastery - SMELT_BLOCK_MASTERY_MIN)
                / (1.0f - SMELT_BLOCK_MASTERY_MIN), 0.0f, 1.0f);
        return Mth.lerp(stretch, SMELT_BLOCK_RATE_MIN, SMELT_BLOCK_RATE_MAX);
    }

    /** The smelted form of a block the fire breath can slowly heat through, or null. */
    private static BlockState smeltedBlock(BlockState state) {
        if (state.is(Blocks.SAND) || state.is(Blocks.RED_SAND)) {
            return Blocks.GLASS.defaultBlockState();
        }
        if (state.is(Blocks.CLAY)) {
            return Blocks.TERRACOTTA.defaultBlockState();
        }
        if (state.is(Blocks.COBBLESTONE)) {
            return Blocks.STONE.defaultBlockState();
        }
        return null;
    }

    /** Vines of every growth type that fire burns away without drops. */
    private static boolean isBurnableVine(BlockState state) {
        return state.is(Blocks.VINE)
                || state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT)
                || state.is(Blocks.TWISTING_VINES) || state.is(Blocks.TWISTING_VINES_PLANT)
                || state.is(Blocks.WEEPING_VINES) || state.is(Blocks.WEEPING_VINES_PLANT)
                || state.is(Blocks.GLOW_LICHEN);
    }

    /** Burns a hive or nest: releases and angers its bees, removes it without drops and leaves fire. */
    private static void burnHive(ServerLevel level, BlockPos pos, BlockState state, Player igniter) {
        if (level.getBlockEntity(pos) instanceof BeehiveBlockEntity hive) {
            hive.emptyAllLivingFromHive(igniter, state, BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY);
        }
        level.removeBlock(pos, false);
        BlockState fire = BaseFireBlock.getState(level, pos);
        if (fire.canSurvive(level, pos)) {
            level.setBlockAndUpdate(pos, fire);
        }
        level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0f, 1.0f);
        level.sendParticles(ParticleTypes.FLAME,
                pos.getX() + 0.5d, pos.getY() + 0.5d, pos.getZ() + 0.5d,
                10, 0.35d, 0.35d, 0.35d, 0.02d);
        level.sendParticles(ParticleTypes.SMOKE,
                pos.getX() + 0.5d, pos.getY() + 0.6d, pos.getZ() + 0.5d,
                6, 0.3d, 0.3d, 0.3d, 0.02d);
    }

    /** Sets off TNT minecarts, paper bombs and seal traps caught in the cone. */
    private static void igniteSensitiveEntities(ServerLevel level, Player player, float mastery) {
        double range = range(player, mastery);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 centre = eye.add(look.scale(range * 0.5d));
        AABB area = new AABB(centre, centre).inflate(range);
        FireIgnition.igniteFireSensitiveEntities(level, area, entity -> {
            Vec3 point = entity.position().add(0.0d, entity.getBbHeight() * 0.5d, 0.0d);
            return BreathCone.insideCone(eye, look, point, range, CONE_COS);
        });
    }

    /**
     * Warms everything friendly in the cone: the caster, allies and animals are thawed out of
     * powder-snow freezing and their chill is removed. Hostile targets are warmed by {@link #scorch}.
     */
    private static void warmAlliesAndAnimals(ServerLevel level, Player player, float mastery) {
        double range = range(player, mastery);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 centre = eye.add(look.scale(range * 0.5d));
        AABB area = new AABB(centre, centre).inflate(range);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity.isAlive() && !entity.isSpectator()
                        && (entity == player || Friends.isOwnSide(player, entity) || entity instanceof Animal)
                        && BreathCone.insideCone(eye, look, entity.getEyePosition(), range, CONE_COS))) {
            ElementalStates.warm(target);
            if (ElementalStates.isWet(target)) {
                ElementalStates.dry(target);
            }
        }
    }

    /** The element this technique belongs to, for the caster's innate affinity. */
    @Override
    public com.sekwah.narutoaddon.abilities.Nature nature() {
        return com.sekwah.narutoaddon.abilities.Nature.FIRE;
    }
}
