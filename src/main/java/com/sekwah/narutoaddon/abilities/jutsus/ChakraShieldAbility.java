package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * Burns every drop of chakra the caster has and shapes it into a shield, which shows up as armour
 * points and is eaten away hit by hit.
 *
 * <p>The shield is a second health bar in all but name: damage is taken out of the pool before it
 * reaches the caster at all, and the armour attribute is there so the caster can see how much is
 * left without any new interface. It cannot be stacked, one shield has to be used up before another
 * can be shaped, which is what stops it from being a free top-up between fights.</p>
 *
 * <p>How much protection the bar is worth is what mastery buys here: a freshly learned shield turns
 * a full chakra bar into a single health bar of protection, and a shield thrown up many times
 * thickens that to three full health bars. A caster carrying more than 1000 chakra at the cast -
 * counted on the current pool, not the maximum - pushes the mastered shield further, linearly up
 * to five health bars at 2000 chakra and beyond; that extra share grows with mastery as well, so
 * it is only reachable on a mastered technique. The size is read from the caster's current maximum
 * health rather than a fixed number of points, and it is scaled by how much of the chakra bar is
 * available at the cast - the technique still burns the whole bar every time, so a partial pool
 * shapes a proportionally thinner shield.</p>
 *
 * <p>The same key with Shift held lets go of an unbroken shield: the pool is already shaped chakra
 * and is not refunded, but the slot is free again for a fresh cast.</p>
 */
public class ChakraShieldAbility extends Ability implements Ability.ShiftCast {
    /**
     * How far a cast of this technique carries as a game event. A blast, heard a long way off.
     */
    @Override
    public int noiseRadius() {
        return 32;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "chakra_shield");

    /** Below this there is not enough chakra to be worth shaping at all. */
    public static final float MIN_CHAKRA = 20.0f;

    /**
     * Maximum-health multiplier for a full chakra bar before the technique has been mastered:
     * one health bar's worth of shield (20 points for a vanilla 20-health caster).
     */
    public static final float SHIELD_HEALTH_SHARE_BASE = 1.0f;

    /**
     * The same multiplier once the technique is fully mastered, before the high-chakra bonus: three
     * health bars. The growth is a plain ramp between the two, so every cast thickens the shield.
     */
    public static final float SHIELD_HEALTH_SHARE_MASTER = 3.0f;

    /** Current chakra at which the mastered shield starts growing past its base three health bars. */
    public static final float HIGH_CHAKRA_START = 1000.0f;

    /** Current chakra at which the high-chakra bonus saturates. */
    public static final float HIGH_CHAKRA_FULL = 2000.0f;

    /**
     * Multiplier at full mastery and at or above {@link #HIGH_CHAKRA_FULL} current chakra: five
     * health bars. The extra two bars grow linearly between {@link #HIGH_CHAKRA_START} and
     * {@link #HIGH_CHAKRA_FULL} and are scaled by mastery like the base shield.
     */
    public static final float SHIELD_HEALTH_SHARE_HIGH_CHAKRA_MASTER = 5.0f;

    /**
     * Fixed id for the armour modifier, so the shield can be replaced or taken off again reliably
     * instead of piling up modifiers.
     */
    private static final UUID SHIELD_MODIFIER_ID = UUID.fromString("9d1d5f11-2e3b-4d0a-9c5e-6f4c7b8a2d31");

    /**
     * One shaping pays a full ordinary instant cast before the global pace multiplier, so a caster
     * who dismisses the shield by hand still makes normal progress instead of earning a tenth of a
     * cast per press.
     */
    public static final float ACTIVATION_MASTERY_CREDIT = 1.0f;

    /**
     * A shattered shield is the main practice of this technique: five cast-equivalents before the
     * pace multiplier. With the activation above one raise-and-break cycle is worth three casts
     * after {@code Mastery.PACE}, so reaching the 95% mastery gate takes about 59 full shields
     * instead of about 160.
     */
    public static final float BREAK_MASTERY_CREDIT = 5.0f;

    /**
     * The Shift reading carried by the cast packet. The server's own sneak flag is a separate packet
     * and can lag one tick behind the cast, so the modifier is remembered here and consumed by
     * {@link #handleCost}; the same road {@code KagutsuchiAbility} uses for its snuff.
     */
    private static final String SHIFT_TAG = "narutoaddon:chakraShieldShift";

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    /**
     * The shield is instant to raise but stays up until it is broken, so it belongs with the stances
     * in the jutsu menu: it is one of the things a player wants to see and switch off from there.
     */
    @Override
    public boolean isMenuControllable() {
        return true;
    }

