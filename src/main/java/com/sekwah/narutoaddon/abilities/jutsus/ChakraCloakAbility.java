package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * A shell of chakra worn over the skin: armour that is not armour, and a hand that hits harder
 * because the chakra is in it.
 *
 * <p>The cloak is a full-body commitment. There is no room in it for shaping another technique -
 * while the mark is up the caster's other casts are refused, see {@link #UNTIL_TAG} - and it leaks
 * chakra every tick, so it is something to put on when the fight has already started rather than
 * something to walk around in. In exchange the caster is harder to cut and hits harder, and cannot
 * be lit up as a target while the chakra burns over them.</p>
 *
 * <p>The armour gift rides on a transient attribute modifier rather than an effect because it has
 * to survive a milk bucket and cannot be stacked: the stable id is re-applied every tick, so a lost
 * modifier (a reload, a respawn) comes back with the stance. Damage is no longer an attribute bonus
 * - the whole blow is scaled by ModePower - and speed is owned by ModeHasteRules.</p>
 *
 * <p>The shell's speed no longer comes from a private unarmed cap. It contributes one intermediate
 * body slot to {@link com.sekwah.narutoaddon.abilities.ModeHasteRules}, which sums every stance and
 * writes a single capped attack-speed modifier once per tick.</p>
 */
