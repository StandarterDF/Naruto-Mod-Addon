package com.sekwah.narutoaddon.entity;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaData;
import com.sekwah.narutoaddon.entity.ai.CloneCombatAI;
import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import com.sekwah.narutoaddon.item.CapturedMobScrollItem;
import com.sekwah.narutoaddon.util.ImpurePlayerModes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * An impure summon shaped like a captured player: the killer's servant, wearing the dead player's
 * skin and name, fighting with the snapshot of the techniques, mastery, tree and modes that player
 * had at the moment of death.
 *
 * <p>It is a {@link ShadowCloneEntity} subclass on purpose: the clone AI, combat arts, mode guard
 * and rendering already exist and are driven by {@code CloneModes.dataOf(this)}, which for this
 * class returns the captured snapshot instead of the living caster's capability. The caster remains
 * the {@code getOwner()} player so following, ally checks, upkeep and kill credit behave like any
 * other impure summon. Chakra is effectively endless, while the per-copy cooldown tags still apply
 * to every technique and mode the body uses.</p>
 */
public class ImpurePlayerEntity extends ShadowCloneEntity {

    private static final EntityDataAccessor<Optional<UUID>> DATA_CAPTURED_UUID =
            SynchedEntityData.defineId(ImpurePlayerEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> DATA_CAPTURED_NAME =
            SynchedEntityData.defineId(ImpurePlayerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_CAPTURED_SKIN =
            SynchedEntityData.defineId(ImpurePlayerEntity.class, EntityDataSerializers.STRING);

    private static final float ENDLESS_CHAKRA = 1_000_000.0f;

    private static final EquipmentSlot[] EQUIPMENT_SLOTS = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static final String TAG_CAPTURED_UUID = "CapturedUUID";
    private static final String TAG_CAPTURED_NAME = "CapturedName";
    private static final String TAG_CAPTURED_SKIN = "CapturedSkinTextures";
    private static final String TAG_SNAPSHOT = "ImpureSnapshot";
    private static final String TAG_MAX_HEALTH = "ImpureMaxHealth";

    private static final String PLAYER_TAG_UUID = "UUID";
    private static final String PLAYER_TAG_NAME = "Name";
    private static final String PLAYER_TAG_SKIN = "SkinTextures";
    private static final String PLAYER_TAG_SNAPSHOT = "NinjaData";
    private static final String PLAYER_TAG_EQUIPMENT = "Equipment";
    private static final String PLAYER_TAG_AMMO = "Ammo";
    private static final String PLAYER_TAG_KUNAI = "Kunai";

    @Nullable
    private NinjaData snapshotData;
    private final ImpurePlayerModes.State modeState = new ImpurePlayerModes.State();

    public ImpurePlayerEntity(EntityType<? extends ImpurePlayerEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0d)
                .add(Attributes.MOVEMENT_SPEED, 0.3d)
                .add(Attributes.ATTACK_DAMAGE, 2.0d)
                .add(Attributes.ATTACK_SPEED, 4.0d)
                .add(Attributes.FOLLOW_RANGE, 40.0d);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_CAPTURED_UUID, Optional.empty());
        this.entityData.define(DATA_CAPTURED_NAME, "");
        this.entityData.define(DATA_CAPTURED_SKIN, "");
    }

    public Optional<UUID> getCapturedUUID() {
        return this.entityData.get(DATA_CAPTURED_UUID);
    }

    public String getCapturedName() {
        return this.entityData.get(DATA_CAPTURED_NAME);
    }

    public String getSkinTextures() {
        return this.entityData.get(DATA_CAPTURED_SKIN);
    }

    public void setCapturedIdentity(@Nullable UUID uuid, @Nullable String name, @Nullable String skinTextures) {
        this.entityData.set(DATA_CAPTURED_UUID, Optional.ofNullable(uuid));
        String safeName = name == null || name.isEmpty() ? "Player" : name;
        this.entityData.set(DATA_CAPTURED_NAME, safeName);
        this.entityData.set(DATA_CAPTURED_SKIN, skinTextures == null ? "" : skinTextures);
        this.setCustomName(Component.literal(safeName));
        this.setCustomNameVisible(false);
    }

