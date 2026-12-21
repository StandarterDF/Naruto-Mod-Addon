package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.RasenshurikenJutsuEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The rasengan given a shape and a nature: the sphere is flattened into a spinning disc of wind and
 * thrown instead of driven in.
 *
 * <p>It is channelled like the sphere it is built on, but the release is the point of it: the longer
 * the disc is held the faster and harder it is when it leaves the hand, and where the rasengan stops
 * at the caster's arm this one carries on across the battlefield. What it reaches first it scoops up
 * off the ground and blows apart in mid-air over their head. See
 * {@link RasenshurikenJutsuEntity}.</p>
 *
 * <p>Holding it costs more than the rasengan does, and throwing it costs a lump on top - a technique
 * that reaches that far is not meant to be free.</p>
 */
public class RasenshurikenJutsuAbility extends Ability implements Ability.Channeled {
    /**
     * How far a cast of this technique carries as a game event. A blast, heard a long way off.
     */
    @Override
    public int noiseRadius() {
        return 48;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "rasenshuriken");

    /** Ticks of channelling before the disc is worth throwing. */
    private static final int MIN_CHARGE = 20;

    /** Ticks at which the disc is as good as it gets. */
    private static final int FULL_CHARGE = 60;

    /** Chakra burned for every tick it is held. */
    private static final float CHAKRA_PER_TICK = 1.0f;

    /**
     * Paid once, on release, on top of everything spent holding it. Deliberately kept under the
     * battery upkeep reserve (see {@code ChakraBatteryItem#fuelUpkeep}) so that a caster who has a
     * charged battery on them can always afford to actually throw the disc they just charged.
     */
    private static final float RELEASE_COST = 25.0f;

    /** How fast the disc leaves the hand at its smallest and at full charge. */
    private static final double MIN_SPEED = 0.55d;
    private static final double MAX_SPEED = 0.95d;

    /** What the charge is worth to the disc, from a barely held one up to a full one. */
    private static final float MIN_POWER = 0.7f;

    /** Sage's nature field costs extra to hold and extra to let go. */
    private static final float SAGE_EXTRA_PER_TICK = 0.2f;
    private static final float SAGE_EXTRA_RELEASE = 10.0f;

