package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.gameevents.NarutoGameEvents;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.ChakraScaling;
import com.sekwah.narutomod.sounds.NarutoSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Player;

import java.util.List;

public abstract class Ability {

    public Ability() {
    }

    public enum ActivationType {
        INSTANT,
        TOGGLE,
        CHANNELED
    }

    /**
     * A technique the same keys press in more than one way, such as Chakra Charge (tap to raise the
     * meditating clones, hold to draw the chakra yourself). The jutsu menu lists the forms the same
     * way it lists the arms of a combo group: a gold label, the form's name and its own description,
     * instead of one grey paragraph that has to explain both in prose.
     */
    public interface Forms {

        /** @return the forms of this technique, in the order they should be read. */
        List<Form> forms();
    }

    /**
     * One way the keys can be pressed. The label says tap or hold; the id is the technique whose
     * name and description are shown under it.
     */
    public record Form(String labelKey, ResourceLocation abilityId) {
    }

    /**
     * Fallback combo for an ability that has no row in {@link ComboLayout}.
     *
     * <p>The layout is the single source of combos: it is applied to both the addon and the base
     * combo maps, and it is what the menu, the key handler and {@code /jutsu list} read. Addon
     * techniques are expected to be listed there, so this default returns
     * {@code -1} ("no combo") and only the base mod's own techniques can answer with a real value.</p>
     */
    public long defaultCombo() {
        return -1;
    }

    /**
     * When returning different activation types make sure you have the correct methods implemented otherwise certain things may not happen
     * see {@link Toggled} and {@link Channeled}
     * @return
     */
    public abstract ActivationType activationType();

    /**
     * Whether this technique can be switched on, off or put aside from the jutsu menu.
     *
     * <p>The menu is a reference first. A left click asks the server to cast or switch on, and a
     * right click puts any learned technique aside so its combo no longer fires it by accident.
     * Stances that drain chakra every tick are the main reason to do that, but a one-shot cast
     * like a fireball benefits the same way once its keys overlap with something else.</p>
     */
    public boolean isMenuControllable() {
        return this.activationType() == ActivationType.TOGGLE;
    }

    /**
     * Whether the jutsu menu may put this technique aside with a right click.
     *
     * <p>Every learned technique can be put aside by default; the server still refuses casts of
     * a disabled technique from both the menu and the combo. A technique that is offered in the
     * menu purely as a button - the supply chest is opened, not switched on - overrides this to
     * {@code false}: it is clickable, but there is no cast for a right click to block.</p>
     */
    public boolean canBeDisabledFromMenu() {
        return true;
    }

