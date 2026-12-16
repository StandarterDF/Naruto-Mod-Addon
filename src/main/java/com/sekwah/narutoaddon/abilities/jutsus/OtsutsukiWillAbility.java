package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

public class OtsutsukiWillAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "otsutsuki_will");

    /**
     * Gravity radius at zero mastery, in blocks. Kept for the aura's particle ring; the will no
     * longer lifts bodies (levitation on every mob in reach made the stance a griefing tool).
     */
    public static final double RADIUS_MIN = 12.0d;

    /** Gravity radius at full mastery, in blocks. */
    public static final double RADIUS_MAX = 18.0d;

    /**
     * Body gifts at no mastery and at full mastery: a god's frame, not a champion's. The attack
     * damage pair is Unused - see {@link #attackDamageBonus}.
     */
    private static final double ATTACK_DAMAGE_BONUS_BASE = 18.0d;
    private static final double ATTACK_DAMAGE_BONUS_MAX = 24.0d;
    private static final double MOVEMENT_SPEED_BONUS_BASE = 0.65d;
    private static final double MOVEMENT_SPEED_BONUS_MAX = 0.85d;
    private static final double MAX_HEALTH_BONUS_BASE = 40.0d;
    private static final double MAX_HEALTH_BONUS_MAX = 60.0d;
    private static final double ARMOR_BONUS_BASE = 6.0d;
    private static final double ARMOR_BONUS_MAX = 10.0d;
    private static final double KNOCKBACK_RESIST_BASE = 0.4d;
    private static final double KNOCKBACK_RESIST_MAX = 0.6d;

    /** Share of incoming damage refused while the will is worn, 20% at no mastery and 30% at full. */
    private static final float DAMAGE_REFUSAL_BASE = 0.20f;
    private static final float DAMAGE_REFUSAL_MAX = 0.30f;

    /** How often the body is mended, and how long the regeneration it hands itself lasts. */
    private static final int REGEN_INTERVAL = 20;
    private static final int REGEN_DURATION = 60;

    /**
     * How often the body is fed, and how strong that meal is. Regeneration alone mends slowly and
     * vanilla only lets a player mend out of a full hunger bar, so Saturation is refreshed on its
     * own interval (it is an instant effect: one application per refresh, not a held buff).
     */
    private static final int FED_INTERVAL = 100;
    private static final int FED_DURATION = 20;
    private static final int FED_AMPLIFIER = 2;

    private static final UUID ATTACK_DAMAGE_MODIFIER_ID =
            UUID.fromString("33123000-0000-0000-0000-000000000001");
    private static final UUID MOVEMENT_SPEED_MODIFIER_ID =
            UUID.fromString("33123000-0000-0000-0000-000000000002");
    private static final UUID MAX_HEALTH_MODIFIER_ID =
            UUID.fromString("33123000-0000-0000-0000-000000000003");
    private static final UUID ARMOR_MODIFIER_ID =
            UUID.fromString("33123000-0000-0000-0000-000000000004");
    private static final UUID TOUGHNESS_MODIFIER_ID =
            UUID.fromString("33123000-0000-0000-0000-000000000005");
    private static final UUID KNOCKBACK_MODIFIER_ID =
            UUID.fromString("33123000-0000-0000-0000-000000000006");

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!super.canStartToggle(player, ninjaData)) {
            return false;
        }
        // Wearing the will feeds the mode once. It drains on the curve with no discrete opening
        // price, so the brief's mid/large range is read as mid class.
        ninjaData.addModeStrainSeconds(ID, 2.0f);
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!TenseiganAbility.requireOpen(player, ninjaData, this)) {
            return false;
        }
        // This form is worn on top of Tenseigan, so its curve is added to the eye's own drain.
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(net.minecraft.ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 0);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        applyModifiers(player, ninjaData);
        // A god's body knits itself shut: a slow regeneration, refreshed often enough that it never
        // blinks off while the will is worn.
        if (player.tickCount % REGEN_INTERVAL == 0) {
            player.addEffect(new MobEffectInstance(
                    MobEffects.REGENERATION, REGEN_DURATION, 0, false, false, false));
        }
        // The mending needs a fed body: the Regeneration effect alone is slow, and the natural
        // mending vanilla adds on top only runs while the hunger bar is full. Saturation keeps that
        // bar full, so the caster actually heals through a long fight or a long flight.
        if (player.tickCount % FED_INTERVAL == 0) {
            player.addEffect(new MobEffectInstance(
                    MobEffects.SATURATION, FED_DURATION, FED_AMPLIFIER, true, true, false));
        }

        if (player.level() instanceof ServerLevel level && player.tickCount % 10 == 0) {
            // The reach of the will is shown as a ring, not felt as a lift: mobs are no longer
            // levitated (that turned the stance into a griefing tool), so the radius only decides
            // how far the pale flame licks out from the caster.
            float mastery = Mastery.level(ninjaData, this);
            double radius = RADIUS_MIN + (RADIUS_MAX - RADIUS_MIN) * mastery;
            for (int i = 0; i < 8; i++) {
                double angle = level.random.nextDouble() * Math.PI * 2.0d;
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                        player.getX() + Math.cos(angle) * radius,
                        player.getY() + 0.2d,
                        player.getZ() + Math.sin(angle) * radius,
                        1, 0.0d, 0.15d, 0.0d, 0.0d);
            }
        }

        this.recordMasteryCredit(player, ninjaData, Ability.MASTERY_CREDIT_PER_TICK);
    }

    /**
     * Unused: the flat attack damage bonus is no longer applied anywhere - {@link #applyModifiers}
     * adds only speed, health, armor, toughness and knockback, and the ATTACK_DAMAGE modifier is
     * never added. Kept for reference; only {@link #movementSpeedBonus} is shared with the clones.
     */
    public static double attackDamageBonus(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID,
                (float) ATTACK_DAMAGE_BONUS_BASE, (float) ATTACK_DAMAGE_BONUS_MAX);
    }

    /** @return the movement-speed bonus shared by the caster and their shadow clones. */
    public static double movementSpeedBonus(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID,
                (float) MOVEMENT_SPEED_BONUS_BASE, (float) MOVEMENT_SPEED_BONUS_MAX);
    }

    /** @return the share of incoming damage the will refuses right now, 0.20 … 0.30. */
    public static float damageRefusal(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, DAMAGE_REFUSAL_BASE, DAMAGE_REFUSAL_MAX);
    }

    /** @return the multiplier applied to incoming damage: 0.80 at no mastery, 0.70 at full. */
    public static float incomingDamageFactor(INinjaData ninjaData) {
        return 1.0f - damageRefusal(ninjaData);
    }

    private static void applyModifiers(Player player, INinjaData ninjaData) {
        // Damage is the mode-wide percent in ModePower; the will keeps its speed, health and plate.
        setModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), MOVEMENT_SPEED_MODIFIER_ID,
                "narutoaddon:otsutsuki_will_speed", movementSpeedBonus(ninjaData),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
        setModifier(player.getAttribute(Attributes.MAX_HEALTH), MAX_HEALTH_MODIFIER_ID,
                "narutoaddon:otsutsuki_will_health",
                Mastery.scaled(ninjaData, ID, (float) MAX_HEALTH_BONUS_BASE, (float) MAX_HEALTH_BONUS_MAX),
                AttributeModifier.Operation.ADDITION);
        // A god's body also shrugs off the ordinary: plate of its own, and a stance that does not
        // stumble when something hits it.
        setModifier(player.getAttribute(Attributes.ARMOR), ARMOR_MODIFIER_ID,
                "narutoaddon:otsutsuki_will_armor",
                Mastery.scaled(ninjaData, ID, (float) ARMOR_BONUS_BASE, (float) ARMOR_BONUS_MAX),
                AttributeModifier.Operation.ADDITION);
        setModifier(player.getAttribute(Attributes.ARMOR_TOUGHNESS), TOUGHNESS_MODIFIER_ID,
                "narutoaddon:otsutsuki_will_toughness",
                Mastery.scaled(ninjaData, ID, 2.0f, 4.0f),
                AttributeModifier.Operation.ADDITION);
        setModifier(player.getAttribute(Attributes.KNOCKBACK_RESISTANCE), KNOCKBACK_MODIFIER_ID,
                "narutoaddon:otsutsuki_will_knockback",
                Mastery.scaled(ninjaData, ID, (float) KNOCKBACK_RESIST_BASE, (float) KNOCKBACK_RESIST_MAX),
                AttributeModifier.Operation.ADDITION);
    }

    /** Replaces a mastery-scaled modifier without changing its stable id or stacking it. */
    private static void setModifier(AttributeInstance attribute, UUID id, String name, double amount,
                                    AttributeModifier.Operation operation) {
        if (attribute == null) {
            return;
        }
        AttributeModifier existing = attribute.getModifier(id);
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1.0E-6d) {
            return;
        }
        if (existing != null) {
            attribute.removeModifier(id);
        }
        attribute.addTransientModifier(new AttributeModifier(id, name, amount, operation));
    }

    public static void removeModifiers(Player player) {
        AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null) {
            attack.removeModifier(ATTACK_DAMAGE_MODIFIER_ID);
        }
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(MOVEMENT_SPEED_MODIFIER_ID);
        }
        AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.removeModifier(MAX_HEALTH_MODIFIER_ID);
        }
        AttributeInstance armor = player.getAttribute(Attributes.ARMOR);
        if (armor != null) {
            armor.removeModifier(ARMOR_MODIFIER_ID);
        }
        AttributeInstance toughness = player.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (toughness != null) {
            toughness.removeModifier(TOUGHNESS_MODIFIER_ID);
        }
        AttributeInstance knockback = player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (knockback != null) {
            knockback.removeModifier(KNOCKBACK_MODIFIER_ID);
        }
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        removeModifiers(player);
        player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
    }

    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    public static boolean isActive(INinjaData ninjaData) {
        return ninjaData != null && ToggleState.isActive(ninjaData, ID);
    }
}
