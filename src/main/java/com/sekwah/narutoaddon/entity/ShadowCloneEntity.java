package com.sekwah.narutoaddon.entity;

import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ShadowGrabAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.mastery.MeditationData;
import com.sekwah.narutoaddon.client.renderer.ModeAura;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ai.CloneBladeGuardGoal;
import com.sekwah.narutoaddon.entity.ai.CloneDefendOwnerGoal;
import com.sekwah.narutoaddon.entity.ai.CloneDefendSelfGoal;
import com.sekwah.narutoaddon.entity.ai.CloneFollowOwnerGoal;
import com.sekwah.narutoaddon.entity.ai.CloneGuardHostileGoal;
import com.sekwah.narutoaddon.entity.ai.CloneHuntHostileGoal;
import com.sekwah.narutoaddon.entity.ai.CloneOwnerHurtByTargetGoal;
import com.sekwah.narutoaddon.entity.ai.CloneCombatAI;
import com.sekwah.narutoaddon.entity.ai.CloneKunaiGoal;
import com.sekwah.narutoaddon.entity.ai.CloneChakraChargeGoal;
import com.sekwah.narutoaddon.entity.ai.CloneMeleeAttackGoal;
import com.sekwah.narutoaddon.entity.ai.CloneOwnerHurtTargetGoal;
import com.sekwah.narutoaddon.entity.ai.ClonePickupLootGoal;
import com.sekwah.narutoaddon.entity.ai.CloneRangedAttackGoal;
import com.sekwah.narutoaddon.entity.ai.CloneTacticalPlanner;
import com.sekwah.narutoaddon.entity.ai.CloneUseShieldGoal;
import com.sekwah.narutoaddon.entity.ai.WorkerChopGoal;
import com.sekwah.narutoaddon.util.CloneArms;
import com.sekwah.narutoaddon.util.CloneExtendedArts;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.CloneMindTransfer;
import com.sekwah.narutoaddon.util.CloneSelfArts;
import com.sekwah.narutoaddon.entity.ai.WorkerFishGoal;
import com.sekwah.narutoaddon.entity.ai.WorkerHarvestGoal;
import com.sekwah.narutoaddon.entity.ai.WorkerGuardGoal;
import com.sekwah.narutoaddon.entity.ai.WorkerHuntGoal;
import com.sekwah.narutoaddon.entity.ai.WorkerMineGoal;
import com.sekwah.narutoaddon.entity.ai.WorkerTorchGoal;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.menu.SupplyChestContainer;
import com.sekwah.narutoaddon.sounds.NarutoSounds;
import com.sekwah.narutoaddon.world.ShadowCloneIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.tags.ItemTags;
import net.minecraftforge.common.Tags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.abilities.utility.WaterWalkAbility;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * A chakra copy of the player who cast the clone technique.
 *
 * <p>It looks like its owner (skin, held item and armour are copied), follows them around and
 * fights whatever they fight. It has no loot and no death animation: when it runs out of chakra
 * (its lifetime) or takes a killing blow it simply pops in a cloud of smoke.</p>
 *
 * <p>Clones pick up their caster's fighting style as well. One that spawns holding a shield raises
 * it when something gets close, and one that spawns holding a ranged weapon uses it the way a
 * skeleton, pillager or drowned would: bows and crossbows fire the arrows the caster was carrying
 * (a copy, not a loan, which is spent arrow by arrow until the clone pops), while a trident is
 * simply hurled at whatever it is fighting.</p>
 *
 * <p>Two more things rub off on a clone. It inherits the caster's beneficial potion effects (a
 * drawback is not something the caster switched on, so it is left behind), and if the caster was
 * holding a paper bomb then so is the clone: when a killing blow
 * pops it, it takes the charge with it, hurting everything around it but neither its caster (or
 * their other clones) nor a single block.</p>
 *
 * <p>A clone can also be made to meditate instead of fight (see
 * {@code ShadowCloneJutsuAbility.CHAKRA_MEDITATION_SETTINGS}): it sits itself down, keeps its hands
 * free for a seal and stays put, feeding chakra back to its caster for as long as they stay close.</p>
 *
 * <p>Ported from the 1.7.10 {@code EntityShadowClone} of the same mod.</p>
 */
public class ShadowCloneEntity extends PathfinderMob implements RangedAttackMob {

