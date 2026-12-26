package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/**
 * Per-player difficulty curve for the mob-jutsu test module.
 *
 * <p>A mob only rolls a fighting style when there is a player nearby, and how likely it is to have
 * any techniques at all depends on that player's progress. For the first five minutes of play the
 * chance is zero; it then grows linearly to 15% by the two-hour mark. Killing the four tracked
 * bosses raises the ceiling once each (20/25/30/35%) and unlocks eyes, gates 4-5 and a small stat
 * bonus. The play timer and all probabilities are derived from the player's own boss milestones,
 * so a fresh player still sees ordinary mobs.</p>
 */
public final class MobJutsuProgress {

    private MobJutsuProgress() {
    }

    /** Player persistent-data key holding play time in ticks (1 second = 20 ticks). */
    public static final String PLAY_TICKS_TAG = "narutoaddon:mob_jutsu_play_ticks";

    /** First five minutes: no mob techniques at all. */
    public static final long ZERO_CHANCE_TICKS = 5L * 60L * 20L;
    /** Two hours of play: the full time-based chance is reached. */
    public static final long FULL_CHANCE_TICKS = 2L * 60L * 60L * 20L;

    public static final float TIME_MAX_CHANCE = 0.15f;
    public static final float ELDER_CHANCE = 0.20f;
    public static final float WITHER_CHANCE = 0.25f;
    public static final float DRAGON_CHANCE = 0.30f;
    public static final float WARDEN_CHANCE = 0.35f;

    /** Base eye chance each (Sharingan / Byakugan) once the Elder Guardian is down. */
    public static final float EYE_BASE_CHANCE = 0.03f;
    /** Base Mangekyo chance among Sharingan mobs once the Wither is down. */
    public static final float MANGEKYO_BASE_CHANCE = 0.10f;
    /** Base gate 4 / gate 5 chances once unlocked. */
    public static final float GATE4_BASE_CHANCE = 0.02f;
    public static final float GATE5_BASE_CHANCE = 0.007f;
    /** Stat bonus per late boss. */
    public static final float DRAGON_POWER_BONUS = 0.05f;
    public static final float WARDEN_POWER_BONUS = 0.10f;

    /** Radius around a player in which a spawning mob picks up that player's progress. */
    public static final double NEAR_PLAYER_RADIUS = 64.0d;

    public static long playTicks(Player player) {
        return player.getPersistentData().getLong(PLAY_TICKS_TAG);
    }

    /** Counts a player's online time. Called every server tick; writes once per second. */
    public static void tickPlayer(ServerPlayer player) {
        if (player.tickCount % 20 != 0) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        data.putLong(PLAY_TICKS_TAG, data.getLong(PLAY_TICKS_TAG) + 20L);
    }

    public static void copyOnClone(Player oldPlayer, Player newPlayer) {
        long ticks = oldPlayer.getPersistentData().getLong(PLAY_TICKS_TAG);
        if (ticks > 0L) {
            newPlayer.getPersistentData().putLong(PLAY_TICKS_TAG, ticks);
        }
    }

    /** Test helper: jump the timer straight to the two-hour mark. */
    public static void skipTimer(Player player) {
        player.getPersistentData().putLong(PLAY_TICKS_TAG, FULL_CHANCE_TICKS);
    }

    public static boolean has(Player player, String milestone) {
        if (player == null) {
            return false;
        }
        return player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .map(data -> data.hasClaimedBossMilestone(milestone))
                .orElse(false);
    }

    /** Sum of claimed boss flags; used to pick the most advanced player near a mob. */
    public static int progressScore(Player player) {
        if (player == null) {
            return 0;
        }
        int score = 0;
        if (has(player, "elder_guardian")) {
            score += 1;
        }
        if (has(player, "wither")) {
            score += 2;
        }
        if (has(player, "ender_dragon")) {
            score += 4;
        }
        if (has(player, "warden")) {
            score += 8;
        }
        return score;
    }

    /** Time-based share of the any-technique chance (0 for the first five minutes, 15% at 2h). */
    public static float timeChance(Player player) {
        long ticks = playTicks(player);
        if (ticks <= ZERO_CHANCE_TICKS) {
            return 0.0f;
        }
        if (ticks >= FULL_CHANCE_TICKS) {
            return TIME_MAX_CHANCE;
        }
        float t = (ticks - ZERO_CHANCE_TICKS) / (float) (FULL_CHANCE_TICKS - ZERO_CHANCE_TICKS);
        return TIME_MAX_CHANCE * t;
    }

    public static float bossChance(Player player) {
        float chance = 0.0f;
        if (has(player, "elder_guardian")) {
            chance = Math.max(chance, ELDER_CHANCE);
        }
        if (has(player, "wither")) {
            chance = Math.max(chance, WITHER_CHANCE);
        }
        if (has(player, "ender_dragon")) {
            chance = Math.max(chance, DRAGON_CHANCE);
        }
        if (has(player, "warden")) {
            chance = Math.max(chance, WARDEN_CHANCE);
        }
        return chance;
    }

    /** Overall chance that a newly spawned mob nearby knows any techniques at all. */
    public static float anyTechChance(Player player) {
        if (player == null) {
            return 0.0f;
        }
        return Math.max(timeChance(player), bossChance(player));
    }

    private static float lateBossMultiplier(Player player) {
        float mult = 1.0f;
        if (has(player, "ender_dragon")) {
            mult *= 1.5f;
        }
        if (has(player, "warden")) {
            mult *= 1.5f;
        }
        return mult;
    }

    /** Chance of a base Sharingan or Byakugan; unlocked by the Elder Guardian, doubled by Wither. */
    public static float eyeChance(Player player) {
        if (!has(player, "elder_guardian")) {
            return 0.0f;
        }
        float mult = lateBossMultiplier(player);
        if (has(player, "wither")) {
            mult *= 2.0f;
        }
        return EYE_BASE_CHANCE * mult;
    }

