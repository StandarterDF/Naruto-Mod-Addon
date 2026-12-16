package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;

/**
 * The blade held ready between blows rather than swung.
 *
 * <p>A swordsman who has learned to read a fight does not need to be faster than the arm coming at
 * them, only to have the edge already where that arm will be. While the blade is raised the next
 * blow that lands - a sword, a fist or an arrow - is turned aside on the flat of the blade and
 * answered with a cut of the caster's own; the guard is spent when it meets a blow, and each raise
 * is paid for out of stamina.
 * The blade has to be in the hand for any of it: sheath the sword and the guard is gone.</p>
 *
 * <p>An arrow can be knocked out of the air but cannot be cut back, so a parried projectile only
 * costs the parry and its shooter nothing. The rolls and the counter-blow live in
 * {@code KenjutsuTaijutsuEvents}, because a technique cannot see a blow that is about to land; all
 * this class does is hold the guard mark the hit hook reads.</p>
 *
 * <p>The guard is raised with the right mouse button while one of the mod's swords is in hand. The
 * node on the tree teaches the move; there is no combo to remember and no row to click in the jutsu
 * menu.</p>
 */
public class ParryAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A guard is held, not announced: the clash itself is what is heard. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "blade_parry");

    /** The mark the hit hook reads: the next blow met by the raised blade. */
    public static final String UNTIL_TAG = "narutomod:blade_parry_until";

    /** Game time before which the blade cannot be raised again. */
    public static final String READY_TAG = "narutomod:blade_parry_ready";

    /** How long the blade stays ready after the right-click, in ticks. */
    private static final int GUARD_TICKS = 30;

    /** How long the arm needs before it can raise the guard again, in ticks. */
    private static final int GUARD_COOLDOWN = 20;

    /** What raising the guard costs in stamina. */
    private static final float GUARD_COST = 8.0f;

    private static final int STAMINA_REGEN_DELAY = 10;

    /** One deliberate raise turns aside the next blow outright; it is spent when it does. */
    public static final float BLOCK_STAMINA = 4.0f;

    /** What the blade gives back to whoever swung a melee blow into it. */
    public static final float COUNTER_DAMAGE = 4.0f;

    /** @return the counter damage after the caster's mastery. */
    public static float counterDamage(INinjaData ninjaData) {
        return Mastery.scaledBonus(ninjaData, ID, COUNTER_DAMAGE);
    }

    /** @return the counter damage for a player, or the base value when their data is unavailable. */
    public static float counterDamage(Player player) {
        INinjaData ninjaData = player == null ? null : player.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return counterDamage(ninjaData);
    }

    /** The regen delay a parry puts on the stamina bar, so blocking cannot be spammed for free. */
    public static final int BLOCK_REGEN_DELAY = 10;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // The guard is no longer a stance in the toggle set; it is raised from the sword's own use.
        return false;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
    }

    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        player.getPersistentData().remove(UNTIL_TAG);
    }

    /**
     * Raises the blade for a short window. Called by the mod's swords on right-click, so the guard is
     * a move rather than a technique: no combo, no slot in the jutsu menu, and the same cost in
     * stamina each time. The next blow that lands inside the window is turned aside and the guard is
     * spent, which makes the timing matter.
     *
     * @return true when the blade actually went up.
     */
    public static boolean raiseGuard(Player player) {
        if (!hasSword(player)) {
            return false;
        }
        INinjaData ninjaData = player.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !AbilityUnlocks.isUnlocked(ninjaData, ID)) {
            return false;
        }
        long now = player.level().getGameTime();
        if (now < player.getPersistentData().getLong(READY_TAG)) {
            return false;
        }
        float cost = Mastery.cost(ninjaData, NarutoAbilities.BLADE_PARRY.get(), GUARD_COST);
        if (ninjaData.getStamina() < cost) {
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        player.getPersistentData().putLong(UNTIL_TAG, now
                + Mastery.scaledTicks(ninjaData, NarutoAbilities.BLADE_PARRY.get(), GUARD_TICKS));
        player.getPersistentData().putLong(READY_TAG, now + GUARD_COOLDOWN);
        player.swing(InteractionHand.MAIN_HAND);
        // The guard is a move, not a packet cast: raising it is the only way this technique is ever
        // used, so this is where its mastery is earned. A raise that finds nothing still counts -
        // it cost the stamina and the timing either way.
        Mastery.recordCast(player, ninjaData, NarutoAbilities.BLADE_PARRY.get());

        if (player.level() instanceof ServerLevel level) {
            Vec3 guard = JutsuEffects.handPosition(player);
            level.sendParticles(ParticleTypes.END_ROD, guard.x, guard.y, guard.z,
                    6, 0.15d, 0.15d, 0.15d, 0.01d);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.35f, 1.5f);
        }
        return true;
    }

    /** @return whether the blade is up right now, asked by the hit hook. */
    public static boolean isActive(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /** Spends the raised guard after it has met a blow. */
    public static void consume(Player player) {
        player.getPersistentData().remove(UNTIL_TAG);
    }

    /** @return whether the stance is in the synced toggle set, for anything that asks the data instead. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    /** @return whether the body holds a sword in the main hand, which the guard needs. */
    public static boolean hasSword(Player player) {
        return hasSword((LivingEntity) player);
    }

    /** @return whether this body holds a sword in the main hand, player or copy alike. */
    public static boolean hasSword(LivingEntity entity) {
        return entity.getMainHandItem().getItem() instanceof SwordItem;
    }

    // ---------------------------------------------------------------------------------------------
    // The copy's guard: a shadow clone fights with the caster's weapons and the caster's training,
    // so a caster who learned the parry teaches it to their clones too.
    // ---------------------------------------------------------------------------------------------

    /** The parry window on a clone, which has no capability of its own to keep it in. */
    public static final String CLONE_UNTIL_TAG = "narutomod:clone_blade_parry_until";

    /** Game time before which a clone's blade cannot be raised again. */
    public static final String CLONE_READY_TAG = "narutomod:clone_blade_parry_ready";

    /** Share of a copy's own stamina bar one raise costs: the copies have a much smaller pool. */
    private static final float CLONE_GUARD_COST_SHARE = 0.05f;

    /**
     * Raises a copy's blade exactly the way the caster's right click does.
     *
     * <p>A clone has no right mouse button, so its guard is raised by {@code CloneBladeGuardGoal}
     * whenever it is in reach of what it is fighting. The move is still the caster's: the node has to
     * be learned on the real body, the sword has to be in the copy's hand, and the copy pays out of
     * its own small stamina pool, so a clone cannot parry forever.</p>
     *
     * @return whether the blade actually went up.
     */
    public static boolean raiseCloneGuard(ShadowCloneEntity clone) {
        Player owner = clone.getOwner();
        if (owner == null) {
            return false;
        }
        INinjaData ninjaData = owner.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !AbilityUnlocks.isUnlocked(ninjaData, ID)) {
            return false;
        }
        if (!hasSword((LivingEntity) clone)) {
            return false;
        }
        long now = clone.level().getGameTime();
        CompoundTag data = clone.getPersistentData();
        if (now < data.getLong(CLONE_READY_TAG)) {
            return false;
        }
        float cost = Math.max(1.0f, clone.getMaxCloneStamina() * CLONE_GUARD_COST_SHARE);
        if (!clone.useCloneStamina(cost)) {
            return false;
        }
        data.putLong(CLONE_UNTIL_TAG, now
                + Mastery.scaledTicks(ninjaData, NarutoAbilities.BLADE_PARRY.get(), GUARD_TICKS));
        data.putLong(CLONE_READY_TAG, now + GUARD_COOLDOWN);
        clone.swing(InteractionHand.MAIN_HAND);
        if (clone.level() instanceof ServerLevel level) {
            Vec3 guard = clone.position().add(0.0d, clone.getBbHeight() * 0.65d, 0.0d);
            level.sendParticles(ParticleTypes.END_ROD, guard.x, guard.y, guard.z,
                    5, 0.15d, 0.15d, 0.15d, 0.01d);
            level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.3f, 1.5f);
        }
        return true;
    }

    /** @return whether a copy's blade is up right now. */
    public static boolean cloneGuardUp(ShadowCloneEntity clone) {
        return clone.getPersistentData().getLong(CLONE_UNTIL_TAG) > clone.level().getGameTime();
    }

    /** Spends a copy's raised guard after it has met a blow. */
    public static void consumeCloneGuard(ShadowCloneEntity clone) {
        clone.getPersistentData().remove(CLONE_UNTIL_TAG);
    }
}