    /**
     * Builds the captured player from the scroll's player tag and the summon's caster. Called once
     * before the entity enters the world from {@link ImpureResurrectionEvents#summonPlayerFromScroll}.
     */
    public void initFromScroll(ServerPlayer owner, CompoundTag scrollTag, CompoundTag playerTag) {
        this.setOwner(owner);
        this.setChibi(false);
        this.setMeditating(false);
        this.setSeninMeditating(false);
        this.setHunter(false);
        this.setCombatRole(CloneCombatAI.Role.DUELIST);

        UUID capturedId = playerTag.hasUUID(PLAYER_TAG_UUID)
                ? playerTag.getUUID(PLAYER_TAG_UUID) : owner.getUUID();
        this.setCapturedIdentity(capturedId, playerTag.getString(PLAYER_TAG_NAME),
                playerTag.getString(PLAYER_TAG_SKIN));

        if (playerTag.contains(PLAYER_TAG_SNAPSHOT)) {
            this.loadSnapshot(playerTag.getCompound(PLAYER_TAG_SNAPSHOT));
        } else {
            this.snapshotData = new NinjaData(true);
        }

        CompoundTag equipment = playerTag.getCompound(PLAYER_TAG_EQUIPMENT);
        for (EquipmentSlot slot : EQUIPMENT_SLOTS) {
            ItemStack stack = equipment.contains(slot.getName())
                    ? ItemStack.of(equipment.getCompound(slot.getName())) : ItemStack.EMPTY;
            this.setItemSlot(slot, stack);
            this.setDropChance(slot, 0.0f);
        }
        if (playerTag.contains(PLAYER_TAG_AMMO)) {
            this.addCopiedAmmo(ItemStack.of(playerTag.getCompound(PLAYER_TAG_AMMO)));
        }
        if (playerTag.contains(PLAYER_TAG_KUNAI)) {
            this.addCopiedKunai(ItemStack.of(playerTag.getCompound(PLAYER_TAG_KUNAI)));
        }

        float maxHealth = Math.max(1.0f, scrollTag.getFloat(CapturedMobScrollItem.TAG_MAX_HEALTH));
        AttributeInstance healthAttribute = this.getAttribute(Attributes.MAX_HEALTH);
        if (healthAttribute != null) {
            healthAttribute.setBaseValue(maxHealth);
        }
        float savedHealth = scrollTag.getFloat(CapturedMobScrollItem.TAG_HEALTH);
        this.setHealth(Math.max(1.0f, Math.min(savedHealth <= 0.0f ? maxHealth : savedHealth, maxHealth)));
        this.setPersistenceRequired();
    }

    private void loadSnapshot(CompoundTag raw) {
        NinjaData data = new NinjaData(true);
        data.deserializeSyncNBT(raw);
        // A returned/recaptured scroll keeps the build, not the old technique cooldowns or session
        // state (marker points, supply chest copy, henge, borrowed pools).
        data.getCooldownEvents().clear();
        data.getSupplyChest().clearContent();
        data.setHengeTarget("");
        data.setHengeEntityType("");
        data.setHengeName("");
        data.setHengeTicks(0);
        data.setChakraCapacityBonus(0.0f);
        data.setSeninCapacityBonus(0.0f);
        data.setArmorChakraBonus(0.0f);
        data.setEyeChakraBonus(0.0f);
        data.setEyeSeninBonus(0.0f);
        data.setEnchantChakraBonus(0.0f);
        data.setEnchantStaminaBonus(0.0f);
        data.setEnchantSeninBonus(0.0f);
        data.setSageFrogCount(0);
        data.getMeditationData().clear();
        // Modes are driven by ImpurePlayerModes from a clean state each time the body is summoned.
        data.getToggleAbilityData().getAbilitiesHashSet().clear();
        data.setGateCount(0);
        data.setSageMode(false);
        data.setGudodamaForm(false);
        this.snapshotData = data;
        ImpurePlayerModes.reset(this.modeState);
    }