    /** Chance among Sharingan mobs that the eye is a Mangekyo; needs the Wither. */
    public static float mangekyoChance(Player player) {
        if (!has(player, "elder_guardian") || !has(player, "wither")) {
            return 0.0f;
        }
        return MANGEKYO_BASE_CHANCE * lateBossMultiplier(player);
    }

    /** Gate 4: elder_guardian. Gate 5: wither. Both scale with the late bosses. */
    public static float gate4Chance(Player player) {
        if (!has(player, "elder_guardian")) {
            return 0.0f;
        }
        return GATE4_BASE_CHANCE * lateBossMultiplier(player);
    }

    public static float gate5Chance(Player player) {
        if (!has(player, "elder_guardian") || !has(player, "wither")) {
            return 0.0f;
        }
        return GATE5_BASE_CHANCE * lateBossMultiplier(player);
    }

    /** Gates 6-8 are the very late end of the ladder: 6 from the dragon, 7-8 from the warden. */
    public static final float GATE6_BASE_CHANCE = 0.005f;
    public static final float GATE7_BASE_CHANCE = 0.0015f;
    public static final float GATE8_BASE_CHANCE = 0.0003f;

    public static float gate6Chance(Player player) {
        return has(player, "ender_dragon") ? GATE6_BASE_CHANCE : 0.0f;
    }

    public static float gate7Chance(Player player) {
        return has(player, "warden") ? GATE7_BASE_CHANCE : 0.0f;
    }

    public static float gate8Chance(Player player) {
        return has(player, "warden") ? GATE8_BASE_CHANCE : 0.0f;
    }

    /** Progress grows a little with the player's unlocked skill-tree nodes (up to +50%). */
    public static float nodeMultiplier(Player player) {
        if (player == null) {
            return 1.0f;
        }
        int nodes = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .map(data -> data.getSkillData().getUnlocked().size())
                .orElse(0);
        return 1.0f + Math.min(0.5f, nodes * 0.002f);
    }

    /** Night, the Nether/End and extreme climates make the world's mobs a little bolder. */
    public static float environmentMultiplier(Mob mob) {
        if (mob == null) {
            return 1.0f;
        }
        float mult = 1.0f;
        if (!mob.level().isDay()) {
            mult *= 1.20f;
        }
        if (mob.level().dimension() == net.minecraft.world.level.Level.NETHER) {
            mult *= 1.35f;
        } else if (mob.level().dimension() == net.minecraft.world.level.Level.END) {
            mult *= 1.30f;
        }
        float temperature = mob.level().getBiome(mob.blockPosition()).value().getBaseTemperature();
        if (temperature < 0.2f || temperature > 1.0f) {
            mult *= 1.10f;
        }
        return mult;
    }

    /** Base chance that a styled mob also rolls its archetype trait; +5% per tracked boss (max 30%). */
    public static final float TRAIT_BASE_CHANCE = 0.10f;
    public static final float TRAIT_BOSS_BONUS = 0.05f;

    public static float traitChance(Player player) {
        if (player == null) {
            return 0.0f;
        }
        int bosses = 0;
        if (has(player, "elder_guardian")) {
            bosses++;
        }
        if (has(player, "wither")) {
            bosses++;
        }
        if (has(player, "ender_dragon")) {
            bosses++;
        }
        if (has(player, "warden")) {
            bosses++;
        }
        return Math.min(0.30f, TRAIT_BASE_CHANCE + TRAIT_BOSS_BONUS * bosses);
    }

    /** Extra max health / attack damage share: +5% for the dragon, +10% for the warden. */
    public static float powerBonus(Player player) {
        float bonus = 0.0f;
        if (has(player, "ender_dragon")) {
            bonus += DRAGON_POWER_BONUS;
        }
        if (has(player, "warden")) {
            bonus += WARDEN_POWER_BONUS;
        }
        return bonus;
    }

    /**
     * Picks the most advanced player within {@link #NEAR_PLAYER_RADIUS} of the mob; ties go to the
     * nearest one. Returns null when nobody is close, which keeps the mob ordinary.
     */
    public static Player bestPlayerNear(Mob mob) {
        if (!(mob.level() instanceof ServerLevel level)) {
            return null;
        }
        Player best = null;
        int bestScore = -1;
        double bestDistance = Double.MAX_VALUE;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) {
                continue;
            }
            double distance = player.distanceToSqr(mob);
            if (distance > NEAR_PLAYER_RADIUS * NEAR_PLAYER_RADIUS) {
                continue;
            }
            int score = progressScore(player);
            if (score > bestScore || (score == bestScore && distance < bestDistance)) {
                bestScore = score;
                bestDistance = distance;
                best = player;
            }
        }
        return best;
    }

    /** Human-readable summary for the debug command. */
    public static String describe(Player player) {
        long ticks = playTicks(player);
        return String.format(Locale.ROOT,
                "play=%.2fh anyTech=%.1f%% eye=%.1f%% mangekyo=%.1f%% gate4=%.1f%% gate5=%.1f%% power=+%.0f%%"
                        + " [elder=%s wither=%s dragon=%s warden=%s]",
                ticks / 20.0d / 3600.0d,
                anyTechChance(player) * 100.0f,
                eyeChance(player) * 100.0f,
                mangekyoChance(player) * 100.0f,
                gate4Chance(player) * 100.0f,
                gate5Chance(player) * 100.0f,
                powerBonus(player) * 100.0f,
                has(player, "elder_guardian"), has(player, "wither"),
                has(player, "ender_dragon"), has(player, "warden"));
    }
}