    @Override
    public void castWithShift(Player player, boolean shift) {
        // One-shot: the next handleCost reads it and takes it back off.
        player.getPersistentData().putBoolean(SHIFT_TAG, shift);
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // The reading the cast packet carried is authoritative; the server's own sneak flag is only
        // the fallback for the rare road that has no packet. Consumed here so a refused cast cannot
        // leak into the next one.
        boolean shift = player.getPersistentData().contains(SHIFT_TAG)
                ? player.getPersistentData().getBoolean(SHIFT_TAG)
                : player.isShiftKeyDown();
        player.getPersistentData().remove(SHIFT_TAG);
        if (ninjaData.getShieldPoints() > 0.0f) {
            // Shift is the release: the shield is already shaped chakra, so it fizzles without
            // refunding the pool, but the slot is free again for a fresh one.
            if (shift) {
                this.dispel(player, ninjaData);
                return false;
            }
            player.displayClientMessage(Component.translatable("jutsu.fail.shield",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        if (ninjaData.getChakra() < MIN_CHAKRA) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        // Nothing is taken here: the whole bar is converted in performServer, and the minimum above
        // is only there so a nearly empty caster does not shape a useless sliver of a shield.
        return true;
    }

    /**
     * Takes an unbroken shield down on purpose: the pool is emptied and the armour display removed,
     * with the reverse of the shaping effect so the caster sees it was a decision, not a break.
     */
    private void dispel(Player player, INinjaData ninjaData) {
        ninjaData.setShieldPoints(0.0f);
        removeShield(player);
        player.displayClientMessage(Component.translatable("jutsu.shield.dispel",
                Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.AQUA), true);
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANT, player.getX(),
                    player.getY() + player.getBbHeight() / 2.0d, player.getZ(),
                    20, 0.4d, 0.6d, 0.4d, 0.05d);
            level.playSound(null, player, SoundEvents.ENCHANTMENT_TABLE_USE,
                    SoundSource.PLAYERS, 0.4f, 1.4f);
        }
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        float currentChakra = ninjaData.getChakra();
        float highChakraTier = Mth.clamp(
                (currentChakra - HIGH_CHAKRA_START) / (HIGH_CHAKRA_FULL - HIGH_CHAKRA_START),
                0.0f, 1.0f);
        float masteredShare = SHIELD_HEALTH_SHARE_MASTER
                + (SHIELD_HEALTH_SHARE_HIGH_CHAKRA_MASTER - SHIELD_HEALTH_SHARE_MASTER) * highChakraTier;
        float share = SHIELD_HEALTH_SHARE_BASE
                + (masteredShare - SHIELD_HEALTH_SHARE_BASE) * this.masteryLevel(ninjaData);
        float chakraShare = Mth.clamp(currentChakra / Math.max(1.0f, ninjaData.getMaxChakra()),
                0.0f, 1.0f);
        float points = player.getMaxHealth() * share * chakraShare;
        ninjaData.setChakra(0.0f);
        ninjaData.setShieldPoints(points);
        applyShield(player, points);

        this.recordMasteryCredit(player, ninjaData, ACTIVATION_MASTERY_CREDIT);

        level.sendParticles(ParticleTypes.ENCHANT, player.getX(),
                player.getY() + player.getBbHeight() / 2.0d, player.getZ(),
                40, 0.5d, 0.7d, 0.5d, 0.05d);
        level.playSound(null, player, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.7f, 0.6f);
    }

    /**
     * The shield is mastered by what it does, so the act of shaping one pays
     * {@link #ACTIVATION_MASTERY_CREDIT} from {@link #performServer} and this records nothing by
     * itself. The bulk of the progress comes from {@link #recordBreakMastery(Player, INinjaData)}.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /**
     * Pays for a shield that has just been shattered, which is where this technique is practised.
     *
     * <p>Called once per shield by the damage handler: the pool is already at zero when it runs, so
     * the same break cannot be paid for twice no matter how many blows land on the same tick.</p>
     */
    public static void recordBreakMastery(Player player, INinjaData ninjaData) {
        Mastery.recordCredit(player, ninjaData, ID, BREAK_MASTERY_CREDIT);
    }

    /**
     * Puts the current pool on the caster's armour, replacing whatever was there before.
     */
    public static void applyShield(Player player, float points) {
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour == null) {
            return;
        }
        armour.removeModifier(SHIELD_MODIFIER_ID);
        armour.addTransientModifier(new AttributeModifier(SHIELD_MODIFIER_ID, "narutomod:chakra_shield",
                points, AttributeModifier.Operation.ADDITION));
    }

    /**
     * Takes the shield off the armour display, used both when it is spent and when it is shattered.
     */
    public static void removeShield(Player player) {
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            armour.removeModifier(SHIELD_MODIFIER_ID);
        }
    }
}
