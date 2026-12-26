package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * The agreement rather than the cage: the beast's chakra worn over the body with its consent, and two
 * arms of it hanging at the caster's sides.
 *
 * <p>This is what a well-kept vessel buys. The cloak of a divided beast is thin; this one is a whole
 * tail's worth of chakra wrapped around one body, and it comes with limbs of its own - the arms
 * answer whoever is hunting the caster every second, whether or not the caster is swinging. The
 * ninja is blindingly fast, leaps like the wind, digs through stone like sand, is far harder to
 * cut, closes their wounds twice as fast as the thin chakra cloak does, and is heavy-handed with
 * anything they touch.</p>
 *
 * <p>It asks for a vessel at least two fifths whole and wears it down slowly while it is worn, which
 * is the trade: the form is strong, so a caster cannot simply live in it. The arms and the wear are
 * enforced by {@code events/TailedBeastEvents}, because they happen whether or not anything is cast.</p>
 */
public class PerfectCloakAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A settled cloak rustles; it does not announce itself. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "perfect_cloak");

    @Override
    protected float sageModeCostMultiplier() {
        return 0.5f;
    }

    /** The mark that says the cloak is settled, refreshed every active tick. */
    public static final String UNTIL_TAG = "narutomod:perfect_cloak_until";

    /** A stable id, so the same modifier is re-applied rather than stacked. */
    private static final UUID DAMAGE_MODIFIER_ID = UUID.fromString("c4e07a83-59b1-42df-8a6e-0d73f2b41c96");

    /**
     * Unused: the flat attack points the cloak used to add. {@link #applyModifier} is never called
     * - the cloak no longer adds flat attack damage (see the comment in {@link #performServer});
     * the damage bonus is the mode-wide percent in ModePower. Kept for reference.
     */
    private static final double DAMAGE_BONUS = 10.0d;
    private static final double DAMAGE_BONUS_MAX = 15.0d;

    /** The vessel has to be at least this whole for the beast to agree to the cloak. */
    public static final int MIN_INTEGRITY = 40;

    /** How often the two arms strike, how far they reach and how hard they land. */
    public static final int ARM_INTERVAL = 20;
    public static final double ARM_RADIUS = 5.0d;
    /** Damage from an untrained arm to a mastered one. Ordinary monsters are finished outright. */
    public static final float ARM_DAMAGE_MIN = 12.0f;
    public static final float ARM_DAMAGE_MAX = 24.0f;

    /**
     * A share of the struck monster's own maximum health added on top of the flat blow, uncapped: the
     * heavier the body, the harder the arm lands. This is the percent slice the flat arms lacked, so a
     * mastered cloak keeps biting through raiders and bosses whose health the flat 24 would barely dent.
     */
    public static final float ARM_MAX_HP_SHARE = 0.01f;

    /** At or below this much health a body counts as an ordinary monster the arms simply end. */
    public static final float ORDINARY_MOB_HEALTH = 40.0f;

    /** Chakra paid once to settle the cloak; holding it is priced by {@link ModeResourceCurve}. */
    private static final float OPEN_COST = 80.0f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** How long the boons are handed out for; refreshed every half second, so this is a hold time. */
    private static final int EFFECT_DURATION = 400;

    /** How often the worn effects are refreshed: every half second, not every tick. */
    private static final int EFFECT_REFRESH = 10;

    /**
     * Regeneration handed out with the cloak, as a vanilla amplifier (1 = Regeneration II). The
     * thin chakra cloak closes wounds at amplifier 0; a whole tail's worth of the beast's chakra
     * has to do better than the shell it grew out of, so a settled cloak heals at twice that pace.
     */
    private static final int REGENERATION_AMPLIFIER = 1;

    /** How far ahead the mark is kept while the cloak is settled. */
    private static final int MARK_GRACE = 10;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }


    /**
     * Refuses the switch-on before the stance joins the set when the vessel is too weak for the
     * beast to agree. Without this the cloak flicks on and straight back off on the next upkeep tick.
     */
    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!com.sekwah.narutoaddon.util.CloakEntry.gateAllowsCloak(player, ninjaData, this)) {
            return false;
        }
        if (SealVesselAbility.integrity(player) < MIN_INTEGRITY) {
            player.displayClientMessage(Component.translatable("jutsu.fail.seal_vessel.weak",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW),
                    MIN_INTEGRITY).withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= player.level().getGameTime();
        int integrity = SealVesselAbility.integrity(player);
        if (opening && integrity < MIN_INTEGRITY) {
            player.displayClientMessage(Component.translatable("jutsu.fail.seal_vessel.weak",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW),
                    MIN_INTEGRITY).withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!opening && integrity <= 0) {
            player.displayClientMessage(Component.translatable("jutsu.fail.seal_vessel.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = opening ? this.masteryCost(ninjaData, OPEN_COST)
                : ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, opening ? CHAKRA_REGEN_DELAY : 0);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A stance is mastered by the time it is worn, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        long now = player.level().getGameTime();
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= now;
        if (opening) {
            // The settled cloak is dense enough to hold a copy together, so it keeps the caster's
            // clones - but it still leaves no room for another mode.
            com.sekwah.narutoaddon.util.CloakEntry.opened(player,
                    com.sekwah.narutoaddon.util.CloakEntry.STAGE_PERFECT);
        }
        // Damage is the mode-wide percent in ModePower; the cloak no longer adds flat attack points.
        if (opening || player.tickCount % EFFECT_REFRESH == 0) {
            // Visible and not ambient, refreshed every half second: the same fix the chakra cloak
            // needed, so the HUD shows an honest timer instead of a flickering one.
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, EFFECT_DURATION, 1, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, EFFECT_DURATION, 2, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.JUMP, EFFECT_DURATION, 1, false, false, true));
            // The digging bonus is the late body's +2 haste points in ModeHasteRules. A vanilla
            // Haste effect here would stack with the same break-speed multiplication.
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, EFFECT_DURATION,
                    REGENERATION_AMPLIFIER, false, false, true));
        }
        player.getPersistentData().putLong(UNTIL_TAG, now + MARK_GRACE);

        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (opening) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    60, 0.7d, 1.0d, 0.7d, 0.04d);
            level.playSound(null, player, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0f, 0.8f);
        } else if (player.tickCount % 4 == 0) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(),
                    player.getY() + player.getBbHeight() * 0.8d, player.getZ(),
                    3, 0.4d, 0.6d, 0.4d, 0.01d);
        }
    }

    /**
     * How hard one arm lands.
     *
     * <p>The arms are the cloak's whole point, so they grow with it: an untrained pair is a heavy
     * blow, a mastered pair throws bodies. On top of that, an ordinary monster - the sort a village
     * guard deals with, a zombie or a creeper - is simply ended by a mastered cloak's arm in one
     * strike, which is what "a perfect cloak should not struggle with the rank and file" means.</p>
     */
    public static float armDamage(LivingEntity target, float mastery) {
        float damage = ARM_DAMAGE_MIN + (ARM_DAMAGE_MAX - ARM_DAMAGE_MIN) * mastery;
        if (target instanceof net.minecraft.world.entity.monster.Enemy) {
            // A slice of the monster's own blood, up to the shared ceiling of percentage damage: a
            // raider's health barely moves it, a boss's health makes the arm bite real without
            // turning one blow into an execution. The finisher below still ends ordinary bodies.
            damage += ScalingDamage.shareDamage(target, ARM_MAX_HP_SHARE);
            if (target.getMaxHealth() <= ORDINARY_MOB_HEALTH) {
                damage = Math.max(damage, target.getMaxHealth() + 1.0f);
            }
        }
        return damage;
    }

    /** How hard the shockwave throws the struck body at no mastery and at full mastery. */
    public static final double KNOCKBACK = 1.6d;
    public static final double KNOCKBACK_MAX = 2.4d;

    /** @return the shockwave strength at the caster's current mastery. */
    public static double knockback(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, (float) KNOCKBACK, (float) KNOCKBACK_MAX);
    }

    /** Extra damage dealt when the thrown body hits a wall, as a fraction of the blow. */
    private static final float WALL_DAMAGE = 0.5f;

    /** How far the caster has to look for a wall behind the target. */
    private static final double WALL_CHECK = 1.2d;

    /** How far the arms reach at this mastery: three blocks at the start, five when mastered. */
    public static double armRadius(float mastery) {
        return 3.0d + (5.0d - 3.0d) * mastery;
    }

    /** Every blow the settled cloak lands comes with a burst of beast chakra, so the hit reads as
     *  one, and the body is thrown hard enough to leave a crater. */
    public static void onHit(Player player, LivingEntity target) {
        onHit(player, player, target);
    }

    /**
     * The same burst for a blow landed by a copy. The copy supplies the position and the direction;
     * the caster behind it keeps the kill.
     */
    public static void onHit(LivingEntity striker, Player caster, LivingEntity target) {
        if (!(striker.level() instanceof ServerLevel level)) {
            return;
        }
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                12, 0.3d, 0.4d, 0.3d, 0.02d);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                1, 0.0d, 0.0d, 0.0d, 0.0d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 0.9f);
        Vec3 push = target.position().subtract(striker.position());
        if (push.lengthSqr() < 0.0001d) {
            push = new Vec3(0.0d, 0.0d, 1.0d);
        }
        INinjaData casterData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        push = push.normalize().scale(knockback(casterData));
        target.push(push.x, 0.6d, push.z);
        target.hurtMarked = true;
        extraDamageOnWall(level, caster, target, push);
    }

    /** The rest of the blow, delivered if the thrown body meets a wall on the way out. */
    private static void extraDamageOnWall(ServerLevel level, Player caster, LivingEntity target, Vec3 push) {
        double dx = push.x * WALL_CHECK;
        double dz = push.z * WALL_CHECK;
        if (level.noCollision(target, target.getBoundingBox().move(dx, 0.0d, dz))) {
            return;
        }
        float damage = (float) (target.getHealth() * WALL_DAMAGE);
        if (damage < 1.0f) {
            damage = 1.0f;
        }
        // Anonymous magic keeps this out of the hook that landed the blow; the credit keeps the
        // kill the caster's if this is the hit that finishes it.
        com.sekwah.narutoaddon.util.KillCredit.credit(caster, target);
        target.hurt(target.damageSources().magic(), damage);
        level.sendParticles(ParticleTypes.CLOUD, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                12, 0.3d, 0.3d, 0.3d, 0.05d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 0.7f);
    }

    /**
     * Unused: never called - the cloak no longer adds flat attack points (see the comment in
     * {@link #performServer}). Kept for reference.
     */
    private void applyModifier(Player player, INinjaData ninjaData) {
        AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage == null) {
            return;
        }
        double damageBonus = Mastery.scaled(ninjaData, this,
                (float) DAMAGE_BONUS, (float) DAMAGE_BONUS_MAX);
        AttributeModifier existing = damage.getModifier(DAMAGE_MODIFIER_ID);
        if (existing == null || existing.getAmount() != damageBonus) {
            if (existing != null) {
                damage.removeModifier(DAMAGE_MODIFIER_ID);
            }
            damage.addTransientModifier(new AttributeModifier(DAMAGE_MODIFIER_ID,
                    "narutomod:perfect_cloak", damageBonus, AttributeModifier.Operation.ADDITION));
        }
    }

    /** Removes the cloak's force from the caster's attributes. */
    public static void removeModifier(Player player) {
        AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            damage.removeModifier(DAMAGE_MODIFIER_ID);
        }
    }

    /** Takes the cloak off entirely: its mark, its force, its arms and its boons with it. */
    public static void clear(Player player) {
        player.getPersistentData().remove(UNTIL_TAG);
        removeModifier(player);
        player.removeEffect(MobEffects.MOVEMENT_SPEED);
        player.removeEffect(MobEffects.DAMAGE_RESISTANCE);
        player.removeEffect(MobEffects.JUMP);
        player.removeEffect(MobEffects.REGENERATION);
    }

    /** @return whether the cloak is currently settled on the caster. */
    public static boolean isActive(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /** A stance is mastered by the time it is up, so the credit is paid per tick above. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The effects and the attribute are synced from the server, so there is nothing to do here.
    }

    /** Dropping the cloak takes its mark and its force with it. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        clear(player);
    }
}
