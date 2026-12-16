package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Six Paths mode: the sage's body opened all the way, held by its chakra upkeep.
 *
 * <p>This is not another eye and not another element. It is what a late eye is for: the nature
 * energy a sage spends a whole fight gathering is poured out at once, and while the upkeep is paid
 * the caster stops being bound by the ground, by wounds, by poison or by an illusion. The price is
 * the whole ritual pool - a hundred nature energy, or seventy-five when Sage is already open - spent
 * in the moment the mode opens - and a rising chakra upkeep on top of it, so the mode never becomes
 * something a ninja simply leaves on.</p>
 *
 * <p>The mode carries up to eight Truth-Seeking Orbs. They are not items: each is a charge written
 * on the caster and spent by the two techniques built on them - {@link GudodamaLaunchAbility} and
 * {@link GudodamaFormAbility} - and by the death save of {@link GudodamaGuardAbility}, whose stance
 * is what holds the orbs as plate. The stock starts empty when the ritual opens and mends one orb
 * every ten seconds while the mode runs; spending the last one does not close the mode, it only
 * leaves the orb arts with nothing to shape until the stock recovers.
 * The mode itself ends when its chakra upkeep can no longer be paid or the stance is dropped. The
 * tags and the flight, the healing and the immunities are enforced in {@code events/SixPathsEvents},
 * because those are consequences of the mode being up rather than things the ability does on a cast.</p>
 *
 * <p>The ritual buys a body that is more than a body: armour, force, pace and a weight that cannot
 * be shoved, all of them growing with mastery, on top of the flight, the mending and the refusal of
 * ordinary techniques. It is the last form of the branch and is meant to stand above any cloak a
 * caster can simply live in - a hundred nature energy and a five-minute wait are what it costs.</p>
 *
 * <p>Once opened, the mode is held by the late eye that opened it: Rinnegan or Tenseigan. The eye
 * stays the key for the whole minute: closing it ends the ritual on the next tick, the same way it
 * ends every other art of that branch. It is not a separate clock a caster can leave running while
 * the eye stops paying.</p>
 */
