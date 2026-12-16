package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import com.sekwah.narutoaddon.util.BladePower;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * A crescent of wind thrown off the edge of the blade - and it carries.
 *
 * <p>Every sword in the mod is a short weapon, and the answer to a spear, a bow or simply a body
 * that will not close the gap is to cut the air itself. The caster draws the edge across in front
 * of them and the cut travels: a crescent that crosses the ground ahead, widening a little as it
 * goes, opening everything the front passes through, and the wound keeps bleeding after the blade
 * has moved on.</p>
 *
 * <p>A quarter of the cut is not the edge at all but the vacuum behind it, which no plate stops.
 * The technique needs the sword as much as it needs the arm; without one there is no edge to draw
 * the air from. The flight itself lives in {@code TravellingArcEntity}: this class only pays for
 * the draw and lets it go.</p>
 */
public class VacuumBladeAbility extends Ability implements Ability.Cooldown {

    /** A cut of this length is heard across a courtyard. */
    @Override
    public int noiseRadius() {
        return 12;
    }

    /**
     * 2 3 2 - the short bind. The blade is drawn in the middle of a swing, so it has to be the three
     * keys a hand already knows; the long bind it used to share now belongs to Kirin.
     */

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "vacuum_blade");

    /** How far the crescent carries at base, and the full width of the cone it opens. */
    private static final double BASE_RANGE = 6.0d;
    private static final double RANGE_PER_MASTERY = 6.0d;
    private static final double CONE_DEGREES = 30.0d;

    /** Cosine of half the cone: a body is inside when the angle to it is within fifteen degrees. */
    private static final double CONE_DOT = Math.cos(Math.toRadians(CONE_DEGREES / 2.0d));

    /** What the cut costs, and how long the arm needs before it can be drawn again. */
    private static final float COST = 25.0f;
    private static final int STAMINA_REGEN_DELAY = 20;
    private static final int COOLDOWN = 160;

    /** The cut itself: a quarter of it is vacuum, which passes through armour. */
    private static final float DAMAGE = 6.0f;
    private static final float MAGIC_SHARE = 0.25f;

    /**
     * How long the wound keeps bleeding, on the same mark the bone blade leaves. The crescent is a
     * single cut, so it leaves no bleeding mark of its own: a delayed tick read as a second hit.
     */
    private static final int BLEED_TICKS = 0;

    /**
     * The body the hand itself struck just before the cast, so the crescent does not bill it twice.
     * The combo takes about a second to enter, so the window is a little wider than a single swing.
     */
    public static final String HAND_TARGET = "narutoaddon:vacuum_blade_hand_target";
    public static final String HAND_AT = "narutoaddon:vacuum_blade_hand_at";
    public static final long HAND_WINDOW = 25L;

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
        if (!BladePower.isSword(player.getMainHandItem())) {
            player.displayClientMessage(Component.translatable("jutsu.fail.vacuum_blade.sword",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        float mastery = Mastery.level(ninjaData, this);
        double range = BASE_RANGE + RANGE_PER_MASTERY * mastery;
        TravellingArcEntity wave = new TravellingArcEntity(level, player, range, CONE_DOT,
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData,
                        DAMAGE * BladePower.shareOf(player.getMainHandItem()) * (1.0f + 0.5f * mastery)),
                TravellingArcEntity.KIND_VACUUM, false, BLEED_TICKS, MAGIC_SHARE);
        // The same swing that opened the combo may already have cut the body in front of the caster:
        // the crescent carries that cut outward, so it must not bill the same body a second time.
        net.minecraft.nbt.CompoundTag marks = player.getPersistentData();
        if (marks.contains(HAND_TARGET)
                && level.getGameTime() - marks.getLong(HAND_AT) <= HAND_WINDOW) {
            wave.setExemptEntity(marks.getInt(HAND_TARGET));
        }
        marks.remove(HAND_TARGET);
        marks.remove(HAND_AT);
        level.addFreshEntity(wave);
        level.playSound(null, player, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.2f);
        this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
    }
}
