package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeFlight;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * The outer path worn as a shell: the caster stops being a body and becomes a thing that has to be
 * broken rather than cut.
 *
 * <p>The shell is armour and weight at the same time. It turns half of every blow aside and returns
 * the whole blow to whoever struck it, makes the caster impossible to shove around, and pays for
 * all of it with speed - a caster in the shell walks like a much heavier person, which is the cost
 * of standing in the open and not caring.</p>
 *
 * <p>It also carries the body: while the shell is worn the caster flies, and sneaking sets them down
 * again. The wings are lent through {@link ModeFlight}, so overlapping stances cannot hand out
 * flight that outlives the last one.</p>
 *
 * <p>The attributes are modifiers with stable ids, so nothing stacks if the stance is switched on
 * twice and nothing is left behind if it ends badly. The reduction, the echoed blow and the
 * immunity are read from the mark rather than from the toggle set, so they cannot outlive the shell
 * on a body that lost its capability for a moment.</p>
 */
public class OuterPathArmorAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A shell makes no noise of its own; the blows it takes do. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "outer_armor");

    /** Ticks before the caster's own regeneration resumes after paying for the shell. */
    private static final int CHAKRA_REGEN_DELAY = 10;

    /** The armour the shell adds to the body, in armour points. */
    private static final double ARMOUR_BONUS = 6.0d;

    /** The share of the caster's speed the shell takes away. */
    private static final double SPEED_PENALTY = -0.10d;

    /**
     * The share of an incoming blow that reaches the body inside the shell. The other half is
     * returned to the striker in full, so a five-point hit costs the shell two and a half and the
     * striker five.
     */
    public static final float DAMAGE_MULTIPLIER = 0.50f;

    /**
     * How far ahead the mark is kept. It only has to outlive the tick it was written on; if the
     * stance stops for any reason the mark runs out within a moment and the hooks stop trusting it.
     */
    public static final int MARK_TICKS = 5;

    /** The mark read by {@code RinneganExtraEvents} for the reduction, the echo and the knockback immunity. */
    public static final String UNTIL_TAG = "narutomod:outer_armor_until";

    /**
     * Key the shell uses in the shared flight ledger. The shell is a thing that floats, so it holds
     * the wings for as long as it is worn; the ledger keeps that from turning into permanent flight
     * when another lending stance closes first.
     */
    private static final String FLIGHT_KEY = "outer_armor";

    /** Stable ids, so the same two modifiers are added and taken off rather than piling up. */
    private static final UUID ARMOUR_MODIFIER_ID = UUID.fromString("4b7c2a18-6d3e-4f59-8a1c-2e5d9b0f7c31");
    private static final UUID SPEED_MODIFIER_ID = UUID.fromString("c2e8f4a6-1b7d-4c90-b3e5-8f6a0d2c9b47");

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!super.canStartToggle(player, ninjaData)) {
            return false;
        }
        // Wearing the shell feeds the stance and the eye that wears it once. The gate is the
        // Rinnegan (the handleCost refuses the Six Paths body), so the parent is the eye, not the
        // Sharingan; the stance drains per tick, so the opening is read as mid class.
        ninjaData.addModeStrainSeconds(ID, 2.0f);
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "rinnegan"), 1.0f);
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.rinneganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!RinneganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The shell is the eye's lesser form: the Six Paths body replaces it rather than wearing it.
        // Refusing here also ends a shell that was somehow left running when the mode opened.
        if (SixPathsModeAbility.isActive(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.six_paths",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The shell drains on the shared curve (mastery is already inside it).
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A stance is mastered by the time it is worn, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        applyModifiers(player, ninjaData);
        player.getPersistentData().putLong(UNTIL_TAG,
                player.level().getGameTime() + MARK_TICKS);
        keepFlight(player);
    }

    /**
     * The shell carries the body the way the outer path carries a corpse: while it is worn the
     * caster flies like a creative body, and sneaking sets them down so the stance never becomes a
     * cage. Only {@code mayfly} is lent, never the {@code flying} flag - the client raises and drops
     * flight on a double jump, exactly as creative flight works.
     *
     * <p>The wings go through {@link ModeFlight}, not a private snapshot: the shell can be worn next
     * to the Six Paths or the Tenseigan, and two snapshots would hand out flight that survives the
     * last stance closing.</p>
     */
    private static void keepFlight(Player player) {
        if (player.isShiftKeyDown()) {
            ModeFlight.withdraw(player, FLIGHT_KEY);
        } else {
            ModeFlight.lend(player, FLIGHT_KEY);
        }
    }

    /** Re-applied every tick so a modifier lost to a reload or a respawn comes back with the shell. */
    private void applyModifiers(Player player, INinjaData ninjaData) {
        double armourBonus = Mastery.scaledBonus(ninjaData, this, (float) ARMOUR_BONUS);
        double speedPenalty = Mastery.scaled(ninjaData, this, (float) SPEED_PENALTY,
                (float) (SPEED_PENALTY * 0.5d));

        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            applyModifier(armour, ARMOUR_MODIFIER_ID, "narutomod:outer_armor",
                    armourBonus, AttributeModifier.Operation.ADDITION);
        }
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            applyModifier(speed, SPEED_MODIFIER_ID, "narutomod:outer_armor_speed",
                    speedPenalty, AttributeModifier.Operation.MULTIPLY_TOTAL);
        }
    }

    /** The share of an incoming blow that reaches the body, improving from one half to two fifths. */
    public float damageTaken(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, this, 0.50f, 0.40f);
    }

    /** Keeps the stable modifier current as mastery grows while the shell is worn. */
    private static void applyModifier(AttributeInstance attribute, UUID id, String name,
                                      double amount, AttributeModifier.Operation operation) {
        AttributeModifier existing = attribute.getModifier(id);
        if (existing == null || existing.getAmount() != amount) {
            if (existing != null) {
                attribute.removeModifier(id);
            }
            attribute.addTransientModifier(new AttributeModifier(id, name, amount, operation));
        }
    }

    /**
     * Takes the shell off. Public because the mark-running event also has to do it when the mark
     * outlives the stance for any reason. The wings go back through the shared ledger, so a shell
     * that ends by the mark expiring cannot leave the caster flying.
     */
    public static void removeModifiers(Player player) {
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            armour.removeModifier(ARMOUR_MODIFIER_ID);
        }
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SPEED_MODIFIER_ID);
        }
        ModeFlight.withdraw(player, FLIGHT_KEY);
        player.getPersistentData().remove(UNTIL_TAG);
    }

    /**
     * A stance is mastered by the time it is up, so the credit is paid per active tick from
     * {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The attributes and the mark are synced from the server; the client has nothing to do.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        removeModifiers(player);
    }
}
