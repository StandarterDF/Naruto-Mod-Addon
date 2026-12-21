package com.sekwah.narutoaddon.entity;

import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A placed Chakra Seal Bomb trap: one to eighty-one buried seal charges that go off in a scattered
 * series when a non-ally steps within reach. The blasts never break blocks and never hurt the
 * placer, their clones, pets, summons or friends.
 *
 * <p>Tier 0 (ordinary seal): one blast, reach 4.0, 12 damage, cap 12.<br>
 * Tier 1 (compressed seal I): nine blasts, reach 4.9, 5 damage each, cap 45 per victim.<br>
 * Tier 2 (compressed seal II): eighty-one blasts, reach 6.0, 1.5 damage each, cap 121.5 per victim.</p>
 */
public class ChakraSealBombTrapEntity extends Entity {

    public static final int MAX_ACTIVE_PER_PLAYER = 8;

    private static final String OWNER_TAG = "Owner";
    private static final String OWNER_NAME_TAG = "OwnerName";
    private static final String TIER_TAG = "Tier";
    private static final String TRIGGERED_TAG = "Triggered";
    private static final String TRIGGER_AGE_TAG = "TriggerAge";
    private static final String BLASTS_DONE_TAG = "BlastsDone";
    private static final String TOTAL_BLASTS_TAG = "TotalBlasts";
    private static final String DURATION_TAG = "Duration";
    private static final String DEALT_TO_TAG = "DealtTo";

