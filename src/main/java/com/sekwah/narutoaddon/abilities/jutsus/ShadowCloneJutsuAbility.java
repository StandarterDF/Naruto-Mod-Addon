package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.WorkerJob;
import com.sekwah.narutoaddon.entity.ai.CloneCombatAI;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.item.ComboSwordItem;
import com.sekwah.narutoaddon.skills.SkillEffect;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.sounds.NarutoSounds;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.narutoaddon.util.ToolKind;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;

/**
 * Summons copies of the caster which fight for them, see {@link ShadowCloneEntity}.
 *
 * <p>The same class backs all three versions of the technique (normal, multi and meditating shadow
 * clone), they only differ in their {@link Settings}. A chibi copy is not a version of its own:
 * untrained casters (mastery below ten percent) sometimes roll one at random, see
 * {@link #performServer}.</p>
 *
 * <p>Casting any of these while sneaking summons workers instead of fighters: no talisman to craft,
 * just hold the shift key as you make the seal. The clones come out ready to work rather than fight
 * and walk off to farm, mine or chop around themselves. The item in the caster's main hand - which
 * has to be a tool at all for the summon to be allowed - decides which of the five it is, see
 * {@link WorkerJob}.</p>
 */
public class ShadowCloneJutsuAbility extends Ability implements Ability.Cooldown {
    /**
     * How far a cast of this technique carries as a game event. An ordinary cast.
     */
    @Override
    public int noiseRadius() {
        return 24;
    }


    /**
     * Tunables for one version of the technique.
     *
     * <p>{@code combo} uses the same hand seal encoding as the rest of the mod, where the digits
     * match the jutsu keys (1 = key 1, 2 = key 2, 3 = key 3). The combos these settings carry:
     * 1221 for the shadow clone, 111132 for the multi version and 12222 for the meditating pair;
     * the chibi roll is not a combo of its own.</p>
     *
     * <p>{@code masteryMaxClones} is the number of clones the technique grows to at full mastery. A
     * technique whose base spread is a single clone ({@code minClones == maxClones == 1}) hands that
     * one clone out at the start and adds another as it is mastered, all the way to
     * {@code masteryMaxClones}; if {@code masteryMaxClones} is no larger than {@code maxClones} the
     * count does not scale at all. {@code requiresSeal} marks the techniques that burn a chakra seal
     * unless the caster has mastered the technique enough that it is free; the multi clone is the
     * exception and always burns one, see {@link #sealAlwaysRequired()}.</p>
     */
    public record Settings(long combo, float chakraCost, int minClones, int maxClones, int masteryMaxClones,
                           int lifetime, boolean chibi, boolean meditating, boolean requiresSeal,
                           double attackDamage, double movementSpeed, int cooldown, int chakraRegenDelay) {}

    /**
     * C B B V - the plain Kage Bunshin. It makes one clone, as the technique does in the stories, and
     * earns the right to a second, third and fourth as it is mastered; a low mastery ninja does not
     * get a squad for free.
     */
    public static final Settings SHADOW_CLONE_SETTINGS =
            new Settings(1221L, 40f, 1, 1, 4, 20 * 25, false, false, false, 2.0d, 0.3d, 20 * 3, 20 * 2);

    /**
     * C C C C V B - the expensive one, a small army. It starts as a handful and grows to a full ten
     * as the caster masters it, and it burns a chakra seal until then.
     */
    public static final Settings MULTI_SHADOW_CLONE_SETTINGS =
            new Settings(111132L, 80f, 4, 5, 10, 20 * 25, false, false, true, 2.0d, 0.3d, 20 * 10, 20 * 5);

    /**
     * C B B B B - two clones left behind to meditate, see
     * {@code ChakraMeditationJutsuAbility#tickAura(Player)}. They neither move nor fight (their
     * speed and damage are zero and their goals are skipped), so all they do is sit there and feed
     * the caster chakra while they last. They are the one clone that is supposed to be a long term
     * investment, so they outlive every other version of the technique by a wide margin.
     *
     * <p>The pair is free of chakra on purpose: it is a battery and a refill, and charging a bar
     * for the privilege of refilling it left a caster with no way back from an empty pool. The
     * chakra seal is its price until the meditation is mastered.</p>
     */
    public static final Settings CHAKRA_MEDITATION_SETTINGS =
            new Settings(12222L, 0f, 2, 2, 0, 20 * 300, false, true, true, 0.0d, 0.0d, 20 * 60, 0);

