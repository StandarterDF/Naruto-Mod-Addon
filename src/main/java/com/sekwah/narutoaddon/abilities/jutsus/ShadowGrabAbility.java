package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.sounds.NarutoSounds;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Shadow Imitation: the caster's shadow runs out to a body and holds it still.
 *
 * <p>It is a held technique, not a strike. While the seal is kept and the caster stands still, the
 * looked-at creature is rooted where it stands: its own goals are switched off, its legs are heavy,
 * and it cannot turn on the caster. The price grows with how much stronger the body being held is
 * than the caster - a chicken costs almost nothing, an equal costs a steady trickle, and a brute
 * many times the caster's own size is what empties a pool - so the technique is a question of
 * whether the caster can afford to keep the thing they caught.</p>
 *
 * <p>The hold is a mark on the victim, refreshed every tick. {@code ShadowGrabEvents} gives the body
 * its own mind back when the mark expires, which is what keeps a stopped server or a caster who
 * logged out from leaving a mob frozen forever.</p>
 *
 * <p>Releasing the hold opens a short handoff window (one second at no mastery, two at full). A tap
 * of Substitution inside that window leaves a shadow clone holder in the caster's place, keeps the
 * target bound, and blinks the caster a few blocks away. The clone needs the basic Shadow Clone
 * technique learned and spends chakra copied from the caster at the moment of the handoff.</p>
 */
public class ShadowGrabAbility extends Ability implements Ability.Channeled {

    private static final org.slf4j.Logger LOGGER =
            org.slf4j.LoggerFactory.getLogger("narutoaddon");

    /** A shadow moving across the ground is quiet; the strain is in the caster, not the air. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "shadow_grab");

    private static final ResourceLocation SHADOW_CLONE_ID = new ResourceLocation("narutoaddon", "shadow_clone");

    /** Game time until which the victim is held. Refreshed every active tick. */
    public static final String UNTIL_TAG = "narutomod:shadow_grab_until";

    /** UUID of the caster holding the shadow. */
    public static final String SOURCE_TAG = "narutomod:shadow_grab_source";

    /** The body the player is currently holding (set while channelling). */
    public static final String TARGET_TAG = "narutoaddon:shadow_grab_target";

    /** Game time until which the release handoff window stays open. */
    public static final String WINDOW_TAG = "narutoaddon:shadow_grab_window";

    /** UUID of the body held during the release handoff window. */
    public static final String WINDOW_TARGET_TAG = "narutoaddon:shadow_grab_window_target";

    /** Game time until which the next handoff is on cooldown. */
    public static final String HANDOFF_CD_TAG = "narutoaddon:shadow_grab_handoff_cd";

    /** Anchor tags that keep a held player in place. */
    public static final String ANCHOR_X_TAG = "narutoaddon:shadow_grab_ax";
    public static final String ANCHOR_Y_TAG = "narutoaddon:shadow_grab_ay";
    public static final String ANCHOR_Z_TAG = "narutoaddon:shadow_grab_az";
    public static final String ANCHOR_DIM_TAG = "narutoaddon:shadow_grab_adim";

    /** Marks a clone left behind by a shadow-grab handoff. */
    public static final String HOLDER_TAG = "narutoaddon:shadow_holder";

    /** UUID of the body a holder clone keeps bound. */
    public static final String HOLDER_TARGET_TAG = "narutoaddon:shadow_holder_target";

    /** The caster's maximum health at handoff, used to price the clone's upkeep fairly. */
    public static final String HOLDER_OWNER_HEALTH_TAG = "narutoaddon:shadow_holder_owner_health";

    /** How far the shadow can reach. */
    public static final double RANGE = 16.0d;

    /** Chakra paid to open the hold; the upkeep then scales with the victim's health relative to the caster's. */
    private static final float OPEN_COST = 15.0f;

    /**
     * Upkeep per tick: a small base plus a share for every multiple of the caster's own maximum health
     * the victim carries. A body of the same size as the caster is cheap to hold; a brute three times
     * the caster's size costs a few points a tick; a boss of twenty times the caster's health hits the
     * ceiling. The old formula read the victim's absolute health, so a modpack mob with three hundred
     * health drained a thousand-point pool in seconds no matter how strong the caster was.
     */
    private static final float BASE_UPKEEP = 0.2f;
    private static final float UPKEEP_PER_HEALTH_RATIO = 0.25f;

