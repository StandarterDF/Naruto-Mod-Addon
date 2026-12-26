package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.bounty.BountyContract;
import com.sekwah.narutoaddon.bounty.BountyData;
import com.sekwah.narutoaddon.bounty.BountyLoot;
import com.sekwah.narutoaddon.bounty.BountyTier;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.AddonDataSync;
import com.sekwah.narutoaddon.util.KillCredit;
import com.sekwah.narutoaddon.util.MobArts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Runs cartographer bounties in the world: tracks how much each player hurt a spawned target,
 * spawns the target when its contract holder reaches the marked coordinates, keeps the boss bar
 * alive and pays the killing blow.
 *
 * <p>Reward rules: only the player who lands the killing blow (or whose clone or technique does)
 * is paid. The experience roll from the tier ladder is multiplied by that player's share of the
 * total damage dealt to the target, so a kill-steal pays little while a solo kill pays the full
 * amount. The item drop keeps the tier's fixed chance and falls at the target's feet, one stack
 * of one item. A target killed by nobody in particular (lava, void) puts the contract back on
 * the trail so it can be hunted again.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BountyEvents {

    /** How close the contract holder has to come to the marked point before the target appears. */
    private static final int TRIGGER_DISTANCE = 48;

    /** Leaving the target this far behind abandons the hunt: the target is removed and the contract fails. */
    private static final double ABANDON_DISTANCE = 500.0d;

    /** How far from the target players see its boss bar. */
    private static final int BOSS_BAR_DISTANCE = 64;

    private static final String TRACKER_TAG = "narutoaddon:bounty_tracker";
    private static final String TOTAL_KEY = "Total";
    private static final String PLAYERS_KEY = "Players";
    /** Player credited for the lethal blow, recorded while the pending kill credit is still fresh. */
    private static final String LAST_HIT_KEY = "narutoaddon:bounty_last_hit";

    private BountyEvents() {
    }

    private record BossBarState(ResourceKey<Level> dimension, ServerBossEvent bar) {
    }

    private static final Map<UUID, BossBarState> BARS = new HashMap<>();

    // ---------------------------------------------------------------------------------------------
    // Damage attribution and death payout
    // ---------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.isCanceled() || !victim.isAlive()) {
            return;
        }
        if (!MobArts.isContractTarget(victim)) {
            return;
        }
        float amount = event.getAmount();
        if (amount <= 0.0f) {
            return;
        }
        float health = victim.getHealth();
        if (health <= 0.0f) {
            return;
        }
        float effective = Math.min(amount, health);
        CompoundTag data = victim.getPersistentData();
        CompoundTag tracker = data.contains(TRACKER_TAG)
                ? data.getCompound(TRACKER_TAG) : new CompoundTag();
        double total = tracker.getDouble(TOTAL_KEY) + effective;
        tracker.putDouble(TOTAL_KEY, total);
        UUID contributor = BossMilestoneEvents.resolveContributor(event, victim, victim.level(),
                victim.level().getGameTime());
        if (contributor != null) {
            CompoundTag players = tracker.contains(PLAYERS_KEY)
                    ? tracker.getCompound(PLAYERS_KEY) : new CompoundTag();
            String key = contributor.toString();
            players.putDouble(key, players.getDouble(key) + effective);
            tracker.put(PLAYERS_KEY, players);
            if (amount >= health) {
                data.putString(LAST_HIT_KEY, key);
            }
        }
        data.put(TRACKER_TAG, tracker);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(victim instanceof Mob mob)) {
            return;
        }
        if (!MobArts.isContractTarget(mob)) {
            return;
        }
        MinecraftServer server = mob.getServer();
        if (server == null || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        removeBossBar(mob.getUUID());

        UUID contractId = parseUuid(data.getString(MobArts.TAG_CONTRACT_ID));
        UUID ownerId = parseUuid(data.getString(MobArts.TAG_CONTRACT_OWNER));
        int tier = data.getInt(MobArts.TAG_CONTRACT_TIER);
        int xpRoll = Math.max(1, data.getInt(MobArts.TAG_CONTRACT_XP));
        String rewardId = data.getString(MobArts.TAG_CONTRACT_REWARD);

        ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
        INinjaData ownerData = owner == null ? null
                : owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        BountyContract contract = ownerData == null ? null
                : ownerData.getBountyData().find(contractId);

        Player killer = BossMilestoneEvents.resolveKillingPlayer(mob, event.getSource());
        if (killer == null) {
            // Techniques and clone arms carry no player in the damage source. The lethal blow's
            // contributor was recorded in the damage event before the one-shot pending credit was
            // consumed; fall back to the pending mark itself for damage paths that skip it.
            UUID lastHit = parseUuid(data.getString(LAST_HIT_KEY));
            if (lastHit == null) {
                lastHit = KillCredit.consumePending(mob, level.getGameTime());
            }
            if (lastHit != null) {
                killer = server.getPlayerList().getPlayer(lastHit);
            }
        }

        if (!(killer instanceof ServerPlayer killerPlayer)) {
            // Nobody's kill: lava, a fall or a stray arrow. Put the contract back on the trail.
            if (owner != null && contract != null
                    && contract.getState() == BountyContract.STATE_SPAWNED) {
                contract.setState(BountyContract.STATE_READY);
                contract.setMobUuid("");
                AddonDataSync.send(owner);
                owner.displayClientMessage(Component.translatable("naruto.bounty.reset",
                        Component.literal(contract.getName())).withStyle(ChatFormatting.YELLOW), false);
            }
            return;
        }

        CompoundTag tracker = data.getCompound(TRACKER_TAG);
        double total = tracker.getDouble(TOTAL_KEY);
        double dealt = tracker.getCompound(PLAYERS_KEY).getDouble(killerPlayer.getUUID().toString());
        double share = total > 0.0d ? Mth.clamp(dealt / total, 0.0d, 1.0d) : 1.0d;
        int levels = Math.max(1, (int) Math.round(xpRoll * share));
        killerPlayer.giveExperienceLevels(levels);

        Component targetName = mob.getCustomName() != null ? mob.getCustomName().copy()
                : Component.literal(mob.getType().getDescription().getString());
        killerPlayer.displayClientMessage(Component.translatable("naruto.bounty.done",
                targetName, levels).withStyle(ChatFormatting.GREEN), false);

        BountyTier rules = BountyTier.byId(tier);
        if (level.random.nextFloat() < rules.dropChance()) {
            ItemStack drop = BountyLoot.createDrop(rewardId, level.random, killerPlayer);
            if (!drop.isEmpty()) {
                ItemEntity dropEntity = new ItemEntity(level, mob.getX(), mob.getY() + 0.4d,
                        mob.getZ(), drop);
                dropEntity.setDefaultPickUpDelay();
                level.addFreshEntity(dropEntity);
                killerPlayer.displayClientMessage(Component.translatable("naruto.bounty.drop",
                        drop.getHoverName()).withStyle(ChatFormatting.GOLD), false);
            }
        }
        level.playSound(null, killerPlayer.getX(), killerPlayer.getY(), killerPlayer.getZ(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.0f);

        if (contract != null && contract.getState() == BountyContract.STATE_SPAWNED) {
            boolean ownerKilled = owner != null && owner.getUUID().equals(killerPlayer.getUUID());
            contract.setState(ownerKilled
                    ? BountyContract.STATE_COMPLETED : BountyContract.STATE_FAILED);
            contract.setMobUuid("");
            if (owner != null) {
                AddonDataSync.send(owner);
                if (!ownerKilled) {
                    owner.displayClientMessage(Component.translatable("naruto.bounty.owner_failed",
                            Component.literal(contract.getName())).withStyle(ChatFormatting.YELLOW), false);
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Spawning and boss bars
    // ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        if (server.getTickCount() % 20 == 0) {
            tickContracts(server);
        }
        updateBossBars(server);
    }

    private static void tickContracts(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            String dimension = level.dimension().location().toString();
            for (ServerPlayer player : new ArrayList<>(level.players())) {
                player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
                    BountyData bounties = data.getBountyData();
                    boolean changed = false;
                    for (BountyContract contract : bounties.getContracts()) {
                        if (!dimension.equals(contract.getDimension())) {
                            continue;
                        }
                        if (contract.getState() == BountyContract.STATE_READY) {
                            double dx = contract.getX() + 0.5d - player.getX();
                            double dz = contract.getZ() + 0.5d - player.getZ();
                            if (dx * dx + dz * dz <= (double) TRIGGER_DISTANCE * TRIGGER_DISTANCE
                                    && spawnTarget(player, level, contract)) {
                                changed = true;
                            }
                        } else if (contract.getState() == BountyContract.STATE_SPAWNED) {
                            UUID mobId = parseUuid(contract.getMobUuid());
                            if (mobId == null) {
                                contract.setState(BountyContract.STATE_READY);
                                contract.setMobUuid("");
                                changed = true;
                                continue;
                            }
                            Entity target = level.getEntity(mobId);
                            if (target != null && !target.isAlive()) {
                                // The death handler resolves the contract; wait for it instead of
                                // mistaking a dying target for a vanished one.
                                continue;
                            }
                            if (target != null) {
                                contract.setMobPos(target.getX(), target.getY(), target.getZ());
                            }
                            double dx = contract.getMobX() - player.getX();
                            double dy = contract.getMobY() - player.getY();
                            double dz = contract.getMobZ() - player.getZ();
                            if (dx * dx + dy * dy + dz * dz
                                    > ABANDON_DISTANCE * ABANDON_DISTANCE) {
                                abandonContract(level, contract, player, mobId, target);
                                changed = true;
                            }
                        }
                    }
                    if (changed) {
                        AddonDataSync.send(player);
                    }
                });
            }
        }
    }

    private static boolean spawnTarget(ServerPlayer owner, ServerLevel level, BountyContract contract) {
        BountyTier tier = BountyTier.byId(contract.getTier());
        ResourceLocation bodyKey = ResourceLocation.tryParse(contract.getBody());
        EntityType<?> type = bodyKey == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(bodyKey);
        if (type == null) {
            return false;
        }
        Entity created = type.create(level);
        if (!(created instanceof Mob mob)) {
            return false;
        }
        BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                new BlockPos(contract.getX(), 0, contract.getZ()));
        mob.moveTo(contract.getX() + 0.5d, ground.getY(), contract.getZ() + 0.5d,
                level.random.nextFloat() * 360.0f, 0.0f);
        mob.setPersistenceRequired();
        mob.setCustomName(Component.literal(contract.getName()));
        mob.setCustomNameVisible(true);

        CompoundTag data = mob.getPersistentData();
        data.putString(MobArts.TAG_CONTRACT_ID, contract.getId().toString());
        data.putString(MobArts.TAG_CONTRACT_OWNER, owner.getUUID().toString());
        data.putInt(MobArts.TAG_CONTRACT_TIER, tier.id());
        data.putLong(MobArts.TAG_CONTRACT_SEED, contract.getSeed());
        data.putInt(MobArts.TAG_CONTRACT_XP, contract.getXpReward());
        data.putString(MobArts.TAG_CONTRACT_REWARD, contract.getRewardItem());
        MobArts.applyContractStyle(mob, tier.id(), contract.getSeed(), contract.getBody());

        if (!level.addFreshEntity(mob)) {
            return false;
        }
        mob.setTarget(owner);
        contract.setState(BountyContract.STATE_SPAWNED);
        contract.setMobUuid(mob.getUUID().toString());
        contract.setMobPos(mob.getX(), mob.getY(), mob.getZ());

        level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.5d, mob.getZ(),
                30, 0.5d, 0.7d, 0.5d, 0.02d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1.0f, 0.7f);
        owner.displayClientMessage(Component.translatable("naruto.bounty.arrived",
                Component.literal(contract.getName())).withStyle(ChatFormatting.RED), true);
        if (tier.hasBossBar()) {
            createBossBar(mob, tier);
        }
        return true;
    }

    /**
     * The holder ran too far from the spawned target. The target is removed from the world and the
     * contract is marked failed for good instead of being put back on the trail to spawn again.
     */
    private static void abandonContract(ServerLevel level, BountyContract contract, ServerPlayer owner,
                                        UUID mobId, Entity loadedTarget) {
        Entity target = loadedTarget;
        if (target == null) {
            int chunkX = Mth.floor(contract.getMobX()) >> 4;
            int chunkZ = Mth.floor(contract.getMobZ()) >> 4;
            level.getChunk(chunkX, chunkZ);
            target = level.getEntity(mobId);
        }
        removeBossBar(mobId);
        if (target != null && target.isAlive()) {
            target.discard();
        }
        contract.setState(BountyContract.STATE_FAILED);
        contract.setMobUuid("");
        owner.displayClientMessage(Component.translatable("naruto.bounty.abandoned",
                Component.literal(contract.getName())).withStyle(ChatFormatting.RED), false);
    }

    private static void createBossBar(Mob mob, BountyTier tier) {
        Component name = mob.getCustomName() != null ? mob.getCustomName().copy()
                : Component.literal(mob.getType().getDescription().getString());
        ServerBossEvent bar = new ServerBossEvent(
                Component.translatable("naruto.bounty.bossbar", name,
                        Component.translatable(tier.titleKey())),
                BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
        bar.setProgress(1.0f);
        BARS.put(mob.getUUID(), new BossBarState(mob.level().dimension(), bar));
    }

    private static void updateBossBars(MinecraftServer server) {
        if (BARS.isEmpty()) {
            return;
        }
        for (var iterator = BARS.entrySet().iterator(); iterator.hasNext(); ) {
            var entry = iterator.next();
            UUID mobId = entry.getKey();
            BossBarState state = entry.getValue();
            ServerLevel level = server.getLevel(state.dimension());
            if (level == null) {
                state.bar().removeAllPlayers();
                iterator.remove();
                continue;
            }
            Entity entity = level.getEntity(mobId);
            if (!(entity instanceof Mob mob) || !mob.isAlive()) {
                // The mob is either dead (the death handler already removed this entry) or in an
                // unloaded chunk. Hide the bar for now; it reattaches when the chunk comes back.
                state.bar().removeAllPlayers();
                continue;
            }
            state.bar().setProgress(Mth.clamp(mob.getHealth() / Math.max(1.0f, mob.getMaxHealth()),
                    0.0f, 1.0f));
            Set<ServerPlayer> nearby = new HashSet<>();
            for (ServerPlayer player : level.players()) {
                if (player.distanceToSqr(mob) <= (double) BOSS_BAR_DISTANCE * BOSS_BAR_DISTANCE) {
                    nearby.add(player);
                }
            }
            for (ServerPlayer player : new ArrayList<>(state.bar().getPlayers())) {
                if (!nearby.contains(player)) {
                    state.bar().removePlayer(player);
                }
            }
            for (ServerPlayer player : nearby) {
                if (!state.bar().getPlayers().contains(player)) {
                    state.bar().addPlayer(player);
                }
            }
        }
    }

    private static void removeBossBar(UUID mobId) {
        BossBarState state = BARS.remove(mobId);
        if (state != null) {
            state.bar().removeAllPlayers();
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            for (BossBarState state : BARS.values()) {
                state.bar().removePlayer(player);
            }
        }
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException broken) {
            return null;
        }
    }
}