public class ChakraCloakAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** The chakra shell is a quiet thing; nothing about wearing it carries through the world. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "chakra_cloak");

    @Override
    protected float sageModeCostMultiplier() {
        return 0.5f;
    }

    /**
     * The mark that says the cloak is up. It is also the contract with the parent: while it is in the
     * future no other technique may be started by this caster.
     */
    public static final String UNTIL_TAG = "narutomod:chakra_cloak_until";

    /** Stable ids, so the same modifiers are added and taken off rather than stacking. */
    private static final UUID ARMOUR_MODIFIER_ID = UUID.fromString("3f6c2a71-5d84-4b19-8e07-2a9c4f6b1d58");
    private static final UUID DAMAGE_MODIFIER_ID = UUID.fromString("b7e4d190-8c26-4f53-a1b9-6e3d7c0a9254");

    /** Armour at no mastery and once the cloak is fully practised. */
    private static final double ARMOUR_BONUS = 8.0d;
    private static final double ARMOUR_BONUS_MAX = 12.0d;
    // Unused: damage is the mode-wide percent (ModePower), not an attribute bonus.
    private static final double DAMAGE_BONUS = 4.0d;
    private static final double DAMAGE_BONUS_MAX = 6.0d;

    /** Chakra paid once to pull the cloak on; holding it is priced by {@link ModeResourceCurve}. */
    private static final float OPEN_COST = 25.0f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** How far ahead the mark is kept while the cloak is worn. */
    private static final int MARK_GRACE = 10;

    /**
     * How long the boons are handed out for. The cloak used to re-apply a two-second effect every
     * tick, so the HUD never showed more than 0:02 and the client re-sent the effect packet 80 times
     * a second; a long effect refreshed every half second keeps the timer honest and the icon still.
     */
    private static final int EFFECT_DURATION = 400;

    /** How often the worn effects are refreshed: every half second, not every tick. */
    private static final int EFFECT_REFRESH = 10;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!com.sekwah.narutoaddon.util.CloakEntry.gateAllowsCloak(player, ninjaData, this)) {
            return false;
        }
        if (!ToggleState.isActive(ninjaData, ID) && !checkProgression(player, ninjaData)) {
            return false;
        }
        return super.canStartToggle(player, ninjaData);
    }

    private static boolean checkProgression(Player player, INinjaData ninjaData) {
        if (ProgressionRules.canActivateChakraCloak(ninjaData)) {
            return true;
        }
        player.displayClientMessage(Component.translatable("jutsu.fail.chakra_cloak.progression")
                .withStyle(ChatFormatting.RED), true);
        return false;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= player.level().getGameTime();
        if (opening && !checkProgression(player, ninjaData)) {
            return false;
        }
        // The opening seal keeps its old price and pause; every tick after it pays the rising curve
        // with no pause, so the body's regeneration stays on until the curve outgrows it.
        float cost = opening ? this.masteryCost(ninjaData, OPEN_COST)
                : ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, opening ? CHAKRA_REGEN_DELAY : 0);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A stance is mastered by the time it is worn, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        long now = player.level().getGameTime();
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= now;
        if (opening) {
            // The shell has no room to shape a copy: the caster's clones are dismissed and the modes
            // it leaves no room for are switched off on the next player tick.
            com.sekwah.narutoaddon.util.CloakEntry.opened(player,
                    com.sekwah.narutoaddon.util.CloakEntry.STAGE_CHAKRA);
        }
        applyModifiers(player, ninjaData); // armour only; damage is the mode-wide percent, speed is ModeHasteRules
        // The chakra burning over the body hides it from anything that would mark it out.
        player.removeEffect(MobEffects.GLOWING);
        if (opening || player.tickCount % EFFECT_REFRESH == 0) {
            // Ambient off and visible, so the boons show on the HUD with an honest timer instead of
            // being invisible and endlessly re-created. Damage is not a Strength effect any more: the
            // whole blow is scaled by ModePower.
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, EFFECT_DURATION, 1, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, EFFECT_DURATION, 0, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, EFFECT_DURATION, 0, false, false, true));
        }
        player.getPersistentData().putLong(UNTIL_TAG, now + MARK_GRACE);

        if (player.level() instanceof ServerLevel level) {
            if (opening) {
                level.sendParticles(ParticleTypes.FLAME, player.getX(),
                        player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                        30, 0.5d, 0.8d, 0.5d, 0.02d);
                level.playSound(null, player, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.6f, 1.4f);
            } else if (player.tickCount % 4 == 0) {
                level.sendParticles(ParticleTypes.FLAME, player.getX(),
                        player.getY() + player.getBbHeight() * 0.7d, player.getZ(),
                        2, 0.3d, 0.45d, 0.3d, 0.01d);
            }
        }
    }

    /** Re-applied every tick so a lost modifier comes back and mastery keeps both amounts current. */
    private void applyModifiers(Player player, INinjaData ninjaData) {
        double armourBonus = Mastery.scaled(ninjaData, this,
                (float) ARMOUR_BONUS, (float) ARMOUR_BONUS_MAX);

        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            applyModifier(armour, ARMOUR_MODIFIER_ID, "narutomod:chakra_cloak",
                    armourBonus, AttributeModifier.Operation.ADDITION);
        }
    }

    /** Keeps the stable modifier current as mastery grows while the cloak is worn. */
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
     * Takes the cloak off the caster's attributes. Used when the stance ends and when a mark is
     * found to have expired without the stance (a death, a relog).
     */
    public static void removeModifiers(Player player) {
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            armour.removeModifier(ARMOUR_MODIFIER_ID);
        }
        AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            damage.removeModifier(DAMAGE_MODIFIER_ID);
        }
        // Speed is owned by ModeHasteRules and falls off on the next tick when this stance closes.
    }

    /** Whether the cloak is currently worn, asked by anything that leans on the stance. */
    public static boolean isActive(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /**
     * Whether the cloak leaves room in the body for another technique to start. There is no room in
     * a full-body shell for shaping: the tailed cloak pulled over it, the beast bomb thrown from
     * that tail, the sage pair that burns nature energy rather than shaping chakra - the charging
     * and the mode, which the canon wears together with the beast - and the light utility arts
     * that shape nothing - the charge, the fist, the dash, the leap, the double jump and the water
     * walk, everything in the utility package. The Senrigan freecam is let through as well: it has
     * to reach its own entry gate, which closes the cloak instead of stacking a hidden body mode
     * underneath the camera.
     *
     * <p>On top of those old exceptions the shell now has a narrow allow-list: the thin cloak can
     * hold a Rasengan, the tailed and settled cloaks a Rasengan or a Rasenshuriken. Everything else
     * stays refused, and the parent's cast handlers say which one was turned away. The stage comes
     * from the active body modes, not just this ability's mark: the settled cloak closes the chakra
     * cloak it grew out of, so a mark-only check would have let every technique through it.</p>
     *
     * <p>The settled cloak (stage 3, the perfect cloak worn by agreement) is not the same closed
     * shell as the first two forms: it keeps clones, eyes and other stances and leaves the hands
     * free for every technique. Only stages 1 and 2 refuse casts.</p>
     */
    public static boolean leavesRoomFor(Player player, Ability ability) {
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        int stage = ModeSynergyRules.cloakStage(ninjaData);
        if (!isActive(player) && stage == 0) {
            return true;
        }
        if (stage == com.sekwah.narutoaddon.util.CloakEntry.STAGE_PERFECT) {
            return true;
        }
        // Kai is allowed through: a body caught in an illusion has to be able to break it, and a
        // cloak that refused the one cast that frees the caster would trap them in it.
        if (ability instanceof ChakraCloakAbility || ability instanceof TailedCloakAbility
                || ability instanceof DividedCloakAbility || ability instanceof PerfectCloakAbility
                || ability instanceof TailedBallAbility
                || ability instanceof SageModeAbility
                || ability instanceof SenjutsuChargingAbility
                || ability instanceof SenriganFreecamAbility
                || ability instanceof KaiAbility
                || ability.getClass().getPackageName()
                        .equals("com.sekwah.narutoaddon.abilities.utility")) {
            return true;
        }
        return ModeSynergyRules.cloakAllowsTechnique(ninjaData, ability);
    }

    /** A stance is mastered by the time it is up, so the credit is paid per tick above. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The attributes are synced from the server, so there is nothing to do on the client.
    }

    /** Dropping the cloak takes its mark and its armour with it. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        player.getPersistentData().remove(UNTIL_TAG);
        removeModifiers(player);
        player.removeEffect(MobEffects.MOVEMENT_SPEED);
        player.removeEffect(MobEffects.DAMAGE_RESISTANCE);
        player.removeEffect(MobEffects.REGENERATION);
    }
}
