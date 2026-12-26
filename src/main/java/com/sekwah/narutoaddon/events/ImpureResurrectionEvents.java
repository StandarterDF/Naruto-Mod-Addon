package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ImpurePlayerEntity;
import com.sekwah.narutoaddon.entity.ImpureResurrectionSealEntity;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.CloneTacticalPlanner;
import com.sekwah.narutoaddon.entity.ai.ImpureSummonAI;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.CapturedMobScrollItem;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundImpureSummonTimerPacket;
import com.sekwah.narutoaddon.util.MobArts;
import com.sekwah.narutoaddon.util.TechniqueDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Capture and summon machinery for Impure Resurrection.
 *
 * <p>A completed cast opens a capture window on the caster. Any eligible mob killed by the caster,
 * their clones or their techniques during that window leaves no ordinary loot and drops a
 * {@code captured_mob_scroll} bound to the caster. Using such a scroll summons the creature back as
 * an impure summon under the caster's side, paying an upkeep that ramps with its age and granting
 * combat buffs scaled by Impure Resurrection mastery. A summon that dies or is dismissed returns
 * its scroll with the health it had left, unless its own owner killed it.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class ImpureResurrectionEvents {

    public static final String WINDOW_UNTIL_TAG = "narutoaddon:impure_capture_until";
    public static final String CHANNEL_START_X = "narutoaddon:impure_channel_x";
    public static final String CHANNEL_START_Y = "narutoaddon:impure_channel_y";
    public static final String CHANNEL_START_Z = "narutoaddon:impure_channel_z";
    public static final String CHANNEL_CANCEL = "narutoaddon:impure_channel_cancel";

    public static final String SUMMON_OWNER_TAG = "narutoaddon:impure_summon_owner";
    public static final String SUMMON_OWNER_NAME_TAG = "narutoaddon:impure_summon_owner_name";
    public static final String SUMMON_SPAWNED_AT_TAG = "narutoaddon:impure_summon_spawned_at";

    private static final String FORGE_DATA_TAG = "ForgeData";

    /** Upkeep at the moment of summoning, chakra per second. */
    public static final float UPKEEP_BASE_PER_SECOND = 0.5f;
    /** Additional upkeep for every second the summon lives, chakra per second. */
    public static final float UPKEEP_RAMP_PER_SECOND = 0.05f;

    private static final Set<String> VOLATILE_KEYS = Set.of(
            "Pos", "Motion", "Rotation", "UUID", "UUIDMost", "UUIDLeast", "id", "FallDistance",
            "Air", "TicksFrozen", "FallFlying", "SleepingX", "SleepingY", "SleepingZ",
            "PortalCooldown", "Dimension", "World", "TileX", "TileY", "TileZ", "DeathTime",
            "HurtTime", "HurtByTimestamp", "AbsorptionAmount", "Fire", "OnGround", "Invulnerable");

    private static final TagKey<EntityType<?>> FORGE_BOSSES = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation("forge", "bosses"));

    private static final EquipmentSlot[] PLAYER_EQUIPMENT_SLOTS = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static final String PLAYER_TAG_UUID = "UUID";
    private static final String PLAYER_TAG_NAME = "Name";
    private static final String PLAYER_TAG_SKIN = "SkinTextures";
    private static final String PLAYER_TAG_SNAPSHOT = "NinjaData";
    private static final String PLAYER_TAG_EQUIPMENT = "Equipment";
    private static final String PLAYER_TAG_AMMO = "Ammo";
    private static final String PLAYER_TAG_KUNAI = "Kunai";

    private ImpureResurrectionEvents() {
    }

    // -----------------------------------------------------------------------------------------
    // Capture window and channel position
    // -----------------------------------------------------------------------------------------

    public static void openCaptureWindow(Player player, long untilGameTime) {
        player.getPersistentData().putLong(WINDOW_UNTIL_TAG, untilGameTime);
    }

    public static long captureWindowUntil(Player player) {
        return player.getPersistentData().getLong(WINDOW_UNTIL_TAG);
    }

    public static void beginChannel(Player player) {
        CompoundTag data = player.getPersistentData();
        data.remove(CHANNEL_CANCEL);
        data.putDouble(CHANNEL_START_X, player.getX());
        data.putDouble(CHANNEL_START_Y, player.getY());
        data.putDouble(CHANNEL_START_Z, player.getZ());
    }

    public static void clearChannelTags(Player player) {
        CompoundTag data = player.getPersistentData();
        data.remove(CHANNEL_CANCEL);
        data.remove(CHANNEL_START_X);
        data.remove(CHANNEL_START_Y);
        data.remove(CHANNEL_START_Z);
    }

    public static boolean isChannelCancelled(Player player) {
        return player.getPersistentData().getBoolean(CHANNEL_CANCEL);
    }

    public static void markChannelCancelled(Player player) {
        player.getPersistentData().putBoolean(CHANNEL_CANCEL, true);
    }

    public static boolean hasChannelMoved(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(CHANNEL_START_X)) {
            return false;
        }
        double dx = player.getX() - data.getDouble(CHANNEL_START_X);
        double dy = player.getY() - data.getDouble(CHANNEL_START_Y);
        double dz = player.getZ() - data.getDouble(CHANNEL_START_Z);
        return dx * dx + dy * dy + dz * dz > 0.0625d;
    }

    // -----------------------------------------------------------------------------------------
    // Summon identity and attribution
    // -----------------------------------------------------------------------------------------

    public static boolean isSummon(@Nullable Entity entity) {
        return entity != null && !MobArts.isMobClone(entity)
                && entity.getPersistentData().contains(SUMMON_OWNER_TAG);
    }

    /**
     * Removes markers that belong to whatever controls a body rather than to the body itself:
     * impure-summon ownership, bounty-contract identity and mob-clone identity. A shadow clone
     * copies its creator's saved data and a captured scroll stores the body's data, so neither may
     * keep the creator's contract or summon binding.
     */
    public static void stripInheritedTags(CompoundTag data) {
        data.remove(SUMMON_OWNER_TAG);
        data.remove(SUMMON_OWNER_NAME_TAG);
        data.remove(SUMMON_SPAWNED_AT_TAG);
        data.remove(MobArts.TAG_CONTRACT_BOSS);
        data.remove(MobArts.TAG_CONTRACT_ID);
        data.remove(MobArts.TAG_CONTRACT_OWNER);
        data.remove(MobArts.TAG_CONTRACT_TIER);
        data.remove(MobArts.TAG_CONTRACT_SEED);
        data.remove(MobArts.TAG_CONTRACT_XP);
        data.remove(MobArts.TAG_CONTRACT_REWARD);
        data.remove(MobArts.TAG_CLONE);
        data.remove(MobArts.TAG_CLONE_OWNER);
        data.remove(MobArts.TAG_CLONE_UNTIL);
    }

    @Nullable
    public static UUID summonOwner(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        String raw = entity.getPersistentData().getString(SUMMON_OWNER_TAG);
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** @return the player UUID credited with a kill, including clones and owned projectiles. */
    @Nullable
    public static UUID attributedOwner(@Nullable DamageSource source) {
        if (source == null) {
            return null;
        }
        UUID owner = ownerOfAttacker(source.getEntity());
        if (owner == null) {
            owner = ownerOfAttacker(source.getDirectEntity());
        }
        return owner;
    }

    @Nullable
    private static UUID ownerOfAttacker(@Nullable Entity entity) {
        return ownerOfAttacker(entity, 0);
    }

    @Nullable
    private static UUID ownerOfAttacker(@Nullable Entity entity, int depth) {
        if (entity == null || depth > 8) {
            return null;
        }
        if (entity instanceof Player player) {
            return player.getUUID();
        }
        if (entity instanceof ShadowCloneEntity clone) {
            return clone.getOwnerUUID().orElse(null);
        }
        if (entity instanceof Projectile projectile) {
            Entity shooter = projectile.getOwner();
            if (shooter != null && shooter != entity) {
                UUID nested = ownerOfAttacker(shooter, depth + 1);
                if (nested != null) {
                    return nested;
                }
            }
        }
        // Check the impure-summon tag before OwnableEntity: an untamed wolf or horse is an
        // OwnableEntity with a null owner UUID, yet once bound it is still the caster's summon.
        UUID summonOwner = summonOwner(entity);
        if (summonOwner != null) {
            return summonOwner;
        }
        if (MobArts.isMobClone(entity)) {
            Entity controller = mobCloneController(entity);
            if (controller != null && controller != entity) {
                UUID nested = ownerOfAttacker(controller, depth + 1);
                if (nested != null) {
                    return nested;
                }
            }
        }
        if (entity instanceof OwnableEntity ownable) {
            return ownable.getOwnerUUID();
        }
        return null;
    }

    /** Resolves the creator a mob's shadow clone belongs to, or null when it is gone. */
    @Nullable
    private static Entity mobCloneController(Entity clone) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return null;
        }
        String raw = clone.getPersistentData().getString(MobArts.TAG_CLONE_OWNER);
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return level.getEntity(UUID.fromString(raw));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Nullable
    private static UUID creditedOwner(LivingEntity victim, DamageSource source) {
        UUID owner = attributedOwner(source);
        if (owner == null) {
            LivingEntity credit = victim.getKillCredit();
            if (credit != null) {
                owner = ownerOfAttacker(credit);
            }
        }
        return owner;
    }

    public static boolean isBoss(Entity entity) {
        return entity instanceof EnderDragon || entity instanceof WitherBoss
                || entity instanceof Warden || entity.getType().is(FORGE_BOSSES);
    }

    private static boolean isEligibleCapture(LivingEntity entity) {
        if (!(entity instanceof Mob mob) || entity instanceof Player) {
            return false;
        }
        if (MobArts.isMobClone(mob) || isSummon(mob) || isBoss(mob)) {
            return false;
        }
        if (mob instanceof TamableAnimal tame && tame.isTame()) {
            return false;
        }
        if (mob instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) {
            return false;
        }
        return true;
    }

    // -----------------------------------------------------------------------------------------
    // Scroll building and summoning
    // -----------------------------------------------------------------------------------------

    public static void stripVolatile(CompoundTag tag) {
        for (String key : new ArrayList<>(tag.getAllKeys())) {
            if (VOLATILE_KEYS.contains(key)) {
                tag.remove(key);
            }
        }
    }

    public static ItemStack createScroll(Entity mob, UUID ownerUuid, String ownerName,
                                         float health, float maxHealth) {
        ItemStack stack = new ItemStack(NarutoItems.CAPTURED_MOB_SCROLL.get());
        CompoundTag tag = stack.getOrCreateTag();
        ResourceLocation typeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        tag.putString(CapturedMobScrollItem.TAG_MOB_TYPE, typeId == null ? "" : typeId.toString());
        CompoundTag mobTag = new CompoundTag();
        mob.saveWithoutId(mobTag);
        stripVolatile(mobTag);
        CompoundTag forgeData = mobTag.getCompound(FORGE_DATA_TAG).copy();
        if (!forgeData.isEmpty()) {
            stripInheritedTags(forgeData);
            if (forgeData.isEmpty()) {
                mobTag.remove(FORGE_DATA_TAG);
            } else {
                mobTag.put(FORGE_DATA_TAG, forgeData);
            }
        }
        tag.put(CapturedMobScrollItem.TAG_MOB_NBT, mobTag);
        tag.putFloat(CapturedMobScrollItem.TAG_MAX_HEALTH, Math.max(1.0f, maxHealth));
        tag.putFloat(CapturedMobScrollItem.TAG_HEALTH,
                Math.max(0.0f, Math.min(health, Math.max(1.0f, maxHealth))));
        tag.putString(CapturedMobScrollItem.TAG_OWNER_UUID, ownerUuid.toString());
        tag.putString(CapturedMobScrollItem.TAG_OWNER_NAME, ownerName == null ? "" : ownerName);
        tag.putString(CapturedMobScrollItem.TAG_MOB_NAME,
                Component.Serializer.toJson(mob.getDisplayName()));
        return stack;
    }

    public static ItemStack createPlayerScroll(ServerPlayer victim, UUID ownerUuid, String ownerName,
                                               float health, float maxHealth) {
        String skin = "";
        for (var property : victim.getGameProfile().getProperties().get("textures")) {
            if (property != null && property.getValue() != null) {
                skin = property.getValue();
                break;
            }
        }
        CompoundTag snapshot = new CompoundTag();
        var data = victim.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data != null) {
            snapshot = data.serializeSyncNBT();
        }
        CompoundTag equipment = new CompoundTag();
        for (EquipmentSlot slot : PLAYER_EQUIPMENT_SLOTS) {
            ItemStack stack = victim.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                equipment.put(slot.getName(), stack.save(new CompoundTag()));
            }
        }
        ItemStack ammo = ItemStack.EMPTY;
        int arrows = 0;
        for (int i = 0; i < victim.getInventory().getContainerSize(); i++) {
            ItemStack stack = victim.getInventory().getItem(i);
            if (!stack.isEmpty() && (stack.is(ItemTags.ARROWS) || stack.getItem() instanceof ArrowItem)) {
                if (ammo.isEmpty()) {
                    ammo = stack.copy();
                }
                arrows += stack.getCount();
            }
        }
        ItemStack quiverArrow = com.sekwah.narutoaddon.compat.QuiverCompat.firstArrow(victim);
        int quiverCount = com.sekwah.narutoaddon.compat.QuiverCompat.countArrows(victim);
        if (!quiverArrow.isEmpty() && quiverCount > 0) {
            if (ammo.isEmpty()) {
                ammo = quiverArrow;
            }
            arrows += quiverCount;
        }
        if (!ammo.isEmpty() && arrows > 0) {
            ammo.setCount(Math.min(arrows, 127));
        } else {
            ammo = ItemStack.EMPTY;
        }
        int kunai = 0;
        for (ItemStack stack : victim.getInventory().items) {
            if (isKunai(stack)) {
                kunai += stack.getCount();
            }
        }
        for (ItemStack stack : victim.getInventory().offhand) {
            if (isKunai(stack)) {
                kunai += stack.getCount();
            }
        }
        kunai += com.sekwah.narutoaddon.compat.CuriosCompat.count(victim, NarutoItems.KUNAI.get());
        ItemStack kunaiStack = kunai > 0
                ? new ItemStack(NarutoItems.KUNAI.get(), Math.min(kunai, 32)) : ItemStack.EMPTY;
        return buildPlayerScroll(victim.getUUID(), victim.getGameProfile().getName(), skin, snapshot,
                equipment, ammo, kunaiStack, victim.getDisplayName(), ownerUuid, ownerName, health, maxHealth);
    }

    public static ItemStack createPlayerScrollFromEntity(ImpurePlayerEntity entity, UUID ownerUuid,
                                                         String ownerName, float health, float maxHealth) {
        UUID capturedId = entity.getCapturedUUID().orElse(entity.getUUID());
        CompoundTag snapshot = new CompoundTag();
        var data = entity.getSnapshotData();
        if (data != null) {
            snapshot = data.serializeSyncNBT();
        }
        CompoundTag equipment = new CompoundTag();
        for (EquipmentSlot slot : PLAYER_EQUIPMENT_SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                equipment.put(slot.getName(), stack.save(new CompoundTag()));
            }
        }
        ItemStack ammo = entity.getAmmo().copy();
        int kunaiCount = entity.getThrowableKunaiCount();
        ItemStack kunai = kunaiCount > 0
                ? new ItemStack(NarutoItems.KUNAI.get(), Math.min(kunaiCount, 32)) : ItemStack.EMPTY;
        return buildPlayerScroll(capturedId, entity.getCapturedName(), entity.getSkinTextures(),
                snapshot, equipment, ammo, kunai, entity.getDisplayName(), ownerUuid, ownerName,
                health, maxHealth);
    }

    private static boolean isKunai(ItemStack stack) {
        return !stack.isEmpty() && stack.is(NarutoItems.KUNAI.get());
    }

    private static ItemStack buildPlayerScroll(UUID capturedId, String capturedName, String skin,
                                               CompoundTag snapshot, CompoundTag equipment, ItemStack ammo,
                                               ItemStack kunai, Component displayName, UUID ownerUuid,
                                               String ownerName, float health, float maxHealth) {
        ItemStack stack = new ItemStack(NarutoItems.CAPTURED_MOB_SCROLL.get());
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(CapturedMobScrollItem.TAG_MOB_TYPE, "minecraft:player");
        tag.putFloat(CapturedMobScrollItem.TAG_MAX_HEALTH, Math.max(1.0f, maxHealth));
        tag.putFloat(CapturedMobScrollItem.TAG_HEALTH,
                Math.max(0.0f, Math.min(health, Math.max(1.0f, maxHealth))));
        tag.putString(CapturedMobScrollItem.TAG_OWNER_UUID, ownerUuid.toString());
        tag.putString(CapturedMobScrollItem.TAG_OWNER_NAME, ownerName == null ? "" : ownerName);
        tag.putString(CapturedMobScrollItem.TAG_MOB_NAME, Component.Serializer.toJson(displayName));
        CompoundTag playerTag = new CompoundTag();
        playerTag.putUUID(PLAYER_TAG_UUID, capturedId);
        playerTag.putString(PLAYER_TAG_NAME, capturedName == null ? "" : capturedName);
        playerTag.putString(PLAYER_TAG_SKIN, skin == null ? "" : skin);
        playerTag.put(PLAYER_TAG_SNAPSHOT, snapshot);
        playerTag.put(PLAYER_TAG_EQUIPMENT, equipment);
        if (ammo != null && !ammo.isEmpty()) {
            playerTag.put(PLAYER_TAG_AMMO, ammo.save(new CompoundTag()));
        }
        if (kunai != null && !kunai.isEmpty()) {
            playerTag.put(PLAYER_TAG_KUNAI, kunai.save(new CompoundTag()));
        }
        tag.put(CapturedMobScrollItem.TAG_PLAYER_DATA, playerTag);
        return stack;
    }

    /**
     * Starts the one-second seal ritual in front of the caster. The seal keeps a copy of the scroll
     * and summons it when the countdown ends; the caller consumes the original stack and its chakra
     * only when this returns true. Fails without placing a seal if the scroll cannot be summoned.
     */
    public static boolean beginSummonFromScroll(ServerLevel level, ServerPlayer player, ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return false;
        }
        boolean playerScroll = CapturedMobScrollItem.isPlayerScroll(stack);
        Entity probe;
        if (playerScroll) {
            Entity created = NarutoEntities.IMPURE_PLAYER.get().create(level);
            if (!(created instanceof ImpurePlayerEntity)) {
                return false;
            }
            probe = created;
        } else {
            ResourceLocation typeId = ResourceLocation.tryParse(tag.getString(CapturedMobScrollItem.TAG_MOB_TYPE));
            EntityType<?> type = typeId == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(typeId);
            if (type == null) {
                return false;
            }
            Entity created = type.create(level);
            if (!(created instanceof Mob probeMob)) {
                return false;
            }
            // Load the saved body first: a slime or magma cube takes its real hitbox from the tag,
            // and the placement test has to use that same size.
            CompoundTag mobTag = tag.getCompound(CapturedMobScrollItem.TAG_MOB_NBT).copy();
            stripVolatile(mobTag);
            probeMob.load(mobTag);
            probe = probeMob;
        }
        Vec3 spot = summonSpot(level, player, probe);
        ImpureResurrectionSealEntity seal = new ImpureResurrectionSealEntity(level, player, stack, playerScroll,
                spot.x, spot.y, spot.z, player.getYRot());
        return level.addFreshEntity(seal);
    }

    /** Picks the spot two blocks ahead of the caster, falling back to their own feet if blocked. */
    private static Vec3 summonSpot(ServerLevel level, ServerPlayer player, Entity body) {
        Vec3 look = player.getLookAngle();
        double x = player.getX() + look.x * 2.0d;
        double y = player.getY();
        double z = player.getZ() + look.z * 2.0d;
        body.moveTo(x, y, z, player.getYRot(), 0.0f);
        if (!level.noCollision(body, body.getBoundingBox())) {
            body.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0f);
        }
        return body.position();
    }

    /** Spawns the captured player servant at the spot the seal marked. Returns false on failure. */
    public static boolean summonPlayerFromScroll(ServerLevel level, ServerPlayer player, ItemStack stack,
                                                  double x, double y, double z, float yaw) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !CapturedMobScrollItem.isPlayerScroll(stack)) {
            return false;
        }
        Entity created = NarutoEntities.IMPURE_PLAYER.get().create(level);
        if (!(created instanceof ImpurePlayerEntity revived)) {
            return false;
        }
        CompoundTag playerTag = tag.getCompound(CapturedMobScrollItem.TAG_PLAYER_DATA).copy();
        revived.initFromScroll(player, tag, playerTag);
        revived.moveTo(x, y, z, yaw, 0.0f);
        revived.setPersistenceRequired();
        revived.getPersistentData().putString(SUMMON_OWNER_TAG, player.getStringUUID());
        revived.getPersistentData().putString(SUMMON_OWNER_NAME_TAG, player.getScoreboardName());
        revived.getPersistentData().putLong(SUMMON_SPAWNED_AT_TAG, level.getGameTime());
        refreshEternalEffect(revived, MobEffects.REGENERATION, 0);
        if (!level.addFreshEntity(revived)) {
            return false;
        }
        CloneTacticalPlanner.onSpawned(revived, player);
        sendSummonMarker(player, revived.getId(), true);
        ImpurePlayerEntity.playSummonEffects(level, revived);
        return true;
    }

    /** Spawns the creature stored in the scroll at the spot the seal marked. Returns false on failure. */
    public static boolean summonFromScroll(ServerLevel level, ServerPlayer player, ItemStack stack,
                                            double x, double y, double z, float yaw) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return false;
        }
        ResourceLocation typeId = ResourceLocation.tryParse(tag.getString(CapturedMobScrollItem.TAG_MOB_TYPE));
        EntityType<?> type = typeId == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(typeId);
        if (type == null) {
            return false;
        }
        Entity created = type.create(level);
        if (!(created instanceof Mob mob)) {
            return false;
        }
        CompoundTag mobTag = tag.getCompound(CapturedMobScrollItem.TAG_MOB_NBT).copy();
        stripVolatile(mobTag);
        mob.load(mobTag);
        // Old scrolls may still carry the contract or ownership markers of the body's former
        // life; the summon is the owner's servant and must not be a bounty target or another
        // caster's servant.
        stripInheritedTags(mob.getPersistentData());
        // The scroll keeps the body, not the fight it died in: drop any old target so the summon
        // starts out beside its owner as a fresh servant.
        mob.setTarget(null);
        mob.setLastHurtByMob(null);
        mob.setLastHurtMob(null);
        mob.setAggressive(false);
        mob.moveTo(x, y, z, yaw, 0.0f);
        float savedHealth = CapturedMobScrollItem.getHealth(stack);
        float maxHealth = mob.getMaxHealth();
        mob.setHealth(Math.max(1.0f, Math.min(savedHealth, maxHealth)));
        mob.setPersistenceRequired();
        mob.getPersistentData().putString(SUMMON_OWNER_TAG, player.getStringUUID());
        mob.getPersistentData().putString(SUMMON_OWNER_NAME_TAG, player.getScoreboardName());
        mob.getPersistentData().putLong(SUMMON_SPAWNED_AT_TAG, level.getGameTime());
        refreshEternalEffect(mob, MobEffects.REGENERATION, 0);
        // Replace the mob's own target selectors with clone-like defensive goals and a follow goal
        // before it enters the world so it never spends a tick hunting everything on its own.
        ImpureSummonAI.ensureGoals(mob);
        if (!level.addFreshEntity(mob)) {
            return false;
        }
        sendSummonMarker(player, mob.getId(), true);
        level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5d, mob.getZ(),
                24, 0.45d, 0.6d, 0.45d, 0.04d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.7f);
        return true;
    }

    private static void giveOrDrop(ServerPlayer owner, ServerLevel level, Entity at, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!owner.getInventory().add(stack)) {
            Block.popResource(level, at.blockPosition(), stack);
        }
    }

    /**
     * Chakra per second every living impure summon of this owner drains, with the same ramp and
     * mastery price the tick handler charges. The HUD forecast needs the sum so the countdown
     * includes the upkeep the summons will actually take out of the bar.
     */
    public static float forecastUpkeepPerSecond(ServerPlayer owner, INinjaData ownerData) {
        if (owner == null || ownerData == null) {
            return 0.0f;
        }
        MinecraftServer server = owner.getServer();
        if (server == null) {
            return 0.0f;
        }
        float perSecond = 0.0f;
        for (ServerLevel level : server.getAllLevels()) {
            long now = level.getGameTime();
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof LivingEntity living) || living.isRemoved()
                        || !isSummon(living) || !owner.getUUID().equals(summonOwner(living))) {
                    continue;
                }
                long spawnedAt = living.getPersistentData().getLong(SUMMON_SPAWNED_AT_TAG);
                float elapsedSeconds = Math.max(0.0f, (now - spawnedAt) / 20.0f);
                float secondsCost = UPKEEP_BASE_PER_SECOND + UPKEEP_RAMP_PER_SECOND * elapsedSeconds;
                perSecond += Mastery.cost(ownerData, NarutoAbilities.IMPURE_RESURRECTION.get(),
                        secondsCost / 20.0f) * 20.0f;
            }
        }
        return perSecond;
    }

    /** Recalls every summon of the owner back into its scroll. */
    public static int dismissAll(ServerPlayer owner, boolean returnScrolls) {
        MinecraftServer server = owner.getServer();
        if (server == null) {
            return 0;
        }
        int count = 0;
        for (ServerLevel level : server.getAllLevels()) {
            List<LivingEntity> summons = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity living && !living.isRemoved()
                        && isSummon(living)
                        && owner.getUUID().equals(summonOwner(living))) {
                    summons.add(living);
                }
            }
            for (LivingEntity summon : summons) {
                if (returnScrolls) {
                    String ownerName = summon.getPersistentData().getString(SUMMON_OWNER_NAME_TAG);
                    if (ownerName.isEmpty()) {
                        ownerName = owner.getScoreboardName();
                    }
                    ItemStack scroll = summon instanceof ImpurePlayerEntity playerSummon
                            ? createPlayerScrollFromEntity(playerSummon, owner.getUUID(), ownerName,
                                    playerSummon.getHealth(), playerSummon.getMaxHealth())
                            : createScroll(summon, owner.getUUID(), ownerName,
                                    summon.getHealth(), summon.getMaxHealth());
                    giveOrDrop(owner, level, summon, scroll);
                }
                sendSummonMarker(owner, summon.getId(), false);
                summon.discard();
                count++;
            }
        }
        return count;
    }

    // -----------------------------------------------------------------------------------------
    // Name-tag marker sync
    // -----------------------------------------------------------------------------------------

    private static void sendSummonMarker(ServerPlayer owner, int entityId, boolean active) {
        if (owner != null) {
            PacketHandler.sendToPlayer(
                    new ClientboundImpureSummonTimerPacket(entityId, active), owner);
        }
    }

    private static void notifyOwnerMarker(Entity summon, boolean active) {
        UUID ownerId = summonOwner(summon);
        if (ownerId == null) {
            return;
        }
        MinecraftServer server = summon.level().getServer();
        if (server == null) {
            return;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        if (owner != null) {
            sendSummonMarker(owner, summon.getId(), active);
        }
    }

    // -----------------------------------------------------------------------------------------
    // Events
    // -----------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || entity.isRemoved() || !isSummon(entity)) {
            return;
        }
        if (!(entity.level() instanceof ServerLevel level) || !(entity instanceof Mob mob)) {
            return;
        }
        if (!(mob instanceof ShadowCloneEntity)) {
            ImpureSummonAI.ensureGoals(mob);
        }
        UUID ownerId = summonOwner(entity);
        if (ownerId == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        ServerPlayer owner = server == null ? null : server.getPlayerList().getPlayer(ownerId);
        if (owner == null) {
            return;
        }
        INinjaData ownerData = owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        long now = level.getGameTime();
        long spawnedAt = entity.getPersistentData().getLong(SUMMON_SPAWNED_AT_TAG);
        float elapsedSeconds = Math.max(0.0f, (now - spawnedAt) / 20.0f);
        float mastery = 0.0f;
        if (ownerData != null) {
            mastery = Mastery.level(ownerData, NarutoAbilities.IMPURE_RESURRECTION.get());
            float perSecond = UPKEEP_BASE_PER_SECOND + UPKEEP_RAMP_PER_SECOND * elapsedSeconds;
            float perTick = Mastery.cost(ownerData, NarutoAbilities.IMPURE_RESURRECTION.get(),
                    perSecond / 20.0f);
            if (ownerData.getChakra() <= 0.0f || ownerData.getChakra() < perTick) {
                int dismissed = dismissAll(owner, true);
                if (dismissed > 0) {
                    owner.displayClientMessage(Component.translatable(
                            "jutsu.impure_resurrection.dismissed_nochakra").withStyle(ChatFormatting.RED), true);
                }
                return;
            }
            ownerData.useChakra(perTick, 20);
        }
        // Regeneration I stays on an impure summon for as long as it is spawned.
        if (mob.tickCount % 20 == 0) {
            refreshEternalEffect(mob, MobEffects.REGENERATION, 0);
        }
        // Buffs by mastery: none below half, tier I from half, tier II at full mastery.
        if (mob.tickCount % 20 == 0) {
            float masteryNorm = Math.max(0.0f, Math.min(1.0f, mastery / Mastery.FULL_LEVEL));
            int tier = masteryNorm >= 1.0f ? 2 : (masteryNorm >= 0.5f ? 1 : 0);
            if (tier >= 1) {
                refreshEffect(mob, MobEffects.DAMAGE_BOOST, 45, tier - 1);
                refreshEffect(mob, MobEffects.MOVEMENT_SPEED, 45, tier - 1);
            }
            if (tier >= 2) {
                refreshEffect(mob, MobEffects.DAMAGE_RESISTANCE, 45, 0);
            }
        }
        // Safety net for a target loaded from NBT or set by an outside AI: the event gate below
        // stops any new attempt to target the owner's side, this clears one that was already there.
        LivingEntity target = mob.getTarget();
        if (target != null && (!target.isAlive() || target.level() != mob.level()
                || isAllyOfSummon(mob, target))) {
            mob.setTarget(null);
            target = null;
        }
        if (mob.tickCount % 10 == 0) {
            if (target == null || !target.isAlive()) {
                LivingEntity preferred = preferredTarget(owner, mob);
                if (preferred != null) {
                    mob.setTarget(preferred);
                }
            }
        }
    }

    private static void refreshEternalEffect(LivingEntity entity, net.minecraft.world.effect.MobEffect effect,
                                             int amplifier) {
        MobEffectInstance current = entity.getEffect(effect);
        if (current == null || current.getAmplifier() != amplifier
                || current.getDuration() < 1_000_000) {
            entity.addEffect(new MobEffectInstance(effect, Integer.MAX_VALUE, amplifier, false, false));
        }
    }

    private static void refreshEffect(LivingEntity entity, net.minecraft.world.effect.MobEffect effect,
                                      int duration, int amplifier) {
        MobEffectInstance current = entity.getEffect(effect);
        if (current == null || current.getDuration() < 20 || current.getAmplifier() != amplifier) {
            entity.addEffect(new MobEffectInstance(effect, duration, amplifier, false, false));
        }
    }

    @Nullable
    private static LivingEntity preferredTarget(ServerPlayer owner, Mob mob) {
        for (LivingEntity candidate : new LivingEntity[]{owner.getLastHurtByMob(), owner.getLastHurtMob()}) {
            if (candidate != null && candidate.isAlive() && candidate.level() == mob.level()
                    && ImpureSummonAI.isThreat(mob, candidate) && mob.canAttack(candidate)) {
                return candidate;
            }
        }
        if (owner.level() == mob.level()) {
            for (Mob nearby : owner.level().getEntitiesOfClass(Mob.class,
                    owner.getBoundingBox().inflate(16.0d),
                    e -> e != mob && e.isAlive() && ImpureSummonAI.isThreat(mob, e)
                            && e.getTarget() == owner && mob.hasLineOfSight(e))) {
                return nearby;
            }
        }
        return null;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDrops(LivingDropsEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        if (entity instanceof Player victim) {
            handlePlayerCapture(victim, event, level);
            return;
        }
        if (isSummon(entity)) {
            if (entity instanceof ImpurePlayerEntity) {
                // The revived player's die() drops its own scroll before the smoke clears.
                return;
            }
            UUID ownerId = summonOwner(entity);
            if (ownerId == null) {
                return;
            }
            UUID killer = creditedOwner(entity, event.getSource());
            String ownerName = entity.getPersistentData().getString(SUMMON_OWNER_NAME_TAG);
            if (ownerName.isEmpty()) {
                ServerPlayer online = level.getServer() == null ? null
                        : level.getServer().getPlayerList().getPlayer(ownerId);
                if (online != null) {
                    ownerName = online.getScoreboardName();
                }
            }
            // A bound summon never leaves ordinary loot: its body is the scroll itself.
            event.getDrops().clear();
            if (ownerId.equals(killer)) {
                // The owner destroyed their own summon: the scroll is gone.
                return;
            }
            ItemStack scroll = createScroll(entity, ownerId, ownerName, 0.0f, entity.getMaxHealth());
            event.getDrops().add(new ItemEntity(level, entity.getX(), entity.getY(), entity.getZ(), scroll));
            return;
        }
        if (!isEligibleCapture(entity)) {
            return;
        }
        UUID ownerId = creditedOwner(entity, event.getSource());
        if (ownerId == null) {
            return;
        }
        ServerPlayer owner = level.getServer() == null ? null
                : level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null) {
            return;
        }
        long until = captureWindowUntil(owner);
        if (until <= 0L || level.getGameTime() >= until) {
            return;
        }
        float maxHealth = entity.getMaxHealth();
        ItemStack scroll = createScroll(entity, owner.getUUID(), owner.getScoreboardName(),
                maxHealth, maxHealth);
        event.getDrops().clear();
        event.getDrops().add(new ItemEntity(level, entity.getX(), entity.getY(), entity.getZ(), scroll));
    }

    private static void handlePlayerCapture(Player victim, LivingDropsEvent event, ServerLevel level) {
        if (!(victim instanceof ServerPlayer victimPlayer)
                || victimPlayer.isCreative() || victimPlayer.isSpectator()) {
            return;
        }
        UUID ownerId = creditedOwner(victimPlayer, event.getSource());
        if (ownerId == null || ownerId.equals(victimPlayer.getUUID())) {
            return;
        }
        ServerPlayer owner = level.getServer() == null ? null
                : level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null) {
            return;
        }
        long until = captureWindowUntil(owner);
        if (until <= 0L || level.getGameTime() >= until) {
            return;
        }
        float maxHealth = victimPlayer.getMaxHealth();
        ItemStack scroll = createPlayerScroll(victimPlayer, owner.getUUID(), owner.getScoreboardName(),
                maxHealth, maxHealth);
        event.getDrops().add(new ItemEntity(level, victimPlayer.getX(), victimPlayer.getY(),
                victimPlayer.getZ(), scroll));
    }

    /** Drops the scroll of a defeated revived player unless the owner destroyed their own servant. */
    public static void onImpurePlayerDeath(ImpurePlayerEntity entity, DamageSource source) {
        if (entity == null || entity.level().isClientSide
                || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        UUID ownerId = summonOwner(entity);
        if (ownerId == null) {
            return;
        }
        UUID killer = creditedOwner(entity, source);
        String ownerName = entity.getPersistentData().getString(SUMMON_OWNER_NAME_TAG);
        if (ownerName.isEmpty()) {
            ServerPlayer online = level.getServer() == null ? null
                    : level.getServer().getPlayerList().getPlayer(ownerId);
            if (online != null) {
                ownerName = online.getScoreboardName();
            }
        }
        if (!ownerId.equals(killer)) {
            ItemStack scroll = createPlayerScrollFromEntity(entity, ownerId, ownerName,
                    0.0f, entity.getMaxHealth());
            level.addFreshEntity(new ItemEntity(level, entity.getX(), entity.getY(), entity.getZ(), scroll));
        }
        notifyOwnerMarker(entity, false);
    }

    /**
     * Refuses target changes that would make an impure summon go after its owner, their clones,
     * friends or allied summons. Vanilla targeting goals and brain behaviours both report here
     * before setting a target, so the summon never takes an ally as its target in the first place.
     */
    @SubscribeEvent
    public static void onTargetChange(LivingChangeTargetEvent event) {
        Entity entity = event.getEntity();
        if (entity.level().isClientSide || !isSummon(entity)) {
            return;
        }
        LivingEntity newTarget = event.getNewTarget();
        if (newTarget == null) {
            return;
        }
        if (entity instanceof Mob mob) {
            if (!ImpureSummonAI.isAllowedTargetChange(mob, newTarget)) {
                event.setCanceled(true);
            }
        } else if (isAllyOfSummon(entity, newTarget)) {
            event.setCanceled(true);
        }
    }

    /** Keeps owners, clones and allies from hurting their own summons and vice versa. */
    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        Entity victim = event.getEntity();
        DamageSource damage = event.getSource();
        if (blocksAllyHit(victim, damage.getEntity())
                || blocksAllyHit(victim, damage.getDirectEntity())) {
            event.setCanceled(true);
        }
    }

    /**
     * Second gate at the hurt event (HIGHEST, before any other listener): some techniques deal
     * anonymous magic damage (no source entity) or hit from inside their own cast body. If the
     * running caster is the summon's owner or ally, the blow is still refused outright instead of
     * leaking a fraction through.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        DamageSource damage = event.getSource();
        if (blocksAllyHit(victim, damage.getEntity())
                || blocksAllyHit(victim, damage.getDirectEntity())) {
            event.setCanceled(true);
            return;
        }
        if (isSummon(victim)) {
            Player caster = TechniqueDamage.currentCaster();
            if (caster != null && isAllyOfSummon(victim, caster)) {
                event.setCanceled(true);
            }
        }
    }

    private static boolean blocksAllyHit(Entity victim, @Nullable Entity attacker) {
        if (attacker == null) {
            return false;
        }
        if (isSummon(victim) && isAllyOfSummon(victim, attacker)) {
            return true;
        }
        return isSummon(attacker) && isAllyOfSummon(attacker, victim);
    }

    public static boolean isAllyOfSummon(Entity summon, Entity attacker) {
        UUID ownerId = summonOwner(summon);
        if (ownerId == null && attacker instanceof Entity) {
            ownerId = summonOwner(attacker);
            Entity other = summon;
            return isOwnedByOrAlly(ownerId, other) || Friends.isOwnSide(summon, attacker);
        }
        if (ownerId == null) {
            return false;
        }
        if (attacker instanceof Player p && p.getUUID().equals(ownerId)) {
            return true;
        }
        if (attacker instanceof ShadowCloneEntity clone) {
            return clone.getOwnerUUID().map(ownerId::equals).orElse(false);
        }
        if (isSummon(attacker)) {
            UUID otherOwner = summonOwner(attacker);
            if (ownerId.equals(otherOwner)) {
                return true;
            }
            // Friends of the owner own allied summons too.
            return Friends.areFriends(summon.level().getServer(), ownerId, otherOwner);
        }
        UUID attackerOwner = ownerOfAttacker(attacker);
        if (attackerOwner != null) {
            return ownerId.equals(attackerOwner)
                    || Friends.areFriends(summon.level().getServer(), ownerId, attackerOwner);
        }
        return isOwnedByOrAlly(ownerId, attacker);
    }

    private static boolean isOwnedByOrAlly(UUID ownerId, Entity candidate) {
        UUID candidateOwner = ownerOfAttacker(candidate);
        return candidateOwner != null && candidateOwner.equals(ownerId);
    }

    /**
     * Used by {@link Friends#isOwnSide} so all of the mod's area filters treat an impure summon as
     * part of its owner's side and friends' summons as allied.
     */
    public static boolean isOwnSideSummon(@Nullable Entity source, @Nullable Entity candidate) {
        if (source == null || candidate == null) {
            return false;
        }
        UUID sourceOwner = ownerIdOf(source);
        UUID candidateOwner = ownerIdOf(candidate);
        if (sourceOwner == null || candidateOwner == null) {
            return false;
        }
        return sourceOwner.equals(candidateOwner)
                || Friends.areFriends(source.level().getServer(), sourceOwner, candidateOwner);
    }

    @Nullable
    private static UUID ownerIdOf(@Nullable Entity entity) {
        return ownerIdOf(entity, 0);
    }

    @Nullable
    private static UUID ownerIdOf(@Nullable Entity entity, int depth) {
        if (entity == null || depth > 8) {
            return null;
        }
        UUID summon = summonOwner(entity);
        if (summon != null) {
            return summon;
        }
        if (entity instanceof Player player) {
            return player.getUUID();
        }
        if (entity instanceof ShadowCloneEntity clone) {
            return clone.getOwnerUUID().orElse(null);
        }
        if (MobArts.isMobClone(entity)) {
            Entity controller = mobCloneController(entity);
            if (controller != null && controller != entity) {
                UUID nested = ownerIdOf(controller, depth + 1);
                if (nested != null) {
                    return nested;
                }
            }
        }
        if (entity instanceof OwnableEntity ownable) {
            return ownable.getOwnerUUID();
        }
        return null;
    }

    /** An offline owner's summons are not left running for free in the world. */
    @SubscribeEvent
    public static void onPlayerLoggedOut(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            dismissAll(player, true);
        }
    }

    @SubscribeEvent
    public static void onSummonDeath(LivingDeathEvent event) {
        if (isSummon(event.getEntity())) {
            notifyOwnerMarker(event.getEntity(), false);
        }
    }

    /** Restores the endless name-tag marker when the owner starts tracking a summon again. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof Mob mob
                && isSummon(mob)) {
            UUID ownerId = summonOwner(mob);
            if (ownerId != null && ownerId.equals(viewer.getUUID())) {
                sendSummonMarker(viewer, mob.getId(), true);
            }
        }
    }
}