public class SixPathsModeAbility extends Ability
        implements Ability.Toggled, Ability.HandleEnded, Ability.Cooldown {

    /** Opening the mode is a beacon of chakra; the whole field hears it. */
    @Override
    public int noiseRadius() {
        return 24;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "six_paths_mode");

    /**
     * The extra upkeep the Six Paths Sage combination pays on top of its own body curve. The extra
     * row lives in {@link ModeResourceCurve} as {@code six_paths_sage_extra}: a base of 0.02% of
     * the pool per second plus a ramp of 0.008% per second squared. The body's own row
     * ({@code six_paths_mode}) starts at 1.231% of the pool per second and ramps at 0.00394% per
     * second squared, and the sage pays both curves on top of each other.
     */
    public static final ResourceLocation SAGE_EXTRA_ID =
            new ResourceLocation("narutoaddon", "six_paths_sage_extra");

    /**
     * The ritual's own minute, stamped on opening. The mode is lived in until its chakra runs out;
     * the esoteric arts read this stamp as the window in which they answer to it.
     */
    private static final int DURATION = 1200;

    /** Five minutes before the ritual can be attempted again. */
    private static final int COOLDOWN = 6000;

    /** The mode's own gift on top of the eye's: a far larger pool to spend while it lasts. */
    private static final float BONUS_CHAKRA = 100.0f;

    /** Ticks between healing beats, at no mastery and at full mastery. */
    private static final int REGEN_INTERVAL_BASE = 160;
    private static final int REGEN_INTERVAL_MAX = 100;

    /** Base orbs before mastery; the rest grow with mastery. */
    public static final int BASE_ORBS = 2;

    /** How many Truth-Seeking Orbs the mode hands out at full mastery. */
    public static final int MAX_ORBS = 8;

    /**
     * Ticks between regenerated orbs, at no mastery and at full mastery. The stock used to always
     * come back one orb every 200 ticks (10 s), so a mastered caster refilled at the same pace as a
     * beginner even though they had four times as many orbs and spent them faster. Practising the
     * mode now speeds the halo up: 10 s per orb at the start, 3 s at full mastery.
     */
    public static final int ORB_REGEN_INTERVAL_BASE = 200;
    public static final int ORB_REGEN_INTERVAL_MAX = 60;

    /** Orbs available for this caster, growing from base to max with mastery. */
    public static int maxOrbs(INinjaData ninjaData) {
        float mastery = Mastery.level(ninjaData, ID);
        return Math.max(BASE_ORBS, BASE_ORBS + Math.round(mastery * (MAX_ORBS - BASE_ORBS)));
    }

    /** @return the mastery-scaled pause between the mode's healing beats. */
    public static int regenerationIntervalTicks(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, REGEN_INTERVAL_BASE, REGEN_INTERVAL_MAX);
    }

    /** @return the mastery-scaled pause between two regenerated Truth-Seeking Orbs. */
    public static int orbRegenIntervalTicks(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, ORB_REGEN_INTERVAL_BASE, ORB_REGEN_INTERVAL_MAX);
    }

    /**
     * Game time the ritual's first minute ends. The mode itself lives on its chakra upkeep (see
     * {@code events/SixPathsEvents}); this stamp is what the esoteric arts read as their own window.
     */
    public static final String UNTIL_TAG = "narutomod:six_paths_until";

    /** Tick the mode was opened on, kept so anything that looks back can see how long it has run. */
    public static final String STARTED_TAG = "narutomod:six_paths_started";

    /** Orbs left, spent by the three orb techniques. */
    public static final String ORBS_TAG = "narutomod:six_paths_orbs";

    /** Game time the next orb of the halo is due; cleared with the mode so a relog starts a fresh clock. */
    public static final String NEXT_ORB_TAG = "narutomod:six_paths_next_orb";

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /**
     * Refuses the switch-on before the stance is ever added, so a ritual without a late eye
     * (Rinnegan or Tenseigan) or the required payment leaves no toggle, no mark and no cooldown
     * behind. Without this the mode was switched on first and checked a tick later, and a refused
     * attempt looked like it had opened for one tick before closing.
     */
    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        return hasStarted(player) || checkRitual(player, ninjaData);
    }

    /**
     * The one-off price of opening: the late eye (Rinnegan or Tenseigan), the wait since the last
     * ritual and the nature energy.
     */
    private boolean checkRitual(Player player, INinjaData ninjaData) {
        boolean rinnegan = RinneganAbility.isActive(ninjaData);
        boolean tenseigan = !rinnegan && TenseiganAbility.isActive(ninjaData);
        if (!rinnegan && !tenseigan) {
            player.displayClientMessage(Component.translatable("jutsu.fail.six_paths.eye_required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (rinnegan && !NarutoConfig.rinneganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (tenseigan && !NarutoConfig.tenseiganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.tenseigan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        float ritual = ModeSynergyRules.sixPathsRitualCost(ninjaData);
        if (ninjaData.getSeninMana() < ritual) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senin.notenough",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW),
                    (int) ritual).withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!hasStarted(player) && !checkRitual(player, ninjaData)) {
            return false;
        }
        // The one-off ritual is nature energy and was paid when the mode opened; every tick after it
        // is upkeep on the rising chakra curve, with no regeneration pause refreshed each tick. A
        // sage's body is more expensive to hold together: the combination pays the second curve
        // (six_paths_sage_extra: 0.02% of the pool per second plus its ramp) on top of the mode's
        // own row (six_paths_mode: 1.231% of the pool per second at zero mastery, ramping).
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.isSageMode()) {
            cost += ModeResourceCurve.currentUpkeepPerTick(SAGE_EXTRA_ID, ninjaData);
        }
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 0);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!hasStarted(player)) {
            open(player, ninjaData);
        }
        // The mode is lived in, not cast in a moment, so mastery is paid per tick it is really up.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        // The eye that opened the mode hands out a smaller pool bonus of its own every tick. Asserting
        // the larger one here keeps the mode from quietly losing it whenever the upkeep order favours
        // the eye; the comparison means a bigger bonus from any other source is never cut down.
        ninjaData.setEyeChakraBonus(Math.max(ninjaData.getEyeChakraBonus(), BONUS_CHAKRA));
    }

    /** Pours the collected ritual out in one go: the pool, the tags, the orbs and the arena-wide light. */
    private static void open(Player player, INinjaData ninjaData) {
        // The god's body is one form: the Will of Otsutsuki stance worn on top of the eye cannot stay
        // on the same body. It is dropped through its own end handler so its modifiers and marks are
        // removed in this same step instead of lingering into the mode.
        Ability will = NarutoAbilities.byId(OtsutsukiWillAbility.ID);
        if (will != null) {
            ToggleState.deactivate(player, ninjaData, will);
        }
        // The outer-path shell is the eye's lesser form: a body wearing the Six Paths is not a body
        // carrying a shell, and the shell's own flight lease must go with it. Ending it through its
        // own handler removes its armour, speed and wings in this same step; the Six Paths then lends
        // its own wings, so flight is handed from one form to the other instead of stacking.
        Ability shell = NarutoAbilities.byId(OuterPathArmorAbility.ID);
        if (shell != null && ToggleState.isActive(ninjaData, OuterPathArmorAbility.ID)) {
            ToggleState.deactivate(player, ninjaData, shell);
        }
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();
        data.putLong(UNTIL_TAG, now + DURATION);
        data.putLong(STARTED_TAG, now);
        data.putInt(ORBS_TAG, 0);
        data.remove(NEXT_ORB_TAG);
        ninjaData.setSixPathsOrbs(0);
        ninjaData.setSeninMana(ninjaData.getSeninMana() - ModeSynergyRules.sixPathsRitualCost(ninjaData));
        ninjaData.setEyeChakraBonus(BONUS_CHAKRA);
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    80, 0.9d, 1.1d, 0.9d, 0.12d);
            level.sendParticles(ParticleTypes.SQUID_INK, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    24, 1.2d, 0.6d, 1.2d, 0.02d);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0f, 0.6f);
        }
    }

    /**
     * A stance is mastered by holding it, so the credit is paid from {@link #performServer} and this
     * records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // Only state and tags are kept; the client reads them through the ordinary sync.
    }

    /**
     * Closing the mode takes the ritual's leftovers with it: the tags, the orbs and the pool.
     *
     * <p>The cooldown belongs to a ritual that actually happened. The toggle is switched on first
     * and paid for on the next tick, so a cast refused for a missing eye, an empty nature-energy
     * pool or a lack of chakra also ends here - and charging it the five minutes anyway turned one
     * bad moment into a lockout, which every further attempt then refreshed. Only a mode that was
     * really opened earns the wait.</p>
     */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        boolean wasOpened = hasStarted(player);
        clear(player, ninjaData);
        if (wasOpened) {
            // The minute was the whole allowance; a second ritual has to wait for the eye to recover.
            this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
        }
    }

    /**
     * Removes every trace of the mode from a caster. Public because the event class also has to be
     * able to close a mode it found running without a stance behind it - a relog, a death, a stale
     * tag - and it must not be forced to go through {@link #handleAbilityEnded} to pay a cost.
     */
    public static void clear(Player player, INinjaData ninjaData) {
        CompoundTag data = player.getPersistentData();
        data.remove(UNTIL_TAG);
        data.remove(STARTED_TAG);
        data.remove(ORBS_TAG);
        data.remove(NEXT_ORB_TAG);
        ninjaData.setSixPathsOrbs(0);
        // An active Rinnegan writes its own bonus back this same tick, so the pool never dips on
        // the way out. Tenseigan writes no eye-chakra bonus of its own, so the mode's bonus must go.
        if (!RinneganAbility.isActive(ninjaData)) {
            RinneganAbility.clearBonus(ninjaData);
        }
    }

    /** @return whether the ritual has already been poured out, whether or not the mark is still live. */
    public static boolean hasStarted(Player player) {
        return player.getPersistentData().contains(UNTIL_TAG);
    }

    /** @return whether the mode is up this instant, read from its own clock. */
    public static boolean isActive(Player player) {
        // The base mod's cooldown road registers a cooldown without a player (the addon proxy has
        // none at that point), so this must answer "no" for a missing caster instead of throwing.
        if (player == null || !player.getPersistentData().contains(UNTIL_TAG)) {
            return false;
        }
        INinjaData ninjaData = player.getCapability(com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return ninjaData != null && ToggleState.isActive(ninjaData, ID);
    }

    /** @return the orbs the caster has left, clamped to the mode's own allowance. */
    public static int orbs(Player player) {
        INinjaData ninjaData = player.getCapability(com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        int max = ninjaData != null ? maxOrbs(ninjaData) : MAX_ORBS;
        return Mth.clamp(player.getPersistentData().getInt(ORBS_TAG), 0, max);
    }

    /** Writes the orb count, keeping any other code from putting more out than the mode gave. */
    public static void setOrbs(Player player, int orbs) {
        INinjaData ninjaData = player.getCapability(com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        int max = ninjaData != null ? maxOrbs(ninjaData) : MAX_ORBS;
        int clamped = Mth.clamp(orbs, 0, max);
        player.getPersistentData().putInt(ORBS_TAG, clamped);
        if (ninjaData != null) {
            ninjaData.setSixPathsOrbs(clamped);
        }
    }

    /** Spends one orb and @return how many are left. */
    public static int spendOrb(Player player) {
        int left = orbs(player) - 1;
        setOrbs(player, left);
        return Math.max(0, left);
    }
}
