package com.sekwah.narutoaddon.abilities.utility;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutomod.sounds.NarutoSounds;
import com.sekwah.narutoaddon.gameevents.NarutoGameEvents;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.sekclib.util.PlayerUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public class LeapAbility extends Ability {
    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public boolean logInChat() {
        return false;
    }

    @Override
    public SoundEvent castingSound() {
        return null;
    }

    @Override
    public SoundEvent castingFailSound() {
        return null;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // A frog's legs still work, but nothing else about the body does: the leap is allowed past
        // the frog refusal in CastGate, and that is all. It still has to start from the ground and
        // it still spends the normal stamina - a toad does not get a free launch on an empty bar.
        // Six open gates and Six Paths Mode lift the restriction that the leap may only be taken
        // from the ground: in either state the caster may launch themselves even while airborne.
        // Letting go of Chakra Thread also opens a short air-leap window, so the rope's momentum can
        // be carried straight into a leap. That window allows exactly one Leap.
        boolean threadWindow = com.sekwah.narutoaddon.abilities.jutsus.ChakraThreadAbility
                .hasReleaseLeapWindow(player);
        boolean exemptFromGround = ninjaData.getGateCount() >= 6
                || SixPathsModeAbility.isActive(player)
                || threadWindow;
        if(!exemptFromGround && !standsOnGround(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notonground", Component.translatable("jutsu.leap").withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        // Tailed Beast modes, the Eight Gates and Six Paths mode carry the leap for free.
        boolean free = TailedCloakAbility.isActive(player)
                || DividedCloakAbility.isActive(player)
                || PerfectCloakAbility.isActive(player)
                || ninjaData.getGateCount() > 0
                || SixPathsModeAbility.isActive(player);
        if(free) {
            if(threadWindow) {
                com.sekwah.narutoaddon.abilities.jutsus.ChakraThreadAbility
                        .consumeReleaseLeapWindow(player);
            }
            return true;
        }
        float mastery = Mastery.level(ninjaData, this);
        float cost = 10.0f - 5.0f * mastery;
        if(cost < 5.0f) {
            cost = 5.0f;
        }
        if(ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina", Component.translatable("jutsu.leap").withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, 40);
        if(threadWindow) {
            com.sekwah.narutoaddon.abilities.jutsus.ChakraThreadAbility
                    .consumeReleaseLeapWindow(player);
        }
        return true;
    }

    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
        // Leap is spammed often; slow its mastery down so it is not maxed in a few minutes.
        Mastery.recordCredit(player, ninjaData, this, 0.2f);
        NarutoAdvancements.onTechniqueCast(player, ninjaData, this);
        if (SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), "mechanic:residual_force")) {
            player.getPersistentData().putLong("narutomod:residual_force_until",
                    player.level().getGameTime() + 100L);
        }
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        Vec3 lookVector = player.getLookAngle();
        float mastery = Mastery.level(ninjaData, this);
        float horScale = 2.41f * (1.0f + 0.25f * mastery);
        // The leap follows where the caster is looking instead of always adding a fixed upward kick.
        // A standing body still gets a small lift so it leaves the ground; in the air the leap is
        // purely the look direction, so a horizontal look carries straight forward.
        double lift = lookVector.y * horScale * 0.6;
        if (player.onGround()) {
            lift = Math.max(lift, 0.35);
        }
        PlayerUtil.setVelocity(player, lookVector.x * horScale, lift,
                lookVector.z * horScale, true);
        player.level().playSound(null,
                player, NarutoSounds.LEAP.get(), SoundSource.PLAYERS, 0.5f, 1.0f);
        player.level().gameEvent(player, NarutoGameEvents.LEAP.get(), player.position());
    }

    /**
     * How far under the feet a body may sit and still count as standing on something.
     */
    private static final double GROUND_PROBE = 0.08d;

    /**
     * Whether the caster has the ground under their feet.
     *
     * <p>{@link Player#onGround()} alone is not trustworthy here. On the server it is only refreshed
     * by movement packets, and a body held up by flight touches down without ever reporting it:
     * vanilla sets the flag from downward motion, and a hovering body has none. Both cases look like
     * "in the air" while the caster is plainly standing on stone, which is the leap refusing a cast
     * with "only on the ground" for no visible reason.</p>
     *
     * <p>So the check also looks at what is actually under the feet: the hitbox shifted a hair down
     * has to touch a block. A body really in the air, or a whole block above the floor, still gets
     * the refusal - the probe is far shorter than any real step.</p>
     */
    private static boolean standsOnGround(Player player) {
        if (player.onGround()) {
            return true;
        }
        // Water counts as a footing: walking on the surface (Water Walk) or swimming at the top of a
        // body of water is still "на земле" as far as the leap is concerned, and refusing there read
        // as a bug. Only open air stays refused.
        if (player.isInWater() || player.isInWaterOrBubble()) {
            return true;
        }
        if (player.level().getFluidState(player.blockPosition()).is(FluidTags.WATER)
                || player.level().getFluidState(player.blockPosition().below()).is(FluidTags.WATER)) {
            return true;
        }
        return !player.level().noCollision(player, player.getBoundingBox().move(0d, -GROUND_PROBE, 0d));
    }
}