    /** The comparison stops here: past this many times the caster's health the extra bulk is free. */
    private static final float MAX_HEALTH_RATIO = 20.0f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** How far ahead the mark is kept. */
    public static final int MARK_GRACE = 5;

    /** A stunned body is also slowed so the pose reads as a hold rather than a frozen mob. */
    private static final int SLOW_AMPLIFIER = 6;
    private static final int SLOW_TICKS = 15;

    /** Handoff window and cooldown bounds: 1 s -> 2 s window, 10 s -> 5 s cooldown by mastery. */
    private static final int WINDOW_MIN_TICKS = 20;
    private static final int WINDOW_MAX_TICKS = 40;
    private static final int HANDOFF_CD_MIN_TICKS = 100;
    private static final int HANDOFF_CD_MAX_TICKS = 200;

    /** How far the Substitution tap blinks the caster on a successful handoff. */
    private static final double HANDOFF_BLINK_RADIUS = 3.0d;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }


    /** A tap has nothing to hold: the seal has to be kept. */
    @Override
    public boolean canActivateBelowMinCharge() {
        return false;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        LivingEntity target = findTarget(player);
        if (target == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.shadow_grab.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float base = chargeAmount == 0 ? OPEN_COST : upkeepFor(target, player.getMaxHealth());
        float cost = this.masteryCost(ninjaData, base);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    /**
     * @return chakra per tick the hold costs: the base plus the victim's health measured against the
     *         caster's own, so a strength difference is what the price reflects rather than the raw
     *         health bar of the target
     */
    public static float upkeepFor(LivingEntity target, float casterMaxHealth) {
        float ratio = Mth.clamp(target.getMaxHealth() / Math.max(1.0f, casterMaxHealth),
                0.0f, MAX_HEALTH_RATIO);
        return BASE_UPKEEP + UPKEEP_PER_HEALTH_RATIO * ratio;
    }

    private static float mastery(INinjaData ninjaData) {
        return Mastery.level(ninjaData, ID);
    }

    private static int windowTicks(INinjaData ninjaData) {
        float m = Mth.clamp(mastery(ninjaData), 0.0f, 1.0f);
        return Math.round(WINDOW_MIN_TICKS + (WINDOW_MAX_TICKS - WINDOW_MIN_TICKS) * m);
    }

    private static int handoffCooldownTicks(INinjaData ninjaData) {
        float m = Mth.clamp(mastery(ninjaData), 0.0f, 1.0f);
        return Math.round(HANDOFF_CD_MAX_TICKS - (HANDOFF_CD_MAX_TICKS - HANDOFF_CD_MIN_TICKS) * m);
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        LivingEntity target = findTarget(player);
        if (target == null) {
            return;
        }
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        player.getPersistentData().putString(TARGET_TAG, target.getStringUUID());
        applyHold(target, player.getUUID(), level);
        drawShadow(level, player.position(), target.position());
        if (player.tickCount % 10 == 0) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 0.35f, 0.7f);
        }
    }

    /**
     * Stamps the hold on the victim. Mobs lose their AI; players are pinned to an anchor by the
     * common mixin until the mark runs out or is cleared.
     */
    public static void applyHold(LivingEntity target, UUID source, ServerLevel level) {
        CompoundTag data = target.getPersistentData();
        data.putLong(UNTIL_TAG, level.getGameTime() + MARK_GRACE);
        data.putString(SOURCE_TAG, source.toString());
        if (target instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setTarget(null);
        }
        if (target instanceof Player) {
            ensureAnchor(target, level);
            target.setDeltaMovement(Vec3.ZERO);
            target.hurtMarked = true;
        }
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOW_TICKS,
                SLOW_AMPLIFIER, false, false));
    }

    private static void ensureAnchor(LivingEntity target, ServerLevel level) {
        CompoundTag data = target.getPersistentData();
        String dimension = level.dimension().location().toString();
        if (data.contains(ANCHOR_X_TAG) && data.contains(ANCHOR_DIM_TAG)
                && dimension.equals(data.getString(ANCHOR_DIM_TAG))) {
            return;
        }
        data.putDouble(ANCHOR_X_TAG, target.getX());
        data.putDouble(ANCHOR_Y_TAG, target.getY());
        data.putDouble(ANCHOR_Z_TAG, target.getZ());
        data.putString(ANCHOR_DIM_TAG, dimension);
    }

    /** Gives the body its own mind back and clears every persistent part of the hold. */
    public static void releaseHold(LivingEntity target, ServerLevel level) {
        CompoundTag data = target.getPersistentData();
        data.remove(UNTIL_TAG);
        data.remove(SOURCE_TAG);
        data.remove(ANCHOR_X_TAG);
        data.remove(ANCHOR_Y_TAG);
        data.remove(ANCHOR_Z_TAG);
        data.remove(ANCHOR_DIM_TAG);
        if (target instanceof Mob mob) {
            // A holder clone is kept inert by its own tick; releasing it as a victim must not
            // wake its combat goals up.
            if (target instanceof ShadowCloneEntity clone && clone.isShadowHolder()) {
                mob.setNoAi(true);
            } else {
                mob.setNoAi(false);
            }
        }
    }

    /** Breaks any shadow-grab hold on this body, e.g. when the victim substitutes out. */
    public static void breakHoldOn(LivingEntity target) {
        if (target.level().isClientSide) {
            return;
        }
        CompoundTag data = target.getPersistentData();
        data.remove(UNTIL_TAG);
        data.remove(SOURCE_TAG);
        data.remove(ANCHOR_X_TAG);
        data.remove(ANCHOR_Y_TAG);
        data.remove(ANCHOR_Z_TAG);
        data.remove(ANCHOR_DIM_TAG);
        if (target instanceof Mob mob) {
            if (!(target instanceof ShadowCloneEntity clone && clone.isShadowHolder())) {
                mob.setNoAi(false);
            }
        }
    }

    /** The shadow on the ground between the two bodies, so the hold is visible from either side. */
    public static void drawShadow(ServerLevel level, Vec3 from, Vec3 to) {
        int points = 12;
        for (int i = 1; i <= points; i++) {
            Vec3 at = from.add(to.subtract(from).scale(i / (double) (points + 1)));
            level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.05d, at.z,
                    1, 0.05d, 0.0d, 0.05d, 0.0d);
        }
    }

    /** The looked-at living body, if it is alive and not on the caster's side. */
    private static LivingEntity findTarget(Player player) {
        Entity picked = Targeting.softTarget(player, RANGE,
                e -> e instanceof Mob || e instanceof Player);
        if (!(picked instanceof LivingEntity target) || target == player
                || !target.isAlive() || target.isSpectator() || target.isRemoved()) {
            return null;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return null;
        }
        if (Friends.isOwnSide(player, target)) {
            return null;
        }
        return target;
    }

    /**
     * Releasing the seal opens the handoff window when a shadow clone can take over; otherwise, or
     * when the clone or cooldown is missing, every held body gets its own mind back at once.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag pd = player.getPersistentData();
        long now = level.getGameTime();
        String targetId = pd.getString(TARGET_TAG);
        pd.remove(TARGET_TAG);
        LivingEntity target = resolveLiving(level, targetId);
        boolean held = target != null && target.isAlive() && !target.isRemoved()
                && player.getStringUUID().equals(target.getPersistentData().getString(SOURCE_TAG));
        boolean canHandoff = held
                && AbilityUnlocks.isUnlocked(ninjaData, SHADOW_CLONE_ID)
                && now >= pd.getLong(HANDOFF_CD_TAG);
        LOGGER.debug("Shadow grab release: target={} held={} cloneUnlocked={} canHandoff={}",
                targetId, held, AbilityUnlocks.isUnlocked(ninjaData, SHADOW_CLONE_ID), canHandoff);
        if (canHandoff) {
            int ticks = windowTicks(ninjaData);
            pd.putString(WINDOW_TARGET_TAG, target.getStringUUID());
            pd.putLong(WINDOW_TAG, now + ticks);
            applyHold(target, player.getUUID(), level);
            drawShadow(level, player.position(), target.position());
            player.displayClientMessage(Component.translatable("jutsu.shadow_grab.window",
                    String.format(Locale.ROOT, "%.1f", ticks / 20.0f)), true);
        } else {
            releaseAllHeldBy(player, level);
        }
    }

    private static void releaseAllHeldBy(Player player, ServerLevel level) {
        String ownerId = player.getStringUUID();
        List<LivingEntity> held = level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(RANGE * 2.5d),
                e -> ownerId.equals(e.getPersistentData().getString(SOURCE_TAG)));
        for (LivingEntity body : held) {
            releaseHold(body, level);
        }
    }

    /** Keeps the handoff window's target bound and closes the window when it times out. */
    public static void tickPlayerWindow(Player player, ServerLevel level, long now) {
        CompoundTag pd = player.getPersistentData();
        long until = pd.getLong(WINDOW_TAG);
        if (until == 0L) {
            return;
        }
        LivingEntity target = resolveLiving(level, pd.getString(WINDOW_TARGET_TAG));
        if (until <= now || target == null || !target.isAlive() || target.isRemoved()
                || !player.getStringUUID().equals(target.getPersistentData().getString(SOURCE_TAG))) {
            expireWindow(player, level);
            return;
        }
        applyHold(target, player.getUUID(), level);
        drawShadow(level, player.position(), target.position());
        if (now % 10 == 0) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 0.3f, 0.7f);
        }
    }

    private static void expireWindow(Player player, ServerLevel level) {
        CompoundTag pd = player.getPersistentData();
        String targetId = pd.getString(WINDOW_TARGET_TAG);
        pd.remove(WINDOW_TAG);
        pd.remove(WINDOW_TARGET_TAG);
        LivingEntity target = resolveLiving(level, targetId);
        LOGGER.debug("Shadow grab window expired: target={} found={}", targetId, target != null);
        if (target != null && player.getStringUUID().equals(target.getPersistentData().getString(SOURCE_TAG))) {
            releaseHold(target, level);
        }
    }

    /** Whether a Substitution tap right now would be consumed by the handoff. */
    public static boolean isHandoffAvailable(Player player, INinjaData ninjaData) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        CompoundTag pd = player.getPersistentData();
        long now = level.getGameTime();
        long until = pd.getLong(WINDOW_TAG);
        if (until <= now) {
            return false;
        }
        if (!AbilityUnlocks.isUnlocked(ninjaData, SHADOW_CLONE_ID)
                || now < pd.getLong(HANDOFF_CD_TAG)) {
            return false;
        }
        LivingEntity target = resolveLiving(level, pd.getString(WINDOW_TARGET_TAG));
        return target != null && target.isAlive() && !target.isRemoved()
                && player.getStringUUID().equals(target.getPersistentData().getString(SOURCE_TAG));
    }

    /**
     * A tap of Substitution inside the handoff window. Leaves a shadow clone holder on the spot,
     * copies the caster's current chakra into it, transfers the hold and blinks the caster a short
     * way away. Spends no substitution charge.
     *
     * @return true when the tap was consumed by the handoff
     */
    public static boolean tryHandoff(Player player, INinjaData ninjaData) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        CompoundTag pd = player.getPersistentData();
        long now = level.getGameTime();
        long until = pd.getLong(WINDOW_TAG);
        if (until == 0L) {
            return false;
        }
        if (until <= now) {
            expireWindow(player, level);
            return false;
        }
        if (!AbilityUnlocks.isUnlocked(ninjaData, SHADOW_CLONE_ID)
                || now < pd.getLong(HANDOFF_CD_TAG)) {
            return false;
        }
        LivingEntity target = resolveLiving(level, pd.getString(WINDOW_TARGET_TAG));
        if (target == null || !target.isAlive() || target.isRemoved()
                || !player.getStringUUID().equals(target.getPersistentData().getString(SOURCE_TAG))) {
            expireWindow(player, level);
            return false;
        }
        ShadowCloneEntity clone = new ShadowCloneEntity(level, player, 20 * 60 * 60, false, false);
        clone.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        clone.setNoAi(true);
        CompoundTag cd = clone.getPersistentData();
        cd.putBoolean(HOLDER_TAG, true);
        cd.putString(HOLDER_TARGET_TAG, target.getStringUUID());
        float ownerHealth = Math.max(1.0f, player.getMaxHealth());
        cd.putFloat(HOLDER_OWNER_HEALTH_TAG, ownerHealth);
        float chakra = Math.max(0.0f, ninjaData.getChakra());
        // Every holder clone of this caster shares one chakra pool. The first holder is charged
        // from the caster's current chakra; once holders exist, a new one does not add fresh chakra
        // again - it only splits what the existing holders still have, so a second body halves the
        // total holding time and a fifth leaves each with a fifth.
        List<ShadowCloneEntity> siblings = holderClonesOf(player.getUUID(), level);
        float pool = 0.0f;
        for (ShadowCloneEntity sibling : siblings) {
            pool += sibling.getCloneChakra();
        }
        if (siblings.isEmpty()) {
            pool = chakra;
        }
        float share = pool / (siblings.size() + 1);
        LOGGER.debug("Shadow grab handoff pool: casterChakra={} holders={} pool={} share={}",
                chakra, siblings.size(), pool, share);
        cd.putFloat(ShadowCloneEntity.CHAKRA_TAG, share);
        cd.putFloat(ShadowCloneEntity.MAX_CHAKRA_TAG, share);
        cd.putFloat(ShadowCloneEntity.STAMINA_TAG, 0.0f);
        cd.putFloat(ShadowCloneEntity.MAX_STAMINA_TAG, 0.0f);
        clone.setSyncedLifetimeLeft(holderTicksLeft(share, target, ownerHealth));
        if (!level.addFreshEntity(clone)) {
            return false;
        }
        for (ShadowCloneEntity sibling : siblings) {
            CompoundTag sd = sibling.getPersistentData();
            sd.putFloat(ShadowCloneEntity.CHAKRA_TAG, share);
            sd.putFloat(ShadowCloneEntity.MAX_CHAKRA_TAG, share);
            updateHolderTimer(sibling, level, share);
        }

        applyHold(target, clone.getUUID(), level);

        pd.remove(WINDOW_TAG);
        pd.remove(WINDOW_TARGET_TAG);
        pd.remove(TARGET_TAG);
        pd.putLong(HANDOFF_CD_TAG, now + handoffCooldownTicks(ninjaData));

        level.sendParticles(ParticleTypes.CLOUD, player.getX(),
                player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                40, 0.4d, 0.5d, 0.4d, 0.02d);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                NarutoSounds.SHADOW_CLONE_POOF.get(), SoundSource.PLAYERS, 0.8f, 1.0f);
        blinkNear(player, HANDOFF_BLINK_RADIUS);
        return true;
    }

    /** Keeps a handoff holder clone bound to its target; drops the clone when the hold ends. */
    public static void tickHolderClone(ShadowCloneEntity clone, ServerLevel level, long now) {
        if (!clone.isShadowHolder()) {
            return;
        }
        CompoundTag cd = clone.getPersistentData();
        if (!clone.isAlive() || clone.isRemoved()) {
            releaseHolderTarget(clone);
            return;
        }
        LivingEntity target = resolveLiving(level, cd.getString(HOLDER_TARGET_TAG));
        float ownerHealth = Math.max(1.0f, cd.getFloat(HOLDER_OWNER_HEALTH_TAG));
        boolean ok = target != null && target.isAlive() && !target.isRemoved()
                && target.level() == level
                && clone.distanceToSqr(target) <= RANGE * RANGE
                && clone.getStringUUID().equals(target.getPersistentData().getString(SOURCE_TAG))
                && clone.useCloneChakra(upkeepFor(target, ownerHealth));
        if (!ok) {
            releaseHolderTarget(clone);
            clone.discard();
            return;
        }
        applyHold(target, clone.getUUID(), level);
        clone.setNoAi(true);
        clone.getNavigation().stop();
        clone.getLookControl().setLookAt(target, 30.0f, 30.0f);
        // The tag shows how long the chakra still covers the current upkeep, not a fixed lifetime.
        int ticksLeft = holderTicksLeft(clone.getCloneChakra(), target, ownerHealth);
        if (ticksLeft != clone.getLifetimeLeftTicks()) {
            clone.setSyncedLifetimeLeft(ticksLeft);
        }
        drawShadow(level, clone.position(), target.position());
        if (now % 10 == 0) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 0.3f, 0.7f);
        }
    }

    /** Living holder clones owned by this caster in the same level. */
    private static List<ShadowCloneEntity> holderClonesOf(UUID ownerId, ServerLevel level) {
        List<ShadowCloneEntity> found = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof ShadowCloneEntity clone && clone.isAlive() && !clone.isRemoved()
                    && clone.isShadowHolder()
                    && clone.getOwnerUUID().map(ownerId::equals).orElse(false)) {
                found.add(clone);
            }
        }
        return found;
    }

    /** Refreshes a holder clone's synced countdown after its chakra share changed. */
    private static void updateHolderTimer(ShadowCloneEntity holder, ServerLevel level, float chakra) {
        CompoundTag data = holder.getPersistentData();
        LivingEntity target = resolveLiving(level, data.getString(HOLDER_TARGET_TAG));
        if (target == null || !target.isAlive()) {
            return;
        }
        float ownerHealth = Math.max(1.0f, data.getFloat(HOLDER_OWNER_HEALTH_TAG));
        holder.setSyncedLifetimeLeft(holderTicksLeft(chakra, target, ownerHealth));
    }

    /** Ticks the holder's chakra still covers the upkeep of this target at the current rate. */
    private static int holderTicksLeft(float chakra, LivingEntity target, float ownerHealth) {
        float upkeep = upkeepFor(target, ownerHealth);
        if (upkeep <= 0.0f) {
            return Integer.MAX_VALUE;
        }
        return (int) Math.min(Integer.MAX_VALUE, Math.floor(Math.max(0.0f, chakra) / upkeep));
    }

    /**
     * Called when a holder clone pops, dies or loses its hold: the bound body is freed and the
     * clone's remaining chakra is handed out in equal shares to the caster's other holder clones.
     */
    public static void releaseHolderTarget(ShadowCloneEntity clone) {
        if (clone.level().isClientSide || !(clone.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = clone.getPersistentData();
        if (!data.getBoolean(HOLDER_TAG)) {
            return;
        }
        String targetId = data.getString(HOLDER_TARGET_TAG);
        UUID ownerId = clone.getOwnerUUID().orElse(null);
        float leftover = clone.getCloneChakra();
        // Clear the holder mark first so siblings found below never include this clone.
        data.remove(HOLDER_TAG);
        data.remove(HOLDER_TARGET_TAG);
        LivingEntity target = resolveLiving(level, targetId);
        if (target != null && clone.getStringUUID().equals(
                target.getPersistentData().getString(SOURCE_TAG))) {
            releaseHold(target, level);
        }
        if (ownerId == null || leftover <= 0.0f) {
            return;
        }
        List<ShadowCloneEntity> survivors = holderClonesOf(ownerId, level);
        if (survivors.isEmpty()) {
            return;
        }
        float add = leftover / survivors.size();
        for (ShadowCloneEntity survivor : survivors) {
            CompoundTag sd = survivor.getPersistentData();
            float next = survivor.getCloneChakra() + add;
            sd.putFloat(ShadowCloneEntity.CHAKRA_TAG, next);
            sd.putFloat(ShadowCloneEntity.MAX_CHAKRA_TAG,
                    Math.max(survivor.getMaxCloneChakra(), next));
            updateHolderTimer(survivor, level, next);
        }
        LOGGER.debug("Shadow grab holder released: leftover={} survivors={} addedEach={}",
                leftover, survivors.size(), add);
    }

    private static LivingEntity resolveLiving(ServerLevel level, String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        try {
            Entity found = level.getEntity(UUID.fromString(id));
            if (found instanceof LivingEntity living) {
                return living;
            }
        } catch (IllegalArgumentException ignored) {
            // A malformed or vanished id means the body is gone.
        }
        return null;
    }

    /** Blinks the caster to a free spot close to where they stood; leaves them put if none fits. */
    private static void blinkNear(Player player, double radius) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 origin = player.position();
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = player.getRandom().nextDouble() * Math.PI * 2.0d;
            double dist = 1.0d + player.getRandom().nextDouble() * Math.max(0.0d, radius - 1.0d);
            double x = origin.x + Math.cos(angle) * dist;
            double z = origin.z + Math.sin(angle) * dist;
            for (double dy : new double[]{0.0d, 1.0d, -1.0d}) {
                double y = origin.y + dy;
                BlockPos feet = BlockPos.containing(x, y, z);
                if (!level.isLoaded(feet)
                        || !level.getBlockState(feet).isAir()
                        || !level.getBlockState(feet.above()).isAir()
                        || !level.getBlockState(feet.below()).blocksMotion()) {
                    continue;
                }
                Vec3 spot = new Vec3(feet.getX() + 0.5d, feet.getY(), feet.getZ() + 0.5d);
                if (!level.noCollision(player, player.getBoundingBox().move(spot.subtract(origin)))) {
                    continue;
                }
                if (spot.distanceToSqr(origin) > radius * radius + 1.0E-4d) {
                    continue;
                }
                player.teleportTo(spot.x, spot.y, spot.z);
                player.setDeltaMovement(Vec3.ZERO);
                return;
            }
        }
    }

    /** A held technique is credited per tick, not per activation. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }
}
