package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.BleedingBladeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.BoneToolsAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraThreadAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ElementalEdgeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.FlameFistAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ShadowGrabAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.CloneStyleGenerator.Plan;
import com.sekwah.narutoaddon.entity.ai.CloneStyleGenerator.StyleContext;
import com.sekwah.narutoaddon.entity.ai.CloneStyleGenerator.Temperament;
import com.sekwah.narutoaddon.entity.ai.CloneStyleGenerator.Tempo;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.weapons.BoneBladeItem;
import com.sekwah.narutoaddon.item.weapons.BoneMultitoolItem;
import com.sekwah.narutoaddon.util.BladePower;
import com.sekwah.narutoaddon.util.CloneAdaptiveArts;
import com.sekwah.narutoaddon.util.CloneCooldowns;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.util.CloneSelfArts;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Server-side adapter around {@link CloneStyleGenerator}: builds the live context from the caster,
 * the copy, the terrain and the squad, recomputes the adaptive plan periodically and on important
 * events, applies the plan to the copy's role and lets the technique layer run.
 */
public final class CloneTacticalPlanner {

    public static final String TAG_SEED = "narutoaddon:temper_seed";
    public static final String TAG_AFFINITIES = "narutoaddon:temper_affinities";
    public static final String TAG_RISK = "narutoaddon:temper_risk";
    public static final String TAG_PATIENCE = "narutoaddon:temper_patience";
    public static final String TAG_RANGE = "narutoaddon:temper_range";
    public static final String TAG_SIGNATURE = "narutoaddon:temper_signature";
    public static final String TAG_TEMPO = "narutoaddon:plan_tempo";
    public static final String TAG_WEAPON = "narutoaddon:plan_weapon";
    public static final String TAG_STANCES = "narutoaddon:plan_stances";
    public static final String TAG_ACTION = "narutoaddon:plan_action";
    public static final String TAG_UPDATED = "narutoaddon:plan_updated";
    private static final String TAG_LAST_HAND = "narutoaddon:plan_last_hand";

    private static final int REPLAN_INTERVAL = 10;
    private static final float RASENGAN_COST = 50.0f;
    private static final float THREAD_COST = 5.0f;
    private static final float WATER_BULLET_COST = 15.0f;
    private static final float SHADOW_GRAB_COST = 12.0f;