    @Nullable
    public INinjaData getSnapshotData() {
        if (this.snapshotData == null && !this.level().isClientSide) {
            this.snapshotData = new NinjaData(true);
            ImpurePlayerModes.reset(this.modeState);
        }
        return this.snapshotData;
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide) {
            if (this.tickCount % 5 == 0) {
                INinjaData data = this.getSnapshotData();
                if (data instanceof NinjaData concrete) {
                    ImpurePlayerModes.update(this, concrete, this.modeState);
                }
            }
            if (this.tickCount % 10 == 0) {
                ImpurePlayerModes.applyEffects(this, this.getSnapshotData());
            }
        }
        super.tick();
    }

    @Override
    public boolean shouldSyncCloneIndex() {
        return false;
    }

    @Override
    public int remainingLifetimeTicks() {
        return Integer.MAX_VALUE;
    }

    @Override
    public boolean isExpiredByClock() {
        return false;
    }

    @Override
    public float getCloneChakra() {
        return ENDLESS_CHAKRA;
    }

    @Override
    public float getMaxCloneChakra() {
        return ENDLESS_CHAKRA;
    }

    @Override
    public boolean useCloneChakra(float amount) {
        return true;
    }

    @Override
    public float addCloneChakra(float amount) {
        return 0.0f;
    }

    @Override
    public float getCloneStamina() {
        return ENDLESS_CHAKRA;
    }

    @Override
    public float getMaxCloneStamina() {
        return ENDLESS_CHAKRA;
    }

    @Override
    public boolean useCloneStamina(float amount) {
        return true;
    }

    @Override
    public void die(DamageSource damageSource) {
        if (!this.level().isClientSide) {
            ImpureResurrectionEvents.onImpurePlayerDeath(this, damageSource);
        }
        this.dispel();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        this.getCapturedUUID().ifPresent(uuid -> tag.putUUID(TAG_CAPTURED_UUID, uuid));
        tag.putString(TAG_CAPTURED_NAME, this.getCapturedName());
        tag.putString(TAG_CAPTURED_SKIN, this.getSkinTextures());
        INinjaData data = this.getSnapshotData();
        if (data instanceof NinjaData concrete) {
            tag.put(TAG_SNAPSHOT, concrete.serializeSyncNBT());
        }
        tag.putFloat(TAG_MAX_HEALTH, (float) this.getAttributeValue(Attributes.MAX_HEALTH));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        UUID capturedId = tag.hasUUID(TAG_CAPTURED_UUID) ? tag.getUUID(TAG_CAPTURED_UUID) : null;
        if (capturedId != null) {
            this.setCapturedIdentity(capturedId, tag.getString(TAG_CAPTURED_NAME),
                    tag.getString(TAG_CAPTURED_SKIN));
        }
        if (tag.contains(TAG_MAX_HEALTH)) {
            float maxHealth = Math.max(1.0f, tag.getFloat(TAG_MAX_HEALTH));
            AttributeInstance healthAttribute = this.getAttribute(Attributes.MAX_HEALTH);
            if (healthAttribute != null) {
                healthAttribute.setBaseValue(maxHealth);
            }
            float savedHealth = tag.contains("Health") ? tag.getFloat("Health") : maxHealth;
            this.setHealth(Math.max(1.0f, Math.min(savedHealth, maxHealth)));
        }
        if (tag.contains(TAG_SNAPSHOT)) {
            this.loadSnapshot(tag.getCompound(TAG_SNAPSHOT));
        } else {
            this.snapshotData = new NinjaData(true);
            ImpurePlayerModes.reset(this.modeState);
        }
        for (EquipmentSlot slot : EQUIPMENT_SLOTS) {
            this.setDropChance(slot, 0.0f);
        }
        this.setPersistenceRequired();
    }

    /** Spawns the soul-rise particles and sound for a freshly summoned revived player. */
    public static void playSummonEffects(ServerLevel level, ImpurePlayerEntity entity) {
        level.sendParticles(ParticleTypes.SOUL, entity.getX(), entity.getY() + entity.getBbHeight() * 0.5d,
                entity.getZ(), 24, 0.45d, 0.6d, 0.45d, 0.04d);
        level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.7f);
    }
}
