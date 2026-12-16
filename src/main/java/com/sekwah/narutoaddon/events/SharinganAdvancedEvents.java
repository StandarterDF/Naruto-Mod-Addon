package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.jutsus.AmaterasuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.IzanagiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.IllusoryDoubleAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KotoamatsukamiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TsukuyomiAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.item.HaloHurricaneShurikenItem;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What an open Sharingan does to a body that is being hit, and what the Mangekyo costs the eye.
 *
 * <p>The eye itself is a stance and lives in {@link SharinganAbility}; the read that softens a blow
 * lives in {@link SharinganEvents}. This class is the layer above both, the consequences that need a
 * memory of an earlier hit: the moment after a read in which the caster is already somewhere else,
 * the same hand being read out of the same swing, and the price the deep techniques charge the eye
 * for being used at all.</p>
 *
 * <p>Nothing is remembered here as a field holding an entity. Every mark is a number in the
 * persistent data of the body it belongs to - the caster for the dodge window, the victim for the
 * styles it has been shown, the caster again for the strain and for the ribs - so a mark survives a
 * relog, a dimension change and a server restart, and dies with the body instead of keeping a chunk
 * of the world loaded for as long as it lasts.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class SharinganAdvancedEvents {

    /** Game time at which the eye can read another blow, written by {@link SharinganEvents}. */
    private static final String READ_UNTIL_TAG = "narutomod:sharingan_read_until";

    /** The last read this class has already turned into a dodge window, so one read arms one dodge. */
    private static final String READ_SEEN_TAG = "narutomod:sharingan_read_seen";

    /** Game time at which the caster is still moving in the eye's picture of the fight. */
    private static final String DODGE_UNTIL_TAG = "narutomod:sharingan_dodge_until";

    /**
     * Whether the eye was open on the last pass. The forged black shuriken is held together by the
     * eye itself, so the tick that sees it shut is the tick the weapon has to come apart.
     */
    private static final String EYE_OPEN_TAG = "narutomod:sharingan_eye_open";

    /** How long the picture lasts after a read - one clean step, not a shield. */
    private static final int DODGE_WINDOW_TICKS = 10;

    /** Per attacker: stacks of that attacker's style the victim has been shown. */
    private static final String ADAPT_STACKS_PREFIX = "narutomod:adapt_";

    /** Per attacker: the game time its style was last seen, which is what opens and closes a window. */
    private static final String ADAPT_TICK_PREFIX = "narutomod:adapt_tick_";

    /** One observation window: a style seen again inside two seconds is the same style. */
    private static final int ADAPT_WINDOW_TICKS = 40;

    /** How long an untouched pair is remembered before both marks are dropped. */
    private static final int ADAPT_FORGET_TICKS = 200;

    /** What one read blow is worth off the next one, and how many reads a single style can yield. */
    private static final float ADAPT_PER_STACK = 0.03f;
    private static final int ADAPT_MAX_STACKS = 5;

    /** How much strain the eye carries, and where each threshold sits. */
    private static final String STRAIN_TAG = "narutomod:sharingan_strain";
    private static final String STRAIN_USED_TAG = "narutomod:sharingan_strain_used";
    private static final String STRAIN_SEEN_PREFIX = "narutomod:strain_casts_";
    /** Close threshold with no Sharingan mastery; mastery raises it by {@link #STRAIN_CAPACITY_BONUS}. */
    private static final int STRAIN_CLOSE_AT = 100;
    /** The most the capacity can grow: the clamp for the ledger. */
    private static final int STRAIN_MAX = STRAIN_CLOSE_AT + 60;
    /** Blindness starts at this share of the close threshold. */
    private static final float STRAIN_BLIND_SHARE = 0.8f;
    /** Extra close capacity earned by a fully mastered Sharingan. */
    private static final int STRAIN_CAPACITY_BONUS = 60;
    /** Of the close threshold, how much is left on the books after a forced shutdown. */
    private static final float STRAIN_AFTER_CLOSE_SHARE = 0.6f;
    private static final int STRAIN_BLIND_TICKS = 40;

    /** What one cast of a Mangekyo technique costs the eye, on top of the chakra. */
    private static final int STRAIN_PER_CAST = 8;

    /**
     * At this much Sharingan mastery the ledger no longer blinds the eye at all: neither the warning
     * blindness at the blind threshold nor the blindness a forced shutdown pays. Below it the eye
     * pays both, as the notes promise.
     */
    private static final float BLINDLESS_MASTERY = 0.9f;

    /** What a forced shutdown of the eye costs its sight: ten seconds, halved by mastery. */
    private static final int CLOSE_BLIND_TICKS = 200;

    /** How long the eye rests between single points of recovery. */
    private static final int STRAIN_RECOVERY_TICKS = 100;

    /** How often the strain ledger is walked; a cast lands within a quarter of a second of this. */
    private static final int STRAIN_PASS_TICKS = 5;

    /** How often the style marks are swept for stale pairs. */
    private static final int ADAPT_SWEEP_TICKS = 20;

    /** Unused: how far an illusion pulls a mob's attention away from its caster. The live read is
     * {@link com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility#illusoryTauntRange}. */
    private static final double ILLUSORY_TAUNT_RANGE = 16.0d;

    /**
     * The techniques that cost the eye itself. They are the Mangekyo: everything the Sharingan can
     * do that the ordinary eye cannot, and every one of them is paid for twice - in chakra when it is
     * cast, and in sight when it has been cast too often.
     */
    private static final List<ResourceLocation> MANGEKYO = List.of(
            techniqueId("susanoo"),
            techniqueId("amaterasu"),
            techniqueId("kagutsuchi"),
            techniqueId("tsukuyomi"),
            techniqueId("izanagi"),
            techniqueId("kotoamatsukami"));

    /**
     * The mastery key of an addon technique. Mastery is filed under the ability registry's own
     * namespace, so a technique's {@code ID} constant (several of them still say {@code narutomod})
     * must not be used here: the strain ledger would then count casts of an id nobody writes.
     */
    private static ResourceLocation techniqueId(String path) {
        return new ResourceLocation("narutoaddon", path);
    }

    private SharinganAdvancedEvents() {
    }

    // ---------------------------------------------------------------------------------------------
    // Blows: the dodge window, the ribs, an adapted style, and a decoy that cannot hurt anybody.
    // ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }

        // An illusion has no hands: whatever a tagged copy swings with lands nowhere.
        if (isIllusory(event.getSource().getEntity()) || isIllusory(event.getSource().getDirectEntity())) {
            event.setCanceled(true);
            return;
        }

        // The black cage answers for the caster too: the second stage of the Susanoo sets alight
        // whatever the caster strikes with any weapon. A projectile's flight is not a blow from the
        // hand, so only damage whose direct entity is the caster counts here.
        Entity blowSource = event.getSource().getEntity();
        Entity blowDirect = event.getSource().getDirectEntity();
        // The body behind the blow: the caster's own, or a copy's. A copy's punch carries the
        // caster's black flame exactly as the caster's own does.
        Player blowCaster = com.sekwah.narutoaddon.util.CloneModes.casterOf(blowSource);
        // The forged shuriken is both the Rasenshuriken and this passive: its blows grow with the
        // average of the two masteries, never below the Rasenshuriken's own.
        if (blowSource instanceof Player attacker && attacker != victim && blowDirect == attacker
                && !event.getSource().is(com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes.AMATERASU)
                && attacker.getMainHandItem().is(com.sekwah.narutoaddon.item.NarutoItems.HALO_HURRICANE_SHURIKEN.get())) {
            INinjaData attackerData = attacker.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                    .resolve().orElse(null);
            if (attackerData != null) {
                float forgedMastery = com.sekwah.narutoaddon.abilities.jutsus.HaloHurricaneAbility
                        .combinedMastery(attackerData);
                event.setAmount(event.getAmount() * (1.0f + 0.5f * forgedMastery));
            }
        }
        // The black cage answers for the caster: the second stage of the Susanoo sets alight what the
        // caster strikes with a weapon or with a technique. Ordinary thrown sharen weapons are still
        // not a hand blow, but a fireball, a bone shard or a Rasengan is: see
        // {@link AmaterasuEvents#isTechniqueDamage(DamageSource)}.
        boolean coatedBlow = blowDirect == blowSource
                || AmaterasuEvents.isTechniqueDamage(event.getSource());
        if (blowCaster != null && blowCaster != victim && coatedBlow
                && blowCaster.level() instanceof ServerLevel attackerLevel
                && !AmaterasuEvents.isBurning(victim)) {
            INinjaData attackerData = com.sekwah.narutoaddon.util.CloneModes.dataOf(blowSource);
            if (attackerData != null && SusanooKagutsuchiAbility.isActive(attackerData)) {
                AmaterasuEvents.ignite(attackerLevel, victim, blowCaster);
            }
        }

        if (!(victim instanceof Player player) || player.isSpectator()) {
            return;
        }
        long now = player.level().getGameTime();
        CompoundTag data = player.getPersistentData();

        // The step after a read. It comes before everything else on purpose: a blow inside this
        // window is not reduced, it is somewhere else, so no other rule may take a bite of it first.
        if (!event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && data.getLong(DODGE_UNTIL_TAG) > now) {
            data.remove(DODGE_UNTIL_TAG);
            event.setCanceled(true);
            showDodge(player);
            return;
        }

        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);

        // The black cage answers for the caster: whoever lands a blow on the body inside it catches
        // Amaterasu. Thrown weapons do not count - the fire is the cage's arm, not an archer's.
        if (ninjaData != null && SusanooKagutsuchiAbility.isActive(ninjaData)) {
            Entity attacker = event.getSource().getEntity();
            if (attacker instanceof LivingEntity living && attacker != player
                    && event.getSource().getDirectEntity() == living
                    && !AmaterasuEvents.isBurning(living)
                    && player.level() instanceof ServerLevel level) {
                AmaterasuEvents.ignite(level, living, player);
            }
        }

        if (ninjaData == null || !SharinganAbility.isActive(ninjaData)) {
            return;
        }
        adapt(event, player, data, now);
    }

    /**
     * The Susanoo shell takes a blow at the point where the body would actually lose health.
     *
     * <p>{@link LivingHurtEvent} is fired <b>before</b> armour and enchantments do their work, so a
     * shell fed from there spent its points on the raw number while the body behind it would only
     * ever have lost a fraction of it: with full armour a twenty-point blow arrives as twelve, and a
     * ten-point blow as four, so the shell could burn two or three points for every point of health
     * it actually saved. The pool is meant to stand in for health, so it is spent here, on the damage
     * that survived armour, absorption and every other reduction - the exact number the caster's bar
     * would have lost.</p>
     */
    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim instanceof Player player) || player.level().isClientSide || player.isSpectator()) {
            return;
        }
        if (event.getAmount() <= 0.0f) {
            return;
        }
        long now = player.level().getGameTime();
        CompoundTag data = player.getPersistentData();
        if (data.getLong(SusanooAbility.UNTIL_TAG) <= now) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        float left = SusanooAbility.absorb(player, ninjaData, event.getAmount());
        // The ribs are the one thing the construct is for: no single blow may carry more than a
        // quarter of the caster's health past the bare ribs, or a tenth past the black cage, even
        // once the pool is spent. The ways out of the world (the void, /kill) are exempt - a guard
        // must not turn them into a hundred small steps.
        if (!event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            boolean blackCage = ninjaData != null && SusanooKagutsuchiAbility.isActive(ninjaData);
            left = Math.min(left, SusanooAbility.maxHitDamage(player, blackCage));
        }
        event.setAmount(left);
    }

    /**
     * The same hand hitting the same body inside one observation window is a style, and a style that
     * has been read once is read more cheaply every time after. The first blow of a window costs
     * nothing to learn; the fifth read of the same attacker is where the cap sits.
     */
    private static void adapt(LivingHurtEvent event, Player victim, CompoundTag data, long now) {
        Entity attacker = event.getSource().getEntity();
        if (attacker == null || attacker == victim) {
            return;
        }
        String uuid = attacker.getStringUUID();
        String stacksKey = ADAPT_STACKS_PREFIX + uuid;
        String tickKey = ADAPT_TICK_PREFIX + uuid;

        boolean sameWindow = now - data.getLong(tickKey) <= ADAPT_WINDOW_TICKS;
        int stacks = sameWindow
                ? Math.min(ADAPT_MAX_STACKS, data.getInt(stacksKey) + 1)
                : 1;
        data.putInt(stacksKey, stacks);
        data.putLong(tickKey, now);
        event.setAmount(event.getAmount() * (1.0f - ADAPT_PER_STACK * stacks));
    }

    /** @return whether this entity is one of the illusion's copies rather than a body. */
    private static boolean isIllusory(Entity entity) {
        return entity != null && entity.getPersistentData().getBoolean(IllusoryDoubleAbility.MARK_TAG);
    }

    // ---------------------------------------------------------------------------------------------
    // Per tick: arming the dodge window, the strain ledger, and the seams of the illusion.
    // ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        if (player.isSpectator()) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();

        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        boolean eyeOpen = ninjaData != null && SharinganAbility.isActive(ninjaData);
        // The black shuriken exists only while the eye that forges it is open: the moment the eye
        // shuts - by the caster's own toggle or by the strain ledger burning it out - the weapon
        // comes apart in the hand rather than staying in the pack as a free Amaterasu blade.
        boolean eyeWasOpen = data.getBoolean(EYE_OPEN_TAG);
        if (eyeOpen != eyeWasOpen) {
            data.putBoolean(EYE_OPEN_TAG, eyeOpen);
            if (!eyeOpen) {
                HaloHurricaneShurikenItem.dissolve(player);
            }
        } else if (!eyeOpen && player.tickCount % ADAPT_SWEEP_TICKS == 0) {
            // A closed eye also cannot hold a weapon that was picked up off the ground: the sweep is
            // a cheap net for a shuriken that reached the pack while the eye was already shut.
            HaloHurricaneShurikenItem.dissolve(player);
        }
        if (eyeOpen) {
            armDodge(data, now);
        } else {
            // A closed eye neither reads nor waits to step aside: a window banked before the eye
            // shut must not be spendable minutes later.
            data.remove(DODGE_UNTIL_TAG);
        }

        if (player.tickCount % ADAPT_SWEEP_TICKS == 0) {
            forgetStaleAdaptation(data, now);
        }
        // The ledger only matters while the eye is open or still paying for having been open; a
        // ninja who has never used the Sharingan is not walked every five ticks for nothing.
        boolean strained = eyeOpen || data.getInt(STRAIN_TAG) > 0;
        if (strained && ninjaData != null && player.tickCount % STRAIN_PASS_TICKS == 0) {
            tickStrain(player, ninjaData, data, now);
        }
    }

    /**
     * The read that {@link SharinganEvents} performed leaves a cooldown mark behind. The first time
     * this class sees a new mark, the eye has just finished reading a blow: the caster is already
     * moving in the picture it made, and the next blow to arrive inside the window never lands.
     */
    private static void armDodge(CompoundTag data, long now) {
        long readUntil = data.getLong(READ_UNTIL_TAG);
        if (readUntil <= now || readUntil == data.getLong(READ_SEEN_TAG)) {
            return;
        }
        data.putLong(READ_SEEN_TAG, readUntil);
        data.putLong(DODGE_UNTIL_TAG, now + DODGE_WINDOW_TICKS);
    }

    /**
     * Drops the memory of a pair that has not been seen for ten seconds. A fight is long, a body has
     * many attackers, and a mark that is never cleaned would follow the victim for the rest of the
     * world's life.
     */
    private static void forgetStaleAdaptation(CompoundTag data, long now) {
        for (String key : new ArrayList<>(data.getAllKeys())) {
            if (!key.startsWith(ADAPT_TICK_PREFIX) || now - data.getLong(key) <= ADAPT_FORGET_TICKS) {
                continue;
            }
            data.remove(key);
            data.remove(ADAPT_STACKS_PREFIX + key.substring(ADAPT_TICK_PREFIX.length()));
        }
    }

    /**
     * The eye's ledger of strain: every Mangekyo cast is found by its own cast count rather than by a
     * hook in each technique, so a technique added later only needs its id in {@link #MANGEKYO}. The
     * count is read from mastery, which every cast already moves, and the last number this class saw
     * is what turns a difference into one cast.
     */
    private static void tickStrain(Player player, INinjaData ninjaData, CompoundTag data, long now) {
        float mastery = sharinganMastery(ninjaData);
        float gain = strainGain(mastery);
        boolean running = false;
        for (ResourceLocation technique : MANGEKYO) {
            running |= countCast(ninjaData, data, technique, now, gain);
        }
        // Standing inside the Susanoo is no longer billed here: the payment moved to the mode's own
        // strain ledger (NinjaData.tickModeStrain), which is what SusanooAbility burns out on.

        int strain = data.getInt(STRAIN_TAG);
        if (strain >= blindThreshold(ninjaData) && mastery < BLINDLESS_MASTERY) {
            // Held open above the threshold, the eye stops seeing: refreshed so it stays shut while
            // the strain is still high, and left to run out on its own once it has been rested.
            // A mastered eye also loses its sight for longer when it finally gives. A ninety-percent
            // eye never pays this warning at all.
            int blindTicks = STRAIN_BLIND_TICKS + Math.round(40.0f * mastery);
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,
                    blindTicks, 0, false, false));
        }
        if (strain >= closeThreshold(ninjaData)) {
            closeBurntOutEye(player, ninjaData, data);
            return;
        }

        if (running || now - data.getLong(STRAIN_USED_TAG) < STRAIN_RECOVERY_TICKS) {
            return;
        }
        data.putLong(STRAIN_USED_TAG, now);
        int recovery = 1 + Math.round(2.0f * mastery);
        data.putInt(STRAIN_TAG, Math.max(0, strain - recovery));
    }

    /** How mastered the eye itself is: the whole strain curve is scaled by this. */
    private static float sharinganMastery(INinjaData ninjaData) {
        return Mastery.level(ninjaData, SharinganAbility.ID);
    }

    /** How much strain the eye can carry before it closes: 100 at no mastery, 160 when mastered. */
    private static int closeThreshold(INinjaData ninjaData) {
        return STRAIN_CLOSE_AT + Math.round(STRAIN_CAPACITY_BONUS * sharinganMastery(ninjaData));
    }

    /** Where sight starts failing: four fifths of the close threshold. */
    private static int blindThreshold(INinjaData ninjaData) {
        return Math.round(closeThreshold(ninjaData) * STRAIN_BLIND_SHARE);
    }

    /** The share of a strain point the eye actually pays: 1 at no mastery, near nothing when mastered. */
    private static float strainGain(float mastery) {
        // The first factor is the ordinary training discount; the second is the long tail that makes
        // a ninety-percent eye effectively immune to its own strain. At 0.9 the tax is ~4% of base,
        // so the ledger takes over an hour to fill while the eyes are open.
        return (1.0f - 0.75f * mastery) * Math.max(0.01f, 1.0f - 0.98f * mastery);
    }

    /**
     * Turns one new cast of a technique into strain.
     *
     * <p>A technique the ledger has never seen is recorded without charge: a save made before the
     * ledger existed already holds a history of casts, and billing it all at once would blind a
     * caster the first time they logged in.</p>
     *
     * @return whether a cast was found, in which case the eye is busy and does not rest.
     */
    private static boolean countCast(INinjaData ninjaData, CompoundTag data,
                                     ResourceLocation technique, long now, float gain) {
        int casts = ninjaData.getMasteryData().getCasts(technique);
        String key = STRAIN_SEEN_PREFIX + technique.getPath();
        if (!data.contains(key)) {
            data.putInt(key, casts);
            return false;
        }
        int seen = data.getInt(key);
        if (casts <= seen) {
            return false;
        }
        data.putInt(key, casts);
        int amount = Math.max(1, Math.round(STRAIN_PER_CAST * gain * (casts - seen)));
        addStrain(data, now, amount);
        return true;
    }

    /** Adds strain up to the cap, and remembers that the eye was working, which holds recovery back. */
    private static void addStrain(CompoundTag data, long now, int amount) {
        data.putLong(STRAIN_USED_TAG, now);
        data.putInt(STRAIN_TAG, Math.min(STRAIN_MAX, data.getInt(STRAIN_TAG) + amount));
    }

    /**
     * The eye has been burnt to its limit: it shuts itself, the ribs go with it and the caster is
     * left blind for a while - unless the eye is past {@link #BLINDLESS_MASTERY}, which never pays
     * blindness from the ledger at all. What is left of the strain stays on the books, so an eye
     * that is forced open again does not start from a clean slate.
     */
    private static void closeBurntOutEye(Player player, INinjaData ninjaData, CompoundTag data) {
        data.putInt(STRAIN_TAG, Math.round(closeThreshold(ninjaData) * STRAIN_AFTER_CLOSE_SHARE));
        data.putLong(STRAIN_USED_TAG, player.level().getGameTime());
        player.displayClientMessage(Component.translatable("jutsu.sharingan.strain")
                .withStyle(ChatFormatting.RED), true);
        float mastery = sharinganMastery(ninjaData);
        if (mastery < BLINDLESS_MASTERY) {
            // The shutdown itself costs sight, and a practised eye loses less of it: the same shape
            // Susanoo's burnout pays.
            int blindTicks = Math.round(CLOSE_BLIND_TICKS * (1.0f - 0.5f * mastery));
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, blindTicks, 0, false, true));
        }
        closeStance(player, ninjaData, SusanooAbility.ID);
        closeStance(player, ninjaData, SharinganAbility.ID);
    }

    /**
     * Wipes the eye's strain ledger outright: the number on the books and every "last seen cast"
     * counter, so the next pass neither bills old casts nor starts from a half-burnt eye. Used by a
     * body replacement that hands the caster a fresh body, and by anything else that means "rest
     * the eye completely" rather than "let it cool for a while".
     */
    public static void resetStrain(Player player) {
        CompoundTag data = player.getPersistentData();
        data.remove(STRAIN_TAG);
        data.remove(STRAIN_USED_TAG);
        for (String key : new ArrayList<>(data.getAllKeys())) {
            if (key.startsWith(STRAIN_SEEN_PREFIX)) {
                data.remove(key);
            }
        }
    }

    /**
     * Takes a share of the eye's strain ledger without wiping the bookkeeping. A body replacement
     * that only partly rests the eye must not behave like a full night's sleep: the numeric strain
     * is scaled, while the "last used" and "seen cast" marks keep their meaning so recent casts are
     * still billed and the recovery timer is not silently restarted.
     *
     * @param fraction share of the current strain removed, clamped to 0..1
     */
    public static void relieveStrain(Player player, float fraction) {
        if (fraction <= 0.0f) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        int strain = data.getInt(STRAIN_TAG);
        if (strain <= 0) {
            return;
        }
        int left = Math.round(strain * (1.0f - Math.min(1.0f, fraction)));
        if (left <= 0) {
            data.remove(STRAIN_TAG);
        } else {
            data.putInt(STRAIN_TAG, left);
        }
    }

    /** Shuts one stance on the caster's data, whichever system is asking. */
    private static void closeStance(Player player, INinjaData ninjaData, ResourceLocation abilityId) {
        if (!ToggleState.isActive(ninjaData, abilityId)) {
            return;
        }
        Ability ability = NarutoAbilities.byId(abilityId);
        if (ability != null) {
            ninjaData.getToggleAbilityData().removeAbilityEnded(player, ninjaData, ability);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The illusion: its lifetime, and the attention it steals.
    // ---------------------------------------------------------------------------------------------

    /** The copy comes apart where it stands once its fifteen seconds are up. */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.getBoolean(IllusoryDoubleAbility.MARK_TAG)) {
            return;
        }
        if (entity.level().getGameTime() < data.getLong(IllusoryDoubleAbility.UNTIL_TAG)) {
            return;
        }
        data.remove(IllusoryDoubleAbility.MARK_TAG);
        data.remove(IllusoryDoubleAbility.UNTIL_TAG);
        if (entity.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CLOUD, entity.getX(),
                    entity.getY() + entity.getBbHeight() / 2.0d, entity.getZ(),
                    16, 0.35d, 0.45d, 0.35d, 0.02d);
        }
        entity.discard();
    }

    /**
     * A creature that was about to lunge at the caster finds the illusion in front of them instead.
     * Only ever a redirection of a choice the mob had already made, never a new grudge: the copy
     * cannot be fought for long, and a mob left without its real quarry when the illusion ends simply
     * picks again.
     */
    @SubscribeEvent
    public static void onTargetChange(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) {
            return;
        }
        if (!(event.getNewTarget() instanceof Player owner)) {
            return;
        }
        ShadowCloneEntity illusion = nearestIllusion(mob, owner);
        if (illusion != null) {
            event.setNewTarget(illusion);
        }
    }

    /** @return the closest standing illusion of this caster, or {@code null} when there is none near. */
    private static ShadowCloneEntity nearestIllusion(Mob mob, Player owner) {
        if (!(mob.level() instanceof ServerLevel level)) {
            return null;
        }
        UUID caster = owner.getUUID();
        INinjaData ownerData = owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        long now = level.getGameTime();
        List<ShadowCloneEntity> copies = level.getEntitiesOfClass(ShadowCloneEntity.class,
                mob.getBoundingBox().inflate(SharinganAbility.illusoryTauntRange(ownerData)), copy ->
                        copy.isAlive()
                                && copy.getPersistentData().getBoolean(IllusoryDoubleAbility.MARK_TAG)
                                && copy.getPersistentData().getLong(IllusoryDoubleAbility.UNTIL_TAG) > now
                                && copy.getOwnerUUID().map(caster::equals).orElse(false));
        return copies.isEmpty() ? null : copies.get(0);
    }

    // ---------------------------------------------------------------------------------------------
    // The little pictures the two new rules need.
    // ---------------------------------------------------------------------------------------------

    /** The caster is a blur where the blow was aimed, and the miss is heard as a miss. */
    private static void showDodge(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(),
                player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                4, 0.5d, 0.3d, 0.5d, 0.0d);
        level.sendParticles(ParticleTypes.CRIT, player.getX(),
                player.getY() + player.getBbHeight() * 0.6d, player.getZ(),
                10, 0.4d, 0.4d, 0.4d, 0.03d);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7f, 1.7f);
    }
}