    /** Radius of the ring the clones appear in. */
    private static final double SPAWN_RADIUS = 1.6d;

    /**
     * What a worker summon costs, whichever clone combo was pressed to make it. Workers are a heavier
     * technique than a fighting clone - they are the closest thing to the multi shadow clone a ninja
     * can lean on for real work - so they are priced above a plain clone. How many come out is the
     * technique's own business: the shadow clone raises one worker, the multi raises a squad.
     */
    private static final float WORKER_COST = 75f;

    /**
     * How far a clone is looked for when a summon is checked against the ones already out. Fighters
     * follow their caster, so this only needs to cover a scuffle; workers are left behind where they
     * were summoned, so it is wide enough to keep finding a squad that has been posted a distance
     * away.
     */
    private static final double CLONE_SCAN = 128.0d;

    private final Settings settings;

    public ShadowCloneJutsuAbility(Settings settings) {
        this.settings = settings;
    }

    /** The version of the technique this instance was built with, read by its subclasses. */
    protected Settings settings() {
        return this.settings;
    }

    /**
     * The multi shadow clone never outgrows its seal: mastery still raises how many copies come out,
     * but one chakra seal is paid every summon for the rest of the technique's life. That is what
     * keeps the talisman meaningful after the tree is finished - without it the seals were a chore
     * only for a fresh ninja and a dead item for everyone else.
     */
    private boolean sealAlwaysRequired() {
        return MULTI_SHADOW_CLONE_SETTINGS.equals(this.settings);
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public long defaultCombo() {
        return this.settings.combo();
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // Sneaking turns the cast into a worker summon, which needs no talisman at all - the only
        // thing that decides whether the summon is allowed is a tool in the main hand.
        boolean summoningWorkers = summoningWorkers(player);

        // Only the heavier versions of the technique burn a seal talisman, and even those stop
        // needing one once the caster has mastered the technique - except the multi shadow clone,
        // whose seal is its price and never becomes free (see #sealAlwaysRequired). It is taken in
        // performServer; here we only make sure there is one to take so the caster is not charged
        // for nothing.
        boolean needsSeal = this.settings.requiresSeal()
                && (this.sealAlwaysRequired() || !Mastery.sealFree(ninjaData, this))
                && !summoningWorkers;
        if (needsSeal && !hasSeal(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.noseal",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        // A worker is defined by the tool it was summoned with, so sneaking without a tool in the
        // main hand is not a technique at all: refusing it here costs the caster nothing - no chakra
        // - rather than leaving them with clones and no shift to do. A tool that reads as a trade the
        // caster has not bought in the skill tree is refused the same way.
        if (summoningWorkers) {
            WorkerJob job = workerJob(player);
            if (job == null) {
                player.displayClientMessage(Component.translatable("jutsu.fail.workertool",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
                return false;
            }
            if (!SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), job.unlockKey())) {
                player.displayClientMessage(Component.translatable("jutsu.fail.workerlocked",
                        Component.translatable(job.labelKey()).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
                return false;
            }
        }
        float cost = this.masteryCost(ninjaData, summoningWorkers ? WORKER_COST : this.settings.chakraCost());
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, this.settings.chakraRegenDelay());
        return true;
    }

    /**
     * Whether the caster has a seal talisman to burn. Creative casters are spared the bookkeeping,
     * the same way they are spared food.
     */
    protected static boolean hasSeal(Player player) {
        if (player.isCreative()) {
            return true;
        }
        return player.getInventory().items.stream().anyMatch(ShadowCloneJutsuAbility::isSeal)
                || player.getInventory().offhand.stream().anyMatch(ShadowCloneJutsuAbility::isSeal)
                || com.sekwah.narutoaddon.compat.CuriosCompat.has(player, NarutoItems.CHAKRA_SEAL.get());
    }

    /**
     * Takes one seal off the caster: the first stack found, wherever it is. Called once per summon
     * no matter how many clones are about to appear.
     */
    private static void consumeSeal(Player player) {
        if (player.isCreative()) {
            return;
        }
        for (ItemStack stack : player.getInventory().items) {
            if (isSeal(stack)) {
                stack.shrink(1);
                return;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (isSeal(stack)) {
                stack.shrink(1);
                return;
            }
        }
        // Seals kept in a curio charm slot are still seals: the talisman is worn, not carried.
        com.sekwah.narutoaddon.compat.CuriosCompat.consumeOne(player, NarutoItems.CHAKRA_SEAL.get());
    }

    private static boolean isSeal(ItemStack stack) {
        return stack.is(NarutoItems.CHAKRA_SEAL.get());
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        // Meditation is always just meditation: sneaking does not turn a clone that is meant to sit
        // still into one that walks off to work. Every other technique follows the sneak, and
        // handleCost has already made sure a worker's tool is in hand by the time we get here.
        boolean summoningWorkers = summoningWorkers(player);

        if (this.settings.requiresSeal()
                && (this.sealAlwaysRequired() || !Mastery.sealFree(ninjaData, this))
                && !summoningWorkers) {
            consumeSeal(player);
        }

        int cloneCount = this.cloneCount(player, ninjaData);

        // Untrained casters (mastery below 10%) sometimes get unstable copies: chibi clones, or
        // clones that turn on their owner. The better the technique is mastered, the rarer this gets.
        // A meditating pair is never unstable: the whole point is two full-sized clones sitting
        // there, and a chibi or a rogue one would just be a broken summon.
        float mastery = Mastery.level(ninjaData, this);
        boolean unstable = mastery < 0.1f && !this.settings.meditating();

        for (int i = 0; i < cloneCount; i++) {
            int lifetime = summoningWorkers ? ShadowCloneEntity.WORKER_LIFETIME : this.settings.lifetime();
            // The clone branch stretches the life of a copy - worker and fighter tracked separately,
            // since a worker's shift and a fighter's charge are tuned against different numbers.
            float lifetimeBonus = SkillTree.bonus(ninjaData.getSkillData().getUnlocked(),
                    summoningWorkers ? SkillEffect.WORKER_LIFETIME : SkillEffect.CLONE_LIFETIME);
            lifetime = Math.round(lifetime * (1.0f + lifetimeBonus));
            // On top of the branch node, a practised technique keeps its copies around longer.
            lifetime = Math.round(lifetime * this.masteryDurationFactor(ninjaData));

            boolean chibi = this.settings.chibi();
            boolean rogue = false;
            if (unstable && !summoningWorkers) {
                float roll = player.getRandom().nextFloat();
                if (roll < 0.15f) {
                    chibi = true;
                } else if (roll < 0.30f) {
                    rogue = true;
                }
            }

            ShadowCloneEntity clone = this.createClone(level, player, lifetime, chibi);
            ResourceLocation source = NarutoAbilities.idOf(this);
            if (source != null) {
                clone.setSourceAbility(source);
            }
            clone.applyVariantAttributes(this.settings.attackDamage(), this.settings.movementSpeed());
            if (summoningWorkers) {
                WorkerJob job = workerJob(player);
                clone.setWorker(true);
                clone.setWorkerHome(player.blockPosition());
                clone.setWorkerJob(job);
                clone.setWorkerTool(workerTool(player, job));
                clone.setWorkerSeed(workerSeed(player, job));
                clone.setWorkerWood(workerWood(player, job));
                clone.copyWorkerTorches(player);
            } else {
                // The squad fights as a squad: front-rank vanguards close with the target while
                // skirmishers hang back with kunai and circle. Chibi copies are their own erratic
                // hit-and-run role, and the single-clone technique is a duelist.
                if (chibi) {
                    clone.setCombatRole(CloneCombatAI.Role.CHIBI);
                } else if (MULTI_SHADOW_CLONE_SETTINGS.equals(this.settings)) {
                    clone.setCombatRole((i & 1) == 0
                            ? CloneCombatAI.Role.VANGUARD : CloneCombatAI.Role.SKIRMISHER);
                } else {
                    clone.setCombatRole(CloneCombatAI.Role.DUELIST);
                }
            }
            this.positionClone(clone, level, player, i, cloneCount);
            boolean added = level.addFreshEntity(clone);
            if (!summoningWorkers) {
                com.sekwah.narutoaddon.entity.ai.CloneTacticalPlanner.onSpawned(clone, player);
            }
            WorkerTrace.event(clone, "SPAWN", summoningWorkers
                    ? "job=" + clone.getWorkerJob().name()
                            + " home=" + player.blockPosition().toShortString()
                            + " torches=" + clone.getWorkerTorches()
                    : "role=" + CloneCombatAI.effectiveRole(clone).name()
                            + " source=" + (clone.getSourceAbility() == null
                                    ? "?" : clone.getSourceAbility().toString()));
            if (added && player instanceof ServerPlayer serverPlayer
                    && !serverPlayer.isCreative()) {
                NarutoAdvancements.fireEvent(serverPlayer, "clone_event",
                        cloneEventType(this, summoningWorkers));
            }
            if (rogue) {
                // The unstable copy turns on the one who summoned it.
                clone.setTarget(player);
            }
        }

        level.sendParticles(ParticleTypes.CLOUD, player.getX(),
                player.getY() + player.getBbHeight() / 2.0d, player.getZ(),
                60, 0.6d, 0.8d, 0.6d, 0.02d);
        level.playSound(null, player, NarutoSounds.SHADOW_CLONE_POOF.get(), SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    /**
     * Builds one clone for a summon. The meditation overrides this because it comes in two
     * flavours - a pair that feeds chakra and a pair that draws nature energy - and the flavour is
     * stamped on the entity here, where every summon goes through one place.
     */
    protected ShadowCloneEntity createClone(ServerLevel level, Player player, int lifetime,
                                            boolean chibi) {
        return new ShadowCloneEntity(level, player, lifetime, chibi, this.settings.meditating());
    }

    /** Stable clone kind for advancement criteria, independent of copies spawned by one cast. */
    private static String cloneEventType(ShadowCloneJutsuAbility ability, boolean worker) {
        if (worker) {
            return "worker";
        }
        if (SHADOW_CLONE_SETTINGS.equals(ability.settings)) {
            return "shadow";
        }
        if (MULTI_SHADOW_CLONE_SETTINGS.equals(ability.settings)) {
            return "multi";
        }
        if (CHAKRA_MEDITATION_SETTINGS.equals(ability.settings)) {
            return "meditation";
        }
        return "shadow";
    }

    /**
     * How much longer mastery keeps a copy around. The fighting versions use the ordinary mastery
     * stretch; the meditation overrides it, because its pair is meant to sit for five minutes at
     * the start and up to ten once the clone branch and its own mastery are in.
     */
    protected float masteryDurationFactor(INinjaData ninjaData) {
        return Mastery.durationFactor(ninjaData, this);
    }

    /**
     * Reads the job off the item in the caster's main hand: a pickaxe mines, an axe chops, a sword
     * hunts and a hoe farms. Any other item - and an empty hand - means there is no job to read, and
     * the summon is refused rather than turning into a farm hand nobody asked for.
     *
     * <p>The pickaxe is asked for by what it can dig, not by its class, so the bone multitool - which
     * digs stone, wood and dirt alike but extends none of the vanilla tool classes - is handed a
     * mining shift, like any other pickaxe. It reads first for that reason: a tool that answers to
     * several trades is sent to the seam, which is the one its own technique is built around.</p>
     *
     * @return the shift the tool means, or null when the caster is not holding a tool at all
     */
    private static WorkerJob workerJob(Player player) {
        ItemStack tool = player.getMainHandItem();
        ItemStack offhand = player.getOffhandItem();
        // A Sentry Seal in the off hand posts a guard, provided the main hand is a weapon or empty.
        if (isSentrySeal(offhand) && (tool.isEmpty() || isWeapon(tool))) {
            return WorkerJob.GUARD;
        }
        // A farmer may hold the seeds in the main hand and the hoe in the off hand (or the other
        // way round); the seeds choose which crop the farmhand is allowed to work.
        if (isPlantSeed(tool) && offhand.getItem() instanceof HoeItem) {
            return WorkerJob.FARM;
        }
        // A lumberjack may hold the log/wood in the main hand and the axe in the off hand (or the
        // other way round); the log chooses which tree species the lumberjack is allowed to fell.
        if (isWoodLog(tool) && offhand.getItem() instanceof AxeItem) {
            return WorkerJob.CHOP;
        }
        if (ToolKind.isPickaxe(tool)) {
            return WorkerJob.MINE;
        }
        if (tool.getItem() instanceof AxeItem) {
            return WorkerJob.CHOP;
        }
        if (tool.getItem() instanceof SwordItem) {
            return WorkerJob.HUNT;
        }
        if (tool.getItem() instanceof HoeItem) {
            return WorkerJob.FARM;
        }
        if (ToolKind.isFishingRod(tool)) {
            return WorkerJob.FISH;
        }
        return null;
    }

    private static boolean isSentrySeal(ItemStack stack) {
        return stack.is(NarutoBlocks.ITEM_SENTRY_SEAL.get());
    }

    private static boolean isWeapon(ItemStack stack) {
        return stack.getItem() instanceof SwordItem
                || stack.getItem() instanceof AxeItem
                || stack.getItem() instanceof TridentItem
                || stack.getItem() instanceof ComboSwordItem;
    }

    private static boolean isWoodLog(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock().defaultBlockState().is(BlockTags.LOGS);
    }

    private static boolean isPlantSeed(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.getItem() instanceof ItemNameBlockItem
                || stack.is(Items.CARROT) || stack.is(Items.POTATO)
                || stack.is(Items.NETHER_WART) || stack.is(Items.COCOA_BEANS)
                || stack.is(Items.PITCHER_POD) || stack.is(Items.TORCHFLOWER_SEEDS);
    }

    /** The tool the worker actually swings: a farmer with seeds in the main hand uses the off-hand hoe. */
    private static ItemStack workerTool(Player player, WorkerJob job) {
        if (job == WorkerJob.FARM && !(player.getMainHandItem().getItem() instanceof HoeItem)
                && player.getOffhandItem().getItem() instanceof HoeItem) {
            return player.getOffhandItem();
        }
        if (job == WorkerJob.CHOP && !(player.getMainHandItem().getItem() instanceof AxeItem)
                && player.getOffhandItem().getItem() instanceof AxeItem) {
            return player.getOffhandItem();
        }
        return player.getMainHandItem();
    }

    /** The log/wood block the caster held at summon, or empty when the lumberjack may fell any log. */
    private static ItemStack workerWood(Player player, WorkerJob job) {
        if (job != WorkerJob.CHOP) {
            return ItemStack.EMPTY;
        }
        if (isWoodLog(player.getMainHandItem())) {
            return player.getMainHandItem();
        }
        if (isWoodLog(player.getOffhandItem())) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    /** The seed/plant the caster held at summon, or empty when the farmhand may work any crop. */
    private static ItemStack workerSeed(Player player, WorkerJob job) {
        if (job != WorkerJob.FARM) {
            return ItemStack.EMPTY;
        }
        if (isPlantSeed(player.getMainHandItem())) {
            return player.getMainHandItem();
        }
        if (isPlantSeed(player.getOffhandItem())) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    /**
     * Sneaking turns a clone summon into a worker summon - no talisman to hold, no item to craft,
     * just the shift key held as the seal is made. The meditation is never a worker, it only ever
     * sits still.
     */
    private boolean summoningWorkers(Player player) {
        return !this.settings.meditating() && player.isShiftKeyDown();
    }

    /**
     * Spreads the clones out in a ring around the caster, closing the ring in if there is no room.
     */
    private void positionClone(ShadowCloneEntity clone, ServerLevel level, Player player, int index, int total) {
        double angle = (Math.PI * 2.0d / total) * index;

        for (double radius : new double[]{SPAWN_RADIUS, SPAWN_RADIUS / 2.0d, 0.0d}) {
            double x = player.getX() + Math.sin(angle) * radius;
            double z = player.getZ() + Math.cos(angle) * radius;
            clone.moveTo(x, player.getY(), z, player.getYRot(), player.getXRot());
            if (level.noCollision(clone, clone.getBoundingBox())) {
                break;
            }
        }

        Vec3 velocity = player.getLookAngle().scale(0.05d);
        clone.setDeltaMovement(velocity.x, 0.0d, velocity.z);
    }

    @Override
    public int getCooldown() {
        return this.settings.cooldown();
    }

    /**
     * How many clones this cast produces. A worker summon raises the technique's own number - the
     * shadow clone posts one worker, the multi posts a squad - and a fighter summon scales with
     * mastery: the single clone techniques hand out one clone at the start and add another as they
     * are mastered, up to {@link Settings#masteryMaxClones()}, and the multi version starts as a
     * handful and grows to a small army.
     */
    private int cloneCount(Player player, INinjaData ninjaData) {
        int low = this.settings.minClones();
        int high = this.settings.maxClones();
        int mastered = this.settings.masteryMaxClones();
        if (mastered > high) {
            float mastery = Mastery.level(ninjaData, this);
            low += Math.round((mastered - low) * mastery);
            high += Math.round((mastered - high) * mastery);
        }
        if (high < low) {
            high = low;
        }
        return low + player.getRandom().nextInt(high - low + 1);
    }

    /**
     * A clone summon is not held back by a timer but by the clones of <em>that same technique</em>:
     * while even one shadow clone is still alive, another shadow clone is refused, but a multi
     * clone, a chibi or a shuriken copy is a different technique and goes through. That lets a
     * caster keep a bodyguard, a squad and a chibi out at once while still stopping one version
     * from being stacked on top of itself. Workers are tracked apart from fighters, so a farmhand
     * posted at a worksite does not keep the caster from raising a fighter of the same technique.
     *
     * <p>Only the meditation is timed as usual: it is a long lived state rather than a summon, and
     * a caster is meant to raise a fresh pair once the old ones have emptied out.</p>
     */
    @Override
    public boolean checkCooldown(Player player, INinjaData ninjaData, String translationKey) {
        if (this.settings.meditating()) {
            return Ability.Cooldown.super.checkCooldown(player, ninjaData, translationKey);
        }
        if (hasLivingClones(player, NarutoAbilities.idOf(this), summoningWorkers(player))) {
            player.displayClientMessage(Component.translatable("jutsu.fail.clones.out",
                    Component.translatable(translationKey).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return true;
        }
        return false;
    }

    /**
     * A clone summon deliberately leaves no timer behind: the presence of its clones is the whole
     * cooldown, see {@link #checkCooldown}. Only the meditation is timed as usual.
     */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        if (this.settings.meditating()) {
            Ability.Cooldown.super.registerCooldown(player, ninjaData, translationKey);
        }
    }

    /**
     * Whether any clone this caster summoned with the given technique is still standing. The
     * source id is what keeps the versions independent: a shadow clone and a multi clone are
     * different techniques and do not block each other, while a second shadow clone waits for the
     * first to go. Workers are left where they were posted, so the search has to be wide enough to
     * find one that has been left behind at a worksite; fighters follow their caster and are always
     * close at hand.
     */
    private static boolean hasLivingClones(Player player, ResourceLocation source, boolean workers) {
        if (source == null) {
            return false;
        }
        return !player.level().getEntitiesOfClass(ShadowCloneEntity.class,
                player.getBoundingBox().inflate(CLONE_SCAN),
                clone -> clone.isOwnedBy(player) && clone.isWorker() == workers
                        && !clone.isMeditating()
                        && source.equals(clone.getSourceAbility())).isEmpty();
    }
}