    private CloneTacticalPlanner() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("narutoaddon", path);
    }

    public static void tick(ShadowCloneEntity clone) {
        if (clone == null || clone.level().isClientSide || clone.isWorker()
                || clone.isMeditating() || clone.isIllusion() || clone.isDecoy()) {
            return;
        }
        Player owner = clone.getOwner();
        if (owner == null) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        boolean missingPlan = !tag.contains(TAG_TEMPO);
        String handKey = handKey(clone);
        boolean handChanged = tag.contains(TAG_LAST_HAND)
                && !handKey.equals(tag.getString(TAG_LAST_HAND));
        if (missingPlan || handChanged || clone.tickCount % REPLAN_INTERVAL == 0) {
            String reason = missingPlan ? "init" : handChanged ? "weapon_changed" : "";
            replan(clone, owner, reason);
            tag.putString(TAG_LAST_HAND, handKey);
        }
        CloneAdaptiveArts.tick(clone);
    }

    private static String handKey(ShadowCloneEntity clone) {
        ItemStack main = clone.getMainHandItem();
        if (main.isEmpty()) {
            return "empty";
        }
        return main.getItem().toString() + "/" + main.getCount();
    }

    /** Called once after the copy has been added to the world by a summon. */
    public static void onSpawned(ShadowCloneEntity clone, Player owner) {
        if (clone == null || owner == null || clone.level().isClientSide || clone.isWorker()
                || clone.isMeditating()) {
            return;
        }
        CompoundTag tag = clone.getPersistentData();
        int seed = clone.getRandom().nextInt();
        tag.putInt(TAG_SEED, seed);
        StyleContext ctx = buildContext(clone, owner, seed);
        ctx.seed = seed;
        Counts counts = countSquad(clone, owner);
        ctx.squadSize = counts.squadSize;
        ctx.helpersAlive = counts.helpersAlive;
        // A support roll at spawn requires another fighter to protect.
        ctx.hasOtherFighters = counts.otherFighters > 0;
        Temperament temperament = CloneStyleGenerator.generateTemperament(ctx, seed);
        writeTemperament(clone, temperament);
        boolean forceSupport = CloneStyleGenerator.shouldSpawnSupport(ctx, seed);
        Plan plan = CloneStyleGenerator.plan(ctx, temperament, null, clone.level().getGameTime(),
                forceSupport);
        applyPlan(clone, plan, "spawn" + (forceSupport ? "_support" : ""));
        tag.putString(TAG_LAST_HAND, handKey(clone));
        // Spawn sound signature: a small puff of the style's own particle.
        if (clone.level() instanceof ServerLevel level) {
            level.sendParticles(particleFor(temperament.signature), clone.getX(),
                    clone.getY() + clone.getBbHeight() * 0.5d, clone.getZ(),
                    10, 0.25d, 0.3d, 0.25d, 0.01d);
        }
    }

    private static void replan(ShadowCloneEntity clone, Player owner, String reason) {
        CompoundTag tag = clone.getPersistentData();
        Temperament temperament = readTemperament(clone);
        if (temperament == null) {
            int seed = tag.contains(TAG_SEED) ? tag.getInt(TAG_SEED) : clone.getRandom().nextInt();
            tag.putInt(TAG_SEED, seed);
            StyleContext seedCtx = buildContext(clone, owner, seed);
            seedCtx.seed = seed;
            temperament = CloneStyleGenerator.generateTemperament(seedCtx, seed);
            writeTemperament(clone, temperament);
        }
        StyleContext ctx = buildContext(clone, owner, temperament.seed);
        Counts counts = countSquad(clone, owner);
        ctx.squadSize = counts.squadSize;
        ctx.helpersAlive = counts.helpersAlive;
        ctx.hasOtherFighters = counts.otherFighters > 0;
        Plan previous = readPlan(clone);
        Plan next = CloneStyleGenerator.plan(ctx, temperament, previous, clone.level().getGameTime());
        applyPlan(clone, next, reason);
    }

    private static final class Counts {
        int squadSize;
        int helpersAlive;
        int otherFighters;
    }

    private static Counts countSquad(ShadowCloneEntity self, Player owner) {
        Counts c = new Counts();
        c.squadSize = 1;
        if (!(self.level() instanceof ServerLevel level)) {
            c.otherFighters = 1;
            return c;
        }
        List<ShadowCloneEntity> others = level.getEntitiesOfClass(ShadowCloneEntity.class,
                owner.getBoundingBox().inflate(96.0d),
                other -> other != self && other.isAlive() && other.isOwnedBy(owner)
                        && !other.isWorker() && !other.isMeditating()
                        && !other.isIllusion() && !other.isDecoy()
                        && !com.sekwah.narutoaddon.events.ImpureResurrectionEvents.isSummon(other));
        for (ShadowCloneEntity other : others) {
            c.squadSize++;
            boolean support = Tempo.SUPPORT.name().equalsIgnoreCase(
                    other.getPersistentData().getString(TAG_TEMPO))
                    || other.getCombatRole() == CloneCombatAI.Role.SUPPORT;
            if (support) {
                c.helpersAlive++;
            } else {
                c.otherFighters++;
            }
        }
        return c;
    }

    private static boolean otherHoldsShadowGrab(ShadowCloneEntity self, Player owner) {
        if (!(self.level() instanceof ServerLevel level)) {
            return false;
        }
        List<ShadowCloneEntity> others = level.getEntitiesOfClass(ShadowCloneEntity.class,
                owner.getBoundingBox().inflate(48.0d),
                other -> other != self && other.isAlive() && other.isOwnedBy(owner)
                        && !com.sekwah.narutoaddon.events.ImpureResurrectionEvents.isSummon(other)
                        && other.getPersistentData().getBoolean(CloneAdaptiveArts.TAG_HOLDING_SHADOW));
        return !others.isEmpty();
    }

    private static StyleContext buildContext(ShadowCloneEntity clone, Player owner, int seed) {
        StyleContext c = new StyleContext();
        c.seed = seed;
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null) {
            return c;
        }
        c.unlockedThread = AbilityUnlocks.isUnlocked(data, id("chakra_thread"));
        c.unlockedBoneTools = AbilityUnlocks.isUnlocked(data, BoneToolsAbility.ID);
        c.unlockedCamellia = AbilityUnlocks.isUnlocked(data, CamelliaDanceAbility.ID);
        c.unlockedRasengan = AbilityUnlocks.isUnlocked(data, id("rasengan"));
        c.unlockedFlameFist = AbilityUnlocks.isUnlocked(data, FlameFistAbility.ID);
        c.unlockedWaterHand = AbilityUnlocks.isUnlocked(data, WaterHandAbility.ID);
        c.unlockedElementalEdge = AbilityUnlocks.isUnlocked(data, ElementalEdgeAbility.ID);
        c.unlockedBleedingBlade = AbilityUnlocks.isUnlocked(data, BleedingBladeAbility.ID);
        c.unlockedWaterBullet = AbilityUnlocks.isUnlocked(data, id("water_bullet"));
        c.unlockedShadowGrab = AbilityUnlocks.isUnlocked(data, ShadowGrabAbility.ID);
        c.rasengan75 = c.unlockedRasengan
                && Mastery.level(data, NarutoAbilities.RASENGAN.get()) >= 0.75f;
        String nature = data.getNatureAffinity();
        c.natureSet = nature != null && !nature.isEmpty();
        c.sharingan = SharinganAbility.isActive(data);
        c.byakugan = ByakuganAbility.isActive(data);
        c.rinnegan = RinneganAbility.isActive(data);
        c.sage = data.isSageMode();
        c.kamuiPhase = ToggleState.isActive(data, KamuiPhaseAbility.ID);
        c.lightning = ToggleState.isActive(data, LightningModeAbility.ID);
        c.gateCount = data.getGateCount();

        ItemStack main = clone.getMainHandItem();
        c.hasSword = BladePower.isSword(main);
        c.hasShield = clone.getOffhandItem().getItem() instanceof ShieldItem;
        c.hasRangedWeapon = clone.getRangedWeaponHand() != null && clone.hasUsableRangedWeapon();
        c.holdingBoneTool = main.getItem() instanceof BoneMultitoolItem;
        c.holdingCamellia = main.getItem() instanceof BoneBladeItem;
        c.currentMelee = (float) clone.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float boneMastery = Mastery.level(data, id("bone_tools"));
        int boneTier = Math.max(0, Math.min(4, Math.round(boneMastery * 4.0f)));
        c.boneMelee = 1.0f + BoneMultitoolItem.attackFor(boneTier);
        c.camelliaMelee = 5.0f + CamelliaDanceAbility.bonusDamage(data);
        c.hasStamina = clone.getCloneStamina() > 5.0f;
        c.chibi = clone.isChibi();
        c.hunter = clone.isHunter();

        c.inWater = clone.isInWater() || clone.isUnderWater();
        c.nearFire = clone.isInLava() || clone.isOnFire() || clone.getRemainingFireTicks() > 0;
        c.narrowSpace = !clone.level().getBlockState(clone.blockPosition().above(2)).isAir();
        c.ownerLowHp = owner.getHealth() <= owner.getMaxHealth() * 0.35f;
        c.nearWarden = false;
        if (clone.level() instanceof ServerLevel level) {
            c.nearWarden = !level.getEntitiesOfClass(Warden.class,
                    owner.getBoundingBox().inflate(24.0d), Warden::isAlive).isEmpty()
                    || !level.getEntitiesOfClass(Warden.class,
                    clone.getBoundingBox().inflate(16.0d), Warden::isAlive).isEmpty();
            c.crowd = level.getEntitiesOfClass(LivingEntity.class,
                    clone.getBoundingBox().inflate(5.0d),
                    e -> e != clone && e != owner && e.isAlive() && !e.isSpectator()
                            && !Friends.isOwnSide(owner, e)
                            && !(e instanceof ShadowCloneEntity other
                            && other.isOwnedBy(owner))).size() >= 3;
        }

        LivingEntity target = clone.getTarget();
        c.hasTarget = target != null && target.isAlive();
        long now = clone.level().getGameTime();
        if (c.hasTarget) {
            c.hasTargetAtRange = !clone.isInWater()
                    && clone.distanceToSqr(target) >= 36.0d
                    && clone.distanceToSqr(target) <= 196.0d
                    && clone.hasLineOfSight(target);
            boolean nonPlayer = !(target instanceof Player);
            c.hasNonBossTarget = nonPlayer && target.getMaxHealth() < 250.0f;
            c.hasWeakTarget = nonPlayer && target.getMaxHealth()
                    <= Math.min(60.0f, owner.getMaxHealth() * 1.5f);
            c.hasTarget = true;
        }
        c.threadReady = c.unlockedThread && CloneCooldowns.ready(clone, "thread")
                && CloneCooldowns.squadReady(clone, owner, "thread")
                && CloneSelfArts.canSpend(clone, THREAD_COST + 6.0f);
        c.waterBulletReady = c.unlockedWaterBullet && CloneCooldowns.ready(clone, "water_bullet")
                && CloneCooldowns.squadReady(clone, owner, "water_bullet")
                && CloneSelfArts.canSpend(clone, WATER_BULLET_COST);
        c.shadowGrabReady = c.unlockedShadowGrab
                && CloneCooldowns.ready(clone, "shadow_grab")
                && CloneCooldowns.squadReady(clone, owner, "shadow_grab")
                && CloneSelfArts.canSpend(clone, SHADOW_GRAB_COST)
                && !otherHoldsShadowGrab(clone, owner);
        c.rasenganReady = c.rasengan75
                && CloneCooldowns.ready(clone, "rasengan")
                && CloneCooldowns.squadReady(clone, owner, "rasengan")
                && CloneCooldowns.squadUntil(clone, owner, "rasengan_busy") <= now
                && CloneSelfArts.canSpend(clone, RASENGAN_COST);
        return c;
    }

    private static void applyPlan(ShadowCloneEntity clone, Plan plan, String reason) {
        CompoundTag tag = clone.getPersistentData();
        Plan previous = readPlan(clone);
        String signature = plan.signatureString();
        tag.putString(TAG_TEMPO, plan.tempo.name());
        tag.putString(TAG_WEAPON, plan.weapon);
        tag.putString(TAG_STANCES, String.join(",", plan.stances));
        tag.putString(TAG_ACTION, plan.action);
        tag.putLong(TAG_UPDATED, clone.level().getGameTime());
        CloneCombatAI.Role role = switch (plan.tempo) {
            case BRAWLER -> CloneCombatAI.Role.DUELIST;
            case VANGUARD -> CloneCombatAI.Role.VANGUARD;
            case SKIRMISHER -> CloneCombatAI.Role.SKIRMISHER;
            case HUNTER -> CloneCombatAI.Role.HUNTER;
            case SUPPORT -> CloneCombatAI.Role.SUPPORT;
            case BERSERKER -> CloneCombatAI.Role.VANGUARD;
        };
        clone.setCombatRole(role);
        if (previous == null || !previous.samePlan(plan)) {
            String change = plan.reason.isEmpty() ? reason : plan.reason;
            WorkerTrace.event(clone, "STYLE_PLAN", signature
                    + (change.isEmpty() ? "" : " reason=" + change));
        }
        if (previous == null) {
            WorkerTrace.event(clone, "STYLE_TEMPER", "seed=" + tag.getInt(TAG_SEED)
                    + " affinities=" + tag.getString(TAG_AFFINITIES)
                    + " risk=" + tag.getFloat(TAG_RISK)
                    + " signature=" + tag.getString(TAG_SIGNATURE));
        }
    }

    public static Temperament readTemperament(ShadowCloneEntity clone) {
        CompoundTag tag = clone.getPersistentData();
        if (!tag.contains(TAG_SEED)) {
            return null;
        }
        Temperament t = new Temperament();
        t.seed = tag.getInt(TAG_SEED);
        String aff = tag.getString(TAG_AFFINITIES);
        if (!aff.isEmpty()) {
            for (String part : aff.split(",")) {
                if (!part.isEmpty()) {
                    t.affinities.add(part);
                }
            }
        }
        t.risk = tag.getFloat(TAG_RISK);
        t.patience = tag.getFloat(TAG_PATIENCE);
        t.rangeBias = tag.getFloat(TAG_RANGE);
        t.signature = tag.contains(TAG_SIGNATURE) ? tag.getString(TAG_SIGNATURE) : "CLOUD";
        return t;
    }

    private static void writeTemperament(ShadowCloneEntity clone, Temperament t) {
        CompoundTag tag = clone.getPersistentData();
        tag.putInt(TAG_SEED, t.seed);
        tag.putString(TAG_AFFINITIES, String.join(",", t.affinities));
        tag.putFloat(TAG_RISK, t.risk);
        tag.putFloat(TAG_PATIENCE, t.patience);
        tag.putFloat(TAG_RANGE, t.rangeBias);
        tag.putString(TAG_SIGNATURE, t.signature);
    }

    public static Plan readPlan(ShadowCloneEntity clone) {
        CompoundTag tag = clone.getPersistentData();
        if (!tag.contains(TAG_TEMPO)) {
            return null;
        }
        Plan p = new Plan();
        try {
            p.tempo = Tempo.valueOf(tag.getString(TAG_TEMPO));
        } catch (IllegalArgumentException ignored) {
            p.tempo = Tempo.BRAWLER;
        }
        p.weapon = tag.contains(TAG_WEAPON) ? tag.getString(TAG_WEAPON) : CloneStyleGenerator.W_UNARMED;
        String stances = tag.getString(TAG_STANCES);
        if (!stances.isEmpty()) {
            for (String s : stances.split(",")) {
                if (!s.isEmpty()) {
                    p.stances.add(s);
                }
            }
        }
        p.action = tag.getString(TAG_ACTION);
        return p;
    }

    public static Tempo tempo(ShadowCloneEntity clone) {
        Plan p = readPlan(clone);
        return p == null ? Tempo.BRAWLER : p.tempo;
    }

    public static String weapon(ShadowCloneEntity clone) {
        Plan p = readPlan(clone);
        return p == null ? CloneStyleGenerator.W_UNARMED : p.weapon;
    }

    public static Set<String> desiredStances(ShadowCloneEntity clone) {
        Plan p = readPlan(clone);
        return p == null ? new LinkedHashSet<>() : p.stances;
    }

    public static String action(ShadowCloneEntity clone) {
        Plan p = readPlan(clone);
        return p == null ? "" : p.action;
    }

    private static net.minecraft.core.particles.ParticleOptions particleFor(String signature) {
        return switch (signature.toUpperCase(Locale.ROOT)) {
            case "FLAME" -> ParticleTypes.FLAME;
            case "DRIPPING_WATER" -> ParticleTypes.DRIPPING_WATER;
            case "ASH" -> ParticleTypes.ASH;
            case "SOUL" -> ParticleTypes.SOUL;
            case "ENCHANT" -> ParticleTypes.ENCHANT;
            case "CRIT" -> ParticleTypes.CRIT;
            case "WITCH" -> ParticleTypes.WITCH;
            default -> ParticleTypes.CLOUD;
        };
    }
}
