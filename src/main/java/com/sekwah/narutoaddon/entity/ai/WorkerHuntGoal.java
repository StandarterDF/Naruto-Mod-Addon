package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The sword shift of a worker clone: it hunts the animals around itself for meat and picks the
 * wild fruit that grows on its own - sweet berries, cave vine glow berries, melons and pumpkins.
 *
 * <p>It reuses the whole walk-up-and-take loop of {@link WorkerBlockGoal} for the fruit. On top of
 * that it breaks off whatever it is doing to chase a nearby animal, choosing the best prey by
 * distance, meat value and whether it is already wounded. It leaves babies to grow up, spares tamed
 * and owned animals, avoids water animals, bees and anything that fights back or is not worth
 * eating, and never hits through walls. A chase that cannot close the distance (a cow across a
 * fence, a rabbit on a cliff) times out and the animal is blacklisted for a while, and a hunter
 * never strays more than its leash from the summoning post. The sword wears down with every blow
 * and the shift ends when it snaps.</p>
 *
 * <p>Proper crops are deliberately left alone - wheat and the like are the farmhand's job - so a
 * hunter never turns into a second harvest worker. Killing an animal puts its drops straight into
 * the bag (see {@code com.sekwah.narutoaddon.events.ShadowCloneEvents}).</p>
 */
public class WorkerHuntGoal extends WorkerBlockGoal {

    /** How far a hunter looks for an animal to chase, in blocks. */
    private static final double PREY_RANGE = 16.0d;

    /** How close the hunter has to be before it swings, squared (2.5 blocks). */
    private static final double PREY_REACH_SQR = 6.25d;

    /** Base ticks between swings; the actual value follows the clone's attack speed. */
    private static final int ATTACK_COOLDOWN_MIN = 10;
    private static final int ATTACK_COOLDOWN_MAX = 20;

    /** Ticks between two attempts to path at a fleeing animal. */
    private static final int REPATH_TICKS = 8;

    /** How far an animal may get before the hunter gives up and goes back to fruit. */
    private static final double GIVE_UP_SQR = 32.0d * 32.0d;

    /** How far from the summoning post a hunter may chase before turning back. */
    private static final double HOME_LEASH_SQR = 32.0d * 32.0d;

    /** How long a chase may run without closing distance, and the hard cap for one chase. */
    private static final int NO_PROGRESS_TICKS = 80;
    private static final int MAX_CHASE_TICKS = 400;

    /** How long an animal that got away is ignored before it can be picked again. */
    private static final int PREY_BLACKLIST_TICKS = 300;

    /** Chase speed and how far ahead of a moving animal the path is aimed. */
    private static final double CHASE_SPEED = 1.2d;
    private static final double PREDICT_LEAD_TICKS = 4.0d;

    /**
     * Animals a hunter leaves alone: they either hit back (a clone has only four health, so picking
     * a fight with a wolf or a bee is a poor trade), give nothing worth eating, or are too awkward
     * to catch on land. Tamed/owned animals and babies are handled separately.
     */
    private static final Set<EntityType<?>> NOT_PREY = Set.of(
            EntityType.WOLF, EntityType.POLAR_BEAR, EntityType.GOAT,
            EntityType.LLAMA, EntityType.TRADER_LLAMA,
            EntityType.BEE, EntityType.HORSE, EntityType.DONKEY, EntityType.MULE,
            EntityType.TURTLE, EntityType.SNIFFER, EntityType.FROG, EntityType.CAMEL,
            EntityType.CAT, EntityType.OCELOT, EntityType.PANDA, EntityType.HOGLIN,
            EntityType.AXOLOTL);

    private Animal prey;
    private int attackCooldown;
    private int repathCooldown;
    private int chaseTicks;
    private int noProgressTicks;
    private double lastDistanceSqr = Double.MAX_VALUE;
    private boolean restartAfterPrey;
    private boolean noToolReported;

    /** Animals that got away, with the tick they may be hunted again. */
    private final Map<Integer, Integer> preyBlacklist = new HashMap<>();

    public WorkerHuntGoal(ShadowCloneEntity worker) {
        super(worker);
    }

    @Override
    protected WorkerJob job() {
        return WorkerJob.HUNT;
    }

    @Override
    protected boolean hasRequiredTool() {
        return this.worker.getMainHandItem().getItem() instanceof SwordItem;
    }

    /** A hunter sweeps a wider patch than a farmer: the animals it is after wander. */
    @Override
    protected int searchRadius() {
        return 16;
    }