    /**
     * Also tell the player why they can't cast the ability.
     *
     * Handle the activation message in perform.
     *
     * In channeled abilities, this will be triggered every tick. And the charge amount will be increased by 1 each tick.
     *
     * If this fails and is above 0 for charge amount the last successful will call perform.
     *
     * If channeled and chargeAmount is -1, it will either be a minCast (if enabled) or the stop packet is
     * received at the same time. If this returns false then perform will not be called.
     *
     * @param player
     * @param ninjaData
     * @param chargeAmount
     * @return if the jutsu cost was able to be fufilled. If this is true then perform will be triggered.
     */
    public abstract boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount);

    /**
     * Do not overwrite this, use {@link Ability#handleCost(Player, INinjaData, int)}
     *
     * This is just to allow code to call the cost without the charge amount.
     * @param player
     * @param ninjaData
     */
    public boolean handleCost(Player player, INinjaData ninjaData) {
        return handleCost(player, ninjaData, 0);
    }

    /**
     * A technique whose reading is chosen by the Shift the player pressed the cast with. The cast
     * packet carries that modifier because the server's own sneak state is a separate packet and may
     * still be a tick behind on the frame the combo completes; a paid snuff must never become a
     * scatter because of that.
     */
    public interface ShiftCast {
        void castWithShift(Player player, boolean shift);
    }

    /**
     * Whether a toggle may be switched on right now, checked on the server before the stance joins
     * the toggle set. A refusal here costs nothing and leaves no mark or cooldown behind, which is
     * what a mode with a one-off ritual price wants: the reason is shown at the moment the keys are
     * pressed instead of the stance flicking on and straight back off.
     *
     * <p>Most toggles pay purely per tick and need no check; the default allows every one of them.</p>
     *
     * @return false to refuse the switch-on; the implementation is expected to have told the player why.
     */
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        return true;
    }

    /**
     * Whether a new hold of a channelled technique may open at all, asked before the channel exists
     * and before any price is paid.
     *
     * <p>The base loop opens the channel first and only runs {@link #handleCost(Player, INinjaData,
     * int)} on the following upkeep tick. A hold that could never be paid for therefore started,
     * said "you are holding it", and died one tick later with the same "you stopped holding" line as
     * a real release. Checking the cooldown here means such a hold never opens, and the player is
     * told why at the moment the keys are pressed.</p>
     *
     * <p>Only the rules that can be answered without spending anything belong here. The default
     * checks the cooldown; techniques whose opening price is a large share of the bar can override
     * this to answer affordability as well.</p>
     *
     * @return false to refuse the start; the implementation must have told the player why.
     */
    public boolean canStartChannel(Player player, INinjaData ninjaData) {
        if (this instanceof Cooldown cooldown && cooldown.getCooldown() > 0) {
            return !cooldown.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
        }
        return true;
    }

    /**
     * If the ability should say its status in chat
     * @return
     */
    public boolean logInChat() {
        return true;
    }

    /**
     *
     * @return sound to play, if null no sound should be played
     */
    public SoundEvent castingSound() {
       return NarutoSounds.JUTSU_CAST.get();
    }

    /**
     * Sound to play when an ability fails to cast.
     * @return
     */
    public SoundEvent castingFailSound() {
        return NarutoSounds.JUTSU_FAIL.get();
    }

    public String getTranslationKey(INinjaData ninjaData) {
        var resourceKey = NarutoRegistries.ABILITIES.getResourceKey(this);
        return this.getTranslationKey(ninjaData, 0);
    }

    /**
     * If something should be added to the end of the translation string to modify what is said.
     *
     * No longer can replace based on registry name as those are not longer provided by the forge entries.
     * @param ticksActive
     * @return
     */
    public String getTranslationKey(INinjaData ninjaData, int ticksActive) {
        var resourceKey = NarutoRegistries.ABILITIES.getResourceKey(this);
        if(resourceKey.isPresent()) {
            return resourceKey.get().location().toString();
        }
        return "";
    }

    /**
     *
     * @param player the entity casting the jutsu. Will just be players for now. Though may be entity in the future.
     * @param ninjaData
     * @param ticksActive
     */
    public abstract void performServer(Player player, INinjaData ninjaData, int ticksActive);

    /**
     * Do not overwrite this, use {@link Ability#performServer(Player, INinjaData, int)}
     * @param player
     * @param ninjaData
     */
    public void performServer(Player player, INinjaData ninjaData) {
        // While the body runs, its path is on the attribution stack: the minimal percentage floor
        // for every technique is measured against hits dealt inside this call, see TechniqueDamage.
        com.sekwah.narutoaddon.util.TechniqueDamage.run(player, this,
                () -> this.performServer(player, ninjaData, 0));
    }

    /**
     * The price of this technique after mastery, for the affordability check and the payment alike,
     * so the two can never disagree about what fits in the bar. See
     * {@link Mastery#cost(INinjaData, Ability, float)}.
     */
    protected float masteryCost(INinjaData ninjaData, float baseCost) {
        float cost = Mastery.cost(ninjaData, this, baseCost);
        // A larger pool is behind every seal, so a technique drawn from it costs a little more;
        // the same capacity multiplier (k) is paid back as extra flat damage at each technique's
        // flat damage site, see ChakraScaling.factor.
        cost *= ChakraScaling.costFactor(ninjaData);
        Nature element = this.nature();
        if (ninjaData.isSageMode()) {
            cost *= sageModeCostMultiplier();
        }
        if (element != null) {
            String affinity = ninjaData.getNatureAffinity();
            if (affinity != null && !affinity.isEmpty()) {
                cost *= element.getSerializedName().equals(affinity) ? 0.9f : 1.1f;
            }
        }
        // Armour chakra-efficiency is applied last, after every other price rule, so the cap in the
        // armour event is the cap the caster actually sees.
        cost *= ninjaData.getTechniqueCostMultiplier();
        return cost;
    }

    /**
     * The element this technique belongs to, or null for techniques that are not elemental (the
     * eyes, the clones, plain taijutsu). Read by {@link #masteryCost} to apply the caster's innate
     * affinity: a tenth off the element they were born to and a tenth on the rest.
     */
    public Nature nature() {
        return null;
    }

    /**
     * How much Sage Mode takes off this technique's chakra price. The default fifth off (0.8) is the
     * ordinary nature-energy discount; the tailed beast techniques are built on the beast's chakra
     * already sitting in the vessel, so a sage in that state pays half.
     */
    protected float sageModeCostMultiplier() {
        return 0.8f;
    }

    /** How far this technique has been mastered, from zero to just under one. */
    public float masteryLevel(INinjaData ninjaData) {
        return Mastery.level(ninjaData, this);
    }

    /** The cooldown that gates this technique, in ticks, or zero when it has none. */
    private int cooldownTicks() {
        return this instanceof Cooldown cooldown ? cooldown.getCooldown() : 0;
    }

    /** At or below this cooldown a cast is worth one ordinary unit of practice. */
    private static final int NORMAL_COOLDOWN_TICKS = 190;

    /**
     * How much one successful cast of this technique is worth towards its mastery.
     *
     * <p>The mastery curve is the same for every technique, so a technique held back by a long
     * cooldown used to need exactly as many casts as a fireball - and at ten minutes per cast that
     * came to ninety-four hours for a single bar. A cast of a slow technique is worth more instead:
     * the value is chosen so that no technique needs much more than an hour and a half of casting
     * however long its cooldown. Fast techniques keep the ordinary rate, because a technique that is
     * used constantly is meant to be trained by using it.</p>
     */
    public float masteryGain() {
        int cooldown = cooldownTicks();
        if (cooldown <= NORMAL_COOLDOWN_TICKS) {
            return 1.0f;
        }
        return cooldown / (float) NORMAL_COOLDOWN_TICKS;
    }

    /**
     * Records one successful cast of this technique, which is the only thing that moves mastery
     * forward. Called from the cast sites once a cast has actually gone through, never per tick.
     */
    public void recordMastery(Player player, INinjaData ninjaData) {
        // A cast that reported it produced nothing (a tap shorter than the charge, an excavation
        // that found no ore, a clone that never formed) is not practice.
        if (!com.sekwah.narutoaddon.bridge.CastResult.counted(player, this)) {
            return;
        }
        Mastery.recordCast(player, ninjaData, this);
        NarutoAdvancements.onTechniqueCast(player, ninjaData, this);
        // Residual force: a technique leaves a little of itself in the next blow. The mark is what
        // the melee hook reads; it is refreshed by every cast so the reward belongs to the last one.
        if (SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), "mechanic:residual_force")) {
            player.getPersistentData().putLong("narutomod:residual_force_until",
                    player.level().getGameTime() + 100L);
        }
    }

    /**
     * Records mastery that is earned by what a technique does rather than by the act of casting it,
     * measured in cast-equivalents. Used by the channelled techniques that gather a resource: they
     * call it as they work with the resource they actually produced, and leave
     * {@link #recordMastery(Player, INinjaData)} empty so a tap is not a cast. See
     * {@link Mastery#recordCredit(Player, INinjaData, Ability, float)}.
     *
     * <p>A squad of clones makes a held stance work harder and also teaches it faster: the copies
     * wear the same body, so the caster practises on many bodies at once. The credited fraction is
     * the very same {@code cloneModeLoad} that steepens the mode's ramp (see
     * {@link com.sekwah.narutoaddon.abilities.CloneModeStrain}), so the extra fatigue and the extra
     * practice always come together and a mastered squad keeps paying almost nothing for the
     * convenience. One-off casts are deliberately left alone: only sustained work is shared.</p>
     */
    protected void recordMasteryCredit(Player player, INinjaData ninjaData, float credit) {
        float cloneLoad = ninjaData == null ? 0.0f : Math.max(0.0f, ninjaData.getCloneModeLoad());
        Mastery.recordCredit(player, ninjaData, this, credit * (1.0f + cloneLoad));
    }

    /**
     * How far a cast of this technique carries as a game event, roughly its loudness. The default is
     * the ordinary cast; quiet techniques return zero (they are not heard at all) and the big ones
     * return a radius of their own. See {@link #emitNoise(Player)}.
     */
    public int noiseRadius() {
        return 16;
    }

    /**
     * Tells the world that this technique was cast, so sculk sensors, shriekers and the warden can
     * hear it. A silence stance cancels the event before it leaves the player (see
     * {@code GameEventDispatcherMixin}), and a quiet technique never posts one in the first place.
     */
    public void emitNoise(Player player) {
        int radius = this.noiseRadius();
        if (radius <= 0 || !NarutoConfig.jutsuLoudnessEnabled) {
            return;
        }
        var event = radius >= NarutoGameEvents.BOOM_RADIUS
                ? NarutoGameEvents.JUTSU_BOOM.get()
                : NarutoGameEvents.JUTSU_CASTING.get();
        player.level().gameEvent(player, event,
                player.position().add(0, player.getEyeHeight() * 0.7, 0));
    }

    /**
     * Cast-equivalents a sustained technique earns for every tick it is actually up, so fifteen
     * seconds of it running is worth one cast. A stance, a channel or a mode is lived in rather than
     * cast in a moment, and paying mastery per bare activation would reward flicking it on and off
     * instead of using it; these techniques call
     * {@link #recordMasteryCredit(Player, INinjaData, float)} with this amount each active tick and
     * leave {@link #recordMastery(Player, INinjaData)} empty.
     */
    public static final float MASTERY_CREDIT_PER_TICK = 1.0f / (15.0f * 20.0f);

    /**
     * What one tick of an elemental breath is worth towards its mastery.
     *
     * <p>A breath is different from every other channel: it is not a stance that is switched on and
     * then plays itself, it has to be aimed and held by the caster while it burns chakra. At the old
     * rate (the general {@link #MASTERY_CREDIT_PER_TICK}) reaching the halfway point took twenty
     * minutes of continuous holding, so the technique that is most useful for furnaces and cooking
     * was also the slowest to improve. This rate makes one second of held flame worth roughly a quarter
     * an ordinary cast: the halfway point lands at about two and a half minutes of real breathing,
     * and the last quarter at about eleven.</p>
     */
    public static final float BREATH_MASTERY_CREDIT_PER_TICK = 1.0f / (2.0f * 20.0f);

    public interface Toggled {

        /**
         *
         * For if abilities need to do anything client side (atm its only triggered with toggle to stop a spam of packets)
         *
         * @param player
         * @param ninjaData
         */
        void performToggleClient(Player player, INinjaData ninjaData);

    }

    /**
     * Channeled and charged abilities are handled the same way as there is so much overlap.
     */
    public interface Channeled {

        /**
         * If the jutsu is not channeled at all, should the jutsu activate? Stops abilities like the channeling activating for a single tick.
         *
         * @return
         */
        default boolean canActivateBelowMinCharge() {
            return true;
        }

        /**
         * If to use the charged translation strings instead of charged.
         *
         * This alters if the chat should show the ability as stopped or activated or charged and cast.
         *
         * @return
         */
        default boolean useChargedMessages() {
            return false;
        }

        /**
         * In case of other use cases where you don't want the messages. for custom states e.g. substitution.
         * @return
         */
        default boolean hideChannelMessages() {
            return false;
        }

        /**
         * Call every tick handleCost passes on server side.
         *
         * This is the main behavior that seperates a "channeled" ability from a "charged" ability as the behaviors are the same.
         *  @param player
         * @param ninjaData
         * @param ticksChanneled
         */
        default void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {}
    }

    public interface HandleEnded {
        /**
         * This will trigger on the player when they are no longer able to cast the ability or when they re-active
         * the ability to cancel it.
         *
         * For now the toggle abilities will return 0, though will return how long they lasted in the future
         * e.g. if a jutsu should hurt you more if it was left on for longer.
         *
         * This will be triggered on ActivationType.TOGGLE and ActivationType.CHARGED.
         *
         * @param player
         * @param ninjaData
         */
        void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive);
    }

    /**
     * A toggle that does something more interesting than switching off when its key is pressed while
     * it is already running. The curse seal is the first of these: the same key opens the first
     * stage, deepens it to the second and lets go.
     */
    public interface Retoggle {

        /**
         * Called instead of turning the toggle off. A false result lets the ordinary switch-off run.
         *
         * @return true when the press was consumed and the toggle must stay in the active set.
         */
        boolean onRetoggle(Player player, INinjaData ninjaData);

        /**
         * The shift-aware reading of the same press. The modifier comes from the cast packet, because
         * the server's own sneak flag is a separate packet and can be a tick behind - the same reason
         * {@link ShiftCast} exists.
         *
         * @return true when the press was consumed and the toggle must stay in the active set.
         */
        default boolean onRetoggle(Player player, INinjaData ninjaData, boolean shift) {
            return onRetoggle(player, ninjaData);
        }
    }

    /**
     * A running stance that a Shift press closes outright, whatever its stage logic would otherwise do.
     *
     * <p>The curse seal deepens to a second stage on a re-press and lets go with Shift. Its combo is a
     * lone one, so the press travels in the base mod's activate packet, which has no modifier field:
     * the client sends this press through the addon packet instead (see {@code ComboModifierMixin}), so
     * the server reads the key the player actually held instead of its own lagging sneak flag. The
     * server-side sneak flag stays as the fallback for the base path.</p>
     */
    public interface ShiftCloses {
    }

    /**
     * A technique that answers the hold arm of its combo on release rather than on press.
     *
     * <p>A hold arm that is not channelled is normally switched on the moment the last key goes
     * down, which is right for a mode that is meant to wrap the caster at once. A stance that is
     * aimed at the world - the living pickaxe, which takes over the next swing - reads better when
     * it starts as the keys are let go, so the caster can aim first and commit after. The client
     * mixin keeps it back until the release, see {@code ComboModifierMixin}.</p>
     */
    public interface HoldRelease {
    }

    /**
     * Interface class to append a cooldown to a jutsu.
     */
    public interface Cooldown
    {

        /**
         * Method to  get the cooldown  value.
         * @return the cooldown specified.
         */
        int getCooldown();

        /**
         * Check if a cooldown exists for this jutus.
         * @param player - the player the jutsu is being cased from.
         * @param ninjaData - the ninjaData capability attached to the player.
         * @param translationKey - the translation key for the jutsu / unique name.
         * @return  return true if a cooldown exists or false if no cooldown exists.
         */
        default boolean checkCooldown(Player player, INinjaData ninjaData, String translationKey) {
            if  (getCooldown() > 0 && ninjaData.getCooldownEvents().containsKey(translationKey)) {
                player.displayClientMessage(Component.translatable("jutsu.fail.cooldown",
                        Component.translatable(translationKey).withStyle(ChatFormatting.YELLOW),
                        Component.literal(String.valueOf((int) Math.ceil(ninjaData.getCooldownEvents().get(translationKey).ticks / 20f))).withStyle(ChatFormatting.YELLOW)
                ), true);
                return  true;
            }
            return  false;
        }

        /**
         * Registers that a cooldown should exist for this jutus and sets a cooldown timer in the NinjaData
         * @param player - the player the jutsu is being cast by.
         * @param ninjaData - the ninjaData capability attached to the player.
         * @param translationKey - the translation key for the jutsu / unique name.
         */
        default void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
            int cooldown = Mastery.reduceCooldown(ninjaData, translationKey, getCooldown());
            if (SixPathsModeAbility.isActive(player)) {
                cooldown = Math.max(1, cooldown / 5);
            }
            if (cooldown > 0)  {
                ninjaData.getCooldownEvents().put(translationKey, new CooldownTickEvent(cooldown));
            }
        }
    }
}
