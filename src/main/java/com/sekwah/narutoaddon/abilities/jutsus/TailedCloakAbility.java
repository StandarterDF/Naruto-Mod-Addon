package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * The chakra cloak drawn out into a tail: the shell thickens, and whatever stands too close is
 * swept away by it.
 *
 * <p>It is the chakra cloak taken one step further and therefore only exists on top of it - the
 * first cloak has to be up before this one can be pulled over it. What it adds is bulk rather than
 * finesse: sixteen points of armour growing to twenty-four with mastery, harder hits, faster feet,
 * a higher leap and a quicker arm for the dig, a tail that answers whoever is hunting the caster
 * every second, and, once every five
 * seconds, a roar that marks out every mob nearby so nothing can hide from the caster in a
 * crowd.</p>
 *
 * <p>The tail answers blows, not presence: bystanders, villagers and livestock are left alone, like
 * friends and the caster's own clones, and the roar is loud enough to be heard across a fight,
 * which is the point of a roar.</p>
 */
public class TailedCloakAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A roar carries; the stance itself does not. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "tailed_cloak");

    @Override
    protected float sageModeCostMultiplier() {
        return 0.5f;
    }

    /** The mark that says the tailed cloak is up, refreshed every active tick. */
    public static final String UNTIL_TAG = "narutomod:tailed_cloak_until";

    /** A stable id, so the same modifier is added and taken off rather than stacking. */
    private static final UUID ARMOUR_MODIFIER_ID = UUID.fromString("d2a8f4c6-1b73-49e5-8c0d-7f5a3b9e2c81");

    /** Armour at no mastery and once the tailed cloak is fully practised. */
    private static final double ARMOUR_BONUS = 16.0d;
    private static final double ARMOUR_BONUS_MAX = 24.0d;

    /** Chakra paid once to draw the tail out; holding it is priced by {@link ModeResourceCurve}. */
    private static final float OPEN_COST = 40.0f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** How often the tail sweeps. */
    private static final int SWEEP_INTERVAL = 20;
    /** Unused: the sweep reach is computed in {@link #sweepRadius(float)} from literals (3.0 at no mastery, 5.0 at full). */
    private static final double SWEEP_RADIUS = 5.0d;
    /** Damage of the tail sweep at no mastery and at full mastery: it grows with the tail. */
    private static final float SWEEP_DAMAGE_MIN = 8.0f;
    private static final float SWEEP_DAMAGE_MAX = 16.0f;

    /** How often the cloak roars, and the reach and glow duration at no and full mastery. */
    private static final int ROAR_INTERVAL = 100;
    private static final double ROAR_RADIUS = 8.0d;
    private static final double ROAR_RADIUS_MAX = 12.0d;
    private static final int ROAR_GLOW_TICKS = 40;
    private static final int ROAR_GLOW_TICKS_MAX = 60;

    /** How far ahead the mark is kept while the cloak is worn. */
    private static final int MARK_GRACE = 10;

    /** How long the boons are handed out for; refreshed every half second, so this is a hold time. */
    private static final int EFFECT_DURATION = 400;

    /** How often the worn effects are refreshed: every half second, not every tick. */
    private static final int EFFECT_REFRESH = 10;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }


    /**
     * Refuses the switch-on before the stance joins the set when the cloak it is pulled over is
     * not up. Without this the tail flicks on and straight back off on the next upkeep tick, and
     * the reason drowns under the enable/disable lines.
     */
    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!com.sekwah.narutoaddon.util.CloakEntry.gateAllowsCloak(player, ninjaData, this)) {
            return false;
        }
        if (!ChakraCloakAbility.isActive(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.chakra_cloak.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!ChakraCloakAbility.isActive(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.chakra_cloak.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= player.level().getGameTime();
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
            // Pulling the tail over the body is a full-body shell: it dismisses the caster's copies
            // and switches off the modes it leaves no room for, on the next player tick.
            com.sekwah.narutoaddon.util.CloakEntry.opened(player,
                    com.sekwah.narutoaddon.util.CloakEntry.STAGE_TAILED);
        }
        applyArmour(player, ninjaData);
        if (opening || player.tickCount % EFFECT_REFRESH == 0) {
            applyBoons(player);
        }
        player.getPersistentData().putLong(UNTIL_TAG, now + MARK_GRACE);

        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        if (opening) {
            level.sendParticles(ParticleTypes.FLAME, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    40, 0.6d, 0.9d, 0.6d, 0.03d);
            level.playSound(null, player, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.8f, 1.0f);
        } else if (player.tickCount % 4 == 0) {
            level.sendParticles(ParticleTypes.FLAME, player.getX(),
                    player.getY() + player.getBbHeight() * 0.8d, player.getZ(),
                    4, 0.4d, 0.6d, 0.4d, 0.01d);
        }

        if (player.tickCount % SWEEP_INTERVAL == 0) {
            sweep(player, level);
        }
        if (player.tickCount % ROAR_INTERVAL == 0) {
            roar(player, level, ninjaData);
        }
    }

    /** How far the tail reaches at this mastery: three blocks at the start, five when mastered. */
    public static double sweepRadius(float mastery) {
        return 3.0d + (5.0d - 3.0d) * mastery;
    }

    /** What one sweep of the tail is worth: a shove at no mastery, a killing blow at full. */
    public static float sweepDamage(float mastery) {
        return SWEEP_DAMAGE_MIN + (SWEEP_DAMAGE_MAX - SWEEP_DAMAGE_MIN) * mastery;
    }

    /** The tail answers blows, not presence: only whoever is hunting the caster is swept. */
    private static void sweep(Player player, ServerLevel level) {
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        float mastery = ninjaData == null ? 0.0f : com.sekwah.narutoaddon.abilities.mastery.Mastery.level(ninjaData, ID);
        double radius = sweepRadius(mastery);
        // The tail is the cloak's own arm, so it grows with it: an untrained tail is a shove, a
        // mastered one is a killing blow.
        float damage = sweepDamage(mastery);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(radius),
                target -> Friends.isAggressor(player, target));
        for (LivingEntity target : targets) {
            com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
            target.hurt(player.damageSources().magic(),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(player, damage));
            if (target.isAlive()) {
                target.knockback(0.4d, target.getX() - player.getX(), target.getZ() - player.getZ());
            }
        }
        if (!targets.isEmpty()) {
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(),
                    player.getY() + 1.0d, player.getZ(), 1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
    }

    /**
     * A roar once every five seconds. It does no harm; it marks every mob that hears it, so nothing
     * hostile can slip out of sight while the cloak is up.
     */
    private static void roar(Player player, ServerLevel level, INinjaData ninjaData) {
        double radius = Mastery.scaled(ninjaData, ID,
                (float) ROAR_RADIUS, (float) ROAR_RADIUS_MAX);
        int glowTicks = Mastery.scaledInt(ninjaData, ID, ROAR_GLOW_TICKS, ROAR_GLOW_TICKS_MAX);
        level.playSound(null, player, SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 1.0f, 0.85f);
        List<LivingEntity> heard = level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(radius),
                target -> target instanceof Mob && target.isAlive() && !Friends.isOwnSide(player, target));
        for (LivingEntity target : heard) {
            target.addEffect(new MobEffectInstance(MobEffects.GLOWING, glowTicks, 0, true, false));
        }
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(),
                player.getY() + 1.2d, player.getZ(), 12, 0.8d, 0.3d, 0.8d, 0.02d);
    }

    /**
     * Re-applied every half second so lost gifts come back with the stance, without re-sending an
     * effect packet every single tick. Visible and not ambient, the same way the chakra cloak works:
     * a two-second ambient effect refreshed 20 times a second showed the HUD a timer that never moved
     * and made the icons flicker.
     */
    private static void applyBoons(Player player) {
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, EFFECT_DURATION, 1, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.JUMP, EFFECT_DURATION, 0, false, false, true));
        // Damage is the mode-wide percent in ModePower, not a Strength effect: flat attack points
        // aged badly next to a good weapon and could not be tuned per mode.
        // Digging is the tailed body's +2 haste points in ModeHasteRules, not a vanilla effect any
        // more: an effect would multiply the same break speed a second time.
    }

    /** Every blow the tail lands comes with a burst of chakra, so the hit reads as one, and the body
     *  is thrown hard enough to leave a crater. */
    public static void onHit(Player player, LivingEntity target) {
        onHit(player, player, target);
    }

    /**
     * The same burst for a blow landed by a copy. The body that threw the punch supplies the
     * position and the direction; the caster behind it keeps the kill, exactly as the caster's own
     * blow does.
     */
    public static void onHit(LivingEntity striker, Player caster, LivingEntity target) {
        if (!(striker.level() instanceof ServerLevel level)) {
            return;
        }
        level.sendParticles(ParticleTypes.FLAME, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                10, 0.3d, 0.4d, 0.3d, 0.02d);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                1, 0.0d, 0.0d, 0.0d, 0.0d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 0.9f);
        Vec3 push = target.position().subtract(striker.position());
        if (push.lengthSqr() < 0.0001d) {
            push = new Vec3(0.0d, 0.0d, 1.0d);
        }
        push = push.normalize().scale(1.6d);
        target.push(push.x, 0.6d, push.z);
        target.hurtMarked = true;
        extraDamageOnWall(level, caster, target, push);
    }

    /** The rest of the blow, delivered if the thrown body meets a wall on the way out. */
    private static void extraDamageOnWall(ServerLevel level, Player caster, LivingEntity target, Vec3 push) {
        double dx = push.x * 1.2d;
        double dz = push.z * 1.2d;
        if (level.noCollision(target, target.getBoundingBox().move(dx, 0.0d, dz))) {
            return;
        }
        float damage = (float) (target.getHealth() * 0.5f);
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

    /** Re-applied every tick so a lost modifier comes back and mastery keeps its amount current. */
    private void applyArmour(Player player, INinjaData ninjaData) {
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour == null) {
            return;
        }
        double armourBonus = Mastery.scaled(ninjaData, this,
                (float) ARMOUR_BONUS, (float) ARMOUR_BONUS_MAX);
        AttributeModifier existing = armour.getModifier(ARMOUR_MODIFIER_ID);
        if (existing == null || existing.getAmount() != armourBonus) {
            if (existing != null) {
                armour.removeModifier(ARMOUR_MODIFIER_ID);
            }
            armour.addTransientModifier(new AttributeModifier(ARMOUR_MODIFIER_ID, "narutomod:tailed_cloak",
                    armourBonus, AttributeModifier.Operation.ADDITION));
        }
    }

    /**
     * Takes the tailed cloak off the caster's attributes. Used when the stance ends and when a mark
     * is found to have expired without the stance (a death, a relog).
     */
    public static void removeModifiers(Player player) {
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            armour.removeModifier(ARMOUR_MODIFIER_ID);
        }
    }

    /** A stance is mastered by the time it is up, so the credit is paid per tick above. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The attribute is synced from the server, so there is nothing to do on the client.
    }

    /** Dropping the tail takes its mark, its armour and its boons back off at once. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        clear(player);
    }

    /** The same clean-up for a mark that outlived its stance (a death, a relog). */
    public static void clear(Player player) {
        player.getPersistentData().remove(UNTIL_TAG);
        removeModifiers(player);
        player.removeEffect(MobEffects.MOVEMENT_SPEED);
        player.removeEffect(MobEffects.DAMAGE_RESISTANCE);
        player.removeEffect(MobEffects.JUMP);
    }

    /** @return whether the cloak is currently worn, asked by anything that leans on the stance. */
    public static boolean isActive(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }
}