    /** Synched so the client renderer draws the right seal and its armed pulse. */
    private static final EntityDataAccessor<Integer> DATA_TIER =
            SynchedEntityData.defineId(ChakraSealBombTrapEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_TRIGGERED =
            SynchedEntityData.defineId(ChakraSealBombTrapEntity.class, EntityDataSerializers.BOOLEAN);

    private UUID ownerUUID;
    private String ownerName = "";
    private int tier;
    private boolean triggered;
    private int triggerAge;
    private int blastsDone;
    private int totalBlasts;
    private int durationTicks = 1;

    /** Damage already dealt to each victim by this trap, so the per-victim cap holds. */
    private final Map<UUID, Float> dealtTo = new HashMap<>();

    public ChakraSealBombTrapEntity(EntityType<? extends ChakraSealBombTrapEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public ChakraSealBombTrapEntity(Level level, double x, double y, double z, int tier, Player owner) {
        this(NarutoEntities.CHAKRA_SEAL_BOMB_TRAP.get(), level);
        this.tier = Math.max(0, Math.min(2, tier));
        this.entityData.set(DATA_TIER, this.tier);
        this.ownerUUID = owner.getUUID();
        this.ownerName = owner.getScoreboardName();
        this.moveTo(x, y, z, 0.0f, 0.0f);
    }

    public int tier() {
        return this.entityData.get(DATA_TIER);
    }

    public boolean isTriggered() {
        return this.entityData.get(DATA_TRIGGERED);
    }

    @Nullable
    public UUID ownerUUID() {
        return this.ownerUUID;
    }

    public String ownerName() {
        return this.ownerName;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_TIER, 0);
        this.entityData.define(DATA_TRIGGERED, false);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.ownerUUID != null) {
            tag.putString(OWNER_TAG, this.ownerUUID.toString());
        }
        tag.putString(OWNER_NAME_TAG, this.ownerName);
        tag.putInt(TIER_TAG, this.tier);
        tag.putBoolean(TRIGGERED_TAG, this.triggered);
        tag.putInt(TRIGGER_AGE_TAG, this.triggerAge);
        tag.putInt(BLASTS_DONE_TAG, this.blastsDone);
        tag.putInt(TOTAL_BLASTS_TAG, this.totalBlasts);
        tag.putInt(DURATION_TAG, this.durationTicks);
        if (!this.dealtTo.isEmpty()) {
            CompoundTag dealt = new CompoundTag();
            for (Map.Entry<UUID, Float> entry : this.dealtTo.entrySet()) {
                dealt.putFloat(entry.getKey().toString(), entry.getValue());
            }
            tag.put(DEALT_TO_TAG, dealt);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        try {
            String raw = tag.getString(OWNER_TAG);
            this.ownerUUID = raw.isEmpty() ? null : UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            this.ownerUUID = null;
        }
        this.ownerName = tag.getString(OWNER_NAME_TAG);
        this.tier = Math.max(0, Math.min(2, tag.getInt(TIER_TAG)));
        this.triggered = tag.getBoolean(TRIGGERED_TAG);
        this.entityData.set(DATA_TIER, this.tier);
        this.entityData.set(DATA_TRIGGERED, this.triggered);
        this.triggerAge = tag.getInt(TRIGGER_AGE_TAG);
        this.blastsDone = tag.getInt(BLASTS_DONE_TAG);
        this.totalBlasts = tag.getInt(TOTAL_BLASTS_TAG);
        this.durationTicks = Math.max(1, tag.getInt(DURATION_TAG));
        if (this.ownerUUID != null && !this.level().isClientSide && this.level().getServer() != null) {
            com.sekwah.narutoaddon.world.ChakraSealBombTrapIndex.get(this.level().getServer())
                    .register(this.ownerUUID, this.getUUID());
        }
        this.dealtTo.clear();
        if (tag.contains(DEALT_TO_TAG, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag dealt = tag.getCompound(DEALT_TO_TAG);
            for (String key : dealt.getAllKeys()) {
                try {
                    this.dealtTo.put(UUID.fromString(key), dealt.getFloat(key));
                } catch (IllegalArgumentException ignored) {
                    // Ignore a malformed victim id rather than dropping the whole trap.
                }
            }
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 64.0d * 64.0d;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        if (this.ownerUUID == null) {
            this.discard();
            return;
        }
        if (!this.triggered) {
            if (this.tickCount % 2 == 0) {
                AABB box = this.getBoundingBox().inflate(1.0d, 1.5d, 1.0d);
                boolean steppedOn = !level.getEntitiesOfClass(LivingEntity.class, box,
                        entity -> isTargetable(level, this.ownerUUID, entity)).isEmpty();
                if (!steppedOn) {
                    if (this.tickCount % 10 == 0) {
                        level.sendParticles(ParticleTypes.ENCHANT, this.getX(), this.getY() + 0.1d,
                                this.getZ(), 1, 0.2d, 0.02d, 0.2d, 0.01d);
                    }
                    return;
                }
                this.startTrigger(level);
            } else {
                return;
            }
        }
        this.triggerAge++;
        int targetDone = (int) Math.ceil(this.totalBlasts * (double) this.triggerAge
                / Math.max(1, this.durationTicks));
        while (this.blastsDone < targetDone && this.blastsDone < this.totalBlasts) {
            fireBlast(level);
            this.blastsDone++;
        }
        if (this.blastsDone >= this.totalBlasts) {
            this.discard();
        }
    }

    /**
     * Starts the scattered blast sequence right away, as if a target had stepped on the seal.
     * Used by fire techniques that touch the trap and by chain reactions from nearby paper bombs.
     *
     * @return whether the trap was armed and has now been triggered
     */
    public boolean ignite() {
        if (this.level().isClientSide || this.triggered || this.ownerUUID == null
                || !(this.level() instanceof ServerLevel level)) {
            return false;
        }
        this.startTrigger(level);
        return true;
    }

    private void startTrigger(ServerLevel level) {
        this.triggered = true;
        this.entityData.set(DATA_TRIGGERED, true);
        this.triggerAge = 0;
        this.blastsDone = 0;
        this.totalBlasts = totalBlastsFor(this.tier);
        this.durationTicks = durationFor(this.tier);
        level.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.PLAYERS, 0.8f, 1.4f);
    }

    public static int totalBlastsFor(int tier) {
        return switch (tier) {
            case 1 -> 9;
            case 2 -> 81;
            default -> 1;
        };
    }

    public static int durationFor(int tier) {
        return switch (tier) {
            case 1 -> 20;
            case 2 -> 40;
            default -> 1;
        };
    }

    public static float radiusFor(int tier) {
        return switch (tier) {
            case 1 -> 4.9f;
            case 2 -> 6.0f;
            default -> 4.0f;
        };
    }

    public static float damagePerBlastFor(int tier) {
        return switch (tier) {
            case 1 -> 5.0f;
            case 2 -> 1.5f;
            default -> 12.0f;
        };
    }

    public static float maxDamageFor(int tier) {
        return switch (tier) {
            case 1 -> 45.0f;
            case 2 -> 121.5f;
            default -> 12.0f;
        };
    }

    private static float blastReachFor(int tier) {
        return tier == 0 ? 4.0f : (tier == 1 ? 2.5f : 2.2f);
    }

    private void fireBlast(ServerLevel level) {
        float radius = radiusFor(this.tier);
        Vec3 center = new Vec3(this.getX(), this.getY() + 0.5d, this.getZ());
        if (this.tier > 0) {
            double angle = level.random.nextDouble() * Math.PI * 2.0d;
            double distance = Math.sqrt(level.random.nextDouble()) * radius;
            center = new Vec3(this.getX() + Math.cos(angle) * distance,
                    this.getY() + 0.4d, this.getZ() + Math.sin(angle) * distance);
        }
        float reach = blastReachFor(this.tier);
        float perBlast = damagePerBlastFor(this.tier);
        float cap = maxDamageFor(this.tier);
        AABB area = new AABB(center, center).inflate(reach + 1.0d, reach + 1.5d, reach + 1.0d);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> isTargetable(level, this.ownerUUID, entity))) {
            double dx = victim.getX() - center.x;
            double dy = (victim.getY() + victim.getBbHeight() * 0.5d) - center.y;
            double dz = victim.getZ() - center.z;
            double limit = reach + victim.getBbWidth() * 0.5d;
            if (dx * dx + dy * dy + dz * dz > limit * limit) {
                continue;
            }
            UUID victimId = victim.getUUID();
            float already = this.dealtTo.getOrDefault(victimId, 0.0f);
            float remaining = cap - already;
            if (remaining <= 0.0001f) {
                continue;
            }
            float amount = Math.min(perBlast, remaining);
            DamageSource source = damageSource(level);
            if (victim.hurt(source, amount)) {
                this.dealtTo.put(victimId, already + amount);
            }
        }
        if (this.tier == 0) {
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
            level.sendParticles(ParticleTypes.FLAME, center.x, center.y, center.z,
                    24, 1.2d, 0.8d, 1.2d, 0.12d);
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.0f, 1.0f);
        } else {
            level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
            level.sendParticles(ParticleTypes.FLAME, center.x, center.y, center.z,
                    3, 0.35d, 0.25d, 0.35d, 0.03d);
            if (this.blastsDone % (this.tier == 1 ? 2 : 8) == 0) {
                level.playSound(null, center.x, center.y, center.z,
                        SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS,
                        this.tier == 1 ? 0.55f : 0.35f, 1.15f + level.random.nextFloat() * 0.3f);
            }
        }
    }

    private DamageSource damageSource(ServerLevel level) {
        Entity attacker = this;
        UUID owner = this.ownerUUID;
        if (owner != null && level.getServer() != null) {
            ServerPlayer ownerPlayer = level.getServer().getPlayerList().getPlayer(owner);
            if (ownerPlayer != null) {
                attacker = ownerPlayer;
            }
        }
        return NarutoDamageTypes.getDamageSource(level, NarutoDamageTypes.CHAKRA_SEAL_BOMB,
                this, attacker);
    }

    private static boolean isTargetable(ServerLevel level, @Nullable UUID ownerId, LivingEntity entity) {
        if (!entity.isAlive() || entity instanceof net.minecraft.world.entity.decoration.ArmorStand) {
            return false;
        }
        if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (entity.isSpectator()) {
            return false;
        }
        return !isAlly(level, ownerId, entity);
    }

    /** @return whether {@code target} is the placer, their clone, pet, summon, friend or ally. */
    public static boolean isAlly(ServerLevel level, @Nullable UUID ownerId, Entity target) {
        if (ownerId == null || target == null) {
            return false;
        }
        MinecraftServer server = level.getServer();
        ServerPlayer owner = server == null ? null : server.getPlayerList().getPlayer(ownerId);
        if (owner != null && (target == owner || Friends.isOwnSide(owner, target))) {
            return true;
        }
        if (target instanceof Player player && player.getUUID().equals(ownerId)) {
            return true;
        }
        if (owner != null && Friends.isOwnSide(owner, target)) {
            return true;
        }
        UUID targetOwner = ownerIdOf(target);
        if (targetOwner != null) {
            if (targetOwner.equals(ownerId)) {
                return true;
            }
            if (Friends.areFriends(server, ownerId, targetOwner)) {
                return true;
            }
        }
        if (target instanceof OwnableEntity ownable) {
            UUID petOwner = ownable.getOwnerUUID();
            if (petOwner != null && (petOwner.equals(ownerId)
                    || Friends.areFriends(server, ownerId, petOwner))) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static UUID ownerIdOf(Entity entity) {
        if (entity instanceof Player player) {
            return player.getUUID();
        }
        if (entity instanceof ShadowCloneEntity clone) {
            return clone.getOwnerUUID().orElse(null);
        }
        if (entity instanceof OwnableEntity ownable) {
            return ownable.getOwnerUUID();
        }
        UUID summonOwner = ImpureResurrectionEvents.summonOwner(entity);
        if (summonOwner != null) {
            return summonOwner;
        }
        return null;
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (reason.shouldDestroy() && !this.level().isClientSide() && this.ownerUUID != null) {
            MinecraftServer server = this.level().getServer();
            if (server != null) {
                com.sekwah.narutoaddon.world.ChakraSealBombTrapIndex.get(server)
                        .remove(this.ownerUUID, this.getUUID());
            }
        }
    }

    /** @return how many live traps this caster currently has across every level/dimension. */
    public static int countActive(Player player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        return com.sekwah.narutoaddon.world.ChakraSealBombTrapIndex.get(server).count(player.getUUID());
    }

    public BlockPos blockPos() {
        return this.blockPosition();
    }
}
