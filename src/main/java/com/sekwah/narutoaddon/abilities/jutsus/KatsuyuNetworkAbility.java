package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The healing network of the slug sage: nature energy poured into everyone the caster stands with.
 *
 * <p>Not a hand laid on one wound. The network is a field - it finds every body on the caster's side
 * that is close enough to be part of it and knits them all at once, peeling poison and withering off
 * as it goes. That is the shape of a battlefield technique: the caster does not choose who is saved,
 * the field does, and standing in it is the whole price of being saved.</p>
 *
 * <p>It can only be held in sage mode, because it is nature energy doing the work and not chakra. The
 * entry price is paid once and the hold is cheap, so the real cost of the network is the sage mode it
 * burns through while the caster stands still healing instead of fighting - which is exactly the
 * trade the technique is meant to demand.</p>
 *
 * <p>The field mends by a share of each body's own maximum health, not a flat number of hearts: a
 * summon with four rows of health is not left waiting the way a flat pulse used to leave it. A tap
 * is the narrow reading of the same seal - with an ally under the crosshair the network pours into
 * that one body instead of spreading thin, and heals it far harder than the field can.</p>
 */
public class KatsuyuNetworkAbility extends Ability implements Ability.Channeled {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "katsuyu_network");

    /** How far the network reaches from the caster. */
    private static final double RANGE = 8.0d;

    /** Chakra to open the network. */
    private static final float ENTRY_COST = 40.0f;

    /** Chakra burnt for every tick the network is kept open. */
    private static final float CHAKRA_PER_TICK = 0.4f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** Health each ally in the field regains per pulse, as a share of its own maximum health. */
    private static final float HEAL_SHARE = 0.08f;

    /** A floor so a body with a small bar still gains something worth the hold. */
    private static final float HEAL_FLOOR = 2.5f;

    /** A body under the crosshair is healed as a single patient: one strong pulse, not a share. */
    private static final float DIRECT_SHARE = 0.25f;
    private static final float DIRECT_FLOOR = 10.0f;

    /** How many ticks apart the pulses are. */
    private static final int HEAL_INTERVAL = 20;

    /** How often the network is drawn so the caster can see its reach. */
    private static final int PARTICLE_INTERVAL = 4;

    private double range(INinjaData ninjaData) {
        return Mastery.scaledBonus(ninjaData, this, (float) RANGE);
    }

    private float healShare(INinjaData ninjaData) {
        return Mastery.scaledBonus(ninjaData, this, HEAL_SHARE);
    }

    private float directShare(INinjaData ninjaData) {
        return Mastery.scaledBonus(ninjaData, this, DIRECT_SHARE);
    }

    /** Healing is quiet work. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }


    /**
     * A tap is the narrow reading of the seal: aim at one ally and the network pours into them
     * alone, harder than the field could. With nobody under the crosshair there is no patient, so
     * the tap refuses rather than paying the entry price to heal an empty field.
     */
    @Override
    public boolean canActivateBelowMinCharge() {
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.sageModeEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sage.disabled",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!ninjaData.isSageMode()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.katsuyu.nosage",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (chargeAmount < 0 && aimedAlly(player, ninjaData) == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.katsuyu.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        float cost = this.masteryCost(ninjaData,
                chargeAmount <= 0 ? ENTRY_COST : CHAKRA_PER_TICK);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        // The network is paid for as it is held, so the mode is mastered by the time spent healing.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        if (ticksChanneled % PARTICLE_INTERVAL == 0) {
            drawField(level, player, ninjaData, ticksChanneled);
        }
        if (ticksChanneled % HEAL_INTERVAL == 0) {
            healAllies(level, player, ninjaData);
        }
    }

    /**
     * A release has nothing left to do: the field was paid pulse by pulse. A tap is the directed
     * reading, and lands here because that is how the framework reports a tap of a channel.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (ticksActive >= 0 || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        LivingEntity ally = aimedAlly(player, ninjaData);
        if (ally != null) {
            mend(level, ally, directShare(ninjaData), DIRECT_FLOOR);
        }
    }

    /** A held network is mastered by holding it, not by opening it. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /**
     * Mends every body on the caster's side inside the field and washes its curses away. A body
     * under the crosshair is treated as a single patient and gains the directed share instead of
     * the field share, so aiming turns the network from a wide trickle into a focused mend.
     */
    private void healAllies(ServerLevel level, Player caster, INinjaData ninjaData) {
        List<LivingEntity> allies = level.getEntitiesOfClass(LivingEntity.class,
                caster.getBoundingBox().inflate(range(ninjaData)),
                entity -> entity.isAlive() && !entity.isSpectator() && isAlly(caster, entity));
        LivingEntity aimed = aimedAlly(caster, ninjaData);

        for (LivingEntity ally : allies) {
            if (ally == aimed) {
                mend(level, ally, directShare(ninjaData), DIRECT_FLOOR);
            } else {
                mend(level, ally, healShare(ninjaData), HEAL_FLOOR);
            }
        }
    }

    /** Heals one body by a share of its own maximum health and peels poison and withering off. */
    private static void mend(ServerLevel level, LivingEntity ally, float share, float floor) {
        ally.heal(Math.max(floor, ally.getMaxHealth() * share));
        ally.removeEffect(MobEffects.POISON);
        ally.removeEffect(MobEffects.WITHER);
        level.sendParticles(ParticleTypes.HEART, ally.getX(),
                ally.getY() + ally.getBbHeight() * 0.8d, ally.getZ(),
                3, 0.3d, 0.3d, 0.3d, 0.01d);
    }

    /**
     * The ally under the crosshair, if there is one. Walls stop the look ray exactly as they stop
     * every other aimed technique, so nobody is mended through a wall.
     */
    @Nullable
    private LivingEntity aimedAlly(Player caster, INinjaData ninjaData) {
        if (Targeting.lookedAtEntity(caster, range(ninjaData)) instanceof LivingEntity aimed
                && aimed != caster && aimed.isAlive() && !aimed.isSpectator()
                && isAlly(caster, aimed)) {
            return aimed;
        }
        return null;
    }

    /**
     * Who the network reaches: the caster, their own clones, their friends and team mates, and any
     * tamed animal. Anyone else is a stranger in the middle of a healing field, and is left alone.
     */
    private static boolean isAlly(Player caster, LivingEntity candidate) {
        if (candidate == caster) {
            return true;
        }
        if (candidate instanceof ShadowCloneEntity clone) {
            return clone.isOwnedBy(caster);
        }
        if (candidate instanceof TamableAnimal animal) {
            return animal.isTame();
        }
        if (candidate instanceof Player other) {
            return Friends.isOwnSide(caster, other);
        }
        return false;
    }

    /**
     * A ring of light at the edge of the field and a thread of it towards each body it is working
     * on, so the reach of the technique is visible rather than guessed at.
     */
    private void drawField(ServerLevel level, Player caster, INinjaData ninjaData, int ticks) {
        double step = Math.PI / 8.0d;
        double phase = ticks * 0.15d;
        double range = range(ninjaData);
        for (int i = 0; i < 16; i++) {
            double angle = i * step + phase;
            double x = caster.getX() + Math.cos(angle) * range;
            double z = caster.getZ() + Math.sin(angle) * range;
            level.sendParticles(ParticleTypes.END_ROD, x, caster.getY() + 0.15d, z,
                    1, 0.0d, 0.05d, 0.0d, 0.0d);
        }
        level.sendParticles(ParticleTypes.END_ROD, caster.getX(),
                caster.getY() + caster.getBbHeight() * 0.7d, caster.getZ(),
                2, 0.25d, 0.35d, 0.25d, 0.01d);
    }
}