    /**
     * How far a meditating clone may be left behind before it pops.
     *
     * <p>1024 blocks is well beyond the maximum meditation reach (512 by default), so a pair this
     * far away is already useless as a battery; leaving it standing would only keep a chunk of the
     * world loaded for nothing. Clones parked in Kamui are exempt: the pocket dimension is storage,
     * and the caster is expected to step back in for them.</p>
     */
    private static final double MEDITATION_LEASH_BLOCKS = 1024.0d;

    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> DATA_OWNER_NAME =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_CHIBI =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_MEDITATING =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * Which pool a meditating clone draws on: false for chakra, true for nature energy. Synced so
     * the client can draw the right motes around it, and saved with the clone so a pair that is
     * still sitting there after a restart keeps feeding the pool it was raised for.
     */
    private static final EntityDataAccessor<Boolean> DATA_SENIN_MEDITATION =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_WORKER =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);

    /**
     * Whether the copy is holding the water-walking film this tick. Synced so the client applies
     * the same surface physics and pose the server does: the flag also decides whether the copy
     * counts as being in the liquid, which drives swimming animation and camera height.
     */
    private static final EntityDataAccessor<Boolean> DATA_WATER_WALKING =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);

    /**
     * Whether the copy may stand on lava this tick. Unlike water, lava needs both halves of the
     * caster's trick - Water Walking and the water hand - so the copy keeps its own synced answer
     * instead of borrowing the water flag.
     */
    private static final EntityDataAccessor<Boolean> DATA_LAVA_WALKING =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);

    /** Whether a fishing worker currently has its line in the water; drives the arm pose and line. */
    private static final EntityDataAccessor<Boolean> DATA_FISHING =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);

    /** Where the fisher's bobber sits while the line is out; zero when nothing is cast. */
    private static final EntityDataAccessor<BlockPos> DATA_FISHING_POS =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BLOCK_POS);

    /** Whether a worker is mid-swing with its tool; the client model turns this into an arm arc. */
    private static final EntityDataAccessor<Boolean> DATA_WORK_SWING =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);

    /**
     * Ticks this copy still has before it pops on its own. Synced at a slow beat (once a second) so a
     * viewer can read the countdown off the name tag; a clone that is dismissed by hand simply
     * disappears with the rest of its name.
     */
    private static final EntityDataAccessor<Integer> DATA_LIFETIME_LEFT =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.INT);

    /**
     * Which stance the caster was wearing, as a {@code ModeAura} code (0 for none).
     *
     * <p>Synced because the stance itself cannot be looked up on the viewer's side: the addon's
     * state - gate count, open toggles - reaches only the caster's own client, so anyone else
     * (including the caster watching their clone through a spectator or a replay) would have
     * nothing to read. The server stamps the code from the caster's data and every client draws the
     * same shell from it, see {@code CloneModeAuraLayer}.</p>
     */
    private static final EntityDataAccessor<Integer> DATA_AURA =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.INT);

    /** Visual copy kind used by the Sharingan readout; the lifetime tags stay server-side. */
    private static final EntityDataAccessor<Boolean> DATA_ILLUSION =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_DECOY =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.BOOLEAN);

    /** Visual body scale from the Dharma-eye size shift (1 = normal). Synced so hitbox and model match. */
    private static final EntityDataAccessor<Float> DATA_SIZE_SCALE =
            SynchedEntityData.defineId(ShadowCloneEntity.class, EntityDataSerializers.FLOAT);

    /** How long a clone sticks around before it runs out of chakra, in ticks. */
    public static final int DEFAULT_LIFETIME = 20 * 25;

    /**
     * How long a worker clone works. A worker is summoned by the same techniques as a fighter but
     * with the Worker's Seal in hand, and the whole point of it is to be left behind at a field, a
     * mine or a tree line, so it outlives every combat clone by a wide margin - a minute and a half
     * against the fighters' twenty-five seconds.
     */
    public static final int WORKER_LIFETIME = 20 * 90;

    /**
     * How much health a worker has. A fighting clone pops at the first touch, the same as in 1.7.10,
     * but a worker is left alone to work and deserves a chance to hit back rather than dying to the
     * first stray swipe of a zombie that wandered into its field.
     */
    public static final double WORKER_HEALTH = 4.0d;

    /**
     * How far a clone can drop before its chakra gives out. A clone is chakra shaped like its
     * caster, so a short fall costs it nothing - it lands the way a ninja does and walks on - but
     * anything past this is a drop it cannot hold together through, and it pops on impact.
     */
    public static final float SAFE_FALL_DISTANCE = 10.0f;

    /**
     * Anything closer than this is melee range. A clone stops shooting at it and starts swinging
     * (and blocking), the same distance the melee goal can actually reach.
     */
    public static final double MELEE_REACH = 3.0d;

    /**
     * How far a copy may be from its current enemy and still consider itself in that fight instead
     * of answering its caster's recall. Beyond this the enemy has broken away (or the copy was
     * thrown far from it), so the follow goal is free to take over again.
     */
    public static final double ENGAGED_LEASH = 32.0d;

    /** Chibi clones are scaled down, both for rendering and for their hitbox. */
    public static final float CHIBI_SCALE = 0.5f;
    private static final EntityDimensions CHIBI_DIMENSIONS =
            EntityDimensions.scalable(0.6f * CHIBI_SCALE, 1.8f * CHIBI_SCALE);

    /** Slots worth copying from the owner. {@code BODY} is deliberately skipped, mobs have no such slot. */
    private static final EquipmentSlot[] COPIED_SLOTS = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private int lifetime = DEFAULT_LIFETIME;

    /**
     * World game time at which this copy pops, or {@code -1} when the copy could not be anchored to a
     * clock. The lifetime is measured against this deadline rather than against the entity's own tick
     * counter, because an entity only ticks while its chunk is entity-ticking: a worker posted beyond
     * the ticking range of every player stopped ageing while the copies around the caster kept going,
     * so a squad summoned in one breath came apart over a span of minutes instead of together. The
     * deadline is absolute, so all copies of one cast expire at the same world time whether or not
     * they were being ticked in between.
     */
    private long expiresAtGameTime = -1L;

    /**
     * Ticks during which a freshly summoned clone shrugs off every blow but its caster's. A clone
     * has a single point of health, so without this it can pop in the same instant it appears -
     * the mob it landed on turns around, or a landing spot a block deep in a wall and the in-wall
     * tick takes the only heart it has.
     *
     * <p>The window runs down by the clock rather than by blows taken: a body dropped into a fight
     * is hit several times a second, so swallowing a single blow would leave it just as dead. Not
     * saved: a guard that outlived a reload would be a free immunity the clone never earned.</p>
     */
    private int spawnGuard;

    /**
     * The arrows the clone copied from its caster when it appeared, or empty when the caster had
     * none. A clone only ever shoots while this stack still has arrows in it.
     */
    private ItemStack ammo = ItemStack.EMPTY;

    /**
     * Kunai copied from the caster when the copy appeared. A clone may reach into the caster's knife
     * pouch - including the Curios slots - but only for a copy: the caster's own kunai are never
     * spent. The copy throws them at a target when it has no bow to hand.
     */
    private ItemStack kunaiAmmo = ItemStack.EMPTY;

    /** The most kunai a copy carries: a pouch, not a warehouse. */
    private static final int MAX_COPIED_KUNAI = 32;

    /**
     * What kind of fighter this copy is. Assigned by the summoning technique (single clones are
     * duelists, multi clones alternate vanguards and skirmishers, chibi and hunter flags override it)
     * and saved so a reloaded copy keeps its place in the squad.
     */
    private CloneCombatAI.Role combatRole = CloneCombatAI.Role.DUELIST;

    /** Whether the one post-summon top-up of the copied quiver has already been done. */
    private boolean ammoRefreshed;

    /**
     * The most arrows a copied quiver may hold. {@code ItemStack#save} writes the count as a single
     * byte, so anything above this would wrap into a negative stack after a reload.
     */
    private static final int MAX_COPIED_ARROWS = 127;

    /**
     * True when the caster was holding a paper bomb at spawn time. Such a clone goes off when a
     * killing blow pops it instead of just leaving a puff of smoke.
     */
    private boolean explosive;

    /** True when the caster wore a totem of undying in the Curios charm (amulet) slot at spawn. */
    private boolean curioTotem;

    /** Where a worker was put down; kept as a record of the summoning spot. */
    private BlockPos workerHome;

    /** What a worker was told to do, decided by the tool in the caster's main hand. */
    private WorkerJob workerJob = WorkerJob.FARM;

    /**
     * How much faster a worker's shift runs than a bare copy's, from the caster's stances. Server
     * only and cached for a second at a time by {@link com.sekwah.narutoaddon.util.WorkerHaste};
     * {@code 1.0} means no bonus.
     */
    private float workerHaste = 1.0f;

    /**
     * True for a copy the shadow shuriken left where its blade struck.
     *
     * <p>Such a copy is not the caster's escort: it is dropped a field away from them, often into
     * the middle of a crowd, and its whole point is the ground it landed on. It therefore does not
     * follow (and above all does not teleport to) its caster, and it goes looking for hostile
     * bodies on its own, see {@code CloneHuntHostileGoal}.</p>
     */
    private boolean hunter;

    /** A clone carries its own haul; 27 stacks is a player-sized bag, not a second chest. */
    private static final int MAX_BAG_STACKS = 27;

    /** The technique that makes the caster's supply chest reachable from a clone. */
    private static final ResourceLocation STORAGE_CHEST_ID =
            new ResourceLocation("narutoaddon", "storage_chest");

    /** Crops a worker has reaped and is carrying home, see {@link #collect(ItemStack)}. */
    private final List<ItemStack> bag = new ArrayList<>();

    /** Ticks the current tool swing stays visible; refreshed by every take. */
    private int workSwingTicks;

    /**
     * The technique that summoned this copy. Each clone version keeps its own presence gate: a
     * shadow clone blocks another shadow clone, but never a multi clone, a chibi or a shuriken
     * copy. Saved with the clone and deliberately not synced - only the server gate reads it.
     */
    private ResourceLocation sourceAbility;

    /**
     * Torches a worker still has to light the dark it works in, copied from its caster at summon
     * time. The stack in its off hand is only the visible part of this count - the rest is the same
     * trick the arrows use, a whole supply the caster keeps and the clone spends.
     */
    private int workerTorches;

    /**
     * Seed or plant the caster held at summon, choosing which crop a farmhand works. Empty means
     * the farmhand may harvest any crop; it is never used to plant barren farmland.
     */
    private ItemStack workerSeed = ItemStack.EMPTY;

    /**
     * Log/wood block the caster held at summon, choosing which tree a lumberjack may fell. Empty
     * means any log; only the item type is kept.
     */
    private ItemStack workerWood = ItemStack.EMPTY;

    /** Last AI state/detail reported through {@link WorkerTrace}; diagnostics only, never saved. */
    private final WorkerTrace.Data workerTraceData = new WorkerTrace.Data();

    /**
     * Short random trace ID shown in every {@code [CloneTrace]} line and kept in NBT, so one clone
     * can be grepped and followed even after it reloads with a different entity id.
     */
    private String traceId = newTraceId();

    public ShadowCloneEntity(EntityType<? extends ShadowCloneEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        // Clones only ever leave when their timer runs out, never because the player wandered off.
        this.setPersistenceRequired();
        // A copy that dives has to be able to steer in three dimensions; the default control never
        // touches yya, so a diving clone would only move horizontally.
        this.moveControl = new CloneMoveControl(this);
    }

    public ShadowCloneEntity(Level level, Player owner, int lifetime, boolean chibi) {
        this(level, owner, lifetime, chibi, false);
    }

    /**
     * @param meditating a clone that stays put and channels chakra back to its caster instead of
     *                   fighting, see {@code ShadowCloneJutsuAbility.CHAKRA_MEDITATION_SETTINGS}.
     */
    public ShadowCloneEntity(Level level, Player owner, int lifetime, boolean chibi, boolean meditating) {
        this(NarutoEntities.SHADOW_CLONE.get(), level);
        this.setOwner(owner);
        this.setLifetime(lifetime);
        this.setChibi(chibi);
        this.setMeditating(meditating);
        // The stance is stamped now rather than on the first aura beat: a clone summoned inside a
        // cloak or under the gates should not stand there plain for a third of a second.
        owner.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .ifPresent(data -> this.setAuraCode(ModeAura.codeOf(data)));
        if (meditating) {
            // Hands meet in a seal, there is nothing to hold and nothing to copy.
            this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            this.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        } else {
            this.copyEquipment(owner);
            this.copyAmmo(owner);
            this.copyKunai(owner);
            this.copyEffects(owner);
            // A totem worn in Curios' charm (amulet) slot counts the same as one held in hand: the
            // copy gets its own single save and the caster keeps the worn charm.
            this.curioTotem = com.sekwah.narutoaddon.compat.CuriosCompat.hasInSlot(owner, "charm",
                    Items.TOTEM_OF_UNDYING);
            this.explosive = isHoldingPaperBomb(owner);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 1.0d)
                .add(Attributes.MOVEMENT_SPEED, 0.3d)
                .add(Attributes.ATTACK_DAMAGE, 2.0d)
                // Same base as a player's hand: CloneModes adds the caster's shared mode bonus on
                // top, so a copy swings at the same rate as the body it was made from.
                .add(Attributes.ATTACK_SPEED, 4.0d)
                .add(Attributes.FOLLOW_RANGE, 40.0d);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_OWNER, Optional.empty());
        this.entityData.define(DATA_OWNER_NAME, "");
        this.entityData.define(DATA_CHIBI, false);
        this.entityData.define(DATA_MEDITATING, false);
        this.entityData.define(DATA_SENIN_MEDITATION, false);
        this.entityData.define(DATA_WORKER, false);
        this.entityData.define(DATA_WATER_WALKING, false);
        this.entityData.define(DATA_LAVA_WALKING, false);
        this.entityData.define(DATA_FISHING, false);
        this.entityData.define(DATA_FISHING_POS, BlockPos.ZERO);
        this.entityData.define(DATA_WORK_SWING, false);
        this.entityData.define(DATA_AURA, ModeAura.NONE);
        this.entityData.define(DATA_LIFETIME_LEFT, DEFAULT_LIFETIME);
        this.entityData.define(DATA_ILLUSION, false);
        this.entityData.define(DATA_DECOY, false);
        this.entityData.define(DATA_SIZE_SCALE, 1.0f);
    }

    /** Which {@code ModeAura} shell this clone should wear, 0 for none. See {@link #DATA_AURA}. */
    public int getAuraCode() {
        return this.entityData.get(DATA_AURA);
    }

    public void setAuraCode(int code) {
        this.entityData.set(DATA_AURA, code);
    }

    public boolean isIllusion() {
        return this.entityData.get(DATA_ILLUSION);
    }

    public void setIllusion(boolean illusion) {
        this.entityData.set(DATA_ILLUSION, illusion);
    }

    public boolean isDecoy() {
        return this.entityData.get(DATA_DECOY);
    }

    public float getCloneSizeScale() {
        return this.entityData.get(DATA_SIZE_SCALE);
    }

    /** Applies a visual/hitbox body scale for the Dharma-eye size shift. */
    public void setCloneSizeScale(float scale) {
        float clamped = Math.max(0.4f, Math.min(5.0f, scale));
        if (this.getCloneSizeScale() == clamped) {
            return;
        }
        this.entityData.set(DATA_SIZE_SCALE, clamped);
        this.refreshDimensions();
    }

    public void setDecoy(boolean decoy) {
        this.entityData.set(DATA_DECOY, decoy);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new CloneFloatGoal(this));
        // Above every other goal on purpose. Vanilla only lets a goal take the movement flag from a
        // running goal that has a strictly worse priority number, so a loot goal further down would
        // never get a turn: a clone is working, following or fighting nearly all the time, and it
        // would walk straight past anything lying on the ground. This way even a clone in the middle
        // of a fight breaks off to fetch what it sees, then goes back to what it was doing.
        this.goalSelector.addGoal(0, new ClonePickupLootGoal(this));
        // A copy that has run its own chakra pool low stops for a short Chakra Charge pause before
        // going back to work or the fight; it cannot interrupt loot pickup at the same priority.
        this.goalSelector.addGoal(0, new CloneChakraChargeGoal(this));
        // A worker clone works instead of fighting or following, and which shift it works depends
        // on the tool it was summoned with. Each goal refuses every other job (and every other kind
        // of clone), so only the matching one ever runs.
        this.goalSelector.addGoal(1, new WorkerHarvestGoal(this));
        this.goalSelector.addGoal(1, new WorkerMineGoal(this));
        this.goalSelector.addGoal(1, new WorkerChopGoal(this));
        this.goalSelector.addGoal(1, new WorkerHuntGoal(this));
        this.goalSelector.addGoal(1, new WorkerGuardGoal(this));
        // A worker lights its own way when it works in the dark. The goal holds no flags, so it runs
        // alongside whatever shift is going on rather than competing for movement.
        this.goalSelector.addGoal(1, new WorkerTorchGoal(this));
        // The fishing shift is its own loop: find water, stand on the shore, cast.
        this.goalSelector.addGoal(1, new WorkerFishGoal(this));
        // Both weapon goals are always registered and decide for themselves whether they apply, so
        // a clone that is handed a bow later (or loses one) does not need its goals rebuilt. The
        // ranged goal sits above melee and only runs while the target is outside the melee switch.
        // Kunai have their own no-flag thrower so they never take the movement flags away from
        // melee the way the old combined ranged goal did.
        this.goalSelector.addGoal(1, new CloneRangedAttackGoal(this, 1.15d, 20, 20.0f));
        this.goalSelector.addGoal(2, new CloneKunaiGoal(this));
        // Combat comes before following, like it did in the 1.7.10 mod: a clone with a target
        // chases it instead of staying glued to its caster. The custom melee goal knows about
        // weapon reach, attack speed, flanking and hit-and-run roles.
        this.goalSelector.addGoal(2, new CloneMeleeAttackGoal(this, 1.25d));
        this.goalSelector.addGoal(3, new CloneUseShieldGoal(this));
        // A copy parries with the caster's own training: the goal asks quietly, once the enemy is in
        // reach, and the parry itself refuses for a caster who never learned the move.
        this.goalSelector.addGoal(3, new CloneBladeGuardGoal(this));
        this.goalSelector.addGoal(4, new CloneFollowOwnerGoal(this, 1.1d, 10.0f, 2.0f, 20.0f));
        this.goalSelector.addGoal(6, new OpenDoorGoal(this, true));
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0d));
        this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0f));
        this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));

        // Targets are reactive, the same as the 1.7.10 clone: a clone fights what hit its caster,
        // what its caster hit, or whatever hit the clone itself. On top of that it steps in front of
        // a mob that is already hunting its caster, so the caster does not have to take the first hit
        // while their clones stand and watch. It still never picks a fight on its own, so it will not
        // run off to beat on a piglin the caster was peacefully trading with.
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        // A posted guard looks for hostile mobs around its post on its own.
        this.targetSelector.addGoal(2, new CloneGuardHostileGoal(this));
        // First of the look-around goals: a mob that has already marked this clone gets answered
        // before the fight costs the clone its one point of health.
        this.targetSelector.addGoal(2, new CloneDefendSelfGoal(this));
        this.targetSelector.addGoal(2, new CloneDefendOwnerGoal(this));
        this.targetSelector.addGoal(3, new CloneOwnerHurtByTargetGoal(this));
        this.targetSelector.addGoal(4, new CloneOwnerHurtTargetGoal(this));
        // Last of the target goals, and only ever used by a copy of the shadow shuriken: it is the
        // only one that goes looking for a fight instead of answering one.
        this.targetSelector.addGoal(5, new CloneHuntHostileGoal(this));
    }

    /**
     * Applies the per-technique stats. Damage and speed differ between the normal, chibi and multi
     * clone versions, but an entity type only gets one attribute supplier.
     *
     * <p>Health is deliberately not one of them: a shadow clone always pops in a single hit, the
     * same as the 1.7.10 version which gave every clone one point of health.</p>
     */
    public void applyVariantAttributes(double attackDamage, double movementSpeed) {
        this.setAttributeValue(Attributes.ATTACK_DAMAGE, attackDamage);
        this.setAttributeValue(Attributes.MOVEMENT_SPEED, movementSpeed);
    }

    private void setAttributeValue(Attribute attribute, double value) {
        AttributeInstance instance = this.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    private void copyEquipment(Player owner) {
        for (EquipmentSlot slot : COPIED_SLOTS) {
            ItemStack stack = owner.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                ItemStack copy = stack.copy();
                // A clone copies the fact of holding a totem, not the whole stack: a creative
                // caster with 64 totems must not turn every copy into a body that survives 64
                // lethal blows. One save is what the handbook promises and what the vanilla
                // animation shows.
                if (copy.is(Items.TOTEM_OF_UNDYING)) {
                    copy.setCount(1);
                }
                this.setItemSlot(slot, copy);
            }
            // Nothing may drop if the clone is somehow killed the normal way.
            this.setDropChance(slot, 0.0f);
        }
    }

    /**
     * Copies the caster's arrows: the same arrow type (so tipped and spectral arrows keep their
     * effects) and the same amount, so a clone runs out at the same pace its caster would.
     *
     * <p>The arrows are a copy, the caster keeps theirs. Only the first arrow stack decides the
     * type, the rest only add to the count.</p>
     */
    private void copyAmmo(Player owner) {
        ItemStack arrows = ItemStack.EMPTY;
        int total = 0;
        for (int slot = 0; slot < owner.getInventory().getContainerSize(); slot++) {
            ItemStack stack = owner.getInventory().getItem(slot);
            if (isAmmo(stack)) {
                if (arrows.isEmpty()) {
                    arrows = stack.copy();
                }
                total += stack.getCount();
            }
        }
        // A quiver keeps its arrows inside the item, not as a loose stack, and it may be worn in a
        // Curios slot rather than carried. The same copy rule applies: the clone gets a copy of the
        // quiver's arrows once, and the caster keeps their own.
        ItemStack quiverArrow = com.sekwah.narutoaddon.compat.QuiverCompat.firstArrow(owner);
        int quiverCount = com.sekwah.narutoaddon.compat.QuiverCompat.countArrows(owner);
        if (!quiverArrow.isEmpty() && quiverCount > 0) {
            if (arrows.isEmpty()) {
                arrows = quiverArrow;
            }
            total += quiverCount;
        }
        if (!arrows.isEmpty() && total > 0) {
            // A quiver is a plain stack carried in the clone's data, and stacks are written with a
            // byte-sized count. Summing nine stacks of arrows can pass 127, which would wrap at the
            // next save and leave the clone with no arrows at all, so the copy is capped at what a
            // stack can actually hold on disk.
            arrows.setCount(Math.min(total, MAX_COPIED_ARROWS));
            this.ammo = arrows;
        }
    }

    /**
     * Copies the caster's kunai, including those worn in the Curios slots. Like the copied quiver,
     * this is a copy: the caster keeps every knife, and the clone spends from its own pouch, so a
     * copy that has thrown its last kunai cannot keep drawing from the caster's belt.
     */
    private void copyKunai(Player owner) {
        int total = 0;
        for (ItemStack stack : owner.getInventory().items) {
            if (isKunai(stack)) {
                total += stack.getCount();
            }
        }
        for (ItemStack stack : owner.getInventory().offhand) {
            if (isKunai(stack)) {
                total += stack.getCount();
            }
        }
        total += com.sekwah.narutoaddon.compat.CuriosCompat.count(owner,
                com.sekwah.narutoaddon.item.NarutoItems.KUNAI.get());
        if (total > 0) {
            this.kunaiAmmo = new ItemStack(com.sekwah.narutoaddon.item.NarutoItems.KUNAI.get(),
                    Math.min(total, MAX_COPIED_KUNAI));
        }
    }

    private static boolean isKunai(ItemStack stack) {
        return !stack.isEmpty() && stack.is(com.sekwah.narutoaddon.item.NarutoItems.KUNAI.get());
    }

    /**
     * What counts as a quiver. The vanilla tag is what modded arrows register themselves in; the
     * class check keeps the handful of arrow-like items that only extend the vanilla type.
     */
    private static boolean isAmmo(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(ItemTags.ARROWS) || stack.getItem() instanceof ArrowItem);
    }

    /**
     * Refills the copied quiver from the caster's inventory when it is empty. A clone can be handed
     * a bow after it was summoned (it copies its caster's hands at spawn only), and without this the
     * copy would keep swinging that bow as a club because it has nothing to shoot.
     */
    private boolean ammoOrRefresh() {
        if (this.hasAmmo()) {
            return true;
        }
        if (this.ammoRefreshed) {
            // One top-up only: a clone that keeps pulling from the caster's stock would never run
            // out of chakra and never pop, which is not how the technique works.
            return false;
        }
        if (this.tickCount % 20 == 0) {
            Player owner = this.getOwner();
            if (owner != null && owner.level() == this.level()) {
                this.copyAmmo(owner);
                this.ammoRefreshed = true;
            }
        }
        return this.hasAmmo();
    }

    /**
     * Copies what the caster is currently running that is worth having: a stance's boons, a potion
     * they drank. Drawbacks are left behind - a clone is meant to mirror what the caster switched
     * on, not to inherit the poison - which is also the rule the slower handover follows.
     */
    private void copyEffects(Player owner) {
        for (MobEffectInstance effect : owner.getActiveEffects()) {
            if (!effect.getEffect().isBeneficial()) {
                continue;
            }
            this.addEffect(new MobEffectInstance(effect));
            CloneModes.markBorrowed(this, effect);
        }
    }

    /**
     * A paper bomb in either hand at spawn time is all it takes to make a clone go off when it pops.
     */
    private static boolean isHoldingPaperBomb(Player owner) {
        Item paperBomb = NarutoBlocks.ITEM_PAPER_BOMB.get();
        return owner.getMainHandItem().is(paperBomb) || owner.getOffhandItem().is(paperBomb);
    }

    /**
     * Fires whatever ranged weapon the clone borrowed from its caster, the same way the mob that
     * normally carries that weapon would.
     *
     * <p>A bow and a crossbow spend the arrows the clone copied from its caster, and when the last
     * one leaves the weapon the clone has used up its chakra and pops. A trident is simply hurled,
     * like a drowned does, and is not consumed.</p>
     */
    @Override
    public void performRangedAttack(LivingEntity target, float velocity) {
        InteractionHand hand = this.getRangedWeaponHand();
        if (hand == null) {
            return;
        }
        ItemStack weapon = this.getItemInHand(hand);

        if (weapon.getItem() instanceof CrossbowItem) {
            this.shootCrossbow(hand, weapon, velocity);
        } else if (weapon.getItem() instanceof TridentItem || weapon.is(Tags.Items.TOOLS_TRIDENTS)) {
            // A modded trident that only registers itself in the forge tag (and not as a
            // TridentItem) is still thrown like one instead of making the clone shoot arrows with it.
            this.throwTrident(target, weapon);
        } else {
            this.shootArrow(target, weapon, velocity);
        }
    }

    /**
     * Loose a copied arrow, exactly like a player would with the bow the clone is holding: the arrow
     * keeps its type and the bow's enchantments (Power, Punch, Flame) apply.
     */
    private void shootArrow(LivingEntity target, ItemStack bow, float velocity) {
        if (!this.hasAmmo()) {
            return;
        }

        AbstractArrow arrow = ProjectileUtil.getMobArrow(this, this.ammo, velocity);
        if (bow.getItem() instanceof BowItem bowItem) {
            arrow = bowItem.customArrow(arrow);
        }

        double x = target.getX() - this.getX();
        double y = target.getY(0.3333333333333333d) - arrow.getY();
        double z = target.getZ() - this.getZ();
        double horizontal = Math.sqrt(x * x + z * z);
        arrow.shoot(x, y + horizontal * 0.2d, z, 1.6f,
                (float) (14 - this.level().getDifficulty().getId() * 4));
        this.playSound(SoundEvents.ARROW_SHOOT, 1.0f, 1.0f / (this.getRandom().nextFloat() * 0.4f + 0.8f));
        this.level().addFreshEntity(arrow);

        this.spendArrow();
    }

    /**
     * Fires the charged crossbow. Vanilla does all the work, it only asks the shooter for a
     * projectile - {@link #getProjectile} answers with the copied arrows, so the bolts really are
     * the caster's arrows and multishot and piercing still apply.
     */
    private void shootCrossbow(InteractionHand hand, ItemStack crossbow, float velocity) {
        // The bolt was already taken out of the copied quiver when vanilla loaded the crossbow
        // (CrossbowItem#releaseUsing -> tryLoadProjectiles -> split), so spending a second one here
        // made every shot cost two and the last bolt never leave the weapon at all.
        CrossbowItem.performShooting(this.level(), this, hand, crossbow, velocity,
                (float) (14 - this.level().getDifficulty().getId() * 4));
        this.playSound(SoundEvents.CROSSBOW_SHOOT, 1.0f, 1.0f / (this.getRandom().nextFloat() * 0.4f + 0.8f));

        if (!this.hasAmmo()) {
            // The quiver is what the copy is made of: with the last bolt gone it pops, exactly like
            // a bow clone.
            this.dispel();
        }
    }

    /**
     * Hurls the trident the way a drowned does. The trident is a weapon rather than ammunition, so
     * it is not spent and the clone can keep throwing it.
     *
     * <p>The thrown copy is only collectable in creative: it is chakra, not loot, and letting it be
     * picked up would turn clones into a trident farm.</p>
     */
    private void throwTrident(LivingEntity target, ItemStack trident) {
        ThrownTrident thrown = new ThrownTrident(this.level(), this, trident.copy());
        thrown.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        double x = target.getX() - this.getX();
        double y = target.getY(0.3333333333333333d) - thrown.getY();
        double z = target.getZ() - this.getZ();
        double horizontal = Math.sqrt(x * x + z * z);
        thrown.shoot(x, y + horizontal * 0.2d, z, 1.6f,
                (float) (14 - this.level().getDifficulty().getId() * 4));
        this.playSound(SoundEvents.TRIDENT_THROW, 1.0f, 1.0f);
        this.level().addFreshEntity(thrown);
    }

    /**
     * Spends one arrow, and pops the clone when the quiver is empty: a clone that could shoot
     * forever would never run out of chakra.
     */
    private void spendArrow() {
        this.ammo.shrink(1);
        if (!this.hasAmmo()) {
            this.dispel();
        }
    }

    /**
     * The projectiles a clone's ranged weapon is allowed to fire. Vanilla's crossbow asks its shooter
     * for these, which is how a clone's crossbow ends up loaded with the arrows its caster carried.
     */
    @Override
    public ItemStack getProjectile(ItemStack weapon) {
        if (!this.hasAmmo()) {
            return ItemStack.EMPTY;
        }
        // A modded weapon only accepts its own ammo: handing it a vanilla arrow it does not support
        // made it shoot nothing (or throw on its own projectile code).
        if (weapon.getItem() instanceof ProjectileWeaponItem projectileWeapon
                && !projectileWeapon.getAllSupportedProjectiles().test(this.ammo)) {
            return ItemStack.EMPTY;
        }
        return this.ammo;
    }

    public ItemStack getAmmo() {
        return this.ammo;
    }

    public boolean hasAmmo() {
        return !this.ammo.isEmpty() && this.ammo.getCount() > 0;
    }

    /** @return whether the copy still has a kunai of its own to throw. */
    public boolean hasThrowableKunai() {
        return !this.kunaiAmmo.isEmpty() && this.kunaiAmmo.getCount() > 0;
    }

    public int getThrowableKunaiCount() {
        return this.kunaiAmmo.isEmpty() ? 0 : this.kunaiAmmo.getCount();
    }

    /** Tops up the copy's copied quiver from the caster's supply chest; returns how many went in. */
    public int addCopiedAmmo(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        if (this.ammo.isEmpty()) {
            int moved = Math.min(MAX_COPIED_ARROWS, stack.getCount());
            this.ammo = stack.copy();
            this.ammo.setCount(moved);
            return moved;
        }
        if (!ItemStack.isSameItemSameTags(this.ammo, stack)) {
            return 0;
        }
        int moved = Math.min(MAX_COPIED_ARROWS - this.ammo.getCount(), stack.getCount());
        if (moved <= 0) {
            return 0;
        }
        this.ammo.grow(moved);
        return moved;
    }

    /** Tops up the copy's copied kunai pouch from the caster's supply chest. */
    public int addCopiedKunai(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(com.sekwah.narutoaddon.item.NarutoItems.KUNAI.get())) {
            return 0;
        }
        if (this.kunaiAmmo.isEmpty()) {
            int moved = Math.min(MAX_COPIED_KUNAI, stack.getCount());
            this.kunaiAmmo = stack.copy();
            this.kunaiAmmo.setCount(moved);
            return moved;
        }
        if (!ItemStack.isSameItemSameTags(this.kunaiAmmo, stack)) {
            return 0;
        }
        int moved = Math.min(MAX_COPIED_KUNAI - this.kunaiAmmo.getCount(), stack.getCount());
        if (moved <= 0) {
            return 0;
        }
        this.kunaiAmmo.grow(moved);
        return moved;
    }

    /**
     * Throws one copied kunai at the target. The blade is chakra-forged shadow steel, so it cannot be
     * picked up: the copy spends its pouch and nothing ends up on the ground as loot.
     */
    public void throwKunaiAt(LivingEntity target) {
        if (target == null || this.level().isClientSide || !this.hasThrowableKunai()) {
            return;
        }
        com.sekwah.narutoaddon.entity.projectile.KunaiEntity kunai =
                new com.sekwah.narutoaddon.entity.projectile.KunaiEntity(this.level(), this);
        kunai.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        // Lead a moving target a little: flight is fast, so a partial lead over the horizontal
        // travel time is enough to hit a strafing or fleeing mob without overshooting a walker.
        double rawX = target.getX() - this.getX();
        double rawZ = target.getZ() - this.getZ();
        double rawHorizontal = Math.sqrt(rawX * rawX + rawZ * rawZ);
        double lead = Math.min(1.2d, (rawHorizontal / 2.2d) * 0.45d);
        Vec3 velocity = target.getDeltaMovement();
        double aimX = target.getX() + velocity.x * lead;
        double aimY = target.getY(0.3333333333333333d) + velocity.y * lead * 0.5d;
        double aimZ = target.getZ() + velocity.z * lead;
        double x = aimX - this.getX();
        double y = aimY - kunai.getY();
        double z = aimZ - this.getZ();
        double horizontal = Math.sqrt(x * x + z * z);
        kunai.shoot(x, y + horizontal * 0.2d, z, 2.2f,
                (float) (14 - this.level().getDifficulty().getId() * 4));
        kunai.setBaseDamage(2.0d);
        this.level().addFreshEntity(kunai);
        this.playSound(SoundEvents.ARROW_SHOOT, 0.8f, 1.2f);
        this.kunaiAmmo.shrink(1);
    }

    /** True when Minato's kunai is in either of the clone's hands. */
    public boolean isHoldingMinatoKunai() {
        return this.getMainHandItem().is(
                com.sekwah.narutoaddon.item.NarutoItems.MINATO_KUNAI.get())
                || this.getOffhandItem().is(
                        com.sekwah.narutoaddon.item.NarutoItems.MINATO_KUNAI.get());
    }

    /**
     * Throws Minato's kunai the way its owner does: the blade stays in the clone's hand, any
     * earlier blade of this clone is removed, and the dealt damage sits in the item's 7..9 range.
     */
    public void throwMinatoKunaiAt(LivingEntity target) {
        if (target == null || this.level().isClientSide || !this.isHoldingMinatoKunai()) {
            return;
        }
        for (com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity old
                : this.level().getEntitiesOfClass(
                        com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity.class,
                        this.getBoundingBox().inflate(96.0d))) {
            if (old.getOwner() == this) {
                old.discard();
            }
        }
        com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity kunai =
                new com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity(this.level(), this);
        double rawX = target.getX() - this.getX();
        double rawZ = target.getZ() - this.getZ();
        double rawHorizontal = Math.sqrt(rawX * rawX + rawZ * rawZ);
        double lead = Math.min(1.4d, (rawHorizontal / 3.0d) * 0.45d);
        Vec3 velocity = target.getDeltaMovement();
        double aimX = target.getX() + velocity.x * lead;
        double aimY = target.getY(0.3333333333333333d) + velocity.y * lead * 0.5d;
        double aimZ = target.getZ() + velocity.z * lead;
        double x = aimX - this.getX();
        double y = aimY - kunai.getY();
        double z = aimZ - this.getZ();
        double horizontal = Math.sqrt(x * x + z * z);
        kunai.shoot(x, y + horizontal * 0.2d, z, 3.0f,
                (float) (14 - this.level().getDifficulty().getId() * 4));
        int rolled = 7 + this.level().random.nextInt(3);
        // AbstractArrow multiplies base damage by throw velocity; divide to keep the 7..9 range.
        kunai.setBaseDamage(rolled / 3.0d);
        kunai.pickup = AbstractArrow.Pickup.DISALLOWED;
        this.level().addFreshEntity(kunai);
        this.playSound(SoundEvents.ARROW_SHOOT, 1.0f, 1.0f);
    }

    /**
     * A planted Minato kunai that belongs to this clone and would bring it meaningfully closer to
     * its current target. Used to decide whether a teleport is worth rolling for.
     */
    public boolean hasStuckMinatoKunaiNearTarget() {
        if (this.level().isClientSide) {
            return false;
        }
        LivingEntity target = this.getTarget();
        if (target == null || !target.isAlive() || !this.canAttack(target)) {
            return false;
        }
        com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity stuck =
                this.findOwnStuckMinatoKunai();
        if (stuck == null) {
            return false;
        }
        if (this.distanceToSqr(stuck) < 9.0d) {
            return false;
        }
        return target.distanceToSqr(stuck) < this.distanceToSqr(target) - 4.0d;
    }

    /**
     * Teleports the clone onto its planted Minato kunai, mirroring a player's sneak-use. Returns
     * false when no own stuck blade is found.
     */
    public boolean teleportToOwnMinatoKunai() {
        if (this.level().isClientSide) {
            return false;
        }
        com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity stuck =
                this.findOwnStuckMinatoKunai();
        if (stuck == null) {
            return false;
        }
        double x = stuck.getX();
        double y = stuck.getY() + 1.0d;
        double z = stuck.getZ();
        this.teleportTo(x, y, z);
        this.setDeltaMovement(0.0d, 0.0d, 0.0d);
        this.fallDistance = 0.0f;
        this.getNavigation().stop();
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.PORTAL,
                    x, y, z, 32, 0.5d, 1.0d, 0.5d, 0.1d);
            serverLevel.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    x, y, z, 32, 0.5d, 1.0d, 0.5d, 0.1d);
        }
        this.level().playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity findOwnStuckMinatoKunai() {
        com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity found = null;
        double best = Double.MAX_VALUE;
        for (com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity kunai
                : this.level().getEntitiesOfClass(
                        com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity.class,
                        this.getBoundingBox().inflate(64.0d))) {
            if (kunai.getOwner() == this && kunai.isStuckInGround()) {
                double dist = this.distanceToSqr(kunai);
                if (dist < best) {
                    best = dist;
                    found = kunai;
                }
            }
        }
        return found;
    }

    /**
     * The hand holding the caster's ranged weapon (bow, crossbow or trident), or {@code null} when
     * the clone is not armed with one. The main hand wins, so a clone mirrors whichever of the two
     * weapons its caster was actually swinging.
     */
    public InteractionHand getRangedWeaponHand() {
        if (isRangedWeapon(this.getMainHandItem())) {
            return InteractionHand.MAIN_HAND;
        }
        return isRangedWeapon(this.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
    }

    private static boolean isRangedWeapon(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        // ProjectileWeaponItem is the vanilla base of both bows and crossbows, and modded bows are
        // overwhelmingly built on it. The forge tags catch the ones that are not (custom classes that
        // only register themselves as a bow/tool), and the use animation catches the rest.
        if (item instanceof ProjectileWeaponItem || item instanceof TridentItem) {
            return true;
        }
        if (stack.is(Tags.Items.TOOLS_BOWS) || stack.is(Tags.Items.TOOLS_CROSSBOWS)
                || stack.is(Tags.Items.TOOLS_TRIDENTS)) {
            return true;
        }
        UseAnim animation = stack.getUseAnimation();
        return animation == UseAnim.BOW || animation == UseAnim.CROSSBOW;
    }

    /**
     * True for the weapons that shoot arrows out of the caster's quiver. A trident is thrown rather
     * than loaded, so it never needs one.
     */
    public boolean weaponNeedsArrows(ItemStack weapon) {
        return !(weapon.getItem() instanceof TridentItem) && !weapon.is(Tags.Items.TOOLS_TRIDENTS);
    }

    /**
     * True when the copy holds a ranged weapon it can actually shoot right now: a bow or crossbow
     * with accepted arrows left, or a trident. A copy with no usable ranged weapon is free to fight
     * in melee and throw kunai through {@link CloneKunaiGoal}.
     */
    public boolean hasUsableRangedWeapon() {
        InteractionHand hand = this.getRangedWeaponHand();
        if (hand == null) {
            return false;
        }
        if (this.weaponNeedsArrows(this.getItemInHand(hand))) {
            if (!this.ammoOrRefresh()) {
                return false;
            }
            // A weapon only accepts its own ammunition. Handing a crossbow a stack its predicate
            // rejects leaves it charging forever, so this counts as "cannot shoot" and lets melee
            // take the flag instead.
            if (this.getProjectile(this.getItemInHand(hand)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * True while the clone should be shooting its ranged weapon: it has a usable bow, crossbow or
     * trident and the tactical brain says the target is outside the melee switch distance.
     * Kunai are not part of this answer; they are thrown by their own goal and limited separately.
     */
    public boolean wantsToShoot() {
        return !this.isHoldingMinatoKunai()
                && this.hasUsableRangedWeapon() && CloneCombatAI.wantsRangedCombat(this);
    }

    public boolean isUsingRangedWeapon() {
        return this.isUsingItem() && isRangedWeapon(this.getUseItem());
    }

    public boolean isUsingShield() {
        return this.isUsingItem() && this.getUseItem().getItem() instanceof ShieldItem;
    }

    /**
     * Whether the copy is walking liquids this tick, refreshed on the movement beat.
     *
     * <p>A battle clone is a copy of the body, so it crosses the same liquid the caster does, and
     * it crosses it on its own once {@code clonesWaterWalk} is on. The answer is cached once per
     * tick because {@link #canStandOnFluid(FluidState)} is asked by the collision, the travel code
     * and the pathfinder many times in one move. On the client it is read from {@link
     * #DATA_WATER_WALKING}: the owning player's toggle is not available there, and the server
     * already decided the answer.</p>
     */
    private boolean waterWalking;

    /**
     * Whether the copy is standing on lava this tick. Lava requires both of the caster's toggles
     * (Water Walking and the water hand), so it cannot reuse {@link #waterWalking}. Read from
     * {@link #DATA_LAVA_WALKING} on the client, written by the server in {@link #aiStep()}.
     */
    private boolean lavaWalking;

    /**
     * What the last {@code WATER} pathfinding malus was set to, so the override is written only
     * when the flag flips. {@link BlockPathTypes#WATER} is {@code 8.0f} by default, which is what
     * a clone had before this feature existed; {@code 0.0f} makes the pathfinder prefer the water
     * route while the film holds.
     */
    private boolean waterWalkMalusApplied;

    // ---------------------------------------------------------------------------------------------
    //  Diving: a fighting copy follows a target (or its caster) down into the water.
    // ---------------------------------------------------------------------------------------------

    /** How many ticks a dive may last without the copy surfacing before it is cut short. */
    private static final int DIVE_TIMEOUT_TICKS = 400;
    /** Ticks the copy stays surfaced after a forced surfacing before it may dive again. */
    private static final int DIVE_COOLDOWN_TICKS = 40;

    /** How long a forced climb may last before it gives up (under ice the surface never arrives). */
    private static final int SURFACE_TIMEOUT_TICKS = 200;
    /** How much upward movement a forced surfacing adds per tick (clamped so it does not rocket). */
    private static final double SURFACE_PUSH = 0.05d;
    private static final double SURFACE_PUSH_CAP = 0.3d;

    /** 3D navigation for swimming (real Y, only updates inside a liquid), mirroring Drowned. */
    private PathNavigation waterNavigation;
    /** The normal ground navigation; kept so diving can switch back and the copy can walk on land. */
    private PathNavigation groundNavigation;
    /** Whether this fighting copy is currently diving after a submerged target. */
    private boolean diving;
    /** Ticks spent in the current dive; reset whenever a new dive starts. */
    private int diveTicks;
    /**
     * Whether a cut-short dive is swimming straight up until it clears the water. While set, diving
     * is forbidden so a live underwater target cannot drag the copy back down.
     */
    private boolean surfacing;
    /** Ticks spent in the current forced climb. */
    private int surfaceTicks;
    /** Ticks left before the copy may dive again after a forced surfacing. */
    private int diveCooldownTicks;

    /**
     * Builds the two navigations Drowned keeps: a ground one (the default) and a 3D water one.
     *
     * <p>{@link WaterBoundPathNavigation} only updates its path while the mob is inside a liquid and
     * uses the real Y of each node, so it can swim up and down. It is useless on land ({@code moveTo}
     * returns null), which is exactly why the ground navigation is kept and restored whenever the
     * copy stops diving.</p>
     */
    @Override
    protected PathNavigation createNavigation(Level level) {
        GroundPathNavigation ground = new GroundPathNavigation(this, level);
        this.groundNavigation = ground;
        this.waterNavigation = new WaterBoundPathNavigation(this, level);
        return ground;
    }

    /**
     * Decides, once per tick, whether the copy should dive and switches between the two
     * navigations. Vanilla calls this from {@code Entity.tick()}, the same hook {@code Drowned} uses.
     */
    @Override
    public void updateSwimming() {
        if (this.level().isClientSide) {
            // The server decides the swimming flag and syncs it; recomputing here would fight it.
            return;
        }

        if (this.surfacing) {
            this.updateSurfacing();
            return;
        }

        if (this.diveCooldownTicks > 0) {
            this.diveCooldownTicks--;
        }

        LivingEntity anchor = this.getTarget() != null ? this.getTarget() : this.getOwner();
        boolean anchorInWater = anchor != null && anchor.getFluidHeight(FluidTags.WATER) > 0.05d;
        boolean selfInWater = this.getFluidHeight(FluidTags.WATER) > 0.0d;
        // Dive when the body it must reach is in the water below it. The old rule demanded a whole
        // block of clearance below the eyes, so a fish a little under the surface was never dived to
        // at all and the copy kept walking on the water above it.
        boolean anchorBelow = anchorInWater && (anchor.getY() < this.getY() - 0.35d
                || anchor.getEyeY() < this.getEyeY() - 0.35d);
        boolean canDive = !this.isWorker() && !this.isMeditating() && anchorBelow
                && this.diveCooldownTicks <= 0;

        // A target that left the water ends the dive; a still-submerged anchor keeps it going.
        if (this.diving && !anchorInWater) {
            this.beginSurfacing();
            return;
        }

        boolean desired = canDive
                // Keep diving while still submerged (even on the bottom) so the copy can swim
                // toward the target; only leave the water navigation once it has broken the surface.
                || (this.diving && selfInWater);

        if (this.diving && desired && selfInWater) {
            this.diveTicks++;
            if (this.diveTicks > DIVE_TIMEOUT_TICKS) {
                // Stuck too long: swim straight up instead of grinding against the bottom.
                this.beginSurfacing();
                return;
            }
        }

        if (desired != this.diving) {
            this.diving = desired;
            if (desired) {
                this.diveTicks = 0;
            }
            this.selectNavigation();
            this.getNavigation().stop();
        } else if (desired) {
            // Entering the water switches to the swimming navigation; walking to the shore does not,
            // because the water navigator cannot path on land.
            this.selectNavigation();
        }

        if (this.diving && selfInWater) {
            this.setSwimming(true);
        } else {
            super.updateSwimming();
        }
    }

    /**
     * Picks the navigator for the current state. The swimming navigator only updates its path while
     * the body is actually inside a liquid; on land it returns no path at all, so a copy walking to
     * the shore has to keep the ground one until it is in the water.
     */
    private void selectNavigation() {
        boolean swim = this.diving && this.getFluidHeight(FluidTags.WATER) > 0.0d;
        if (swim) {
            if (this.waterNavigation != null && this.navigation != this.waterNavigation) {
                this.navigation = this.waterNavigation;
            }
        } else if (this.groundNavigation != null && this.navigation != this.groundNavigation) {
            this.navigation = this.groundNavigation;
        }
    }

    /** @return whether the copy is deliberately swimming after something under the surface. */
    public boolean isDiving() {
        return this.diving;
    }

    /** @return whether a cut-short dive is climbing back to the surface. */
    public boolean isSurfacing() {
        return this.surfacing;
    }

    /** Leaves the water navigation and starts the forced climb to the surface. */
    private void beginSurfacing() {
        this.diving = false;
        this.surfacing = true;
        this.surfaceTicks = 0;
        this.diveTicks = 0;
        if (this.groundNavigation != null) {
            this.navigation = this.groundNavigation;
        }
        this.getNavigation().stop();
        this.setSwimming(true);
    }

    /**
     * Climbs out of the water after a cut-short dive. Diving is forbidden until the copy has broken
     * the surface ({@link #getFluidHeight} of water drops to zero), so a still-submerged target
     * cannot pull it back down mid-climb; a short cooldown then prevents an immediate re-dive.
     */
    private void updateSurfacing() {
        this.diving = false;
        boolean stillInWater = this.getFluidHeight(FluidTags.WATER) > 0.0d;
        if (!stillInWater) {
            this.surfacing = false;
            this.surfaceTicks = 0;
            this.diveCooldownTicks = DIVE_COOLDOWN_TICKS;
            this.setSwimming(false);
            super.updateSwimming();
            return;
        }
        // Ice or a roof over the water means "the surface" never arrives; without this cap the copy
        // would sit in the surfacing branch forever and never fight again.
        if (++this.surfaceTicks > SURFACE_TIMEOUT_TICKS) {
            this.surfacing = false;
            this.surfaceTicks = 0;
            this.diveCooldownTicks = DIVE_COOLDOWN_TICKS;
            this.setSwimming(false);
            super.updateSwimming();
            return;
        }
        Vec3 dm = this.getDeltaMovement();
        this.setDeltaMovement(dm.x,
                Mth.clamp(dm.y + SURFACE_PUSH, -SURFACE_PUSH_CAP, SURFACE_PUSH_CAP), dm.z);
        this.setSwimming(true);
        if (this.groundNavigation != null && this.navigation != this.groundNavigation) {
            this.navigation = this.groundNavigation;
            this.getNavigation().stop();
        }
    }

    @Override
    public void travel(Vec3 movement) {
        if (this.isControlledByLocalInstance() && this.isInWater() && this.diving) {
            // The Drowned pattern, only while the copy is deliberately diving: a short push, a
            // single move, then heavy drag. A copy that just fell in the water keeps vanilla
            // buoyancy, currents and Depth Strider.
            this.moveRelative(0.02f * this.getSpeed(), movement);
            this.move(MoverType.SELF, this.getDeltaMovement());
            this.setDeltaMovement(this.getDeltaMovement().scale(0.9d));
        } else {
            super.travel(movement);
        }
    }

    @Override
    public void aiStep() {
        if (this.level().isClientSide) {
            // Read before super: the same tick's travel and render must see the server's answer.
            this.waterWalking = this.entityData.get(DATA_WATER_WALKING);
            this.lavaWalking = this.entityData.get(DATA_LAVA_WALKING);
        } else {
            boolean desired = (this.casterWaterWalks() || NarutoConfig.clonesWaterWalk)
                    && !this.diving && !this.surfacing;
            if (desired != this.waterWalking) {
                this.waterWalking = desired;
                this.entityData.set(DATA_WATER_WALKING, desired);
            }
            this.applyWaterWalkPathfinding(desired);
            boolean lava = this.casterLavaWalks()
                    && !this.diving && !this.surfacing;
            if (lava != this.lavaWalking) {
                this.lavaWalking = lava;
                this.entityData.set(DATA_LAVA_WALKING, lava);
            }
        }
        super.aiStep();
    }

    /** Rewrites the {@code WATER} malus only when the flag changed, never every tick. */
    private void applyWaterWalkPathfinding(boolean walkingOnLiquid) {
        if (walkingOnLiquid == this.waterWalkMalusApplied) {
            return;
        }
        this.waterWalkMalusApplied = walkingOnLiquid;
        this.setPathfindingMalus(BlockPathTypes.WATER,
                walkingOnLiquid ? 0.0f : BlockPathTypes.WATER.getMalus());
    }

    /**
     * Keeps the water route preferred while the film holds.
     *
     * <p>{@link CloneFollowOwnerGoal} borrows the {@code WATER} malus for its own path and writes
     * the value it saved back on stop, so a plain one-time override in {@code aiStep} could be
     * undone mid-life. Reading the flag here makes the answer independent of goal order; when the
     * film is down the map value is returned untouched, which is the pre-feature behaviour.</p>
     */
    @Override
    public float getPathfindingMalus(BlockPathTypes type) {
        if ((this.waterWalking || this.diving) && type == BlockPathTypes.WATER) {
            return 0.0f;
        }
        if (this.lavaWalking && type == BlockPathTypes.LAVA) {
            return 0.0f;
        }
        return super.getPathfindingMalus(type);
    }

    /** @return whether the clone's caster is walking on water: Water Walking or the Tenseigan mode. */
    private boolean casterWaterWalks() {
        Player owner = this.getOwner();
        if (owner == null) {
            return false;
        }
        INinjaData data = owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return data != null && (WaterWalkAbility.isActive(data) || TenseiganAbility.isActive(data));
    }

    /**
     * @return whether the caster is walking on lava: the Tenseigan carries its own feet over both
     *     liquids, otherwise both halves of the water trick are needed (Water Walking puts the
     *     feet down, the water hand's film keeps the boots from catching).
     */
    private boolean casterLavaWalks() {
        Player owner = this.getOwner();
        if (owner == null) {
            return false;
        }
        INinjaData data = owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return data != null && (TenseiganAbility.isActive(data)
                || (WaterWalkAbility.isActive(data) && WaterHandAbility.isActive(data)));
    }

    /**
     * The copy walks the surface of water, and of lava only while its caster holds both halves.
     *
     * <p>Vanilla's {@code LiquidBlock} gives a full collision top to any body whose
     * {@code canStandOnFluid} answers yes, which is the same hook a strider uses. Returning true for
     * the liquid keeps the clone on the surface instead of swimming through it, and the pathfinder
     * reads the same answer, so a following clone takes the route rather than diving into it. Water
     * and lava are separate answers because the caster needs one toggle for water and two for
     * lava.</p>
     */
    @Override
    public boolean canStandOnFluid(FluidState fluid) {
        if (super.canStandOnFluid(fluid)) {
            return true;
        }
        if (fluid.is(FluidTags.WATER)) {
            return this.waterWalking;
        }
        return fluid.is(FluidTags.LAVA) && this.lavaWalking;
    }

    /** @return whether the copy is currently held on the surface of water (and powder snow). */
    public boolean isWaterWalking() {
        return this.waterWalking;
    }

    /**
     * The film keeps the copy from burning on the lava it is standing on.
     *
     * <p>Lava hurts every body whose bounding box touches it, and a body held on the surface still
     * clips the top of the block. The caster's Water Walking and water hand together put that fire
     * out, so the copy does the same instead of popping from the heat a moment after stepping onto
     * the lake.</p>
     */
    @Override
    public void lavaHurt() {
        if (this.lavaWalking) {
            this.clearFire();
            return;
        }
        super.lavaHurt();
    }

    /**
     * A body walking the surface is not swimming in it.
     *
     * <p>{@code FloatGoal} floats a mob on any liquid it is inside, which on lava means a clone
     * hopping the whole way across the lake. Reporting "not in the liquid" while the film holds the
     * copy says exactly what is happening and keeps the floating goal, the swim physics and the
     * current pushing out of it.</p>
     */
    @Override
    public boolean isInWater() {
        return !this.waterWalking && super.isInWater();
    }

    @Override
    public boolean isInLava() {
        return !this.lavaWalking && super.isInLava();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.spawnGuard > 0) {
            this.spawnGuard--;
        }
        if (this.level().isClientSide) {
            return;
        }
        // A shadow-hold holder stands still with no goals, no lifetime and no self-arts; its whole
        // upkeep lives in ShadowGrabEvents and ends with the hold.
        if (this.isShadowHolder()) {
            return;
        }
        if ((this.tickCount <= 1 || this.tickCount % 20 == 0)
                && this.level() instanceof ServerLevel serverLevel && serverLevel.getServer() != null
                && ShadowCloneIndex.get(serverLevel.getServer()).consumePendingDispel(this.getUUID())) {
            this.dispel();
            return;
        }
        if (this.tickCount % 20 == 0) {
            this.syncCloneIndex();
        }
        if (this.workSwingTicks > 0 && --this.workSwingTicks == 0) {
            this.entityData.set(DATA_WORK_SWING, false);
        }

        // A clone is a copy of the caster, so it carries the caster's open eye and the effects the
        // caster is running. Workers are copies too and follow the same modes (the gates, a cloak,
        // a sage's body); they only differ in what they do during the shift.
        if (this.tickCount % CloneModes.AURA_INTERVAL == 0) {
            CloneModes.shareAura(this);
        }
        if (this.tickCount % CloneModes.EFFECT_INTERVAL == 0) {
            CloneModes.shareEffects(this);
        }
        if (!this.isWorker()) {
            // The caster's defensive stances are worn by the copy too, as a small guard of its own:
            // without it a Susanoo on the real body left the clones popping in a single hit. The
            // same beat also keeps the copy's attributes, eye capacity and step in step with the
            // stances it is wearing.
            if (this.tickCount % CloneModes.GUARD_INTERVAL == 0) {
                CloneModes.maintainBody(this);
            }
            // The cloak's own arms, lent to the copy: the tail of the thin cloak, the sweep of the
            // tailed one, two arms of the settled one.
            CloneArms.tick(this);
        } else if (this.tickCount % com.sekwah.narutoaddon.util.WorkerHaste.UPDATE_INTERVAL == 0) {
            // A worker keeps to its shift, but the body it is a copy of is still under whatever the
            // caster is wearing: the gates, a cloak or Six Paths make it swing faster, and its speed
            // follows the caster's own. The same beat also hands it the stance's step height, so a
            // fast worker stops snagging on the lips its caster strides over.
            com.sekwah.narutoaddon.util.WorkerHaste.update(this);
        }
        // Every fighting copy and worker runs the same self-arts off its own chakra: it adapts its
        // body to fire, lava, water or snow, kai's off an illusion, and follows the caster's great
        // modes, medic node and emergency healing. A meditating copy is sitting still and is skipped.
        if (!this.isMeditating() && this.tickCount % CloneSelfArts.INTERVAL == 0) {
            CloneSelfArts.tick(this);
        }
        CloneExtendedArts.tick(this);
        if (!this.isMeditating() && this.tickCount % 1 == 0) {
            CloneTacticalPlanner.tick(this);
        }
        // Always keep the copy's head on its current fight target. Goals only set the look while
        // they are in the middle of their own logic, and vanilla clamps the head to +-75 degrees
        // of the travel direction, so a side-stepping or retreating clone looked away mid-fight.
        if (!this.isMeditating() && this.getTarget() != null && this.getTarget().isAlive()) {
            this.getLookControl().setLookAt(this.getTarget(), 30.0f, 30.0f);
        }

        if (!this.isWorker() && this.tickCount % 20 == 0) {
            this.regenerateResources();
        }

        if (this.getPersistentData().getBoolean("narutomod:item_collector_clone")) {
            // A collector clone stands still and vacuums dropped items into its own bag. The vacuum
            // is a direct pick-up, so the caster's "clones pick up loot" option has to gate it just
            // as it gates ClonePickupLootGoal; the clone itself may still stand there.
            if (NarutoConfig.clonesPickUpLoot && this.tickCount % 15 == 0) {
                this.collectNearbyItemsForOwner();
            }
            if (this.tickCount % 10 == 0 && this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.END_ROD,
                        this.getX(), this.getY() + 0.4d, this.getZ(), 4, 0.3d, 0.25d, 0.3d, 0.01d);
            }
        }

        if (this.isMeditating()) {
            // Keep the caster's link to this clone fresh, and its expiry honest, so a meditation
            // reaches as far as its mastery allows without anyone scanning the world for it.
            if (this.enforceMeditationLeash()) {
                return;
            }
            this.refreshMeditationLink();
        }

        if (this.tickCount == 1) {
            // The puff of smoke every clone appears in.
            this.playSound(NarutoSounds.SHADOW_CLONE_POOF.get(), 0.35f, this.isChibi() ? 1.3f : 1.0f);
            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.CLOUD, this.getX(),
                        this.getY() + this.getBbHeight() / 2.0d, this.getZ(),
                        12, 0.3d, 0.4d, 0.3d, 0.01d);
            }
        }

        int lifeLeft = this.remainingLifetimeTicks();
        if (lifeLeft <= 0) {
            this.dispel();
            return;
        }
        // Once a second is enough for a countdown read off a name tag, and it keeps the entity data
        // from becoming a per-tick packet for every clone on the field.
        if (this.tickCount % 20 == 0) {
            this.entityData.set(DATA_LIFETIME_LEFT, lifeLeft);
        }

        if (this.isMeditating() && this.tickCount % 4 == 0
                && this.level() instanceof ServerLevel serverLevel) {
            // A trickle of chakra, so it is obvious which clones are feeding the caster.
            serverLevel.sendParticles(ParticleTypes.ENCHANT, this.getX(),
                    this.getY() + 1.0d, this.getZ(),
                    3, 0.35d, 0.4d, 0.35d, 0.02d);
        }
    }

    /**
     * Pops the clone when its time runs out (or its quiver does): a puff of smoke and the classic
     * poof sound, then it is gone. A worker hands its bag straight over on the way out.
     */
    public void dispel() {
        this.pop();
    }

    /** Pops the clone: a puff of smoke, a worker's harvest handed to its caster, and it is gone. */
    private void pop() {
        WorkerTrace.event(this, "POP", "lifeLeftTicks=" + Math.max(0, this.remainingLifetimeTicks())
                + " bag=" + this.bag.size());
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CLOUD, this.getX(),
                    this.getY() + this.getBbHeight() / 2.0d, this.getZ(),
                    30, 0.4d, 0.5d, 0.4d, 0.02d);
            this.playSound(NarutoSounds.SHADOW_CLONE_POOF.get(), 0.6f, this.isChibi() ? 1.3f : 1.0f);
        }
        this.releaseLoot();
        if (!this.level().isClientSide) {
            CloneExtendedArts.onClonePop(this);
        }
        if (this.isMeditating()) {
            this.dropMeditationLink();
            this.startMeditationRest();
        }
        if (this.isShadowHolder()) {
            ShadowGrabAbility.releaseHolderTarget(this);
        }
        this.discard();
    }

    /** Whether this clone was left behind as a Shadow Imitation holder. */
    public boolean isShadowHolder() {
        return this.getPersistentData().getBoolean(ShadowGrabAbility.HOLDER_TAG);
    }

    /**
     * Clones are smoke and chakra, they never leave a body (or loot) behind.
     *
     * <p>A clone that was made out of a paper bomb takes the charge with it: the killing blow pops
     * it in a blast. Running out of chakra or of arrows is not a killing blow, so those clones go
     * quietly.</p>
     *
     * <p>A worker cut down hands its bag over the same way a timed out one does: at once, so it is
     * plain that every worker carries its own harvest.</p>
     *
     * <p>A clone that was holding a totem of undying in either hand, or whose caster wore one in the
     * Curios charm (amulet) slot when the copy was made, activates it the same way a player would:
     * the lethal blow is turned aside before it lands, the totem is consumed, and the clone is left
     * standing on one heart with regeneration, absorption and fire resistance. The totem does not
     * protect the clone from its caster: the summoner can always pop a clone by hand, regardless of
     * equipped totems. See {@code ShadowCloneEvents#onLethalDamage}.</p>
     */
    @Override
    public void die(DamageSource damageSource) {
        WorkerTrace.event(this, "DEFEATED", "source=" + damageSource.getMsgId());
        if (!this.level().isClientSide) {
            // A clone made while its caster held a splash or lingering potion throws that potion
            // where the clone falls: a one-shot splash or a standard lingering cloud.
            ItemStack deathPotion = com.sekwah.narutoaddon.util.MobArts.takeCloneDeathPotion(this);
            if (!deathPotion.isEmpty()) {
                com.sekwah.narutoaddon.util.MobArts.throwClonePotion(this.level(), this, deathPotion);
            }
        }
        if (this.explosive && !this.level().isClientSide) {
            this.explode();
        }
        if (!this.level().isClientSide) {
            com.sekwah.narutoaddon.util.CloneModes.onCloneDeath(this, damageSource);
            CloneExtendedArts.onCloneDeath(this, damageSource);
            com.sekwah.narutoaddon.events.ShadowCloneEvents.onCloneKilledByMob(this, damageSource);
        }
        this.pop();
    }

    /**
     * Spends a totem from the clone's hands (or the Curios charm totem copied at spawn) and pays out
     * its protection, vanilla style. The caller has already established that the blow would have
     * been lethal and that it did not come from the caster.
     *
     * @return true if a totem was spent, false if the clone was carrying none
     */
    public boolean useTotemOfUndying() {
        boolean spent = false;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = this.getItemInHand(hand);
            if (!stack.is(Items.TOTEM_OF_UNDYING)) {
                continue;
            }
            EquipmentSlot slot = hand == InteractionHand.MAIN_HAND
                    ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            stack.shrink(1);
            // Write the emptied slot back explicitly so the equipment tracker notices a change in
            // the same beat and the client drops the totem from the clone's hand.
            this.setItemSlot(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
            spent = true;
            break;
        }
        if (!spent) {
            if (!this.curioTotem) {
                return false;
            }
            this.curioTotem = false;
        }
        this.setHealth(1.0f);
        this.removeAllEffects();
        this.setRemainingFireTicks(0);
        this.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 900, 1));
        this.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
        this.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0));
        // The vanilla totem animation: byte 35 makes every client draw the totem particles and
        // play the chime, exactly as it does for a saved player.
        this.level().broadcastEntityEvent(this, (byte) 35);
        return true;
    }

    /** Whether this blow came from the caster who summoned the clone. */
    public boolean isFromCaster(DamageSource damageSource) {
        Entity source = damageSource.getEntity();
        return source instanceof Player caster
                && this.getOwnerUUID().map(uuid -> uuid.equals(caster.getUUID())).orElse(false);
    }

    /**
     * Keeps the clone whole for a moment after it appears. Techniques that drop a clone straight
     * into a fight (the shadow shuriken leaves a pair where its blade lands) call this so their
     * copies are not cut down before the smoke has cleared.
     *
     * <p>The grace is deliberately short and finite: it runs out on its own after the given number
     * of ticks, so a clone is never left untouchable.</p>
     *
     * @param ticks how long the guard lasts, counted from now
     */
    public void grantSpawnGuard(int ticks) {
        this.spawnGuard = Math.max(this.spawnGuard, ticks);
    }

    /**
     * A guarded clone ignores every blow for its first moments: the mob it just landed on, the wall
     * it spawned inside, a stray arrow. The caster's own hand always works - dismissing a clone is
     * a gesture, not an attack - and so does anything that bypasses invulnerability outright, so
     * {@code /kill} and the like still mean what they say.
     */
    @Override
    public boolean hurt(DamageSource damageSource, float amount) {
        if (this.spawnGuard > 0
                && !this.isCasterBlow(damageSource)
                && !damageSource.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        return super.hurt(damageSource, amount);
    }

    /**
     * The blast of an explosive clone. Like a paper bomb it hurts everything nearby, except that it
     * never breaks blocks: clones are too cheap for that. The caster and their other clones are
     * spared, see {@code ExplosionEvents}.
     */
    private void explode() {
        this.level().explode(this, this.getX(), this.getY(0.0625d), this.getZ(),
                NarutoConfig.paperbombExplosionRadius, Level.ExplosionInteraction.NONE);
    }

    public boolean isExplosive() {
        return this.explosive;
    }

    /**
     * Clones land like their caster: a drop up to {@link #SAFE_FALL_DISTANCE} is shrugged off rather
     * than taken on the chin, because these are chakra constructs with the ninja's own conditioning,
     * not clumsy mobs. Past that the fall simply wins - the clone has no stamina left to soften it
     * and pops on the ground, exactly as if it had been struck down.
     */
    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        if (fallDistance <= SAFE_FALL_DISTANCE) {
            return false;
        }
        return super.causeFallDamage(fallDistance, multiplier, source);
    }

    /**
     * Clones of the same caster do not fight each other, and neither do they attack their caster.
     *
     * <p>Note that this deliberately does not fall back to {@code super}, which would consider any
     * mob with the same mob type an ally and stop clones from fighting creepers. It also only
     * affects targeting: the caster can still walk up to a clone and pop it with a single hit, the
     * same as in the 1.7.10 mod.</p>
     */
    @Override
    public boolean isAlliedTo(Entity entity) {
        if (entity == this || this.isOwnedBy(entity)) {
            return true;
        }
        if (entity instanceof ShadowCloneEntity other) {
            return this.getOwnerUUID().equals(other.getOwnerUUID())
                    || Friends.areFriends(this.getOwner(), other.getOwner());
        }
        if (entity instanceof Player) {
            // A caster's friends are the caster's side: clone bodies and clone sights spare them.
            return Friends.areFriends(this.getOwner(), entity);
        }
        return false;
    }

    public boolean isOwnedBy(Entity entity) {
        return entity instanceof Player player && this.getOwnerUUID()
                .filter(uuid -> uuid.equals(player.getUUID()))
                .isPresent();
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    /**
     * A clone never blocks its own caster. It copies the caster's offhand, so most clones carry the
     * same shield the caster does, and {@code CloneUseShieldGoal} keeps it up for as long as the
     * clone is fighting anything. Without this, a caster walking up to a clone in the middle of a
     * fight would find every swing eaten by the shield the clone borrowed from them - and a clone
     * that blocks takes no damage, so it would not pop either. Everything else (a zombie, another
     * player, a stray arrow) still has to get through the shield the normal way.
     */
    @Override
    public boolean isDamageSourceBlocked(DamageSource damageSource) {
        return !this.isCasterBlow(damageSource) && super.isDamageSourceBlocked(damageSource);
    }

    /** Whether this damage is the caster's own hand (or what they are holding) landing on the clone. */
    private boolean isCasterBlow(DamageSource damageSource) {
        Entity attacker = damageSource.getEntity();
        Entity direct = damageSource.getDirectEntity();
        return this.isOwnedBy(attacker) || this.isOwnedBy(direct);
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSource) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PLAYER_DEATH;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        EntityDimensions dimensions = this.isChibi() ? CHIBI_DIMENSIONS : super.getDimensions(pose);
        float scale = this.getCloneSizeScale();
        return scale == 1.0f ? dimensions : dimensions.scale(scale);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        if (DATA_CHIBI.equals(key) || DATA_SIZE_SCALE.equals(key)) {
            this.refreshDimensions();
        }
        super.onSyncedDataUpdated(key);
    }

    public Optional<UUID> getOwnerUUID() {
        return this.entityData.get(DATA_OWNER);
    }

    public String getOwnerName() {
        return this.entityData.get(DATA_OWNER_NAME);
    }

    public void setOwner(Player owner) {
        this.entityData.set(DATA_OWNER, Optional.of(owner.getUUID()));
        this.entityData.set(DATA_OWNER_NAME, owner.getGameProfile().getName());
        this.seedResources(owner);
    }

    /** Chakra a clone starts with: half of the caster's pool, spent by the clone itself. */
    public static final String CHAKRA_TAG = "narutoaddon:clone_chakra";

    /** Stamina a clone starts with, the same share of the caster's own. */
    public static final String STAMINA_TAG = "narutoaddon:clone_stamina";

    public static final String MAX_CHAKRA_TAG = "narutoaddon:clone_max_chakra";
    public static final String MAX_STAMINA_TAG = "narutoaddon:clone_max_stamina";

    /** The share of the caster's pools a copy carries: half, as the technique is taught. */
    public static final float RESOURCE_SHARE = 0.5f;

    /** How much of each pool comes back per second, as a fraction of the copy's own maximum. */
    private static final float RESOURCE_REGEN_SHARE = 0.01f;

    /**
     * Fills the copy's own pools from the caster's maxima. Called when the owner is bound, which
     * happens in the constructor for a normal summon and in {@link #setOwner} for the variants
     * built from an entity type.
     */
    private void seedResources(Player owner) {
        owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            CompoundTag tag = this.getPersistentData();
            float chakra = Math.max(1.0f, data.getMaxChakra() * RESOURCE_SHARE);
            float stamina = Math.max(1.0f, data.getMaxStamina() * RESOURCE_SHARE);
            tag.putFloat(MAX_CHAKRA_TAG, chakra);
            tag.putFloat(CHAKRA_TAG, chakra);
            tag.putFloat(MAX_STAMINA_TAG, stamina);
            tag.putFloat(STAMINA_TAG, stamina);
        });
    }

    private void ensureResources() {
        if (this.getPersistentData().contains(MAX_CHAKRA_TAG)) {
            return;
        }
        Player owner = this.getOwner();
        if (owner != null) {
            this.seedResources(owner);
        }
    }

    public float getCloneChakra() {
        this.ensureResources();
        return this.getPersistentData().getFloat(CHAKRA_TAG);
    }

    public float getMaxCloneChakra() {
        this.ensureResources();
        return this.getPersistentData().getFloat(MAX_CHAKRA_TAG);
    }

    public float getCloneStamina() {
        this.ensureResources();
        return this.getPersistentData().getFloat(STAMINA_TAG);
    }

    public float getMaxCloneStamina() {
        this.ensureResources();
        return this.getPersistentData().getFloat(MAX_STAMINA_TAG);
    }

    /** Takes chakra from the copy's own pool. @return whether it could pay. */
    public boolean useCloneChakra(float amount) {
        if (amount <= 0f) {
            return true;
        }
        float have = this.getCloneChakra();
        if (have < amount) {
            return false;
        }
        this.getPersistentData().putFloat(CHAKRA_TAG, have - amount);
        return true;
    }

    /**
     * Pours chakra into the copy's own pool, up to its maximum. This is what the divided cloak feeds
     * a clone: a copy is on the caster's side and spends chakra of its own, so a cloak that only
     * shared with other players left the most common ally standing next to the caster dry.
     *
     * @return how much actually went in, so the caller can take exactly that from the caster
     */
    public float addCloneChakra(float amount) {
        if (amount <= 0f) {
            return 0.0f;
        }
        this.ensureResources();
        CompoundTag tag = this.getPersistentData();
        float have = this.getCloneChakra();
        float moved = Math.min(amount, Math.max(0.0f, this.getMaxCloneChakra() - have));
        if (moved <= 0.0f) {
            return 0.0f;
        }
        tag.putFloat(CHAKRA_TAG, have + moved);
        return moved;
    }

    /** Takes stamina from the copy's own pool. @return whether it could pay. */
    public boolean useCloneStamina(float amount) {
        if (amount <= 0f) {
            return true;
        }
        float have = this.getCloneStamina();
        if (have < amount) {
            return false;
        }
        this.getPersistentData().putFloat(STAMINA_TAG, have - amount);
        return true;
    }

    /** A slow trickle back into both pools, so a long fight does not leave the copy dry forever. */
    private void regenerateResources() {
        this.ensureResources();
        CompoundTag tag = this.getPersistentData();
        if (!tag.contains(MAX_CHAKRA_TAG)) {
            return;
        }
        tag.putFloat(CHAKRA_TAG, Math.min(tag.getFloat(MAX_CHAKRA_TAG),
                tag.getFloat(CHAKRA_TAG) + tag.getFloat(MAX_CHAKRA_TAG) * RESOURCE_REGEN_SHARE));
        tag.putFloat(STAMINA_TAG, Math.min(tag.getFloat(MAX_STAMINA_TAG),
                tag.getFloat(STAMINA_TAG) + tag.getFloat(MAX_STAMINA_TAG) * RESOURCE_REGEN_SHARE));
    }

    /**
     * Server side only, the client resolves the owner through the player list when rendering.
     */
    public Player getOwner() {
        if (this.level().isClientSide) {
            return null;
        }
        MinecraftServer server = this.level().getServer();
        return this.getOwnerUUID()
                .map(uuid -> server == null ? null : server.getPlayerList().getPlayer(uuid))
                .orElse(null);
    }

    /**
     * Hands experience earned by the clone's own work to its caster.
     *
     * <p>Vanilla pays experience to the player who did the job: an angler gets 1-6 points with each
     * retrieve, a miner gets the ore's own drop. A clone is not a player, and it is usually nowhere
     * near the caster, so experience orbs left at the spot were simply lost. The workers pay the
     * same amounts straight to the owner, the way {@code KillCreditEvents} already pays for their
     * kills.</p>
     *
     * @return the amount actually paid, or 0 when the caster is offline or the amount is nothing.
     */
    public int giveOwnerExperience(int amount) {
        if (amount <= 0) {
            return 0;
        }
        Player owner = this.getOwner();
        if (owner == null) {
            return 0;
        }
        owner.giveExperiencePoints(amount);
        return amount;
    }

    public boolean isChibi() {
        return this.entityData.get(DATA_CHIBI);
    }

    public void setChibi(boolean chibi) {
        this.entityData.set(DATA_CHIBI, chibi);
        this.refreshDimensions();
    }

    /** The tactical role assigned at summon, persisted with the entity. */
    public CloneCombatAI.Role getCombatRole() {
        return this.combatRole;
    }

    public void setCombatRole(CloneCombatAI.Role role) {
        this.combatRole = role == null ? CloneCombatAI.Role.DUELIST : role;
    }

    /** Role for old saves or clones created outside a combo technique. */
    private CloneCombatAI.Role deriveCombatRole() {
        if (this.hunter) {
            return CloneCombatAI.Role.HUNTER;
        }
        if (this.isChibi()) {
            return CloneCombatAI.Role.CHIBI;
        }
        if (this.sourceAbility != null && "multi_shadow_clone".equals(this.sourceAbility.getPath())) {
            return this.getRandom().nextBoolean()
                    ? CloneCombatAI.Role.VANGUARD : CloneCombatAI.Role.SKIRMISHER;
        }
        return CloneCombatAI.Role.DUELIST;
    }

    /**
     * A meditating clone sits still and hands chakra back to its caster instead of fighting.
     */
    public boolean isMeditating() {
        return this.entityData.get(DATA_MEDITATING);
    }

    public void setMeditating(boolean meditating) {
        this.entityData.set(DATA_MEDITATING, meditating);
        if (!meditating) {
            this.setSeninMeditating(false);
        }
    }

    /**
     * Whether this meditating clone draws nature energy instead of chakra. Only meaningful while
     * {@link #isMeditating()}; a clone that sits down for the sage pool gathers at
     * {@code SenjutsuChargingAbility}'s rate and levels that technique.
     */
    public boolean isSeninMeditating() {
        return this.entityData.get(DATA_SENIN_MEDITATION);
    }

    public void setSeninMeditating(boolean senin) {
        this.entityData.set(DATA_SENIN_MEDITATION, senin);
    }

    /**
     * Sets how long this clone lives, counted from now on the world clock. Anchoring the deadline
     * rather than a bare counter is what keeps copies of one summon together: see
     * {@link #expiresAtGameTime}.
     */
    public void setLifetime(int lifetime) {
        this.lifetime = Math.max(0, lifetime);
        this.expiresAtGameTime = this.level() == null ? -1L
                : this.level().getGameTime() + this.lifetime;
        this.entityData.set(DATA_LIFETIME_LEFT, this.lifetime);
    }

    /**
     * Updates only the synced countdown shown on the name tag, leaving the clone's own expiry clock
     * untouched. Used by a shadow-hold holder, whose real remaining time is its chakra divided by
     * the upkeep of the body it is holding rather than a fixed lifetime.
     */
    public void setSyncedLifetimeLeft(int ticks) {
        this.entityData.set(DATA_LIFETIME_LEFT, Math.max(0, ticks));
    }

    /**
     * @return ticks of life left on the world clock. A copy outside an entity-ticking chunk does not
     *     age by its own tick counter, but this number keeps falling, so it pops as soon as it is
     *     ticked again instead of outliving its squad by minutes.
     */
    public int remainingLifetimeTicks() {
        if (this.expiresAtGameTime <= 0L || this.level() == null) {
            // No deadline to read (a copy built without a level): fall back to the stored count.
            return this.lifetime;
        }
        return (int) Math.max(0L, this.expiresAtGameTime - this.level().getGameTime());
    }

    /** @return whether the world clock has reached this copy's deadline, ticked or not. */
    public boolean isExpiredByClock() {
        return this.remainingLifetimeTicks() <= 0;
    }

    /** @return how many ticks this copy still has, as last synced to the viewers. */
    public int getLifetimeLeftTicks() {
        return this.entityData.get(DATA_LIFETIME_LEFT);
    }

    /** The technique that summoned this copy, or null for a clone made outside a combo technique. */
    public ResourceLocation getSourceAbility() {
        return this.sourceAbility;
    }

    public void setSourceAbility(ResourceLocation sourceAbility) {
        this.sourceAbility = sourceAbility;
    }

    /**
     * Writes this clone into its caster's list of standing meditations, refreshing the moment it is
     * due to pop, so the caster can be fed from any distance without the world being scanned, see
     * {@code MeditationData}.
     */
    private void refreshMeditationLink() {
        Player owner = this.getOwner();
        if (owner == null) {
            return;
        }
        owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData ->
                ninjaData.getMeditationData().register(this.getUUID(),
                        this.level().dimension().location(), this.position(),
                        this.level().getGameTime() + Math.max(1, this.remainingLifetimeTicks()),
                        this.isSeninMeditating()
                                ? MeditationData.Kind.SENIN
                                : MeditationData.Kind.CHAKRA));
    }

    /**
     * Pops a meditating clone that can no longer serve its caster.
     *
     * <p>A pair left in the ordinary world is only useful while the caster is in the same dimension
     * and within reach; once the caster has gone through a portal or walked more than
     * {@link #MEDITATION_LEASH_BLOCKS} away, the link is dead weight and the clone is popped where
     * it stands. Clones in Kamui are deliberately kept: the pocket dimension is a shelf, not an
     * abandoned corner of the world, and the caster can come back for them.</p>
     *
     * @return whether the clone was popped
     */
    private boolean enforceMeditationLeash() {
        if (this.level().isClientSide) {
            return false;
        }
        // Once a second is enough for a leash; the owner lookup and the dimension compare do not
        // need to run twenty times a second for every sitting clone in the world.
        if (this.tickCount % 20 != 0) {
            return false;
        }
        Player owner = this.getOwner();
        if (owner == null) {
            // The caster is offline; their clone waits rather than becoming a phantom that pops
            // the moment they log back in from another world.
            return false;
        }
        if (this.level().dimension().equals(KamuiJutsuAbility.KAMUI_DIMENSION)) {
            return false;
        }
        boolean sameDimension = this.level().dimension().equals(owner.level().dimension());
        if (!sameDimension || this.distanceToSqr(owner) > MEDITATION_LEASH_BLOCKS * MEDITATION_LEASH_BLOCKS) {
            this.pop();
            return true;
        }
        return false;
    }

    /**
     * Takes this clone back out of its caster's list when it goes, so the link does not linger.
     */
    private void dropMeditationLink() {
        Player owner = this.getOwner();
        if (owner == null) {
            return;
        }
        owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData ->
                ninjaData.getMeditationData().remove(this.getUUID()));
    }

    /**
     * Starts the meditation's rest once the last clone of a pair is gone. Called after this
     * clone's own link is removed, so a partner still sitting keeps the pair - and the quiet -
     * alive until it goes too.
     */
    private void startMeditationRest() {
        Player owner = this.getOwner();
        if (owner == null) {
            return;
        }
        owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData ->
                NarutoAbilities.CHAKRA_MEDITATION.get().onCloneGone(owner, ninjaData));
    }

    /**
     * A worker clone does not fight and does not follow: it works the ground around the spot it was
     * put down on, doing whatever its {@link WorkerJob} says, see
     * {@code com.sekwah.narutoaddon.entity.ai.WorkerBlockGoal}. (The one exception is a hunter, which
     * goes after game as part of its shift.)
     */
    public boolean isWorker() {
        return this.entityData.get(DATA_WORKER);
    }

    /** @return the worker's work-speed multiplier earned from its caster's stances, {@code 1.0} for none. */
    public float getWorkerHaste() {
        return this.workerHaste;
    }

    /** Writes the work-speed multiplier; never below one, so a shift is never slower than a bare one. */
    public void setWorkerHaste(float haste) {
        this.workerHaste = Math.max(1.0f, haste);
    }

    /**
     * Scales one of a shift's base timers by the worker's haste: a stance bonus turns the walk-up,
     * the swing and the pause between takes into a shorter, livelier loop. Never returns less than a
     * tick, so a very fast worker still cannot take the same block twice in one tick.
     */
    public int hasteTicks(int baseTicks) {
        if (this.workerHaste <= 1.0f) {
            return baseTicks;
        }
        return Math.max(1, Math.round(baseTicks / this.workerHaste));
    }

    /**
     * The same scaling for the pause between two scans, but never below half the base. A very fast
     * worker rescanning its whole neighbourhood every couple of ticks would cost more than the extra
     * blocks are worth, so the scan rate is capped while the work itself stays fast.
     */
    public int hasteCooldownTicks(int baseTicks) {
        return Math.max((baseTicks + 1) / 2, this.hasteTicks(baseTicks));
    }

    /** Whether this worker is in the middle of a cast, used for the arm pose and the fishing line. */
    public boolean isFishingCast() {
        return this.entityData.get(DATA_FISHING);
    }

    public void setFishingCast(boolean fishing) {
        this.entityData.set(DATA_FISHING, fishing);
        if (!fishing) {
            this.entityData.set(DATA_FISHING_POS, BlockPos.ZERO);
        }
    }

    /** @return the water block the line is cast at, or {@link BlockPos#ZERO} when it is reeled in. */
    public BlockPos getFishingPos() {
        return this.entityData.get(DATA_FISHING_POS);
    }

    public void setFishingPos(BlockPos pos) {
        this.entityData.set(DATA_FISHING_POS, pos == null ? BlockPos.ZERO : pos);
    }

    /** Stamps the start of a tool swing; the renderer turns it into an arm arc. */
    public void startWorkSwing() {
        this.workSwingTicks = 10;
        this.entityData.set(DATA_WORK_SWING, true);
    }

    public boolean isWorkSwing() {
        return this.entityData.get(DATA_WORK_SWING);
    }

    /** Cuts the swing short when the worker starts walking again instead of working. */
    public void stopWorkSwing() {
        this.workSwingTicks = 0;
        this.entityData.set(DATA_WORK_SWING, false);
    }

    public void setWorker(boolean worker) {
        this.entityData.set(DATA_WORKER, worker);        if (worker) {
            // A worker is not a front line fighter, but it should not pop at the first touch either:
            // it gets a few points of health so it can take a hit and give one back before it goes.
            // Only a whole clone is topped up, so a worker that was wounded and saved comes back as
            // wounded as it left.
            boolean wasWhole = this.getHealth() >= this.getMaxHealth();
            this.setAttributeValue(Attributes.MAX_HEALTH, WORKER_HEALTH);
            if (wasWhole) {
                this.setHealth((float) WORKER_HEALTH);
            }
        }
    }

    /**
     * Whether the copy is still busy with a living enemy it can actually reach, asked by
     * {@code CloneFollowOwnerGoal} before it drags the copy back to its caster.
     *
     * <p>The follow goal sits below the melee goal, so a clone that is trading blows already refuses
     * to leave. The gap is the melee goal's own twenty-tick path check: while it is deciding whether
     * the enemy can be reached, it reports "not using", and the follow goal used to slip in, take the
     * movement flag and teleport the clone away from an enemy still standing in front of it. This
     * check keeps that from happening: as long as the target is alive, close, and either in sight
     * or already within arm's reach, the fight wins over the recall.</p>
     *
     * <p>Deliberately not a hard lock. A target behind a wall, in another cave or far beyond the
     * leash stops counting, so a clone cannot be stuck forever on an enemy it will never reach:
     * losing sight of it is enough for the follow goal to take over again.</p>
     */
    public boolean isEngagedInFight() {
        LivingEntity target = this.getTarget();
        if (target == null || !target.isAlive() || target.level() != this.level()) {
            return false;
        }
        double distanceSqr = this.distanceToSqr(target);
        if (distanceSqr > ENGAGED_LEASH * ENGAGED_LEASH) {
            return false;
        }
        return distanceSqr <= MELEE_REACH * MELEE_REACH || this.hasLineOfSight(target);
    }

    /**
     * Whether this copy was dropped into the field by the shadow shuriken rather than summoned to
     * stand beside its caster. A hunter holds the ground it landed on: it never follows or teleports
     * to its caster, and it goes after hostile bodies on its own.
     */
    public boolean isHunter() {
        return this.hunter;
    }

    public void setHunter(boolean hunter) {
        this.hunter = hunter;
    }

    /**
     * Workers do not pick fights through the vanilla target system: a farmhand that wandered off to
     * kill the cows its caster happened to hit would look broken, so a target handed to a worker by
     * its caster - or by another clone's alarm - is dropped. The one exception is self defence: a
     * worker that is struck may hit back at whatever struck it, and only at that - and never at its
     * own caster or a fellow clone of the same caster, who are allies even when they swing first. (A
     * hunting worker does go after animals, but it does so through its own goal, not through
     * {@code setTarget}.)
     */
    @Override
    public void setTarget(LivingEntity target) {
        // A friend of the caster is never a target, not even in self defence against that friend.
        if (target != null && Friends.areFriends(this.getOwner(), target)) {
            return;
        }
        if (this.isWorker() && target != null
                && (target != this.getLastHurtByMob() || this.isAlliedTo(target))) {
            return;
        }
        super.setTarget(target);
    }

    /**
     * Lets a posted guard choose its own hostile target without going through the worker
     * self-defence filter. Friends and allied bodies are still refused.
     */
    public void setGuardTarget(LivingEntity target) {
        if (target != null && Friends.areFriends(this.getOwner(), target)) {
            return;
        }
        super.setTarget(target);
    }

    /** @return the shift this worker was summoned for; meaningless on a non-worker clone. */
    public WorkerJob getWorkerJob() {        return this.workerJob;
    }

    /** @return the transient diagnostics block filled by {@link WorkerTrace}. */
    public WorkerTrace.Data getWorkerTraceData() {
        return this.workerTraceData;
    }

    /** @return stable short random ID for grepping this clone in logs and diagnostics. */
    public String getTraceId() {
        if (this.traceId == null || this.traceId.isEmpty()) {
            this.traceId = newTraceId();
        }
        return this.traceId;
    }

    private static String newTraceId() {
        return UUID.randomUUID().toString().replace("-", "")
                .substring(0, 6).toUpperCase(Locale.ROOT);
    }

    /** @return how many stacks of haul the worker is still carrying in its own bag. */
    public int getWorkerBagStacks() {
        return this.bag.size();
    }

    public void setWorkerJob(WorkerJob job) {
        this.workerJob = job;
    }

    /**
     * Gives the worker the tool it is supposed to swing and empties its other hand.
     *
     * <p>The constructor copies both of the caster's hands, which for a worker means the tool in the
     * main hand and the seal in the off hand. A worker holds the tool (where a mob swings from) but
     * not the seal, so the off hand is cleared.</p>
     */
    public void setWorkerTool(ItemStack tool) {
        this.setItemSlot(EquipmentSlot.MAINHAND, tool.copy());
        this.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
    }

    /** Copies one seed/plant item for the farmhand's crop filter; only the item type matters. */
    public void setWorkerSeed(ItemStack seed) {
        this.workerSeed = seed == null || seed.isEmpty()
                ? ItemStack.EMPTY : new ItemStack(seed.getItem(), 1);
    }

    public ItemStack getWorkerSeed() {
        return this.workerSeed;
    }

    /** Copies one log/wood item for the lumberjack's tree filter; only the item type matters. */
    public void setWorkerWood(ItemStack wood) {
        this.workerWood = wood == null || wood.isEmpty()
                ? ItemStack.EMPTY : new ItemStack(wood.getItem(), 1);
    }

    public ItemStack getWorkerWood() {
        return this.workerWood;
    }

    /**
     * Takes a copy of the caster's torches, so a worker can light the dark it works in. Like the
     * arrows, this is a copy of everything the caster carries rather than a loan, and the caster's
     * own stock is untouched.
     */
    public void copyWorkerTorches(Player owner) {
        int total = 0;
        for (int slot = 0; slot < owner.getInventory().getContainerSize(); slot++) {
            ItemStack stack = owner.getInventory().getItem(slot);
            if (stack.is(Items.TORCH)) {
                total += stack.getCount();
            }
        }
        this.setWorkerTorches(total);
    }

    /** Sets the torch stock outright, keeping the off-hand display in step. */
    public void setWorkerTorches(int torches) {
        this.workerTorches = Math.max(0, torches);
        this.updateTorchDisplay();
    }

    /** How many torches the worker has left to light its way with. */
    public int getWorkerTorches() {
        return this.workerTorches;
    }

    /** Burns one torch from the stock. @return whether there was one to burn. */
    public boolean consumeTorch() {
        if (this.workerTorches <= 0) {
            return false;
        }
        this.workerTorches--;
        this.updateTorchDisplay();
        return true;
    }

    /**
     * Keeps the off-hand stack showing as much of the torch stock as one stack holds. The stock
     * itself can be larger than 64, so this is only the visible face of it.
     */
    private void updateTorchDisplay() {
        int shown = Math.min(this.workerTorches, Items.TORCH.getMaxStackSize());
        this.setItemSlot(EquipmentSlot.OFFHAND, shown > 0 ? new ItemStack(Items.TORCH, shown) : ItemStack.EMPTY);
    }

    /** The middle of a worker's field: where it was placed. */
    public BlockPos getWorkerHome() {
        return this.workerHome;
    }

    public void setWorkerHome(BlockPos home) {
        this.workerHome = home;
    }

    /**
     * Takes what a clone just picked up. Once the caster has learned the supply chest, everything
     * goes straight into it from any distance: the chest grows without a ceiling, so a worker never
     * has to hold loot back or drop the overflow at the work spot. The clone's own bag is only the
     * fallback while the chest is not reachable (owner offline or technique not learned yet); if
     * even the bag is full the remainder is left at the spot it came from.
     */
    public void collect(ItemStack stack) {
        this.collect(stack, this.blockPosition());
    }

    /**
     * The same pick-up, with the spot it came from so anything that will not fit can be left where a
     * player would expect to find it.
     */
    public void collect(ItemStack stack, BlockPos pos) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack leftover = stack.copy();
        SupplyChestContainer chest = this.supplyChest();
        if (chest != null) {
            leftover = chest.insert(leftover);
            if (leftover.isEmpty()) {
                return;
            }
        }
        // Without a reachable chest the copy carries its haul in its own bag until it pops; stack
        // into what is already there first so a shift full of single wheat does not turn into a
        // wall of one-item entries.
        for (ItemStack carried : this.bag) {
            if (ItemStack.isSameItemSameTags(carried, leftover)) {
                int room = carried.getMaxStackSize() - carried.getCount();
                if (room > 0) {
                    int moved = Math.min(room, leftover.getCount());
                    carried.grow(moved);
                    leftover.shrink(moved);
                }
            }
            if (leftover.isEmpty()) {
                return;
            }
        }
        if (this.bag.size() < MAX_BAG_STACKS) {
            this.bag.add(leftover);
            return;
        }
        Block.popResource(this.level(), pos, leftover);
    }

    /** @return the caster's supply chest when it may be used, or null. */
    @Nullable
    private SupplyChestContainer supplyChest() {
        if (!this.canGatherLoot()) {
            return null;
        }
        Player owner = this.getOwner();
        if (owner == null) {
            return null;
        }
        INinjaData ninjaData = owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        return ninjaData == null ? null : ninjaData.getSupplyChest();
    }

    /**
     * Pulls dropped items in a short radius into the clone's own bag. Used by the item collector
     * clone: it stands still and vacuums the ground around it.
     *
     * <p>Freshly dropped items are left alone until their pickup delay expires. When the clone pops,
     * the bag goes to the caster's remote supply chest if that has been learned, otherwise it falls
     * on the ground where the clone stood.</p>
     */
    private void collectNearbyItemsForOwner() {
        // Guarded here as well as at the call site: this is a direct pick-up that bypasses
        // ClonePickupLootGoal, so the option must be honoured on the path itself.
        if (!NarutoConfig.clonesPickUpLoot || this.getOwner() == null) {
            return;
        }
        List<ItemEntity> nearby = this.level().getEntitiesOfClass(ItemEntity.class,
                this.getBoundingBox().inflate(5.0d));
        for (ItemEntity itemEntity : nearby) {
            if (!itemEntity.isAlive() || itemEntity.getItem().isEmpty()) {
                continue;
            }
            if (itemEntity.hasPickUpDelay()) {
                continue;
            }
            ItemStack current = itemEntity.getItem();
            this.collect(current.copy(), itemEntity.blockPosition());
            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.PORTAL,
                        itemEntity.getX(), itemEntity.getY() + 0.2d, itemEntity.getZ(),
                        3, 0.1d, 0.1d, 0.1d, 0.02d);
            }
            itemEntity.discard();
        }
    }

    /**
     * Whether the caster has the remote supply chest learned.
     *
     * <p>It decides where a clone's take goes: into the chest at once when it exists, on the ground
     * when it does not. Checked through {@link AbilityUnlocks}, the same gate the technique itself is
     * opened by, so the chest and the clones can never disagree about whether it is learned.</p>
     */
    public boolean canGatherLoot() {
        Player owner = this.getOwner();
        if (owner == null) {
            return false;
        }
        INinjaData ninjaData = owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        return ninjaData != null && AbilityUnlocks.isUnlocked(ninjaData, STORAGE_CHEST_ID);
    }

    /**
     * Hands a popped clone's fallback bag over.
     *
     * <p>With the chest reachable this is normally empty, since {@link #collect(ItemStack, BlockPos)}
     * deposits directly; bag entries only remain when the caster was offline or had not learned the
     * chest when the item was picked up. Whatever the chest will not take falls where the clone
     * stood. Without the chest learned the whole bag simply drops on the ground, because nobody can
     * reach it remotely yet.</p>
     */
    private void releaseLoot() {
        if (this.bag.isEmpty()) {
            return;
        }
        Player owner = this.getOwner();
        SupplyChestContainer chest = this.supplyChest();
        List<ItemStack> loot = new ArrayList<>(this.bag);
        this.bag.clear();
        boolean handedOver = false;
        boolean dropped = false;
        for (ItemStack stack : loot) {
            ItemStack leftover = chest == null ? stack : chest.insert(stack);
            if (leftover.isEmpty()) {
                handedOver = true;
            } else {
                this.spawnAtLocation(leftover);
                dropped = true;
            }
        }
        if (owner != null) {
            if (handedOver) {
                owner.displayClientMessage(Component.translatable("jutsu.worker.harvest")
                        .withStyle(ChatFormatting.GREEN), true);
            }
            // Said out loud only when there was a chest to put things in and it refused them: that
            // is the one case where a caster would otherwise wonder why the haul is on the ground.
            if (dropped && chest != null) {
                owner.displayClientMessage(Component.translatable("jutsu.worker.harvest.full")
                        .withStyle(ChatFormatting.RED), true);
            }
        }
    }

    /**
     * A clone disappears when it pops or is killed; its roster entry goes with it. A chunk merely
     * unloading uses {@code UNLOADED_TO_CHUNK} and is not a removal, so the entry survives for the
     * clone recall to find the body later.
     */
    @Override
    public void remove(RemovalReason reason) {
        if (!this.level().isClientSide) {
            CloneMindTransfer.releaseOnRemoved(this);
        }
        if (reason.shouldDestroy() && this.level() instanceof ServerLevel serverLevel) {
            MinecraftServer server = serverLevel.getServer();
            if (server != null) {
                ShadowCloneIndex.get(server).remove(this.getUUID());
            }
        }
        super.remove(reason);
    }

    /**
     * Registers a clone that has just entered the world (a fresh summon or one loaded back with its
     * chunk), so the recall technique can find it even after its chunk unloads again.
     */
    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        this.syncCloneIndex();
    }

    /** Whether this body belongs in the shadow-clone roster used by clone recall. */
    protected boolean shouldSyncCloneIndex() {
        return true;
    }

    /** Writes this clone into the world's clone roster, refreshing its last known position. */
    private void syncCloneIndex() {
        if (!this.shouldSyncCloneIndex() || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        MinecraftServer server = serverLevel.getServer();
        UUID owner = this.getOwnerUUID().orElse(null);
        if (server == null || owner == null) {
            return;
        }
        ShadowCloneIndex index = ShadowCloneIndex.get(server);
        index.register(this.getUUID(), owner, serverLevel.dimension().location(), this.position());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        this.getOwnerUUID().ifPresent(uuid -> tag.putUUID("Owner", uuid));
        tag.putString("OwnerName", this.getOwnerName());
        tag.putString("TraceId", this.getTraceId());
        tag.putBoolean("Chibi", this.isChibi());
        tag.putBoolean("Meditating", this.isMeditating());
        tag.putBoolean("SeninMeditating", this.isSeninMeditating());
        if (this.sourceAbility != null) {
            tag.putString("SourceAbility", this.sourceAbility.toString());
        }
        tag.putInt("Lifetime", this.lifetime);
        // The absolute deadline is what a reloaded copy should trust; the counter is kept for older
        // saves and for anyone reading the tag by hand.
        if (this.expiresAtGameTime > 0L) {
            tag.putLong("ExpiresAt", this.expiresAtGameTime);
        }
        tag.put("Ammo", this.ammo.save(new CompoundTag()));
        tag.put("Kunai", this.kunaiAmmo.save(new CompoundTag()));
        tag.putBoolean("Explosive", this.explosive);
        tag.putBoolean("CurioTotem", this.curioTotem);
        tag.putBoolean("Illusion", this.isIllusion());
        tag.putBoolean("Decoy", this.isDecoy());
        tag.putString("CombatRole", this.combatRole.name());
        tag.putBoolean("Worker", this.isWorker());
        tag.putBoolean("Hunter", this.hunter);
        tag.putString("WorkerJob", this.workerJob.name());
        if (this.workerHome != null) {
            tag.putLong("WorkerHome", this.workerHome.asLong());
        }
        tag.putInt("WorkerTorches", this.workerTorches);
        if (!this.workerSeed.isEmpty()) {
            tag.put("WorkerSeed", this.workerSeed.save(new CompoundTag()));
        }
        if (!this.workerWood.isEmpty()) {
            tag.put("WorkerWood", this.workerWood.save(new CompoundTag()));
        }
        if (!this.bag.isEmpty()) {
            ListTag bagTag = new ListTag();
            for (ItemStack stack : this.bag) {
                bagTag.add(stack.save(new CompoundTag()));
            }
            tag.put("WorkerBag", bagTag);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        // The worker flag goes on before the health is read back: a worker has a higher maximum than
        // a fighting clone, and vanilla clamps saved health to the maximum, so the flag has to be in
        // place first or every worker would come back from a save at one point of health.
        this.setWorker(tag.getBoolean("Worker"));
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Owner")) {
            this.entityData.set(DATA_OWNER, Optional.of(tag.getUUID("Owner")));
        }
        this.entityData.set(DATA_OWNER_NAME, tag.getString("OwnerName"));
        String savedTraceId = tag.getString("TraceId");
        this.traceId = savedTraceId == null || savedTraceId.isEmpty()
                ? newTraceId() : savedTraceId;
        this.setChibi(tag.getBoolean("Chibi"));
        this.setMeditating(tag.getBoolean("Meditating"));
        this.setSeninMeditating(tag.getBoolean("SeninMeditating"));
        this.sourceAbility = tag.contains("SourceAbility")
                ? ResourceLocation.tryParse(tag.getString("SourceAbility"))
                : null;
        int savedLifetime = tag.contains("Lifetime") ? tag.getInt("Lifetime") : DEFAULT_LIFETIME;
        long savedDeadline = tag.contains("ExpiresAt") ? tag.getLong("ExpiresAt") : -1L;
        if (savedDeadline > 0L) {
            // A copy written by this version: the deadline is absolute world time, so it keeps
            // ageing correctly across a reload or a chunk that stopped ticking in between.
            this.lifetime = Math.max(0, savedLifetime);
            this.expiresAtGameTime = savedDeadline;
            this.entityData.set(DATA_LIFETIME_LEFT,
                    (int) Math.max(0L, this.expiresAtGameTime - this.level().getGameTime()));
        } else {
            // An older save stored the ticks that were left, so anchoring them to now is right.
            this.setLifetime(savedLifetime);
        }
        this.ammo = tag.contains("Ammo") ? ItemStack.of(tag.getCompound("Ammo")) : ItemStack.EMPTY;
        this.kunaiAmmo = tag.contains("Kunai") ? ItemStack.of(tag.getCompound("Kunai")) : ItemStack.EMPTY;
        this.explosive = tag.getBoolean("Explosive");
        this.curioTotem = tag.getBoolean("CurioTotem");
        this.setIllusion(tag.getBoolean("Illusion"));
        this.setDecoy(tag.getBoolean("Decoy"));
        this.hunter = tag.getBoolean("Hunter");
        if (tag.contains("CombatRole")) {
            try {
                this.combatRole = CloneCombatAI.Role.valueOf(tag.getString("CombatRole"));
            } catch (IllegalArgumentException ignored) {
                this.combatRole = this.deriveCombatRole();
            }
        } else {
            this.combatRole = this.deriveCombatRole();
        }
        this.workerJob = parseWorkerJob(tag.getString("WorkerJob"));
        if (tag.contains("WorkerHome")) {
            this.workerHome = BlockPos.of(tag.getLong("WorkerHome"));
        }
        this.setWorkerTorches(tag.getInt("WorkerTorches"));
        this.workerSeed = tag.contains("WorkerSeed")
                ? ItemStack.of(tag.getCompound("WorkerSeed")) : ItemStack.EMPTY;
        this.workerWood = tag.contains("WorkerWood")
                ? ItemStack.of(tag.getCompound("WorkerWood")) : ItemStack.EMPTY;
        this.bag.clear();
        ListTag bagTag = tag.getList("WorkerBag", 10);
        for (int i = 0; i < bagTag.size(); i++) {
            ItemStack stack = ItemStack.of(bagTag.getCompound(i));
            if (!stack.isEmpty()) {
                this.bag.add(stack);
            }
        }
        // Mob#readAdditionalSaveData resets this from the tag, which would let clones despawn.
        this.setPersistenceRequired();
    }

    /** Reads a saved job name, falling back to farming for tags written before jobs existed. */
    private static WorkerJob parseWorkerJob(String name) {
        try {
            return WorkerJob.valueOf(name);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return WorkerJob.FARM;
        }
    }

    @Override
    public int getMaxHeadYRot() {
        // A clone fighting on the move (strafing, kiting, circling) turns its head all the way to
        // the enemy it is attacking instead of being clamped to 75 degrees of its travel heading.
        return 180;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    /**
     * Swimming and diving are decided in {@link #updateSwimming()}; this keeps the copy afloat when
     * it is only swimming, but gets out of the way while it is deliberately diving, because vanilla's
     * {@code FloatGoal} jumps every tick and would fight the dive all the way to the surface.
     */
    private static final class CloneFloatGoal extends FloatGoal {
        private final ShadowCloneEntity clone;

        CloneFloatGoal(ShadowCloneEntity clone) {
            super(clone);
            this.clone = clone;
        }

        @Override
        public boolean canUse() {
            return !this.clone.isDiving() && !this.clone.isSurfacing() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return !this.clone.isDiving() && !this.clone.isSurfacing() && super.canContinueToUse();
        }
    }

    /**
     * Steering for a copy that can swim in three dimensions.
     *
     * <p>On land this is the vanilla control: walk toward the wanted point, jump over steps. In water
     * it walks the same way horizontally but also points {@code yya} up or down toward the wanted Y,
     * which the water travel code then turns into a dive or a climb. {@code setSpeed} still sets
     * {@code zza}, so the forward movement remains the familiar pathfinding one.</p>
     */
    static final class CloneMoveControl extends MoveControl {
        private final ShadowCloneEntity clone;

        CloneMoveControl(ShadowCloneEntity clone) {
            super(clone);
            this.clone = clone;
        }

        @Override
        public void tick() {
            if (this.clone.isInWater() && this.operation == MoveControl.Operation.MOVE_TO) {
                this.operation = MoveControl.Operation.WAIT;
                double dx = this.wantedX - this.clone.getX();
                double dy = this.wantedY - this.clone.getY();
                double dz = this.wantedZ - this.clone.getZ();
                if (dx * dx + dy * dy + dz * dz < 2.5E-7d) {
                    this.clone.setSpeed(0.0f);
                    this.clone.setYya(0.0f);
                    return;
                }
                float yaw = (float) (Mth.atan2(dz, dx) * 180.0f / (float) Math.PI) - 90.0f;
                this.clone.setYRot(this.rotlerp(this.clone.getYRot(), yaw, 90.0f));
                this.clone.yBodyRot = this.clone.getYRot();
                this.clone.setSpeed((float) (this.speedModifier
                        * this.clone.getAttributeValue(Attributes.MOVEMENT_SPEED)));
                // Positive yya climbs, negative dives; clamped so a far-off target does not
                // make the copy rocket straight through the water column.
                this.clone.setYya((float) Mth.clamp((this.wantedY - this.clone.getY()) * 0.4d, -1.0d, 1.0d));
            } else {
                // Land movement, and every non-MOVE_TO operation in water (STRAFE from a ranged
                // goal, JUMPING, WAIT) stay vanilla: super.tick() drives xxa/zza so a clone that is
                // kiting underwater keeps its speed instead of freezing.
                super.tick();
            }
        }
    }
}
