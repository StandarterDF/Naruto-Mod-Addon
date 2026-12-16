package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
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
 * Susanoo: the ribcage of a god, worn as a stance.
 *
 * <p>The Mangekyo's answer to being hit. While the eye holds it the caster is wrapped in the first,
 * bare stage of the construct - nothing but ribs of chakra and a will in front of them - and blows
 * land on that instead of on the body. It is a guard, not a weapon: this stage has no arms, takes no
 * step and strikes nothing, which is what keeps it a decision to stand in one place rather than a
 * second way to fight.</p>
 *
 * <p>The guard is a pool, not a rule: chakra stands around the body as a shell, every blow spends it
 * point for point, and while the ribs stand the shell mends itself back to full. A shell that is spent
 * breaks - the rest of that blow reaches the body and the guard stays down for a moment - which is
 * what makes a fight able to crack it. Even a spent shell still holds the line, though: one blow can
 * never carry more than a quarter of the caster's health past the bare ribs, or a tenth past the black
 * cage (see {@link #MAX_HIT_SHARE} and {@link #KAGUTSUCHI_MAX_HIT_SHARE}). Its size is bought with the
 * eye itself: a fresh Sharingan holds a thin shell, a mastered one a deep one, from {@link #SHIELD_BASE}
 * up to {@link #SHIELD_BASE} + {@link #SHIELD_MASTERY_BONUS}.</p>
 *
 * <p>It is priced in two parts. Opening the ribcage costs a deep breath of chakra, and every tick
 * after that costs a rising trickle, so it can be held through a fight but not through a war. On top
 * of that it is paid for in the eye itself: the residual strain the stance carries (the ledger
 * {@code NinjaData.tickModeStrain} keeps for it) burns the eye out once it passes
 * {@link #BURNOUT_BASE_STRAIN} plus {@link #BURNOUT_MASTERY_STRAIN} times the Sharingan mastery -
 * there is no clock, only fatigue, and the stance does not close the Sharingan for the caster. The
 * damage the shell soaks up is enforced in {@code SharinganAdvancedEvents} on
 * {@code LivingDamageEvent} - after armour and every other reduction, because the pool stands in for
 * health and must be spent on the health the body would actually have lost, not on the raw number
 * the blow arrived with.</p>
 */
public class SusanooAbility extends Ability implements Ability.Toggled, Ability.HandleEnded, Ability.Retoggle {

    /** A cage of chakra this size is felt before it is seen. */
    @Override
    public int noiseRadius() {
        return 16;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "susanoo");

    /**
     * Game time at which the ribs stop catching blows. Refreshed every active tick and read by
     * {@code SharinganAdvancedEvents}; the two ticks of slack mean a missed tick does not drop the
     * guard for a moment.
     */
    public static final String UNTIL_TAG = "narutomod:susanoo_until";

    /** Game time the ribcage was opened, which is what the burnout is counted from. */
    public static final String SINCE_TAG = "narutomod:susanoo_since";

    /** Chakra paid once to raise the ribs; standing them is priced by {@link ModeResourceCurve}. */
    private static final float OPENING_COST = 60.0f;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /**
     * The accumulated strain at which the eye burns out, on top of the mastery share: the ledger
     * {@code NinjaData.tickModeStrain} keeps for this stance is measured against
     * {@link #BURNOUT_BASE_STRAIN} + {@link #BURNOUT_MASTERY_STRAIN} * Sharingan mastery. A fresh
     * eye burns out at 120 strain-seconds, a mastered one at 300.
     */
    private static final float BURNOUT_BASE_STRAIN = 120.0f;
    private static final float BURNOUT_MASTERY_STRAIN = 180.0f;

    /** What the burnt eye pays afterwards: ten seconds of seeing nothing at all. */
    private static final int BURNOUT_BLIND_TICKS = 200;

    /**
     * The guard the ribs actually are: a pool of chakra standing in front of the body, spent point
     * for point as blows land and mended back to full while the stance holds. The pool is what makes
     * the construct a shield rather than a flat "nothing gets through", and its size is what the eye
     * buys: a fresh Sharingan holds a thin shell, a mastered one a deep one.
     */
    public static final String SHIELD_TAG = "narutomod:susanoo_shield";

    /** Game time before which a broken guard stays down and does not start mending again. */
    private static final String SHIELD_HOLD_TAG = "narutomod:susanoo_shield_hold_until";

    /** How much the guard holds with no Sharingan mastery at all: two health bars' worth. */
    private static final float SHIELD_BASE = 40.0f;

    /** Extra guard bought by mastering the eye: 40 at no mastery, 160 when fully mastered. */
    private static final float SHIELD_MASTERY_BONUS = 120.0f;

    /** How much of the pool mends each second at no mastery, and the extra a mastered eye adds. */
    private static final float SHIELD_REGEN_BASE = 2.0f;
    private static final float SHIELD_REGEN_MASTERY_BONUS = 4.0f;

    /**
     * The most health one blow may take while the bare ribs stand: a quarter of the caster's
     * maximum. The shell itself is not changed by this - it is still spent point for point - but a
     * single burst that outgrows the pool can no longer carry the body with it: the ribs are the one
     * thing the construct is for, so they hold the line under the caster even once they are spent.
     *
     * <p>The black cage is a stage further and holds harder, see
     * {@link #KAGUTSUCHI_MAX_HIT_SHARE}.</p>
     *
     * <p>Damage that bypasses invulnerability (the void, {@code /kill}) is left alone: those are the
     * ways out of the world, and a guard must not turn them into a hundred small steps.</p>
     */
    public static final float MAX_HIT_SHARE = 0.25f;

    /**
     * The same ceiling with the black flame pulled over the ribs: a tenth of the caster's maximum.
     * The second stage is the one that is actually worn to fight in, so it is the one that has to
     * refuse burst damage properly.
     */
    public static final float KAGUTSUCHI_MAX_HIT_SHARE = 0.10f;

    /** @return the most health one blow may take from this caster while the ribs stand. */
    public static float maxHitDamage(Player player, boolean kagutsuchi) {
        return player.getMaxHealth() * (kagutsuchi ? KAGUTSUCHI_MAX_HIT_SHARE : MAX_HIT_SHARE);
    }

    /** A broken guard must be reforged before it starts mending: three seconds down to two. */
    private static final int SHIELD_REGEN_DELAY_TICKS_BASE = 60;
    private static final int SHIELD_REGEN_DELAY_TICKS_MAX = 40;

    /**
     * How many armour points the bar is shown with when the pool is full. It is a bar, not a second
     * layer of iron: the pool itself soaks the damage, and the armour display is only there so the
     * caster can watch the shell being eaten away.
     */
    private static final double SHIELD_ARMOUR_DISPLAY = 10.0d;

    /** Fixed id for the display modifier, so it can be replaced instead of piling up. */
    private static final UUID SHIELD_MODIFIER_ID =
            UUID.fromString("c4e1a7d2-5b63-4f08-9a71-2d3f8c6b0e54");

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.sharinganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SharinganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        // A stance is paid for on the first tick it is up, before anything has been written. After
        // that the mark from the previous tick is still fresh, which is what tells the two apart.
        CompoundTag data = player.getPersistentData();
        boolean opening = !data.contains(SINCE_TAG)
                || data.getLong(UNTIL_TAG) < player.level().getGameTime();
        float cost = opening ? this.masteryCost(ninjaData, OPENING_COST)
                : ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, opening ? CHAKRA_REGEN_DELAY : 0);
        if (opening) {
            // Raising the ribs for the first time feeds the stance and the eye that wears it once.
            // The opening price is 60, which the strain scale reads as mid class.
            ninjaData.addModeStrainSeconds(ID, 2.0f);
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 1.0f);
        }
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        long now = level.getGameTime();

        if (!data.contains(SINCE_TAG)) {
            data.putLong(SINCE_TAG, now);
            // A freshly raised ribcage comes up whole: the guard is a shell of chakra, and the shell
            // is full the moment it is shaped.
            data.putFloat(SHIELD_TAG, shieldMax(ninjaData));
            data.remove(SHIELD_HOLD_TAG);
            level.playSound(null, player, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.9f, 0.6f);
        }
        data.putLong(UNTIL_TAG, now + 2L);

        // Mastery is earned by standing in the ribs, not by flicking them up.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        mendGuard(player, ninjaData, data, now);

        // The eye gives out on accumulated fatigue, not on a clock: the strain ledger NinjaData
        // keeps for this stance is what the burnout threshold is measured against.
        if (ninjaData.getLiveModeStrainSeconds(ID) >= burnoutThreshold(ninjaData)) {
            this.burnout(player, ninjaData);
        }
    }

    /** The accumulated strain at which the eye burns out: 120 at no Sharingan mastery, 300 mastered. */
    private static float burnoutThreshold(INinjaData ninjaData) {
        return BURNOUT_BASE_STRAIN + BURNOUT_MASTERY_STRAIN * Mastery.level(ninjaData, SharinganAbility.ID);
    }

    // ---------------------------------------------------------------------------------------------
    // The guard: a pool of chakra that soaks blows, breaks, and mends while the ribs stand.
    // ---------------------------------------------------------------------------------------------

    /** How much the shell can hold at this Sharingan mastery: 40 at no mastery, 160 when mastered. */
    public static float shieldMax(INinjaData ninjaData) {
        float mastery = ninjaData == null ? 0.0f : Mastery.level(ninjaData, SharinganAbility.ID);
        return SHIELD_BASE + SHIELD_MASTERY_BONUS * mastery;
    }

    /** @return the pause before a broken shell starts mending again at this Sharingan mastery. */
    public static int shieldRegenDelayTicks(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, SharinganAbility.ID,
                SHIELD_REGEN_DELAY_TICKS_BASE, SHIELD_REGEN_DELAY_TICKS_MAX);
    }

    /** @return what is left of the shell right now, before the next blow. */
    public static float shieldPoints(Player player) {
        return player.getPersistentData().getFloat(SHIELD_TAG);
    }

    /**
     * Takes a blow into the shell. The pool is spent point for point; once it is empty the guard
     * breaks, the rest of the blow reaches the body, and the shell stays down for a moment before it
     * starts mending again. The number handed in is the damage the body was about to lose, i.e. after
     * armour and every other reduction (see {@code SharinganAdvancedEvents#onLivingDamage}).
     *
     * @return the damage left for the body after the shell has taken its share.
     */
    public static float absorb(Player player, INinjaData ninjaData, float damage) {
        if (damage <= 0.0f) {
            return damage;
        }
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();
        float pool = data.getFloat(SHIELD_TAG);
        if (pool <= 0.0f) {
            return damage;
        }
        float absorbed = Math.min(pool, damage);
        float left = damage - absorbed;
        pool -= absorbed;
        if (pool <= 0.0f) {
            pool = 0.0f;
            data.putLong(SHIELD_HOLD_TAG, now + shieldRegenDelayTicks(ninjaData));
            breakGuard(player);
        }
        data.putFloat(SHIELD_TAG, pool);
        showGuard(player, pool, shieldMax(ninjaData));
        return left;
    }

    /**
     * Mends the shell back towards its full size while the ribs stand, after the pause a break costs.
     * The pool is the whole point of the stance, so it is always either full, mending, or broken with
     * the pause still running.
     */
    private static void mendGuard(Player player, INinjaData ninjaData, CompoundTag data, long now) {
        float max = shieldMax(ninjaData);
        float pool = Math.min(data.getFloat(SHIELD_TAG), max);
        if (now >= data.getLong(SHIELD_HOLD_TAG) && pool < max) {
            float mastery = Mastery.level(ninjaData, SharinganAbility.ID);
            float perTick = (SHIELD_REGEN_BASE + SHIELD_REGEN_MASTERY_BONUS * mastery) / 20.0f;
            pool = Math.min(max, pool + perTick);
        }
        data.putFloat(SHIELD_TAG, pool);
        showGuard(player, pool, max);
    }

    /** Puts the pool on the armour display as a bar, so the caster can watch it being eaten away. */
    private static void showGuard(Player player, float pool, float max) {
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour == null) {
            return;
        }
        double wanted = max <= 0.0f ? 0.0d : SHIELD_ARMOUR_DISPLAY * Math.max(0.0f, pool) / max;
        // Half a point at a time: the modifier is only rebuilt when the bar actually moves, not on
        // every tick of mending.
        wanted = Math.round(wanted * 2.0d) / 2.0d;
        AttributeModifier worn = armour.getModifier(SHIELD_MODIFIER_ID);
        if (worn != null && Math.abs(worn.getAmount() - wanted) < 0.02d) {
            return;
        }
        armour.removeModifier(SHIELD_MODIFIER_ID);
        if (wanted > 0.02d) {
            armour.addTransientModifier(new AttributeModifier(SHIELD_MODIFIER_ID,
                    "narutomod:susanoo_guard", wanted, AttributeModifier.Operation.ADDITION));
        }
    }

    /** Takes the shell off the armour display and stops pretending there is a guard at all. */
    private static void hideGuard(Player player) {
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            armour.removeModifier(SHIELD_MODIFIER_ID);
        }
    }

    /** The shell comes apart: a crack, a shower of chakra, and a moment with nothing in front. */
    private static void breakGuard(Player player) {
        player.displayClientMessage(Component.translatable("jutsu.susanoo.guard_broken")
                .withStyle(ChatFormatting.RED), true);
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CRIT,
                    player.getX(), player.getY() + player.getBbHeight() / 2.0d, player.getZ(),
                    36, 0.6d, 0.8d, 0.6d, 0.1d);
            level.playSound(null, player, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.8f, 0.85f);
        }
    }

    /**
     * Seconds the ribs can still stand before the accumulated strain reaches the burnout threshold.
     * The ledger grows at {@code sage * armour / (1 + stance mastery)} strain-seconds per real
     * second while the stance is up - the same factors {@code NinjaData.tickModeStrain} applies -
     * so the headroom is converted back through them. The eye no longer has a clock, so there is no
     * endless case: the answer is always a finite number of seconds.
     */
    public static float remainingHoldSeconds(Player player, INinjaData ninjaData) {
        float headroom = Math.max(0.0f, burnoutThreshold(ninjaData)
                - ninjaData.getLiveModeStrainSeconds(ID));
        float mastery = Math.max(0.0f, Mastery.level(ninjaData, ID));
        float perSecond = ModeSynergyRules.sageUpkeepMultiplier(ninjaData)
                * Math.max(0.0f, ninjaData.getModeStrainMultiplier()) / (1.0f + mastery);
        // A fully discounted build still accumulates a little; the floor only keeps the division
        // finite, and the forecast horizon turns a huge answer into "no suffix" anyway.
        return headroom / Math.max(1.0e-4f, perSecond);
    }

    /**
     * The same press that raised the ribs deepens them instead of letting them go: the first stage
     * opens, the second press pulls the black flame over the same cage, and the third lets it all
     * go. Sneaking always lets go, and the second stage only exists once its node is learned.
     */
    @Override
    public boolean onRetoggle(Player player, INinjaData ninjaData) {
        if (player.isShiftKeyDown()) {
            return false;
        }
        if (ToggleState.isActive(ninjaData, SusanooKagutsuchiAbility.ID)) {
            return false;
        }
        if (!AbilityUnlocks.isUnlocked(ninjaData, SusanooKagutsuchiAbility.ID)) {
            return false;
        }
        ninjaData.getToggleAbilityData().addAbilityStarted(player, ninjaData,
                NarutoAbilities.SUSANOO_KAGUTSUCHI.get());
        return true;
    }

    /**
     * The eye that holds the ribs gives out: the construct goes and the caster is left blind for a
     * while. The Sharingan itself is NOT shut here - only the strain ledger in
     * {@code SharinganAdvancedEvents} closes the eye, and a mastered eye keeps wearing it. The
     * stance is ended here rather than left for the next upkeep to discover, so the mark that soaks
     * damage is gone in the same tick the eye gives out.
     */
    private void burnout(Player player, INinjaData ninjaData) {
        CompoundTag data = player.getPersistentData();
        data.remove(SINCE_TAG);
        data.remove(UNTIL_TAG);
        data.remove(SHIELD_TAG);
        data.remove(SHIELD_HOLD_TAG);
        hideGuard(player);
        // A mastered eye also recovers its sight faster: the burnout is the price of the construct,
        // not a flat tax that punishes practice.
        float mastery = Mastery.level(ninjaData, SharinganAbility.ID);
        int blindTicks = Math.round(BURNOUT_BLIND_TICKS * (1.0f - 0.5f * mastery));
        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,
                blindTicks, 0, false, true));
        player.displayClientMessage(Component.translatable("jutsu.susanoo.burnout")
                .withStyle(ChatFormatting.RED), true);
        ToggleState.clear(ninjaData, ID);
    }

    /** @return whether the caster is standing inside the ribcage right now. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    /**
     * A stance is mastered by the time it is held, so the credit is paid per active tick from
     * {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The ribs are drawn from the server and the guard is read from the mark it leaves.
    }

    /**
     * The ribs are gone, so nothing may keep catching blows for a caster who is no longer inside
     * them. The pool and its display go with the stance; a shell that is not being held is not a
     * shield, it is a bar left on the screen.
     */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        CompoundTag data = player.getPersistentData();
        data.remove(SINCE_TAG);
        data.remove(UNTIL_TAG);
        data.remove(SHIELD_TAG);
        data.remove(SHIELD_HOLD_TAG);
        hideGuard(player);
    }
}