    /**
     * The fruit a hunter picks: ripe berry bushes, glow berries on cave vines, melons and pumpkins.
     * Crops are not here on purpose - those belong to the farmhand.
     */
    @Override
    protected boolean matches(BlockState state) {
        if (state.getBlock() instanceof SweetBerryBushBlock
                && state.getValue(SweetBerryBushBlock.AGE) >= 2) {
            return true;
        }
        if (state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN)) {
            return true;
        }
        return state.getBlock() instanceof CaveVines
                && state.hasProperty(CaveVines.BERRIES)
                && state.getValue(CaveVines.BERRIES);
    }

    /** Fruit must be in line of sight: no plucking melons through a wall from the cellar. */
    @Override
    protected boolean isTargetAllowed(BlockPos pos) {
        Vec3 eye = this.worker.getEyePosition();
        Vec3 target = Vec3.atCenterOf(pos);
        BlockHitResult hit = this.worker.level().clip(new ClipContext(eye, target,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.worker));
        if (hit.getType() == HitResult.Type.MISS) {
            return true;
        }
        return hit.getBlockPos().equals(pos);
    }

    @Override
    protected List<BlockPos> plan(ServerLevel level, BlockPos pos) {
        return this.matches(level.getBlockState(pos)) ? List.of(pos.immutable()) : List.of();
    }

    /**
     * Picks the fruit. A berry bush or cave vine is stripped back rather than dug up so it grows
     * back, a melon or pumpkin is broken like any block (its stem stays), and the drops go to the
     * worker's bag.
     */
    @Override
    protected void take(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SweetBerryBushBlock) {
            this.collectDrops(level, pos, state);
            level.setBlock(pos, state.setValue(SweetBerryBushBlock.AGE, 1), 3);
        } else if (state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN)) {
            this.collectDrops(level, pos, state);
            level.destroyBlock(pos, false);
        } else if (state.getBlock() instanceof CaveVines
                && state.hasProperty(CaveVines.BERRIES) && state.getValue(CaveVines.BERRIES)) {
            this.worker.collect(new ItemStack(Items.GLOW_BERRIES), pos);
            level.setBlock(pos, state.setValue(CaveVines.BERRIES, false), 3);
            level.playSound(null, pos, SoundEvents.CAVE_VINES_PICK_BERRIES, SoundSource.BLOCKS,
                    1.0f, 0.8f + level.getRandom().nextFloat() * 0.4f);
        }
    }

    private void collectDrops(ServerLevel level, BlockPos pos, BlockState state) {
        for (ItemStack drop : Block.getDrops(state, level, pos, null, this.worker, ItemStack.EMPTY)) {
            this.worker.collect(drop, pos);
        }
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
    }

    /**
     * With nothing to hunt or pick, a hunter follows its caster instead of standing in one spot.
     * It walks back into a small ring around the owner whenever it is farther than a few blocks
     * away, and drifts around the owner while close by.
     */
    @Override
    protected BlockPos findRoam() {
        BlockPos here = this.worker.blockPosition();
        net.minecraft.world.entity.player.Player owner = this.worker.getOwner();
        if (owner != null && owner.level() == this.worker.level() && owner.isAlive()) {
            BlockPos ownerPos = owner.blockPosition();
            if (here.distSqr(ownerPos) > 16.0d) {
                BlockPos near = this.findRandomStand(ownerPos, 2);
                return near != null ? near : (this.isStandable(ownerPos) ? ownerPos : null);
            }
            return this.findRandomStand(ownerPos, 5);
        }
        BlockPos home = this.worker.getWorkerHome();
        BlockPos center = home != null && here.distSqr(home) > HOME_LEASH_SQR ? home : here;
        return this.findRandomStand(center, 8);
    }

    @Override
    public boolean canUse() {
        if (!this.isMyJob()) {
            return false;
        }
        if (!this.hasRequiredTool()) {
            this.reportNoToolOnce();
            return false;
        }
        this.noToolReported = false;
        if (this.worker.getTarget() != null) {
            WorkerTrace.state(this.worker, "DEFENDING",
                    "attacker=" + this.worker.getTarget().getName().getString());
            return false;
        }
        this.prunePreyBlacklist();
        Animal found = this.findPrey();
        if (found != null) {
            this.prey = found;
            return true;
        }
        this.prey = null;
        return super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        if (!this.isMyJob()) {
            return false;
        }
        if (!this.hasRequiredTool()) {
            this.reportNoToolOnce();
            return false;
        }
        this.noToolReported = false;
        if (this.worker.getTarget() != null) {
            WorkerTrace.state(this.worker, "DEFENDING",
                    "attacker=" + this.worker.getTarget().getName().getString());
            return false;
        }
        if (this.restartAfterPrey) {
            return false;
        }
        if (this.prey != null) {
            return this.preyStillValidAndInLeash();
        }
        return super.canContinueToUse();
    }

    private boolean preyStillValidAndInLeash() {
        if (this.prey == null || !this.prey.isAlive() || this.prey.isInWater()) {
            return false;
        }
        if (!this.isValidPrey(this.prey)) {
            return false;
        }
        if (this.worker.distanceToSqr(this.prey) > GIVE_UP_SQR) {
            return false;
        }
        return this.withinHomeLeash(this.prey);
    }

    @Override
    public void start() {
        this.restartAfterPrey = false;
        if (this.prey != null) {
            this.beginChase();
            return;
        }
        super.start();
    }

    @Override
    public void tick() {
        if (this.worker.getTarget() != null) {
            return;
        }
        if (this.restartAfterPrey) {
            return;
        }
        if (this.prey != null) {
            if (!this.isValidPrey(this.prey) || !this.prey.isAlive()) {
                this.dropPrey("LOST", false);
            } else if (this.prey.isInWater()) {
                this.dropPrey("WATER", true);
            } else if (!this.withinHomeLeash(this.prey)) {
                this.dropPrey("LEASH", true);
            } else if (this.worker.distanceToSqr(this.prey) > GIVE_UP_SQR) {
                this.dropPrey("FAR", true);
            }
            if (this.restartAfterPrey) {
                return;
            }
        }
        // A hunter that is busy with fruit drops it the moment an animal wanders by: the walk-up
        // loop of the base goal is paused while the hunt runs and picked back up afterwards.
        if (this.prey == null) {
            this.prunePreyBlacklist();
            Animal found = this.findPrey();
            if (found != null) {
                this.prey = found;
                this.beginChase();
            }
        }
        if (this.prey != null) {
            this.huntTick();
            return;
        }
        super.tick();
    }

    @Override
    public void stop() {
        this.prey = null;
        this.restartAfterPrey = false;
        this.worker.getNavigation().stop();
        super.stop();
    }

    private void beginChase() {
        this.attackCooldown = 0;
        this.repathCooldown = 0;
        this.chaseTicks = 0;
        this.noProgressTicks = 0;
        this.lastDistanceSqr = Double.MAX_VALUE;
        this.worker.getNavigation().stop();
        this.worker.getNavigation().moveTo(this.prey, CHASE_SPEED);
        WorkerTrace.state(this.worker, "CHASING", "prey=" + describePrey(this.prey));
    }

    /** Walks to the animal and swings at it until it drops. */
    private void huntTick() {
        if (this.prey == null || !this.prey.isAlive()) {
            return;
        }
        this.worker.getLookControl().setLookAt(this.prey, 30.0f, 30.0f);
        double distanceSqr = this.worker.distanceToSqr(this.prey);
        if (distanceSqr <= PREY_REACH_SQR) {
            this.lastDistanceSqr = distanceSqr;
            this.noProgressTicks = 0;
            this.chaseTicks = 0;
            this.worker.getNavigation().stop();
            if (this.attackCooldown > 0) {
                this.attackCooldown--;
                return;
            }
            this.attackCooldown = this.attackCooldownTicks();
            this.worker.swing(InteractionHand.MAIN_HAND);
            this.worker.doHurtTarget(this.prey);
            ItemStack sword = this.worker.getMainHandItem();
            if (!sword.isEmpty() && sword.isDamageableItem()) {
                sword.hurtAndBreak(1, this.worker, entity -> { });
            }
            if (!this.prey.isAlive()) {
                WorkerTrace.event(this.worker, "PREY_KILLED", "prey=" + describePrey(this.prey));
                this.prey = null;
                this.restartAfterPrey = true;
                this.worker.getNavigation().stop();
            }
            return;
        }
        if (distanceSqr < this.lastDistanceSqr - 0.5d) {
            this.lastDistanceSqr = distanceSqr;
            this.noProgressTicks = 0;
        } else {
            this.noProgressTicks++;
        }
        this.chaseTicks++;
        if (this.noProgressTicks > NO_PROGRESS_TICKS || this.chaseTicks > MAX_CHASE_TICKS) {
            this.dropPrey("STUCK", true);
            return;
        }
        if (--this.repathCooldown <= 0) {
            this.repathCooldown = REPATH_TICKS;
            this.navigateTowardsPrey();
        }
    }

    /** Aims the path a little ahead of a fleeing animal, falling back to its actual position. */
    private void navigateTowardsPrey() {
        if (this.prey == null) {
            return;
        }
        Vec3 motion = this.prey.getDeltaMovement();
        if (motion.horizontalDistanceSqr() > 0.0025d) {
            Vec3 aim = this.prey.position().add(motion.x * PREDICT_LEAD_TICKS, 0.0d,
                    motion.z * PREDICT_LEAD_TICKS);
            BlockPos aimPos = BlockPos.containing(aim);
            BlockState aimState = this.worker.level().getBlockState(aimPos);
            if (aimState.getCollisionShape(this.worker.level(), aimPos).isEmpty()
                    && this.worker.level().getFluidState(aimPos).isEmpty()) {
                this.worker.getNavigation().moveTo(aim.x, this.prey.getY(), aim.z, CHASE_SPEED);
                return;
            }
        }
        this.worker.getNavigation().moveTo(this.prey, CHASE_SPEED);
    }

    private int attackCooldownTicks() {
        double speed = this.worker.getAttributeValue(Attributes.ATTACK_SPEED);
        int base = speed > 0.0d ? (int) Math.round(20.0d / speed) : ATTACK_COOLDOWN_MAX;
        base = Math.max(ATTACK_COOLDOWN_MIN, Math.min(ATTACK_COOLDOWN_MAX, base));
        return this.worker.hasteTicks(base);
    }

    private void dropPrey(String reason, boolean blacklist) {
        if (this.prey != null) {
            if (blacklist) {
                this.preyBlacklist.put(this.prey.getId(),
                        this.worker.tickCount + PREY_BLACKLIST_TICKS);
                WorkerTrace.state(this.worker, "PREY_ABANDONED",
                        "reason=" + reason + " prey=" + describePrey(this.prey));
            } else {
                WorkerTrace.state(this.worker, "PREY_GONE",
                        "reason=" + reason + " prey=" + describePrey(this.prey));
            }
        }
        this.prey = null;
        this.restartAfterPrey = true;
        this.worker.getNavigation().stop();
    }

    private void reportNoToolOnce() {
        if (!this.noToolReported) {
            this.noToolReported = true;
            WorkerTrace.fail(this.worker, "NO_TOOL", "sword is missing or broken");
        }
    }

    private void prunePreyBlacklist() {
        int now = this.worker.tickCount;
        this.preyBlacklist.entrySet().removeIf(entry -> entry.getValue() <= now);
    }

    private boolean isBlacklisted(Animal animal) {
        Integer until = this.preyBlacklist.get(animal.getId());
        return until != null && until > this.worker.tickCount;
    }

    private boolean withinHomeLeash(LivingEntity animal) {
        BlockPos home = this.worker.getWorkerHome();
        net.minecraft.world.entity.player.Player owner = this.worker.getOwner();
        if (owner != null && owner.level() == this.worker.level()) {
            home = owner.blockPosition();
        }
        if (home == null) {
            return true;
        }
        return animal.blockPosition().distSqr(home) <= HOME_LEASH_SQR
                && this.worker.blockPosition().distSqr(home) <= HOME_LEASH_SQR * 1.5d;
    }

    /** @return the best huntable animal around the worker, or null. */
    private Animal findPrey() {
        AABB box = this.worker.getBoundingBox().inflate(PREY_RANGE);
        List<Animal> found = this.worker.level().getEntitiesOfClass(Animal.class, box, this::isPrey);
        Animal best = null;
        double bestScore = Double.MAX_VALUE;
        for (Animal animal : found) {
            if (!this.withinHomeLeash(animal) || !this.worker.hasLineOfSight(animal)) {
                continue;
            }
            double distance = Math.sqrt(this.worker.distanceToSqr(animal));
            double score = distance - this.preyValue(animal) * 3.0d
                    - (animal.getHealth() < animal.getMaxHealth() ? 1.0d : 0.0d);
            if (score < bestScore) {
                bestScore = score;
                best = animal;
            }
        }
        return best;
    }

    /** Fresh meat is worth more than a bird; unknown modded animals still count as ordinary prey. */
    private double preyValue(Animal animal) {
        EntityType<?> type = animal.getType();
        if (type == EntityType.COW || type == EntityType.MOOSHROOM) {
            return 3.0d;
        }
        if (type == EntityType.SHEEP) {
            return 2.6d;
        }
        if (type == EntityType.PIG) {
            return 2.4d;
        }
        if (type == EntityType.CHICKEN) {
            return 2.0d;
        }
        if (type == EntityType.RABBIT) {
            return 1.8d;
        }
        return 1.2d;
    }

    /** A land animal nobody owns, not a baby, still alive, and not one of the ones left alone. */
    private boolean isPrey(Animal animal) {
        if (!animal.isAlive() || animal.isBaby() || animal.isInWater() || this.isBlacklisted(animal)) {
            return false;
        }
        if (NOT_PREY.contains(animal.getType())) {
            return false;
        }
        if (animal instanceof TamableAnimal tameable && tameable.isTame()) {
            return false;
        }
        if (animal instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) {
            return false;
        }
        return true;
    }

    private boolean isValidPrey(Animal animal) {
        if (!animal.isAlive() || animal.isBaby()) {
            return false;
        }
        if (NOT_PREY.contains(animal.getType())) {
            return false;
        }
        if (animal instanceof TamableAnimal tameable && tameable.isTame()) {
            return false;
        }
        return !(animal instanceof OwnableEntity ownable) || ownable.getOwnerUUID() == null;
    }

    private static String describePrey(LivingEntity animal) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).getPath() + "#" + animal.getId();
    }
}