    /**
     * The Truth-Seeking form spends one orb and then needs ten seconds before it can spend another.
     * The stamp lives on the caster, not on the global technique cooldown: an ordinary Rasenshuriken
     * is still available while the empowered one is recharging.
     */
    private static final String TRUTH_READY_TAG = "narutoaddon:truth_rasenshuriken_ready_at";
    private static final int TRUTH_COOLDOWN = 200;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!player.getMainHandItem().isEmpty()) {
            if (chargeAmount <= 0) {
                player.displayClientMessage(Component.translatable("jutsu.fail.item_in_main_hand",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
            }
            return false;
        }
        if (ninjaData.getSeninMana() <= 0.0f) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senin.notenough",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW),
                    1).withStyle(ChatFormatting.RED), true);
            return false;
        }
        int flags = ModeSynergyRules.rasenshurikenFlags(ninjaData);
        boolean truth = (flags & ModeSynergyRules.EMPOWER_SIX_PATHS) != 0;
        // A black-orb throw is checked before the hold starts and again on release, but nothing is
        // spent here: an interrupted or refused channel must not eat an orb or start the ten seconds.
        if (truth && !truthReady(player, ninjaData)) {
            reportTruthFailure(player, ninjaData, chargeAmount <= 0);
            return false;
        }
        float factor = Math.max(0.3f, 1.0f - (ninjaData.getSeninMana() / Math.max(1.0f, ninjaData.getMaxSeninMana())) * 0.7f);
        float sageFactor = ninjaData.isSageMode() ? 1.0f : 5.0f;
        float extra = (flags & ModeSynergyRules.EMPOWER_SAGE) != 0 ? SAGE_EXTRA_PER_TICK : 0.0f;
        extra += com.sekwah.narutoaddon.abilities.RasenganCoatings.extraUpkeepPerTick(flags);
        float cost = this.masteryCost(ninjaData, CHAKRA_PER_TICK * factor * sageFactor + extra);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    /** @return whether this caster may spend an orb on another Truth-Seeking throw right now. */
    private static boolean truthReady(Player player, INinjaData ninjaData) {
        if (player.getPersistentData().getLong(TRUTH_READY_TAG) > player.level().getGameTime()) {
            return false;
        }
        // The settled form reserves two orbs; a raw count taken before SixPathsEvents clamps it
        // would let a caster spend one that is not in their allowance.
        int orbs = SixPathsModeAbility.orbs(player);
        if (GudodamaFormAbility.isActive(ninjaData)) {
            orbs = Math.min(orbs, Math.max(0, SixPathsModeAbility.maxOrbs(ninjaData) - 2));
        }
        return orbs > 0;
    }

    /** Says once whether the orb or its ten-second price is what stopped the throw. */
    private static void reportTruthFailure(Player player, INinjaData ninjaData, boolean announce) {
        if (!announce) {
            return;
        }
        Component name = Component.translatable(thisKey(ninjaData))
                .withStyle(ChatFormatting.YELLOW);
        if (player.getPersistentData().getLong(TRUTH_READY_TAG) > player.level().getGameTime()) {
            long wait = player.getPersistentData().getLong(TRUTH_READY_TAG) - player.level().getGameTime();
            player.displayClientMessage(Component.translatable("jutsu.fail.rasenshuriken.cooldown",
                    name, (wait + 19) / 20).withStyle(ChatFormatting.RED), true);
        } else {
            player.displayClientMessage(Component.translatable("jutsu.fail.rasenshuriken.no_orbs", name)
                    .withStyle(ChatFormatting.RED), true);
        }
    }

    private static String thisKey(INinjaData ninjaData) {
        return com.sekwah.narutoaddon.abilities.NarutoAbilities.RASENSHURIKEN.get()
                .getTranslationKey(ninjaData);
    }

    /**
     * The disc spinning in the caster's hand while it is being held.
     */
    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 hand = JutsuEffects.handPosition(player);
        level.sendParticles(ParticleTypes.CLOUD, hand.x, hand.y, hand.z, 4, 0.15d, 0.15d, 0.15d, 0.02d);
        if (ticksChanneled % 4 == 0) {
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, hand.x, hand.y, hand.z, 1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
        if (ticksChanneled % 5 == 0) {
            level.sendParticles(ParticleTypes.ENCHANT, hand.x, hand.y, hand.z, 3, 0.2d, 0.2d, 0.2d, 0.05d);
        }
        com.sekwah.narutoaddon.abilities.RasenganCoatings.emitCoatingParticles(level, hand,
                ModeSynergyRules.rasenshurikenFlags(ninjaData), 2);
    }

    /**
     * Throws the disc: how far it goes and how hard it lands is decided here and carried in the
     * entity itself, so letting go of a fully held one is worth waiting for.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // Same guard as handleCost: a stale channel must not release with a full main hand.
        if (!player.getMainHandItem().isEmpty()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.item_in_main_hand",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        // A tap that never charged has nothing to throw - but a caster who has learned Scorch
        // Release: Halo Hurricane forges the black shuriken with that same tap. A real hold still
        // throws the ordinary disc, so the combo keeps both roads without a key of its own.
        if (ticksActive < MIN_CHARGE) {
            if (HaloHurricaneAbility.grantFromRasenshurikenTap(player, ninjaData)) {
                return;
            }
            level.playSound(null, player, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5f, 1.4f);
            com.sekwah.narutoaddon.bridge.CastResult.failed(player, this);
            return;
        }
        int flags = ModeSynergyRules.rasenshurikenFlags(ninjaData);
        boolean truth = (flags & ModeSynergyRules.EMPOWER_SIX_PATHS) != 0;
        // The orb and its cooldown may have been spent by an orb art during the hold. Check again
        // here, before any chakra is paid, so a failed release costs nothing at all.
        if (truth && !truthReady(player, ninjaData)) {
            reportTruthFailure(player, ninjaData, true);
            ChannelEnd.markSilent(player);
            return;
        }
        float releaseFactor = Math.max(0.3f, 1.0f - (ninjaData.getSeninMana() / Math.max(1.0f, ninjaData.getMaxSeninMana())) * 0.7f);
        float sageExtra = (flags & ModeSynergyRules.EMPOWER_SAGE) != 0 ? SAGE_EXTRA_RELEASE : 0.0f;
        float releaseCost = this.masteryCost(ninjaData, RELEASE_COST * releaseFactor + sageExtra);
        if (!ninjaData.isSageMode()) {
            releaseCost = Math.max(releaseCost, ninjaData.getMaxChakra() * 0.5f);
        }
        if (ninjaData.getChakra() < releaseCost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            // The release is where the price is paid; the close that follows must not replace this.
            ChannelEnd.markSilent(player);
            return;
        }
        ninjaData.useChakra(releaseCost, 20 * 2);
        // Only a throw that actually left the hand spends the orb and starts the ten seconds.
        if (truth) {
            SixPathsModeAbility.spendOrb(player);
            player.getPersistentData().putLong(TRUTH_READY_TAG, player.level().getGameTime() + TRUTH_COOLDOWN);
        }

        float power = Mth.clamp((ticksActive - MIN_CHARGE) / (float) (FULL_CHARGE - MIN_CHARGE), 0.0f, 1.0f);
        float mastery = Mastery.level(ninjaData, this);
        double speed = MIN_SPEED + (MAX_SPEED - MIN_SPEED) * power;

        RasenshurikenJutsuEntity disc = new RasenshurikenJutsuEntity(player, speed);
        disc.setPower(MIN_POWER + (1.0f - MIN_POWER) * power);
        disc.setMasteryDamageMultiplier(1.0f + 0.5f * mastery);
        disc.setMastery(mastery);
        disc.setEmpowerFlags(flags);
        level.addFreshEntity(disc);

        level.playSound(null, player, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.0f, 0.8f);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(),
                player.getEyeY() - 0.2d, player.getZ(), 4, 0.3d, 0.3d, 0.3d, 0.0d);
        com.sekwah.narutoaddon.abilities.RasenganCoatings.emitCoatingParticles(level,
                new Vec3(player.getX(), player.getEyeY() - 0.2d, player.getZ()), flags, 12);
    }
}
