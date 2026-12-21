package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import com.sekwah.narutoaddon.util.ToolKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The fishing shift of a worker clone: it finds open water near its post, picks a comfortable
 * shoreline spot, casts the rod it was handed and pulls in what the water gives.
 *
 * <p>It does not imitate the minigame - a copy has no player to watch a bobber - it simply fishes the
 * way the game resolves a catch: after a cast of a few seconds the ordinary fishing loot table is
 * rolled at the water block, with the rod as the tool, and the catch goes wherever a worker's take
 * goes (the caster's supply chest once it is learned, the ground where it fell until then). That
 * keeps every fishing change - the vanilla fish, the pack's fish, the scrolls and gear added to the
 * table - in front of one shared roll instead of a second, private list.</p>
 *
 * <p>A worker picks one shoreline stand and keeps fishing there: the stand is claimed for that
 * fisher, so two workers do not pile onto the same block and a newcomer looks for a free one
 * instead. The worker only leaves its spot when the spot itself stops being usable (the water is
 * gone, the bank is blocked, or it cannot reach it); it does not wander along the bank on a timer.
 * When it finds no water at all it walks around looking for some instead of standing still. Only
 * water with a solid safe bank and a clear line of sight from the worker's eyes to the bobber
 * counts as a fishing spot, and a spot the worker cannot reach is blacklisted for a while so it
 * can try another one.</p>
 *
 * <p>Only a worker summoned with a fishing rod in hand takes this shift, and only while that rod is
 * still in its hand: a broken rod ends the shift, exactly as a broken axe ends the woodcutting one.
 * The rod's Lure reduces the cast wait and its Luck is passed to the fishing loot roll.</p>
 */
public class WorkerFishGoal extends Goal {

    /** How far from itself a worker looks for open water. */
    private static final int SEARCH_RADIUS = 16;

    /** Expanded search around the summoning post when there is no water right around the worker. */
    private static final int HOME_SEARCH_RADIUS = 24;

    private static final int VERTICAL_BELOW = 4;
    private static final int VERTICAL_ABOVE = 2;

    /** How far from the water block the worker may be while a cast still makes sense, squared. */
    private static final double CAST_RANGE_SQR = 20.25d;

    /** How close to the chosen stand the worker has to be to start fishing from it. */
    private static final double STAND_ARRIVE_SQR = 3.0d;

    /** Shortest and longest cast, in ticks: a real fishing rod takes a few seconds too. */
    private static final int CAST_MIN_TICKS = 100;
    private static final int CAST_MAX_TICKS = 240;
    private static final int MIN_CAST_TICKS = 40;

    /** How often a worker with no water in sight retries the search. */
    private static final int SEARCH_COOLDOWN = 40;

    /** How long a worker may try to reach a stand before giving up on it. */
    private static final int WALK_STUCK_TICKS = 40;
    private static final int WALK_MAX_TICKS = 300;

    /** How long a stand that failed is skipped. */
    private static final int BLACKLIST_TICKS = 200;

    /** Exploring for water when none is in range. */
    private static final int ROAM_RANGE = 8;
    private static final double HOME_RETURN_SQR = 24.0d * 24.0d;

    /** A usable shoreline pair: where the worker stands and which water block it fishes. */
    private record FishingSpot(BlockPos stand, BlockPos water, double quality) {
    }

    /** A fishing stand spoken for by one fisher, so two do not fish from the same block. */
    private record SpotClaim(int holder, long expiry) {
    }

    private static final long SPOT_CLAIM_TICKS = 600L;
    private static final Map<GlobalPos, SpotClaim> SPOT_CLAIMS = new HashMap<>();

    private final ShadowCloneEntity worker;
    private final List<GlobalPos> claimedSpots = new ArrayList<>();

    /** Current spot; null while searching for water. */
    private FishingSpot spot;

    private int castTicks;
    private int searchCooldown;
    private int castsAtSpot;
    private int walkTicks;
    private int stuckTicks;
    private int repathTicks;
    private int roamTicks;
    private BlockPos roamTarget;
    private boolean noRodReported;

    /** Stands that could not be reached or lost their water, with the tick they become usable again. */
    private final Map<BlockPos, Integer> blacklist = new HashMap<>();

    public WorkerFishGoal(ShadowCloneEntity worker) {
        this.worker = worker;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (this.worker.level().isClientSide || !this.worker.isWorker()
                || this.worker.getWorkerJob() != WorkerJob.FISH) {
            return false;
        }
        if (!this.hasRod()) {
            this.reportNoRod();
            return false;
        }
        this.noRodReported = false;
        if (this.worker.getTarget() != null) {
            // Something is on top of the worker: the shift waits for the fight, like every other job.
            WorkerTrace.state(this.worker, "DEFENDING",
                    "attacker=" + this.worker.getTarget().getName().getString());
            return false;
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (this.worker.level().isClientSide || !this.worker.isWorker()
                || this.worker.getWorkerJob() != WorkerJob.FISH) {
            return false;
        }
        if (!this.hasRod()) {
            this.reportNoRod();
            return false;
        }
        this.noRodReported = false;
        if (this.worker.getTarget() != null) {
            WorkerTrace.state(this.worker, "DEFENDING",
                    "attacker=" + this.worker.getTarget().getName().getString());
            return false;
        }
        return true;
    }

    @Override
    public void start() {
        this.castTicks = 0;
        this.walkTicks = 0;
        this.stuckTicks = 0;
        this.repathTicks = 0;
        this.roamTicks = 0;
        this.roamTarget = null;
        if (this.spot != null && !this.isSpotUsable(this.spot)) {
            this.spot = null;
            this.releaseClaims();
        }
        if (this.spot != null) {
            this.beginWalkToSpot(this.spot, false);
        } else {
            WorkerTrace.state(this.worker, "LOOKING_FOR_WATER",
                    "radius=" + SEARCH_RADIUS + " home=" + homeText());
        }
    }

    @Override
    public void stop() {
        this.worker.getNavigation().stop();
        this.worker.setFishingCast(false);
        this.releaseClaims();
        WorkerTrace.state(this.worker, "STOPPED",
                this.spot == null ? "" : "water=" + this.spot.water().toShortString());
    }

    @Override
    public void tick() {
        if (this.worker.getTarget() != null) {
            return;
        }
        this.pruneBlacklist();
        if (this.spot == null) {
            this.tickSearch();
            return;
        }
        if (!this.isSpotUsable(this.spot)) {
            WorkerTrace.fail(this.worker, "SPOT_LOST",
                    "stand=" + this.spot.stand().toShortString()
                            + " water=" + this.spot.water().toShortString());
            this.worker.setFishingCast(false);
            this.spot = null;
            this.releaseClaims();
            this.searchCooldown = SEARCH_COOLDOWN;
            return;
        }
        if (this.worker.tickCount % 20 == 0) {
            this.refreshClaims();
        }
        this.tickFishing();
    }

    /** No spot yet: scan for water on a timer and roam around in between so the worker finds a pond. */
    private void tickSearch() {
        if (this.searchCooldown > 0) {
            this.searchCooldown--;
        } else {
            FishingSpot found = this.findSpot();
            if (found != null) {
                this.beginWalkToSpot(found, true);
                return;
            }
            this.searchCooldown = SEARCH_COOLDOWN;
            WorkerTrace.state(this.worker, "NO_WATER",
                    "radius=" + SEARCH_RADIUS + " home=" + homeText());
        }
        // Walk somewhere new every few seconds while searching: a pond may lie just past a rise.
        if (this.roamTarget == null || this.worker.getNavigation().isDone() || --this.roamTicks <= 0) {
            BlockPos home = this.worker.getWorkerHome();
            BlockPos here = this.worker.blockPosition();
            BlockPos center = home != null && here.distSqr(home) > HOME_RETURN_SQR ? home : here;
            this.roamTarget = this.findRoamSpot(center, ROAM_RANGE);
            this.roamTicks = 100 + this.worker.getRandom().nextInt(60);
            if (this.roamTarget != null) {
                this.worker.getNavigation().moveTo(this.roamTarget.getX() + 0.5d,
                        this.roamTarget.getY(), this.roamTarget.getZ() + 0.5d, 1.0d);
            }
        }
    }

    private void tickFishing() {
        FishingSpot current = this.spot;
        BlockPos water = current.water();
        BlockPos stand = current.stand();
        Level level = this.worker.level();
        this.worker.getLookControl().setLookAt(Vec3.atCenterOf(water));

        double distToStand = this.worker.distanceToSqr(Vec3.atCenterOf(stand));
        boolean atStand = distToStand <= STAND_ARRIVE_SQR;
        boolean canCastFromHere = this.worker.distanceToSqr(Vec3.atCenterOf(water)) <= CAST_RANGE_SQR
                && this.hasClearCast(this.worker.getEyePosition(), water);

        if (!atStand || !canCastFromHere) {
            this.walkTicks++;
            boolean canFishFromHere = this.worker.getNavigation().isDone() && canCastFromHere;
            if (!canFishFromHere) {
                if (this.worker.isFishingCast()) {
                    this.worker.setFishingCast(false);
                }
                if (!this.worker.getNavigation().isDone()) {
                    this.stuckTicks = 0;
                    return;
                }
                this.stuckTicks++;
                if (this.stuckTicks >= WALK_STUCK_TICKS || this.walkTicks > WALK_MAX_TICKS) {
                    WorkerTrace.fail(this.worker, "SPOT_UNREACHABLE",
                            "stand=" + stand.toShortString() + " water=" + water.toShortString());
                    this.blacklistBody(stand);
                    this.spot = null;
                    this.releaseClaims();
                    this.searchCooldown = SEARCH_COOLDOWN;
                    return;
                }
                if (--this.repathTicks <= 0) {
                    this.repathTicks = 20;
                    this.worker.getNavigation().moveTo(stand.getX() + 0.5d, stand.getY(),
                            stand.getZ() + 0.5d, 1.0d);
                }
                return;
            }
        }

        if (!this.worker.isFishingCast()) {
            this.startCast(water);
        }
        if (this.worker.tickCount % 10 == 0 && level instanceof ServerLevel serverLevel) {
            Vec3 bobber = bobberOf(water);
            serverLevel.sendParticles(ParticleTypes.FISHING, bobber.x, bobber.y, bobber.z,
                    2, 0.08d, 0.02d, 0.08d, 0.005d);
        }
        if (--this.castTicks > 0) {
            return;
        }
        if (level instanceof ServerLevel serverLevel) {
            this.catchFish(serverLevel);
        }
        this.castsAtSpot++;
        this.castTicks = this.rollCast();
    }

    private void startCast(BlockPos water) {
        this.castTicks = this.rollCast();
        this.worker.setFishingCast(true);
        this.worker.setFishingPos(water);
        this.worker.getNavigation().stop();
        this.worker.level().playSound(null, this.worker.blockPosition(),
                SoundEvents.FISHING_BOBBER_THROW, SoundSource.NEUTRAL, 0.5f, 0.9f);
        WorkerTrace.state(this.worker, "CASTING", "water=" + water.toShortString());
    }

    private void beginWalkToSpot(FishingSpot next, boolean resetCounts) {
        this.claimSpot(next.stand());
        this.spot = next;
        if (resetCounts) {
            this.castsAtSpot = 0;
        }
        this.castTicks = 0;
        this.walkTicks = 0;
        this.stuckTicks = 0;
        this.repathTicks = 20;
        this.roamTarget = null;
        this.worker.setFishingCast(false);
        this.worker.getNavigation().stop();
        this.worker.getNavigation().moveTo(next.stand().getX() + 0.5d, next.stand().getY(),
                next.stand().getZ() + 0.5d, 1.0d);
        WorkerTrace.state(this.worker, "WALKING_TO_SPOT",
                "stand=" + next.stand().toShortString() + " water=" + next.water().toShortString());
    }

    /** Rolls the catch at the water block and hands it where a worker's take goes. */
    private void catchFish(ServerLevel level) {
        ItemStack rod = this.worker.getMainHandItem();
        Player owner = this.worker.getOwner();
        float luck = EnchantmentHelper.getFishingLuckBonus(rod) + (owner != null ? owner.getLuck() : 0.0f);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(this.spot.water()))
                .withParameter(LootContextParams.TOOL, rod)
                .withParameter(LootContextParams.THIS_ENTITY, this.worker)
                .withParameter(LootContextParams.KILLER_ENTITY, owner != null ? owner : this.worker)
                .withLuck(luck)
                .create(LootContextParamSets.FISHING);
        LootTable table = level.getServer().getLootData().getLootTable(BuiltInLootTables.FISHING);
        StringBuilder caught = new StringBuilder();
        for (ItemStack stack : table.getRandomItems(params)) {
            if (caught.length() > 0) {
                caught.append(", ");
            }
            caught.append(stack.getCount()).append('x')
                    .append(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
            this.worker.collect(stack, this.spot.water());
        }
        WorkerTrace.event(this.worker, "CATCH",
                "water=" + this.spot.water().toShortString()
                        + " cast=" + (this.castsAtSpot + 1)
                        + " items=" + (caught.length() == 0 ? "none" : caught));
        // A real retrieve hands the angler 1-6 experience on top of the catch. The clone rolls the
        // same amount here and pays it to the caster directly; left as orbs at the water it would
        // never be picked up while the worker fishes away from its owner.
        this.worker.giveOwnerExperience(1 + this.worker.getRandom().nextInt(6));

        // The splash a real rod makes, and the wear a real rod takes.
        Vec3 splash = bobberOf(this.spot.water());
        level.sendParticles(ParticleTypes.FISHING, splash.x, splash.y, splash.z,
                8, 0.25d, 0.1d, 0.25d, 0.01d);
        level.sendParticles(ParticleTypes.BUBBLE, splash.x, splash.y, splash.z,
                4, 0.2d, 0.05d, 0.2d, 0.01d);
        level.playSound(null, this.spot.water(), SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL,
                0.4f, 0.9f + this.worker.getRandom().nextFloat() * 0.3f);
        level.playSound(null, this.spot.water(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.NEUTRAL,
                0.35f, 0.9f + this.worker.getRandom().nextFloat() * 0.2f);
        rod.hurtAndBreak(1, this.worker, entity -> { });
    }

    private int rollCast() {
        int base = CAST_MIN_TICKS + this.worker.getRandom().nextInt(CAST_MAX_TICKS - CAST_MIN_TICKS + 1);
        // Lure shortens the wait just as it does for a player; the worker's stances shorten it too.
        int lure = EnchantmentHelper.getFishingSpeedBonus(this.worker.getMainHandItem());
        base = Math.max(MIN_CAST_TICKS, base - lure * 100);
        return this.worker.hasteTicks(base);
    }

    private boolean hasRod() {
        return !this.worker.getMainHandItem().isEmpty()
                && ToolKind.isFishingRod(this.worker.getMainHandItem());
    }

    private void reportNoRod() {
        if (!this.noRodReported) {
            this.noRodReported = true;
            WorkerTrace.fail(this.worker, "NO_TOOL", "fishing rod is missing or broken");
        }
    }

    private String homeText() {
        BlockPos home = this.worker.getWorkerHome();
        return home == null ? "?" : home.toShortString();
    }

    private void pruneBlacklist() {
        int now = this.worker.tickCount;
        this.blacklist.entrySet().removeIf(entry -> entry.getValue() <= now);
    }

    private void blacklistBody(BlockPos stand) {
        this.blacklist.put(stand.immutable(), this.worker.tickCount + BLACKLIST_TICKS);
    }

    private boolean isBlacklisted(BlockPos stand) {
        Integer until = this.blacklist.get(stand);
        return until != null && until > this.worker.tickCount;
    }

    private boolean isSpotUsable(FishingSpot spot) {
        return spot != null && !this.isBlacklisted(spot.stand())
                && !this.claimedByOther(spot.stand())
                && this.isFishable(spot.water())
                && this.isStandUsable(spot.stand())
                && this.hasClearCast(standEye(spot.stand()), spot.water());
    }

    /**
     * Scores every shoreline spot around the worker (and, failing that, around its post) and
     * returns the best one not blacklisted and not claimed by another fisher.
     */
    private FishingSpot findSpot() {
        List<FishingSpot> spots = new ArrayList<>();
        this.collectSpots(this.worker.blockPosition(), SEARCH_RADIUS, spots);
        if (spots.isEmpty()) {
            BlockPos home = this.worker.getWorkerHome();
            if (home != null && home.distSqr(this.worker.blockPosition()) > 4.0d) {
                this.collectSpots(home, HOME_SEARCH_RADIUS, spots);
            }
        }
        if (spots.isEmpty()) {
            return null;
        }
        FishingSpot best = null;
        double bestScore = -Double.MAX_VALUE;
        for (FishingSpot candidate : spots) {
            if (this.isBlacklisted(candidate.stand()) || this.claimedByOther(candidate.stand())) {
                continue;
            }
            double distance = Math.sqrt(this.worker.distanceToSqr(Vec3.atCenterOf(candidate.stand())));
            double score = candidate.quality() - distance * 0.45d
                    + this.worker.getRandom().nextDouble() * 0.15d;
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private void collectSpots(BlockPos center, int radius, List<FishingSpot> out) {
        Level level = this.worker.level();
        Map<BlockPos, Double> qualityCache = new HashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-radius, -VERTICAL_BELOW, -radius),
                center.offset(radius, VERTICAL_ABOVE, radius))) {
            BlockPos water = pos.immutable();
            if (!this.isFishable(water)) {
                continue;
            }
            double quality = qualityCache.computeIfAbsent(water, this::waterQuality);
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos edge = water.relative(dir);
                // Common shoreline: the bank block beside the water and the air block above it.
                BlockPos bank = edge.above();
                if (this.isStandUsable(bank) && this.hasClearCast(standEye(bank), water)) {
                    out.add(new FishingSpot(bank.immutable(), water, quality));
                }
                // Low shoreline where the worker stands level with the water surface.
                if (!edge.equals(water) && this.isStandUsable(edge)
                        && this.hasClearCast(standEye(edge), water)) {
                    out.add(new FishingSpot(edge.immutable(), water, quality));
                }
            }
        }
    }

    private double waterQuality(BlockPos water) {
        int open3 = 0;
        int open5 = 0;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos p = water.offset(dx, 0, dz);
                if (this.isFishable(p)) {
                    if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                        open3++;
                    }
                    open5++;
                }
            }
        }
        int headroom = 0;
        for (int dy = 1; dy <= 3; dy++) {
            BlockPos above = water.above(dy);
            if (this.worker.level().getBlockState(above).getCollisionShape(this.worker.level(), above).isEmpty()
                    && this.worker.level().getFluidState(above).isEmpty()) {
                headroom++;
            } else {
                break;
            }
        }
        boolean sky = this.worker.level().canSeeSky(water.above());
        return Math.min(9, open3) * 0.8d + Math.min(25, open5) * 0.18d
                + (headroom >= 2 ? 1.0d : 0.0d) + (sky ? 0.5d : 0.0d);
    }

    private Vec3 standEye(BlockPos stand) {
        return new Vec3(stand.getX() + 0.5d, stand.getY() + 1.62d, stand.getZ() + 0.5d);
    }

    private static Vec3 bobberOf(BlockPos water) {
        return new Vec3(water.getX() + 0.5d, water.getY() + 0.85d, water.getZ() + 0.5d);
    }

    private boolean hasClearCast(Vec3 eye, BlockPos water) {
        Vec3 target = bobberOf(water);
        BlockHitResult hit = this.worker.level().clip(new ClipContext(eye, target,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.worker));
        return hit.getType() == HitResult.Type.MISS;
    }

    /** @return whether the block is water a rod could be cast into. */
    private boolean isFishable(BlockPos pos) {
        Level level = this.worker.level();
        BlockState state = level.getBlockState(pos);
        FluidState fluid = state.getFluidState();
        if (!state.is(Blocks.WATER) || !fluid.isSource()
                || !state.getCollisionShape(level, pos).isEmpty()) {
            return false;
        }
        BlockPos above = pos.above();
        BlockState aboveState = level.getBlockState(above);
        return aboveState.getCollisionShape(level, above).isEmpty()
                && aboveState.getFluidState().isEmpty();
    }

    /** A safe, dry spot with two blocks of headroom and solid ground below. */
    private boolean isStandUsable(BlockPos stand) {
        Level level = this.worker.level();
        BlockPos head = stand.above();
        BlockPos ground = stand.below();
        if (!level.getBlockState(stand).getCollisionShape(level, stand).isEmpty()
                || !level.getBlockState(head).getCollisionShape(level, head).isEmpty()) {
            return false;
        }
        if (!level.getFluidState(stand).isEmpty() || !level.getFluidState(head).isEmpty()) {
            return false;
        }
        BlockState groundState = level.getBlockState(ground);
        if (!groundState.isFaceSturdy(level, ground, Direction.UP)
                || groundState.getFluidState().is(FluidTags.WATER)
                || groundState.getFluidState().is(FluidTags.LAVA)) {
            return false;
        }
        if (groundState.is(Blocks.MAGMA_BLOCK) || groundState.is(Blocks.CAMPFIRE)
                || groundState.is(Blocks.SOUL_CAMPFIRE)) {
            return false;
        }
        Block feet = level.getBlockState(stand).getBlock();
        return feet != Blocks.CACTUS && feet != Blocks.MAGMA_BLOCK && feet != Blocks.FIRE
                && feet != Blocks.SOUL_FIRE && feet != Blocks.SWEET_BERRY_BUSH
                && feet != Blocks.POWDER_SNOW && feet != Blocks.WITHER_ROSE;
    }

    private void claimSpot(BlockPos stand) {
        this.releaseClaims();
        long expiry = this.worker.level().getGameTime() + SPOT_CLAIM_TICKS;
        GlobalPos key = GlobalPos.of(this.worker.level().dimension(), stand.immutable());
        SPOT_CLAIMS.put(key, new SpotClaim(this.worker.getId(), expiry));
        this.claimedSpots.add(key);
    }

    private void refreshClaims() {
        if (this.claimedSpots.isEmpty()) {
            return;
        }
        long expiry = this.worker.level().getGameTime() + SPOT_CLAIM_TICKS;
        for (GlobalPos key : this.claimedSpots) {
            SPOT_CLAIMS.put(key, new SpotClaim(this.worker.getId(), expiry));
        }
    }

    private void releaseClaims() {
        for (GlobalPos key : this.claimedSpots) {
            SpotClaim claim = SPOT_CLAIMS.get(key);
            if (claim != null && claim.holder() == this.worker.getId()) {
                SPOT_CLAIMS.remove(key);
            }
        }
        this.claimedSpots.clear();
    }

    private boolean claimedByOther(BlockPos stand) {
        GlobalPos key = GlobalPos.of(this.worker.level().dimension(), stand);
        SpotClaim claim = SPOT_CLAIMS.get(key);
        if (claim == null) {
            return false;
        }
        long now = this.worker.level().getGameTime();
        if (claim.expiry() < now || claim.expiry() - now > SPOT_CLAIM_TICKS) {
            SPOT_CLAIMS.remove(key);
            return false;
        }
        return claim.holder() != this.worker.getId();
    }

    /** Random dry standable spot used when no water is in sight. */
    private BlockPos findRoamSpot(BlockPos center, int range) {
        for (int attempt = 0; attempt < 10; attempt++) {
            int dx = this.worker.getRandom().nextInt(range * 2 + 1) - range;
            int dz = this.worker.getRandom().nextInt(range * 2 + 1) - range;
            if (dx == 0 && dz == 0) {
                continue;
            }
            for (int dy = 2; dy >= -4; dy--) {
                BlockPos candidate = center.offset(dx, dy, dz);
                if (this.isStandUsable(candidate)) {
                    return candidate;
                }
            }
        }
        return null;
    }
}
