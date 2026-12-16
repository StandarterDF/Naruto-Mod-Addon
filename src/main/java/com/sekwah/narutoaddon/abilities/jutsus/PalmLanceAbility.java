package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Palm Lance: the gentle fist thrown as a thrust instead of a strike.
 *
 * <p>The caster dashes through bodies on a burst of speed (passing through entities, stopping only on
 * blocks) and every living thing within one block of the travelled segment is struck.</p>
 */
public class PalmLanceAbility extends Ability implements Ability.Cooldown {

    /** A palm into a body is heard about as far as a body being hit. */
    @Override
    public int noiseRadius() {
        return 8;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "palm_lance");

    /** What the thrust costs and how long the eye needs before it can be made again. */
    private static final float COST = 35.0f;
    private static final int COOLDOWN = 120;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** How fast the dash moves the caster, in blocks per tick. */
    public static final double DASH_SPEED = 3.6d;

    /** How far the dash carries the caster at zero mastery, in blocks. */
    public static final double DASH_DISTANCE_MIN = 5.0d;

    /** How far the dash carries the caster at full mastery, in blocks. */
    public static final double DASH_DISTANCE_MAX = 11.0d;

    /** A little lift so the dash does not scrape the ground. */
    private static final double DASH_LIFT = 0.08d;

    /** Radius around the caster that is struck while the dash runs. */
    public static final double STRIKE_RADIUS = 1.0d;

    /** The strike itself: twelve at first, up to eighteen with mastery. */
    public static final float DAMAGE = 12.0f;

    /** How long the struck body is slowed: two seconds at first, up to three when mastered. */
    public static final int SLOW_TICKS = 40;

    /** @return the damage one dash segment deals at the caster's current mastery. */
    public static float damage(INinjaData ninjaData) {
        return Mastery.scaledBonus(ninjaData, ID, DAMAGE);
    }

    /** @return the slow applied by one dash segment at the caster's current mastery. */
    public static int slowTicks(INinjaData ninjaData) {
        return Mastery.scaledTicks(ninjaData, ID, SLOW_TICKS);
    }

    /** Persistent-data keys of the running dash, read by {@code PalmLanceEvents}. */
    public static final String DASH_DIR_X = "narutoaddon:palm_lance_dir_x";
    public static final String DASH_DIR_Z = "narutoaddon:palm_lance_dir_z";

    /** Persistent-data key of the full length of this flight, in blocks. */
    public static final String DASH_DISTANCE = "narutoaddon:palm_lance_distance";

    /** Persistent-data key of how much of the flight has already been flown, in blocks. */
    public static final String DASH_TRAVELLED = "narutoaddon:palm_lance_travelled";

    /** The caster is untouchable for this long after the cast, in ticks (half a second). */
    public static final int DASH_INVULN_TICKS = 10;

    /** Persistent-data key of the invulnerability window, read by {@code PalmLanceEvents}. */
    public static final String DASH_INVULN_UNTIL = "narutoaddon:palm_lance_invuln_until";

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.byakuganEnabled) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("jutsu.fail.byakugan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!ByakuganAbility.isActive(ninjaData)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("jutsu.fail.byakugan.required",
                    net.minecraft.network.chat.Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("jutsu.fail.notenoughchakra",
                    net.minecraft.network.chat.Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        // The thrust is a light touch on the eye: small share to Byakugan (35).
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "byakugan"), 0.5f);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!ByakuganAbility.isActive(ninjaData)) {
            return;
        }

        Vec3 look = player.getViewVector(1.0F);
        // Flatten to horizontal travel so the dash stays a step rather than a leap.
        Vec3 flatLook = new Vec3(look.x, 0.0d, look.z);
        if (flatLook.lengthSqr() < 1.0E-6d) {
            flatLook = new Vec3(0.0d, 0.0d, 1.0d);
        } else {
            flatLook = flatLook.normalize();
        }

        // The dash is a velocity, not a teleport: the client receives it through hurtMarked and
        // the body flies the same path the server does, which reads smooth instead of snapping.
        // Mastery lengthens the flight: a beginner is carried five blocks, a master eleven.
        float mastery = com.sekwah.narutoaddon.abilities.mastery.Mastery.level(ninjaData,
                NarutoAbilities.PALM_LANCE.get());
        double distance = DASH_DISTANCE_MIN + (DASH_DISTANCE_MAX - DASH_DISTANCE_MIN) * mastery;

        CompoundTag tag = player.getPersistentData();
        tag.putDouble(DASH_DISTANCE, distance);
        tag.putDouble(DASH_TRAVELLED, 0.0d);
        tag.putDouble(DASH_DIR_X, flatLook.x);
        tag.putDouble(DASH_DIR_Z, flatLook.z);
        tag.putLong(DASH_INVULN_UNTIL, level.getGameTime() + DASH_INVULN_TICKS);
        player.setDeltaMovement(flatLook.x * DASH_SPEED, DASH_LIFT, flatLook.z * DASH_SPEED);
        player.hurtMarked = true;
        player.fallDistance = 0.0f;

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0f, 1.0f);
    }

}