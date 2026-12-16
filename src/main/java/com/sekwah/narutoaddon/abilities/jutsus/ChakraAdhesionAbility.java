package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Chakra spread under the hands and feet so the caster sticks to whatever they are pressed against
 * and walks up it.
 *
 * <p>This is not the chakra thread. The thread latches onto one point and reels the caster in, which
 * is fast but only works where there is something to latch onto and open air to be pulled through. A
 * tight cave is exactly where a thread is useless: adhesion needs no anchor and no room, only a
 * surface to hold, and it moves slowly and under the caster's own control. The two cover each other -
 * the thread for a gap you can see across, adhesion for a wall you have to climb.</p>
 *
 * <p>What is written each tick is only the vertical part of the motion, and only while the caster is
 * actually pressed into something ({@code horizontalCollision}); the horizontal speed they had is
 * left alone, so they can shuffle sideways along the wall while hanging over a drop. The fall is
 * forgotten every tick it holds, so letting go is the only way to fall. The body is rewritten on both
 * sides - server side here and client side in {@code ClientAdhesionHandler} - because a player's
 * velocity is theirs to send, and a nudge that only lives on the server is thrown away by the client
 * on the next movement packet.</p>
 *
 * <p>The price follows the same flag as the motion: chakra and stamina are paid only on the ticks
 * the caster is actually pressed into a surface. An enabled stance that is not holding anything is
 * free, and a free tick does not re-arm the regeneration pause - otherwise leaving the toggle on
 * would quietly drain both bars while the caster walked on flat ground.</p>
 */
public class ChakraAdhesionAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {
    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "chakra_adhesion");

    /** Chakra burnt for every tick the grip is held. */
    private static final float CHAKRA_PER_TICK = 0.15f;
    /** Stamina burnt for every tick the grip is held. */
    private static final float STAMINA_PER_TICK = 0.1f;
    private static final int STAMINA_REGEN_DELAY = 10;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /**
     * How fast the caster rises, in blocks per tick, from untrained to fully mastered. The base is
     * a little faster than the old 0.12 so the stance does not feel like a crawl at zero mastery,
     * and the mastery part is doubled: the full climb is 0.30/tick (six blocks a second) against
     * the old 0.20. Practice has to be felt on a wall, not just measured in a tooltip.
     */
    private static final double BASE_CLIMB_SPEED = 0.14d;
    private static final double MASTERY_CLIMB_SPEED = 0.16d;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.adhesionEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.adhesion.disabled",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // Nothing is charged while there is nothing to hold. The base pipeline runs handleCost for
        // every enabled toggle on every tick and only then calls performServer, so without this gate
        // the stance would burn chakra and stamina while the caster simply stood on flat ground.
        // A free tick must not re-arm the regeneration pause either: paying zero but still delaying
        // the trickle would leave the bars falling for as long as the toggle is left on.
        if (!isGripping(player)) {
            return true;
        }
        float cost = this.masteryCost(ninjaData, CHAKRA_PER_TICK);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (ninjaData.getStamina() < STAMINA_PER_TICK) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        ninjaData.useStamina(STAMINA_PER_TICK, STAMINA_REGEN_DELAY);
        return true;
    }

    /**
     * Whether the caster is pressed into a surface this tick - the same flag the climb itself is
     * built on, so the price and the effect always answer the same question. Hanging motionless
     * without pushing into the wall is not a grip: there is no climb and therefore no bill.
     */
    public static boolean isGripping(Player player) {
        return player.horizontalCollision;
    }

    /**
     * The chakra this tick really costs after mastery, or zero when there is nothing to hold. The
     * mode forecast reads this instead of the stored flat average, otherwise its countdown would
     * keep running down while the caster walks on flat ground and pays nothing.
     */
    public static float chargedUpkeepPerTick(INinjaData ninjaData, Player player) {
        if (!isGripping(player)) {
            return 0.0f;
        }
        return NarutoAbilities.CHAKRA_ADHESION.get().masteryCost(ninjaData, CHAKRA_PER_TICK);
    }

    /**
     * The stance is a toggle now: the climb is applied every tick it stays up, on both sides. Mastery
     * is credited per active tick rather than per activation.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!player.horizontalCollision) {
            return;
        }
        // Mastery is credited for the time the wall actually holds the caster, not for switching the
        // stance on and leaving it running while walking on flat ground.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x, climbSpeed(ninjaData), motion.z);
        // The client owns its own velocity; without this the nudge would be overwritten next tick.
        player.hurtMarked = true;
        player.fallDistance = 0.0f;
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The client half lives in ClientAdhesionHandler, driven by the toggle set.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        // Nothing to clean up: the fall is allowed to count again from the moment the grip is gone.
    }

    /**
     * The grip is trained by holding it (the tick credit in {@code performServer}), not by the act
     * of switching it on: a cast credit here would be paid twice for one stance.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /** How fast the climb is at the caster's mastery. Shared with the client end of the movement. */
    public static double climbSpeed(INinjaData ninjaData) {
        return BASE_CLIMB_SPEED + MASTERY_CLIMB_SPEED * Mastery.level(ninjaData, ID);
    }
}
