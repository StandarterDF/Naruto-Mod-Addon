package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChibakuTenseiEntity;
import com.sekwah.narutoaddon.item.NinjaHandbook;
import com.sekwah.narutoaddon.network.AddonDataSync;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.narutoaddon.util.KillCredit;
import com.sekwah.narutoaddon.util.MobArts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;
import java.util.UUID;

/**
 * The first time a ninja helps bring down one of the world's great monsters, the deed is recorded
 * as a milestone: a claimed flag in their ninja data plus an advancement. No scroll or item is
 * handed out here - the milestone itself is the reward, and the personal Wither sword unlock
 * ({@link #WITHER_SWORD_MILESTONE}) gates a weapon drop elsewhere.
 *
 * <p>These are milestones rather than loot: each is paid once per ninja, which is why the claimed
 * id is written into their ninja data. A second Ender Dragon is just a fight; the first one is the
 * story beat.</p>
 *
 * <p>Reward is not tied to the killing blow. Instead every participant whose share of the boss's
 * taken damage is at least {@link #PARTICIPATION_THRESHOLD} claims the milestone, provided they
 * have not claimed it before.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BossMilestoneEvents {

    private BossMilestoneEvents() {
    }

    /** Minimum share of total damage a player must have dealt to be rewarded. */
    private static final double PARTICIPATION_THRESHOLD = 0.15d;

    /** Personal Wither milestone that unlocks the Warden's great-sword drop. */
    public static final String WITHER_SWORD_MILESTONE = "wither_sword_unlock";

    /** Higher bar for the personal Wither sword unlock. */
    private static final double WITHER_SWORD_THRESHOLD = 0.33d;
    private static final String TRACKER_TAG = "narutoaddon_boss_milestone_tracker";
    private static final String TOTAL_DAMAGE_KEY = "TotalDamage";
    private static final String FIGHT_STARTED_KEY = "FightStarted";
    private static final String PLAYER_DAMAGE_KEY = "PlayerDamage";

    /** Base milestone id for a boss, or null when the entity is not a tracked boss. */
    private static String baseMilestoneFor(Entity entity) {
        if (entity instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) {
            return "ender_dragon";
        }
        if (entity instanceof net.minecraft.world.entity.boss.wither.WitherBoss) {
            return "wither";
        }
        if (entity instanceof net.minecraft.world.entity.monster.ElderGuardian) {
            return "elder_guardian";
        }
        if (entity instanceof net.minecraft.world.entity.monster.warden.Warden) {
            return "warden";
        }
        return null;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) {
            return;
        }
        if (event.isCanceled()) {
            return;
        }
        if (!victim.isAlive()) {
            return;
        }
        float amount = event.getAmount();
        if (amount <= 0f) {
            return;
        }
        float health = victim.getHealth();
        if (health <= 0f) {
            return;
        }
        float effective = Math.min(amount, health);
        String milestoneId = baseMilestoneFor(victim);
        if (milestoneId == null) {
            return;
        }
        Level level = victim.level();
        long gameTime = level.getGameTime();

        CompoundTag persistent = victim.getPersistentData();
        CompoundTag tracker = persistent.contains(TRACKER_TAG)
                ? persistent.getCompound(TRACKER_TAG) : new CompoundTag();
        if (!tracker.contains(FIGHT_STARTED_KEY)) {
            tracker.putLong(FIGHT_STARTED_KEY, gameTime);
        }
        if (!tracker.contains(PLAYER_DAMAGE_KEY)) {
            tracker.put(PLAYER_DAMAGE_KEY, new CompoundTag());
        }
        // Total damage grows on every blow, including environment and mob damage with no player.
        double total = tracker.getDouble(TOTAL_DAMAGE_KEY) + effective;
        tracker.putDouble(TOTAL_DAMAGE_KEY, total);

        UUID contributor = resolveContributor(event, victim, level, gameTime);
        if (contributor != null) {
            CompoundTag playerDamage = tracker.getCompound(PLAYER_DAMAGE_KEY);
            double prev = playerDamage.getDouble(contributor.toString());
            playerDamage.putDouble(contributor.toString(), prev + effective);
            tracker.put(PLAYER_DAMAGE_KEY, playerDamage);
        }
        persistent.put(TRACKER_TAG, tracker);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity boss = event.getEntity();
        String baseMilestone = baseMilestoneFor(boss);
        if (baseMilestone == null) {
            return;
        }
        if (boss.level().isClientSide()) {
            return;
        }
        CompoundTag persistent = boss.getPersistentData();
        if (!persistent.contains(TRACKER_TAG)) {
            return;
        }
        CompoundTag tracker = persistent.getCompound(TRACKER_TAG);
        persistent.remove(TRACKER_TAG);

        double total = tracker.getDouble(TOTAL_DAMAGE_KEY);
        CompoundTag playerDamage = tracker.contains(PLAYER_DAMAGE_KEY)
                ? tracker.getCompound(PLAYER_DAMAGE_KEY) : new CompoundTag();
        if (total <= 0.0d || playerDamage.isEmpty()) {
            return;
        }

        net.minecraft.server.MinecraftServer server = boss.getServer();
        if (server == null) {
            return;
        }
        boolean isWither = boss instanceof net.minecraft.world.entity.boss.wither.WitherBoss;
        boolean isDragon = boss instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon;
        boolean isWarden = boss instanceof net.minecraft.world.entity.monster.warden.Warden;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
                if (!ninjaData.isNinjaModeEnabled()) {
                    return;
                }
                UUID id = player.getUUID();
                if (!playerDamage.contains(id.toString())) {
                    return;
                }
                double dealt = playerDamage.getDouble(id.toString());
                double share = dealt / total;
                boolean changed = false;
                // Common boss milestone (15%), flag only - no scroll item.
                if (!ninjaData.hasClaimedBossMilestone(baseMilestone)
                        && share >= PARTICIPATION_THRESHOLD) {
                    ninjaData.claimBossMilestone(baseMilestone);
                    NarutoAdvancements.fireEvent(player, "boss_milestone", baseMilestone);
                    player.sendSystemMessage(Component.translatable(
                            "message.narutoaddon.mob_jutsu_boss_stronger"));
                    changed = true;
                }
                // Ender Dragon also claims the six paths dragon milestone.
                if (isDragon && !ninjaData.hasClaimedBossMilestone("six_paths_dragon")
                        && share >= PARTICIPATION_THRESHOLD) {
                    ninjaData.claimBossMilestone("six_paths_dragon");
                    NarutoAdvancements.fireEvent(player, "boss_milestone", "six_paths_dragon");
                    changed = true;
                }
                // Warden also claims the warden six paths milestone.
                if (isWarden && !ninjaData.hasClaimedBossMilestone("warden_six_paths")
                        && share >= PARTICIPATION_THRESHOLD) {
                    ninjaData.claimBossMilestone("warden_six_paths");
                    NarutoAdvancements.fireEvent(player, "boss_milestone", "warden_six_paths");
                    changed = true;
                }
                // Personal Wither sword unlock (33%), no item/scroll.
                if (isWither && !ninjaData.hasClaimedBossMilestone(WITHER_SWORD_MILESTONE)
                        && share >= WITHER_SWORD_THRESHOLD) {
                    ninjaData.claimBossMilestone(WITHER_SWORD_MILESTONE);
                    NarutoAdvancements.fireEvent(player, "boss_milestone", WITHER_SWORD_MILESTONE);
                    changed = true;
                }
                // Grant six paths knowledge when both milestones are now present.
                boolean sixPathsGranted = false;
                if (changed) {
                    sixPathsGranted = ProgressionRules.tryGrantSixPaths(player);
                }
                if (changed || sixPathsGranted) {
                    AddonDataSync.send(player);
                    NinjaHandbook.refreshOwnedInInventory(player, ninjaData.getGuidebookData());
                }
            });
        }
    }

    /** Resolves the player uuid credited for a damaging blow, or null when none can be found. */
    static UUID resolveContributor(LivingDamageEvent event, LivingEntity victim, Level level, long gameTime) {
        Entity sourceEntity = event.getSource().getEntity();
        UUID uuid = resolveEntityToPlayerUuid(sourceEntity, level, 0);
        if (uuid == null) {
            uuid = KillCredit.consumePending(victim, gameTime);
            if (uuid != null) {
                uuid = resolveUuidToPlayer(uuid, level, 0);
            }
        }
        return uuid;
    }

    private static UUID resolveEntityToPlayerUuid(Entity entity, Level level, int depth) {
        if (entity == null || depth > 8) {
            return null;
        }
        if (entity instanceof Player player) {
            return player.getUUID();
        }
        // Impure summons and their mob shadow clones fight for the player who bound them.
        UUID summonOwner = ImpureResurrectionEvents.summonOwner(entity);
        if (summonOwner != null) {
            return summonOwner;
        }
        if (entity instanceof ShadowCloneEntity clone) {
            Optional<UUID> ownerUuid = clone.getOwnerUUID();
            if (ownerUuid.isPresent()) {
                UUID id = ownerUuid.get();
                if (level instanceof ServerLevel sl) {
                    Entity found = sl.getEntity(id);
                    if (found instanceof ShadowCloneEntity nested) {
                        UUID resolved = resolveEntityToPlayerUuid(nested, sl, depth + 1);
                        if (resolved != null) {
                            return resolved;
                        }
                    }
                    if (found instanceof Player player) {
                        return player.getUUID();
                    }
                }
                net.minecraft.server.MinecraftServer server = level.getServer();
                if (server != null && server.getPlayerList().getPlayer(id) != null) {
                    return id;
                }
                return id;
            }
            Player owner = clone.getOwner();
            if (owner != null) {
                return owner.getUUID();
            }
            return null;
        }
        if (entity instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            if (owner != null) {
                return resolveEntityToPlayerUuid(owner, level, depth + 1);
            }
            return null;
        }
        if (entity instanceof ChibakuTenseiEntity chibaku) {
            Entity owner = chibaku.getOwner();
            if (owner != null) {
                return resolveEntityToPlayerUuid(owner, level, depth + 1);
            }
            return null;
        }
        if (entity instanceof Mob mob && MobArts.isMobClone(mob)) {
            String controllerId = mob.getPersistentData().getString(MobArts.TAG_CLONE_OWNER);
            if (!controllerId.isEmpty() && level instanceof ServerLevel sl) {
                try {
                    Entity controller = sl.getEntity(UUID.fromString(controllerId));
                    if (controller != null && controller != entity) {
                        UUID resolved = resolveEntityToPlayerUuid(controller, level, depth + 1);
                        if (resolved != null) {
                            return resolved;
                        }
                    }
                } catch (IllegalArgumentException ignored) {
                    // Broken owner tag: the clone has no player side to credit.
                }
            }
        }
        if (entity instanceof Mob mob && GenjutsuEvents.isUnderGenjutsu(mob)) {
            Player caster = GenjutsuEvents.getCaster(mob);
            if (caster != null) {
                return caster.getUUID();
            }
        }
        return null;
    }

    private static UUID resolveUuidToPlayer(UUID id, Level level, int depth) {
        if (id == null || depth > 8) {
            return null;
        }
        net.minecraft.server.MinecraftServer server = level.getServer();
        if (server != null) {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp != null) {
                return id;
            }
            for (ServerLevel sl : server.getAllLevels()) {
                Entity found = sl.getEntity(id);
                if (found instanceof Player player) {
                    return player.getUUID();
                }
                if (found instanceof ShadowCloneEntity clone) {
                    UUID resolved = resolveEntityToPlayerUuid(clone, sl, depth + 1);
                    if (resolved != null) {
                        return resolved;
                    }
                }
                if (found instanceof net.minecraft.world.entity.Mob mob && GenjutsuEvents.isUnderGenjutsu(mob)) {
                    Player caster = GenjutsuEvents.getCaster(mob);
                    if (caster != null) {
                        return caster.getUUID();
                    }
                }
            }
        }
        if (level instanceof ServerLevel sl) {
            Entity found = sl.getEntity(id);
            if (found instanceof Player player) {
                return player.getUUID();
            }
            if (found instanceof ShadowCloneEntity clone) {
                UUID resolved = resolveEntityToPlayerUuid(clone, sl, depth + 1);
                if (resolved != null) {
                    return resolved;
                }
            }
        }
        return null;
    }

    /**
     * Resolves the player credited for a kill, reusing the explicit owner resolver (player, shadow
     * clone, projectile, Chibaku Tensei, genjutsu) and falling back to {@link LivingEntity#getKillCredit()}.
     * Does not consume any pending kill credit. UUID to player is resolved only through a
     * {@link ServerLevel} and only when the found entity is a {@link Player}.
     */
    public static Player resolveKillingPlayer(LivingEntity victim, DamageSource source) {
        if (victim == null) {
            return null;
        }
        Level level = victim.level();
        UUID uuid = null;
        if (source != null) {
            uuid = resolveEntityToPlayerUuid(source.getEntity(), level, 0);
        }
        if (uuid == null) {
            Entity credit = victim.getKillCredit();
            if (credit != null) {
                uuid = resolveEntityToPlayerUuid(credit, level, 0);
            }
        }
        if (uuid == null) {
            return null;
        }
        net.minecraft.server.MinecraftServer server = level.getServer();
        if (server != null) {
            for (ServerLevel sl : server.getAllLevels()) {
                Entity found = sl.getEntity(uuid);
                if (found instanceof Player player) {
                    return player;
                }
            }
        }
        if (level instanceof ServerLevel sl) {
            Entity found = sl.getEntity(uuid);
            if (found instanceof Player player) {
                return player;
            }
        }
        return null;
    }

    /** Whether the player has claimed the personal Wither sword milestone. */
    public static boolean hasWitherSwordUnlock(Player player) {
        if (player == null) {
            return false;
        }
        return player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .map(ninjaData -> ninjaData.hasClaimedBossMilestone(WITHER_SWORD_MILESTONE))
                .orElse(false);
    }
}
