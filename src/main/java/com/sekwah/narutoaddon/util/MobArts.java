package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.HiramekareiAbility;
import com.sekwah.narutoaddon.block.NarutoBlocks;
import com.sekwah.narutoaddon.abilities.jutsus.KaiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ShadowGrabAbility;
import com.sekwah.narutoaddon.bounty.BountyTier;
import com.sekwah.narutoaddon.bounty.ContractProfile;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.enemychakra.EnemyChakra;
import com.sekwah.narutoaddon.client.renderer.ModeAura;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.SubstitutionLogEntity;
import com.sekwah.narutoaddon.entity.ai.MobStyleGenerator;
import com.sekwah.narutoaddon.entity.ai.SafeMeleeAttackGoal;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.WaterBulletJutsuEntity;
import com.sekwah.narutoaddon.entity.projectile.ShurikenEntity;
import com.sekwah.narutoaddon.item.HidanScytheItem;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.item.weapons.KabutowariItem;
import com.sekwah.narutoaddon.item.weapons.KibaItem;
import com.sekwah.narutoaddon.item.weapons.NuibariItem;
import com.sekwah.narutoaddon.item.weapons.SamehadaItem;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.events.BountyEvents;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.network.MobAuraBroadcast;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundHengePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.PatrollingMonster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The test module's mob side: hostile mobs spending their hidden {@link EnemyChakra} pool on
 * techniques. The system mirrors the clone side ({@code util/CloneSelfArts} and friends) rather
 * than the player {@code Ability} classes, because those are bound to a {@code Player} and its
 * skill-tree data.
 *
 * <p>Each mob rolls a style once ({@link MobStyleGenerator}) from its UUID and max health; the
 * style decides which techniques it knows, its element, how many gates it may open and whether its
 * shadow clone leaves one copy or two. Every cast is paid out of the mob's own hidden pool with
 * {@link EnemyChakra#spend(LivingEntity, float)}, which deliberately does not set the
 * externally-drained flag. Cooldowns and stance timers live in the mob's persistent data, so they
 * survive a chunk unload.</p>
 *
 * <p>Server side only. All entry points are called from {@code events/MobJutsuEvents}.</p>
 */
public final class MobArts {

    private MobArts() {
    }

    // ---------------------------------------------------------------------------------------------
    // Persistent tags
    // ---------------------------------------------------------------------------------------------
    public static final String TAG_STYLE_READY = "narutoaddon:mob_style_ready";
    public static final String TAG_STYLE_VERSION = "narutoaddon:mob_style_version";
    public static final int STYLE_VERSION = 15;
    public static final String TAG_MOVES = "narutoaddon:mob_moves";
    public static final String TAG_EYE = "narutoaddon:mob_eye";
    public static final int EYE_NONE = 0;
    public static final int EYE_SHARINGAN = 1;
    public static final int EYE_BYAKUGAN = 2;
    public static final int EYE_MANGEKYO = 3;
    public static final String TAG_EYE_OPEN_UNTIL = "narutoaddon:mob_eye_open_until";
    public static final String TAG_EYE_CD_UNTIL = "narutoaddon:mob_eye_cd_until";
    public static final String TAG_POWER_BONUS = "narutoaddon:mob_power_bonus";
    public static final String TAG_SHARINGAN_READ_UNTIL = "narutoaddon:mob_sharingan_read_until";
    public static final String TAG_ROTATION_UNTIL = "narutoaddon:mob_rotation_until";
    public static final String TAG_CIRCULAR_UNTIL = "narutoaddon:mob_circular_until";
    public static final String TAG_SUSANOO_UNTIL = "narutoaddon:mob_susanoo_until";
    public static final String TAG_SUSANOO_SHIELD = "narutoaddon:mob_susanoo_shield";
    public static final String TAG_KAMUI_UNTIL = "narutoaddon:mob_kamui_until";
    public static final String TAG_TRAIL_TARGET = "narutoaddon:mob_trail_target";
    public static final String TAG_TRAIL_UNTIL = "narutoaddon:mob_trail_until";
    public static final String TAG_KOTO_UNTIL = "narutoaddon:mob_koto_until";
    public static final String TAG_KOTO_SOURCE = "narutoaddon:mob_koto_source";
    public static final String TAG_BLACK_SHURIKEN = "narutoaddon:mob_black_shuriken";
    public static final String TAG_NUIBARI_NEEDLE = "narutoaddon:mob_nuibari_needle";
    public static final String TAG_HIDAN_MARK = "narutoaddon:mob_hidan_mark";
    public static final String TAG_ADAPT_PREFIX = "narutoaddon:mob_adapt_";
    public static final String TAG_GATES_LEVEL = "narutoaddon:mob_gates_level";
    public static final String TAG_CLONE_COUNT = "narutoaddon:mob_clone_count";
    public static final String TAG_NATURE = "narutoaddon:mob_nature";
    public static final String TAG_HENGE_KIND = "narutoaddon:mob_henge_kind";
    public static final String TAG_HENGE_PLAYER_UUID = "narutoaddon:mob_henge_player_uuid";
    public static final String TAG_HENGE_PLAYER_NAME = "narutoaddon:mob_henge_player_name";
    public static final String TAG_KAMAE_STANCE = "narutoaddon:mob_kamae_stance";
    public static final String TAG_ARCHETYPE = "narutoaddon:mob_archetype";
    /** Comma-separated internal traits (one per archetype) the mob was given. */
    public static final String TAG_TRAITS = "narutoaddon:mob_traits";
    public static final String TAG_ELITE = "narutoaddon:mob_elite";
    /** Cartographer bounty target markers and the contract it belongs to. */
    public static final String TAG_CONTRACT_BOSS = "narutoaddon:contract_boss";
    public static final String TAG_CONTRACT_ID = "narutoaddon:contract_id";
    public static final String TAG_CONTRACT_OWNER = "narutoaddon:contract_owner";
    public static final String TAG_CONTRACT_TIER = "narutoaddon:contract_tier";
    public static final String TAG_CONTRACT_SEED = "narutoaddon:contract_seed";
    public static final String TAG_CONTRACT_XP = "narutoaddon:contract_xp";
    public static final String TAG_CONTRACT_REWARD = "narutoaddon:contract_reward";
    public static final String TAG_CLONE_CAMELLIA = "narutoaddon:mob_clone_camellia";
    public static final float CLONE_CAMELLIA_CHANCE = 0.08f;
    public static final String TAG_ROLE = "narutoaddon:mob_role";
    public static final String TAG_RETREAT_UNTIL = "narutoaddon:mob_retreat_until";
    public static final String TAG_PENDING_MOVE = "narutoaddon:mob_pending_move";
    public static final String TAG_PENDING_UNTIL = "narutoaddon:mob_pending_until";
    public static final String TAG_PENDING_TARGET = "narutoaddon:mob_pending_target";
    /** UUID of the body a contract boss or elite currently holds with Shadow Imitation. */
    public static final String TAG_MOB_SHADOW_TARGET = "narutoaddon:mob_shadow_target";
    private static final float SHADOW_GRAB_OPEN_COST = 20.0f;
    private static final int SHADOW_GRAB_MOB_CD = 300;
    private static final String SHADOW_GRAB_MOB_CD_KEY = "shadow_grab_mob";
    public static final String TAG_COPIED_NATURE = "narutoaddon:mob_copied_nature";
    public static final String TAG_COPIED_UNTIL = "narutoaddon:mob_copied_until";
    public static final String TAG_HEAVY_CAST_UNTIL = "narutoaddon:mob_heavy_cast_until";
    public static final String TAG_MENTAL_CD = "narutoaddon:mob_mental_cd_until";
    public static final int MAX_HEAVY_CASTERS = 2;

    /** Ranged-duel AI: who shot us, how long we keep hunting them, and when we are under fire. */
    public static final String TAG_RANGED_ATTACKER = "narutoaddon:mob_ranged_attacker";
    public static final String TAG_RANGED_ATTACKER_UNTIL = "narutoaddon:mob_ranged_attacker_until";
    public static final String TAG_RANGED_PRESSURE_UNTIL = "narutoaddon:mob_ranged_pressure_until";
    public static final String TAG_DODGE_UNTIL = "narutoaddon:mob_dodge_until";
    private static final int RANGED_HUNT_TICKS = 160;
    private static final int RANGED_PRESSURE_TICKS = 100;
    private static final double RANGED_REACTION_RADIUS = 9.0d;
    private static final double RANGED_REACTION_RADIUS_PRIORITY = 12.0d;
    /** Contract bosses of tier 2 and above may swap out with a substitution log. */
    private static final float SUBSTITUTION_COST = 20.0f;
    private static final int SUBSTITUTION_CD = 300;
    private static final int SUBSTITUTION_INVIS_TICKS = 10;
    /** Tier 2-5 contract bosses regenerate and, after 15 s without being hit, channel healing. */
    private static final int CONTRACT_HEAL_DELAY = 300;
    private static final int CONTRACT_HEAL_INTERVAL = 10;
    private static final float CONTRACT_HEAL_SHARE = 0.04f;
    private static final float CONTRACT_HEAL_COST = 6.0f;
    public static final String TAG_LAST_HURT_TICK = "narutoaddon:contract_last_hurt_tick";
    public static final String TAG_HEAL_CHANNEL_UNTIL = "narutoaddon:contract_heal_until";

    public static final String TAG_CLONE = "narutoaddon:mob_clone";
    public static final String TAG_CLONE_OWNER = "narutoaddon:mob_clone_owner";
    public static final String TAG_CLONE_UNTIL = "narutoaddon:mob_clone_until";
    /** Who recently hit this mob and until when its clones should defend it. */
    public static final String TAG_DEFENDER_TARGET = "narutoaddon:mob_defender_target";
    public static final String TAG_DEFENDER_UNTIL = "narutoaddon:mob_defender_until";
    /** Clone charm carried by the spawner's offhand: paper bomb, totem, smoke bomb or crystal. */
    public static final String TAG_CLONE_EXPLOSIVE = "narutoaddon:mob_clone_explosive";
    public static final String TAG_CLONE_TOTEM = "narutoaddon:mob_clone_totem";
    public static final String TAG_CLONE_SMOKE = "narutoaddon:mob_clone_smoke";
    public static final String TAG_CLONE_CHAKRA = "narutoaddon:mob_clone_chakra";
    public static final float CLONE_CHARM_CHANCE = 0.35f;

    public static final String TAG_HENGE = "narutoaddon:mob_henge";
    public static final String TAG_HENGE_TYPE = "narutoaddon:mob_henge_type";
    /** The disguise type chosen from nearby peaceful mobs / the local environment, once per mob. */
    public static final String TAG_HENGE_DISGUISE = "narutoaddon:mob_henge_disguise_type";
    /** How far around the spawn point the one-time disguise scan looks. */
    public static final double HENGE_SCAN_RADIUS = 64.0d;
    /** The original mob's custom name, empty when it had none. */
    public static final String TAG_HENGE_NAME = "narutoaddon:mob_henge_name";
    public static final String TAG_HENGE_NBT = "narutoaddon:mob_henge_nbt";
    public static final String TAG_HENGE_HP = "narutoaddon:mob_henge_hp";
    public static final String TAG_HENGE_UNTIL = "narutoaddon:mob_henge_until";

    public static final String TAG_SHIELD_POINTS = "narutoaddon:mob_shield_points";
    /** Command override for a mob's visible aura: a {@code ModeAura} code, absent when it wears its own. */
    public static final String TAG_DEBUG_AURA = "narutoaddon:mob_debug_aura";

    /** On a thrown shadow-shuriken: this blade leaves a shadow clone of its thrower where it lands. */
    public static final String TAG_SHADOW_BLADE = "narutoaddon:mob_shadow_blade";
    public static final String TAG_SHADOW_BLADE_NBT = "narutoaddon:mob_shadow_blade_nbt";
    public static final String TAG_SHADOW_BLADE_OWNER = "narutoaddon:mob_shadow_blade_owner";
    /** Marks an arrow that already rolled its Naruto tipped-arrow effect. */
    public static final String TAG_TIPPED_ARROW = "narutoaddon:mob_tipped_arrow";
    public static final float SKELETON_TIPPED_ARROW_CHANCE = 0.35f;
    /** Elite (mini-boss) chance for an ordinary styled mob and for a pillager patrol captain. */
    public static final float ELITE_CHANCE = 0.04f;
    public static final float CAPTAIN_ELITE_CHANCE = 0.25f;

    private static final String CD_PREFIX = "narutoaddon:mob_cd_";
    private static final String UNTIL_PREFIX = "narutoaddon:mob_until_";

    // ---- Costs, durations and cooldowns (mob versions; fixed, no mastery) ----
    private static final int MENTAL_CD = 300;
    private static final float KAI_COST = 25.0f;
    private static final int KAI_CD = 200;
    private static final float SHIELD_COST = 25.0f;
    private static final int SHIELD_DURATION = 300;
    private static final int SHIELD_CD = 400;
    private static final float CLONE_COST = 40.0f;
    private static final int CLONE_CD = 600;
    private static final int CLONE_LIFETIME = 300;
    private static final float HENGE_COST = 30.0f;
    private static final int HENGE_DURATION = 300;
    private static final int HENGE_CD = 1200;
    /** Hit of a henge animal when the original mob had no attack damage to carry over. */
    private static final float HENGE_FALLBACK_DAMAGE = 2.0f;
    private static final float GENJUTSU_COST = 35.0f;
    private static final int GENJUTSU_CD = 300;
    private static final int PLAYER_GENJUTSU_CD = 600;
    private static final int GENJUTSU_MOB_TICKS = 200;
    private static final int GENJUTSU_PLAYER_TICKS = 120;
    private static final int ELEMENTAL_BLAST_CD = 160;
    private static final int PEACOCK_CD = 200;
    private static final int TIGER_CD = 240;
    private static final int ELEPHANT_CD = 300;
    private static final int AMATERASU_CD = 600;
    private static final int TSUKUYOMI_CD = 600;
    private static final int KOTOAMATSUKAMI_CD = 1200;
    private static final int SUSANOO_CD = 600;
    private static final int KAMUI_CD = 500;
    private static final int KAGUTSUCHI_CD = 400;
    private static final int BLACK_SHURIKEN_CD = 300;
    private static final int KURAI_CD = 300;
    private static final int CHAKRA_TRAIL_CD = 300;
    private static final int ROTATION_CD = 160;
    private static final int AIR_PALM_CD = 120;
    private static final int PALM_LANCE_CD = 160;
    private static final int SIXTY_FOUR_PALMS_CD = 300;
    private static final int MOUNTAIN_COLLAPSE_CD = 300;
    private static final int JUKEN_PURGE_CD = 300;
    private static final int CIRCULAR_BLOCK_CD = 200;
    private static final int SUGGESTION_CD = 300;
    private static final float SHURIKEN_SHADOW_COST = 30.0f;
    private static final int SHURIKEN_SHADOW_CD = 300;
    private static final float WATER_BULLET_COST = 15.0f;
    private static final int WATER_BULLET_CD = 160;
    private static final float KUNAI_COST = 6.0f;
    private static final int KUNAI_CD = 100;
    private static final float DASH_COST = 8.0f;
    private static final int DASH_CD = 140;
    private static final float VACUUM_COST = 20.0f;
    private static final int VACUUM_CD = 240;
    private static final float CUT_COST = 15.0f;
    private static final int CUT_CD = 160;
    private static final float KESA_COST = 12.0f;
    private static final int KESA_CD = 140;
    private static final float STANCE_COST = 15.0f;
    private static final int STANCE_DURATION = 200;
    private static final int STANCE_CD = 300;
    private static final float EDGE_COST = 10.0f;
    private static final int EDGE_CD = 300;
    private static final float PALM_COST = 8.0f;
    private static final int PALM_CD = 300;
    private static final float SIZE_COST = 8.0f;
    private static final int SIZE_DURATION = 200;
    private static final int SIZE_CD = 400;
    private static final float GATE_COST_PER_GATE = 15.0f;
    private static final int GATES_DURATION = 240;
    private static final int GATES_CD = 600;
    private static final float CURSE_COST = 30.0f;
    private static final float CURSE_HEALTH = 4.0f;
    private static final int CURSE_DURATION = 300;
    private static final int CURSE_CD = 600;
    private static final float FIST_COST = 3.0f;
    private static final float PALM_BLOCK_COST = 4.0f;
    private static final float PALM_BLOCK_CHANCE = 0.45f;
    private static final float PALM_BLOCK_COUNTER = 3.0f;

    // Fixed modifier ids (per-entity attributes, so one id per effect is enough).
    private static final UUID SIZE_REACH_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e01");
    private static final UUID SIZE_SPEED_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e02");
    private static final UUID KAMAE_DAMAGE_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e03");
    private static final UUID KAMAE_SPEED_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e04");
    private static final UUID GATES_DAMAGE_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e05");
    private static final UUID GATES_SPEED_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e06");
    private static final UUID CURSE_DAMAGE_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e07");
    private static final UUID POWER_HEALTH_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e08");
    private static final UUID POWER_DAMAGE_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e09");
    private static final UUID TRAIT_ATTACK_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e10");
    private static final UUID TRAIT_SPEED_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e11");
    private static final UUID TRAIT_ARMOR_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e12");
    private static final UUID TRAIT_KB_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e13");
    private static final UUID ELITE_HEALTH_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e14");
    private static final UUID ELITE_DAMAGE_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e15");
    private static final UUID CURSE_TWO_DAMAGE_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e16");
    private static final UUID CONTRACT_HEALTH_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e17");
    private static final UUID CONTRACT_DAMAGE_ID = UUID.fromString("5a2f6c11-0d4b-4b8e-9a55-0f0d6a7c1e18");

    private static final String[] SWORD_MOVES = {
            MobStyleGenerator.ELEMENTAL_EDGE, MobStyleGenerator.KAMAE,
            MobStyleGenerator.BLEEDING_BLADE, MobStyleGenerator.KESA_GIRI,
            MobStyleGenerator.VACUUM_BLADE, MobStyleGenerator.PROJECTILE_CUT
    };

    // ---------------------------------------------------------------------------------------------
    // Style and state helpers
    // ---------------------------------------------------------------------------------------------

    public static boolean isHengeDisguise(Entity entity) {
        return entity.getPersistentData().getBoolean(TAG_HENGE);
    }

    /**
     * A raider that still belongs to an ongoing raid. Vanilla's raid keeps the raider entity in
     * its wave list, so swapping it for a non-raider disguise would make the raid drop it and
     * end the wave early; such a mob must not use henge while the raid is active.
     */
    public static boolean isActiveRaidRaider(Mob mob) {
        return mob instanceof Raider raider && raider.hasActiveRaid();
    }

    public static boolean isMobClone(Entity entity) {
        return entity.getPersistentData().getBoolean(TAG_CLONE);
    }

    /** True for bodies the module itself owns or that must never cast (markers, clones, summons). */
    public static boolean isExcludedMob(Mob mob) {
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        if (key != null && "narutoaddon".equals(key.getNamespace())) {
            return true;
        }
        return isMobClone(mob) || isHengeDisguise(mob);
    }

    /** True for a mob spawned by a cartographer bounty contract (never for its shadow clones). */
    public static boolean isContractTarget(Entity entity) {
        return entity != null && !isMobClone(entity) && !ImpureResurrectionEvents.isSummon(entity)
                && entity.getPersistentData().getBoolean(TAG_CONTRACT_BOSS);
    }

    /** Clears every style tag and attribute modifier a previous roll may have left on the mob. */
    private static void resetStyle(Mob mob, CompoundTag data) {
        data.remove(TAG_STYLE_READY);
        data.remove(TAG_MOVES);
        data.remove(TAG_GATES_LEVEL);
        data.remove(TAG_EYE);
        data.remove(TAG_CLONE_COUNT);
        data.remove(TAG_NATURE);
        data.remove(TAG_HENGE_KIND);
        data.remove(TAG_HENGE_DISGUISE);
        data.remove(TAG_KAMAE_STANCE);
        data.remove(TAG_ARCHETYPE);
        data.remove(TAG_POWER_BONUS);
        data.remove(TAG_TRAITS);
        data.remove(TAG_ELITE);
        data.remove(TAG_ROLE);
        data.remove(TAG_PENDING_MOVE);
        data.remove(TAG_PENDING_UNTIL);
        data.remove(TAG_PENDING_TARGET);
        data.remove(TAG_RETREAT_UNTIL);
        data.remove(TAG_COPIED_NATURE);
        data.remove(TAG_COPIED_UNTIL);
        data.remove(MobCopyArts.TAG_LEARNED);
        data.remove(TAG_RANGED_ATTACKER);
        data.remove(TAG_RANGED_ATTACKER_UNTIL);
        data.remove(TAG_RANGED_PRESSURE_UNTIL);
        data.remove(TAG_DODGE_UNTIL);
        data.remove(TAG_LAST_HURT_TICK);
        data.remove(TAG_HEAL_CHANNEL_UNTIL);
        removeModifier(mob, Attributes.ATTACK_DAMAGE, TRAIT_ATTACK_ID);
        removeModifier(mob, Attributes.MOVEMENT_SPEED, TRAIT_SPEED_ID);
        removeModifier(mob, Attributes.ARMOR, TRAIT_ARMOR_ID);
        removeModifier(mob, Attributes.KNOCKBACK_RESISTANCE, TRAIT_KB_ID);
        removeModifier(mob, Attributes.MAX_HEALTH, ELITE_HEALTH_ID);
        removeModifier(mob, Attributes.ATTACK_DAMAGE, ELITE_DAMAGE_ID);
        removeModifier(mob, Attributes.ATTACK_DAMAGE, CURSE_TWO_DAMAGE_ID);
        removeModifier(mob, Attributes.MAX_HEALTH, CONTRACT_HEALTH_ID);
        removeModifier(mob, Attributes.ATTACK_DAMAGE, CONTRACT_DAMAGE_ID);
    }

    public static void ensureStyle(Mob mob) {
        CompoundTag data = mob.getPersistentData();
        if (data.getBoolean(TAG_STYLE_READY) && data.getInt(TAG_STYLE_VERSION) == STYLE_VERSION) {
            return;
        }
        // Contract targets carry their own deterministic build; it never depends on the nearby
        // player's progression and is re-applied from the stored seed if the style version moved.
        if (isContractTarget(mob)) {
            ResourceLocation contractKey = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
            applyContractStyle(mob, data.getInt(TAG_CONTRACT_TIER), data.getLong(TAG_CONTRACT_SEED),
                    contractKey == null ? "" : contractKey.toString());
            return;
        }
        // Wait for a player before consuming this mob's one roll. Marking it ready with no player
        // nearby used to leave it permanently ordinary, even after a player walked up to it.
        net.minecraft.world.entity.player.Player player = MobJutsuProgress.bestPlayerNear(mob);
        if (player == null) {
            return;
        }
        // A style rolled by an older build is discarded and rolled again under the new rules.
        resetStyle(mob, data);
        // Older builds handed out katanas before the technique gate; drop that blade so the
        // fresh roll can arm only blade styles.
        if (mob.getMainHandItem().is(NarutoItems.KATANA.get())) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }

        data.putBoolean(TAG_STYLE_READY, true);
        data.putInt(TAG_STYLE_VERSION, STYLE_VERSION);

        ResourceLocation typeKey = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        String entityPath = typeKey == null ? "" : typeKey.getPath();
        long seed = mob.getUUID().getMostSignificantBits() * 31L
                + mob.getUUID().getLeastSignificantBits()
                ^ (long) (typeKey == null ? 0 : typeKey.hashCode());
        java.util.Random rng = new java.util.Random(seed ^ 0x9E3779B97F4A7C15L);

        // Progress scales with the player's unlocked skill-tree nodes and with the world around
        // the mob (night, Nether/End, extreme climates).
        float envMult = MobJutsuProgress.environmentMultiplier(mob);
        float nodeMult = MobJutsuProgress.nodeMultiplier(player);
        float chanceMult = envMult * nodeMult;

        // First gate: does this mob know any techniques at all? Starts at 0% for the first five
        // minutes of the nearby player's game and rises to 15% at two hours, or 20/25/30/35% once
        // that player has downed the Elder Guardian / Wither / Dragon / Warden.
        if (rng.nextFloat() >= Math.min(1.0f, MobJutsuProgress.anyTechChance(player) * chanceMult)) {
            data.putString(TAG_MOVES, "");
            data.putInt(TAG_GATES_LEVEL, 0);
            data.putInt(TAG_EYE, EYE_NONE);
            EnemyChakra.refreshMax(mob);
            return;
        }

        boolean hasSword = BladePower.isSword(mob.getMainHandItem());
        boolean hasRangedWeapon = holdsRangedWeapon(mob);
        boolean ranged = MobStyleGenerator.isRangedMob(entityPath, hasRangedWeapon);
        boolean captain = mob instanceof PatrollingMonster patrol && patrol.isPatrolLeader();
        boolean elite = rng.nextFloat() < (captain ? CAPTAIN_ELITE_CHANCE : ELITE_CHANCE);
        MobStyleGenerator.Style style = MobStyleGenerator.generate(seed, mob.getMaxHealth(),
                hasSword, entityPath, hasRangedWeapon, elite);
        java.util.LinkedHashSet<String> moves = new java.util.LinkedHashSet<>(style.moves);
        int gateLevel = style.gateLevel;
        int eye = EYE_NONE;

        // Eyes: base Sharingan / Byakugan unlocked by the Elder Guardian; the Wither doubles the
        // eye chance and can turn a Sharingan into a Mangekyo; the Dragon and the Warden multiply
        // every eye roll by 1.5 each. Ranged mobs lean toward the Sharingan, melee mobs toward
        // the Byakugan and close-range arts.
        if (rng.nextFloat() < Math.min(1.0f, MobJutsuProgress.eyeChance(player) * chanceMult)) {
            eye = rng.nextFloat() < MobStyleGenerator.sharinganShare(ranged)
                    ? EYE_SHARINGAN : EYE_BYAKUGAN;
            if (eye == EYE_SHARINGAN
                    && rng.nextFloat() < Math.min(1.0f, MobJutsuProgress.mangekyoChance(player) * chanceMult)) {
                eye = EYE_MANGEKYO;
            }
        }
        if (eye == EYE_SHARINGAN) {
            moves.addAll(MobStyleGenerator.SHARINGAN_MOVES);
        } else if (eye == EYE_BYAKUGAN) {
            moves.addAll(MobStyleGenerator.BYAKUGAN_MOVES);
        } else if (eye == EYE_MANGEKYO) {
            moves.addAll(MobStyleGenerator.SHARINGAN_MOVES);
            moves.addAll(MobStyleGenerator.MANGEKYO_MOVES);
        }
        // Anyone who knows the genjutsu branch's basic illusion also knows its sharper player-
        // targeted sibling ("stranger's mind"), whether it came from the style or from an eye.
        if (moves.contains(MobStyleGenerator.GENJUTSU)) {
            moves.add(MobStyleGenerator.PLAYER_GENJUTSU);
        }
        // Curse seal II is the upgrade of the first stage (no flight for mobs).
        if (moves.contains(MobStyleGenerator.CURSE_SEAL_ONE)) {
            moves.add(MobStyleGenerator.CURSE_SEAL_TWO);
        }
        // Elementalists and natural element mobs get a basic elemental blast.
        if (moves.contains(MobStyleGenerator.ELEMENTAL_EDGE)
                || moves.contains(MobStyleGenerator.FLAME_FIST)
                || moves.contains(MobStyleGenerator.WATER_HAND)
                || "blaze".equals(entityPath) || "drowned".equals(entityPath)
                || "stray".equals(entityPath) || "iron_golem".equals(entityPath)) {
            moves.add(MobStyleGenerator.ELEMENTAL_BLAST);
        }

        // Gates 4-8: gate 4 from the Elder Guardian, gate 5 from the Wither, gate 6 from the
        // Dragon, gates 7-8 from the Warden; all scaled by the late bosses like the eye roll.
        if (rng.nextFloat() < Math.min(1.0f, MobJutsuProgress.gate4Chance(player) * chanceMult)) {
            gateLevel = Math.max(gateLevel, 4);
        }
        if (rng.nextFloat() < Math.min(1.0f, MobJutsuProgress.gate5Chance(player) * chanceMult)) {
            gateLevel = Math.max(gateLevel, 5);
        }
        if (rng.nextFloat() < Math.min(1.0f, MobJutsuProgress.gate6Chance(player) * chanceMult)) {
            gateLevel = Math.max(gateLevel, 6);
        }
        if (rng.nextFloat() < Math.min(1.0f, MobJutsuProgress.gate7Chance(player) * chanceMult)) {
            gateLevel = Math.max(gateLevel, 7);
        }
        if (rng.nextFloat() < Math.min(1.0f, MobJutsuProgress.gate8Chance(player) * chanceMult)) {
            gateLevel = Math.max(gateLevel, 8);
        }
        if (gateLevel >= 1) {
            moves.add(MobStyleGenerator.EIGHT_GATES);
        }
        if (gateLevel >= 4) {
            moves.add(MobStyleGenerator.PEACOCK);
        }
        if (gateLevel >= 5) {
            moves.add(MobStyleGenerator.TIGER);
        }
        if (gateLevel >= 6) {
            moves.add(MobStyleGenerator.GATE_ELEPHANT);
        }

        // Golems fight to protect the villagers: 75% of them get the chakra shield so they can
        // survive a focus and keep standing in front of a raid.
        if (mob instanceof net.minecraft.world.entity.animal.AbstractGolem
                && rng.nextFloat() < 0.75f) {
            moves.add(MobStyleGenerator.CHAKRA_SHIELD);
        }

        // Late-boss stat bonus: +5% max health and attack damage from the Dragon, +10% from the
        // Warden. Applied before the hidden chakra maximum is cached so the pool grows with it.
        float power = MobJutsuProgress.powerBonus(player);
        if (power > 0.0f) {
            applyPowerBonus(mob, power);
        }

        // Elite (mini-boss) ninja mobs: rare named variants with a stat boost, a guaranteed trait,
        // a chance to carry a sword that never drops, and the full seven-technique roll. A pillager
        // patrol captain is much more likely to be one.
        boolean bladeStyle = MobStyleGenerator.isBladeArchetype(style.archetype)
                && MobStyleGenerator.canUseBlade(entityPath, ranged);
        if (elite) {
            makeElite(mob, rng, bladeStyle);
        }
        // Only a mob that rolled a blade class gets a blade; ordinary and non-blade mobs stay
        // unarmed by the module (vanilla spawn equipment is left untouched).
        if (bladeStyle && !BladePower.isSword(mob.getMainHandItem())) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(NarutoItems.KATANA.get()));
            mob.setDropChance(EquipmentSlot.MAINHAND, 0.0f);
        }
        equipStyleGear(mob, rng, style.archetype);
        equipCloneShield(mob, rng, style.archetype);
        equipCloneCharm(mob, rng, moves);
        // An archetype trait is not guaranteed: 10% at the start, +5% for every tracked boss
        // (20% after the Elder Guardian, ..., 30% after all four). Elites always have one.
        if (elite || rng.nextFloat() < Math.min(1.0f, MobJutsuProgress.traitChance(player) * nodeMult)) {
            applyTraits(mob, style.archetype);
        } else {
            data.putString(TAG_TRAITS, "");
        }
        applyRole(mob, style.archetype);

        data.putString(TAG_MOVES, String.join(",", moves));
        data.putInt(TAG_GATES_LEVEL, gateLevel);
        data.putInt(TAG_EYE, eye);
        data.putInt(TAG_CLONE_COUNT, style.cloneCount);
        data.putInt(TAG_NATURE, style.nature);
        data.putInt(TAG_HENGE_KIND, style.hengeKind);
        prepareHengeDisguise(mob, style.hengeKind, moves.contains(MobStyleGenerator.HENGE));
        data.putInt(TAG_KAMAE_STANCE, style.kamaeStance);
        data.putInt(TAG_ARCHETYPE, style.archetype);
        // All style tags (eye, gates, elite, trait) are now in place, so rebuild the hidden pool
        // with the full strength multiplier instead of the plain health-only value.
        EnemyChakra.refreshMax(mob);
    }

    /**
     * Builds a cartographer bounty target from its contract seed. Unlike {@link #ensureStyle} this
     * ignores the nearby player's progression: the note already promised a shinobi with eyes,
     * gates and a weapon, so the mob always gets the profile {@code ContractProfile} rolls for the
     * same seed. Kai is always among its moves and the genjutsu gate treats it as immune.
     */
    public static void applyContractStyle(Mob mob, int tier, long seed, String bodyId) {
        CompoundTag data = mob.getPersistentData();
        resetStyle(mob, data);
        data.putBoolean(TAG_CONTRACT_BOSS, true);
        data.putInt(TAG_CONTRACT_TIER, tier);
        data.putLong(TAG_CONTRACT_SEED, seed);

        BountyTier rules = BountyTier.byId(tier);
        ContractProfile profile = ContractProfile.roll(seed, tier, bodyId);
        java.util.Random rng = new java.util.Random(seed ^ 0x2545F4914F6CDD1DL);
        java.util.LinkedHashSet<String> moves = new java.util.LinkedHashSet<>(profile.moves);

        float healthBefore = mob.getMaxHealth();
        float currentHealth = mob.getHealth();
        applyModifier(mob, Attributes.MAX_HEALTH, new AttributeModifier(CONTRACT_HEALTH_ID,
                "narutoaddon:contract_health", Math.max(0.0d, rules.healthMult() - 1.0d),
                AttributeModifier.Operation.MULTIPLY_BASE));
        applyModifier(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(CONTRACT_DAMAGE_ID,
                "narutoaddon:contract_damage", Math.max(0.0d, rules.damageMult() - 1.0d),
                AttributeModifier.Operation.MULTIPLY_BASE));

        equipStyleGear(mob, rng, profile.archetype);
        equipCloneShield(mob, rng, profile.archetype);
        equipCloneCharm(mob, rng, moves);
        ItemStack weapon = contractWeapon(profile.weaponId);
        if (!weapon.isEmpty()) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        }
        applyTraits(mob, profile.archetype);
        applyRole(mob, profile.archetype);
        data.putString(TAG_TRAITS, MobStyleGenerator.ARCHETYPE_NAMES[
                Math.floorMod(profile.archetype, MobStyleGenerator.ARCHETYPE_NAMES.length)]);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            mob.setDropChance(slot, 0.0f);
        }

        data.putString(TAG_MOVES, String.join(",", moves));
        data.putInt(TAG_GATES_LEVEL, profile.gates);
        data.putInt(TAG_EYE, profile.eye);
        data.putInt(TAG_CLONE_COUNT, profile.cloneCount);
        data.putInt(TAG_NATURE, profile.nature);
        data.putInt(TAG_HENGE_KIND, profile.hengeKind);
        prepareHengeDisguise(mob, profile.hengeKind, moves.contains(MobStyleGenerator.HENGE));
        data.putInt(TAG_KAMAE_STANCE, profile.kamaeStance);
        data.putInt(TAG_ARCHETYPE, profile.archetype);
        data.putBoolean(TAG_ELITE, true);
        data.putLong(TAG_LAST_HURT_TICK, mob.level().getGameTime());
        data.remove(TAG_HEAL_CHANNEL_UNTIL);
        data.putBoolean(TAG_STYLE_READY, true);
        data.putInt(TAG_STYLE_VERSION, STYLE_VERSION);

        EnemyChakra.refreshMax(mob);
        if (currentHealth >= healthBefore - 0.01f) {
            mob.setHealth(mob.getMaxHealth());
        }
    }

    private static ItemStack contractWeapon(String itemId) {
        ResourceLocation key = ResourceLocation.tryParse(itemId);
        net.minecraft.world.item.Item item = key == null ? null : ForgeRegistries.ITEMS.getValue(key);
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(item);
    }

    private static boolean holdsRangedWeapon(Mob mob) {
        return isRangedWeaponItem(mob.getMainHandItem()) || isRangedWeaponItem(mob.getOffhandItem());
    }

    private static boolean isRangedWeaponItem(ItemStack stack) {
        return stack.getItem() instanceof ProjectileWeaponItem
                || stack.getItem() instanceof TridentItem;
    }

    /** True when the mob carries any rolled Naruto style (techniques, eye, gates or a trait). */
    public static boolean hasNarutoStyle(Mob mob) {
        if (mob == null) {
            return false;
        }
        CompoundTag data = mob.getPersistentData();
        if (!data.getBoolean(TAG_STYLE_READY)) {
            return false;
        }
        return !data.getString(TAG_MOVES).isEmpty()
                || data.getInt(TAG_EYE) != EYE_NONE
                || data.getInt(TAG_GATES_LEVEL) > 0
                || !data.getString(TAG_TRAITS).isEmpty();
    }

    /** Sets or clears a command override on the mob's visible aura; {@code NONE} removes it. */
    public static void setDebugAura(Mob mob, int code) {
        if (mob == null) {
            return;
        }
        if (code <= ModeAura.NONE) {
            mob.getPersistentData().remove(TAG_DEBUG_AURA);
        } else {
            mob.getPersistentData().putInt(TAG_DEBUG_AURA, code);
        }
    }

    /** Current stance aura code for a mob, or {@code ModeAura.NONE} when it wears none. */
    public static int auraCode(Mob mob) {
        if (mob == null) {
            return ModeAura.NONE;
        }
        int debug = mob.getPersistentData().getInt(TAG_DEBUG_AURA);
        if (debug != ModeAura.NONE) {
            return debug;
        }
        if (isHengeDisguise(mob)) {
            return ModeAura.NONE;
        }
        if (isMobClone(mob)) {
            // A shadow copy wears the same stance shell as its creator, so it cannot be told
            // apart from the real boss by the aura alone.
            Mob owner = cloneOwner(mob);
            if (owner == null || owner == mob || isMobClone(owner)) {
                return ModeAura.NONE;
            }
            return auraCode(owner);
        }
        CompoundTag data = mob.getPersistentData();
        long now = mob.level().getGameTime();
        if (active(mob, MobStyleGenerator.EIGHT_GATES, now)) {
            int gates = Math.max(1, Math.min(8, data.getInt(TAG_GATES_LEVEL)));
            return ModeAura.GATES_FIRST + gates - 1;
        }
        if (data.getLong(TAG_SUSANOO_UNTIL) > now) {
            return ModeAura.SUSANOO;
        }
        if (active(mob, MobStyleGenerator.CURSE_SEAL_TWO, now)) {
            return ModeAura.CURSE_SEAL_TWO;
        }
        if (active(mob, MobStyleGenerator.CURSE_SEAL_ONE, now)) {
            return ModeAura.CURSE_SEAL_ONE;
        }
        return ModeAura.NONE;
    }

    /** Chakra multiplier for a styled mob: stronger eyes, gates and mini-bosses hold more chakra. */
    public static float chakraMultiplier(Mob mob) {
        if (mob == null) {
            return 1.0f;
        }
        CompoundTag data = mob.getPersistentData();
        float multiplier = MobStyleGenerator.chakraMultiplier(
                hasNarutoStyle(mob),
                data.getInt(TAG_EYE),
                data.getInt(TAG_GATES_LEVEL),
                data.getBoolean(TAG_ELITE),
                !data.getString(TAG_TRAITS).isEmpty());
        return Math.max(1.0f, multiplier);
    }

    /** Experience multiplier for a styled mob: stronger eyes, gates and elites pay more. */
    public static float experienceMultiplier(Mob mob) {
        if (mob == null || isMobClone(mob)) {
            return 1.0f;
        }
        CompoundTag data = mob.getPersistentData();
        float multiplier = MobStyleGenerator.experienceMultiplier(
                hasNarutoStyle(mob),
                data.getInt(TAG_EYE),
                data.getInt(TAG_GATES_LEVEL),
                data.getBoolean(TAG_ELITE),
                !data.getString(TAG_TRAITS).isEmpty());
        return Math.max(1.0f, multiplier);
    }

    /**
     * Gives a styled skeleton's arrows a chance to carry a harmful potion effect. The tag keeps
     * the roll to one per arrow even if the join event fires again.
     */
    public static void enhanceSkeletonArrow(Arrow arrow) {
        if (arrow == null || arrow.level().isClientSide) {
            return;
        }
        CompoundTag arrowData = arrow.getPersistentData();
        if (arrowData.getBoolean(TAG_TIPPED_ARROW)) {
            return;
        }
        if (!(arrow.getOwner() instanceof AbstractSkeleton skeleton) || !hasNarutoStyle(skeleton)) {
            return;
        }
        arrowData.putBoolean(TAG_TIPPED_ARROW, true);
        if (skeleton.getRandom().nextFloat() >= SKELETON_TIPPED_ARROW_CHANCE) {
            return;
        }
        int roll = skeleton.getRandom().nextInt(5);
        MobEffect effect;
        int duration;
        int amplifier;
        switch (roll) {
            case 0 -> {
                effect = MobEffects.POISON;
                duration = 600;
                amplifier = 0;
            }
            case 1 -> {
                effect = MobEffects.WEAKNESS;
                duration = 800;
                amplifier = 0;
            }
            case 2 -> {
                effect = MobEffects.MOVEMENT_SLOWDOWN;
                duration = 700;
                amplifier = 0;
            }
            case 3 -> {
                effect = MobEffects.WITHER;
                duration = 400;
                amplifier = 0;
            }
            default -> {
                effect = MobEffects.HARM;
                duration = 1;
                amplifier = 0;
            }
        }
        arrow.addEffect(new MobEffectInstance(effect, duration, amplifier));
    }

    /** Pops every shadow clone of a mob owner the moment that owner dies. */
    public static void onMobOwnerDeath(Mob owner) {
        if (owner == null || !(owner.level() instanceof ServerLevel level)
                || level.getServer() == null) {
            return;
        }
        String ownerId = owner.getStringUUID();
        for (ServerLevel serverLevel : level.getServer().getAllLevels()) {
            List<Mob> owned = new ArrayList<>();
            for (Entity entity : serverLevel.getAllEntities()) {
                if (entity instanceof Mob clone && isMobClone(clone)
                        && ownerId.equals(clone.getPersistentData().getString(TAG_CLONE_OWNER))) {
                    owned.add(clone);
                }
            }
            for (Mob clone : owned) {
                poof(clone);
                clone.discard();
            }
        }
    }

    private static void makeElite(Mob mob, java.util.Random rng, boolean bladeArchetype) {
        CompoundTag data = mob.getPersistentData();
        data.putBoolean(TAG_ELITE, true);
        float healthBefore = mob.getMaxHealth();
        float currentHealth = mob.getHealth();
        applyModifier(mob, Attributes.MAX_HEALTH, new AttributeModifier(ELITE_HEALTH_ID,
                "narutoaddon:mob_elite_health", 0.35d, AttributeModifier.Operation.MULTIPLY_BASE));
        applyModifier(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(ELITE_DAMAGE_ID,
                "narutoaddon:mob_elite_damage", 0.20d, AttributeModifier.Operation.MULTIPLY_BASE));
        EnemyChakra.refreshMax(mob);
        if (currentHealth >= healthBefore - 0.01f) {
            mob.setHealth(mob.getMaxHealth());
        }
        mob.setCustomName(Component.translatable("entity.narutoaddon.mob_elite", mob.getDisplayName()));
        mob.setCustomNameVisible(true);
        if (bladeArchetype && mob.getMainHandItem().isEmpty()) {
            ItemStack sword = null;
            // The super-elite 1%: Hidan's cursed scythe, the rarest weapon a mob can carry.
            if (rng.nextFloat() < 0.01f) {
                sword = new ItemStack(NarutoItems.HIDAN_SCYTHE.get());
            } else if (rng.nextFloat() < 0.60f) {
                sword = switch (rng.nextInt(9)) {
                    case 0 -> new ItemStack(NarutoItems.KATANA.get());
                    case 1 -> new ItemStack(NarutoItems.SAMEHADA.get());
                    case 2 -> new ItemStack(NarutoItems.HIRAMEKAREI.get());
                    case 3 -> new ItemStack(NarutoItems.SHIBUKI.get());
                    case 4 -> new ItemStack(NarutoItems.KUBIKIRIBOCHO.get());
                    case 5 -> new ItemStack(NarutoItems.KABUTOWARI.get());
                    case 6 -> new ItemStack(NarutoItems.KIBA.get());
                    case 7 -> new ItemStack(NarutoItems.NUIBARI.get());
                    default -> new ItemStack(Items.DIAMOND_SWORD);
                };
            }
            if (sword != null) {
                mob.setItemSlot(EquipmentSlot.MAINHAND, sword);
                mob.setDropChance(EquipmentSlot.MAINHAND, 0.0f);
            }
        }
        // Elite gear never drops, no matter which slot it sits in.
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            mob.setDropChance(slot, 0.0f);
        }
    }

    /** Headband, flak jacket and (for front-liners) lower armour, all non-droppable. */
    private static void equipStyleGear(Mob mob, java.util.Random rng, int archetype) {
        boolean ninjaLike = archetype == MobStyleGenerator.ARCHETYPE_NINJA
                || archetype == MobStyleGenerator.ARCHETYPE_ILLUSIONIST
                || archetype == MobStyleGenerator.ARCHETYPE_SUMMONER
                || archetype == MobStyleGenerator.ARCHETYPE_TRICKSTER
                || archetype == MobStyleGenerator.ARCHETYPE_ASSASSIN;
        boolean heavy = archetype == MobStyleGenerator.ARCHETYPE_TANK
                || archetype == MobStyleGenerator.ARCHETYPE_GUARDIAN
                || archetype == MobStyleGenerator.ARCHETYPE_BERSERKER
                || archetype == MobStyleGenerator.ARCHETYPE_BRAWLER;
        if (mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                && rng.nextFloat() < (ninjaLike ? 0.55f : 0.25f)) {
            ItemStack[] headbands = {
                    new ItemStack(NarutoItems.HEADBAND_LEAF.get()),
                    new ItemStack(NarutoItems.HEADBAND_ROCK.get()),
                    new ItemStack(NarutoItems.HEADBAND_SAND.get()),
                    new ItemStack(NarutoItems.HEADBAND_MIST.get()),
                    new ItemStack(NarutoItems.HEADBAND_CLOUD.get()),
                    new ItemStack(NarutoItems.HEADBAND_SOUND.get())
            };
            mob.setItemSlot(EquipmentSlot.HEAD, headbands[rng.nextInt(headbands.length)]);
            mob.setDropChance(EquipmentSlot.HEAD, 0.0f);
        }
        if (mob.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                && rng.nextFloat() < (heavy ? 0.45f : 0.20f)) {
            ItemStack chest = switch (rng.nextInt(3)) {
                case 0 -> new ItemStack(NarutoItems.FLAK_JACKET.get());
                case 1 -> new ItemStack(NarutoItems.FLAK_JACKET_NEW.get());
                default -> new ItemStack(NarutoItems.ANBU_ARMOR.get());
            };
            mob.setItemSlot(EquipmentSlot.CHEST, chest);
            mob.setDropChance(EquipmentSlot.CHEST, 0.0f);
        }
        if (heavy && mob.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
                && rng.nextFloat() < 0.30f) {
            mob.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            mob.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
            mob.setDropChance(EquipmentSlot.LEGS, 0.0f);
            mob.setDropChance(EquipmentSlot.FEET, 0.0f);
        }
    }

    /** Frontline archetypes sometimes carry a real shield in the offhand. */
    private static void equipCloneShield(Mob mob, java.util.Random rng, int archetype) {
        if (!mob.getOffhandItem().isEmpty()) {
            return;
        }
        float chance = switch (archetype) {
            case MobStyleGenerator.ARCHETYPE_TANK -> 0.45f;
            case MobStyleGenerator.ARCHETYPE_GUARDIAN -> 0.35f;
            case MobStyleGenerator.ARCHETYPE_BRAWLER -> 0.20f;
            default -> 0f;
        };
        if (chance <= 0.0f || rng.nextFloat() >= chance) {
            return;
        }
        mob.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        mob.setDropChance(EquipmentSlot.OFFHAND, 0.0f);
    }

    /**
     * Clone-capable mobs have a chance to carry an extra offhand charm that changes what their
     * shadow clones do: an explosive paper bomb, a totem of undying, a smoke bomb, a chakra
     * crystal, or a splash/lingering potion thrown where the clone dies. The item is non-droppable
     * and inherited by every clone the mob spawns.
     */
    private static void equipCloneCharm(Mob mob, java.util.Random rng, java.util.Set<String> moves) {
        if (!moves.contains(MobStyleGenerator.SHADOW_CLONE)
                && !moves.contains(MobStyleGenerator.SHURIKEN_SHADOW)) {
            return;
        }
        if (!mob.getOffhandItem().isEmpty() || rng.nextFloat() >= CLONE_CHARM_CHANCE) {
            return;
        }
        int roll = rng.nextInt(100);
        ItemStack charm;
        if (roll < 20) {
            charm = new ItemStack(NarutoBlocks.ITEM_PAPER_BOMB.get());
        } else if (roll < 35) {
            charm = new ItemStack(Items.TOTEM_OF_UNDYING);
        } else if (roll < 48) {
            charm = new ItemStack(NarutoItems.SMOKE_BOMB.get());
        } else if (roll < 60) {
            charm = new ItemStack(NarutoItems.CHAKRA_CRYSTAL.get());
        } else {
            charm = randomClonePotion(rng);
        }
        mob.setItemSlot(EquipmentSlot.OFFHAND, charm);
        mob.setDropChance(EquipmentSlot.OFFHAND, 0.0f);
    }

    /** A splash or lingering potion with one random harmful vanilla effect. */
    private static ItemStack randomClonePotion(java.util.Random rng) {
        Item item = rng.nextBoolean() ? Items.LINGERING_POTION : Items.SPLASH_POTION;
        var potion = switch (rng.nextInt(4)) {
            case 0 -> Potions.POISON;
            case 1 -> Potions.WEAKNESS;
            case 2 -> Potions.SLOWNESS;
            default -> Potions.HARMING;
        };
        return PotionUtils.setPotion(new ItemStack(item), potion);
    }

    /** Throws the potion a fallen clone was carrying at the place where the clone died. */
    public static void throwClonePotion(Level level, LivingEntity source, ItemStack potionStack) {
        if (level.isClientSide || potionStack.isEmpty()) {
            return;
        }
        ItemStack single = potionStack.copy();
        single.setCount(1);
        ThrownPotion potion = new ThrownPotion(level, source);
        potion.setItem(single);
        potion.setPos(source.getX(), source.getY() + Math.max(0.25d, source.getBbHeight() * 0.4d),
                source.getZ());
        potion.setDeltaMovement((source.getRandom().nextDouble() - 0.5d) * 0.12d, -0.35d,
                (source.getRandom().nextDouble() - 0.5d) * 0.12d);
        level.addFreshEntity(potion);
        level.playSound(null, source.getX(), source.getY(), source.getZ(),
                SoundEvents.SPLASH_POTION_THROW, SoundSource.PLAYERS, 0.7f, 1.0f);
    }

    /** Removes one carried splash/lingering potion from a dying clone's hands, or returns empty. */
    public static ItemStack takeCloneDeathPotion(LivingEntity clone) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack stack = clone.getItemBySlot(slot);
            if (!stack.is(Items.SPLASH_POTION) && !stack.is(Items.LINGERING_POTION)) {
                continue;
            }
            ItemStack single = stack.copy();
            single.setCount(1);
            stack.shrink(1);
            clone.setItemSlot(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
            return single;
        }
        return ItemStack.EMPTY;
    }

    /** Shield block for a mob carrying a real shield in its offhand. */
    public static boolean tryShieldBlock(Mob mob, LivingEntity attacker,
                                         net.minecraftforge.event.entity.living.LivingHurtEvent event,
                                         long now) {
        if (attacker == null || attacker == mob || !mob.getOffhandItem().is(Items.SHIELD)
                || !ready(mob, "shield_block", now)) {
            return false;
        }
        Vec3 toAttacker = attacker.position().subtract(mob.position());
        if (toAttacker.lengthSqr() > 1.0E-4d
                && mob.getLookAngle().dot(toAttacker.normalize()) < 0.1d) {
            return false;
        }
        if (mob.getRandom().nextFloat() >= 0.35f) {
            return false;
        }
        setCooldown(mob, "shield_block", now, 40);
        event.setCanceled(true);
        ItemStack shield = mob.getOffhandItem();
        shield.hurtAndBreak(1, mob, entity -> entity.broadcastBreakEvent(EquipmentSlot.OFFHAND));
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CRIT, mob.getX(),
                    mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                    10, 0.25d, 0.25d, 0.25d, 0.04d);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
        return true;
    }

    private static void applyRole(Mob mob, int archetype) {
        String role;
        switch (archetype) {
            case MobStyleGenerator.ARCHETYPE_ILLUSIONIST,
                 MobStyleGenerator.ARCHETYPE_SUMMONER -> role = "backline";
            case MobStyleGenerator.ARCHETYPE_ASSASSIN,
                 MobStyleGenerator.ARCHETYPE_DUELIST,
                 MobStyleGenerator.ARCHETYPE_SWORDSMAN -> role = "flank";
            case MobStyleGenerator.ARCHETYPE_ELEMENTALIST,
                 MobStyleGenerator.ARCHETYPE_NINJA,
                 MobStyleGenerator.ARCHETYPE_TRICKSTER -> role = "mid";
            default -> role = "frontline";
        }
        mob.getPersistentData().putString(TAG_ROLE, role);
    }

    private static void applyPowerBonus(Mob mob, float bonus) {
        float healthBefore = mob.getMaxHealth();
        float currentHealth = mob.getHealth();
        applyModifier(mob, Attributes.MAX_HEALTH, new AttributeModifier(POWER_HEALTH_ID,
                "narutoaddon:mob_power_health", bonus, AttributeModifier.Operation.MULTIPLY_BASE));
        applyModifier(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(POWER_DAMAGE_ID,
                "narutoaddon:mob_power_damage", bonus, AttributeModifier.Operation.MULTIPLY_BASE));
        EnemyChakra.refreshMax(mob);
        if (currentHealth >= healthBefore - 0.01f) {
            mob.setHealth(mob.getMaxHealth());
        }
        mob.getPersistentData().putFloat(TAG_POWER_BONUS, bonus);
    }

    /**
     * Internal traits tied to the rolled archetype. Each mob has exactly one trait; the trait is
     * stored as its archetype name in {@link #TAG_TRAITS} and may also install passive attribute
     * modifiers (the dynamic parts are read in the hurt/hit hooks).
     */
    private static void applyTraits(Mob mob, int archetype) {
        String trait = MobStyleGenerator.ARCHETYPE_NAMES[
                Math.floorMod(archetype, MobStyleGenerator.ARCHETYPE_NAMES.length)];
        mob.getPersistentData().putString(TAG_TRAITS, trait);
        switch (trait) {
            case "brawler" -> {
                applyModifier(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(TRAIT_ATTACK_ID,
                        "narutoaddon:mob_trait_attack", 0.10d, AttributeModifier.Operation.MULTIPLY_BASE));
                applyModifier(mob, Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(TRAIT_KB_ID,
                        "narutoaddon:mob_trait_kb", 0.5d, AttributeModifier.Operation.ADDITION));
            }
            case "ninja" -> applyModifier(mob, Attributes.MOVEMENT_SPEED, new AttributeModifier(TRAIT_SPEED_ID,
                    "narutoaddon:mob_trait_speed", 0.10d, AttributeModifier.Operation.MULTIPLY_BASE));
            case "guardian" -> applyModifier(mob, Attributes.ARMOR, new AttributeModifier(TRAIT_ARMOR_ID,
                    "narutoaddon:mob_trait_armor", 2.0d, AttributeModifier.Operation.ADDITION));
            case "assassin" -> applyModifier(mob, Attributes.MOVEMENT_SPEED, new AttributeModifier(TRAIT_SPEED_ID,
                    "narutoaddon:mob_trait_speed", 0.05d, AttributeModifier.Operation.MULTIPLY_BASE));
            case "trickster" -> applyModifier(mob, Attributes.MOVEMENT_SPEED, new AttributeModifier(TRAIT_SPEED_ID,
                    "narutoaddon:mob_trait_speed", 0.10d, AttributeModifier.Operation.MULTIPLY_BASE));
            case "tank" -> {
                applyModifier(mob, Attributes.ARMOR, new AttributeModifier(TRAIT_ARMOR_ID,
                        "narutoaddon:mob_trait_armor", 4.0d, AttributeModifier.Operation.ADDITION));
                applyModifier(mob, Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(TRAIT_KB_ID,
                        "narutoaddon:mob_trait_kb", 1.0d, AttributeModifier.Operation.ADDITION));
                applyModifier(mob, Attributes.MOVEMENT_SPEED, new AttributeModifier(TRAIT_SPEED_ID,
                        "narutoaddon:mob_trait_speed", -0.05d, AttributeModifier.Operation.MULTIPLY_BASE));
            }
            default -> {
                // swordsman, berserker, illusionist, elementalist, duelist, summoner and bomber
                // have fully dynamic traits handled in the hurt/hit hooks.
            }
        }
    }

    public static boolean hasTrait(Mob mob, String trait) {
        if (mob == null) {
            return false;
        }
        String raw = mob.getPersistentData().getString(TAG_TRAITS);
        if (raw.isEmpty()) {
            return false;
        }
        for (String part : raw.split(",")) {
            if (part.equals(trait)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasMove(Mob mob, String move) {
        String moves = mob.getPersistentData().getString(TAG_MOVES);
        if (moves.isEmpty()) {
            return false;
        }
        for (String part : moves.split(",")) {
            if (part.equals(move)) {
                return true;
            }
        }
        return false;
    }

    static boolean pay(Mob mob, float cost) {
        if (EnemyChakra.isSilenced(mob)) {
            return false;
        }
        if (EnemyChakra.pool(mob) < cost) {
            return false;
        }
        EnemyChakra.spend(mob, cost);
        return true;
    }

    /** Whether the player carries a way to break an illusion: the Kai node learned or a milk bucket. */
    public static boolean canCounterIllusion(Player player) {
        if (player == null) {
            return false;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data != null && AbilityUnlocks.isUnlocked(data, KaiAbility.ID)) {
            return true;
        }
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(Items.MILK_BUCKET)) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(Items.MILK_BUCKET)) {
                return true;
            }
        }
        return false;
    }

    /** Whether this target may be hit by a blinding/illusion technique. Mobs are always fair game. */
    static boolean mayIllude(LivingEntity target) {
        if (!(target instanceof Player player)) {
            return true;
        }
        return GenjutsuEvents.playerGenjutsuChance(player) > 0.0f
                && player.getPersistentData().getLong(TAG_MENTAL_CD) <= player.level().getGameTime();
    }

    /** Shared anti-chain cooldown: one blinding/illusion reach on a player per 15 seconds. */
    static void markMental(LivingEntity target, long now) {
        if (target instanceof Player player) {
            player.getPersistentData().putLong(TAG_MENTAL_CD, now + MENTAL_CD);
        }
    }

    static boolean ready(Mob mob, String move, long now) {
        return mob.getPersistentData().getLong(CD_PREFIX + move) <= now;
    }

    static void setCooldown(Mob mob, String move, long now, int ticks) {
        mob.getPersistentData().putLong(CD_PREFIX + move, now + ticks);
    }

    static boolean active(Mob mob, String move, long now) {
        return mob.getPersistentData().getLong(UNTIL_PREFIX + move) > now;
    }

    static void setActive(Mob mob, String move, long now, int ticks) {
        mob.getPersistentData().putLong(UNTIL_PREFIX + move, now + ticks);
    }

    private static boolean hasSword(Mob mob) {
        return BladePower.isSword(mob.getMainHandItem());
    }

    public static int eyeOf(Mob mob) {
        return mob.getPersistentData().getInt(TAG_EYE);
    }

    public static boolean eyeOpen(Mob mob, long now) {
        return eyeOf(mob) != EYE_NONE && mob.getPersistentData().getLong(TAG_EYE_OPEN_UNTIL) > now;
    }

    public static boolean isSharinganEye(Mob mob) {
        int eye = eyeOf(mob);
        return eye == EYE_SHARINGAN || eye == EYE_MANGEKYO;
    }

    public static boolean isByakuganEye(Mob mob) {
        return eyeOf(mob) == EYE_BYAKUGAN;
    }

    public static boolean isMangekyoEye(Mob mob) {
        return eyeOf(mob) == EYE_MANGEKYO;
    }

    private static void maintainEye(Mob mob, long now) {
        int eye = eyeOf(mob);
        if (eye == EYE_NONE) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        boolean open = data.getLong(TAG_EYE_OPEN_UNTIL) > now;
        if (open) {
            if (mob.tickCount % 20 == 0) {
                float upkeep = eye == EYE_MANGEKYO ? 2.0f : 1.0f;
                if (!pay(mob, upkeep)) {
                    data.remove(TAG_EYE_OPEN_UNTIL);
                    open = false;
                }
            }
        } else {
            LivingEntity target = mob.getTarget();
            if (target != null && target.isAlive()
                    && data.getLong(TAG_EYE_CD_UNTIL) <= now
                    && EnemyChakra.ratio(mob) > 0.2f && pay(mob, 10.0f)) {
                data.putLong(TAG_EYE_OPEN_UNTIL, now + 300L);
                data.putLong(TAG_EYE_CD_UNTIL, now + 400L);
                open = true;
                if (mob.level() instanceof ServerLevel level) {
                    level.sendParticles(eye == EYE_BYAKUGAN ? ParticleTypes.ENCHANT : ParticleTypes.CRIT,
                            mob.getX(), mob.getY() + mob.getBbHeight() * 0.7d, mob.getZ(),
                            12, 0.4d, 0.3d, 0.4d, 0.02d);
                    level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                            SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.5f,
                            eye == EYE_MANGEKYO ? 0.7f : 1.1f);
                }
            }
        }
        if (open && mob.tickCount % 5 == 0 && mob.level() instanceof ServerLevel level) {
            double y = mob.getY() + mob.getBbHeight() * 0.85d;
            if (eye == EYE_BYAKUGAN) {
                level.sendParticles(ParticleTypes.ENCHANT, mob.getX(), y, mob.getZ(),
                        2, 0.25d, 0.1d, 0.25d, 0.01d);
            } else if (eye == EYE_MANGEKYO) {
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, mob.getX(), y, mob.getZ(),
                        2, 0.25d, 0.1d, 0.25d, 0.01d);
            } else {
                level.sendParticles(ParticleTypes.CRIT, mob.getX(), y, mob.getZ(),
                        2, 0.25d, 0.1d, 0.25d, 0.01d);
            }
        }
    }

    /**
     * Wakes a sleeping Sharingan so a mob can read a technique that is happening right now. The
     * regular {@link #maintainEye} opens the eye only after a target has been acquired, which can
     * be a tick too late for a projectile that is already in flight; a copy observation uses this
     * helper instead so the eye is open at the moment the technique is seen.
     */
    public static boolean openEyeForCopy(Mob mob, long now) {
        if (!isSharinganEye(mob)) {
            return false;
        }
        if (eyeOpen(mob, now)) {
            return true;
        }
        CompoundTag data = mob.getPersistentData();
        if (data.getLong(TAG_EYE_CD_UNTIL) > now
                || EnemyChakra.ratio(mob) <= 0.1f
                || !pay(mob, 10.0f)) {
            return false;
        }
        data.putLong(TAG_EYE_OPEN_UNTIL, now + 300L);
        data.putLong(TAG_EYE_CD_UNTIL, now + 400L);
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(eyeOf(mob) == EYE_MANGEKYO ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.CRIT,
                    mob.getX(), mob.getY() + mob.getBbHeight() * 0.7d, mob.getZ(),
                    12, 0.4d, 0.3d, 0.4d, 0.02d);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.5f,
                    eyeOf(mob) == EYE_MANGEKYO ? 0.7f : 1.1f);
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Main tick
    // ---------------------------------------------------------------------------------------------

    /** Called every server tick for a hostile mob that is not a clone or a henge disguise. */
    public static void onMobTick(Mob mob) {
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }
        ensureStyle(mob);
        long now = level.getGameTime();
        MobAuraBroadcast.tick(mob);
        maintainStates(mob, now);
        if (maintainShadowHold(mob, level, now)) {
            return;
        }
        maintainEye(mob, now);
        maintainContractBossPassives(mob, level, now);
        maintainRangedCombat(mob, level, now);
        if (processPending(mob, level, now)) {
            return;
        }
        boolean retreating = handleRetreat(mob, level, now);
        if (mob.tickCount % 10 != 0) {
            return;
        }
        if (!mob.isAlive() || mob.isRemoved() || mob.isNoAi()) {
            return;
        }
        runPassives(mob, now);
        if (retreating) {
            return;
        }
        applyRoleMovement(mob);
        chooseAndCast(mob, level, now);
    }

    // ---------------------------------------------------------------------------------------------
    // Ranged-duel AI: react to thrown weapons, dodge, close in and shoot back
    // ---------------------------------------------------------------------------------------------

    /** Vanilla bosses that must always be able to answer a sniper even without a rolled style. */
    public static boolean isBossBody(Mob mob) {
        EntityType<?> type = mob.getType();
        return type == EntityType.WITHER || type == EntityType.ENDER_DRAGON
                || type == EntityType.WARDEN || type == EntityType.ELDER_GUARDIAN
                || mob.getMaxHealth() >= 150.0f;
    }

    /** True for every body the mob-jutsu module treats as a Naruto combatant. */
    private static boolean isNarutoCombatant(Mob mob) {
        return mob != null && (hasNarutoStyle(mob) || isContractTarget(mob) || isBossBody(mob));
    }

    /** Marked bounty targets and bosses get quicker, longer-ranged and more evasive reactions. */
    public static boolean isPriorityRangedDuelist(Mob mob) {
        return mob != null && (isContractTarget(mob) || isBossBody(mob));
    }

    public static boolean underRangedPressure(Mob mob, long now) {
        if (mob == null) {
            return false;
        }
        CompoundTag data = mob.getPersistentData();
        return data.getLong(TAG_RANGED_PRESSURE_UNTIL) > now
                || data.getLong(TAG_RANGED_ATTACKER_UNTIL) > now;
    }

    /** Called from the hurt hook when a projectile lands on a styled mob or a boss. */
    public static void onProjectileHit(Mob victim, LivingEntity shooter, Entity direct, long now) {
        if (victim == null || victim.level().isClientSide
                || isMobClone(victim) || isHengeDisguise(victim)) {
            return;
        }
        // A mob hit before its first tick still gets its roll now, so the answer is not lost.
        ensureStyle(victim);
        if (!isNarutoCombatant(victim)) {
            return;
        }
        CompoundTag data = victim.getPersistentData();
        data.putLong(TAG_RANGED_PRESSURE_UNTIL, Math.max(data.getLong(TAG_RANGED_PRESSURE_UNTIL),
                now + 80L));
        if (shooter != null && isValidRangedAttacker(victim, shooter)) {
            recordRangedAttacker(victim, shooter, now);
        }
        Vec3 motion = direct == null ? Vec3.ZERO : direct.getDeltaMovement();
        if (motion.lengthSqr() < 1.0E-4d && shooter != null) {
            motion = victim.position().subtract(shooter.position());
        }
        triggerDodge(victim, motion, now);
    }

    private static void recordRangedAttacker(Mob mob, LivingEntity attacker, long now) {
        CompoundTag data = mob.getPersistentData();
        data.putString(TAG_RANGED_ATTACKER, attacker.getStringUUID());
        data.putLong(TAG_RANGED_ATTACKER_UNTIL, now + RANGED_HUNT_TICKS);
        data.putLong(TAG_RANGED_PRESSURE_UNTIL, Math.max(data.getLong(TAG_RANGED_PRESSURE_UNTIL),
                now + RANGED_PRESSURE_TICKS));
        LivingEntity current = mob.getTarget();
        if (current == null || !current.isAlive() || !isValidRangedAttacker(mob, current)) {
            mob.setTarget(attacker);
        }
    }

    private static boolean isValidRangedAttacker(Mob mob, LivingEntity candidate) {
        if (candidate == null || candidate == mob || !candidate.isAlive() || candidate.isSpectator()) {
            return false;
        }
        if (!(candidate instanceof Player) && !(candidate instanceof Mob)) {
            return false;
        }
        if (candidate instanceof Player player) {
            if (player.isCreative() || player.isSpectator()) {
                return false;
            }
            Player master = playerSideOf(mob);
            if (master != null && (master.getUUID().equals(player.getUUID())
                    || Friends.isOwnSide(master, player))) {
                return false;
            }
            return true;
        }
        if (candidate instanceof Mob other && isMobClone(other)
                && mob.getStringUUID().equals(other.getPersistentData().getString(TAG_CLONE_OWNER))) {
            return false;
        }
        return true;
    }

    private static LivingEntity resolveTaggedLiving(Mob mob, ServerLevel level, String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        try {
            Entity found = level.getEntity(UUID.fromString(id));
            return found instanceof LivingEntity living && living.isAlive() ? living : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static void maintainRangedCombat(Mob mob, ServerLevel level, long now) {
        if (!mob.isAlive() || mob.isRemoved() || mob.isNoAi()) {
            return;
        }
        if (!isNarutoCombatant(mob)) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        if (data.getLong(TAG_RETREAT_UNTIL) > now) {
            return;
        }
        long attackerUntil = data.getLong(TAG_RANGED_ATTACKER_UNTIL);
        if (attackerUntil > now) {
            LivingEntity attacker = resolveTaggedLiving(mob, level,
                    data.getString(TAG_RANGED_ATTACKER));
            if (attacker != null && isValidRangedAttacker(mob, attacker)) {
                LivingEntity current = mob.getTarget();
                if (current == null || !current.isAlive() || !isValidRangedAttacker(mob, current)) {
                    mob.setTarget(attacker);
                }
                LivingEntity targetNow = mob.getTarget();
                if (targetNow != null) {
                    mob.getLookControl().setLookAt(targetNow, 30.0f, 30.0f);
                }
            } else if (attackerUntil > 0L) {
                data.remove(TAG_RANGED_ATTACKER);
                data.remove(TAG_RANGED_ATTACKER_UNTIL);
            }
        }
        if (data.getLong(TAG_RANGED_PRESSURE_UNTIL) > now) {
            LivingEntity target = mob.getTarget();
            if (target != null && target.isAlive()) {
                mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
                applyRangedStrafe(mob, target, now);
                if (mob.tickCount % 20 == 0) {
                    MobEffectInstance speed = mob.getEffect(MobEffects.MOVEMENT_SPEED);
                    if (speed == null || speed.getDuration() < 30) {
                        mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 0, false, false));
                    }
                }
            }
        }
        if ((mob.tickCount & 1) == 0) {
            scanIncomingProjectiles(mob, level, now);
        }
    }

    private static void scanIncomingProjectiles(Mob mob, ServerLevel level, long now) {
        double radius = isPriorityRangedDuelist(mob)
                ? RANGED_REACTION_RADIUS_PRIORITY : RANGED_REACTION_RADIUS;
        AABB box = mob.getBoundingBox().inflate(radius);
        Vec3 center = mob.getBoundingBox().getCenter();
        Projectile threat = null;
        LivingEntity threatOwner = null;
        double bestTime = Double.MAX_VALUE;
        double hitRadius = Math.max(mob.getBbWidth(), mob.getBbHeight()) * 0.5d + 0.75d;
        for (Entity entity : level.getEntitiesOfClass(Entity.class, box)) {
            if (!(entity instanceof Projectile projectile) || !projectile.isAlive()) {
                continue;
            }
            Entity owner = projectile.getOwner();
            if (owner == mob) {
                continue;
            }
            LivingEntity ownerLiving = owner instanceof LivingEntity living ? living : null;
            if (ownerLiving != null && !isValidRangedAttacker(mob, ownerLiving)) {
                continue;
            }
            Vec3 rel = projectile.position().subtract(center);
            double distSqr = rel.lengthSqr();
            if (distSqr < 1.0E-4d || distSqr > radius * radius) {
                continue;
            }
            Vec3 vel = projectile.getDeltaMovement();
            double speedSqr = vel.lengthSqr();
            if (speedSqr < 0.04d) {
                continue;
            }
            double approachT = -rel.dot(vel) / speedSqr;
            if (approachT < 0.0d || approachT > 16.0d) {
                continue;
            }
            Vec3 closest = rel.add(vel.scale(approachT));
            if (closest.lengthSqr() > hitRadius * hitRadius) {
                continue;
            }
            if (approachT < bestTime) {
                bestTime = approachT;
                threat = projectile;
                threatOwner = ownerLiving;
            }
        }
        if (threat == null) {
            return;
        }
        if (threatOwner != null && isValidRangedAttacker(mob, threatOwner)) {
            recordRangedAttacker(mob, threatOwner, now);
        }
        if (tryProjectileDefense(mob, level, threat, threatOwner, now)) {
            return;
        }
        triggerDodge(mob, threat.getDeltaMovement(), now);
    }

    private static boolean tryProjectileDefense(Mob mob, ServerLevel level, Projectile projectile,
                                                LivingEntity shooter, long now) {
        CompoundTag data = mob.getPersistentData();
        // Substitution: a marked contract boss leaves a log and slips out of the projectile's path.
        if (canSubstitute(mob) && performSubstitution(mob, shooter, level, now)) {
            return true;
        }
        // Byakugan Rotation: the chakra shell swats the blade back at its thrower.
        if (isByakuganEye(mob) && hasMove(mob, MobStyleGenerator.ROTATION)
                && data.getLong(TAG_ROTATION_UNTIL) <= now
                && ready(mob, MobStyleGenerator.ROTATION, now)
                && pay(mob, 10.0f)) {
            castRotation(mob, level, now);
            data.putLong(TAG_ROTATION_UNTIL, now + 30L);
            setCooldown(mob, MobStyleGenerator.ROTATION, now, ROTATION_CD);
            return true;
        }
        // Mangekyo Kamui: slip behind the shooter (or just let the blade pass through).
        if (eyeOf(mob) == EYE_MANGEKYO && hasMove(mob, MobStyleGenerator.KAMUI)
                && data.getLong(TAG_KAMUI_UNTIL) <= now
                && ready(mob, MobStyleGenerator.KAMUI, now)
                && pay(mob, 30.0f)) {
            if (shooter != null && shooter.isAlive()
                    && shooter.distanceToSqr(mob) <= 24.0d * 24.0d) {
                castKamui(mob, level, shooter, now);
            } else {
                data.putLong(TAG_KAMUI_UNTIL, now + 20L);
                data.putLong(UNTIL_PREFIX + MobStyleGenerator.KAMUI, now + 20L);
                level.sendParticles(ParticleTypes.PORTAL, mob.getX(),
                        mob.getY() + mob.getBbHeight() * 0.5d, mob.getZ(),
                        20, 0.4d, 0.6d, 0.4d, 0.08d);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7f, 0.8f);
            }
            setCooldown(mob, MobStyleGenerator.KAMUI, now, KAMUI_CD);
            return true;
        }
        // Susanoo: the ribcage takes the hit.
        if (eyeOf(mob) == EYE_MANGEKYO && hasMove(mob, MobStyleGenerator.SUSANOO)
                && !active(mob, MobStyleGenerator.SUSANOO, now)
                && ready(mob, MobStyleGenerator.SUSANOO, now)
                && heavySlotAvailable(mob, now) && pay(mob, 40.0f)) {
            castSusanoo(mob, level, now);
            setCooldown(mob, MobStyleGenerator.SUSANOO, now, SUSANOO_CD);
            return true;
        }
        // Chakra shield: a defensive bubble against a volley.
        if (hasMove(mob, MobStyleGenerator.CHAKRA_SHIELD)
                && data.getFloat(TAG_SHIELD_POINTS) <= 0.0f
                && ready(mob, MobStyleGenerator.CHAKRA_SHIELD, now)
                && pay(mob, SHIELD_COST)) {
            activateChakraShield(mob, level, now);
            setCooldown(mob, MobStyleGenerator.CHAKRA_SHIELD, now, SHIELD_CD);
            return true;
        }
        // Circular block: soften the blow when a full shield is not available.
        if (isByakuganEye(mob) && hasMove(mob, MobStyleGenerator.CIRCULAR_BLOCK)
                && data.getLong(TAG_CIRCULAR_UNTIL) <= now
                && ready(mob, MobStyleGenerator.CIRCULAR_BLOCK, now)
                && pay(mob, 10.0f)) {
            data.putLong(TAG_CIRCULAR_UNTIL, now + 80L);
            setCooldown(mob, MobStyleGenerator.CIRCULAR_BLOCK, now, CIRCULAR_BLOCK_CD);
            level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                    mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                    20, 0.5d, 0.6d, 0.5d, 0.02d);
            return true;
        }
        return false;
    }

    // ---- Substitution (contract bosses tier 2-5) ----

    private static boolean hasContractTierAtLeast(Mob mob, int minTier) {
        return mob != null && isContractTarget(mob)
                && mob.getPersistentData().getInt(TAG_CONTRACT_TIER) >= minTier;
    }

    /** True for marked bounty targets of tier 2 and above. */
    public static boolean canSubstitute(Mob mob) {
        return hasContractTierAtLeast(mob, 2);
    }

    /** Records that a tier 2-5 contract boss took a blow, resetting its out-of-combat heal timer. */
    public static void markContractCombatContact(Mob mob, long now) {
        if (!hasContractTierAtLeast(mob, 2)) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        data.putLong(TAG_LAST_HURT_TICK, now);
        data.remove(TAG_HEAL_CHANNEL_UNTIL);
    }

    /**
     * Tier 2 contract bosses carry Regeneration I, tiers 3-5 Regeneration II. After 15 seconds
     * without being hit they start a healing technique: every 0.5 s they spend 6 chakra to mend
     * 4 % of max health (at least 1 HP) with green particles until full or struck again.
     */
    private static void maintainContractBossPassives(Mob mob, ServerLevel level, long now) {
        if (!hasContractTierAtLeast(mob, 2)) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        int tier = data.getInt(TAG_CONTRACT_TIER);
        int regenAmplifier = tier <= 2 ? 0 : 1;
        if (mob.tickCount % 20 == 0) {
            MobEffectInstance current = mob.getEffect(MobEffects.REGENERATION);
            if (current == null || current.getAmplifier() < regenAmplifier
                    || current.getDuration() < 100) {
                mob.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 400,
                        regenAmplifier, false, false, false));
            }
        }
        long lastHurt = data.getLong(TAG_LAST_HURT_TICK);
        if (lastHurt <= 0L || now - lastHurt < CONTRACT_HEAL_DELAY) {
            return;
        }
        if (mob.getHealth() >= mob.getMaxHealth() - 1.0E-3f) {
            return;
        }
        if (!ready(mob, "contract_heal", now) || !pay(mob, CONTRACT_HEAL_COST)) {
            return;
        }
        setCooldown(mob, "contract_heal", now, CONTRACT_HEAL_INTERVAL);
        mob.heal(Math.max(1.0f, mob.getMaxHealth() * CONTRACT_HEAL_SHARE));
        boolean starting = data.getLong(TAG_HEAL_CHANNEL_UNTIL) <= now;
        data.putLong(TAG_HEAL_CHANNEL_UNTIL, now + CONTRACT_HEAL_INTERVAL + 5L);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, mob.getX(),
                mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                12, 0.4d, 0.5d, 0.4d, 0.02d);
        level.sendParticles(ParticleTypes.HEART, mob.getX(),
                mob.getY() + mob.getBbHeight() * 0.9d, mob.getZ(),
                2, 0.3d, 0.2d, 0.3d, 0.0d);
        if (starting) {
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 1.4f);
        }
    }

    /**
     * Clone sacrifice is rolled through the normal style, but a marked boss of tier 3-5 may always
     * sacrifice one of its living copies when a blow would kill it.
     */
    public static boolean canUseCloneSacrifice(Mob mob) {
        if (mob == null) {
            return false;
        }
        if (hasMove(mob, MobStyleGenerator.CLONE_SACRIFICE)) {
            return true;
        }
        return hasContractTierAtLeast(mob, 3);
    }

    /**
     * Reactive substitution on a lethal blow: cancels the hit, leaves a log where the boss stood
     * and blinks the body to a nearby safe spot away from the attacker. Returns true when saved.
     */
    public static boolean trySubstitutionSave(Mob mob, LivingEntity attacker,
                                              net.minecraftforge.event.entity.living.LivingHurtEvent event,
                                              long now) {
        if (event.isCanceled() || event.getAmount() < mob.getHealth()
                || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        // With a copy at hand, a tier 3-5 boss spends the clone first; substitution is the backup.
        if (canUseCloneSacrifice(mob) && nearestClone(mob, 16.0d) != null) {
            return false;
        }
        if (!(mob.level() instanceof ServerLevel level)
                || !performSubstitution(mob, attacker, level, now)) {
            return false;
        }
        event.setCanceled(true);
        mob.invulnerableTime = Math.max(mob.invulnerableTime, 20);
        return true;
    }

    private static boolean performSubstitution(Mob mob, LivingEntity threat, ServerLevel level, long now) {
        if (!canSubstitute(mob) || !ready(mob, "substitution", now)
                || !pay(mob, SUBSTITUTION_COST)) {
            return false;
        }
        Vec3 spot = findSubstitutionSpot(mob, threat, level);
        if (spot == null) {
            return false;
        }
        Vec3 origin = mob.position();
        setCooldown(mob, "substitution", now, SUBSTITUTION_CD);
        SubstitutionLogEntity log = new SubstitutionLogEntity(level);
        log.setPos(origin.x, origin.y + 1.0d, origin.z);
        level.addFreshEntity(log);
        mob.getNavigation().stop();
        mob.teleportTo(spot.x, spot.y, spot.z);
        mob.fallDistance = 0.0f;
        BossSaveCleanse.cleanseBoss(mob);
        mob.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, SUBSTITUTION_INVIS_TICKS,
                0, false, false));
        level.sendParticles(ParticleTypes.CLOUD, origin.x,
                origin.y + mob.getBbHeight() * 0.5d, origin.z,
                80, 0.5d, 0.7d, 0.5d, 0.0d);
        level.playSound(null, origin.x, origin.y, origin.z,
                com.sekwah.narutoaddon.sounds.NarutoSounds.SHADOW_CLONE_POOF.get(),
                SoundSource.PLAYERS, 0.7f, 1.3f);
        return true;
    }

    /** Finds a standable spot in a ring around the boss, preferably further away from the attacker. */
    static Vec3 findSubstitutionSpot(Mob mob, LivingEntity threat, ServerLevel level) {
        Vec3 from = mob.position();
        double[] radii = {8.0d, 12.0d, 6.0d, 16.0d};
        Vec3 away = threat == null ? Vec3.ZERO : from.subtract(threat.position());
        double baseAngle = away.x * away.x + away.z * away.z > 1.0E-4d
                ? Math.atan2(away.z, away.x) : Double.NaN;
        // Two passes: first a cone away from the attacker, then a full ring if the cone is blocked.
        for (int pass = 0; pass < 2; pass++) {
            for (double radius : radii) {
                for (int attempt = 0; attempt < 12; attempt++) {
                    double angle = Double.isNaN(baseAngle) || pass > 0
                            ? mob.getRandom().nextDouble() * Math.PI * 2.0d
                            : baseAngle + (mob.getRandom().nextDouble() - 0.5d) * 2.4d;
                    double x = from.x + Math.cos(angle) * radius;
                    double z = from.z + Math.sin(angle) * radius;
                    for (int dy = 1; dy >= -3; dy--) {
                        double y = from.y + dy;
                        if (y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight() - 1) {
                            continue;
                        }
                        BlockPos feet = BlockPos.containing(x, y, z);
                        if (!level.isLoaded(feet)
                                || !level.getBlockState(feet).isAir()
                                || !level.getBlockState(feet.above()).isAir()
                                || !level.getBlockState(feet.below()).blocksMotion()
                                || !level.getFluidState(feet).isEmpty()
                                || !level.getFluidState(feet.above()).isEmpty()) {
                            continue;
                        }
                        Vec3 target = new Vec3(feet.getX() + 0.5d, feet.getY(), feet.getZ() + 0.5d);
                        if (!level.noCollision(mob, mob.getBoundingBox().move(target.subtract(from)))) {
                            continue;
                        }
                        if (threat != null && threat.position().distanceToSqr(target) < 4.0d * 4.0d) {
                            continue;
                        }
                        return target;
                    }
                }
            }
            if (Double.isNaN(baseAngle)) {
                break;
            }
        }
        return null;
    }

    static void activateChakraShield(Mob mob, ServerLevel level, long now) {
        CompoundTag data = mob.getPersistentData();
        data.putFloat(TAG_SHIELD_POINTS, mob.getMaxHealth() * 0.75f);
        setActive(mob, MobStyleGenerator.CHAKRA_SHIELD, now, SHIELD_DURATION);
        level.sendParticles(ParticleTypes.ENCHANT, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5d,
                mob.getZ(), 30, 0.5d, 0.7d, 0.5d, 0.05d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.6f, 1.1f);
    }

    private static void triggerDodge(Mob mob, Vec3 projectileVelocity, long now) {
        if (mob == null || projectileVelocity == null) {
            return;
        }
        Vec3 flat = new Vec3(projectileVelocity.x, 0.0d, projectileVelocity.z);
        if (flat.lengthSqr() < 1.0E-4d) {
            return;
        }
        flat = flat.normalize();
        CompoundTag data = mob.getPersistentData();
        if (data.getLong(TAG_DODGE_UNTIL) > now) {
            return;
        }
        double side = mob.getRandom().nextBoolean() ? 1.0d : -1.0d;
        Vec3 lateral = new Vec3(-flat.z, 0.0d, flat.x).scale(side);
        if (!mob.level().noCollision(mob,
                mob.getBoundingBox().move(lateral.x * 0.55d, 0.0d, lateral.z * 0.55d))) {
            side = -side;
            lateral = lateral.scale(-1.0d);
            if (!mob.level().noCollision(mob,
                    mob.getBoundingBox().move(lateral.x * 0.55d, 0.0d, lateral.z * 0.55d))) {
                return;
            }
        }
        double strength = isPriorityRangedDuelist(mob) ? 0.62d : 0.46d;
        Vec3 current = mob.getDeltaMovement();
        double lift = mob.onGround() ? 0.12d : 0.0d;
        mob.setDeltaMovement(current.x + lateral.x * strength, current.y + lift,
                current.z + lateral.z * strength);
        mob.hurtMarked = true;
        data.putLong(TAG_DODGE_UNTIL, now + 14L);
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.1d, mob.getZ(),
                    3, 0.2d, 0.05d, 0.2d, 0.01d);
        }
    }

    private static void applyRangedStrafe(Mob mob, LivingEntity target, long now) {
        if ((mob.tickCount & 3) != 0 || mob.distanceToSqr(target) < 6.25d) {
            return;
        }
        Vec3 to = target.position().subtract(mob.position());
        Vec3 flat = new Vec3(to.x, 0.0d, to.z);
        if (flat.lengthSqr() < 1.0E-4d) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        if (data.getLong(TAG_DODGE_UNTIL) > now) {
            return;
        }
        double side = (((now / 25L) + mob.getId()) & 1L) == 0L ? 1.0d : -1.0d;
        flat = flat.normalize();
        Vec3 lateral = new Vec3(-flat.z, 0.0d, flat.x).scale(side);
        if (!mob.level().noCollision(mob,
                mob.getBoundingBox().move(lateral.x * 0.35d, 0.0d, lateral.z * 0.35d))) {
            side = -side;
            lateral = lateral.scale(-1.0d);
            if (!mob.level().noCollision(mob,
                    mob.getBoundingBox().move(lateral.x * 0.35d, 0.0d, lateral.z * 0.35d))) {
                return;
            }
        }
        double push = isPriorityRangedDuelist(mob) ? 0.16d : 0.11d;
        Vec3 current = mob.getDeltaMovement();
        mob.setDeltaMovement(current.x + lateral.x * push, current.y,
                current.z + lateral.z * push);
        mob.hurtMarked = true;
    }

    // ---- Pending strong casts (telegraph) ----

    private static void telegraph(Mob mob, ServerLevel level, long now) {
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.35f, 1.45f);
        level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                mob.getY() + mob.getBbHeight() * 0.7d, mob.getZ(),
                8, 0.35d, 0.4d, 0.35d, 0.02d);
    }

    static boolean heavySlotAvailable(Mob mob, long now) {
        int active = 0;
        for (Mob other : mob.level().getEntitiesOfClass(Mob.class,
                mob.getBoundingBox().inflate(32.0d))) {
            if (other != mob && other.isAlive()
                    && other.getPersistentData().getLong(TAG_HEAVY_CAST_UNTIL) > now) {
                active++;
                if (active >= MAX_HEAVY_CASTERS) {
                    return false;
                }
            }
        }
        return true;
    }

    static boolean queueStrongCast(Mob mob, LivingEntity target, String move, long now) {
        CompoundTag data = mob.getPersistentData();
        data.putString(TAG_PENDING_MOVE, move);
        data.putLong(TAG_PENDING_UNTIL, now + 20L);
        data.putString(TAG_PENDING_TARGET, target == null ? "" : target.getStringUUID());
        data.putLong(TAG_HEAVY_CAST_UNTIL, now + 60L);
        if (mob.level() instanceof ServerLevel level) {
            telegraph(mob, level, now);
        }
        return true;
    }

    /** Runs the queued telegraph cast when its 1-second wind-up expires. */
    private static boolean processPending(Mob mob, ServerLevel level, long now) {
        CompoundTag data = mob.getPersistentData();
        String move = data.getString(TAG_PENDING_MOVE);
        if (move.isEmpty()) {
            return false;
        }
        if (now < data.getLong(TAG_PENDING_UNTIL)) {
            return true;
        }
        data.remove(TAG_PENDING_MOVE);
        data.remove(TAG_PENDING_UNTIL);
        String targetId = data.getString(TAG_PENDING_TARGET);
        data.remove(TAG_PENDING_TARGET);
        LivingEntity target = null;
        if (!targetId.isEmpty()) {
            try {
                Entity found = level.getEntity(UUID.fromString(targetId));
                if (found instanceof LivingEntity living && living.isAlive()) {
                    target = living;
                }
            } catch (IllegalArgumentException ignored) {
                // The target is gone; a target-less cast simply fizzles.
            }
        }
        executeQueued(mob, level, target, move, now);
        return true;
    }

    private static void executeQueued(Mob mob, ServerLevel level, LivingEntity target, String move, long now) {
        switch (move) {
            case "amaterasu" -> {
                if (target != null) {
                    AmaterasuEvents.igniteForMob(level, target, mob, 200, 5.0f);
                }
            }
            case "tsukuyomi" -> {
                if (target != null) {
                    castTsukuyomi(mob, level, target, now);
                }
            }
            case "kotoamatsukami" -> {
                if (target != null) {
                    castKotoamatsukami(mob, level, target, now);
                }
            }
            case "susanoo" -> castSusanoo(mob, level, now);
            case "kagutsuchi" -> castKagutsuchi(mob, level, now);
            case "gates_activate" -> {
                int gates = mob.getPersistentData().getInt(TAG_GATES_LEVEL);
                if (gates >= 1) {
                    castGates(mob, gates);
                    setActive(mob, MobStyleGenerator.EIGHT_GATES, now, GATES_DURATION);
                }
            }
            default -> {
            }
        }
    }

    // ---- Retreat when out of chakra ----

    private static boolean handleRetreat(Mob mob, ServerLevel level, long now) {
        CompoundTag data = mob.getPersistentData();
        long until = data.getLong(TAG_RETREAT_UNTIL);
        boolean retreating = until > now;
        float ratio = EnemyChakra.ratio(mob);
        if (retreating && (ratio >= 0.35f || until <= now)) {
            data.remove(TAG_RETREAT_UNTIL);
            return false;
        }
        if (!retreating) {
            LivingEntity target = mob.getTarget();
            if (target == null || ratio > 0.08f || !mob.isAlive()) {
                return false;
            }
            data.putLong(TAG_RETREAT_UNTIL, now + 200L);
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0, false, false));
            if (mob.tickCount % 10 == 0) {
                level.sendParticles(ParticleTypes.CLOUD, mob.getX(),
                        mob.getY() + mob.getBbHeight() * 0.5d, mob.getZ(),
                        10, 0.4d, 0.4d, 0.4d, 0.02d);
            }
            retreating = true;
        }
        if (!retreating) {
            return false;
        }
        mob.setTarget(null);
        Player threat = null;
        double best = Double.MAX_VALUE;
        for (Player candidate : level.players()) {
            if (!candidate.isAlive() || candidate.isSpectator()) {
                continue;
            }
            double distance = candidate.distanceToSqr(mob);
            if (distance < best && distance <= 16.0d * 16.0d) {
                best = distance;
                threat = candidate;
            }
        }
        if (threat != null) {
            Vec3 away = mob.position().subtract(threat.position());
            if (away.lengthSqr() > 1.0E-4d) {
                away = away.normalize().scale(0.32d);
                mob.setDeltaMovement(away.x, mob.getDeltaMovement().y, away.z);
                mob.hurtMarked = true;
            }
        }
        return true;
    }

    // ---- Tactical roles ----

    private static void applyRoleMovement(Mob mob) {
        String role = mob.getPersistentData().getString(TAG_ROLE);
        LivingEntity target = mob.getTarget();
        if (role.isEmpty() || target == null || !target.isAlive()) {
            return;
        }
        Vec3 to = target.position().subtract(mob.position());
        double distance = to.length();
        if (to.lengthSqr() < 1.0E-4d) {
            return;
        }
        Vec3 dir = to.normalize();
        if ("backline".equals(role) && distance < 5.0d) {
            Vec3 away = dir.scale(-0.30d);
            mob.setDeltaMovement(mob.getDeltaMovement().add(away.x, 0.0d, away.z));
            mob.hurtMarked = true;
        } else if ("flank".equals(role) && distance > 2.5d && distance < 12.0d) {
            Vec3 side = new Vec3(-dir.z, 0.0d, dir.x);
            double sign = (mob.getId() & 1) == 0 ? 1.0d : -1.0d;
            mob.setDeltaMovement(mob.getDeltaMovement().add(
                    side.x * 0.18d * sign, 0.0d, side.z * 0.18d * sign));
            mob.hurtMarked = true;
        }
    }

    private static void runPassives(Mob mob, long now) {
        // Body adaptation: breathe underwater, shrug off fire/lava, stay unfrozen.
        if (hasMove(mob, MobStyleGenerator.BODY_ADAPTATION)) {
            if ((mob.isUnderWater() || mob.getAirSupply() < mob.getMaxAirSupply() * 0.3f)
                    && (mob.getEffect(MobEffects.WATER_BREATHING) == null
                    || mob.getEffect(MobEffects.WATER_BREATHING).getDuration() < 60)) {
                if (pay(mob, 2.0f)) {
                    mob.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 100, 0, false, false));
                }
            }
            if ((mob.isInLava() || mob.isOnFire() || mob.getRemainingFireTicks() > 0)
                    && (mob.getEffect(MobEffects.FIRE_RESISTANCE) == null
                    || mob.getEffect(MobEffects.FIRE_RESISTANCE).getDuration() < 60)) {
                if (pay(mob, 5.0f)) {
                    mob.clearFire();
                    mob.setRemainingFireTicks(0);
                    mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 100, 0, false, false));
                }
            }
            if (mob.isInPowderSnow || mob.getTicksFrozen() > 0) {
                if (pay(mob, 2.0f)) {
                    mob.setTicksFrozen(0);
                }
            }
        }
        // Chakra charge: a mob out of a fight and low on chakra stands and gathers it back.
        if (hasMove(mob, MobStyleGenerator.CHAKRA_CHARGE)
                && mob.getTarget() == null
                && EnemyChakra.ratio(mob) < 0.25f) {
            EnemyChakra.restore(mob, 5.0f);
        }
    }

    private static void maintainStates(Mob mob, long now) {
        CompoundTag data = mob.getPersistentData();
        if (hasMove(mob, MobStyleGenerator.SIZE_EXPANSION) && !active(mob, MobStyleGenerator.SIZE_EXPANSION, now)) {
            removeModifier(mob, ForgeMod.ENTITY_REACH.get(), SIZE_REACH_ID);
            removeModifier(mob, Attributes.MOVEMENT_SPEED, SIZE_SPEED_ID);
        }
        if (hasMove(mob, MobStyleGenerator.KAMAE) && !active(mob, MobStyleGenerator.KAMAE, now)) {
            removeModifier(mob, Attributes.ATTACK_DAMAGE, KAMAE_DAMAGE_ID);
            removeModifier(mob, Attributes.MOVEMENT_SPEED, KAMAE_SPEED_ID);
        }
        if (hasMove(mob, MobStyleGenerator.EIGHT_GATES) && !active(mob, MobStyleGenerator.EIGHT_GATES, now)) {
            removeModifier(mob, Attributes.ATTACK_DAMAGE, GATES_DAMAGE_ID);
            removeModifier(mob, Attributes.MOVEMENT_SPEED, GATES_SPEED_ID);
        }
        if (hasMove(mob, MobStyleGenerator.CURSE_SEAL_ONE)
                && !active(mob, MobStyleGenerator.CURSE_SEAL_ONE, now)) {
            removeModifier(mob, Attributes.ATTACK_DAMAGE, CURSE_DAMAGE_ID);
        }
        if (hasMove(mob, MobStyleGenerator.CURSE_SEAL_TWO)
                && !active(mob, MobStyleGenerator.CURSE_SEAL_TWO, now)) {
            removeModifier(mob, Attributes.ATTACK_DAMAGE, CURSE_TWO_DAMAGE_ID);
        }
        if (mob.tickCount % 20 == 0) {
            // Berserker rage shrugs off weakness.
            if (hasTrait(mob, "berserker")) {
                mob.removeEffect(MobEffects.WEAKNESS);
            }
            if (active(mob, MobStyleGenerator.KAMAE, now)
                    && data.getInt(TAG_KAMAE_STANCE) == 1) {
                mob.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 0, false, false));
            }
            if (active(mob, MobStyleGenerator.CURSE_SEAL_ONE, now)) {
                mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 0, false, false));
                mob.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 0, false, false));
            }
            if (active(mob, MobStyleGenerator.CURSE_SEAL_TWO, now)) {
                mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 1, false, false));
                mob.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 1, false, false));
            }
            // Gates 6-8 burn the body: 1 HP every 2 seconds while they are open.
            if (active(mob, MobStyleGenerator.EIGHT_GATES, now)
                    && data.getInt(TAG_GATES_LEVEL) >= 6 && mob.getHealth() > 1.0f) {
                mob.setHealth(Math.max(1.0f, mob.getHealth() - 1.0f));
            }
        }
        // An expired shield is simply gone; the pool already paid for it at the cast.
        if (data.getFloat(TAG_SHIELD_POINTS) > 0.0f
                && data.getLong(UNTIL_PREFIX + MobStyleGenerator.CHAKRA_SHIELD) <= now) {
            data.putFloat(TAG_SHIELD_POINTS, 0.0f);
        }
        // A small visual tell for every active stance/shield, so the player can read what the mob
        // is wearing without opening anything.
        if (mob.tickCount % 4 == 0 && mob.level() instanceof ServerLevel level) {
            double y = mob.getY() + mob.getBbHeight() * 0.6d;
            if (active(mob, MobStyleGenerator.FLAME_FIST, now)) {
                level.sendParticles(ParticleTypes.FLAME, mob.getX(), y, mob.getZ(),
                        3, 0.2d, 0.25d, 0.2d, 0.01d);
            }
            if (active(mob, MobStyleGenerator.WATER_HAND, now)) {
                level.sendParticles(ParticleTypes.SPLASH, mob.getX(), y, mob.getZ(),
                        3, 0.2d, 0.2d, 0.2d, 0.01d);
            }
            if (active(mob, MobStyleGenerator.ELEMENTAL_EDGE, now)) {
                level.sendParticles(ParticleTypes.ENCHANT, mob.getX(), y, mob.getZ(),
                        2, 0.2d, 0.25d, 0.2d, 0.01d);
            }
            if (active(mob, MobStyleGenerator.BLEEDING_BLADE, now)) {
                level.sendParticles(ParticleTypes.CRIT, mob.getX(), y, mob.getZ(),
                        2, 0.2d, 0.25d, 0.2d, 0.01d);
            }
            if (active(mob, MobStyleGenerator.SIZE_EXPANSION, now)) {
                level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.1d, mob.getZ(),
                        3, 0.5d, 0.05d, 0.5d, 0.01d);
            }
            if (active(mob, MobStyleGenerator.EIGHT_GATES, now)) {
                level.sendParticles(ParticleTypes.CRIT, mob.getX(), y, mob.getZ(),
                        3, 0.3d, 0.4d, 0.3d, 0.02d);
            }
            if (active(mob, MobStyleGenerator.CURSE_SEAL_ONE, now)) {
                level.sendParticles(ParticleTypes.WITCH, mob.getX(), y, mob.getZ(),
                        2, 0.3d, 0.4d, 0.3d, 0.01d);
            }
            if (data.getFloat(TAG_SHIELD_POINTS) > 0.0f) {
                level.sendParticles(ParticleTypes.ENCHANT, mob.getX(), y, mob.getZ(),
                        2, 0.4d, 0.5d, 0.4d, 0.02d);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Shadow Imitation hold (elites and contract bosses)
    // ---------------------------------------------------------------------------------------------

    private static boolean isShadowGrabber(Mob mob) {
        CompoundTag data = mob.getPersistentData();
        return data.getBoolean(TAG_ELITE) || data.getBoolean(TAG_CONTRACT_BOSS);
    }

    private static float shadowUpkeep(Mob caster, LivingEntity target) {
        float ratio = Math.min(20.0f, Math.max(0.0f,
                target.getMaxHealth() / Math.max(1.0f, caster.getMaxHealth())));
        return 0.2f + 0.25f * ratio;
    }

    /**
     * Starts a full Shadow Imitation hold from a mob: the mob stands still and pays upkeep from
     * its hidden chakra each tick, while the target is bound by the shared mark. Any living target
     * (player, clone or mob) is fair game while it is not on the mob's side and not already held.
     */
    public static boolean beginShadowHold(Mob mob, ServerLevel level, LivingEntity target) {
        if (target == null || target == mob || !target.isAlive() || target.isSpectator()
                || target.isRemoved() || target.level() != level
                || target instanceof SubstitutionLogEntity) {
            return false;
        }
        CompoundTag data = mob.getPersistentData();
        if (!data.getString(TAG_MOB_SHADOW_TARGET).isEmpty()) {
            return false;
        }
        data.putString(TAG_MOB_SHADOW_TARGET, target.getStringUUID());
        ShadowGrabAbility.applyHold(target, mob.getUUID(), level);
        mob.setNoAi(true);
        mob.getNavigation().stop();
        mob.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    private static void stopShadowHold(Mob mob, ServerLevel level, long now) {
        CompoundTag data = mob.getPersistentData();
        String targetId = data.getString(TAG_MOB_SHADOW_TARGET);
        data.remove(TAG_MOB_SHADOW_TARGET);
        if (!targetId.isEmpty()) {
            LivingEntity target = resolveTaggedLiving(mob, level, targetId);
            if (target != null && mob.getStringUUID().equals(
                    target.getPersistentData().getString(ShadowGrabAbility.SOURCE_TAG))) {
                ShadowGrabAbility.releaseHold(target, level);
            }
        }
        if (mob.isAlive()) {
            boolean stillHeld = data.contains(ShadowGrabAbility.UNTIL_TAG)
                    && data.getLong(ShadowGrabAbility.UNTIL_TAG) > now;
            if (!stillHeld) {
                mob.setNoAi(false);
            }
        }
    }

    /** Runs every tick while the mob holds a target; returns true while the hold stays active. */
    private static boolean maintainShadowHold(Mob mob, ServerLevel level, long now) {
        CompoundTag data = mob.getPersistentData();
        String targetId = data.getString(TAG_MOB_SHADOW_TARGET);
        if (targetId.isEmpty()) {
            return false;
        }
        LivingEntity target = resolveTaggedLiving(mob, level, targetId);
        boolean ok = target != null && target.isAlive() && !target.isRemoved()
                && target.level() == level
                && mob.distanceToSqr(target) <= ShadowGrabAbility.RANGE * ShadowGrabAbility.RANGE
                && mob.hasLineOfSight(target)
                && mob.getStringUUID().equals(
                target.getPersistentData().getString(ShadowGrabAbility.SOURCE_TAG))
                && pay(mob, shadowUpkeep(mob, target));
        if (!ok) {
            stopShadowHold(mob, level, now);
            return false;
        }
        ShadowGrabAbility.applyHold(target, mob.getUUID(), level);
        mob.setNoAi(true);
        mob.getNavigation().stop();
        mob.setDeltaMovement(Vec3.ZERO);
        mob.getLookControl().setLookAt(target, 30.0f, 30.0f);
        if (now % 5 == 0) {
            ShadowGrabAbility.drawShadow(level, mob.position(), target.position());
        }
        if (!isMobClone(mob)) {
            maybeHandoffShadowToClone(mob, target, level, now);
        }
        return true;
    }

    /**
     * A boss that is holding a body sometimes steps back and hands the hold to one of its own
     * shadow clones, leaving itself free to fight. It is a situational move, not a script: checked
     * every 1.5 s with a chance to fire when a suitable clone is nearby.
     */
    private static boolean maybeHandoffShadowToClone(Mob holder, LivingEntity target,
                                                     ServerLevel level, long now) {
        if (now % 30 != 0 || holder.getRandom().nextFloat() >= 0.35f) {
            return false;
        }
        Mob clone = nearestClone(holder, ShadowGrabAbility.RANGE);
        if (clone == null || !clone.isAlive() || clone.isRemoved()) {
            return false;
        }
        if (!clone.getPersistentData().getString(TAG_MOB_SHADOW_TARGET).isEmpty()) {
            return false;
        }
        if (holder.distanceToSqr(clone) > ShadowGrabAbility.RANGE * ShadowGrabAbility.RANGE
                || !holder.hasLineOfSight(clone)) {
            return false;
        }
        if (clone.distanceToSqr(target) > ShadowGrabAbility.RANGE * ShadowGrabAbility.RANGE
                || !clone.hasLineOfSight(target)) {
            return false;
        }
        if (EnemyChakra.ratio(clone) < 0.2f) {
            return false;
        }
        if (!beginShadowHold(clone, level, target)) {
            return false;
        }
        holder.getPersistentData().remove(TAG_MOB_SHADOW_TARGET);
        CompoundTag holderData = holder.getPersistentData();
        boolean stillHeld = holderData.contains(ShadowGrabAbility.UNTIL_TAG)
                && holderData.getLong(ShadowGrabAbility.UNTIL_TAG) > now;
        if (!stillHeld) {
            holder.setNoAi(false);
        }
        setCooldown(holder, SHADOW_GRAB_MOB_CD_KEY, now, SHADOW_GRAB_MOB_CD);
        level.sendParticles(ParticleTypes.CLOUD, clone.getX(),
                clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                20, 0.3d, 0.4d, 0.3d, 0.02d);
        return true;
    }

    /** Drops a mob's shadow-hold tag and frees the body it was bound to, if still bound by it. */
    private static void releaseMobShadowTarget(Mob holder, ServerLevel level) {
        CompoundTag data = holder.getPersistentData();
        String targetId = data.getString(TAG_MOB_SHADOW_TARGET);
        data.remove(TAG_MOB_SHADOW_TARGET);
        if (targetId.isEmpty()) {
            return;
        }
        LivingEntity target = resolveTaggedLiving(holder, level, targetId);
        if (target != null && holder.getStringUUID().equals(
                target.getPersistentData().getString(ShadowGrabAbility.SOURCE_TAG))) {
            ShadowGrabAbility.releaseHold(target, level);
        }
    }

    private static boolean tryStartShadowHold(Mob mob, ServerLevel level, LivingEntity target,
                                              long now, double distance, boolean los) {
        if (!isShadowGrabber(mob) || target == null) {
            return false;
        }
        CompoundTag data = mob.getPersistentData();
        if (!data.getString(TAG_MOB_SHADOW_TARGET).isEmpty()
                || !ready(mob, SHADOW_GRAB_MOB_CD_KEY, now)) {
            return false;
        }
        if (distance < 2.0d || distance > ShadowGrabAbility.RANGE || !los) {
            return false;
        }
        if (!(target instanceof Player || target instanceof ShadowCloneEntity
                || target instanceof Mob)) {
            return false;
        }
        if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (Friends.isOwnSide(mob, target)) {
            return false;
        }
        if (target.getPersistentData().getLong(ShadowGrabAbility.UNTIL_TAG) > now) {
            return false;
        }
        if (!pay(mob, SHADOW_GRAB_OPEN_COST) || !beginShadowHold(mob, level, target)) {
            return false;
        }
        setCooldown(mob, SHADOW_GRAB_MOB_CD_KEY, now, SHADOW_GRAB_MOB_CD);
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Action selection
    // ---------------------------------------------------------------------------------------------

    private static void chooseAndCast(Mob mob, ServerLevel level, long now) {
        CompoundTag data = mob.getPersistentData();
        LivingEntity target = mob.getTarget();
        if (target != null && (!target.isAlive() || target == mob)) {
            mob.setTarget(null);
            target = null;
        }
        float hpShare = mob.getHealth() / Math.max(1.0f, mob.getMaxHealth());

        if (hasMove(mob, MobStyleGenerator.KAI) && ready(mob, MobStyleGenerator.KAI, now)
                && needsKai(mob) && pay(mob, KAI_COST)) {
            castKai(mob, level, now);
            return;
        }

        if (target == null) {
            return;
        }
        double distance = Math.sqrt(mob.distanceToSqr(target));
        boolean los = mob.hasLineOfSight(target);
        boolean underFire = underRangedPressure(mob, now);
        boolean priority = isPriorityRangedDuelist(mob);
        double rangedCap = priority ? 32.0d : (underFire ? 24.0d : 18.0d);

        // ---- Shadow Imitation: elites and contract bosses root a target under their gaze ----
        if (tryStartShadowHold(mob, level, target, now, distance, los)) {
            return;
        }

        // ---- Techniques copied by the Sharingan ----
        if (MobCopyArts.tryCastCopied(mob, level, target, now, distance, los)) {
            return;
        }

        // ---- Defensive ----
        if (hasMove(mob, MobStyleGenerator.CHAKRA_SHIELD) && hpShare < 0.6f
                && data.getFloat(TAG_SHIELD_POINTS) <= 0.0f
                && ready(mob, MobStyleGenerator.CHAKRA_SHIELD, now)
                && pay(mob, SHIELD_COST)) {
            activateChakraShield(mob, level, now);
            setCooldown(mob, MobStyleGenerator.CHAKRA_SHIELD, now, SHIELD_CD);
            return;
        }

        // ---- Copies and disguises ----
        if (hasMove(mob, MobStyleGenerator.SHADOW_CLONE) && ready(mob, MobStyleGenerator.SHADOW_CLONE, now)
                && hpShare > 0.3f && distance <= 20.0d && findClones(mob, 48.0d).isEmpty()
                && pay(mob, CLONE_COST)) {
            int copies = data.getInt(TAG_CLONE_COUNT);
            spawnClones(mob, level, Math.max(1, copies), now);
            setCooldown(mob, MobStyleGenerator.SHADOW_CLONE, now, CLONE_CD);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 1.2f);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.HENGE) && target instanceof Player
                && !isHengeDisguise(mob) && !isActiveRaidRaider(mob) && NarutoConfig.hengeEnabled
                && ready(mob, MobStyleGenerator.HENGE, now)
                && distance >= 4.0d && distance <= 20.0d && pay(mob, HENGE_COST)) {
            setCooldown(mob, MobStyleGenerator.HENGE, now, HENGE_CD);
            startHenge(mob, level, now);
            return;
        }

        // ---- Control ----
        if (hasMove(mob, MobStyleGenerator.PLAYER_GENJUTSU)
                && target instanceof Player player && NarutoConfig.genjutsuOnPlayers
                && mayIllude(player)
                && ready(mob, MobStyleGenerator.PLAYER_GENJUTSU, now)
                && distance <= 12.0d && los && !GenjutsuEvents.isUnderGenjutsu(player)
                && pay(mob, 40.0f)) {
            castPlayerGenjutsu(mob, level, player);
            setCooldown(mob, MobStyleGenerator.PLAYER_GENJUTSU, now, PLAYER_GENJUTSU_CD);
            setCooldown(mob, MobStyleGenerator.GENJUTSU, now, PLAYER_GENJUTSU_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.GENJUTSU) && ready(mob, MobStyleGenerator.GENJUTSU, now)
                && distance <= 16.0d && los && mayIllude(target) && canGenjutsu(mob, target)
                && pay(mob, GENJUTSU_COST)) {
            castGenjutsu(mob, level, target);
            setCooldown(mob, MobStyleGenerator.GENJUTSU, now, GENJUTSU_CD);
            if (target instanceof Player) {
                setCooldown(mob, MobStyleGenerator.PLAYER_GENJUTSU, now, GENJUTSU_CD);
            }
            return;
        }

        // ---- Paired techniques of two mobs of the same archetype ----
        if (tryPairedTechnique(mob, level, target, now, distance)) {
            return;
        }
        // ---- Special weapon arts carried by elites and other sword-bearing mobs ----
        if (tryWeaponArt(mob, level, target, now, distance, los)) {
            return;
        }

        // ---- Open eyes and gate arts ----
        if (eyeOpen(mob, now) && tryEyeActions(mob, level, target, now, distance, los)) {
            return;
        }
        if (active(mob, MobStyleGenerator.EIGHT_GATES, now)) {
            int gates = data.getInt(TAG_GATES_LEVEL);
            if (gates >= 4 && hasMove(mob, MobStyleGenerator.PEACOCK)
                    && ready(mob, MobStyleGenerator.PEACOCK, now)
                    && distance <= 8.0d && los && heavySlotAvailable(mob, now)
                    && pay(mob, 12.0f)) {
                data.putLong(TAG_HEAVY_CAST_UNTIL, now + 60L);
                castPeacock(mob, level);
                setCooldown(mob, MobStyleGenerator.PEACOCK, now, PEACOCK_CD);
                return;
            }
            if (gates >= 5 && hasMove(mob, MobStyleGenerator.TIGER)
                    && ready(mob, MobStyleGenerator.TIGER, now)
                    && distance <= 8.0d && los && heavySlotAvailable(mob, now)
                    && pay(mob, 18.0f)) {
                data.putLong(TAG_HEAVY_CAST_UNTIL, now + 60L);
                castTiger(mob, level, target);
                setCooldown(mob, MobStyleGenerator.TIGER, now, TIGER_CD);
                return;
            }
            if (gates >= 6 && hasMove(mob, MobStyleGenerator.GATE_ELEPHANT)
                    && ready(mob, MobStyleGenerator.GATE_ELEPHANT, now)
                    && distance <= 10.0d && los && heavySlotAvailable(mob, now)
                    && pay(mob, 24.0f)) {
                data.putLong(TAG_HEAVY_CAST_UNTIL, now + 60L);
                castGateElephant(mob, level, target);
                setCooldown(mob, MobStyleGenerator.GATE_ELEPHANT, now, ELEPHANT_CD);
                return;
            }
        }

        // ---- Ranged ----
        if (hasMove(mob, MobStyleGenerator.ELEMENTAL_BLAST)
                && ready(mob, MobStyleGenerator.ELEMENTAL_BLAST, now)
                && distance >= 4.0d && distance <= 14.0d && los
                && pay(mob, 15.0f)) {
            castElementalBlast(mob, level, target);
            setCooldown(mob, MobStyleGenerator.ELEMENTAL_BLAST, now, ELEMENTAL_BLAST_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.SHURIKEN_SHADOW)
                && ready(mob, MobStyleGenerator.SHURIKEN_SHADOW, now)
                && distance >= 4.0d && distance <= rangedCap && los
                && pay(mob, SHURIKEN_SHADOW_COST)) {
            castShadowShuriken(mob, level, target, now);
            setCooldown(mob, MobStyleGenerator.SHURIKEN_SHADOW, now, SHURIKEN_SHADOW_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.WATER_BULLET)
                && ready(mob, MobStyleGenerator.WATER_BULLET, now)
                && distance >= 5.0d && distance <= 16.0d && los
                && pay(mob, WATER_BULLET_COST)) {
            castWaterBullet(mob, level, target);
            setCooldown(mob, MobStyleGenerator.WATER_BULLET, now, WATER_BULLET_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.KUNAI_THROW)
                && ready(mob, MobStyleGenerator.KUNAI_THROW, now)
                && distance >= 4.0d && distance <= rangedCap && los
                && pay(mob, KUNAI_COST)) {
            castKunai(mob, level, target);
            setCooldown(mob, MobStyleGenerator.KUNAI_THROW, now, KUNAI_CD);
            return;
        }
        // Under fire, a shinobi without a thrown-weapon style answers with a basic blade.
        if (underFire && !hasMove(mob, MobStyleGenerator.KUNAI_THROW)
                && ready(mob, "return_fire", now)
                && distance >= 6.0d && distance <= rangedCap && los
                && pay(mob, KUNAI_COST)) {
            castKunai(mob, level, target);
            setCooldown(mob, "return_fire", now, KUNAI_CD);
            return;
        }

        // ---- Gap closer ----
        double dashReach = priority ? 22.0d : (underFire ? 16.0d : 12.0d);
        if (hasMove(mob, MobStyleGenerator.CHAKRA_DASH)
                && ready(mob, MobStyleGenerator.CHAKRA_DASH, now)
                && distance >= 4.0d && distance <= dashReach && (los || underFire)
                && mob.onGround() && !mob.isInWater() && !mob.isInLava()
                && Math.abs(target.getY() - mob.getY()) <= 3.0d
                && pay(mob, DASH_COST) && castChakraDash(mob, level, target)) {
            setCooldown(mob, MobStyleGenerator.CHAKRA_DASH, now, DASH_CD);
            return;
        }

        // ---- Sword ----
        boolean sword = hasSword(mob);
        if (sword && hasMove(mob, MobStyleGenerator.VACUUM_BLADE)
                && ready(mob, MobStyleGenerator.VACUUM_BLADE, now)
                && distance >= 3.0d && distance <= 12.0d && los
                && pay(mob, VACUUM_COST)) {
            castVacuumBlade(mob, level);
            setCooldown(mob, MobStyleGenerator.VACUUM_BLADE, now, VACUUM_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.PROJECTILE_CUT)
                && ready(mob, MobStyleGenerator.PROJECTILE_CUT, now)
                && distance >= 3.0d && distance <= 12.0d && los
                && pay(mob, CUT_COST)) {
            castProjectileCut(mob, level);
            setCooldown(mob, MobStyleGenerator.PROJECTILE_CUT, now, CUT_CD);
            return;
        }
        if (sword && hasMove(mob, MobStyleGenerator.KESA_GIRI)
                && ready(mob, MobStyleGenerator.KESA_GIRI, now)
                && distance <= 3.5d && pay(mob, KESA_COST)) {
            castKesaGiri(mob, level);
            setCooldown(mob, MobStyleGenerator.KESA_GIRI, now, KESA_CD);
            return;
        }

        // ---- Stances (only matter in a fight) ----
        if (distance > 10.0d) {
            return;
        }
        float chakraShare = EnemyChakra.ratio(mob);
        if (hasMove(mob, MobStyleGenerator.EIGHT_GATES)
                && data.getInt(TAG_GATES_LEVEL) > 0
                && !active(mob, MobStyleGenerator.EIGHT_GATES, now)
                && ready(mob, MobStyleGenerator.EIGHT_GATES, now)
                && chakraShare > 0.3f && hpShare > 0.35f) {
            int gates = data.getInt(TAG_GATES_LEVEL);
            if (gates >= 4) {
                // Higher gates are telegraphed: the whisper gives the player a second to step away.
                if (heavySlotAvailable(mob, now)
                        && pay(mob, GATE_COST_PER_GATE * gates)) {
                    queueStrongCast(mob, target, "gates_activate", now);
                    setCooldown(mob, MobStyleGenerator.EIGHT_GATES, now, GATES_CD);
                    return;
                }
            } else if (pay(mob, GATE_COST_PER_GATE * gates)) {
                castGates(mob, gates);
                setActive(mob, MobStyleGenerator.EIGHT_GATES, now, GATES_DURATION);
                setCooldown(mob, MobStyleGenerator.EIGHT_GATES, now, GATES_CD);
                return;
            }
        }
        if (hasMove(mob, MobStyleGenerator.CURSE_SEAL_ONE)
                && !active(mob, MobStyleGenerator.CURSE_SEAL_ONE, now)
                && ready(mob, MobStyleGenerator.CURSE_SEAL_ONE, now)
                && chakraShare > 0.25f && hpShare > 0.5f
                && pay(mob, CURSE_COST)) {
            castCurseSeal(mob, level);
            setActive(mob, MobStyleGenerator.CURSE_SEAL_ONE, now, CURSE_DURATION);
            setCooldown(mob, MobStyleGenerator.CURSE_SEAL_ONE, now, CURSE_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.CURSE_SEAL_TWO)
                && active(mob, MobStyleGenerator.CURSE_SEAL_ONE, now)
                && !active(mob, MobStyleGenerator.CURSE_SEAL_TWO, now)
                && ready(mob, MobStyleGenerator.CURSE_SEAL_TWO, now)
                && chakraShare > 0.25f && hpShare > 0.5f
                && pay(mob, 35.0f)) {
            castCurseSealTwo(mob, level);
            setActive(mob, MobStyleGenerator.CURSE_SEAL_TWO, now, CURSE_DURATION);
            setCooldown(mob, MobStyleGenerator.CURSE_SEAL_TWO, now, CURSE_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.FLAME_FIST)
                && !active(mob, MobStyleGenerator.FLAME_FIST, now)
                && ready(mob, MobStyleGenerator.FLAME_FIST, now)
                && pay(mob, STANCE_COST)) {
            setActive(mob, MobStyleGenerator.FLAME_FIST, now, STANCE_DURATION);
            setCooldown(mob, MobStyleGenerator.FLAME_FIST, now, STANCE_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.WATER_HAND)
                && !active(mob, MobStyleGenerator.WATER_HAND, now)
                && ready(mob, MobStyleGenerator.WATER_HAND, now)
                && pay(mob, STANCE_COST)) {
            setActive(mob, MobStyleGenerator.WATER_HAND, now, STANCE_DURATION);
            setCooldown(mob, MobStyleGenerator.WATER_HAND, now, STANCE_CD);
            return;
        }
        if (sword && hasMove(mob, MobStyleGenerator.ELEMENTAL_EDGE)
                && !active(mob, MobStyleGenerator.ELEMENTAL_EDGE, now)
                && ready(mob, MobStyleGenerator.ELEMENTAL_EDGE, now)
                && pay(mob, EDGE_COST)) {
            setActive(mob, MobStyleGenerator.ELEMENTAL_EDGE, now, STANCE_DURATION);
            setCooldown(mob, MobStyleGenerator.ELEMENTAL_EDGE, now, EDGE_CD);
            return;
        }
        if (sword && hasMove(mob, MobStyleGenerator.BLEEDING_BLADE)
                && !active(mob, MobStyleGenerator.BLEEDING_BLADE, now)
                && ready(mob, MobStyleGenerator.BLEEDING_BLADE, now)
                && pay(mob, EDGE_COST)) {
            setActive(mob, MobStyleGenerator.BLEEDING_BLADE, now, STANCE_DURATION);
            setCooldown(mob, MobStyleGenerator.BLEEDING_BLADE, now, EDGE_CD);
            return;
        }
        if (sword && hasMove(mob, MobStyleGenerator.KAMAE)
                && !active(mob, MobStyleGenerator.KAMAE, now)
                && ready(mob, MobStyleGenerator.KAMAE, now)
                && pay(mob, EDGE_COST)) {
            castKamae(mob, data.getInt(TAG_KAMAE_STANCE));
            setActive(mob, MobStyleGenerator.KAMAE, now, STANCE_DURATION);
            setCooldown(mob, MobStyleGenerator.KAMAE, now, EDGE_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.SIZE_EXPANSION)
                && !active(mob, MobStyleGenerator.SIZE_EXPANSION, now)
                && ready(mob, MobStyleGenerator.SIZE_EXPANSION, now)
                && pay(mob, SIZE_COST)) {
            castSizeExpansion(mob);
            setActive(mob, MobStyleGenerator.SIZE_EXPANSION, now, SIZE_DURATION);
            setCooldown(mob, MobStyleGenerator.SIZE_EXPANSION, now, SIZE_CD);
            return;
        }
        if (hasMove(mob, MobStyleGenerator.PALM_BLOCK)
                && mob.getMainHandItem().isEmpty() && mob.getOffhandItem().isEmpty()
                && !active(mob, MobStyleGenerator.PALM_BLOCK, now)
                && ready(mob, MobStyleGenerator.PALM_BLOCK, now)
                && pay(mob, PALM_COST)) {
            setActive(mob, MobStyleGenerator.PALM_BLOCK, now, STANCE_DURATION);
            setCooldown(mob, MobStyleGenerator.PALM_BLOCK, now, PALM_CD);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Casts
    // ---------------------------------------------------------------------------------------------

    private static boolean tryEyeActions(Mob mob, ServerLevel level, LivingEntity target, long now,
                                         double distance, boolean los) {
        int eye = eyeOf(mob);
        // ---- Mangekyo ----
        if (eye == EYE_MANGEKYO) {
            if (hasMove(mob, MobStyleGenerator.AMATERASU)
                    && ready(mob, MobStyleGenerator.AMATERASU, now)
                    && distance <= 16.0d && los && mayIllude(target)
                    && heavySlotAvailable(mob, now) && pay(mob, 45.0f)) {
                queueStrongCast(mob, target, "amaterasu", now);
                setCooldown(mob, MobStyleGenerator.AMATERASU, now, AMATERASU_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.TSUKUYOMI)
                    && ready(mob, MobStyleGenerator.TSUKUYOMI, now)
                    && distance <= 12.0d && los && mayIllude(target)
                    && heavySlotAvailable(mob, now) && pay(mob, 35.0f)) {
                markMental(target, now);
                queueStrongCast(mob, target, "tsukuyomi", now);
                setCooldown(mob, MobStyleGenerator.TSUKUYOMI, now, TSUKUYOMI_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.KOTOAMATSUKAMI)
                    && ready(mob, MobStyleGenerator.KOTOAMATSUKAMI, now)
                    && distance <= 10.0d && los && mayIllude(target)
                    && heavySlotAvailable(mob, now) && pay(mob, 40.0f)) {
                markMental(target, now);
                queueStrongCast(mob, target, "kotoamatsukami", now);
                setCooldown(mob, MobStyleGenerator.KOTOAMATSUKAMI, now, KOTOAMATSUKAMI_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.SUSANOO)
                    && ready(mob, MobStyleGenerator.SUSANOO, now)
                    && !active(mob, MobStyleGenerator.SUSANOO, now)
                    && heavySlotAvailable(mob, now) && pay(mob, 40.0f)) {
                queueStrongCast(mob, target, "susanoo", now);
                setCooldown(mob, MobStyleGenerator.SUSANOO, now, SUSANOO_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.KAMUI)
                    && ready(mob, MobStyleGenerator.KAMUI, now)
                    && distance <= 16.0d && pay(mob, 30.0f)) {
                castKamui(mob, level, target, now);
                setCooldown(mob, MobStyleGenerator.KAMUI, now, KAMUI_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.KAGUTSUCHI)
                    && ready(mob, MobStyleGenerator.KAGUTSUCHI, now)
                    && distance <= 12.0d && heavySlotAvailable(mob, now) && pay(mob, 30.0f)) {
                queueStrongCast(mob, target, "kagutsuchi", now);
                setCooldown(mob, MobStyleGenerator.KAGUTSUCHI, now, KAGUTSUCHI_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.BLACK_SHURIKEN)
                    && ready(mob, MobStyleGenerator.BLACK_SHURIKEN, now)
                    && distance >= 4.0d
                    && distance <= (isPriorityRangedDuelist(mob) ? 30.0d
                            : (underRangedPressure(mob, now) ? 22.0d : 16.0d))
                    && los && pay(mob, 20.0f)) {
                castBlackShuriken(mob, level, target);
                setCooldown(mob, MobStyleGenerator.BLACK_SHURIKEN, now, BLACK_SHURIKEN_CD);
                return true;
            }
        }
        // ---- Base Sharingan ----
        if (eye == EYE_SHARINGAN || eye == EYE_MANGEKYO) {
            if (hasMove(mob, MobStyleGenerator.KURAI)
                    && ready(mob, MobStyleGenerator.KURAI, now)
                    && distance <= 12.0d && los && mayIllude(target) && pay(mob, 12.0f)) {
                markMental(target, now);
                if (!(target instanceof Player player)
                        || GenjutsuEvents.playerFallsForIllusion(player)) {
                    target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, false, true));
                    target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, true));
                    target.getPersistentData().putLong("narutomod:kurai_until", now + 80L);
                }
                level.sendParticles(ParticleTypes.WITCH, target.getX(),
                        target.getY() + target.getBbHeight() * 0.8d, target.getZ(),
                        20, 0.4d, 0.6d, 0.4d, 0.02d);
                setCooldown(mob, MobStyleGenerator.KURAI, now, KURAI_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.CHAKRA_TRAIL)
                    && ready(mob, MobStyleGenerator.CHAKRA_TRAIL, now)
                    && distance <= 16.0d && los && pay(mob, 10.0f)) {
                mob.getPersistentData().putString(TAG_TRAIL_TARGET, target.getStringUUID());
                mob.getPersistentData().putLong(TAG_TRAIL_UNTIL, now + 200L);
                level.sendParticles(ParticleTypes.ENCHANT, target.getX(),
                        target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                        16, 0.4d, 0.5d, 0.4d, 0.02d);
                setCooldown(mob, MobStyleGenerator.CHAKRA_TRAIL, now, CHAKRA_TRAIL_CD);
                return true;
            }
        }
        // ---- Byakugan ----
        if (eye == EYE_BYAKUGAN) {
            if (hasMove(mob, MobStyleGenerator.ROTATION)
                    && ready(mob, MobStyleGenerator.ROTATION, now)
                    && distance <= 4.5d && pay(mob, 10.0f)) {
                castRotation(mob, level, now);
                setCooldown(mob, MobStyleGenerator.ROTATION, now, ROTATION_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.AIR_PALM)
                    && ready(mob, MobStyleGenerator.AIR_PALM, now)
                    && distance <= 12.0d && los && pay(mob, 8.0f)) {
                castAirPalm(mob, level, target);
                setCooldown(mob, MobStyleGenerator.AIR_PALM, now, AIR_PALM_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.PALM_LANCE)
                    && ready(mob, MobStyleGenerator.PALM_LANCE, now)
                    && distance >= 2.0d && distance <= 8.0d && los && pay(mob, 12.0f)) {
                castPalmLance(mob, level, target);
                setCooldown(mob, MobStyleGenerator.PALM_LANCE, now, PALM_LANCE_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.SIXTY_FOUR_PALMS)
                    && ready(mob, MobStyleGenerator.SIXTY_FOUR_PALMS, now)
                    && distance <= 3.5d && pay(mob, 15.0f)) {
                castSixtyFourPalms(mob, level, target);
                setCooldown(mob, MobStyleGenerator.SIXTY_FOUR_PALMS, now, SIXTY_FOUR_PALMS_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.MOUNTAIN_COLLAPSE)
                    && ready(mob, MobStyleGenerator.MOUNTAIN_COLLAPSE, now)
                    && distance <= 6.0d && pay(mob, 20.0f)) {
                castMountainCollapse(mob, level);
                setCooldown(mob, MobStyleGenerator.MOUNTAIN_COLLAPSE, now, MOUNTAIN_COLLAPSE_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.JUKEN_PURGE)
                    && ready(mob, MobStyleGenerator.JUKEN_PURGE, now)
                    && pay(mob, 12.0f)) {
                castJukenPurge(mob, level);
                setCooldown(mob, MobStyleGenerator.JUKEN_PURGE, now, JUKEN_PURGE_CD);
                return true;
            }
            if (hasMove(mob, MobStyleGenerator.CIRCULAR_BLOCK)
                    && ready(mob, MobStyleGenerator.CIRCULAR_BLOCK, now)
                    && !active(mob, MobStyleGenerator.CIRCULAR_BLOCK, now)
                    && pay(mob, 10.0f)) {
                mob.getPersistentData().putLong(TAG_CIRCULAR_UNTIL, now + 80L);
                level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                        mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                        20, 0.5d, 0.6d, 0.5d, 0.02d);
                setCooldown(mob, MobStyleGenerator.CIRCULAR_BLOCK, now, CIRCULAR_BLOCK_CD);
                return true;
            }
        }
        return false;
    }

    private static java.util.List<LivingEntity> enemiesAround(Mob mob, Vec3 center, double radius) {
        java.util.List<LivingEntity> found = new java.util.ArrayList<>();
        AABB box = new AABB(center, center).inflate(radius);
        for (LivingEntity candidate : mob.level().getEntitiesOfClass(LivingEntity.class, box)) {
            if (candidate == mob || !candidate.isAlive() || candidate.isSpectator()) {
                continue;
            }
            if (candidate instanceof Player player && (player.isCreative() || player.isSpectator())) {
                continue;
            }
            if (candidate instanceof Mob other && isMobClone(other)
                    && mob.getStringUUID().equals(other.getPersistentData().getString(TAG_CLONE_OWNER))) {
                continue;
            }
            if (candidate.distanceToSqr(center) <= radius * radius) {
                found.add(candidate);
            }
        }
        return found;
    }

    static void castTsukuyomi(Mob mob, ServerLevel level, LivingEntity target, long now) {
        if (target instanceof Player player && !GenjutsuEvents.playerFallsForIllusion(player)) {
            return;
        }
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 1, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 4, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 1, false, true));
        if (target instanceof Mob victim) {
            victim.setNoAi(true);
            victim.getPersistentData().putLong("narutoaddon:mob_tsukuyomi_until", now + 50L);
        }
        level.sendParticles(ParticleTypes.WITCH, target.getX(),
                target.getY() + target.getBbHeight() * 0.8d, target.getZ(),
                30, 0.5d, 0.7d, 0.5d, 0.03d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.9f, 0.6f);
    }

    static void castKotoamatsukami(Mob mob, ServerLevel level, LivingEntity target, long now) {
        if (target instanceof Player player && !GenjutsuEvents.playerFallsForIllusion(player)) {
            return;
        }
        if (target instanceof Mob victim) {
            victim.getPersistentData().putLong(TAG_KOTO_UNTIL, now + 200L);
            victim.getPersistentData().putString(TAG_KOTO_SOURCE, mob.getStringUUID());
        } else if (target instanceof Player player) {
            player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 1, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 0, false, true));
        }
        level.sendParticles(ParticleTypes.WITCH, target.getX(),
                target.getY() + target.getBbHeight() * 0.8d, target.getZ(),
                28, 0.5d, 0.7d, 0.5d, 0.03d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.9f, 0.7f);
    }

    static void castSusanoo(Mob mob, ServerLevel level, long now) {
        mob.getPersistentData().putLong(TAG_SUSANOO_UNTIL, now + 200L);
        mob.getPersistentData().putFloat(TAG_SUSANOO_SHIELD, mob.getMaxHealth() * 0.5f);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, mob.getX(),
                mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                30, 0.8d, 0.8d, 0.8d, 0.03d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.9f, 0.6f);
    }

    static void castKamui(Mob mob, ServerLevel level, LivingEntity target, long now) {
        Vec3 behind = target.position().subtract(target.getLookAngle().scale(2.0d));
        double dx = behind.x - mob.getX();
        double dy = behind.y - mob.getY();
        double dz = behind.z - mob.getZ();
        if (level.noCollision(mob, mob.getBoundingBox().move(dx, dy, dz))) {
            mob.teleportTo(behind.x, behind.y, behind.z);
        }
        mob.invulnerableTime = Math.max(mob.invulnerableTime, 20);
        mob.getPersistentData().putLong(TAG_KAMUI_UNTIL, now + 20L);
        mob.getPersistentData().putLong(UNTIL_PREFIX + MobStyleGenerator.KAMUI, now + 20L);
        level.sendParticles(ParticleTypes.PORTAL, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5d,
                mob.getZ(), 30, 0.5d, 0.7d, 0.5d, 0.1d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7f, 0.8f);
    }

    static void castKagutsuchi(Mob mob, ServerLevel level, long now) {
        for (LivingEntity victim : enemiesAround(mob, mob.position(), 12.0d)) {
            AmaterasuEvents.igniteForMob(level, victim, mob, 120, 4.0f);
        }
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, mob.getX(),
                mob.getY() + mob.getBbHeight() * 0.5d, mob.getZ(),
                40, 1.2d, 0.6d, 1.2d, 0.05d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    static void castBlackShuriken(Mob mob, ServerLevel level, LivingEntity target) {
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.9f, 1.1f);
        Vec3 aim = aimDirection(mob, target, 2.6d);
        for (int i = 0; i < 2; i++) {
            ShurikenEntity blade = new ShurikenEntity(level, mob);
            blade.markTechniqueBlade();
            blade.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            blade.setBaseDamage(2.4d);
            blade.getPersistentData().putBoolean(TAG_BLACK_SHURIKEN, true);
            float spread = i == 0 ? -6.0f : 6.0f;
            Vec3 dir = rotateY(aim, spread);
            blade.shoot(dir.x, dir.y, dir.z, 2.6f, 0.5f);
            level.addFreshEntity(blade);
        }
    }

    /** Predicts where a moving target will be when a shot of the given speed reaches it. */
    private static Vec3 aimPoint(Mob mob, LivingEntity target, double projectileSpeed) {
        Vec3 eye = mob.getEyePosition();
        Vec3 center = target.getBoundingBox().getCenter();
        double distance = eye.distanceTo(center);
        double travel = distance / Math.max(0.25d, projectileSpeed);
        Vec3 lead = target.getDeltaMovement().scale(travel * 0.75d);
        double maxLead = Math.min(6.0d, distance * 0.35d);
        if (lead.lengthSqr() > maxLead * maxLead) {
            lead = lead.normalize().scale(maxLead);
        }
        return center.add(lead);
    }

    private static Vec3 aimDirection(Mob mob, LivingEntity target, double projectileSpeed) {
        Vec3 dir = aimPoint(mob, target, projectileSpeed).subtract(mob.getEyePosition());
        if (dir.lengthSqr() < 1.0E-4d) {
            dir = mob.getViewVector(1.0f);
        }
        return dir.normalize();
    }

    private static Vec3 rotateY(Vec3 dir, float degrees) {
        double radians = Math.toRadians(degrees);
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        return new Vec3(dir.x * cos - dir.z * sin, dir.y, dir.x * sin + dir.z * cos).normalize();
    }

    private static void castRotation(Mob mob, ServerLevel level, long now) {
        mob.getPersistentData().putLong(TAG_ROTATION_UNTIL, now + 20L);
        for (LivingEntity victim : enemiesAround(mob, mob.position(), 4.0d)) {
            Vec3 away = victim.position().subtract(mob.position());
            if (away.lengthSqr() < 1.0E-4d) {
                away = mob.getViewVector(1.0f);
            }
            away = away.normalize().scale(0.9d);
            victim.setDeltaMovement(away.x, 0.25d, away.z);
            victim.hurtMarked = true;
            victim.hurt(mob.damageSources().mobAttack(mob), 2.0f);
        }
        level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                mob.getY() + mob.getBbHeight() * 0.5d, mob.getZ(),
                28, 1.4d, 0.5d, 1.4d, 0.05d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.4f);
    }

    private static void castAirPalm(Mob mob, ServerLevel level, LivingEntity target) {
        Vec3 away = target.position().subtract(mob.position());
        if (away.lengthSqr() < 1.0E-4d) {
            away = mob.getViewVector(1.0f);
        }
        away = away.normalize().scale(1.2d);
        target.setDeltaMovement(away.x, 0.3d, away.z);
        target.hurtMarked = true;
        target.hurt(mob.damageSources().mobAttack(mob), 4.0f);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                8, 0.3d, 0.3d, 0.3d, 0.02d);
    }

    private static void castPalmLance(Mob mob, ServerLevel level, LivingEntity target) {
        Vec3 toward = target.position().subtract(mob.position());
        double distance = toward.length();
        if (distance > 1.5d && toward.lengthSqr() > 1.0E-4d) {
            Vec3 step = toward.normalize().scale(distance - 1.2d);
            if (level.noCollision(mob, mob.getBoundingBox().move(step))) {
                mob.teleportTo(mob.getX() + step.x, mob.getY(), mob.getZ() + step.z);
            }
        }
        target.hurt(mob.damageSources().mobAttack(mob), 8.0f);
        target.hurt(mob.damageSources().magic(), 2.0f);
        level.sendParticles(ParticleTypes.CRIT, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                12, 0.25d, 0.3d, 0.25d, 0.04d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9f, 1.1f);
    }

    private static void castSixtyFourPalms(Mob mob, ServerLevel level, LivingEntity target) {
        for (int i = 0; i < 6; i++) {
            if (!target.isAlive()) {
                break;
            }
            target.invulnerableTime = 0;
            target.hurt(mob.damageSources().mobAttack(mob), 1.2f);
            level.sendParticles(ParticleTypes.CRIT, target.getX() + (level.random.nextDouble() - 0.5d) * 0.6d,
                    target.getY() + target.getBbHeight() * 0.6d,
                    target.getZ() + (level.random.nextDouble() - 0.5d) * 0.6d,
                    2, 0.1d, 0.1d, 0.1d, 0.02d);
        }
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.4f);
    }

    private static void castMountainCollapse(Mob mob, ServerLevel level) {
        for (LivingEntity victim : enemiesAround(mob, mob.position(), 4.0d)) {
            victim.hurt(mob.damageSources().mobAttack(mob), 8.0f);
            victim.setDeltaMovement(victim.getDeltaMovement().add(0.0d, 0.45d, 0.0d));
            victim.hurtMarked = true;
        }
        level.sendParticles(ParticleTypes.EXPLOSION, mob.getX(), mob.getY() + 0.2d, mob.getZ(),
                3, 1.5d, 0.1d, 1.5d, 0.0d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    private static void castJukenPurge(Mob mob, ServerLevel level) {
        for (MobEffectInstance effect : new ArrayList<>(mob.getActiveEffects())) {
            if (!effect.getEffect().isBeneficial()) {
                mob.removeEffect(effect.getEffect());
            }
        }
        for (LivingEntity victim : enemiesAround(mob, mob.position(), 3.0d)) {
            victim.hurt(mob.damageSources().magic(), 3.0f);
        }
        level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                24, 0.5d, 0.6d, 0.5d, 0.03d);
    }

    private static void castPeacock(Mob mob, ServerLevel level) {
        Vec3 eye = mob.getEyePosition();
        Vec3 look = mob.getViewVector(1.0f).normalize();
        double arcDot = Math.cos(Math.toRadians(35.0d));
        for (LivingEntity victim : enemiesAround(mob, mob.position(), 6.5d)) {
            Vec3 to = victim.position().add(0.0d, victim.getBbHeight() * 0.5d, 0.0d).subtract(eye);
            if (to.lengthSqr() < 1.0E-4d || to.lengthSqr() > 6.5d * 6.5d) {
                continue;
            }
            if (to.normalize().dot(look) < arcDot) {
                continue;
            }
            victim.hurt(mob.damageSources().mobAttack(mob), 6.0f);
            Vec3 away = victim.position().subtract(mob.position());
            if (away.lengthSqr() > 1.0E-4d) {
                away = away.normalize().scale(0.8d);
                victim.setDeltaMovement(away.x, 0.3d, away.z);
                victim.hurtMarked = true;
            }
        }
        for (int i = 0; i < 3; i++) {
            Vec3 at = eye.add(look.scale(1.5d + i * 1.4d));
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y - 0.3d, at.z,
                    2, 0.4d, 0.2d, 0.4d, 0.02d);
        }
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.2f);
    }

    private static void castTiger(Mob mob, ServerLevel level, LivingEntity target) {
        Vec3 toward = target.position().subtract(mob.position());
        double distance = toward.length();
        if (distance > 1.5d && toward.lengthSqr() > 1.0E-4d) {
            Vec3 step = toward.normalize().scale(distance - 1.2d);
            if (level.noCollision(mob, mob.getBoundingBox().move(step))) {
                mob.teleportTo(mob.getX() + step.x, mob.getY(), mob.getZ() + step.z);
            }
        }
        target.hurt(mob.damageSources().mobAttack(mob), 12.0f);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0, false, true));
        level.sendParticles(ParticleTypes.EXPLOSION, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                2, 0.3d, 0.3d, 0.3d, 0.0d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    private static void castElementalBlast(Mob mob, ServerLevel level, LivingEntity target) {
        faceToward(mob, target);
        Nature nature = Nature.values()[Math.floorMod(
                mob.getPersistentData().getInt(TAG_NATURE), Nature.values().length)];
        int kind = nature == Nature.FIRE ? TravellingArcEntity.KIND_FIRE
                : (nature == Nature.WATER ? TravellingArcEntity.KIND_WATER
                : TravellingArcEntity.KIND_CUT);
        TravellingArcEntity wave = new TravellingArcEntity(level, mob, 7.0d,
                Math.cos(Math.toRadians(30.0d)), 5.0f, kind, false, 0,
                kind == TravellingArcEntity.KIND_CUT ? 0.25f : 0.0f);
        level.addFreshEntity(wave);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                nature == Nature.FIRE ? SoundEvents.BLAZE_SHOOT : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 0.9f, 1.1f);
    }

    private static void castGateElephant(Mob mob, ServerLevel level, LivingEntity target) {
        Vec3 centre = target.position();
        for (LivingEntity victim : enemiesAround(mob, centre, 5.0d)) {
            victim.hurt(mob.damageSources().mobAttack(mob), 14.0f);
            victim.setDeltaMovement(victim.getDeltaMovement().add(0.0d, 0.5d, 0.0d));
            victim.hurtMarked = true;
        }
        level.sendParticles(ParticleTypes.EXPLOSION, centre.x, centre.y + 0.3d, centre.z,
                4, 1.6d, 0.15d, 1.6d, 0.0d);
        level.playSound(null, centre.x, centre.y, centre.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.0f, 0.9f);
    }

    private static void castCurseSealTwo(Mob mob, ServerLevel level) {
        applyModifier(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(CURSE_TWO_DAMAGE_ID,
                "narutoaddon:mob_curse_two_damage", 0.25d, AttributeModifier.Operation.MULTIPLY_BASE));
        mob.hurt(mob.damageSources().magic(), 4.0f);
        level.sendParticles(ParticleTypes.WITCH, mob.getX(), mob.getY() + mob.getBbHeight() * 0.6d,
                mob.getZ(), 36, 0.6d, 0.8d, 0.6d, 0.05d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    static void faceToward(Mob mob, LivingEntity target) {
        Vec3 to = target.getEyePosition().subtract(mob.getEyePosition());
        double dx = to.x;
        double dy = to.y;
        double dz = to.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0d);
        float pitch = (float) -(Math.toDegrees(Math.atan2(dy, horizontal)));
        mob.setYRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setXRot(pitch);
    }

    /** Two mobs of the same archetype fire a combined wave at the target. */
    private static boolean tryPairedTechnique(Mob mob, ServerLevel level, LivingEntity target,
                                              long now, double distance) {
        int archetype = mob.getPersistentData().getInt(TAG_ARCHETYPE);
        if (archetype != MobStyleGenerator.ARCHETYPE_ELEMENTALIST
                && archetype != MobStyleGenerator.ARCHETYPE_NINJA
                && archetype != MobStyleGenerator.ARCHETYPE_SUMMONER) {
            return false;
        }
        if (!ready(mob, "paired", now) || distance > 16.0d || distance < 2.0d) {
            return false;
        }
        Mob partner = null;
        double best = Double.MAX_VALUE;
        for (Mob other : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(12.0d))) {
            if (other == mob || !other.isAlive() || isMobClone(other) || isHengeDisguise(other)) {
                continue;
            }
            if (other.getPersistentData().getInt(TAG_ARCHETYPE) != archetype
                    || !ready(other, "paired", now)
                    || other.distanceToSqr(target) > 16.0d * 16.0d) {
                continue;
            }
            double d = other.distanceToSqr(mob);
            if (d < best) {
                best = d;
                partner = other;
            }
        }
        if (partner == null) {
            return false;
        }
        if (EnemyChakra.pool(mob) < 15.0f || EnemyChakra.pool(partner) < 15.0f) {
            return false;
        }
        if (!pay(mob, 15.0f) || !pay(partner, 15.0f)) {
            return false;
        }
        setCooldown(mob, "paired", now, 400);
        setCooldown(partner, "paired", now, 400);
        faceToward(mob, target);
        faceToward(partner, target);
        for (Mob caster : new Mob[] { mob, partner }) {
            Nature nature = Nature.values()[Math.floorMod(
                    caster.getPersistentData().getInt(TAG_NATURE), Nature.values().length)];
            int kind = nature == Nature.FIRE ? TravellingArcEntity.KIND_FIRE
                    : (nature == Nature.WATER ? TravellingArcEntity.KIND_WATER
                    : TravellingArcEntity.KIND_CUT);
            level.addFreshEntity(new TravellingArcEntity(level, caster, 7.0d, 0.85d, 6.0f, kind,
                    false, 0, kind == TravellingArcEntity.KIND_CUT ? 0.25f : 0.0f));
        }
        Vec3 from = mob.getEyePosition();
        Vec3 to = partner.getEyePosition();
        for (int i = 1; i <= 5; i++) {
            Vec3 at = from.add(to.subtract(from).scale(i / 6.0d));
            level.sendParticles(ParticleTypes.ENCHANT, at.x, at.y, at.z,
                    2, 0.1d, 0.1d, 0.1d, 0.02d);
        }
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9f, 1.3f);
        return true;
    }

    /**
     * Sharingan copies the shape of a player's technique that just hit the mob: the next melee
     * blow carries its element and a little extra damage (one charge, 15 s cooldown).
     */
    public static void tryCopyTechnique(Mob victim, LivingEntity attacker,
                                        net.minecraftforge.event.entity.living.LivingHurtEvent event,
                                        long now) {
        if (!eyeOpen(victim, now) || !isSharinganEye(victim)
                || !(attacker instanceof Player)
                || !ready(victim, "copied", now)) {
            return;
        }
        CompoundTag data = victim.getPersistentData();
        if (data.getLong(TAG_COPIED_UNTIL) > now) {
            return;
        }
        var src = event.getSource();
        boolean plainMelee = src.getDirectEntity() == attacker && "player".equals(src.getMsgId());
        if (plainMelee) {
            return;
        }
        int nature;
        if (src.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
            nature = Nature.FIRE.ordinal();
        } else if (src.is(net.minecraft.tags.DamageTypeTags.IS_FREEZING)) {
            nature = Nature.WATER.ordinal();
        } else if (src.is(net.minecraft.tags.DamageTypeTags.IS_LIGHTNING)
                || src.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) {
            nature = Nature.WIND.ordinal();
        } else {
            nature = Nature.WIND.ordinal();
        }
        data.putInt(TAG_COPIED_NATURE, nature);
        data.putLong(TAG_COPIED_UNTIL, now + 300L);
        setCooldown(victim, "copied", now, 300);
        if (victim.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANT, victim.getX(),
                    victim.getY() + victim.getBbHeight() * 0.7d, victim.getZ(),
                    12, 0.4d, 0.4d, 0.4d, 0.02d);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Special weapon passives and arts (elite gear)
    // ---------------------------------------------------------------------------------------------

    private static void applyWeaponHit(Mob attacker, LivingEntity victim,
                                       net.minecraftforge.event.entity.living.LivingHurtEvent event,
                                       long now) {
        ItemStack held = attacker.getMainHandItem();
        if (held.isEmpty()) {
            return;
        }
        if (held.getItem() instanceof SamehadaItem samehada) {
            float bite = samehada.chakraBite(victim);
            float stolen = bite;
            if (victim instanceof Player player) {
                INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
                if (data != null) {
                    float available = data.getChakra();
                    stolen = Math.min(bite, available);
                    if (stolen > 0.0f) {
                        data.useChakra(stolen, 20);
                    }
                }
            } else {
                float available = EnemyChakra.pool(victim);
                stolen = Math.min(bite, available);
                EnemyChakra.spend(victim, stolen);
            }
            if (ready(attacker, "weapon_samehada_heal", now)) {
                attacker.heal(1.0f);
                setCooldown(attacker, "weapon_samehada_heal", now, 20);
            }
            if (attacker.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.SQUID_INK, victim.getX(),
                        victim.getY() + victim.getBbHeight() * 0.5d, victim.getZ(),
                        6, 0.25d, 0.3d, 0.25d, 0.02d);
                level.sendParticles(ParticleTypes.ENCHANT, attacker.getX(),
                        attacker.getY() + attacker.getBbHeight() * 0.6d, attacker.getZ(),
                        5, 0.25d, 0.25d, 0.25d, 0.02d);
            }
        } else if (HiramekareiAbility.isBlade(held)) {
            HiramekareiAbility.charge(held);
            if (HiramekareiAbility.chakra(held) >= 50.0f && ready(attacker, "weapon_hiramekarei", now)
                    && attacker.level() instanceof ServerLevel level) {
                releaseHiramekarei(attacker, level, victim, held, now);
            }
        } else if (held.getItem() instanceof KabutowariItem) {
            KabutowariItem.applyShatter(victim, 1);
            KabutowariItem.addBreak(held, victim.getArmorValue() >= 15 ? 3 : 1);
            event.setAmount(event.getAmount() + 1.0f);
        } else if (held.getItem() instanceof KibaItem) {
            int kills = KibaItem.getKills(held);
            boolean thundering = attacker.level().isThundering();
            boolean raining = attacker.level().isRaining();
            float shock = KibaItem.shockDamage(kills, thundering, raining);
            event.setAmount(event.getAmount() + KibaItem.meleeBonus(kills) * 0.15f + shock);
            if (attacker.level() instanceof ServerLevel level && shock > 0.0f) {
                int extra = Math.min(2, Math.max(0, KibaItem.maxTargets(kills) - 1));
                int hit = 0;
                for (LivingEntity other : enemiesAround(attacker, victim.position(), 6.0d)) {
                    if (hit >= extra) {
                        break;
                    }
                    other.hurt(attacker.damageSources().magic(), shock * 0.5f);
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, other.getX(),
                            other.getY() + other.getBbHeight() * 0.5d, other.getZ(),
                            8, 0.3d, 0.3d, 0.3d, 0.04d);
                    hit++;
                }
                level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                        SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 0.5f, 1.5f);
            }
        } else if (held.getItem() instanceof NuibariItem) {
            event.setAmount(event.getAmount() + 2.0f);
            victim.getPersistentData().putLong(CamelliaDanceAbility.BLEED_TAG, now + 100L);
            victim.getPersistentData().putUUID(CamelliaDanceAbility.BLEED_BY_TAG, attacker.getUUID());
        } else if (held.is(NarutoItems.KUBIKIRIBOCHO.get())) {
            if (ready(attacker, "weapon_kubikiribocho_heal", now)) {
                attacker.heal(1.0f);
                setCooldown(attacker, "weapon_kubikiribocho_heal", now, 20);
            }
        } else if (held.getItem() instanceof HidanScytheItem) {
            attacker.getPersistentData().putString(TAG_HIDAN_MARK, victim.getStringUUID());
            attacker.getPersistentData().putLong(CD_PREFIX + "weapon_hidan_mark", now + 1200L);
        }
    }

    private static void releaseHiramekarei(Mob mob, ServerLevel level, LivingEntity victim,
                                           ItemStack held, long now) {
        double radius = HiramekareiAbility.releaseRadius(held);
        float blast = HiramekareiAbility.releaseDamage(held) * 0.4f;
        for (LivingEntity other : enemiesAround(mob, victim.position(), radius)) {
            other.hurt(mob.damageSources().magic(), blast);
            Vec3 away = other.position().subtract(mob.position());
            if (away.lengthSqr() > 1.0E-4d) {
                away = away.normalize().scale(0.9d);
                other.setDeltaMovement(away.x, 0.25d, away.z);
                other.hurtMarked = true;
            }
        }
        HiramekareiAbility.setChakra(held, 0.0f);
        setCooldown(mob, "weapon_hiramekarei", now, 100);
        level.sendParticles(ParticleTypes.CLOUD, victim.getX(),
                victim.getY() + victim.getBbHeight() * 0.5d, victim.getZ(),
                16, radius * 0.35d, 0.25d, radius * 0.35d, 0.02d);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, victim.getX(),
                victim.getY() + victim.getBbHeight() * 0.5d, victim.getZ(),
                4, radius * 0.25d, 0.2d, radius * 0.25d, 0.0d);
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    /** Active arts of special weapons, chosen in place of a normal cast when the mob holds one. */
    private static boolean tryWeaponArt(Mob mob, ServerLevel level, LivingEntity target, long now,
                                        double distance, boolean los) {
        ItemStack held = mob.getMainHandItem();
        if (held.isEmpty()) {
            return false;
        }
        if (HiramekareiAbility.isBlade(held)) {
            if (HiramekareiAbility.chakra(held) >= 50.0f
                    && ready(mob, "weapon_hiramekarei", now)
                    && distance <= 5.0d && los) {
                releaseHiramekarei(mob, level, target, held, now);
                return true;
            }
        } else if (held.is(NarutoItems.SHIBUKI.get())) {
            if (ready(mob, "weapon_shibuki", now) && distance >= 2.0d && distance <= 10.0d
                    && los && pay(mob, 10.0f)) {
                for (LivingEntity other : enemiesAround(mob, target.position(), 3.5d)) {
                    other.hurt(mob.damageSources().mobAttack(mob), 6.0f);
                }
                level.sendParticles(ParticleTypes.EXPLOSION, target.getX(),
                        target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                        4, 1.2d, 0.3d, 1.2d, 0.0d);
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.1f);
                setCooldown(mob, "weapon_shibuki", now, 120);
                return true;
            }
        } else if (held.is(NarutoItems.KUBIKIRIBOCHO.get())) {
            if (ready(mob, "weapon_kubikiribocho", now) && distance >= 3.0d && distance <= 14.0d
                    && los && pay(mob, 10.0f)) {
                faceToward(mob, target);
                level.addFreshEntity(new TravellingArcEntity(level, mob, 12.0d, 0.90d, 6.0f,
                        TravellingArcEntity.KIND_KUBIKIRIBOCHO, false, 0, 0.0f));
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9f, 0.8f);
                setCooldown(mob, "weapon_kubikiribocho", now, 100);
                return true;
            }
        } else if (held.getItem() instanceof KabutowariItem) {
            if (ready(mob, "weapon_kabutowari", now) && distance <= 5.0d && pay(mob, 12.0f)) {
                for (LivingEntity other : enemiesAround(mob, mob.position(), 4.0d)) {
                    KabutowariItem.applyShatter(other, 3);
                    KabutowariItem.breakShield(other);
                    other.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2, false, true));
                    other.hurt(mob.damageSources().mobAttack(mob), 8.0f);
                }
                level.sendParticles(ParticleTypes.EXPLOSION, mob.getX(), mob.getY() + 0.4d, mob.getZ(),
                        8, 2.0d, 0.25d, 2.0d, 0.02d);
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.9f, 0.6f);
                setCooldown(mob, "weapon_kabutowari", now, 100);
                return true;
            }
        } else if (held.getItem() instanceof KibaItem) {
            if (ready(mob, "weapon_kiba", now) && distance <= 8.0d && los
                    && (level.isRaining() || level.isThundering()) && pay(mob, 12.0f)) {
                int kills = KibaItem.getKills(held);
                float shock = KibaItem.shockDamage(kills, level.isThundering(), level.isRaining());
                target.hurt(mob.damageSources().magic(), Math.max(4.0f, shock));
                int hit = 0;
                for (LivingEntity other : enemiesAround(mob, target.position(), 8.0d)) {
                    if (other == target || hit >= 2) {
                        continue;
                    }
                    other.hurt(mob.damageSources().magic(), Math.max(3.0f, shock * 0.5f));
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, other.getX(),
                            other.getY() + other.getBbHeight() * 0.5d, other.getZ(),
                            10, 0.3d, 0.3d, 0.3d, 0.05d);
                    hit++;
                }
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 0.6f, 1.5f);
                setCooldown(mob, "weapon_kiba", now, 120);
                return true;
            }
        } else if (held.getItem() instanceof HidanScytheItem) {
            CompoundTag mobData = mob.getPersistentData();
            String markedId = mobData.getString(TAG_HIDAN_MARK);
            if (!markedId.isEmpty() && ready(mob, "weapon_hidan_rite", now)
                    && mobData.getLong(CD_PREFIX + "weapon_hidan_mark") > now) {
                LivingEntity marked = null;
                try {
                    Entity found = level.getEntity(UUID.fromString(markedId));
                    if (found instanceof LivingEntity living && living.isAlive()) {
                        marked = living;
                    }
                } catch (IllegalArgumentException ignored) {
                    // Broken tag: no rite.
                }
                if (marked != null && marked.distanceToSqr(mob) <= 16.0d * 16.0d) {
                    float rite = Math.min(20.0f, marked.getMaxHealth() * 0.08f);
                    marked.hurt(mob.damageSources().magic(), rite);
                    if (mob.getHealth() > 2.0f) {
                        mob.setHealth(mob.getHealth() - 1.0f);
                    }
                    mobData.remove(TAG_HIDAN_MARK);
                    setCooldown(mob, "weapon_hidan_rite", now, 100);
                    level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, marked.getX(),
                            marked.getY() + marked.getBbHeight() * 0.5d, marked.getZ(),
                            8, 0.3d, 0.3d, 0.3d, 0.0d);
                    level.playSound(null, marked.getX(), marked.getY(), marked.getZ(),
                            SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.8f, 0.6f);
                    return true;
                }
            }
        } else if (held.getItem() instanceof NuibariItem) {
            if (ready(mob, "weapon_nuibari", now) && distance >= 4.0d && distance <= 14.0d
                    && los && pay(mob, 10.0f)) {
                for (int i = 0; i < 2; i++) {
                    ShurikenEntity blade = new ShurikenEntity(level, mob);
                    blade.markTechniqueBlade();
                    blade.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
                    blade.setBaseDamage(5.0d);
                    blade.getPersistentData().putBoolean(TAG_NUIBARI_NEEDLE, true);
                    Vec3 dir = target.getBoundingBox().getCenter().subtract(mob.getEyePosition());
                    if (dir.lengthSqr() > 1.0E-4d) {
                        dir = dir.normalize().scale(2.4d);
                    }
                    blade.shoot(dir.x, dir.y, dir.z, 2.0f, 1.5f);
                    level.addFreshEntity(blade);
                }
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.8f, 1.4f);
                setCooldown(mob, "weapon_nuibari", now, 80);
                return true;
            }
        }
        return false;
    }

    /** Katana parry: a chance to turn a melee blow aside and answer it. */
    public static boolean tryWeaponParry(Mob victim, LivingEntity attacker,
                                         net.minecraftforge.event.entity.living.LivingHurtEvent event,
                                         long now) {
        if (attacker == null || attacker == victim
                || !victim.getMainHandItem().is(NarutoItems.KATANA.get())
                || !ready(victim, "weapon_parry", now)
                || victim.getRandom().nextFloat() >= 0.25f) {
            return false;
        }
        setCooldown(victim, "weapon_parry", now, 60);
        event.setCanceled(true);
        attacker.hurt(victim.damageSources().mobAttack(victim), 3.0f);
        if (victim.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CRIT, victim.getX(),
                    victim.getY() + victim.getBbHeight() * 0.6d, victim.getZ(),
                    10, 0.25d, 0.25d, 0.25d, 0.04d);
            level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
        return true;
    }

    /** Kotoamatsukami is the Sharingan's final illusion: a charmed boss cannot shrug it off with Kai. */
    private static boolean underKoto(Mob mob) {
        return mob != null && mob.getPersistentData().getLong(
                com.sekwah.narutoaddon.abilities.jutsus.KotoamatsukamiAbility.UNTIL_TAG)
                > mob.level().getGameTime();
    }

    private static boolean needsKai(Mob mob) {
        if (GenjutsuEvents.isUnderGenjutsu(mob) && !underKoto(mob)) {
            return true;
        }
        for (MobEffectInstance effect : mob.getActiveEffects()) {
            if (!effect.getEffect().isBeneficial()) {
                return true;
            }
        }
        return false;
    }

    private static void castKai(Mob mob, ServerLevel level, long now) {
        if (GenjutsuEvents.isUnderGenjutsu(mob) && !underKoto(mob)) {
            GenjutsuEvents.clear(mob);
        }
        for (MobEffectInstance effect : new ArrayList<>(mob.getActiveEffects())) {
            if (!effect.getEffect().isBeneficial()) {
                mob.removeEffect(effect.getEffect());
            }
        }
        mob.getPersistentData().putLong(KaiAbility.IMMUNITY_TAG, now + KaiAbility.IMMUNITY_TICKS);
        setCooldown(mob, MobStyleGenerator.KAI, now, KAI_CD);
        level.sendParticles(ParticleTypes.ENCHANT, mob.getX(), mob.getY() + mob.getBbHeight() * 0.6d,
                mob.getZ(), 20, 0.5d, 0.6d, 0.5d, 0.03d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    private static boolean canGenjutsu(Mob mob, LivingEntity target) {
        if (target instanceof Player) {
            return NarutoConfig.genjutsuOnPlayers && !GenjutsuEvents.isUnderGenjutsu((Player) target);
        }
        if (target instanceof Mob other) {
            return other != mob && !isMobClone(other) && other.getMaxHealth() <= 120.0f
                    && !GenjutsuEvents.isUnderGenjutsu(other);
        }
        return false;
    }

    /** "Genjutsu: stranger's mind": blindness, vertigo and darkness on another player. */
    static void castPlayerGenjutsu(Mob mob, ServerLevel level, Player target) {
        int duration = hasTrait(mob, "illusionist") ? 200 : 160;
        markMental(target, level.getGameTime());
        // Registered with the shared genjutsu machinery so it counts as being held by an illusion
        // (only Kai can be cast through it, and Kai clears it like any other illusion).
        if (!GenjutsuEvents.apply(mob, target, duration)) {
            return;
        }
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, duration, 1, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0, false, true));
        target.getPersistentData().putLong("narutomod:player_genjutsu_until",
                level.getGameTime() + duration);
        level.sendParticles(ParticleTypes.WITCH, target.getX(),
                target.getY() + target.getBbHeight() * 0.8d, target.getZ(),
                24, 0.5d, 0.7d, 0.5d, 0.02d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.7f);
    }

    static void castGenjutsu(Mob mob, ServerLevel level, LivingEntity target) {
        boolean illusionist = hasTrait(mob, "illusionist");
        if (target instanceof Player player) {
            markMental(player, level.getGameTime());
            if (GenjutsuEvents.apply(mob, player, illusionist ? 150 : GENJUTSU_PLAYER_TICKS)) {
                // A mob's illusion is meant to stop the escape: the fogged senses also weigh the
                // legs down for a moment, so a creeper (or anyone else) can close the distance.
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1, false, true));
            }
        } else if (target instanceof Mob other) {
            GenjutsuEvents.apply(mob, other, illusionist ? 250 : GENJUTSU_MOB_TICKS);
        }
        level.sendParticles(ParticleTypes.WITCH, target.getX(), target.getY() + target.getBbHeight() * 0.8d,
                target.getZ(), 24, 0.5d, 0.7d, 0.5d, 0.02d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 0.8f);
    }

    static void castShadowShuriken(Mob mob, ServerLevel level, LivingEntity target, long now) {
        CompoundTag saved = new CompoundTag();
        mob.saveWithoutId(saved);
        String typeKey = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType()).toString();
        saved.putString("id", typeKey);
        int copies = 2;
        Vec3 aim = aimDirection(mob, target, 2.8d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.9f, 1.1f);
        for (int i = 0; i < copies; i++) {
            ShurikenEntity blade = new ShurikenEntity(level, mob);
            blade.markTechniqueBlade();
            blade.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            blade.setBaseDamage(1.8d);
            if (i == 0) {
                blade.getPersistentData().putBoolean(TAG_SHADOW_BLADE, true);
                blade.getPersistentData().put(TAG_SHADOW_BLADE_NBT, saved.copy());
                blade.getPersistentData().putString(TAG_SHADOW_BLADE_OWNER, mob.getStringUUID());
            }
            float spread = copies == 1 ? 0.0f : -8.0f + (16.0f * i / (copies - 1));
            Vec3 dir = rotateY(aim, spread);
            blade.shoot(dir.x, dir.y, dir.z, 2.8f, 0.5f);
            level.addFreshEntity(blade);
        }
    }

    static void castWaterBullet(Mob mob, ServerLevel level, LivingEntity target) {
        Vec3 eye = mob.getEyePosition();
        // The bullet moves at roughly 0.52 blocks a tick and lives 30 ticks, so lead by its pace.
        Vec3 dir = aimPoint(mob, target, 0.52d).subtract(eye);
        if (dir.lengthSqr() < 1.0E-4d) {
            return;
        }
        dir = dir.normalize().scale(1.1d);
        WaterBulletJutsuEntity bullet = new WaterBulletJutsuEntity(mob, dir.x, dir.y, dir.z);
        bullet.setMastery(0.25f);
        level.addFreshEntity(bullet);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                com.sekwah.narutomod.sounds.NarutoSounds.WATER_BULLET_SHOOT.get(),
                SoundSource.PLAYERS, 0.9f, 1.0f);
    }

    private static void castKunai(Mob mob, ServerLevel level, LivingEntity target) {
        ShurikenEntity blade = new ShurikenEntity(level, mob);
        blade.markTechniqueBlade();
        blade.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        blade.setBaseDamage(3.5d);
        boolean priority = isPriorityRangedDuelist(mob);
        float speed = priority ? 2.6f : 2.2f;
        float inaccuracy = priority ? 0.25f : (underRangedPressure(mob, level.getGameTime()) ? 0.4f : 0.7f);
        Vec3 dir = aimDirection(mob, target, speed);
        blade.shoot(dir.x, dir.y, dir.z, speed, inaccuracy);
        level.addFreshEntity(blade);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.7f, 1.3f);
    }

    static boolean castChakraDash(Mob mob, ServerLevel level, LivingEntity target) {
        double distance = Math.sqrt(mob.distanceToSqr(target));
        double wanted = Math.min(6.0d, distance - 1.5d);
        if (wanted < 1.0d) {
            return false;
        }
        Vec3 toward = new Vec3(target.getX() - mob.getX(), 0.0d, target.getZ() - mob.getZ());
        if (toward.lengthSqr() < 1.0E-4d) {
            return false;
        }
        toward = toward.normalize();
        Vec3 start = mob.position();
        Vec3 cursor = start;
        double travelled = 0.0d;
        while (travelled < wanted) {
            double step = Math.min(0.45d, wanted - travelled);
            Vec3 next = cursor.add(toward.scale(step));
            if (!level.noCollision(mob, mob.getBoundingBox().move(next.subtract(start)))) {
                break;
            }
            cursor = next;
            travelled += step;
        }
        if (travelled < 0.75d) {
            return false;
        }
        mob.getNavigation().stop();
        mob.teleportTo(cursor.x, cursor.y, cursor.z);
        Vec3 velocity = mob.getDeltaMovement();
        mob.setDeltaMovement(velocity.x + toward.x * 0.4d, velocity.y,
                velocity.z + toward.z * 0.4d);
        mob.hasImpulse = true;
        mob.hurtMarked = true;
        mob.fallDistance = 0.0f;
        level.sendParticles(ParticleTypes.CLOUD, start.x, start.y + 0.4d, start.z,
                12, 0.3d, 0.4d, 0.3d, 0.02d);
        level.sendParticles(ParticleTypes.CLOUD, cursor.x, cursor.y + 0.4d, cursor.z,
                12, 0.3d, 0.4d, 0.3d, 0.02d);
        level.playSound(null, start.x, start.y, start.z, SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.5f, 1.7f);
        return true;
    }

    private static void castVacuumBlade(Mob mob, ServerLevel level) {
        float blade = BladePower.shareOf(mob.getMainHandItem());
        TravellingArcEntity wave = new TravellingArcEntity(level, mob, 7.0d,
                Math.cos(Math.toRadians(15.0d)), Math.max(1.0f, 6.0f * blade),
                TravellingArcEntity.KIND_VACUUM, false, 0, 0.25f);
        level.addFreshEntity(wave);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.2f);
    }

    private static void castProjectileCut(Mob mob, ServerLevel level) {
        TravellingArcEntity wave = new TravellingArcEntity(level, mob, 6.0d, 0.5d, 3.0f,
                TravellingArcEntity.KIND_CUT, true, 0, 0.0f);
        level.addFreshEntity(wave);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.2f);
    }

    private static void castKesaGiri(Mob mob, ServerLevel level) {
        Vec3 eye = mob.getEyePosition();
        Vec3 look = mob.getViewVector(1.0f).normalize();
        float blade = Math.max(0.5f, BladePower.shareOf(mob.getMainHandItem()));
        double range = 3.0d;
        double arcDot = Math.cos(Math.toRadians(60.0d));
        List<LivingEntity> inArc = new ArrayList<>();
        for (Entity entity : level.getEntities(mob, mob.getBoundingBox().inflate(range))) {
            if (!(entity instanceof LivingEntity target) || target == mob || !target.isAlive()
                    || target.isSpectator()) {
                continue;
            }
            if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
                continue;
            }
            if (target instanceof Mob other && isMobClone(other)
                    && mob.getStringUUID().equals(other.getPersistentData().getString(TAG_CLONE_OWNER))) {
                continue;
            }
            Vec3 to = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d).subtract(eye);
            if (to.lengthSqr() > range * range || to.lengthSqr() < 1.0E-4d) {
                continue;
            }
            if (to.normalize().dot(look) < arcDot) {
                continue;
            }
            inArc.add(target);
        }
        inArc.sort((a, b) -> Double.compare(a.distanceToSqr(mob), b.distanceToSqr(mob)));
        for (int i = 0; i < Math.min(3, inArc.size()); i++) {
            LivingEntity target = inArc.get(i);
            float edge = 6.0f * blade;
            float physical = edge * 0.75f;
            float magic = edge * 0.25f;
            target.hurt(mob.damageSources().mobAttack(mob), physical);
            if (!target.isAlive()) {
                continue;
            }
            target.invulnerableTime = 0;
            target.hurt(mob.damageSources().magic(), magic);
            level.sendParticles(ParticleTypes.CRIT, target.getX(),
                    target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                    6, 0.2d, 0.3d, 0.2d, 0.05d);
        }
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.1f);
    }

    /** Melee damage bonus per gate count 1..8 (15% ... 180%). */
    private static final double[] GATE_DAMAGE = {0.15d, 0.25d, 0.40d, 0.55d, 0.75d, 1.00d, 1.40d, 1.80d};
    /** Movement speed bonus per gate count 1..8 (20% ... 55%). */
    private static final double[] GATE_SPEED = {0.20d, 0.25d, 0.30d, 0.35d, 0.40d, 0.45d, 0.50d, 0.55d};

    private static void applyGateModifiers(Mob mob, int gates) {
        int index = Math.max(0, Math.min(GATE_DAMAGE.length - 1, gates - 1));
        applyModifier(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(GATES_DAMAGE_ID,
                "narutoaddon:mob_gates_damage", GATE_DAMAGE[index], AttributeModifier.Operation.MULTIPLY_BASE));
        applyModifier(mob, Attributes.MOVEMENT_SPEED, new AttributeModifier(GATES_SPEED_ID,
                "narutoaddon:mob_gates_speed", GATE_SPEED[index], AttributeModifier.Operation.MULTIPLY_BASE));
    }

    private static void castGates(Mob mob, int gates) {
        applyGateModifiers(mob, gates);
        if (mob.level() instanceof ServerLevel level) {
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0f, 0.7f);
        }
    }

    private static void castCurseSeal(Mob mob, ServerLevel level) {
        applyModifier(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(CURSE_DAMAGE_ID,
                "narutoaddon:mob_curse_damage", 0.15d, AttributeModifier.Operation.MULTIPLY_BASE));
        mob.hurt(mob.damageSources().magic(), CURSE_HEALTH);
        level.sendParticles(ParticleTypes.WITCH, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5d,
                mob.getZ(), 30, 0.5d, 0.8d, 0.5d, 0.05d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 0.8f);
    }

    private static void castKamae(Mob mob, int stance) {
        if (stance == 0) {
            applyModifier(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(KAMAE_DAMAGE_ID,
                    "narutoaddon:mob_kamae_damage", 0.10d, AttributeModifier.Operation.MULTIPLY_BASE));
        } else if (stance == 2) {
            applyModifier(mob, Attributes.MOVEMENT_SPEED, new AttributeModifier(KAMAE_SPEED_ID,
                    "narutoaddon:mob_kamae_speed", 0.10d, AttributeModifier.Operation.MULTIPLY_BASE));
        }
    }

    private static void castSizeExpansion(Mob mob) {
        applyModifier(mob, ForgeMod.ENTITY_REACH.get(), new AttributeModifier(SIZE_REACH_ID,
                "narutoaddon:mob_size_reach", 2.0d, AttributeModifier.Operation.ADDITION));
        applyModifier(mob, Attributes.MOVEMENT_SPEED, new AttributeModifier(SIZE_SPEED_ID,
                "narutoaddon:mob_size_speed", -0.25d, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    // ---------------------------------------------------------------------------------------------
    // Melee hit consequences
    // ---------------------------------------------------------------------------------------------

    /** Called from the hurt hook when a mob with a style lands a melee blow. */
    public static void onMeleeHit(Mob attacker, LivingEntity victim, net.minecraftforge.event.entity.living.LivingHurtEvent event, long now) {
        // Archetype traits that shape the blow itself.
        float traitFactor = 1.0f;
        if (hasTrait(attacker, "berserker")) {
            float hp = attacker.getHealth() / Math.max(1.0f, attacker.getMaxHealth());
            traitFactor *= hp <= 0.3f ? 1.25f : 1.10f;
        }
        if (hasTrait(attacker, "assassin")
                && victim.getHealth() < victim.getMaxHealth() * 0.5f) {
            traitFactor *= 1.20f;
        }
        if (hasTrait(attacker, "duelist") && BladePower.isSword(attacker.getMainHandItem())) {
            traitFactor *= 1.10f;
        }
        if (traitFactor != 1.0f) {
            event.setAmount(event.getAmount() * traitFactor);
        }
        // Special weapon passives (Samehada drain, Hiramekarei charge, Kabutowari shatter, Kiba
        // shock, Nuibari bleed, Kubikiribocho feeding).
        applyWeaponHit(attacker, victim, event, now);
        // A technique copied by the Sharingan rides on the next melee blow.
        CompoundTag attackData = attacker.getPersistentData();
        if (attackData.getLong(TAG_COPIED_UNTIL) > now) {
            int copiedNature = attackData.getInt(TAG_COPIED_NATURE);
            event.setAmount(event.getAmount() + 4.0f);
            applyNature(attacker, victim, copiedNature, now);
            attackData.remove(TAG_COPIED_UNTIL);
            attackData.remove(TAG_COPIED_NATURE);
            setCooldown(attacker, "copied", now, 300);
            if (attacker.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.ENCHANT, victim.getX(),
                        victim.getY() + victim.getBbHeight() * 0.6d, victim.getZ(),
                        10, 0.3d, 0.3d, 0.3d, 0.02f);
            }
        }
        // Byakugan's gentle fist: a melee blow drains the victim's chakra, weakens them and seals
        // their tenketsu for a moment so they cannot start a technique.
        if (isByakuganEye(attacker) && eyeOpen(attacker, now)) {
            victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 0, false, true));
            victim.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 100, 0, false, true));
            if (victim instanceof Player player) {
                player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> data.useChakra(8.0f, 20));
                player.getPersistentData().putLong("narutomod:tenketsu_until", now + 40L);
            } else {
                EnemyChakra.spend(victim, 8.0f);
            }
            if (attacker.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.ENCHANT, victim.getX(),
                        victim.getY() + victim.getBbHeight() * 0.6d, victim.getZ(),
                        8, 0.3d, 0.4d, 0.3d, 0.02d);
            }
        }
        if (!hasMove(attacker, MobStyleGenerator.CHAKRA_FIST)
                && !active(attacker, MobStyleGenerator.FLAME_FIST, now)
                && !active(attacker, MobStyleGenerator.WATER_HAND, now)
                && !active(attacker, MobStyleGenerator.ELEMENTAL_EDGE, now)
                && !active(attacker, MobStyleGenerator.BLEEDING_BLADE, now)) {
            return;
        }
        if (hasMove(attacker, MobStyleGenerator.CHAKRA_FIST) && pay(attacker, FIST_COST)) {
            event.setAmount(event.getAmount() + 3.0f);
            if (attacker.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CRIT, victim.getX(),
                        victim.getY() + victim.getBbHeight() * 0.6d, victim.getZ(),
                        4, 0.2d, 0.25d, 0.2d, 0.03d);
            }
        }
        if (active(attacker, MobStyleGenerator.FLAME_FIST, now)) {
            event.setAmount(event.getAmount() + 3.0f);
            if (victim.getRemainingFireTicks() < 60) {
                victim.setRemainingFireTicks(60);
            }
            ElementalPower.applyStateEffects(victim, Nature.FIRE);
        }
        if (active(attacker, MobStyleGenerator.WATER_HAND, now)) {
            event.setAmount(event.getAmount() + 2.0f);
            Vec3 away = new Vec3(victim.getX() - attacker.getX(), 0.0d, victim.getZ() - attacker.getZ());
            if (away.lengthSqr() < 1.0E-4d) {
                away = attacker.getViewVector(1.0f);
            }
            away = away.normalize().scale(0.6d);
            victim.setDeltaMovement(away.x, victim.getDeltaMovement().y, away.z);
            victim.hurtMarked = true;
            victim.clearFire();
            victim.setRemainingFireTicks(0);
        }
        if (active(attacker, MobStyleGenerator.ELEMENTAL_EDGE, now)) {
            event.setAmount(event.getAmount() + 2.0f);
            applyNature(attacker, victim, attacker.getPersistentData().getInt(TAG_NATURE), now);
        }
        if (active(attacker, MobStyleGenerator.BLEEDING_BLADE, now)) {
            victim.getPersistentData().putLong(CamelliaDanceAbility.BLEED_TAG, now + 100L);
            victim.getPersistentData().putUUID(CamelliaDanceAbility.BLEED_BY_TAG, attacker.getUUID());
        }
    }

    private static void applyNature(Mob attacker, LivingEntity victim, int natureIndex, long now) {
        Nature[] natures = Nature.values();
        Nature nature = natures[Math.floorMod(natureIndex, natures.length)];
        switch (nature) {
            case FIRE -> {
                if (victim.getRemainingFireTicks() < 60) {
                    victim.setRemainingFireTicks(60);
                }
            }
            case WATER -> {
                ElementalStates.refreshWet(victim, ElementalStates.WET_TICKS);
                ElementalStates.setChilled(victim, ElementalStates.CHILLED_TICKS);
            }
            case WIND -> {
                ElementalStates.dry(victim);
                Vec3 push = victim.position().subtract(attacker.position());
                if (push.lengthSqr() > 1.0E-4d) {
                    push = push.normalize().scale(0.9d);
                    victim.setDeltaMovement(victim.getDeltaMovement().add(push.x, 0.25d, push.z));
                    victim.hurtMarked = true;
                }
            }
            case EARTH -> victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 0, false, true));
            case WOOD -> {
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, true));
                if (!(victim instanceof Player)) {
                    EnemyChakra.spend(victim, 5.0f);
                }
            }
        }
    }

    /** Applies the palm-block reaction; returns true when the blow was caught. */
    public static boolean tryPalmBlock(Mob victim, LivingEntity attacker, long now) {
        if (!hasMove(victim, MobStyleGenerator.PALM_BLOCK)
                || !active(victim, MobStyleGenerator.PALM_BLOCK, now)
                || !victim.getMainHandItem().isEmpty() || !victim.getOffhandItem().isEmpty()) {
            return false;
        }
        if (victim.getRandom().nextFloat() >= PALM_BLOCK_CHANCE) {
            return false;
        }
        if (!pay(victim, PALM_BLOCK_COST)) {
            return false;
        }
        if (attacker != null && attacker.isAlive()) {
            attacker.hurt(victim.damageSources().mobAttack(victim), PALM_BLOCK_COUNTER);
        }
        if (victim.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CRIT,
                    victim.getX(), victim.getY() + victim.getBbHeight() * 0.75d, victim.getZ(),
                    10, 0.35d, 0.2d, 0.35d, 0.05d);
            level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                    SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8f, 1.0f);
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------------
    // Shadow clone and henge
    // ---------------------------------------------------------------------------------------------

    public static List<Mob> findClones(Mob owner, double range) {
        List<Mob> found = new ArrayList<>();
        String ownerId = owner.getStringUUID();
        for (Mob candidate : owner.level().getEntitiesOfClass(Mob.class,
                owner.getBoundingBox().inflate(range))) {
            if (!candidate.isAlive() || !isMobClone(candidate)) {
                continue;
            }
            if (ownerId.equals(candidate.getPersistentData().getString(TAG_CLONE_OWNER))) {
                found.add(candidate);
            }
        }
        return found;
    }

    public static Mob nearestClone(Mob owner, double range) {
        Mob best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Mob candidate : findClones(owner, range)) {
            double distance = candidate.distanceToSqr(owner);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    public static void spawnClones(Mob owner, ServerLevel level, int count, long now) {
        CompoundTag saved = new CompoundTag();
        owner.saveWithoutId(saved);
        String typeKey = ForgeRegistries.ENTITY_TYPES.getKey(owner.getType()).toString();
        saved.putString("id", typeKey);
        boolean summoner = hasTrait(owner, "summoner");
        long lifetime = now + CLONE_LIFETIME + (summoner ? 100L : 0L);
        for (int i = 0; i < count; i++) {
            Vec3 spot = findCloneSpot(owner, i);
            Mob clone = spawnCloneFromSaved(level, saved, spot, owner.getUUID(), lifetime);
            if (clone != null) {
                if (summoner) {
                    clone.setHealth(Math.min(2.0f, clone.getMaxHealth()));
                }
                LivingEntity threat = resolveRecordedThreat(clone, owner, now);
                if (threat != null) {
                    clone.setTarget(threat);
                } else {
                    LivingEntity ownerTarget = owner.getTarget();
                    if (ownerTarget != null && isValidCloneTarget(clone, ownerTarget)) {
                        clone.setTarget(ownerTarget);
                    }
                }
            }
        }
    }

    private static Vec3 findCloneSpot(Mob owner, int index) {
        double angle = owner.getRandom().nextDouble() * Math.PI * 2.0d + index * Math.PI;
        double dx = Math.cos(angle) * 1.6d;
        double dz = Math.sin(angle) * 1.6d;
        if (owner.level().noCollision(owner, owner.getBoundingBox().move(dx, 0.0d, dz))) {
            return owner.position().add(dx, 0.0d, dz);
        }
        return owner.position();
    }

    public static Mob spawnCloneFromSaved(ServerLevel level, CompoundTag savedIn, Vec3 pos,
                                          UUID ownerId, long until) {
        CompoundTag saved = savedIn.copy();
        Entity loaded = EntityType.loadEntityRecursive(saved, level, e -> e);
        if (!(loaded instanceof Mob clone)) {
            return null;
        }
        // A clone copies its creator's saved body, including the controller markers that say
        // "this is an impure summon" or "this is a bounty target". Those describe the creator,
        // not the copy, so drop them before stamping the clone's own identity below.
        ImpureResurrectionEvents.stripInheritedTags(clone.getPersistentData());
        clone.moveTo(pos.x, pos.y, pos.z, level.random.nextFloat() * 360.0f, 0.0f);
        clone.setUUID(UUID.randomUUID());
        clone.setTarget(null);
        CompoundTag data = clone.getPersistentData();
        data.putBoolean(TAG_CLONE, true);
        data.putString(TAG_CLONE_OWNER, ownerId.toString());
        boolean crystal = applyCloneCharm(clone);
        data.putLong(TAG_CLONE_UNTIL, until + (crystal ? 100L : 0L));
        clone.setHealth(crystal ? Math.min(2.0f, clone.getMaxHealth()) : 1.0f);
        if (level.random.nextFloat() < CLONE_CAMELLIA_CHANCE) {
            data.putBoolean(TAG_CLONE_CAMELLIA, true);
        }
        if (!level.addFreshEntity(clone)) {
            return null;
        }
        return clone;
    }

    /** Reads the spawner's inherited offhand charm and stamps it onto the freshly made clone. */
    private static boolean applyCloneCharm(Mob clone) {
        CompoundTag data = clone.getPersistentData();
        if (holdsCloneCharm(clone, NarutoBlocks.ITEM_PAPER_BOMB.get())) {
            data.putBoolean(TAG_CLONE_EXPLOSIVE, true);
        }
        if (holdsCloneCharm(clone, Items.TOTEM_OF_UNDYING)) {
            data.putBoolean(TAG_CLONE_TOTEM, true);
        }
        if (holdsCloneCharm(clone, NarutoItems.SMOKE_BOMB.get())) {
            data.putBoolean(TAG_CLONE_SMOKE, true);
        }
        if (holdsCloneCharm(clone, NarutoItems.CHAKRA_CRYSTAL.get())) {
            data.putBoolean(TAG_CLONE_CHAKRA, true);
            return true;
        }
        return false;
    }

    private static boolean holdsCloneCharm(Mob clone, Item item) {
        return clone.getMainHandItem().is(item) || clone.getOffhandItem().is(item);
    }

    /**
     * Spends the clone's inherited totem of undying: consumes one from either hand and leaves the
     * clone at one health with the vanilla totem boons, exactly like a player's totem.
     */
    public static boolean useCloneTotem(Mob clone) {
        if (!clone.getPersistentData().getBoolean(TAG_CLONE_TOTEM)) {
            return false;
        }
        boolean spent = false;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack stack = clone.getItemBySlot(slot);
            if (!stack.is(Items.TOTEM_OF_UNDYING)) {
                continue;
            }
            stack.shrink(1);
            clone.setItemSlot(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
            spent = true;
            break;
        }
        if (!spent) {
            return false;
        }
        clone.getPersistentData().remove(TAG_CLONE_TOTEM);
        clone.setHealth(1.0f);
        clone.removeAllEffects();
        clone.setRemainingFireTicks(0);
        clone.invulnerableTime = Math.max(clone.invulnerableTime, 40);
        clone.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 900, 1));
        clone.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
        clone.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0));
        clone.level().broadcastEntityEvent(clone, (byte) 35);
        return true;
    }

    /** Death effects of a clone charm: thrown potion, smoke-bomb burst and explosive paper bomb. */
    public static void onCloneDeath(Mob clone) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        ItemStack deathPotion = takeCloneDeathPotion(clone);
        if (!deathPotion.isEmpty()) {
            throwClonePotion(level, clone, deathPotion);
        }
        CompoundTag data = clone.getPersistentData();
        if (data.getBoolean(TAG_CLONE_SMOKE)) {
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, clone.getX(),
                    clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    60, 1.4d, 0.8d, 1.4d, 0.04d);
            level.sendParticles(ParticleTypes.CLOUD, clone.getX(),
                    clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    30, 1.2d, 0.7d, 1.2d, 0.05d);
            for (LivingEntity nearby : level.getEntitiesOfClass(LivingEntity.class,
                    clone.getBoundingBox().inflate(6.0d))) {
                if (nearby == clone || !nearby.isAlive() || isCloneAlliedTo(clone, nearby)) {
                    continue;
                }
                if (nearby instanceof Player p && (p.isCreative() || p.isSpectator())) {
                    continue;
                }
                nearby.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, false, true));
                nearby.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1, false, true));
            }
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.9f, 1.0f);
        }
        if (data.getBoolean(TAG_CLONE_EXPLOSIVE)) {
            level.explode(clone, clone.getX(), clone.getY(), clone.getZ(),
                    NarutoConfig.paperbombExplosionRadius, Level.ExplosionInteraction.NONE);
        }
    }

    /** Whether a blast or smoke burst from this clone should spare the given body. */
    public static boolean isCloneAlliedTo(Mob clone, Entity entity) {
        if (entity == clone) {
            return true;
        }
        String ownerId = clone.getPersistentData().getString(TAG_CLONE_OWNER);
        if (ownerId.isEmpty()) {
            return false;
        }
        if (ownerId.equals(entity.getStringUUID())) {
            return true;
        }
        if (entity instanceof Mob other && isMobClone(other)
                && ownerId.equals(other.getPersistentData().getString(TAG_CLONE_OWNER))) {
            return true;
        }
        Mob owner = cloneOwner(clone);
        if (owner == null) {
            return false;
        }
        Player master = playerSideOf(owner);
        if (master == null) {
            return false;
        }
        if (entity == master) {
            return true;
        }
        if (entity instanceof Player otherPlayer) {
            return Friends.isOwnSide(master, otherPlayer);
        }
        if (entity instanceof Mob otherMob) {
            Player otherMaster = playerSideOf(otherMob);
            return otherMaster != null && (otherMaster == master
                    || Friends.isOwnSide(master, otherMaster));
        }
        return false;
    }

    /** Called every tick on a body tagged as a mob's shadow clone. */
    public static void tickMobClone(Mob clone) {
        CompoundTag data = clone.getPersistentData();
        long now = clone.level().getGameTime();
        clone.skipDropExperience();
        if (!(clone.level() instanceof ServerLevel level)) {
            return;
        }
        if (now >= data.getLong(TAG_CLONE_UNTIL) || !clone.isAlive()) {
            releaseMobShadowTarget(clone, level);
            poof(clone);
            clone.discard();
            return;
        }
        MobAuraBroadcast.tick(clone);
        // A clone left to hold a body by its creator stands still and pays the upkeep itself; it
        // still pops with its creator, releasing the hold when it goes.
        if (maintainShadowHold(clone, level, now)) {
            if (clone.tickCount % 10 == 0) {
                Mob ownerMob = cloneOwner(clone);
                if (ownerMob == null || !ownerMob.isAlive()) {
                    releaseMobShadowTarget(clone, level);
                    poof(clone);
                    clone.discard();
                }
            }
            return;
        }
        if (clone.tickCount % 10 == 0) {
            String ownerId = data.getString(TAG_CLONE_OWNER);
            Entity owner = null;
            if (!ownerId.isEmpty()) {
                try {
                    owner = level.getEntity(UUID.fromString(ownerId));
                } catch (IllegalArgumentException ignored) {
                    // A broken tag simply means no owner to mirror the target of.
                }
            }
            // A shadow clone cannot outlive its creator: once the owner is dead, removed or gone,
            // the copy pops with it instead of wandering the world on its own timer.
            if (!(owner instanceof Mob ownerMob) || !ownerMob.isAlive()) {
                releaseMobShadowTarget(clone, level);
                poof(clone);
                clone.discard();
                return;
            }
            mirrorOwnerModes(clone, ownerMob, now);
            // Defending the creator always comes first: whoever just hit the creator is the target.
            LivingEntity ownerThreat = resolveRecordedThreat(clone, ownerMob, now);
            if (ownerThreat != null) {
                if (clone.getTarget() != ownerThreat) {
                    clone.setTarget(ownerThreat);
                }
            } else {
                if (!isValidCloneTarget(clone, clone.getTarget())) {
                    clone.setTarget(null);
                }
                LivingEntity selfThreat = resolveRecordedThreat(clone, clone, now);
                if (selfThreat != null && clone.getTarget() == null) {
                    clone.setTarget(selfThreat);
                }
                if (clone.getTarget() == null) {
                    LivingEntity target = ownerMob.getTarget();
                    if (target != null && isValidCloneTarget(clone, target)) {
                        clone.setTarget(target);
                    }
                }
            }
            if (data.getBoolean(TAG_CLONE_CAMELLIA)) {
                tryCloneCamellia(clone, now);
            }
        }
    }

    /**
     * Keeps a boss's shadow copy in the same visible and mechanical modes as the boss. Gates,
     * curse seals, the open eye and Susanoo live in persistent tags and attribute modifiers on the
     * owner; copying only the spawn snapshot left a clone plain whenever the boss entered a mode
     * after the clone appeared.
     */
    private static void mirrorOwnerModes(Mob clone, Mob owner, long now) {
        CompoundTag cloneData = clone.getPersistentData();
        CompoundTag ownerData = owner.getPersistentData();
        int gates = ownerData.getInt(TAG_GATES_LEVEL);
        boolean gatesActive = active(owner, MobStyleGenerator.EIGHT_GATES, now);
        boolean curseOne = active(owner, MobStyleGenerator.CURSE_SEAL_ONE, now);
        boolean curseTwo = active(owner, MobStyleGenerator.CURSE_SEAL_TWO, now);

        mirrorActiveTag(cloneData, ownerData, MobStyleGenerator.EIGHT_GATES, gatesActive);
        mirrorActiveTag(cloneData, ownerData, MobStyleGenerator.CURSE_SEAL_ONE, curseOne);
        mirrorActiveTag(cloneData, ownerData, MobStyleGenerator.CURSE_SEAL_TWO, curseTwo);

        if (gatesActive && gates > 0) {
            applyGateModifiers(clone, gates);
        } else {
            removeModifier(clone, Attributes.ATTACK_DAMAGE, GATES_DAMAGE_ID);
            removeModifier(clone, Attributes.MOVEMENT_SPEED, GATES_SPEED_ID);
        }
        if (curseOne) {
            applyModifier(clone, Attributes.ATTACK_DAMAGE, new AttributeModifier(CURSE_DAMAGE_ID,
                    "narutoaddon:mob_curse_damage", 0.15d, AttributeModifier.Operation.MULTIPLY_BASE));
            clone.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 0, false, false));
            clone.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 0, false, false));
        } else {
            removeModifier(clone, Attributes.ATTACK_DAMAGE, CURSE_DAMAGE_ID);
        }
        if (curseTwo) {
            applyModifier(clone, Attributes.ATTACK_DAMAGE, new AttributeModifier(CURSE_TWO_DAMAGE_ID,
                    "narutoaddon:mob_curse_two_damage", 0.25d, AttributeModifier.Operation.MULTIPLY_BASE));
            clone.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 60, 1, false, false));
            clone.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 1, false, false));
        } else {
            removeModifier(clone, Attributes.ATTACK_DAMAGE, CURSE_TWO_DAMAGE_ID);
        }

        // Eye state follows the owner too (Sharingan / Byakugan / Mangekyo).
        if (eyeOpen(owner, now)) {
            cloneData.putInt(TAG_EYE, ownerData.getInt(TAG_EYE));
            cloneData.putLong(TAG_EYE_OPEN_UNTIL, ownerData.getLong(TAG_EYE_OPEN_UNTIL));
        } else {
            cloneData.remove(TAG_EYE_OPEN_UNTIL);
        }

        // Susanoo is a timed shell as well: copy its window and a thin echo of the shield.
        long susanooUntil = ownerData.getLong(TAG_SUSANOO_UNTIL);
        if (susanooUntil > now) {
            cloneData.putLong(TAG_SUSANOO_UNTIL, susanooUntil);
            if (cloneData.getFloat(TAG_SUSANOO_SHIELD) <= 0.0f) {
                cloneData.putFloat(TAG_SUSANOO_SHIELD, clone.getMaxHealth() * 0.5f);
            }
        } else {
            cloneData.remove(TAG_SUSANOO_UNTIL);
            cloneData.remove(TAG_SUSANOO_SHIELD);
        }
    }

    private static void mirrorActiveTag(CompoundTag cloneData, CompoundTag ownerData,
                                        String move, boolean active) {
        String key = UNTIL_PREFIX + move;
        if (active) {
            cloneData.putLong(key, ownerData.getLong(key));
        } else {
            cloneData.remove(key);
        }
    }

    /** @return the mob that spawned this shadow clone, or null when it is gone. */
    private static Mob cloneOwner(Mob clone) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return null;
        }
        String ownerId = clone.getPersistentData().getString(TAG_CLONE_OWNER);
        if (ownerId.isEmpty()) {
            return null;
        }
        try {
            Entity owner = level.getEntity(UUID.fromString(ownerId));
            return owner instanceof Mob mob ? mob : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * @return the player whose side this mob currently serves - via a player's genjutsu (plain or
     *     Kotoamatsukami), or as a tamed animal - or null for an ordinary free mob.
     */
    private static Player playerSideOf(Mob mob) {
        UUID summonOwnerId = ImpureResurrectionEvents.summonOwner(mob);
        if (summonOwnerId != null) {
            Player summonOwner = mob.level().getPlayerByUUID(summonOwnerId);
            if (summonOwner != null) {
                return summonOwner;
            }
        }
        Player caster = GenjutsuEvents.getCaster(mob);
        if (caster != null) {
            return caster;
        }
        CompoundTag data = mob.getPersistentData();
        long until = data.getLong(com.sekwah.narutoaddon.abilities.jutsus.KotoamatsukamiAbility.UNTIL_TAG);
        if (until > mob.level().getGameTime()) {
            String source = data.getString(com.sekwah.narutoaddon.abilities.jutsus.KotoamatsukamiAbility.SOURCE_TAG);
            try {
                Player player = mob.level().getPlayerByUUID(UUID.fromString(source));
                if (player != null) {
                    return player;
                }
            } catch (IllegalArgumentException ignored) {
                // Broken tag: fall through to the tamed check.
            }
        }
        if (mob instanceof TamableAnimal tame && tame.getOwnerUUID() != null) {
            return mob.level().getPlayerByUUID(tame.getOwnerUUID());
        }
        return null;
    }

    /**
     * Remembers that another mob just hit this body, so its clones can defend it. Only real mobs
     * are recorded: a player attacker is already handled by the normal player-target rules, and
     * clones hitting each other must not start a scuffle.
     */
    public static void recordCloneThreat(LivingEntity victim, Entity attackerEntity, long now) {
        if (!(victim instanceof Mob victimMob) || !(attackerEntity instanceof Mob attacker)
                || attacker == victimMob || isMobClone(attacker)) {
            return;
        }
        CompoundTag data = victimMob.getPersistentData();
        data.putString(TAG_DEFENDER_TARGET, attacker.getStringUUID());
        data.putLong(TAG_DEFENDER_UNTIL, now + 120L);
        for (Mob clone : findClones(victimMob, 48.0d)) {
            if (clone.isAlive() && isValidCloneTarget(clone, attacker)) {
                clone.setTarget(attacker);
            }
        }
    }

    private static boolean isRecordedThreat(Mob subject, LivingEntity candidate, long now) {
        CompoundTag data = subject.getPersistentData();
        if (data.getLong(TAG_DEFENDER_UNTIL) <= now) {
            return false;
        }
        return data.getString(TAG_DEFENDER_TARGET).equals(candidate.getStringUUID());
    }

    /** Resolves the living attacker recorded on {@code subject}, if it is still a valid clone target. */
    private static LivingEntity resolveRecordedThreat(Mob clone, Mob subject, long now) {
        CompoundTag data = subject.getPersistentData();
        if (data.getLong(TAG_DEFENDER_UNTIL) <= now || !(subject.level() instanceof ServerLevel level)) {
            return null;
        }
        String id = data.getString(TAG_DEFENDER_TARGET);
        if (id.isEmpty()) {
            return null;
        }
        try {
            Entity found = level.getEntity(UUID.fromString(id));
            if (found instanceof LivingEntity living && living.isAlive()
                    && isValidCloneTarget(clone, living)) {
                return living;
            }
        } catch (IllegalArgumentException ignored) {
            // Broken tag: nothing to defend against.
        }
        return null;
    }

    /**
     * A clone's valid targets: its players-enemies (except the player controlling its owner and
     * that player's side), and a mob only when that mob is actively attacking the clone or its
     * creator. It never attacks its creator or a mob minding its own business.
     */
    public static boolean isValidCloneTarget(Mob clone, LivingEntity candidate) {
        if (candidate == null || candidate == clone || !candidate.isAlive()) {
            return false;
        }
        String ownerId = clone.getPersistentData().getString(TAG_CLONE_OWNER);
        if (!ownerId.isEmpty() && ownerId.equals(candidate.getStringUUID())) {
            return false;
        }
        if (candidate instanceof Player player) {
            if (player.isCreative() || player.isSpectator()) {
                return false;
            }
            Mob owner = cloneOwner(clone);
            Player ownerMaster = owner == null ? null : playerSideOf(owner);
            if (ownerMaster != null && (ownerMaster.getUUID().equals(player.getUUID())
                    || Friends.isOwnSide(ownerMaster, player))) {
                return false;
            }
            return true;
        }
        if (!(candidate instanceof Mob other) || isMobClone(other)) {
            return false;
        }
        long now = clone.level().getGameTime();
        if (isRecordedThreat(clone, other, now)) {
            return true;
        }
        Mob owner = cloneOwner(clone);
        return owner != null && isRecordedThreat(owner, other, now);
    }

    /** A rare shadow copy knows the Kaguya Camellia Dance: a bone cut that keeps bleeding. */
    private static void tryCloneCamellia(Mob clone, long now) {
        LivingEntity target = clone.getTarget();
        if (target == null || !target.isAlive() || !isValidCloneTarget(clone, target)
                || clone.distanceToSqr(target) > 3.5d * 3.5d
                || !ready(clone, "camellia", now) || !pay(clone, 12.0f)) {
            return;
        }
        setCooldown(clone, "camellia", now, 160);
        target.hurt(clone.damageSources().mobAttack(clone), 4.0f);
        target.getPersistentData().putLong(CamelliaDanceAbility.BLEED_TAG, now + 100L);
        target.getPersistentData().putUUID(CamelliaDanceAbility.BLEED_BY_TAG, clone.getUUID());
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0, false, true));
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CRIT, target.getX(),
                    target.getY() + target.getBbHeight() * 0.6d, target.getZ(),
                    10, 0.25d, 0.3d, 0.25d, 0.03d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8f, 1.4f);
        }
    }

    static void poof(Mob clone) {
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CLOUD, clone.getX(), clone.getY() + clone.getBbHeight() * 0.5d,
                    clone.getZ(), 20, 0.4d, 0.6d, 0.4d, 0.02d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.5f, 1.5f);
        }
    }

    /**
     * Picks the disguise once, when the mob first receives its style, and remembers it. The scan
     * looks for peaceful mobs already living around the spawn point (vanilla or modded) and copies
     * one of their kinds; if none are found it falls back to the local biome: fish in water, a
     * biome creature on land. The player-copy kind stays a player copy.
     */
    private static void prepareHengeDisguise(Mob mob, int kind, boolean knowsHenge) {
        if (!knowsHenge || kind >= 4) {
            return;
        }
        CompoundTag data = mob.getPersistentData();
        if (data.contains(TAG_HENGE_DISGUISE) || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        EntityType<?> chosen = chooseHengeDisguise(mob, level);
        if (chosen == null) {
            return;
        }
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(chosen);
        if (key != null) {
            data.putString(TAG_HENGE_DISGUISE, key.toString());
        }
    }

    private static EntityType<?> cachedHengeType(Mob mob, ServerLevel level) {
        CompoundTag data = mob.getPersistentData();
        String raw = data.getString(TAG_HENGE_DISGUISE);
        if (raw.isEmpty()) {
            // Old saves and mobs whose scan found nothing yet: choose once now and keep it.
            int kind = data.getInt(TAG_HENGE_KIND);
            if (kind < 4) {
                EntityType<?> chosen = chooseHengeDisguise(mob, level);
                if (chosen != null) {
                    ResourceLocation chosenKey = ForgeRegistries.ENTITY_TYPES.getKey(chosen);
                    if (chosenKey != null) {
                        data.putString(TAG_HENGE_DISGUISE, chosenKey.toString());
                        raw = chosenKey.toString();
                    }
                }
            }
        }
        if (raw.isEmpty()) {
            return null;
        }
        ResourceLocation key = ResourceLocation.tryParse(raw);
        EntityType<?> type = key == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(key);
        return canUseHengeType(level, type) ? type : null;
    }

    private static EntityType<?> chooseHengeDisguise(Mob mob, ServerLevel level) {
        List<EntityType<?>> nearby = nearbyHengeTypes(mob, level);
        if (!nearby.isEmpty()) {
            return nearby.get(mob.getRandom().nextInt(nearby.size()));
        }
        BlockPos pos = mob.blockPosition();
        boolean wet = mob.isInWater()
                || level.getFluidState(pos).is(FluidTags.WATER)
                || level.getFluidState(pos.above()).is(FluidTags.WATER);
        EntityType<?> biomeMob = pickBiomeHengeType(mob, level,
                wet ? MobCategory.WATER_CREATURE : MobCategory.CREATURE);
        if (biomeMob != null) {
            return biomeMob;
        }
        if (wet) {
            EntityType<?>[] fish = {EntityType.COD, EntityType.SALMON,
                    EntityType.TROPICAL_FISH, EntityType.PUFFERFISH};
            return fish[mob.getRandom().nextInt(fish.length)];
        }
        return null;
    }

    private static List<EntityType<?>> nearbyHengeTypes(Mob mob, ServerLevel level) {
        double radius = HENGE_SCAN_RADIUS;
        AABB box = new AABB(mob.getX() - radius, mob.getY() - radius, mob.getZ() - radius,
                mob.getX() + radius, mob.getY() + radius, mob.getZ() + radius);
        LinkedHashSet<EntityType<?>> types = new LinkedHashSet<>();
        for (Mob candidate : level.getEntitiesOfClass(Mob.class, box,
                candidate -> candidate != mob && isPeacefulHengeCandidate(candidate))) {
            types.add(candidate.getType());
        }
        List<EntityType<?>> valid = new ArrayList<>();
        for (EntityType<?> type : types) {
            if (canUseHengeType(level, type)) {
                valid.add(type);
            }
        }
        return valid;
    }

    private static boolean isPeacefulHengeCandidate(Mob candidate) {
        if (!candidate.isAlive() || candidate.isRemoved() || candidate instanceof Enemy
                || candidate.getType().getCategory() == MobCategory.MONSTER) {
            return false;
        }
        if (isMobClone(candidate) || isHengeDisguise(candidate) || isExcludedMob(candidate)
                || isContractTarget(candidate) || isBossBody(candidate)) {
            return false;
        }
        return true;
    }

    private static EntityType<?> pickBiomeHengeType(Mob mob, ServerLevel level, MobCategory category) {
        List<MobSpawnSettings.SpawnerData> entries = level.getBiome(mob.blockPosition()).value()
                .getMobSettings().getMobs(category).unwrap();
        List<MobSpawnSettings.SpawnerData> valid = new ArrayList<>();
        int total = 0;
        for (MobSpawnSettings.SpawnerData entry : entries) {
            if (canUseHengeType(level, entry.type)) {
                valid.add(entry);
                total += Math.max(1, entry.getWeight().asInt());
            }
        }
        if (valid.isEmpty() || total <= 0) {
            return null;
        }
        int roll = mob.getRandom().nextInt(total);
        for (MobSpawnSettings.SpawnerData entry : valid) {
            roll -= Math.max(1, entry.getWeight().asInt());
            if (roll < 0) {
                return entry.type;
            }
        }
        return valid.get(0).type;
    }

    private static boolean canUseHengeType(ServerLevel level, EntityType<?> type) {
        if (type == null || type.getCategory() == MobCategory.MONSTER) {
            return false;
        }
        Entity probe = type.create(level);
        return probe instanceof Mob mob && !(mob instanceof Enemy)
                && mob.getType().getCategory() != MobCategory.MONSTER;
    }

    /**
     * Picks the face for a player-copy henge. Copying the player it is fighting gives the disguise
     * away on sight, so another online player is preferred; the target is used only when nobody
     * else is around to copy.
     */
    private static Player pickHengePlayer(Mob mob, ServerLevel level, Player target) {
        List<Player> sameLevel = new ArrayList<>();
        List<Player> elsewhere = new ArrayList<>();
        for (Player online : level.getServer().getPlayerList().getPlayers()) {
            if (online == target || !online.isAlive() || online.isSpectator()) {
                continue;
            }
            if (online.level() == level) {
                sameLevel.add(online);
            } else {
                elsewhere.add(online);
            }
        }
        List<Player> pool = !sameLevel.isEmpty() ? sameLevel : elsewhere;
        if (pool.isEmpty()) {
            return target;
        }
        return pool.get(mob.getRandom().nextInt(pool.size()));
    }

    /** Turns a mob into a harmless-looking animal that still walks up and hits its target. */
    public static boolean startHenge(Mob mob, ServerLevel level, long now) {
        if (isHengeDisguise(mob) || isActiveRaidRaider(mob)) {
            return false;
        }
        Player copiedPlayer = mob.getPersistentData().getInt(TAG_HENGE_KIND) >= 4
                && mob.getTarget() instanceof Player player ? pickHengePlayer(mob, level, player) : null;
        EntityType<?> disguiseType;
        if (copiedPlayer != null) {
            // A villager body has a player-like hitbox; the client draws the copied skin over it.
            disguiseType = EntityType.VILLAGER;
        } else {
            disguiseType = cachedHengeType(mob, level);
            if (disguiseType == null) {
                disguiseType = switch (mob.getPersistentData().getInt(TAG_HENGE_KIND)) {
                    case 1 -> EntityType.COW;
                    case 2 -> EntityType.SHEEP;
                    case 3 -> EntityType.CHICKEN;
                    default -> EntityType.PIG;
                };
            }
        }
        CompoundTag saved = new CompoundTag();
        mob.saveWithoutId(saved);
        String typeKey = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType()).toString();
        saved.putString("id", typeKey);
        Entity created = disguiseType.create(level);
        if (!(created instanceof Mob disguise)) {
            return false;
        }
        disguise.moveTo(mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), mob.getXRot());
        disguise.setYHeadRot(mob.getYHeadRot());
        disguise.setUUID(UUID.randomUUID());
        if (disguise instanceof PathfinderMob pathfinder) {
            // Animal and villager disguises have no ATTACK_DAMAGE attribute; carry the original
            // mob's hit over so the disguise can still strike without vanilla doHurtTarget crashing.
            AttributeInstance originalAttack = mob.getAttribute(Attributes.ATTACK_DAMAGE);
            float attackDamage = originalAttack != null && originalAttack.getValue() > 0.0d
                    ? (float) originalAttack.getValue()
                    : HENGE_FALLBACK_DAMAGE;
            pathfinder.goalSelector.addGoal(2,
                    new SafeMeleeAttackGoal(pathfinder, 1.0d, false, attackDamage));
            pathfinder.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(pathfinder, Player.class, true));
        }
        CompoundTag data = disguise.getPersistentData();
        String originalName = mob.hasCustomName() && mob.getCustomName() != null
                ? mob.getCustomName().getString() : "";
        data.putBoolean(TAG_HENGE, true);
        data.putString(TAG_HENGE_TYPE, typeKey);
        data.putString(TAG_HENGE_NAME, originalName);
        data.put(TAG_HENGE_NBT, saved.copy());
        data.putFloat(TAG_HENGE_HP, mob.getHealth());
        data.putLong(TAG_HENGE_UNTIL, now + HENGE_DURATION);
        EnemyChakra.copyState(mob, disguise);
        disguise.setTarget(copiedPlayer);
        if (copiedPlayer != null) {
            String copiedName = copiedPlayer.getGameProfile().getName();
            data.putString(TAG_HENGE_PLAYER_UUID, copiedPlayer.getUUID().toString());
            data.putString(TAG_HENGE_PLAYER_NAME, copiedName);
            // The nickname above the head is the copied player's, exactly like their own tag.
            disguise.setCustomName(Component.literal(copiedName));
            disguise.setCustomNameVisible(true);
        }
        if (!level.addFreshEntity(disguise)) {
            return false;
        }
        BountyEvents.retargetSpawnedContract(mob, disguise);
        String copiedUuid = copiedPlayer == null ? "" : copiedPlayer.getUUID().toString();
        String copiedName = copiedPlayer == null ? "" : copiedPlayer.getGameProfile().getName();
        PacketHandler.sentToTracking(new ClientboundHengePacket(disguise.getId(),
                copiedUuid, "", copiedName, typeKey, originalName), disguise);
        level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5d,
                mob.getZ(), 20, 0.4d, 0.6d, 0.4d, 0.02d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 1.3f);
        mob.discard();
        return true;
    }

    /** Drops a henge disguise and puts the original mob back, with the pool and health it had. */
    public static Mob restoreFromHenge(Mob disguise, ServerLevel level) {
        CompoundTag data = disguise.getPersistentData();
        if (!data.getBoolean(TAG_HENGE)) {
            return null;
        }
        String typeKey = data.getString(TAG_HENGE_TYPE);
        ResourceLocation key = ResourceLocation.tryParse(typeKey);
        EntityType<?> type = key == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(key);
        if (type == null) {
            clearHengeDisguise(disguise);
            disguise.discard();
            return null;
        }
        CompoundTag saved = data.getCompound(TAG_HENGE_NBT).copy();
        saved.putString("id", typeKey);
        Entity loaded = EntityType.loadEntityRecursive(saved, level, e -> e);
        if (!(loaded instanceof Mob restored)) {
            clearHengeDisguise(disguise);
            disguise.discard();
            return null;
        }
        restored.moveTo(disguise.getX(), disguise.getY(), disguise.getZ(),
                disguise.getYRot(), disguise.getXRot());
        restored.setUUID(UUID.randomUUID());
        EnemyChakra.copyState(disguise, restored);
        GenjutsuEvents.copyState(disguise, restored);
        float hp = data.getFloat(TAG_HENGE_HP);
        LivingEntity target = disguise.getTarget();
        level.addFreshEntity(restored);
        BountyEvents.retargetSpawnedContract(restored, restored);
        restored.setHealth(Math.max(1.0f, Math.min(hp, restored.getMaxHealth())));
        if (target instanceof Player player && player.isAlive()) {
            restored.setTarget(player);
        }
        clearHengeDisguise(disguise);
        level.sendParticles(ParticleTypes.CLOUD, disguise.getX(), disguise.getY() + disguise.getBbHeight() * 0.5d,
                disguise.getZ(), 20, 0.4d, 0.6d, 0.4d, 0.02d);
        level.playSound(null, disguise.getX(), disguise.getY(), disguise.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.6f, 1.1f);
        disguise.discard();
        return restored;
    }

    /** Tells every viewer that this body is no longer disguised, for both the face and true identity. */
    private static void clearHengeDisguise(Mob disguise) {
        PacketHandler.sentToTracking(new ClientboundHengePacket(disguise.getId(), "", "", "", "", ""),
                disguise);
    }

    /** Called every tick on a henge disguise: drops it when its time runs out or a creeper closes in. */
    public static void tickHenge(Mob disguise) {
        if (!(disguise.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = disguise.getPersistentData();
        String typeKey = data.getString(TAG_HENGE_TYPE);
        // Re-send the disguise identity while it lasts: the first packet can race the spawn packet
        // on a newly added disguise entity, and a viewer that missed it could never reveal the mob.
        if (disguise.tickCount % 10 == 0) {
            PacketHandler.sentToTracking(new ClientboundHengePacket(disguise.getId(),
                    data.getString(TAG_HENGE_PLAYER_UUID), "",
                    data.getString(TAG_HENGE_PLAYER_NAME), typeKey,
                    data.getString(TAG_HENGE_NAME)), disguise);
        }
        // A creeper's disguise is a stalking trick: it walks up as a harmless animal, and the
        // moment it is close enough to blow it drops the face and becomes a creeper again BEFORE
        // the fuse starts, so the player sees the real threat and has the vanilla fuse window to
        // step away.
        boolean creeper = typeKey.endsWith(":creeper") || typeKey.equals("creeper");
        if (creeper) {
            LivingEntity target = disguise.getTarget();
            if (target != null && target.isAlive()
                    && disguise.distanceToSqr(target) <= 4.5d * 4.5d) {
                restoreFromHenge(disguise, level);
                return;
            }
        }
        if (level.getGameTime() >= data.getLong(TAG_HENGE_UNTIL)) {
            restoreFromHenge(disguise, level);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Attribute helpers
    // ---------------------------------------------------------------------------------------------

    private static void applyModifier(Mob mob, Attribute attribute, AttributeModifier modifier) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(modifier.getId());
        if (existing != null) {
            if (existing.getAmount() == modifier.getAmount()) {
                return;
            }
            instance.removeModifier(modifier.getId());
        }
        instance.addTransientModifier(modifier);
    }

    private static void removeModifier(Mob mob, Attribute attribute, UUID id) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance != null && instance.getModifier(id) != null) {
            instance.removeModifier(id);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Reactions: Sharingan defence, Suggestion, Izanagi, Koto/Tsukuyomi upkeep
    // ---------------------------------------------------------------------------------------------

    /** Sharingan prediction (first hit every 5s) and adaptation (repeat hits from one attacker). */
    public static float sharinganDamageFactor(Mob mob, LivingEntity attacker,
                                              net.minecraftforge.event.entity.living.LivingHurtEvent event,
                                              long now) {
        if (!eyeOpen(mob, now) || !isSharinganEye(mob)) {
            return 1.0f;
        }
        float factor = 1.0f;
        CompoundTag data = mob.getPersistentData();
        if (data.getLong(TAG_SHARINGAN_READ_UNTIL) <= now) {
            factor *= 0.72f;
            data.putLong(TAG_SHARINGAN_READ_UNTIL, now + 100L);
            if (attacker != null && attacker.isAlive() && attacker.distanceToSqr(mob) <= 16.0d) {
                attacker.hurt(mob.damageSources().mobAttack(mob), 3.0f);
            }
            if (mob.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CRIT, mob.getX(),
                        mob.getY() + mob.getBbHeight() * 0.7d, mob.getZ(),
                        10, 0.4d, 0.4d, 0.4d, 0.03d);
            }
        }
        if (attacker != null) {
            String key = TAG_ADAPT_PREFIX + attacker.getUUID();
            long last = data.getLong(key + "_tick");
            int stacks = data.getInt(key + "_stacks");
            stacks = (now - last <= 40L) ? Math.min(5, stacks + 1) : 1;
            data.putInt(key + "_stacks", stacks);
            data.putLong(key + "_tick", now);
            factor *= 1.0f - 0.03f * stacks;
        }
        return Math.max(0.5f, factor);
    }

    /** Suggestion: when struck, a Sharingan mob buys a moment by distracting the attacker. */
    public static boolean trySuggestion(Mob victim, LivingEntity attacker, long now) {
        if (!eyeOpen(victim, now) || !isSharinganEye(victim)
                || !hasMove(victim, MobStyleGenerator.SUGGESTION)
                || !ready(victim, MobStyleGenerator.SUGGESTION, now)
                || attacker == null || attacker == victim || !attacker.isAlive()
                || (attacker instanceof Player player && !mayIllude(player))
                || !pay(victim, 10.0f)) {
            return false;
        }
        if (attacker instanceof Mob other) {
            other.setTarget(null);
        } else if (attacker instanceof Player player) {
            markMental(player, now);
            if (GenjutsuEvents.playerFallsForIllusion(player)) {
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, false, true));
            }
        }
        setCooldown(victim, MobStyleGenerator.SUGGESTION, now, SUGGESTION_CD);
        if (victim.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.WITCH, attacker.getX(),
                    attacker.getY() + attacker.getBbHeight() * 0.8d, attacker.getZ(),
                    12, 0.4d, 0.5d, 0.4d, 0.02d);
        }
        return true;
    }

    /** Izanagi: a Mangekyo mob spends 60 chakra to rewrite a lethal blow, then goes blind for a minute. */
    public static boolean tryIzanagiSave(Mob mob, net.minecraftforge.event.entity.living.LivingDamageEvent event,
                                         long now) {
        if (!isMangekyoEye(mob) || !eyeOpen(mob, now)
                || !hasMove(mob, MobStyleGenerator.IZANAGI)
                || !ready(mob, MobStyleGenerator.IZANAGI, now)
                || event.getAmount() < mob.getHealth()
                || !pay(mob, 60.0f)) {
            return false;
        }
        CompoundTag data = mob.getPersistentData();
        event.setCanceled(true);
        mob.setHealth(Math.max(1.0f, mob.getMaxHealth() * 0.2f));
        BossSaveCleanse.cleanseBoss(mob);
        mob.invulnerableTime = 20;
        data.remove(TAG_EYE_OPEN_UNTIL);
        data.putLong(TAG_EYE_CD_UNTIL, now + 1200L);
        setCooldown(mob, MobStyleGenerator.IZANAGI, now, 1200);
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                    mob.getY() + mob.getBbHeight() * 0.6d, mob.getZ(),
                    40, 0.6d, 0.8d, 0.6d, 0.05d);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.9f, 0.5f);
        }
        return true;
    }

    /**
     * Dynamic part of the archetype traits on the receiving end. Returns true when the blow was
     * avoided outright (the Trickster dodge).
     */
    public static boolean onTraitHurt(Mob victim, LivingEntity attacker,
                                      net.minecraftforge.event.entity.living.LivingHurtEvent event,
                                      long now) {
        float amount = event.getAmount();
        if (hasTrait(victim, "swordsman") && attacker != null
                && BladePower.isSword(victim.getMainHandItem())
                && victim.getRandom().nextFloat() < 0.20f) {
            event.setAmount(amount * 0.5f);
            if (victim.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CRIT, victim.getX(),
                        victim.getY() + victim.getBbHeight() * 0.6d, victim.getZ(),
                        8, 0.2d, 0.2d, 0.2d, 0.03d);
            }
        }
        if (hasTrait(victim, "guardian")) {
            event.setAmount(event.getAmount() * 0.85f);
        }
        if (hasTrait(victim, "tank")) {
            event.setAmount(event.getAmount() * 0.82f);
        }
        if (hasTrait(victim, "elementalist")) {
            var source = event.getSource();
            if (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
                event.setAmount(event.getAmount() * 0.5f);
            } else if (source.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) {
                event.setCanceled(true);
                return true;
            } else if (source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) {
                event.setAmount(event.getAmount() * 0.85f);
            }
        }
        if (hasTrait(victim, "bomber")
                && event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) {
            event.setAmount(event.getAmount() * 0.7f);
        }
        if (hasTrait(victim, "trickster") && victim.getRandom().nextFloat() < 0.15f) {
            event.setCanceled(true);
            if (victim.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CLOUD, victim.getX(),
                        victim.getY() + victim.getBbHeight() * 0.5d, victim.getZ(),
                        10, 0.3d, 0.4d, 0.3d, 0.02d);
            }
            return true;
        }
        if (hasTrait(victim, "duelist") && attacker != null && attacker.isAlive()
                && victim.getRandom().nextFloat() < 0.25f) {
            attacker.hurt(victim.damageSources().mobAttack(victim), 2.0f);
        }
        return false;
    }

    /** Per-tick upkeep of effects mobs put on each other (Tsukuyomi stun, Kotoamatsukami control). */
    public static void tickVictimEffects(Mob victim) {
        if (victim.level().isClientSide || !(victim.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        CompoundTag data = victim.getPersistentData();
        long tsukuyomi = data.getLong("narutoaddon:mob_tsukuyomi_until");
        if (tsukuyomi > 0L && now >= tsukuyomi) {
            data.remove("narutoaddon:mob_tsukuyomi_until");
            victim.setNoAi(false);
        }
        long koto = data.getLong(TAG_KOTO_UNTIL);
        if (koto > 0L) {
            if (now >= koto) {
                data.remove(TAG_KOTO_UNTIL);
                data.remove(TAG_KOTO_SOURCE);
            } else if (victim.tickCount % 10 == 0) {
                String source = data.getString(TAG_KOTO_SOURCE);
                Mob best = null;
                double bestDistance = Double.MAX_VALUE;
                for (Mob other : level.getEntitiesOfClass(Mob.class,
                        victim.getBoundingBox().inflate(16.0d))) {
                    if (other == victim || !other.isAlive() || other.getStringUUID().equals(source)
                            || isMobClone(other)) {
                        continue;
                    }
                    double distance = other.distanceToSqr(victim);
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = other;
                    }
                }
                if (best != null) {
                    victim.setTarget(best);
                }
            }
        }
    }

    /** Human-readable dump for debugging; not shown to players. */
    public static String describe(Mob mob) {
        return String.format(Locale.ROOT, "archetype=%d moves=%s gates=%d clones=%d",
                mob.getPersistentData().getInt(TAG_ARCHETYPE),
                mob.getPersistentData().getString(TAG_MOVES),
                mob.getPersistentData().getInt(TAG_GATES_LEVEL),
                mob.getPersistentData().getInt(TAG_CLONE_COUNT));
    }
}
