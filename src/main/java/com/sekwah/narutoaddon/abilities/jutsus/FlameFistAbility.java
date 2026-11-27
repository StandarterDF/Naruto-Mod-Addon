package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The flame fist: fire worn over the hand rather than thrown as a flurry.
 *
 * <p>The stance leaves a short mark for the melee hook, because a technique cannot see a punch land.
 * Every blow sets its target alight, and a mob that strikes the caster is answered in kind. The tap
 * of the same combo sends Flame Wave instead; holding is only the switch that wears or drops the
 * stance, not a channel that has to be kept down.</p>
 */
public class FlameFistAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A small flame around the knuckles is heard only nearby. */
    @Override
    public int noiseRadius() {
        return 4;
    }

    /** 1 3 3 - the hold arm of the flame pair; the tap sends Flame Wave. */
    public static final long COMBO = 133L;

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "flame_fist");

    /** The mark the melee hook reads: kept a few ticks ahead while the fist is wrapped. */
    public static final String UNTIL_TAG = "narutomod:flame_fist_until";

    /** What opening the fist costs, and what holding it costs every tick. */
    private static final float OPEN_COST = 15.0f;
    private static final float UPKEEP = 0.1f;

    private static final int STAMINA_REGEN_DELAY = 10;

    /** How long a struck target, or a mob that struck the caster, stays alight. */
    public static final int BURN_SECONDS = 3;

    /**
     * How far ahead the mark is kept. It only has to outlive the tick it was written on, but the
     * small grace lets a blow resolved a moment after the stance drops still carry fire.
     */
    private static final int MARK_GRACE = 5;

    /** The flame is only drawn every few ticks: enough to be seen, not enough to fog the screen. */
    private static final int PARTICLE_INTERVAL = 4;
    private static final int PARTICLE_COUNT = 3;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        boolean opening = !isUp(player);
        float cost = this.masteryCost(ninjaData, opening ? OPEN_COST + UPKEEP : UPKEEP);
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
        // A stance is mastered by the time it is held, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        player.getPersistentData().putLong(UNTIL_TAG, player.level().getGameTime() + MARK_GRACE);

        if (player.level() instanceof ServerLevel level && player.tickCount % PARTICLE_INTERVAL == 0) {
            Vec3 hand = JutsuEffects.handPosition(player);
            level.sendParticles(ParticleTypes.FLAME, hand.x, hand.y, hand.z,
                    PARTICLE_COUNT, 0.15d, 0.2d, 0.15d, 0.02d);
        }
    }

    /** One blow carrying the stance's fire. */
    public static void onMeleeHit(Player caster, LivingEntity victim) {
        victim.setSecondsOnFire(BURN_SECONDS);
    }

    /** @return whether the fist is wrapped right now, asked by the melee hook. */
    public static boolean isUp(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /** @return whether the stance is in the synced toggle set, for anything that asks the data. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    /** The stance is mastered by holding it, so the tick credit is paid from {@link #performServer}. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The flame is drawn from the server's particles.
    }

    /** Letting the fist go takes the melee mark with it. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        player.getPersistentData().remove(UNTIL_TAG);
    }
}
