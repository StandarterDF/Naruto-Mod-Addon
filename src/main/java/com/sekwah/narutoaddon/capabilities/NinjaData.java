package com.sekwah.narutoaddon.capabilities;

import com.mojang.logging.LogUtils;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.CloneModeStrain;
import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.ModeSynergyRules;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.BodyAdaptationAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraAdhesionAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraMeditationJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraRegenerationAbility;
import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraSensingAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraTransferAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CloneSacrificeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ItemAttractionAbility;
import com.sekwah.narutoaddon.abilities.jutsus.JukenStanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OuterPathChainsAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SageModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganFlightAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.utility.ChakraChargeAbility;
import com.sekwah.narutoaddon.abilities.utility.WaterWalkAbility;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.absorption.AbsorptionData;
import com.sekwah.narutoaddon.capabilities.disabledabilitydata.DisabledAbilityData;
import com.sekwah.narutoaddon.bounty.BountyData;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookData;
import com.sekwah.narutoaddon.capabilities.mastery.MasteryData;
import com.sekwah.narutoaddon.capabilities.mastery.MeditationData;
import com.sekwah.narutoaddon.capabilities.skills.SkillData;
import com.sekwah.narutoaddon.capabilities.toggleabilitydata.ToggleAbilityData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.effect.NarutoEffects;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.gameevents.NarutoGameEvents;
import com.sekwah.narutoaddon.item.ChakraBatteryItem;
import com.sekwah.narutoaddon.menu.SupplyChestContainer;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.skills.SkillEffect;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.sekclib.capabilitysync.capabilitysync.annotation.Sync;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import org.slf4j.Logger;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public class NinjaData implements INinjaData, ICapabilityProvider {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Sync(minTicks = 1)
    private float chakra;

    @Sync(minTicks = 1)
    private float stamina;

    @Sync(minTicks = 1)
    private float substitutions;

    @Sync
    private float maxChakra;

    /**
     * Chakra capacity granted on top of the configured maximum, see
     * {@code INinjaData#getChakraCapacityBonus()}. Kept out of the save file: it is recomputed every
     * tick by whatever is handing it out (the meditation clones) and means nothing without them.
     */
    @Sync(minTicks = 1)
    private float chakraCapacityBonus;

    /**
     * Nature energy capacity granted on top of the configured maximum by the live senin meditation
     * clones. Recomputed every tick like {@link #chakraCapacityBonus}, and kept apart from it so
     * the two pairs can stand together without one wiping the other's bonus.
     */
    @Sync(minTicks = 1)
    private float seninCapacityBonus;

    /**
     * Chakra capacity handed out by the armour the player is wearing, see
     * {@code events/NarutoArmorEvents}. Kept apart from {@link #chakraCapacityBonus} so the
     * meditation clones and the armour do not fight over one field, and out of the save file like it.
     */
    @Sync(minTicks = 1)
    private float armorChakraBonus;
    @Sync(minTicks = 1)
    private float enchantChakraBonus;
    @Sync(minTicks = 1)
    private float enchantStaminaBonus;
    private float enchantSeninBonus;
    private boolean gudodamaForm;

    /**
     * Chakra capacity handed out by an open eye, see {@code RinneganAbility}. A third separate field
     * for the same reason the armour has one: the eye and the armour must be able to stop giving
     * their bonus without wiping the other's. Not saved, not synced for the HUD's sake but for the
     * bar's maximum, which the client draws from the same number.
     */
    @Sync(minTicks = 1)
    private float eyeChakraBonus;

    /**
     * Nature energy capacity handed out by an open eye, see {@code RinneganAbility}. Same rules as
     * {@link #eyeChakraBonus}.
     */
    @Sync(minTicks = 1)
    private float eyeSeninBonus;

    /**
     * The max health bonus the worn armour last wrote onto the player's attribute. Server side only,
     * used to tell whether the attribute modifier needs rebuilding.
     */
    private float armorHealthBonus;

    /**
     * Shield bought with chakra, see {@code ChakraShieldAbility}. Shown as armour points and spent
     * point for point as damage comes in, so it is really a second health bar the armour display
     * happens to render.
     */
    @Sync(minTicks = 1)
    private float shieldPoints;

    /**
     * How many of the eight inner gates are open. Synced so the client can paint the aura of the
     * current gate and the HUD can show the count; the numbers of the gates themselves stay on the
     * server.
     */
    @Sync(minTicks = 1)
    private int gateCount;

    /**
     * Fraction of a point of health the open gates have ground away but not yet been paid. The
     * backlash is charged in whole points of health, so the remainder is carried here between
     * drain ticks. Server side only and not written to disk, exactly like {@link #gateCount}.
     */
    private float gateBacklashCarry;

    /**
     * Session clock for the current gates hold. Set to the world game time when the first gate
     * opens and kept through gates 2-8; a fresh 0-to-1 entry starts a new clock and a fresh elapsed
     * count. None of this is written to the save file - a relog always comes back rested - but the
     * numbers are pushed through the sync snapshot for the client HUD and debug tooling.
     */
    private long gateStartedAt = -1L;
    private float gateElapsedSeconds;

    /**
     * Residual strain left by earlier holds, in equivalent active seconds of the rising curve.
     * While the gates are open it grows by one tick per tick (mastery already lengthens the curve
     * through its divisor, so it must not shrink the residue as well); while they are closed it
     * cools with exp(-rest / tau). {@link #gateStrainBaseline} freezes that residue at the start of
     * a hold so the rising curve charges the current hold once (the same pattern the modes use).
     */
    private float gateStrainSeconds;
    private float gateStrainBaseline;
    private int gateTier;
    private boolean gateActiveLastTick;

    /** Damage per second the gates are currently charging, for the sync snapshot and debug. */
    private float gateDPS;

    /**
     * Whether ninja mode is enabled for the player, granting access to all ninja abilities and
     * techniques. Synced globally so every viewer can see the mode state.
     */
    @Sync(syncGlobally = true)
    private boolean ninjaModeEnabled;

    @Sync
    private float maxStamina;

    @Sync(minTicks = 1)
    private float trainingWeightsStaminaBonus = 0.0f;

    @Sync(minTicks = 1)
    private float trainingWeightsRegenBonus = 0.0f;

    // Stat scrolls: permanent bonuses from scrolls found in the world.
    @Sync
    private float chakraBonus = 0.0f;

    @Sync
    private float staminaBonus = 0.0f;

    @Sync
    private float chakraRegenBonus = 0.0f;

    /**
     * Multipliers the armour's regeneration enchantments put on natural recovery, 1.0 when no piece
     * carries one. Recomputed from the worn set every tick by {@code NarutoArmorEvents}; server only,
     * because the client never computes the pool's inflow.
     */
    private float enchantChakraRegenMultiplier = 1.0f;
    private float enchantStaminaRegenMultiplier = 1.0f;
    private float enchantSeninRegenMultiplier = 1.0f;

    /**
     * The worn armour's recovery share, summed every tick by {@code NarutoArmorEvents} and applied to
     * the natural chakra flow's additive pool (tree + armour + scroll) in
     * {@link #currentChakraRegenPerTick}. Server only: the client never computes the pool's inflow.
     */
    private float armorChakraRegenFraction = 0.0f;

    /** Armour chakra-efficiency multipliers on technique price and mode-fatigue build-up. */
    private float techniqueCostMultiplier = 1.0f;
    private float modeStrainMultiplier = 1.0f;

    /**
     * Chakra per second lent by a divided cloak, and how long that loan still has to run. Server only:
     * the cloak refreshes it on every share beat, and it lapses by itself when the ally walks away,
     * so nothing has to be taken back when the stance ends.
     */
    private float sharedChakraRegen = 0.0f;
    private int sharedChakraRegenTicks = 0;

    /**
     * Chakra capacity lent by a divided cloak while the ally stays under it. Server only, like the
     * regeneration loan: it is folded into the base maximum each tick by
     * {@code BaseNinjaDataCapacityMixin}, and the ally's own HUD reads that raised maximum, so it
     * needs no field in the client snapshot.
     */
    private float sharedChakraCapacity = 0.0f;
    private int sharedChakraCapacityTicks = 0;

    @Sync
    private float staminaRegenBonus = 0.0f;

    @Sync
    private int vitalityBonus = 0;

    @Sync
    private int strengthBonus = 0;

    // Unless the player needs to know the max for rendering, no point in rendering.
    private float maxSubstitutions;

    @Sync
    private Vec3 substitutionLocation;

    @Sync
    private ResourceLocation substitutionDimension;

    /**
     * Where this player's chakra marker log stands. Kept server side only: nothing on the client
     * needs to know, and unlike the substitution marker it is written to disk so a return marker
     * survives logging out.
     */
    private Vec3 markerLocation;

    private ResourceLocation markerDimension;

    /**
     * Where the Senrigan deathmark stands. Its own slot rather than sharing the marker above, so a
     * death with the mark armed does not move the log planted with the marker technique.
     */
    private Vec3 deathmarkLocation;

    private ResourceLocation deathmarkDimension;

    /** The technique whose mastery decides how many supply-chest slots the caster has. */
    private static final ResourceLocation SUPPLY_CHEST_ABILITY_ID =
            new ResourceLocation("narutoaddon", "storage_chest");

    /**
     * The supply chest a worker clone deposits into, see {@code StorageChestAbility}. It is not a
     * block: it lives right here in the caster's own data, so a worker can reach it from anywhere and
     * it survives a logout. There is always exactly one.
     */
    private final SupplyChestContainer supplyChest = new SupplyChestContainer(SupplyChestContainer.MIN_SIZE);

    /**
     * Where a caster who walked into the Kamui pocket dimension is to come back out, see
     * {@code KamuiJutsuAbility}. Server side only and written to disk, so logging out inside the
     * void is not a one way trip.
     */
    private Vec3 kamuiReturnLocation;

    private ResourceLocation kamuiReturnDimension;

    /**
     * Nature energy gathered by standing still and burned by sage mode, see {@code SageModeAbility}.
     * Written to disk (a gathered pool should not evaporate on logout) and synced for the HUD.
     */
    @Sync(minTicks = 1)
    private float seninMana;

    /**
     * Whether sage mode is up. Synced for the HUD and the client side effects, and never written to
     * disk: death and logging out both end it.
     */
    @Sync(minTicks = 1)
    private boolean sageMode;

    /**
     * How many times the caster has been turned into a frog by a dry nature pool. It is the
     * progression that decides when the mode may be released by hand, so it is saved with the rest
     * of the character rather than left on the entity's transient data - a relog or a death used to
     * reset it and every sage had to start the three transformations again.
     */
    private int sageFrogCount;

    private int sixPathsOrbs;

    /**
     * Truth-Seeking Orbs left in the Tenseigan halo, 0..6. Synced because the halo is drawn on the
     * client; transient like {@link #sixPathsOrbs} - the orbs are part of the open eye, not a saved
     * resource.
     */
    @Sync(minTicks = 1)
    private int tenseiganOrbs = 6;

    private int sealVesselIntegrity;

    /**
     * Reach of the held chakra sense, or zero while it is not up. Synced because the client is what
     * draws the sense - the glow on creatures and the structure markers - and never written to disk:
     * it is a held state, gone the moment the keys are let go. See {@code ChakraSensingAbility}.
     */
    private float sensingRadius;

    /**
     * Food points digested by Chakra Feeding and not yet spent. Saved, because the stockpile is the
     * whole point of holding the technique; not synced, since only the server reads it and the
     * client is told the number in the action bar.
     */
    private float foodReserve;

    /**
     * Chakra banked by Great Regeneration while the caster holds the keys. Saved (the whole point
     * of the technique is that the bank survives between presses and relogs) and synced so the
     * jutsu menu can print the current amount.
     */
    private float greatRegenBuffer;

    /** Whether Great Regeneration's release phase is currently draining the buffer. */
    private boolean greatRegenActive;

    /**
     * Game time the Hundred Strength Seal's free-cast window ends. Saved and synced so a relog does
     * not cut a paid window short and the tooltip can show what is left.
     */
    private long hundredSealFreeUntil;

    /** Game time the personal ten-minute wait between Hundred Strength Seal uses ends. */
    private long hundredSealCooldownUntil;

    /** Cached live answer for the free-cast window, refreshed every server tick. */
    private boolean hundredSealFreeChakra;

    /**
     * Chakra funded night vision on/off flag: above zero while the trick is lit, zero when it is
     * off. Not written to disk, like {@link #sageMode}: it is session only and reaches the client
     * through the sync snapshot, so the jutsu menu shows the sensing row as active while the tap is
     * running. The trick no longer has a lifetime - the upkeep in {@code ChakraSensingAbility#maintain}
     * keeps it lit until it is tapped off or the pool runs dry.
     */
    private int nightVisionTicks;

    /**
     * UUID of the player whose form the caster is wearing, or an empty string. Kept in the owner's
     * addon snapshot and broadcast to every viewer by {@code HengeBroadcast}; deliberately not
     * written to disk: logging out drops the disguise.
     */
    private String hengeTarget = "";

    /**
     * Registry id of the mob whose form the caster is wearing, or an empty string for a player (or no
     * disguise at all). Same owner snapshot and {@code HengeBroadcast} as {@link #hengeTarget} - the
     * client renderer is the only thing that reads it.
     */
    private String hengeEntityType = "";

    /** Display name that goes with {@link #hengeTarget}, broadcast the same way. */
    private String hengeName = "";

    /** Ticks of disguise left, server side only. */
    private int hengeTicks;

    /**
     * If the player can double jump, will be updated by underlying values server side.
     *
     * The flag is re-armed server side whenever the player is back on the ground (see
     * {@link #updateAddonLayer}); a frog never re-arms it, since a toad cannot make a second leap.
     */
    private DoubleJumpData doubleJumpData;

    /**
     * The current ability being charged/channeled
     * <p>
     * TODO make this global then expand the channeled logic to be able to handle any visual effects easier.
     * TODO possibly swap the type of this over to an Ability type so that it needs to be looked up less.
     */
    @Sync(minTicks = 1)
    private ResourceLocation currentlyChanneled;

    @Sync(minTicks = 1)
    private int ticksChanneled;

    private ToggleAbilityData toggleAbilityData;

    /**
     * Per-technique cast counts, the raw material mastery is worked out from, see
     * {@code abilities/mastery/Mastery}. Synced, because the jutsu menu draws a progress bar for
     * every technique from it.
     */
    @Sync(minTicks = 1)
    private MasteryData masteryData = new MasteryData();

    /**
     * The skill tree nodes this caster has bought with skill points, plus the points themselves.
     * Synced because the skill screen and the HUD both read it, and saved so neither is ever lost.
     */
    @Sync(minTicks = 1)
    private SkillData skillData = new SkillData();

    /**
     * Techniques switched off from the jutsu menu, see {@link DisabledAbilityData}. Synced, because
     * the menu greys the rows from it and skips the cast packet, and saved, because a technique the
     * player deliberately put aside should stay aside after a relog.
     */
    @Sync(minTicks = 1)
    private DisabledAbilityData disabledAbilityData = new DisabledAbilityData();

    /**
     * Whether clicks in the jutsu menu may cast any technique, not only the ones that stay on, see
     * {@code MenuClickCommand}. Off by default: the menu is a reference, and a stray click firing a
     * one-shot cast is a nuisance. Synced so the menu itself knows which rows it may mark as
     * clickable, and saved so a player who asked for it keeps it after a relog.
     */
    @Sync(minTicks = 1)
    private boolean menuClickAll;

    /**
     * Chakra swallowed through the palm Rinnegan and not yet spent, per nature. Synced for the HUD
     * and never written to disk: it is a held stance, and dying or logging out drops the stance.
     */
    private AbsorptionData absorptionData = new AbsorptionData();

    /**
     * Bosses whose one-time milestone reward this ninja has already collected, by short id. Kept
     * server side and saved so a milestone cannot be farmed by killing the same boss again.
     */
    private final Set<String> claimedBossMilestones = new HashSet<>();

    /** Progression version of this save: 0 means an un-migrated old save. */
    private int progressionVersion = 1;

    /** Gate cap granted to a legacy character, bypassing boss/training gates. */
    private int legacyGateCap = 8;

    /** Modes already purchased by a legacy character, exempt from new gating. */
    private final Set<ResourceLocation> legacyModeExceptions = new HashSet<>();

    /** Whether this character uses the legacy progression formula. */
    private boolean legacyProgression = false;

    /** The ninja's rank id, see {@code ranks/NinjaRank}. Server side only, saved with the rest. */
    private String ninjaRank = "";

    /** The element the ninja was born to, see {@code abilities/Nature}; empty before the choice. */
    @Sync
    private String natureAffinity = "";

    /**
     * Whether the starting handbook has already been handed out. Ninja mode can be switched off and
     * on again, so "became a ninja just now" is not enough to decide: without a flag of its own the
     * awakening path would give a second handbook on every toggle, which used to be a free book
     * printer. See {@code ServerToggleNinjaPacket}.
     */
    private boolean handbookGiven;

    /**
     * Whether the Mangekyo has been awakened by a personal loss: killing a friend from the caster's
     * own list, or an animal the caster tamed. Saved because the eye cannot be un-awakened, and sent
     * to the client so the skill tree can explain why the node is still locked.
     */
    private boolean mangekyoAwakening;

    /**
     * Notes the ninja has read and the handbook chapters those notes opened. Saved with the player
     * and carried in the sync snapshot, so a rebuilt book and the HUD counter both come from one
     * source of truth instead of from the pages left in an item stack.
     */
    private final GuidebookData guidebookData = new GuidebookData();

    /**
     * Cartographer bounty contracts the ninja has filed into the tablet. Saved and carried in the
     * sync snapshot like the handbook journal, so the tablet screen reads live server state.
     */
    private final BountyData bountyData = new BountyData();

    /**
     * The standing meditating clones of this caster, see {@code MeditationData}. Server side only,
     * deliberately neither synced nor saved: a caster who dies or logs out keeps no meditations.
     */
    private final MeditationData meditationData = new MeditationData();


    /**
     * Depending on what's going might want to swap to a potion effect.
     * This will make the player truly invisible.
     */
    @Sync(minTicks = 1, syncGlobally = true)
    private boolean isInvisible = false;

    private int invisibleTicks = 0;

    private ArrayList<DelayedPlayerTickEvent> delayedTickEvents = new ArrayList<>();
    // CooldownTickEvent to follow the same style you have for DelayedPlayerTickEvent
    private HashMap<String, CooldownTickEvent> cooldownTickEvents = new HashMap<>();

    public NinjaData(boolean isServer) {
        this.serverSide = isServer;
        if (isServer) {
            this.getConfigData();
            this.stamina = this.maxStamina;
            this.chakra = this.maxChakra;
            // A brand new caster gets a small purse to open the tree with; it is written to NBT
            // right away, so it is paid once and never again on a reload.
            this.getSkillData().addPoints(
                    com.sekwah.narutoaddon.skills.SkillPoints.STARTING_POINTS);
        }
        this.toggleAbilityData = new ToggleAbilityData();
        this.doubleJumpData = new DoubleJumpData(false);
    }

    static class RegenInfo {
        public int cooldown;

        public RegenInfo() {
        }

        /**
         * Tick down when checked
         *
         * @return if regen should take place
         */
        public boolean canRegen() {
            if (this.cooldown > 0) {
                this.cooldown--;
                return false;
            }
            return true;
        }
    }

    private final RegenInfo chakraRegenInfo = new RegenInfo();
    private final RegenInfo staminaRegenInfo = new RegenInfo();

    /**
     * How long each mode has been held in this session. The rising drain needs a per-mode clock,
     * and it must start fresh after every relog: an old save must not come back already overheated.
     * Kept out of {@link #serializeNBT()} and sent through the sync snapshot instead, so the client's
     * timer reads the same number the server charges for.
     */
    private static final class ModeClock {
        long startedAtTick;
        long lastActiveTick = -1L;
        float elapsedSeconds;
    }

    private final Map<ResourceLocation, ModeClock> modeClocks = new HashMap<>();

    /**
     * Residual strain left by each mode, in equivalent active seconds. A mode that is on adds one
     * master-scaled tick per server tick; a mode that is off cools with its own tau. Like the clocks
     * this is session only - it is carried in the sync snapshot and never written to the save file,
     * so an old save comes back with every mode rested.
     */
    private final Map<ResourceLocation, Float> modeStrain = new HashMap<>();

    /**
     * Strain a hold started with, frozen when the stance switched on. The rising curve adds the
     * current hold's elapsed time to THIS value, so the ramp is not counted twice; the live
     * {@link #modeStrain} keeps growing for the next entry instead. Cleared by sleep along with it.
     */
    private final Map<ResourceLocation, Float> modeStrainBaseline = new HashMap<>();

    /** Canonical modes held on the previous server tick, used to spot a fresh entry. */
    private final Set<ResourceLocation> modesActiveLastTick = new HashSet<>();

    /**
     * Shared residual fatigue from every held mode, stance or open gate. It is independent of the
     * per-mode strain maps and only makes the ramp of non-flat upkeep curves slightly steeper.
     */
    private float commonStrainSeconds;

    /** Shared fatigue earned per second while any mode, stance or gate is active. */
    private static final float COMMON_ACCUM_PER_SECOND = 0.05f;

    /** Five-minute exponential cooling constant for shared fatigue, before the config scale. */
    private static final float COMMON_TAU_SECONDS = 300.0f;

    /**
     * Passive fatigue recovery is stretched tenfold. The owner reported that the fatigue of a
     * spent mode was gone before the next fight, so rest was never a decision; both the per-mode
     * strain ledgers and the shared pool now cool ten times slower. The gates keep their own tau
     * table - their afterglow is tuned separately. Sleep still wipes everything.
     */
    private static final float REST_STRETCH = 10.0f;

    /**
     * Extra ramp share the caster's living copies add to every curved mode, refreshed from
     * {@code CloneModeStrain} every {@link #CLONE_LOAD_INTERVAL_TICKS} ticks. Session only: the copies
     * are entities and are re-counted after a reload, so nothing about it belongs in the save file.
     */
    private float cloneModeLoad;

    /** Ticks between two scans of the caster's own copies. Ten ticks is smooth enough for a ramp. */
    private static final int CLONE_LOAD_INTERVAL_TICKS = 10;

    /** One tick below {@link #STRAIN_EPSILON} is not worth keeping in the map. */
    private static final float STRAIN_EPSILON = 0.001f;

    /**
     * Ticks of faster chakra regeneration left after a natural morning wake-up. Session only and
     * sent through the sync snapshot, like {@link #modeStrain}.
     */
    private int restedTimer;

    /** Server tick counter for the clocks above; a gap of more than one tick means the mode was off. */
    private int sessionTick;

    /**
     * Charge and total capacity of the player's own chakra batteries, counted across Curios slots and
     * the inventory. Session only: refreshed from the live stacks every server tick before the sync
     * snapshot is taken, and never written to disk - a relog re-reads it from the items themselves.
     * These describe the reserve for the HUD; {@link #getChakra()} and {@link #getMaxChakra()} keep
     * describing the pool techniques actually spend from.
     */
    private float batteryStored;
    private float batteryTotal;

    /**
     * Session-only countdowns refreshed twenty server ticks at a time from the live toggle set and
     * sent to the client for the timer readouts. The drain, regeneration and reserve behind them are
     * worked out locally each refresh and finished with the positive root of the quadratic; only the
     * two answers the HUD shows are kept, so a relog recomputes everything from the current state.
     */
    private int modeRemainingSeconds;
    private int modeRemainingTicks = Integer.MAX_VALUE;
    private int seninRemainingTicks = Integer.MAX_VALUE;

    /**
     * Sage's own countdown, in seconds, kept apart from the chakra timer above. The senin bar and
     * the chakra reserve are two different pools: a stance burns chakra plus batteries while sage
     * mode burns nature energy, with no regeneration and its own Six Paths multiplier. Session only,
     * synced the same way, and zero whenever the mode is shut.
     */
    private int seninRemainingSeconds;

    /**
     * Client-side anchors for the smooth countdown: the server sends the remaining ticks and the
     * client walks them down one tick per client tick (only while the world advances), so the HUD
     * never freezes between snapshots or jumps in whole-second steps.
     */
    private long timerLastGameTime = Long.MIN_VALUE;
    private int lastReceivedModeAnchorTicks = Integer.MIN_VALUE;
    private int lastReceivedSeninAnchorTicks = Integer.MIN_VALUE;
    private boolean timerAnchored;
    private boolean serverSide;

    /** How often the forecast snapshot is rebuilt. Ten ticks is half a second at 20 TPS. */
    private static final int MODE_FORECAST_INTERVAL_TICKS = 10;

    /**
     * The longest countdown the HUD is allowed to print, in seconds. The mode curve guarantees that
     * every lasting stance ends within the 60-minute ceiling, but the forecast ignores the growing
     * shared-fatigue factor, so a 50-minute hold can show up as over an hour. The horizon therefore
     * sits above that overestimate: a legal hold always prints its countdown, while an absurd figure
     * (the exempt utility row or a curve that broke the rule) still gets no number.
     */
    private static final int MODE_FORECAST_HORIZON_SECONDS = 4800;

    /**
     * Flat rows whose abilities already apply their own mastery scaling when they charge chakra.
     * Applying the generic cost multiplier here as well would discount these prices a second time.
     */
    private static final Set<String> ALREADY_MASTERY_PRICED_FLAT_MODES = Set.of(
            "senrigan_flight",
            "senrigan_freecam",
            "senrigan_guidance",
            "senrigan_evasion",
            "byakugan_farsight");

    /**
     * Flat rows whose real per-second price is a share of the maximum pool priced by
     * {@link ElementalPower#chakraCost}, not {@code masteryCost} of the stored point rate.
     */
    private static final Set<String> SHARE_PRICED_FLAT_MODES = Set.of(
            "fire_breath",
            "water_breath",
            "wind_breath",
            "wood_breath");

    private static final String CHAKRA_TAG = "chakra";
    private static final String STAMINA_TAG = "stamina";
    private static final String NINJA_MODE_ENABLED = "ninjaModeEnabled";
    private static final String DOUBLE_JUMP_TAG = "doubleJumpReady";
    private static final String SAVE_TIME = "save_time";
    private static final String COOLDOWN_TAG = "cooldowns";
    private static final String SUBSTITUTION_TAG = "substitutions";
    private static final String MARKER_TAG = "chakraMarker";
    private static final String MARKER_DIMENSION_TAG = "chakraMarkerDimension";
    private static final String DEATHMARK_TAG = "senriganDeathmarkPos";
    private static final String DEATHMARK_DIMENSION_TAG = "senriganDeathmarkDimension";
    private static final String SUPPLY_CHEST_TAG = "supplyChest";
    private static final String KAMUI_RETURN_TAG = "kamuiReturn";
    private static final String KAMUI_RETURN_DIMENSION_TAG = "kamuiReturnDimension";
    private static final String SENIN_MANA_TAG = "seninMana";

    /** Frog transformations survived, see {@link #sageFrogCount}. */
    private static final String SAGE_FROG_COUNT_TAG = "sageFrogCount";

    /**
     * The bought chakra shield lives in the bar rather than in a block or an effect, so it has to
     * be written down: a caster who spent the whole bar on the shield must not find it gone after a
     * relogin.
     */
    private static final String SHIELD_TAG = "shieldPoints";
    private static final String MASTERY_TAG = "mastery";
    private static final String SKILLS_TAG = "skills";
    private static final String SKILL_POINTS_TAG = "skillPoints";
    private static final String SCROLLS_TAG = "scrolls";
    private static final String SCROLL_DISCOUNTS_TAG = "scrollDiscounts";
    private static final String BOSS_MILESTONES_TAG = "bossMilestones";
    private static final String PROGRESSION_VERSION_TAG = "progressionVersion";
    private static final String LEGACY_GATE_CAP_TAG = "legacyGateCap";
    private static final String LEGACY_MODE_EXCEPTIONS_TAG = "legacyModeExceptions";
    private static final String LEGACY_PROGRESSION_TAG = "legacyProgression";
    private static final String NINJA_RANK_TAG = "ninjaRank";
    private static final String CHAKRA_BONUS_TAG = "chakraBonus";
    private static final String STAMINA_BONUS_TAG = "staminaBonus";
    private static final String CHAKRA_REGEN_BONUS_TAG = "chakraRegenBonus";
    private static final String STAMINA_REGEN_BONUS_TAG = "staminaRegenBonus";
    /**
     * Marks saves whose regen bonuses are already fractions. Older saves stored flat points per
     * second in the two tags above; on load those are converted (/20, clamped to the new caps) and
     * this flag is written, so the conversion happens exactly once and never re-applies.
     */
    private static final String REGEN_FRACTIONS_TAG = "regenFractionsV2";
    private static final String VITALITY_BONUS_TAG = "vitalityBonus";
    private static final String STRENGTH_BONUS_TAG = "strengthBonus";
    private static final String NATURE_AFFINITY_TAG = "natureAffinity";
    private static final String HANDBOOK_GIVEN_TAG = "handbookGiven";

    /** Saved flag for the Mangekyo's awakening; see {@link #mangekyoAwakening}. */
    private static final String MANGEKYO_AWAKENING_TAG = "mangekyoAwakening";
    private static final String GUIDEBOOK_TAG = GuidebookData.DATA_TAG;
    private static final String BOUNTY_TAG = BountyData.DATA_TAG;
    private static final String DISABLED_ABILITIES_TAG = "disabledAbilities";
    private static final String MENU_CLICK_ALL_TAG = "menuClickAll";
    private static final String GUDODAMA_FORM_TAG = "gudodamaForm";
    private static final String GATE_COUNT_TAG = "gateCount";
    private static final String SAGE_MODE_TAG = "sageMode";
    private static final String SIX_PATHS_ORBS_TAG = "sixPathsOrbs";
    private static final String TENSEIGAN_ORBS_TAG = "tenseiganOrbs";
    private static final String SEAL_VESSEL_TAG = "sealVesselIntegrity";
    private static final String SENSING_RADIUS_TAG = "sensingRadius";
    private static final String FOOD_RESERVE_TAG = "foodReserve";
    private static final String GREAT_REGEN_BUFFER_TAG = "greatRegenBuffer";
    private static final String GREAT_REGEN_ACTIVE_TAG = "greatRegenActive";
    private static final String HUNDRED_SEAL_FREE_UNTIL_TAG = "hundredSealFreeUntil";
    private static final String HUNDRED_SEAL_COOLDOWN_UNTIL_TAG = "hundredSealCooldownUntil";
    private static final String HUNDRED_SEAL_FREE_CHAKRA_TAG = "hundredSealFreeChakra";
    private static final String NIGHT_VISION_TAG = "nightVisionTicks";
    private static final String HENGE_TARGET_TAG = "hengeTarget";
    private static final String HENGE_ENTITY_TYPE_TAG = "hengeEntityType";
    private static final String HENGE_NAME_TAG = "hengeName";
    private static final String ABSORPTION_TAG = "absorption";
    private static final String TOGGLE_ABILITIES_TAG = "toggleAbilities";
    /** Session-only mode clocks in the client snapshot; never written to the save file. */
    private static final String MODE_CLOCKS_TAG = "modeClocks";
    private static final String MODE_CLOCK_STARTED_TAG = "startedAt";
    private static final String MODE_CLOCK_ELAPSED_TAG = "elapsed";
    /** Gate session state: snapshot only, never part of the saved player data. */
    private static final String GATE_STARTED_AT_TAG = "gateStartedAt";
    private static final String GATE_ELAPSED_TAG = "gateElapsed";
    private static final String GATE_STRAIN_TAG = "gateStrain";
    private static final String GATE_STRAIN_BASELINE_TAG = "gateStrainBaseline";
    private static final String GATE_DPS_TAG = "gateDPS";
    /** Residual strain and the rested window: snapshot only, never part of the saved player data. */
    private static final String MODE_STRAIN_TAG = "modeStrain";
    private static final String MODE_STRAIN_BASELINE_TAG = "modeStrainBaseline";
    private static final String COMMON_STRAIN_TAG = "commonStrain";
    private static final String RESTED_TIMER_TAG = "restedTimer";
    /** Battery reserve in the sync snapshot only; never part of the saved player data. */
    private static final String BATTERY_STORED_TAG = "batteryStored";
    private static final String BATTERY_TOTAL_TAG = "batteryTotal";
    /** Mode forecast snapshot in the sync snapshot only; never part of the saved player data. */
    private static final String MODE_REMAINING_SECONDS_TAG = "modeRemainingSeconds";
    private static final String SENIN_REMAINING_SECONDS_TAG = "seninRemainingSeconds";
    private static final String MODE_REMAINING_TICKS_TAG = "modeRemainingTicks";
    private static final String SENIN_REMAINING_TICKS_TAG = "seninRemainingTicks";
    private static final String EYE_SENIN_BONUS_TAG = "eyeSeninBonus";
    private static final String ENCHANT_SENIN_BONUS_TAG = "enchantSeninBonus";

    /**
     * The cap the live senin meditation clones add to the nature pool. It is recomputed on the
     * server every tick from the clones that are still alive, and the client cannot see them, so
     * without this the HUD knew a smaller ceiling than the server and clamped the synced pool to it.
     */
    private static final String SENIN_CAPACITY_BONUS_TAG = "seninCapacityBonus";
    /** Below this share of the pool the caster is running on fumes and moves slower. */
    private static final float EXHAUSTION_THRESHOLD = 0.15f;

    /** Short and refreshed every tick, so it drops the moment the pool recovers. */
    private static final int EXHAUSTION_TICKS = 40;

    /** How much faster the passive trickle runs while the chakra flow effect is up. */
    private static final float CHAKRA_FLOW_MULTIPLIER = 4.0f;

    /**
     * Creative casts are not free, they are fast: the pool still empties, it just comes back ten
     * times quicker. That keeps creative mode useful for testing a technique's cost without making
     * every bar meaningless.
     */
    private static final float CREATIVE_REGEN_MULTIPLIER = 10.0f;
    private final LazyOptional<INinjaData> holder = LazyOptional.of(() -> this);

    @Override
    public float getChakra() {
        return this.chakra;
    }

    @Override
    public float getMaxChakra() {
        // The tree gives every capacity node in full: 830 from the dedicated nodes and 6 from the
        // all-rounded one. Long modes are bounded by their rising drain, not by shrinking the pool.
        return this.maxChakra + this.chakraCapacityBonus + this.armorChakraBonus + this.eyeChakraBonus
                + this.enchantChakraBonus
                + this.lentChakraCapacity()
                + ChakraChargeAbility.masteryChakraBonus(this)
                + SkillTree.bonus(this.skillData.getUnlocked(), SkillEffect.MAX_CHAKRA)
                + SkillTree.bonus(this.skillData.getUnlocked(), SkillEffect.ALL_ROUNDED)
                + this.chakraBonus;
    }

    @Override
    public float getBatteryStored() {
        return this.batteryStored;
    }

    @Override
    public float getBatteryTotal() {
        return this.batteryTotal;
    }

    @Override
    public int getModeRemainingSeconds() {
        return ticksToCeilSeconds(this.modeRemainingTicks);
    }

    @Override
    public int getSeninRemainingSeconds() {
        return ticksToCeilSeconds(this.seninRemainingTicks);
    }

    /** Whole seconds left, rounded up so the HUD never prints a time the server already passed. */
    private static int ticksToCeilSeconds(int ticks) {
        if (ticks == Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (ticks <= 0) {
            return 0;
        }
        int seconds = (ticks + 19) / 20;
        return seconds >= Integer.MAX_VALUE ? Integer.MAX_VALUE : seconds;
    }

    /** Converts a server forecast in seconds to the tick anchor the client walks down. */
    private static int secondsToAnchorTicks(float seconds, boolean horizonClamp) {
        if (!Float.isFinite(seconds)) {
            return Integer.MAX_VALUE;
        }
        double ticks = Math.ceil(Math.max(0.0, seconds) * 20.0);
        if (horizonClamp && ticks >= (double) MODE_FORECAST_HORIZON_SECONDS * 20.0) {
            return Integer.MAX_VALUE;
        }
        if (ticks >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) ticks;
    }

    @Override
    public float getChakraCapacityBonus() {
        return this.chakraCapacityBonus;
    }

    @Override
    public void setChakraCapacityBonus(float bonus) {
        this.chakraCapacityBonus = bonus;
    }

    @Override
    public float getSeninCapacityBonus() {
        return this.seninCapacityBonus;
    }

    @Override
    public void setSeninCapacityBonus(float bonus) {
        this.seninCapacityBonus = Math.max(0.0f, bonus);
        // A pair that popped can leave more energy in the pool than the pool now holds. Cut it back
        // here rather than letting the bar read over its own maximum until the next tick that adds.
        if (this.seninMana > this.getMaxSeninMana()) {
            this.seninMana = this.getMaxSeninMana();
        }
    }

    @Override
    public float getArmorChakraBonus() {
        return this.armorChakraBonus;
    }

    @Override
    public void setArmorChakraBonus(float bonus) {
        this.armorChakraBonus = bonus;
    }

    @Override
    public float getArmorHealthBonus() {
        return this.armorHealthBonus;
    }

    @Override
    public void setArmorHealthBonus(float bonus) {
        this.armorHealthBonus = bonus;
    }

    @Override
    public float getEyeChakraBonus() {
        return this.eyeChakraBonus;
    }

    @Override
    public void setEyeChakraBonus(float bonus) {
        this.eyeChakraBonus = bonus;
    }

    @Override
    public float getEyeSeninBonus() {
        return this.eyeSeninBonus;
    }

    @Override
    public void setEyeSeninBonus(float bonus) {
        this.eyeSeninBonus = bonus;
    }

    @Override
    public void setEnchantChakraBonus(float bonus) {
        this.enchantChakraBonus = Math.max(0.0f, bonus);
    }

    @Override
    public float getEnchantChakraBonus() {
        return this.enchantChakraBonus;
    }

    @Override
    public void setEnchantStaminaBonus(float bonus) {
        this.enchantStaminaBonus = Math.max(0.0f, bonus);
    }

    @Override
    public float getEnchantStaminaBonus() {
        return this.enchantStaminaBonus;
    }

    @Override
    public void setEnchantSeninBonus(float bonus) {
        this.enchantSeninBonus = Math.max(0.0f, bonus);
    }

    @Override
    public float getEnchantSeninBonus() {
        return this.enchantSeninBonus;
    }

    /**
     * The ceiling without the pool enchantment share. Everything else - configured base, tree,
     * armour, eye, charge mastery, lent chakra and scroll bonuses - stays in, so the share is priced
     * from the pool the ninja would have with the enchantment stripped off.
     */
    @Override
    public float getBaseMaxChakra() {
        return Math.max(0.0f, this.getMaxChakra() - this.enchantChakraBonus);
    }

    @Override
    public float getBaseMaxStamina() {
        return Math.max(0.0f, this.getMaxStamina() - this.enchantStaminaBonus);
    }

    /** A locked nature pool reads zero, so the enchantment cannot bank capacity before senjutsu. */
    @Override
    public float getBaseMaxSeninMana() {
        return Math.max(0.0f, this.getMaxSeninMana() - this.enchantSeninBonus);
    }

    @Override
    public boolean isGudodamaForm() {
        return this.gudodamaForm;
    }

    @Override
    public void setGudodamaForm(boolean active) {
        this.gudodamaForm = active;
    }
    @Override
    public float getShieldPoints() {
        return this.shieldPoints;
    }

    @Override
    public void setShieldPoints(float points) {
        this.shieldPoints = points;
    }

    @Override
    public int getGateCount() {
        return this.gateCount;
    }

    @Override
    public void setGateCount(int gates) {
        this.gateCount = gates;
    }

    @Override
    public float getGateBacklashCarry() {
        return this.gateBacklashCarry;
    }

    @Override
    public void setGateBacklashCarry(float carry) {
        this.gateBacklashCarry = carry;
    }

    @Override
    public long getGateStartedAt() {
        return this.gateStartedAt;
    }

    @Override
    public float getGateElapsedSeconds() {
        return this.gateElapsedSeconds;
    }

    @Override
    public float getGateStrainSeconds() {
        return this.gateStrainSeconds;
    }

    /**
     * @return the residue this hold started with. This is the "gateStrain" the rising curve adds
     * to the hold's own elapsed time; the live counter is deliberately not returned because it
     * also contains this hold's ramp and would charge the same seconds a second time.
     */
    @Override
    public float getGateEntryStrainSeconds() {
        return this.gateStrainBaseline;
    }

    @Override
    public float getGateDPS() {
        return this.gateDPS;
    }

    @Override
    public void setGateDPS(float dps) {
        this.gateDPS = Math.max(0.0f, dps);
    }

    /** Ends the current hold's clock. The earned strain stays and cools for the next entry. */
    @Override
    public void resetGateSession() {
        this.gateStartedAt = -1L;
        this.gateElapsedSeconds = 0.0f;
        this.gateDPS = 0.0f;
        this.gateActiveLastTick = false;
    }

    /** Natural sleep wipes every hold's strain, so the morning's first run starts fresh. */
    @Override
    public void clearGateStrain() {
        this.gateStrainSeconds = 0.0f;
        this.gateStrainBaseline = 0.0f;
        this.gateTier = 0;
        this.gateActiveLastTick = false;
    }

    /**
     * Advances the gates' session clock and strain once per server tick, open or closed. The clock
     * is the primary state and always runs while a paying gate is open: it is what the rising
     * damage curve charges, so turning the strain rule off must not stop it (or leave the DPS frozen
     * at zero). Only the residual strain and its baseline depend on
     * {@link NarutoConfig#gateStrainEnabled}. A fresh 0-to-1 entry starts the clock and freezes the
     * residue; sealing ends the clock but leaves the residue to cool with tau 60/120/180 s by tier
     * (1-3, 4-5, 6-8).
     *
     * <p>Once the technique is fully mastered the first three gates cost nothing
     * ({@link EightGatesAbility#freeGatesFor(float)}). Wearing only those does not advance the clock
     * and does not feed strain or shared fatigue: it is not a hold at all, which is what lets a
     * mastered ninja live in them. The clock starts, and the residue that cooled meanwhile is
     * frozen, on the first tick of a paying gate, so opening the fourth after an hour in the first
     * three begins a fresh burn instead of killing the caster on the spot.</p>
     */
    public void tickGateStrain(Player player) {
        boolean strainEnabled = NarutoConfig.gateStrainEnabled;
        if (!strainEnabled) {
            // Only the afterglow is switched off. The hold's clock and the DPS it feeds carry on.
            this.gateStrainSeconds = 0.0f;
            this.gateStrainBaseline = 0.0f;
            this.gateTier = 0;
        }
        int gates = this.getGateCount();
        float dt = 1.0f / 20.0f;
        float mastery = gates > 0
                ? Math.max(0.0f, Mastery.level(this, NarutoAbilities.EIGHT_GATES.getId()))
                : 0.0f;
        // Free gates are a stance, not a hold: nothing burns while only they are open.
        boolean paying = gates > EightGatesAbility.freeGatesFor(mastery);
        if (gates > 0) {
            if (!this.gateActiveLastTick) {
                this.gateStartedAt = player.level().getGameTime();
                this.gateElapsedSeconds = 0.0f;
                this.gateTier = gates;
            } else if (strainEnabled && gates > this.gateTier) {
                // The deepest gate reached decides how long the afterglow lasts after sealing.
                this.gateTier = gates;
            }
            if (paying) {
                if (this.gateElapsedSeconds <= 0.0f) {
                    // First paying tick of this hold: the residue that cooled while only the free
                    // gates were worn is what this burn starts from. A paused burn keeps its own
                    // baseline, so hopping in and out of the fourth gate buys no fresh start.
                    this.gateStrainBaseline = strainEnabled ? this.gateStrainSeconds : 0.0f;
                }
                if (strainEnabled) {
                    // Store the real elapsed seconds, not dt/(1+mastery): mastery already widens the
                    // damage curve with its divisor, so halving the residue as well made an exhausted
                    // master re-enter almost as if the hold had never happened. One second spent in
                    // the gates is one second of effective elapsed time on the next entry.
                    this.gateStrainSeconds += dt;
                }
                this.gateElapsedSeconds += dt;
            } else if (strainEnabled) {
                // Free gates do not burn the body, so the afterglow cools as if they were shut.
                this.coolGateStrain(dt);
            }
        } else {
            if (this.gateActiveLastTick) {
                this.gateStartedAt = -1L;
                this.gateElapsedSeconds = 0.0f;
                this.gateDPS = 0.0f;
            }
            if (strainEnabled) {
                this.coolGateStrain(dt);
            }
        }
        // Shared fatigue belongs to a real hold: wearing the free gates must not tax other modes.
        this.accumulateCommonStrain(paying, dt);
        this.gateActiveLastTick = gates > 0;
    }

    /** Cools the gates' residual strain by one tick of the hold's rest tau. */
    private void coolGateStrain(float dt) {
        float tau = gateRestTauSeconds(this.gateTier)
                * Math.max(0.01f, NarutoConfig.gateStrainTauScale);
        this.gateStrainSeconds *= (float) Math.exp(-dt / tau);
        if (this.gateStrainSeconds < STRAIN_EPSILON) {
            this.gateStrainSeconds = 0.0f;
        }
    }

    /** Rest tau in seconds after holding the given gate (gates-rework.md §3.5). */
    private static float gateRestTauSeconds(int gates) {
        if (gates <= 3) {
            return 60.0f;
        }
        return gates <= 5 ? 120.0f : 180.0f;
    }

    @Override
    public float getStamina() {
        return this.stamina;
    }

    @Override
    public float getSubstitutionCount() {
        return this.substitutions;
    }

    @Override
    public float getMaxSubstitutions() {
        return this.maxSubstitutions
                + SkillTree.bonus(this.skillData.getUnlocked(), SkillEffect.MAX_SUBSTITUTIONS);
    }

    @Override
    public float getMaxStamina() {
        return this.maxStamina
                + SkillTree.bonus(this.skillData.getUnlocked(), SkillEffect.MAX_STAMINA)
                + SkillTree.bonus(this.skillData.getUnlocked(), SkillEffect.ALL_ROUNDED)
                + this.trainingWeightsStaminaBonus
                + this.staminaBonus
                + this.enchantStaminaBonus;
    }

    @Override
    public void setChakra(float chakra) {
        this.chakra = chakra;
    }

    @Override
    public void setStamina(float stamina) {
        this.stamina = stamina;
    }

    @Override
    public void useChakra(float amount, int cooldown) {
        this.chakra -= amount;
        this.chakraRegenInfo.cooldown = Math.max(cooldown, this.chakraRegenInfo.cooldown);
    }

    /**
     * Records that the base pool just paid for something, so the tick before its recovery starts is
     * the same one the base used to give: the pause lives on this layer because this layer is what
     * regenerates the pool now ({@link #creditBonusRegen}). The adapter calls this next to the base's
     * own {@code useChakra}; the base's own cooldown is kept as well, it simply gates a rate of zero.
     */
    public void noteChakraSpent(int cooldownTicks) {
        this.chakraRegenInfo.cooldown = Math.max(cooldownTicks, this.chakraRegenInfo.cooldown);
    }

    /**
     * Called on every server tick a mode pays its upkeep. The first call of a hold starts a fresh
     * clock; a missed tick means the stance was closed in between, so the next hold starts fresh
     * without every ability having to remember to call {@link #resetModeElapsed(ResourceLocation)}.
     *
     * @return seconds this mode has been held continuously, for {@code ModeResourceCurve}.
     */
    public float tickModeElapsed(ResourceLocation modeId) {
        if (modeId == null) {
            return 0.0f;
        }
        ModeClock clock = this.modeClocks.computeIfAbsent(modeId, id -> new ModeClock());
        if (clock.lastActiveTick < 0L || this.sessionTick - clock.lastActiveTick > 1) {
            clock.startedAtTick = this.sessionTick;
            clock.elapsedSeconds = 0.0f;
        } else {
            clock.elapsedSeconds += 1.0f / 20.0f;
        }
        clock.lastActiveTick = this.sessionTick;
        return clock.elapsedSeconds;
    }

    /** @return seconds the mode has been held, without moving the clock (used by the client HUD). */
    public float getModeElapsedSeconds(ResourceLocation modeId) {
        ModeClock clock = modeId == null ? null : this.modeClocks.get(modeId);
        return clock == null ? 0.0f : clock.elapsedSeconds;
    }

    /** Ends a hold now, so re-entering starts cheap even if no tick was missed. */
    public void resetModeElapsed(ResourceLocation modeId) {
        if (modeId == null) {
            return;
        }
        ModeClock clock = this.modeClocks.get(modeId);
        if (clock != null) {
            clock.startedAtTick = this.sessionTick;
            clock.lastActiveTick = -1L;
            clock.elapsedSeconds = 0.0f;
        }
    }

    /**
     * Normalises a mode id to one key: stances may be registered in either namespace, and
     * {@code ToggleState.activeToggles} deliberately reports both spellings of the same stance.
     * Without this a stance held through one toggle set would be counted twice.
     */
    static ResourceLocation canonicalModeId(ResourceLocation id) {
        if (id == null) {
            return null;
        }
        if ("narutomod".equals(id.getNamespace()) && NarutoRegistries.ABILITIES != null
                && NarutoRegistries.ABILITIES.containsKey(new ResourceLocation("narutoaddon", id.getPath()))) {
            return new ResourceLocation("narutoaddon", id.getPath());
        }
        return id;
    }

    /**
     * Advances the residual strain of every mode once per server tick. A mode that is currently held
     * adds a master-scaled tick; one that is off cools exponentially towards zero with its own tau
     * (utility 30 s, eyes 60 s, mid 90-120 s, late 180 s). Both toggle sets are read through
     * {@link ToggleState#activeToggles(INinjaData)}, because a stance switched on from the menu and
     * one switched on by its key live in different sets.
     *
     * <p>A fresh entry freezes the cooling residue as {@link #modeStrainBaseline} BEFORE this tick is
     * added. The curve reads that baseline plus the hold's own elapsed time, so a single continuous
     * hold ramps once, while the live counter still carries the whole hold into the next entry.</p>
     */
    public void tickModeStrain(Set<ResourceLocation> activeToggles) {
        float dt = 1.0f / 20.0f;
        Set<ResourceLocation> active = new HashSet<>();
        if (activeToggles != null) {
            for (ResourceLocation id : activeToggles) {
                ResourceLocation key = canonicalModeId(id);
                if (key != null) {
                    active.add(key);
                }
            }
        }
        // Sage is a state flag rather than a toggle, but it owns a curve row and must cool down after
        // the mode ends just like every eye and body stance.
        if (this.isSageMode()) {
            active.add(SageModeAbility.ID);
        }
        if (!NarutoConfig.modeStrainEnabled) {
            // With the rule switched off there is no strain to carry: dropping it here also keeps a
            // later re-enable from suddenly charging a stale value from before the switch.
            if (!this.modeStrain.isEmpty() || !this.modeStrainBaseline.isEmpty()
                    || !this.modesActiveLastTick.isEmpty()) {
                this.modeStrain.clear();
                this.modeStrainBaseline.clear();
                this.modesActiveLastTick.clear();
            }
        } else {
            for (ResourceLocation key : active) {
                if (!this.modesActiveLastTick.contains(key)) {
                    // Stance just came on: what earlier holds left behind is this hold's starting cost.
                    this.modeStrainBaseline.put(key, this.modeStrain.getOrDefault(key, 0.0f));
                }
                float strainPerTick = dt / ModeResourceCurve.masteryTimeDivisor(this, key);
                // A sage tires more slowly while a stance shares the body: the same factor that cuts
                // the upkeep also slows the residual strain this hold leaves for the next one.
                // Sage's own senin row is excluded - its burn is priced by ModeSynergyRules.
                if (!ModeResourceCurve.isSenin(key)) {
                    strainPerTick *= ModeSynergyRules.sageUpkeepMultiplier(this);
                }
                // Chakra-efficiency armour slows the residual fatigue of every stance as well as
                // its price, so a full set reaches the same 85 % ceiling on both channels.
                strainPerTick *= this.modeStrainMultiplier;
                this.modeStrain.merge(key, strainPerTick, Float::sum);
            }
            this.modesActiveLastTick.clear();
            this.modesActiveLastTick.addAll(active);
            float tauScale = Math.max(0.01f, NarutoConfig.modeStrainTauScale);
            Iterator<Map.Entry<ResourceLocation, Float>> iterator = this.modeStrain.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<ResourceLocation, Float> entry = iterator.next();
                if (active.contains(entry.getKey())) {
                    continue;
                }
                float tau = ModeResourceCurve.restTauSeconds(entry.getKey()) * tauScale * REST_STRETCH;
                float left = tau > 0.0f
                        ? entry.getValue() * (float) Math.exp(-dt / tau)
                        : 0.0f;
                if (left < STRAIN_EPSILON) {
                    iterator.remove();
                } else {
                    entry.setValue(left);
                }
            }
        }
        // The shared pool has its own switch and must keep working when per-mode strain is off.
        this.accumulateCommonStrain(!active.isEmpty(), dt);
    }

    /** @return the extra ramp share the caster's living copies add right now, as a fraction. */
    @Override
    public float getCloneModeLoad() {
        return this.cloneModeLoad;
    }

    /** Adds one shared-fatigue tick when any mode or stance is active. */
    private void accumulateCommonStrain(boolean active, float dt) {
        if (!NarutoConfig.commonStrainEnabled) {
            this.clearCommonStrain();
            return;
        }
        if (active) {
            this.commonStrainSeconds += dt * COMMON_ACCUM_PER_SECOND * this.modeStrainMultiplier;
        }
    }

    /** Cools shared fatigue once per server tick, after both mode and gate accumulation paths. */
    private void decayCommonStrain(float dt) {
        if (!NarutoConfig.commonStrainEnabled) {
            this.clearCommonStrain();
            return;
        }
        float tau = COMMON_TAU_SECONDS * Math.max(0.01f, NarutoConfig.commonStrainTauScale) * REST_STRETCH;
        this.commonStrainSeconds *= (float) Math.exp(-dt / tau);
        if (this.commonStrainSeconds < STRAIN_EPSILON) {
            this.commonStrainSeconds = 0.0f;
        }
    }

    /**
     * @return the strain this hold started with, in equivalent active seconds - the value
     * {@code ModeResourceCurve} adds to the hold's own elapsed time. Zero when the rule is off.
     * The live counter is deliberately NOT returned here: it also includes this hold's ramp and
     * would charge the same seconds a second time.
     */
    public float getModeStrainSeconds(ResourceLocation modeId) {
        if (!NarutoConfig.modeStrainEnabled || modeId == null) {
            return 0.0f;
        }
        ResourceLocation key = canonicalModeId(modeId);
        // A mode held before the first strain tick has no baseline yet; the live value is still the
        // best answer then, and is zero on a fresh session.
        return this.modeStrainBaseline.getOrDefault(key, this.modeStrain.getOrDefault(key, 0.0f));
    }

    /** Writes a mode's residual strain; a non-positive value removes the entry. */
    public void setModeStrainSeconds(ResourceLocation modeId, float seconds) {
        ResourceLocation key = canonicalModeId(modeId);
        if (key == null) {
            return;
        }
        if (seconds <= 0.0f) {
            this.modeStrain.remove(key);
        } else {
            this.modeStrain.put(key, seconds);
        }
    }

    /**
     * Adds residual strain to a mode on top of what it already carries, in equivalent active
     * seconds; negative additions are ignored. The hold baseline is left alone - this only feeds
     * the live counter the next tick cools or reads.
     */
    public void addModeStrainSeconds(ResourceLocation modeId, float seconds) {
        ResourceLocation key = canonicalModeId(modeId);
        if (key == null || seconds <= 0.0f) {
            return;
        }
        this.modeStrain.merge(key, seconds, Float::sum);
    }

    /**
     * @return the live accumulated strain of a mode right now, in equivalent active seconds - this
     * hold's own ramp plus whatever earlier holds left behind. Unlike {@link #getModeStrainSeconds},
     * which freezes the residue at the start of a hold for the curve, this is the number that grows
     * while the stance is up: the one a burnout threshold is measured against.
     */
    public float getLiveModeStrainSeconds(ResourceLocation modeId) {
        if (!NarutoConfig.modeStrainEnabled || modeId == null) {
            return 0.0f;
        }
        ResourceLocation key = canonicalModeId(modeId);
        return key == null ? 0.0f : this.modeStrain.getOrDefault(key, 0.0f);
    }

    /** Clears every mode's strain and hold baseline at once, so a rested ninja starts cheap. */
    public void clearModeStrain() {
        this.modeStrain.clear();
        this.modeStrainBaseline.clear();
        this.modesActiveLastTick.clear();
    }

    /**
     * Takes a share of every lingering fatigue at once: each mode's residual strain and its hold
     * baseline, the shared fatigue from all modes and the gates' afterglow are scaled by
     * {@code 1 - fraction}. The maps are pruned rather than kept as near-zero dust, so the next hold
     * looks exactly like a fresh one after a full meal. Used by food; death and a natural wake-up
     * clear everything instead.
     */
    @Override
    public void relieveStrainFraction(float fraction) {
        if (fraction <= 0.0f) {
            return;
        }
        float keep = 1.0f - Math.min(1.0f, fraction);
        this.commonStrainSeconds *= keep;
        if (this.commonStrainSeconds < STRAIN_EPSILON) {
            this.commonStrainSeconds = 0.0f;
        }
        scaleStrainMap(this.modeStrain, keep);
        scaleStrainMap(this.modeStrainBaseline, keep);
        this.gateStrainSeconds *= keep;
        this.gateStrainBaseline *= keep;
        if (this.gateStrainSeconds < STRAIN_EPSILON) {
            this.gateStrainSeconds = 0.0f;
        }
        if (this.gateStrainBaseline < STRAIN_EPSILON) {
            this.gateStrainBaseline = 0.0f;
        }
    }

    /** Multiplies every entry of a strain map by {@code keep}, dropping entries that fade to dust. */
    private static void scaleStrainMap(Map<ResourceLocation, Float> map, float keep) {
        if (map.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<ResourceLocation, Float>> iterator = map.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<ResourceLocation, Float> entry = iterator.next();
            float left = entry.getValue() * keep;
            if (left < STRAIN_EPSILON) {
                iterator.remove();
            } else {
                entry.setValue(left);
            }
        }
    }

    @Override
    public float getCommonStrainSeconds() {
        return this.commonStrainSeconds;
    }

    @Override
    public void setCommonStrainSeconds(float seconds) {
        this.commonStrainSeconds = Math.max(0.0f, seconds);
    }

    @Override
    public void clearCommonStrain() {
        this.commonStrainSeconds = 0.0f;
    }

    @Override
    public float getGreatRegenBuffer() {
        return this.greatRegenBuffer;
    }

    @Override
    public void setGreatRegenBuffer(float amount) {
        this.greatRegenBuffer = Math.max(0.0f, amount);
    }

    @Override
    public boolean isGreatRegenActive() {
        return this.greatRegenActive;
    }

    @Override
    public void setGreatRegenActive(boolean active) {
        this.greatRegenActive = active;
    }

    @Override
    public long getHundredSealFreeUntil() {
        return this.hundredSealFreeUntil;
    }

    @Override
    public void setHundredSealFreeUntil(long gameTime) {
        this.hundredSealFreeUntil = gameTime;
    }

    @Override
    public long getHundredSealCooldownUntil() {
        return this.hundredSealCooldownUntil;
    }

    @Override
    public void setHundredSealCooldownUntil(long gameTime) {
        this.hundredSealCooldownUntil = gameTime;
    }

    @Override
    public boolean isHundredSealFreeChakra() {
        return this.hundredSealFreeChakra;
    }

    @Override
    public void setHundredSealFreeChakra(boolean active) {
        this.hundredSealFreeChakra = active;
    }

    /**
     * @return the worst residual strain of any mode, in equivalent active seconds, or zero when the
     *         rule is off. A mode that is still on has its live counter; a cooling one keeps its
     *         own, so the HUD shows the number that actually makes the next entry expensive instead
     *         of only looking at stances that happen to be up right now.
     */
    @Override
    public float getPeakModeStrainSeconds() {
        if (!NarutoConfig.modeStrainEnabled || this.modeStrain.isEmpty()) {
            return 0.0f;
        }
        float peak = 0.0f;
        for (float value : this.modeStrain.values()) {
            if (value > peak) {
                peak = value;
            }
        }
        return peak;
    }

    @Override
    public int getRestedTimer() {
        return this.restedTimer;
    }

    @Override
    public void setRestedTimer(int ticks) {
        this.restedTimer = Math.max(0, ticks);
    }

    /** Stamina's half of {@link #noteChakraSpent(int)}. */
    public void noteStaminaSpent(int cooldownTicks) {
        this.staminaRegenInfo.cooldown = Math.max(cooldownTicks, this.staminaRegenInfo.cooldown);
    }

    /** Extra stamina every action costs, from the training weights the body is carrying. */
    private float staminaCostMultiplier = 1.0f;

    /**
     * The current cost multiplier, refreshed on this layer's tick: training weights make every action
     * cost more until the body learns to carry them, and a sage's body is held up by nature, so
     * everything costs half. The adapter multiplies what an ability spends through here, because the
     * pool itself is the base's and it knows nothing about either.
     */
    public float staminaCostMultiplier() {
        return this.staminaCostMultiplier;
    }

    @Override
    public void useStamina(float amount, int cooldown) {
        this.stamina -= amount * this.staminaCostMultiplier;
        this.staminaRegenInfo.cooldown = Math.max(cooldown, this.staminaRegenInfo.cooldown);
    }

    @Override
    public void useSubstitution(float amount) {
        this.substitutions -= amount;
    }

    @Override
    public void addChakra(float amount) {
        this.chakra = Math.min(Math.max(this.chakra + amount, 0), this.getMaxChakra());
    }

    @Override
    public void addStamina(float amount) {
        this.stamina = Math.min(Math.max(this.stamina + amount, 0), this.getMaxStamina());
    }

    @Override
    public float getChakraBonus() {
        return this.chakraBonus;
    }

    @Override
    public void addChakraBonus(float amount) {
        this.chakraBonus += amount;
    }

    @Override
    public float getStaminaBonus() {
        return this.staminaBonus;
    }

    @Override
    public void addStaminaBonus(float amount) {
        this.staminaBonus += amount;
    }

    @Override
    public float getChakraRegenBonus() {
        return this.chakraRegenBonus;
    }

    @Override
    public void addChakraRegenBonus(float amount) {
        this.chakraRegenBonus += amount;
    }

    @Override
    public float getEnchantChakraRegenMultiplier() {
        return this.enchantChakraRegenMultiplier;
    }

    @Override
    public void setEnchantChakraRegenMultiplier(float multiplier) {
        this.enchantChakraRegenMultiplier = Math.max(0.0f, multiplier);
    }

    @Override
    public float getEnchantStaminaRegenMultiplier() {
        return this.enchantStaminaRegenMultiplier;
    }

    @Override
    public void setEnchantStaminaRegenMultiplier(float multiplier) {
        this.enchantStaminaRegenMultiplier = Math.max(0.0f, multiplier);
    }

    @Override
    public float getEnchantSeninRegenMultiplier() {
        return this.enchantSeninRegenMultiplier;
    }

    @Override
    public void setEnchantSeninRegenMultiplier(float multiplier) {
        this.enchantSeninRegenMultiplier = Math.max(0.0f, multiplier);
    }

    /** Sets the worn armour's recovery share, summed by {@code NarutoArmorEvents} every tick. */
    public void setArmorChakraRegenFraction(float fraction) {
        this.armorChakraRegenFraction = Math.max(0.0f, fraction);
    }

    @Override
    public float getTechniqueCostMultiplier() {
        return this.techniqueCostMultiplier;
    }

    @Override
    public void setTechniqueCostMultiplier(float multiplier) {
        this.techniqueCostMultiplier = Math.max(0.0f, multiplier);
    }

    @Override
    public float getModeStrainMultiplier() {
        return this.modeStrainMultiplier;
    }

    @Override
    public void setModeStrainMultiplier(float multiplier) {
        this.modeStrainMultiplier = Math.max(0.0f, multiplier);
    }

    /**
     * Lends chakra regeneration from the divided cloak. Two cloaks do not stack: the stronger loan
     * wins and its timer is refreshed, because the same body cannot be fed twice by one idea.
     */
    @Override
    public void applySharedChakraRegen(float perSecond, int ticks) {
        if (perSecond <= 0.0f || ticks <= 0) {
            return;
        }
        this.sharedChakraRegen = Math.max(this.sharedChakraRegen, perSecond);
        this.sharedChakraRegenTicks = Math.max(this.sharedChakraRegenTicks, ticks);
    }

    /** Lends chakra capacity while an ally stands under the divided cloak. */
    @Override
    public void applySharedChakraCapacity(float amount, int ticks) {
        if (amount <= 0.0f || ticks <= 0) {
            return;
        }
        this.sharedChakraCapacity = Math.max(this.sharedChakraCapacity, amount);
        this.sharedChakraCapacityTicks = Math.max(this.sharedChakraCapacityTicks, ticks);
    }

    /** @return the capacity currently lent by a divided cloak, or zero when the loan has lapsed. */
    private float lentChakraCapacity() {
        return this.sharedChakraCapacityTicks > 0 ? this.sharedChakraCapacity : 0.0f;
    }

    @Override
    public float getStaminaRegenBonus() {
        return this.staminaRegenBonus;
    }

    @Override
    public void addStaminaRegenBonus(float amount) {
        this.staminaRegenBonus += amount;
    }

    @Override
    public int getVitalityBonus() {
        return this.vitalityBonus;
    }

    @Override
    public void addVitalityBonus(int amount) {
        this.vitalityBonus += amount;
    }

    @Override
    public int getStrengthBonus() {
        return this.strengthBonus;
    }

    @Override
    public void addStrengthBonus(int amount) {
        this.strengthBonus += amount;
    }

    @Override
    public void setInvisibleTicks(int ticks) {
        this.invisibleTicks = ticks;
    }

    @Override
    public boolean getInvisible() {
        return this.isInvisible;
    }

    @Override
    public Vec3 getSubstitutionLoc() {
        return this.substitutionLocation;
    }

    @Override
    public ResourceLocation getSubstitutionDimension() {
        return this.substitutionDimension;
    }

    @Override
    public void setSubstitutionLoc(Vec3 loc, ResourceLocation dimension) {
        this.substitutionLocation = loc;
        this.substitutionDimension = dimension;
    }

    @Override
    public Vec3 getMarkerLoc() {
        return this.markerLocation;
    }

    @Override
    public ResourceLocation getMarkerDimension() {
        return this.markerDimension;
    }

    @Override
    public void setMarkerLoc(Vec3 loc, ResourceLocation dimension) {
        this.markerLocation = loc;
        this.markerDimension = dimension;
    }

    @Override
    public Vec3 getDeathmarkLoc() {
        return this.deathmarkLocation;
    }

    @Override
    public ResourceLocation getDeathmarkDimension() {
        return this.deathmarkDimension;
    }

    @Override
    public void setDeathmarkLoc(Vec3 loc, ResourceLocation dimension) {
        this.deathmarkLocation = loc;
        this.deathmarkDimension = dimension;
    }

    @Override
    public SupplyChestContainer getSupplyChest() {
        // The slot limit follows the same rounded mastery percentage the technique row shows:
        // 27 slots at 0 %, 243 at 74 %, unlimited from 75 % on. Recomputing on every access means
        // death decay shrinks the deposit limit at once while keeping any items already stored.
        int percent = Math.round(Mastery.level(this, SUPPLY_CHEST_ABILITY_ID) * 100f);
        this.supplyChest.setCapacity(SupplyChestContainer.capacityForPercent(percent));
        return this.supplyChest;
    }

    @Override
    public Vec3 getKamuiReturnLoc() {
        return this.kamuiReturnLocation;
    }

    @Override
    public ResourceLocation getKamuiReturnDimension() {
        return this.kamuiReturnDimension;
    }

    @Override
    public void setKamuiReturnLoc(Vec3 loc, ResourceLocation dimension) {
        this.kamuiReturnLocation = loc;
        this.kamuiReturnDimension = dimension;
    }

    @Override
    public float getSeninMana() {
        return this.seninMana;
    }

    @Override
    public void setSeninMana(float mana) {
        this.seninMana = Math.min(Math.max(mana, 0.0f), this.getMaxSeninMana());
    }

    @Override
    public void addSeninMana(float mana) {
        // The open mode burns the pool and cannot be refuelled while it burns. Every source - the
        // passive trickle, the gathering technique, meditating clones, an armour enchantment - comes
        // through here, so this is the one place that guarantees a sage always runs out: without it,
        // any trickle at all (one clone's 0.2 a tick against a 0.02 burn) held the mode up forever
        // and the whole trade of the branch - gather first, then fight - disappeared.
        if (mana > 0.0f && this.isSageMode()) {
            return;
        }
        this.setSeninMana(this.seninMana + mana);
    }

    @Override
    public float getMaxSeninMana() {
        // Nature energy is learned, not innate: with no gathering technique there is no pool, so a
        // fresh ninja has no senin bar and cannot stock nature energy before buying the sage branch.
        if (!AbilityUnlocks.hasSenjutsu(this)) {
            return 0.0f;
        }
        return NarutoConfig.maxSeninMana + this.eyeSeninBonus
                + SkillTree.bonus(this.skillData.getUnlocked(), SkillEffect.SENIN_MANA)
                + this.enchantSeninBonus
                + this.seninCapacityBonus;
    }

    @Override
    public boolean isSageMode() {
        return this.sageMode;
    }

    @Override
    public void setSageMode(boolean sage) {
        this.sageMode = sage;
    }

    @Override
    public int getSageFrogCount() {
        return this.sageFrogCount;
    }

    @Override
    public void setSageFrogCount(int count) {
        this.sageFrogCount = Math.max(0, count);
    }

    @Override
    public int getSixPathsOrbs() {
        return this.sixPathsOrbs;
    }

    @Override
    public void setSixPathsOrbs(int orbs) {
        this.sixPathsOrbs = orbs;
    }

    @Override
    public int getTenseiganOrbs() {
        return this.tenseiganOrbs;
    }

    @Override
    public void setTenseiganOrbs(int orbs) {
        this.tenseiganOrbs = orbs;
    }

    @Override
    public int getSealVesselIntegrity() {
        return this.sealVesselIntegrity;
    }

    @Override
    public void setSealVesselIntegrity(int integrity) {
        this.sealVesselIntegrity = integrity;
    }

    @Override
    public float getSensingRadius() {
        return this.sensingRadius;
    }

    @Override
    public void setSensingRadius(float radius) {
        this.sensingRadius = Math.max(radius, 0f);
    }

    @Override
    public float getFoodReserve() {
        return this.foodReserve;
    }

    @Override
    public void setFoodReserve(float amount) {
        this.foodReserve = Math.max(amount, 0.0f);
    }

    @Override
    public int getNightVisionTicks() {
        return this.nightVisionTicks;
    }

    @Override
    public void setNightVisionTicks(int ticks) {
        this.nightVisionTicks = Math.max(ticks, 0);
    }

    @Override
    public String getHengeTarget() {
        return this.hengeTarget == null ? "" : this.hengeTarget;
    }

    @Override
    public void setHengeTarget(String uuid) {
        this.hengeTarget = uuid == null ? "" : uuid;
    }

    @Override
    public String getHengeEntityType() {
        return this.hengeEntityType == null ? "" : this.hengeEntityType;
    }

    @Override
    public void setHengeEntityType(String entityType) {
        this.hengeEntityType = entityType == null ? "" : entityType;
    }

    @Override
    public String getHengeName() {
        return this.hengeName == null ? "" : this.hengeName;
    }

    @Override
    public void setHengeName(String name) {
        this.hengeName = name == null ? "" : name;
    }

    @Override
    public int getHengeTicks() {
        return this.hengeTicks;
    }

    @Override
    public void setHengeTicks(int ticks) {
        this.hengeTicks = Math.max(ticks, 0);
    }

    @Override
    public boolean isHenged() {
        return this.hengeTicks > 0
                && (!this.getHengeTarget().isEmpty() || !this.getHengeEntityType().isEmpty());
    }

    @Override
    public DoubleJumpData getDoubleJumpData() {
        if (this.doubleJumpData == null) {
            this.doubleJumpData = new DoubleJumpData(false);
        }
        return this.doubleJumpData;
    }

    @Override
    public ResourceLocation getCurrentlyChanneledAbility() {
        return this.currentlyChanneled;
    }

    @Override
    public int getCurrentlyChanneledTicks() {
        return this.ticksChanneled;
    }

    @Override
    public void setCurrentlyChanneledAbility(Player player, Ability ability) {
        if (ability != null) {
            if (ability.castingSound() != null) {
                player.level().playSound(null, player, ability.castingSound(), SoundSource.PLAYERS, 0.5f, 1.0f);
            }
            ability.emitNoise(player);

            if(!(ability instanceof Ability.Channeled channeled && channeled.hideChannelMessages())) {
                if (ability instanceof Ability.Channeled channeled && channeled.useChargedMessages()) {
                    player.displayClientMessage(Component.translatable("jutsu.charge.start", Component.translatable(ability.getTranslationKey(this, 1)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.GREEN), true);
                } else {
                    player.displayClientMessage(Component.translatable("jutsu.channel.start", Component.translatable(ability.getTranslationKey(this, 1)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.GREEN), true);
                }
            }

            NarutoRegistries.ABILITIES.getResourceKey(ability)
                    .ifPresent(abilityResourceKey -> this.currentlyChanneled = abilityResourceKey.location());
        } else {
            // A server-side refusal closes the channel with a mark from {@link ChannelEnd}; the
            // technique already said why, so the generic "you stopped holding" line is skipped.
            boolean silent = ChannelEnd.consume(player);
            if (!silent && this.currentlyChanneled != null) {
                Ability currentAbility = NarutoAbilities.byId(this.currentlyChanneled);
                if( currentAbility != null) {
                    if(!(currentAbility instanceof Ability.Channeled channeled && channeled.hideChannelMessages())) {
                        if (currentAbility instanceof Ability.Channeled channeled && channeled.useChargedMessages()) {
                            player.displayClientMessage(Component.translatable("jutsu.cast", Component.translatable(currentAbility.getTranslationKey(this, this.ticksChanneled - 1)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.GREEN), true);
                        } else {
                            player.displayClientMessage(Component.translatable("jutsu.channel.stop", Component.translatable(currentAbility.getTranslationKey(this)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
                        }
                    }
                }
            }
            this.currentlyChanneled = null;
        }
        this.ticksChanneled = 0;
    }

    /*
     * The nested data below is contractually never null, and every getter repairs a missing object
     * instead of handing it out.
     *
     * sekclib replays a player's globally synced fields to whoever starts tracking them, and it
     * replays the raw tracker values - a tracker that has not ticked yet sends "no data", which the
     * packet spells as null. The client handler then writes that null straight into the field through
     * a method handle, so a player who logs in during the same tick another player starts watching
     * them arrives with these objects wiped. A null here used to fall straight into a renderer and
     * take the game down (see SixPathsOrbRenderer). Starting from an empty object is safe: the next
     * real update of the field replaces it.
     */

    @Override
    public ToggleAbilityData getToggleAbilityData() {
        if (this.toggleAbilityData == null) {
            this.toggleAbilityData = new ToggleAbilityData();
        }
        return this.toggleAbilityData;
    }

    @Override
    public MasteryData getMasteryData() {
        if (this.masteryData == null) {
            this.masteryData = new MasteryData();
        }
        return this.masteryData;
    }

    @Override
    public SkillData getSkillData() {
        if (this.skillData == null) {
            this.skillData = new SkillData();
        }
        return this.skillData;
    }

    @Override
    public AbsorptionData getAbsorptionData() {
        if (this.absorptionData == null) {
            this.absorptionData = new AbsorptionData();
        }
        return this.absorptionData;
    }

    @Override
    public DisabledAbilityData getDisabledAbilityData() {
        if (this.disabledAbilityData == null) {
            this.disabledAbilityData = new DisabledAbilityData();
        }
        return this.disabledAbilityData;
    }

    @Override
    public boolean isAbilityDisabled(ResourceLocation abilityId) {
        if (abilityId == null || !this.disabledAbilityData.contains(abilityId)) {
            return false;
        }
        // Only techniques the menu can put aside count. Menu buttons (the supply chest) are
        // clickable but have no cast to block, so a stale entry must not block them.
        Ability ability = NarutoAbilities.byId(abilityId);
        return ability != null && ability.canBeDisabledFromMenu();
    }

    @Override
    public boolean isMenuClickAll() {
        return this.menuClickAll;
    }

    @Override
    public void setMenuClickAll(boolean enabled) {
        this.menuClickAll = enabled;
    }

    @Override
    public boolean hasClaimedBossMilestone(String bossId) {
        return this.claimedBossMilestones.contains(bossId);
    }

    @Override
    public void claimBossMilestone(String bossId) {
        this.claimedBossMilestones.add(bossId);
    }

    @Override
    public Set<String> getClaimedBossMilestones() {
        return java.util.Collections.unmodifiableSet(this.claimedBossMilestones);
    }

    @Override
    public void clearBossMilestones() {
        this.claimedBossMilestones.clear();
    }

    @Override
    public int getProgressionVersion() {
        return this.progressionVersion;
    }

    @Override
    public void setProgressionVersion(int version) {
        this.progressionVersion = version;
    }

    @Override
    public int getLegacyGateCap() {
        return this.legacyGateCap;
    }

    @Override
    public void setLegacyGateCap(int cap) {
        this.legacyGateCap = cap;
    }

    @Override
    public Set<ResourceLocation> getLegacyModeExceptions() {
        return java.util.Set.copyOf(this.legacyModeExceptions);
    }

    @Override
    public void setLegacyModeExceptions(Set<ResourceLocation> modes) {
        this.legacyModeExceptions.clear();
        if (modes != null) {
            this.legacyModeExceptions.addAll(modes);
        }
    }

    @Override
    public boolean isLegacyProgression() {
        return this.legacyProgression;
    }

    @Override
    public void setLegacyProgression(boolean legacy) {
        this.legacyProgression = legacy;
    }
    @Override
    public String getNinjaRank() {
        return this.ninjaRank;
    }

    @Override
    public void setNinjaRank(String rank) {
        this.ninjaRank = rank == null ? "" : rank;
    }

    @Override
    public String getNatureAffinity() {
        return this.natureAffinity;
    }

    @Override
    public void setNatureAffinity(String affinity) {
        this.natureAffinity = affinity == null ? "" : affinity;
    }

    @Override
    public boolean isHandbookGiven() {
        return this.handbookGiven;
    }

    @Override
    public void setHandbookGiven(boolean given) {
        this.handbookGiven = given;
    }

    @Override
    public boolean hasMangekyoAwakening() {
        return this.mangekyoAwakening;
    }

    @Override
    public void setMangekyoAwakening(boolean awakened) {
        this.mangekyoAwakening = awakened;
    }

    @Override
    public GuidebookData getGuidebookData() {
        return this.guidebookData;
    }

    @Override
    public BountyData getBountyData() {
        return this.bountyData;
    }

    @Override
    public MeditationData getMeditationData() {
        return this.meditationData;
    }

    /**
     * The soft price of an empty pool: below {@link #EXHAUSTION_THRESHOLD} the caster moves a little
     * slower. It is refreshed every tick and removes itself as soon as the pool is back above the
     * line, so it never becomes a death spiral, and it is never applied in creative or spectator.
     *
     * <p>The numbers are handed in by the caller instead of being read off this layer's own fields:
     * since the bar moved into the base capability this layer's {@code chakra} is never written, so
     * checking it here would slow every player down whose dead pool happens to sit at zero.</p>
     */
    private void updateExhaustion(Player player, float chakra, float maxChakra) {
        boolean exhausted = NarutoConfig.chakraExhaustionEnabled
                && maxChakra > 0.0f
                && chakra < maxChakra * EXHAUSTION_THRESHOLD
                && !player.isCreative() && !player.isSpectator();
        if (exhausted) {
            player.addEffect(new MobEffectInstance(NarutoEffects.CHAKRA_EXHAUSTION.get(),
                    EXHAUSTION_TICKS, 0, true, false));
        } else {
            player.removeEffect(NarutoEffects.CHAKRA_EXHAUSTION.get());
        }
    }

    /**
     * The interface's own tick, which the adapter never reaches: {@link AddonNinjaData} ticks this
     * layer through {@link #updateAddonLayer(Player, com.sekwah.narutomod.capabilities.INinjaData)},
     * because that is the half that has the base pool in hand. This used to be a full second copy of
     * the layer's tick - regeneration with its own multipliers, substitutions and the channel upkeep -
     * and none of it ever ran: the pools, the channels and their cooldowns all live in the base
     * capability, which ticks them itself. Anything that reached this method by another road would
     * have credited every one of them a second time.
     *
     * <p>So it delegates instead of duplicating: the layer is ticked exactly once per player per
     * tick, whatever brought the call here, and there is only one copy of the regeneration rules to
     * keep in step with the config.</p>
     */
    @Override
    public void updateDataServer(Player player) {
        player.getCapability(com.sekwah.narutomod.capabilities.NinjaCapabilityHandler.NINJA_DATA)
                .ifPresent(base -> this.updateAddonLayer(player, base));
    }

    /**
     * The half of {@link #updateDataServer(Player)} that a player actually reaches through
     * {@link AddonNinjaData}. The adapter keeps chakra, stamina, substitutions, the channeled cast and
     * the delayed tick events in the base capability (it delegates every one of them), so those must
     * not be ticked here as well - doing so would regenerate a pool that gameplay never reads and
     * would double-handle a channel. What stays on this layer, and is therefore the only thing ticked
     * here, is state nothing else knows about: the cooldown map the abilities write into, delayed
     * events scheduled straight on this layer, the training weight multipliers and the double jump
     * flag this layer hands to the adapter - plus the parts of chakra and stamina the base pool has
     * no notion of, which are paid into it instead of being ticked here (see
     * {@link #creditBonusRegen}).
     *
     * @param base the base capability, i.e. the pool the player actually casts from
     */
    public void updateAddonLayer(Player player, com.sekwah.narutomod.capabilities.INinjaData base) {
        this.getConfigData();
        // Mode clocks read this counter once per server tick. An upkeep call lands between two ticks,
        // so consecutive holds have exactly one tick of gap and a closed mode shows a larger one.
        this.sessionTick++;
        // The strain of held modes is charged on the server tick, not inside any technique's cost
        // path, so it also covers stances that are paid for by another system. The adapter is the
        // capability's public face: ToggleState needs it to see the base mod's toggle set as well as
        // the addon's own, and falls back to this layer when the adapter is not yet attached.
        INinjaData adapter = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(this);
        Set<ResourceLocation> activeToggles = ToggleState.activeToggles(adapter);
        this.tickModeStrain(activeToggles);
        // A squad of copies wears the same cloak and eye the caster does, so it also climbs the ramp
        // faster and, through the same fraction, shares the practice of holding it. The scan is the
        // only expensive part and runs on its own slower beat; the drain readers and the mastery
        // funnel just take the cached fraction. With no stance, eye or channel up there is nothing
        // to tire and nothing extra to learn, so the load is dropped to zero.
        if (this.sessionTick % CLONE_LOAD_INTERVAL_TICKS == 0) {
            boolean modeUp = !activeToggles.isEmpty() || this.isSageMode()
                    || adapter.getCurrentlyChanneledAbility() != null;
            this.cloneModeLoad = modeUp ? CloneModeStrain.load(player, this) : 0.0f;
        }
        // The gates' afterglow is ticked here rather than inside the technique's maintain(), which
        // returns early when no gate is open: a closed caster still has to cool down.
        this.tickGateStrain(player);
        // Both paths above may add shared fatigue, but it cools only once per server tick.
        this.decayCommonStrain(1.0f / 20.0f);
        // Loans from a divided cloak run their own clocks: an ally who steps out of reach stops being
        // carried even if the caster logs out, and nothing has to be taken back by hand.
        if (this.sharedChakraCapacityTicks > 0 && --this.sharedChakraCapacityTicks == 0) {
            this.sharedChakraCapacity = 0.0f;
        }
        if (this.sharedChakraRegenTicks > 0 && --this.sharedChakraRegenTicks == 0) {
            this.sharedChakraRegen = 0.0f;
        }
        // The adapter forwards its own delayed events to the base capability, so this list is
        // normally empty; ticking it keeps the layer consistent if anything schedules on it directly.
        Iterator<DelayedPlayerTickEvent> iterator = this.delayedTickEvents.iterator();
        while (iterator.hasNext()) {
            DelayedPlayerTickEvent event = iterator.next();
            event.tick();
            if (event.shouldRun()) {
                event.run(player);
                iterator.remove();
            }
        }

        // Cooldowns are this layer's alone: Ability.Cooldown#registerCooldown writes into this map via
        // INinjaData#getCooldownEvents and nothing else ever ticks it, so without this loop a finished
        // cooldown is never dropped and checkCooldown keeps refusing the technique forever.
        ArrayList<String> completeList = new ArrayList<>(this.cooldownTickEvents.keySet());
        for (String name : completeList) {
            CooldownTickEvent event = this.cooldownTickEvents.get(name);
            event.tick();
            if (event.isComplete()) {
                this.cooldownTickEvents.remove(name);
            }
        }

        // Weight is only worth scanning for when some is actually carried: the three bonuses below
        // are all zero without it.
        if (com.sekwah.narutoaddon.item.TrainingWeightsItem.isCarrying(player)) {
            this.staminaCostMultiplier = com.sekwah.narutoaddon.item.TrainingWeightsItem
                    .staminaMultiplier(player);
            this.trainingWeightsStaminaBonus = com.sekwah.narutoaddon.item.TrainingWeightsItem
                    .staminaCapacityBonus(player);
            this.trainingWeightsRegenBonus = com.sekwah.narutoaddon.item.TrainingWeightsItem
                    .staminaRegenBonus(player);
        } else {
            this.staminaCostMultiplier = 1.0f;
            this.trainingWeightsStaminaBonus = 0.0f;
            this.trainingWeightsRegenBonus = 0.0f;
        }
        // A sage's body is held up by nature: everything costs half the stamina it should.
        if (this.isSageMode() && NarutoConfig.sageBuffsEnabled) {
            this.staminaCostMultiplier *= 0.5f;
        }

        // This layer owns the double jump flag the adapter hands out, so re-arming it on the ground
        // has to happen in its tick. A frog never re-arms it: a second leap is not something a toad
        // can make, and leaving the flag set made the client's stuckCheck hand it back in mid-air.
        if (com.sekwah.narutoaddon.util.FrogState.isFrog(this)) {
            this.doubleJumpData.canDoubleJumpServer = false;
        } else if (player.onGround()) {
            this.doubleJumpData.canDoubleJumpServer = true;
        }

        // Ordered last on purpose: the weight multipliers scanned just above feed the stamina half of
        // this, and the base pool has already regenerated itself by now, so what is paid in here is
        // always an addition on top of it.
        this.creditBonusRegen(player, base);
        // Spend the tick before taking one off the rested window, so a 600-tick buff pays out 600
        // ticks of faster chakra regeneration rather than 599.
        if (this.restedTimer > 0) {
            this.restedTimer--;
        }
        // Exhaustion is about the real bar, so it is judged on the base pool's numbers.
        this.updateExhaustion(player, base.getChakra(), base.getMaxChakra());
        // Refresh the combined reserve before the caller serializes the sync snapshot. Curios slots
        // are counted ahead of the inventory by ChakraBatteryItem, and only the player's own batteries
        // contribute, so the HUD cannot show somebody else's charge as theirs.
        this.batteryStored = ChakraBatteryItem.accessibleCharge(player);
        this.batteryTotal = ChakraBatteryItem.accessibleCapacity(player);
        // Rebuild the HUD snapshot on the same second the pool and the reserve were just refreshed.
        if (this.sessionTick % MODE_FORECAST_INTERVAL_TICKS == 0) {
            this.updateModeForecast(player, base, adapter, activeToggles);
        }
    }

    /**
     * The whole trickle of both bars, paid into the base pool once per tick.
     *
     * <p>The base capability holds chakra and stamina, and while {@code overrideBasePool} is on the
     * base's own rates are zeroed ({@code NarutoConfig#applyBasePool}), so this is not an addition on
     * top of anything: it is the regeneration. The rate comes from this mod's config - the same
     * values the base used to read from its own file - plus everything the base cannot know about:
     * the tree's regeneration nodes, the regeneration bonuses picked up from scrolls and armour, and
     * the training weights' hard-won recovery.</p>
     *
     * <p>The brakes live here too, and that is the reason the rate was taken over at all: the base's
     * arithmetic is a bare {@code stamina += config}, with nowhere to put them. They are:</p>
     * <ul>
     *     <li>the pause after spending ({@code noteStaminaSpent}/{@code noteChakraSpent} on the
     *     adapter's {@code useStamina}/{@code useChakra} fill this layer's own cooldowns, because the
     *     base's cooldown only ever gated the base's now-zero rate);</li>
     *     <li>a bar taken to zero leaves the body winded for five seconds, and the bar comes back at
     *     half rate until then - spending the last point has to cost something;</li>
     *     <li>armour weight: every armour point takes 1% off the recovery, up to 30% - a sage, held up
     *     by nature, does not feel it;</li>
     *     <li>chakra flow multiplies the chakra trickle while the effect is up;</li>
     *     <li>creative is ten times faster rather than free, so a creative caster still pays;</li>
     *     <li>open gates stop both: the stance eats faster than the body can gather. Ruptured
     *     tenketsu and a genjutsu stop chakra gathering for the same reason.</li>
     * </ul>
     *
     * <p>Ceilings stay the base's: the capacity this layer adds is folded into the base's own maximum
     * by {@code BaseNinjaDataCapacityMixin}, so {@code addChakra}/{@code addStamina} clamp against the
     * real bar and nothing here can push a pool past what it can hold.</p>
     */
    private void creditBonusRegen(Player player, com.sekwah.narutomod.capabilities.INinjaData base) {
        if (base == null) {
            return;
        }
        // Tick both pauses unconditionally: a cooldown has to run out whether or not the bar can
        // currently be topped up.
        boolean chakraReady = this.chakraRegenInfo.canRegen();
        boolean staminaReady = this.staminaRegenInfo.canRegen();
        // The base only regenerated in ninja mode, so a trickle outside it would be the only thing
        // moving the bar; keep both out together.
        if (!base.isNinjaModeEnabled()) {
            return;
        }
        // Open gates burn both pools faster than they come back: while any gate is open neither bar
        // moves, which is the price of the stance.
        if (this.getGateCount() > 0) {
            return;
        }

        // Chakra is paid through the one helper the mode forecast reads too, so the timer can never
        // promise a refill the pool is not actually receiving.
        float chakraRegen = this.currentChakraRegenPerTick(player, base, chakraReady);
        if (chakraRegen > 0.0f) {
            base.addChakra(chakraRegen);
        }

        // Config is per tick; the weights and scroll shares are no longer flat additions, they join
        // the additive pool below and scale this base.
        float staminaRegen = (NarutoConfig.overrideBasePool ? NarutoConfig.staminaRegen : 0.0f);
        if (staminaRegen > 0.0f && staminaReady) {
            // Running dry leaves the body winded for a few seconds: the bar comes back at half rate,
            // which is what makes spending the last point a decision rather than a formality.
            if (base.getStamina() <= 0.0f) {
                player.getPersistentData().putLong("narutomod:winded_until",
                        player.level().getGameTime() + 100L);
            }
            if (player.getPersistentData().getLong("narutomod:winded_until")
                    > player.level().getGameTime()) {
                staminaRegen *= 0.5f;
            }
            // Weight is real: every point of armour takes a little off the recovery. A sage does not
            // feel the weight - nature carries it - so the penalty is waived in sage mode.
            if (!(this.isSageMode() && NarutoConfig.sageBuffsEnabled)) {
                staminaRegen *= 1.0f - Math.min(0.3f, player.getArmorValue() * 0.01f);
            }
            if (player.isCreative()) {
                staminaRegen *= CREATIVE_REGEN_MULTIPLIER;
            }
            // The tree's stamina-regen nodes, the training weights' hard-won recovery and the scroll
            // share are additive percentages of the natural flow, applied before the enchantment
            // multiplier: the same fractions scale whatever the base rate is.
            staminaRegen *= 1.0f
                    + SkillTree.bonus(this.skillData.getUnlocked(), SkillEffect.STAMINA_REGEN)
                    + this.trainingWeightsRegenBonus + this.staminaRegenBonus;
            // The armour's regeneration enchantment accelerates the natural flow instead of topping
            // the bar up: the same multiplier is read by the stamina the caster actually receives.
            staminaRegen *= this.enchantStaminaRegenMultiplier;
            base.addStamina(staminaRegen);
        }
    }

    /**
     * Chakra regeneration the base pool is credited with this tick, in points per tick. This is the
     * single source of the rate: the payment above and the mode forecast both call it, so a chakra
     * flow or rested bonus that speeds up recovery also lengthens the mode's remaining time. The
     * method is pure apart from reading state - the post-spend cooldown is consumed by the caller
     * through {@link RegenInfo#canRegen()} exactly once per server tick. The forecast always passes
     * {@code true} so a short spend cannot twitch its number; a row that keeps the pause raised for
     * the whole hold is handled by the caller, which drops this trickle instead of pricing one
     * refresh with a momentary zero.
     *
     * @param chakraReady whether the post-spend pause is over; the tick passes the real answer and
     *                    the forecast always passes {@code true}
     */
    private float currentChakraRegenPerTick(Player player,
            com.sekwah.narutomod.capabilities.INinjaData base, boolean chakraReady) {
        if (base == null || !base.isNinjaModeEnabled() || this.getGateCount() > 0) {
            return 0.0f;
        }
        // Config is per tick; the cloak loan is per second, hence the /20. The scroll and armour
        // shares are no longer flat additions: they join the additive pool below and scale this base.
        float shared = this.sharedChakraRegenTicks > 0 ? this.sharedChakraRegen : 0.0f;
        float regen = (NarutoConfig.overrideBasePool ? NarutoConfig.chakraRegen : 0.0f)
                + shared / 20.0f;
        // Ruptured tenketsu and genjutsu stop the caster from gathering chakra at all.
        if (regen <= 0.0f || !chakraReady
                || player.getPersistentData().getLong("narutomod:node_rupture_until")
                        > player.level().getGameTime()
                || GenjutsuEvents.isUnderGenjutsu(player)) {
            return 0.0f;
        }
        if (player.hasEffect(NarutoEffects.CHAKRA_FLOW.get()) && NarutoConfig.chakraFlowEnabled) {
            regen *= CHAKRA_FLOW_MULTIPLIER;
        }
        // A natural wake-up multiplies independently: with chakra flow up as well the two reach
        // twelve times the ordinary trickle.
        if (this.restedTimer > 0 && NarutoConfig.restedChakraRegenMultiplier > 0.0f) {
            regen *= NarutoConfig.restedChakraRegenMultiplier;
        }
        if (player.isCreative()) {
            regen *= CREATIVE_REGEN_MULTIPLIER;
        }
        // Tree, armour and scroll shares are additive percentages of the natural flow, applied
        // before the enchantment multiplier: the same fractions scale whatever the base rate is.
        regen *= 1.0f + SkillTree.bonus(this.skillData.getUnlocked(), SkillEffect.CHAKRA_REGEN)
                + this.armorChakraRegenFraction + this.chakraRegenBonus;
        // Armour regeneration enchants scale the flow, not the bar: a deep chakra pool gets a
        // proportionally larger trickle, and a shallow nature-energy pool does not overflow.
        regen *= this.enchantChakraRegenMultiplier;
        return regen;
    }

    /**
     * Rebuilds the snapshot the mode timer HUD reads, once a second. Drain and its quadratic ramp
     * come from every stance that is actually up; the reserve is the live chakra pool plus whatever
     * charge the batteries hold; the inflow is every steady source that refills the pool. The
     * forecast is the positive root of {@code E - net*t - a*t*t = 0}, where {@code net} is the drain
     * minus that inflow and {@code a} is half the combined ramp, and is rounded up to whole seconds
     * so the client never shows a time the server has already passed. A positive {@code net} only
     * means the pool is falling right now: as long as the ramp is non-zero it eventually wins, and
     * only a flat price or a clamped ramp can leave the pool unemptiable. Sage is a state, not a
     * toggle, so it is deliberately absent from that sum and gets its own countdown against the
     * nature pool: no regeneration, the SAGE curve and the Six Paths multiplier the server actually
     * drains with.
     *
     * <p>The inflow fed to the forecast ignores the short post-spend pause: a jump, a dash or a
     * step charges chakra and stops the real refill for a few ticks, but pricing the whole stance
     * with that momentary zero flips {@code net} positive and makes the quadratic root collapse for
     * one refresh. Rows carrying {@link ModeResourceCurve#pinsRegen(ResourceLocation)} are the
     * exception: their fixed upkeep re-arms the pause for the whole hold, so the forecast charges
     * them with the passive trickle switched off. {@code creditBonusRegen} still reads
     * {@link RegenInfo#canRegen()}, so the actual pool keeps losing those ticks. The direct top-ups
     * (armour, enchantments, meditating clones) never look at that pause, so they keep counting even
     * while a flat row is up.</p>
     */
    public void updateModeForecast(Player player,
            com.sekwah.narutomod.capabilities.INinjaData base,
            INinjaData adapter,
            Set<ResourceLocation> activeToggles) {
        boolean sixPathsModeActive = false;
        if (activeToggles != null) {
            for (ResourceLocation id : activeToggles) {
                ResourceLocation key = canonicalModeId(id);
                if (key == null) {
                    continue;
                }
                if ("six_paths_mode".equals(key.getPath())) {
                    sixPathsModeActive = true;
                }
            }
        }
        // Collect the modes that are actually draining the chakra pool, canonicalised and deduped.
        List<ResourceLocation> forecastModes = new ArrayList<>();
        Set<ResourceLocation> seen = new HashSet<>();
        if (activeToggles != null) {
            for (ResourceLocation id : activeToggles) {
                ResourceLocation key = canonicalModeId(id);
                if (key == null || !seen.add(key) || !ModeResourceCurve.hasRow(key)) {
                    continue;
                }
                // The Six Paths body already pays nothing for the eye; do not charge it twice.
                if ("rinnegan".equals(key.getPath()) && sixPathsModeActive) {
                    continue;
                }
                forecastModes.add(key);
                // A sage's body is more expensive to hold together: the server charges a second
                // curve on top of Six Paths, so the forecast has to add the same row.
                if ("six_paths_mode".equals(key.getPath()) && this.isSageMode()) {
                    forecastModes.add(SixPathsModeAbility.SAGE_EXTRA_ID);
                }
            }
        }
        ResourceLocation channeled = adapter == null
                ? null : canonicalModeId(adapter.getCurrentlyChanneledAbility());
        if (channeled != null && seen.add(channeled) && ModeResourceCurve.hasRow(channeled)) {
            forecastModes.add(channeled);
        }
        boolean nightVision = this.getNightVisionTicks() > 0;
        boolean hundredSealFree = this.isHundredSealFreeChakra();
        INinjaData costData = adapter != null ? adapter : this;

        // Build the list of forecast contributions. Each special technique asks its own ability for
        // the same price the payment path charges, so the HUD can never disagree with the server.
        List<ForecastEntry> entries = new ArrayList<>();
        float flatDrainPerSecond = 0.0f;
        boolean anyCurved = false;
        boolean regenPinned = false;
        for (ResourceLocation modeId : forecastModes) {
            String path = modeId.getPath();
            // Periodic heal payment: a fixed price every healInterval ticks, not a rising curve.
            if ("chakra_regeneration".equals(path)) {
                if (player.getHealth() >= player.getMaxHealth()) {
                    continue;
                }
                float dps = NarutoAbilities.CHAKRA_REGENERATION.get()
                        .forecastUpkeepPerSecond(player, costData);
                if (dps > 0.0f) {
                    entries.add(ForecastEntry.flat(dps));
                    flatDrainPerSecond += dps;
                    regenPinned = true;
                }
                continue;
            }
            // Senrigan flight is free while the caster is not actually flying: the stance lends
            // the wings, but the eye only holds the body up (and only charges for it) in the air.
            if ("senrigan_flight".equals(path) && !SenriganFlightAbility.isHoldingUp(player)) {
                continue;
            }
            // Water walk is priced from its live upkeep, not the stored average: it only charges
            // while the film is actually carrying the caster over a liquid, 1.0/tick on a fast
            // push-up and 0.12/tick on a steady surface, and nothing on dry ground. Every paid tick
            // also re-arms the regeneration pause, so a paid row pins the trickle.
            if ("water_walk".equals(path)) {
                float upkeep = WaterWalkAbility.chargedUpkeepPerTick(this, player);
                if (upkeep > 0.0f) {
                    float dps = upkeep * 20.0f;
                    entries.add(ForecastEntry.flat(dps));
                    flatDrainPerSecond += dps;
                    regenPinned = true;
                }
                continue;
            }
            // Adhesion is priced the same way: the stance only pays while the caster is pressed into
            // a surface and climbing it, and nothing while the toggle is merely left running on flat
            // ground. The stored flat row would keep the countdown moving in that idle case.
            if ("chakra_adhesion".equals(path)) {
                float upkeep = ChakraAdhesionAbility.chargedUpkeepPerTick(this, player);
                if (upkeep > 0.0f) {
                    float dps = upkeep * 20.0f;
                    entries.add(ForecastEntry.flat(dps));
                    flatDrainPerSecond += dps;
                    regenPinned = true;
                }
                continue;
            }
            // Juken is free to hold at half mastery and above: no drain, no ramp, no regen pin.
            if ("juken_stance".equals(path) && JukenStanceAbility.isFreeUpkeep(costData)) {
                continue;
            }
            // Body adaptation: normal vs lava price, after the full masteryCost multipliers.
            if ("body_adaptation".equals(path)) {
                float dps = NarutoAbilities.BODY_ADAPTATION.get()
                        .forecastUpkeepPerSecond(player, costData);
                entries.add(ForecastEntry.flat(dps));
                flatDrainPerSecond += dps;
                regenPinned = true;
                continue;
            }
            // Chakra sensing: per-tick price with the sense's own extra mastery discount.
            if ("chakra_sensing".equals(path)) {
                float dps = NarutoAbilities.CHAKRA_SENSING.get()
                        .forecastUpkeepPerSecond(costData);
                entries.add(ForecastEntry.flat(dps));
                flatDrainPerSecond += dps;
                regenPinned = true;
                continue;
            }
            // Item attraction: the stance curve plus a flat surcharge per item in the field.
            if ("item_attraction".equals(path)) {
                float surcharge = ItemAttractionAbility
                        .forecastItemSurchargePerSecond(player, costData);
                entries.add(ForecastEntry.curved(modeId,
                        this.getModeElapsedSeconds(modeId),
                        this.getModeStrainSeconds(modeId), surcharge, 1.0f));
                anyCurved = true;
                regenPinned |= ModeResourceCurve.pinsRegen(modeId);
                continue;
            }
            // Lightning mode: the whole curve is paid at triple outside a thunderstorm.
            if ("lightning_mode".equals(path)) {
                float mult = LightningModeAbility.forecastDrainMultiplier(player);
                entries.add(ForecastEntry.curved(modeId,
                        this.getModeElapsedSeconds(modeId),
                        this.getModeStrainSeconds(modeId), 0.0f, mult));
                anyCurved = true;
                regenPinned |= ModeResourceCurve.pinsRegen(modeId);
                continue;
            }
            if (ModeResourceCurve.isFlat(modeId)) {
                if (SHARE_PRICED_FLAT_MODES.contains(path)) {
                    // Breaths are paid by ElementalPower.chakraCost: a share of the maximum pool
                    // scaled by mastery, tree, sage and affinity, without capacity or armour scaling.
                    Ability breath = NarutoAbilities.byId(modeId);
                    float dps = breath != null ? ElementalPower.chakraCost(costData, breath) : 0.0f;
                    entries.add(ForecastEntry.flat(dps));
                    flatDrainPerSecond += dps;
                    regenPinned |= ModeResourceCurve.pinsRegen(modeId);
                    continue;
                }
                // Most flat techniques pay through masteryCost (mastery + skill tree + capacity
                // scaling + sage + affinity + armour efficiency); apply the same full multiplier.
                float dps = ModeResourceCurve.currentDrainPerSecond(modeId, 0.0f, 0.0f, this);
                if (!ALREADY_MASTERY_PRICED_FLAT_MODES.contains(path)) {
                    dps *= forecastFlatCostMultiplier(costData, modeId);
                }
                entries.add(ForecastEntry.flat(dps));
                flatDrainPerSecond += dps;
                regenPinned |= ModeResourceCurve.pinsRegen(modeId);
                continue;
            }
            // Read the clocks, never move them: the payment path already advanced its own clock on
            // this tick. The simulation below advances them hypothetically without touching state.
            entries.add(ForecastEntry.curved(modeId,
                    this.getModeElapsedSeconds(modeId),
                    this.getModeStrainSeconds(modeId), 0.0f, 1.0f));
            anyCurved = true;
            regenPinned |= ModeResourceCurve.pinsRegen(modeId);
        }
        if (nightVision) {
            // Match ChakraSensingAbility#maintain: the tap pays a flat cost with a mastery discount,
            // and every tick's payment keeps passive regeneration paused for the whole hold.
            float dps = (float) NarutoConfig.sensingNightVisionChakraPerSecond
                    * (1.0f - 0.9f * Mastery.level(this, ChakraSensingAbility.ID));
            entries.add(ForecastEntry.flat(dps));
            flatDrainPerSecond += dps;
            regenPinned = true;
        }
        // The Kamui travel rift drains extra chakra every tick on top of the normal Sharingan
        // upkeep; the HUD countdown must include that drain or it promises minutes while the next
        // few seconds empty the bar.
        if (com.sekwah.narutoaddon.abilities.jutsus.KamuiTravelAbility.isInTravel(player)) {
            float riftDrain = Math.max(0.0f, NarutoConfig.kamuiTravelExtraChakraPerSecond);
            if (riftDrain > 0.0f) {
                entries.add(ForecastEntry.flat(riftDrain));
                flatDrainPerSecond += riftDrain;
            }
        }
        // Great Regeneration's pool accumulation (hold or Shift auto-bank) takes 1 chakra/tick
        // straight from the pool and re-arms the regen pause; the release phase spends only the
        // banked reserve, so it does not drain the pool at all.
        boolean greatRegenBanking = !this.isGreatRegenActive()
                && (com.sekwah.narutoaddon.abilities.jutsus.GreatRegenerationAbility
                        .isAutoBankEnabled(player)
                    || (channeled != null && "great_regeneration".equals(channeled.getPath())));
        if (greatRegenBanking) {
            float dps = com.sekwah.narutoaddon.abilities.jutsus.GreatRegenerationAbility
                    .POOL_COST_PER_TICK * 20.0f;
            entries.add(ForecastEntry.flat(dps));
            flatDrainPerSecond += dps;
            regenPinned = true;
        }
        // Hidan's scythe contract drains the pool every tick its wielder holds the blade.
        float scytheDrain = com.sekwah.narutoaddon.events.HidanScytheEvents
                .forecastUpkeepPerSecond(player);
        if (scytheDrain > 0.0f) {
            entries.add(ForecastEntry.flat(scytheDrain));
            flatDrainPerSecond += scytheDrain;
        }
        // Every living impure summon bills its owner every tick, ramping with its age.
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            float summonDrain = com.sekwah.narutoaddon.events.ImpureResurrectionEvents
                    .forecastUpkeepPerSecond(serverPlayer, costData);
            if (summonDrain > 0.0f) {
                entries.add(ForecastEntry.flat(summonDrain));
                flatDrainPerSecond += summonDrain;
                regenPinned = true;
            }
        }
        // A body pierced by the black rod loses 0.025/tick (0.5/s) and has its regeneration held
        // back; standing inside a rod's suppression field alone pins the regeneration.
        if (com.sekwah.narutoaddon.events.DojutsuLeftoverEvents.isChakraDraining(player)) {
            float rodDrain = 0.025f * 20.0f;
            entries.add(ForecastEntry.flat(rodDrain));
            flatDrainPerSecond += rodDrain;
            regenPinned = true;
        }
        if (com.sekwah.narutoaddon.events.DojutsuLeftoverEvents.isSuppressedByRod(player)) {
            regenPinned = true;
        }

        // The reserve the countdown is measured against: the live pool plus the charge the batteries
        // can still pour into it. The pool itself is clamped at its maximum, and the battery reserve
        // adds a fixed capacity on top, so excess regeneration above a full bar is never banked.
        float current = Math.max(0.0f, base == null ? 0.0f : base.getChakra())
                + Math.max(0.0f, this.batteryStored);
        float capacity = Math.max(0.0f, base == null ? 0.0f : base.getMaxChakra())
                + Math.max(0.0f, this.batteryStored);
        if (capacity < current) {
            capacity = current;
        }

        if (hundredSealFree || entries.isEmpty()) {
            // Free-chakra window (Hundred Seal) suspends every payment, so there is no countdown.
            this.modeRemainingTicks = Integer.MAX_VALUE;
            this.modeRemainingSeconds = Integer.MAX_VALUE;
        } else {
            float inflowPerSecond = this.steadyChakraInflowPerSecond(player, base, regenPinned,
                    channeled);
            float hardCap = this.hardModeCapSeconds(player, adapter, forecastModes);
            float seconds = this.forecastChakraSeconds(entries, anyCurved, flatDrainPerSecond,
                    inflowPerSecond, current, capacity, hardCap);
            this.modeRemainingTicks = secondsToAnchorTicks(seconds, true);
            this.modeRemainingSeconds = ticksToCeilSeconds(this.modeRemainingTicks);
        }

        // Sage's reserve is nature energy alone, with no trickle to offset the burn. Both the drain
        // and the ramp are scaled by the same Six Paths multiplier SageModeAbility#currentDrain uses
        // when it actually spends the pool, so the bar and the held seconds cannot drift apart.
        if (this.isSageMode()) {
            // The adapter sees both toggle sets; the bare layer would miss a Six Paths stance that
            // was opened with its combo and charge the sage the full nature burn instead.
            float multiplier = ModeSynergyRules.seninDrainMultiplier(adapter);
            float seninDrain = ModeResourceCurve.currentDrainPerSecond(SageModeAbility.ID,
                    this.getModeElapsedSeconds(SageModeAbility.ID),
                    this.getModeStrainSeconds(SageModeAbility.ID), this) * multiplier;
            float seninQuadratic = ModeResourceCurve.forecastQuadratic(SageModeAbility.ID, this)
                    * multiplier;
            float seninSeconds = ModeResourceCurve.forecastRemainingSeconds(
                    seninQuadratic, Math.max(0.0f, seninDrain), Math.max(0.0f, this.getSeninMana()));
            this.seninRemainingTicks = secondsToAnchorTicks(seninSeconds, false);
            this.seninRemainingSeconds = ticksToCeilSeconds(this.seninRemainingTicks);
        } else {
            this.seninRemainingTicks = 0;
            this.seninRemainingSeconds = 0;
        }
    }

    /** One mode's contribution to the forecast walk. */
    private static final class ForecastEntry {
        final ResourceLocation modeId;
        final float elapsed0;
        final float strain0;
        final float flatDrain;
        final float extraDrain;
        final float multiplier;
        final boolean curved;

        private ForecastEntry(ResourceLocation modeId, float elapsed0, float strain0,
                              float flatDrain, float extraDrain, float multiplier, boolean curved) {
            this.modeId = modeId;
            this.elapsed0 = elapsed0;
            this.strain0 = strain0;
            this.flatDrain = flatDrain;
            this.extraDrain = extraDrain;
            this.multiplier = multiplier;
            this.curved = curved;
        }

        static ForecastEntry flat(float drainPerSecond) {
            return new ForecastEntry(null, 0.0f, 0.0f, drainPerSecond, 0.0f, 1.0f, false);
        }

        static ForecastEntry curved(ResourceLocation modeId, float elapsed0, float strain0,
                                    float extraDrain, float multiplier) {
            return new ForecastEntry(modeId, elapsed0, strain0, 0.0f, extraDrain, multiplier, true);
        }
    }

    /**
     * Walks the pool second by second so the rising ramp, the growing shared fatigue, the clone load
     * and the pool ceiling are all part of the same model. Flat-only combinations keep an exact
     * closed form. The walk stops at the HUD horizon or the mode's own wall-clock cap, whichever
     * comes first; a pool still non-empty then reports infinity (the HUD hides absurd countdowns).
     */
    private float forecastChakraSeconds(List<ForecastEntry> entries, boolean anyCurved,
                                        float flatDrainPerSecond, float inflowPerSecond,
                                        float pool, float capacity, float hardCap) {
        if (pool <= 0.0f) {
            return 0.0f;
        }
        if (!anyCurved) {
            float net = flatDrainPerSecond - inflowPerSecond;
            float seconds = net > 0.0f ? pool / net : Float.POSITIVE_INFINITY;
            return Math.min(seconds, hardCap);
        }
        float horizonSeconds = (float) MODE_FORECAST_HORIZON_SECONDS;
        boolean horizonIsHardCap = hardCap < horizonSeconds;
        float limit = Math.min(horizonSeconds, hardCap);
        float common = NarutoConfig.commonStrainEnabled ? this.commonStrainSeconds : 0.0f;
        float cloneLoad = Math.max(0.0f, this.getCloneModeLoad());
        // Snapshot each curved entry once per forecast instead of re-resolving mastery and the
        // caster's max pool on every 0.5-second step of the walk below.
        List<ModeResourceCurve.ForecastDrain> drains = new ArrayList<>(entries.size());
        for (ForecastEntry entry : entries) {
            drains.add(entry.curved
                    ? ModeResourceCurve.forecastDrain(entry.modeId, this, cloneLoad)
                    : null);
        }
        float t = 0.0f;
        final float dt = 0.5f;
        while (pool > 0.0f && t < limit) {
            float drain = flatDrainPerSecond;
            for (int i = 0, count = entries.size(); i < count; i++) {
                ForecastEntry entry = entries.get(i);
                if (!entry.curved) {
                    continue;
                }
                drain += (drains.get(i).drainAt(entry.elapsed0 + t, entry.strain0, common)
                        * entry.multiplier + entry.extraDrain);
            }
            float step = Math.min(dt, limit - t);
            pool += (inflowPerSecond - drain) * step;
            if (pool > capacity) {
                pool = capacity;
            }
            common = advanceCommonStrainForecast(common, step);
            t += step;
            if (pool <= 0.0f) {
                return t;
            }
        }
        if (horizonIsHardCap && Float.isFinite(hardCap)) {
            return hardCap;
        }
        return Float.POSITIVE_INFINITY;
    }

    /**
     * Advances the shared fatigue over one forecast step with the real server tick recurrence:
     * every tick adds {@code dt * COMMON_ACCUM_PER_SECOND * modeStrainMultiplier} and then cools by
     * {@code exp(-dt / tau)}, where tau is the same scaled rest constant
     * {@link #decayCommonStrain(float)} uses. Skipping the cooling let the forecast overstate the
     * fatigue factor on long holds and made the timer drift from the server's real payment.
     */
    private float advanceCommonStrainForecast(float current, float seconds) {
        if (!NarutoConfig.commonStrainEnabled) {
            return 0.0f;
        }
        float tick = 1.0f / 20.0f;
        float tau = COMMON_TAU_SECONDS * Math.max(0.01f, NarutoConfig.commonStrainTauScale) * REST_STRETCH;
        float decay = tau > 0.0f ? (float) Math.exp(-tick / tau) : 0.0f;
        float gain = tick * COMMON_ACCUM_PER_SECOND * this.modeStrainMultiplier;
        int ticks = Math.max(1, Math.round(seconds / tick));
        float value = current;
        for (int i = 0; i < ticks; i++) {
            value = (value + gain) * decay;
            if (value < STRAIN_EPSILON) {
                value = 0.0f;
            }
        }
        return value;
    }

    /**
     * The same multipliers {@code Ability#masteryCost} applies to a flat per-tick price: mastery and
     * skill-tree cost reduction (capped), chakra capacity scaling, sage discount, nature affinity
     * and the armour's technique-cost efficiency. Kept in sync with that method so the forecast of a
     * flat row matches the charge the ability actually makes.
     */
    private static float forecastFlatCostMultiplier(INinjaData data, ResourceLocation modeId) {
        if (data == null) {
            return 1.0f;
        }
        float masteryReduction = NarutoConfig.masteryEnabled
                ? (float) NarutoConfig.masteryCostReduction * Mastery.level(data, modeId)
                : 0.0f;
        float skills = data.getSkillData().costReduction();
        float cost = 1.0f - Math.min(0.9f, masteryReduction + skills);
        cost *= com.sekwah.narutoaddon.util.ChakraScaling.costFactor(data);
        if (data.isSageMode()) {
            // Tailed Ball is the only flat row with a custom sage multiplier (half instead of 0.8).
            cost *= "tailed_ball".equals(modeId.getPath()) ? 0.5f : 0.8f;
        }
        Ability ability = NarutoAbilities.byId(modeId);
        if (ability != null && ability.nature() != null) {
            String affinity = data.getNatureAffinity();
            if (affinity != null && !affinity.isEmpty()) {
                cost *= ability.nature().getSerializedName().equals(affinity) ? 0.9f : 1.1f;
            }
        }
        cost *= data.getTechniqueCostMultiplier();
        return cost;
    }

    /**
     * Everything the chakra pool receives on its own, in points per second: the passive trickle the
     * tick pays in ({@link #currentChakraRegenPerTick}, plus the base mod's own rate while the pool
     * override is off), the armour and enchantment top-ups added once a second by
     * {@code NarutoArmorEvents}, and the chakra a linked chakra-meditation pair pours in every tick.
     * Manual transfers - a chakra charge channel, a crystal, a battery used by hand, Samehada on a
     * hit or an absorbed technique - are one-off actions and are deliberately left out, exactly like
     * a technique cast in the middle of a hold.
     *
     * <p>The post-spend pause is passed as ready on purpose: the forecast must not consume a tick of
     * the real pause (see {@link RegenInfo#canRegen()}), and pricing a whole stance with a few
     * momentary zeroes made the number flicker. A flat row that re-arms the pause for the whole hold
     * is handled by {@code passivePinned}: it silences only the trickle, because the direct top-ups
     * never check that pause.</p>
     *
     * @param passivePinned whether a held flat-price row is keeping the passive trickle switched off
     */
    private float steadyChakraInflowPerSecond(Player player,
            com.sekwah.narutomod.capabilities.INinjaData base, boolean passivePinned,
            ResourceLocation channeled) {
        float passivePerTick = passivePinned ? 0.0f
                : this.currentChakraRegenPerTick(player, base, true);
        if (!passivePinned && !NarutoConfig.overrideBasePool) {
            // With the pool override off the base mod still runs its own trickle; this layer's
            // helper deliberately reports only its own half then, so add the base's rate here.
            passivePerTick += com.sekwah.narutomod.config.NarutoConfig.chakraRegen;
        }
        // A clone pair feeds the bar every tick regardless of the pause, gates or the mode's price.
        float meditationPerTick = ChakraMeditationJutsuAbility.chakraRefillPerTick(player, this);
        // The armour's recovery share now lives inside the passive trickle's additive pool, so it is
        // already carried by passivePerTick; no separate top-up, which would double-count it.
        // Direct inflows outside the trickle: the chakra-transfer seal's feedback to its caster and
        // the Rinnegan prison's tribute from held or surviving released prisoners.
        float directPerSecond =
                com.sekwah.narutoaddon.events.ChakraSealEvents.casterInflowPerSecond(player)
                + com.sekwah.narutoaddon.events.RinneganExtraEvents.passiveInflowPerSecond(player);
        // A direct Chakra Charge hold pours chakra into the bar every tick for free (the price is
        // the time spent standing still); count it as inflow so a mode held while charging is not
        // predicted to run dry sooner than it does.
        if (channeled != null && "chakra_charge".equals(channeled.getPath())) {
            directPerSecond += ChakraChargeAbility.chargePerTick(player, this) * 20.0f;
        }
        return (Math.max(0.0f, passivePerTick) + Math.max(0.0f, meditationPerTick)) * 20.0f
                + Math.max(0.0f, directPerSecond);
    }

    /**
     * The wall-clock lifetime some modes carry on top of their chakra price. A stance with its own
     * expiry ends while the pool may still be full, so promising a longer hold from chakra alone
     * would be a lie. Kamui closes itself after {@link NarutoConfig#kamuiPhaseMaxSeconds}, the clone
     * sacrifice runs out with its copy, and the two long channels stop themselves after their own
     * tick budget; every other row ends only when the pool does. The Susanoo stages are not here
     * anymore: their eye gives out on accumulated strain, which the chakra forecast already prices
     * through the mode's own ramp, and the stage holds while the stance is up.
     *
     * @return seconds the stance can still stay up, or positive infinity when chakra is the only limit
     */
    private float hardModeCapSeconds(Player player, INinjaData adapter,
            List<ResourceLocation> forecastModes) {
        float cap = Float.POSITIVE_INFINITY;
        for (ResourceLocation modeId : forecastModes) {
            String path = modeId.getPath();
            if ("kamui_phase".equals(path)) {
                cap = Math.min(cap, this.kamuiPhaseRemainingSeconds(player));
            } else if ("clone_sacrifice".equals(path)) {
                cap = Math.min(cap, CloneSacrificeAbility.remainingHoldSeconds(player, this));
            } else if ("chakra_transfer".equals(path)) {
                int maxTicks = adapter == null
                        ? ChakraTransferAbility.maxHoldTicks()
                        : ChakraTransferAbility.maxHoldTicks(adapter);
                cap = Math.min(cap, remainingChannelSeconds(adapter, maxTicks));
            } else if ("outer_chains".equals(path)) {
                int maxTicks = adapter == null
                        ? OuterPathChainsAbility.maxHoldTicks()
                        : OuterPathChainsAbility.maxHoldTicks(adapter);
                cap = Math.min(cap, remainingChannelSeconds(adapter, maxTicks));
            }
        }
        return cap;
    }

    /** The ticks left in a channel that is already counting itself up, in seconds. */
    private static float remainingChannelSeconds(INinjaData adapter, int maxTicks) {
        if (adapter == null || maxTicks <= 0) {
            return Float.POSITIVE_INFINITY;
        }
        int held = Math.max(0, adapter.getCurrentlyChanneledTicks());
        return Math.max(0.0f, (maxTicks - held) / 20.0f);
    }

    /** The Kamui phase's own window, counted from the tick it started. */
    private float kamuiPhaseRemainingSeconds(Player player) {
        int maxSeconds = NarutoConfig.kamuiPhaseMaxSeconds;
        if (maxSeconds <= 0) {
            return Float.POSITIVE_INFINITY;
        }
        long startedAt = player.getPersistentData().getLong(KamuiPhaseAbility.START_TAG);
        if (startedAt <= 0L) {
            // The stance tick has not stamped its start yet; the whole window is still ahead.
            return maxSeconds;
        }
        float heldSeconds = Math.max(0L, player.level().getGameTime() - startedAt) / 20.0f;
        return Math.max(0.0f, maxSeconds - heldSeconds);
    }

    private void getConfigData() {
        this.maxChakra = NarutoConfig.maxChakra;
        this.maxStamina = NarutoConfig.maxStamina;
        this.maxSubstitutions = NarutoConfig.maxSubstitutions;
    }

    @Override
    public void scheduleDelayedTickEvent(Consumer<Player> consumer, int tickDelay) {
        this.delayedTickEvents.add(new DelayedPlayerTickEvent(consumer, tickDelay));
    }

    @Override
    public void updateDataClient(Player player) {
        // Client-side smooth countdown: walk the synced anchors down by the number of ticks the
        // world actually advanced since the previous client tick. A paused or stopped world leaves
        // game time unchanged, so the timer holds still instead of drifting; an anchor that is
        // already 0 (empty pool) or MAX (no countdown) never moves.
        if (!this.serverSide && player != null) {
            long now = player.level().getGameTime();
            if (this.timerLastGameTime != Long.MIN_VALUE && now > this.timerLastGameTime) {
                // Allow a longer catch-up (up to ten seconds) so a client hitch does not freeze
                // the countdown until the next server anchor arrives.
                int delta = (int) Math.min(200L, now - this.timerLastGameTime);
                this.modeRemainingTicks = decrementTicks(this.modeRemainingTicks, delta);
                this.seninRemainingTicks = decrementTicks(this.seninRemainingTicks, delta);
                this.modeRemainingSeconds = ticksToCeilSeconds(this.modeRemainingTicks);
                this.seninRemainingSeconds = ticksToCeilSeconds(this.seninRemainingTicks);
            }
            this.timerLastGameTime = now;
        }
        this.doubleJumpData.stuckCheck();
    }

    private static int decrementTicks(int ticks, int delta) {
        if (ticks <= 0 || ticks == Integer.MAX_VALUE) {
            return ticks;
        }
        return Math.max(0, ticks - delta);
    }

    @Override
    public void setIsNinja(boolean enableNinja) {
        this.ninjaModeEnabled = enableNinja;
    }

    @Override
    public boolean isNinjaModeEnabled() {
        return this.ninjaModeEnabled;
    }

    @Override
    public Tag serializeNBT() {
        final CompoundTag nbt = new CompoundTag();
        nbt.putFloat(CHAKRA_TAG, this.chakra);
        nbt.putFloat(STAMINA_TAG, this.stamina);
        nbt.putBoolean(NINJA_MODE_ENABLED, this.ninjaModeEnabled);
        nbt.putBoolean(DOUBLE_JUMP_TAG, this.doubleJumpData.canDoubleJumpServer);
        long currentTime = System.currentTimeMillis();
        nbt.putLong(SAVE_TIME, currentTime);
        final CompoundTag cooldownData = new CompoundTag();
        for (String key : this.cooldownTickEvents.keySet()) {
            CooldownTickEvent event = this.cooldownTickEvents.get(key);
            cooldownData.putInt(key, event.ticks);
        }
        nbt.put(COOLDOWN_TAG, cooldownData);
        nbt.putFloat(SUBSTITUTION_TAG, this.substitutions);
        if (this.markerLocation != null) {
            CompoundTag marker = new CompoundTag();
            marker.putDouble("x", this.markerLocation.x);
            marker.putDouble("y", this.markerLocation.y);
            marker.putDouble("z", this.markerLocation.z);
            nbt.put(MARKER_TAG, marker);
        }
        if (this.markerDimension != null) {
            nbt.putString(MARKER_DIMENSION_TAG, this.markerDimension.toString());
        }
        if (this.deathmarkLocation != null) {
            CompoundTag mark = new CompoundTag();
            mark.putDouble("x", this.deathmarkLocation.x);
            mark.putDouble("y", this.deathmarkLocation.y);
            mark.putDouble("z", this.deathmarkLocation.z);
            nbt.put(DEATHMARK_TAG, mark);
        }
        if (this.deathmarkDimension != null) {
            nbt.putString(DEATHMARK_DIMENSION_TAG, this.deathmarkDimension.toString());
        }
        CompoundTag supplyChestTag = new CompoundTag();
        this.supplyChest.save(supplyChestTag);
        nbt.put(SUPPLY_CHEST_TAG, supplyChestTag);
        if (this.kamuiReturnLocation != null) {
            CompoundTag kamui = new CompoundTag();
            kamui.putDouble("x", this.kamuiReturnLocation.x);
            kamui.putDouble("y", this.kamuiReturnLocation.y);
            kamui.putDouble("z", this.kamuiReturnLocation.z);
            nbt.put(KAMUI_RETURN_TAG, kamui);
        }
        if (this.kamuiReturnDimension != null) {
            nbt.putString(KAMUI_RETURN_DIMENSION_TAG, this.kamuiReturnDimension.toString());
        }
        nbt.putFloat(SENIN_MANA_TAG, this.seninMana);
        nbt.putInt(SAGE_FROG_COUNT_TAG, this.sageFrogCount);
        nbt.putFloat(SHIELD_TAG, this.shieldPoints);
        CompoundTag masteryTag = new CompoundTag();
        this.masteryData.getCasts().forEach((ability, casts) -> masteryTag.putInt(ability.toString(), casts));
        nbt.put(MASTERY_TAG, masteryTag);
        CompoundTag skillTag = new CompoundTag();
        for (ResourceLocation skill : this.skillData.getUnlocked()) {
            skillTag.putBoolean(skill.toString(), true);
        }
        nbt.put(SKILLS_TAG, skillTag);
        nbt.putInt(SKILL_POINTS_TAG, this.skillData.getPoints());
        CompoundTag scrollTag = new CompoundTag();
        for (ResourceLocation knowledge : this.skillData.getScrolls()) {
            scrollTag.putBoolean(knowledge.toString(), true);
        }
        nbt.put(SCROLLS_TAG, scrollTag);
        CompoundTag discountTag = new CompoundTag();
        this.skillData.getScrollDiscounts().forEach(discountTag::putFloat);
        nbt.put(SCROLL_DISCOUNTS_TAG, discountTag);
        CompoundTag bossTag = new CompoundTag();
        for (String boss : this.claimedBossMilestones) {
            bossTag.putBoolean(boss, true);
        }
        nbt.put(BOSS_MILESTONES_TAG, bossTag);
        nbt.putInt(PROGRESSION_VERSION_TAG, this.progressionVersion);
        nbt.putInt(LEGACY_GATE_CAP_TAG, this.legacyGateCap);
        CompoundTag legacyModesTag = new CompoundTag();
        for (ResourceLocation mode : this.legacyModeExceptions) {
            legacyModesTag.putBoolean(mode.toString(), true);
        }
        nbt.put(LEGACY_MODE_EXCEPTIONS_TAG, legacyModesTag);
        nbt.putBoolean(LEGACY_PROGRESSION_TAG, this.legacyProgression);
        nbt.putString(NINJA_RANK_TAG, this.ninjaRank);
        nbt.putString(NATURE_AFFINITY_TAG, this.natureAffinity);
        nbt.putBoolean(HANDBOOK_GIVEN_TAG, this.handbookGiven);
        nbt.putBoolean(MANGEKYO_AWAKENING_TAG, this.mangekyoAwakening);
        nbt.put(GUIDEBOOK_TAG, this.guidebookData.serializeNBT());
        nbt.put(BOUNTY_TAG, this.bountyData.serializeNBT());
        CompoundTag disabledTag = new CompoundTag();
        for (ResourceLocation id : this.disabledAbilityData.getAbilities()) {
            disabledTag.putBoolean(id.toString(), true);
        }
        nbt.put(DISABLED_ABILITIES_TAG, disabledTag);
        nbt.putBoolean(MENU_CLICK_ALL_TAG, this.menuClickAll);
        nbt.putFloat(CHAKRA_BONUS_TAG, this.chakraBonus);
        nbt.putFloat(STAMINA_BONUS_TAG, this.staminaBonus);
        nbt.putFloat(CHAKRA_REGEN_BONUS_TAG, this.chakraRegenBonus);
        nbt.putFloat(STAMINA_REGEN_BONUS_TAG, this.staminaRegenBonus);
        nbt.putBoolean(REGEN_FRACTIONS_TAG, true);
        nbt.putInt(VITALITY_BONUS_TAG, this.vitalityBonus);
        nbt.putInt(STRENGTH_BONUS_TAG, this.strengthBonus);
        // The reserve the food-feeding technique builds up is a resource, not a session state: a
        // ninja who has eaten a pack full of rations is still fed after the world is reloaded.
        nbt.putFloat(FOOD_RESERVE_TAG, this.foodReserve);
        nbt.putFloat(GREAT_REGEN_BUFFER_TAG, this.greatRegenBuffer);
        nbt.putBoolean(GREAT_REGEN_ACTIVE_TAG, this.greatRegenActive);
        nbt.putLong(HUNDRED_SEAL_FREE_UNTIL_TAG, this.hundredSealFreeUntil);
        nbt.putLong(HUNDRED_SEAL_COOLDOWN_UNTIL_TAG, this.hundredSealCooldownUntil);
        nbt.putBoolean(HUNDRED_SEAL_FREE_CHAKRA_TAG, this.hundredSealFreeChakra);
        return nbt;
    }

    /**
     * Snapshot sent to the client. Unlike {@link #serializeNBT()} this one also carries the
     * session-only state ({@code gateCount}, {@code sageMode}, toggles, ...) that the client needs
     * for its HUD and overlays but that must not survive a relog.
     */
    public CompoundTag serializeSyncNBT() {
        CompoundTag tag = (CompoundTag) this.serializeNBT();
        // A sync snapshot is compared with the previous one to skip identical deltas; the wall-clock
        // save time would change on every call and defeat that check. Keep a sentinel and let the
        // client substitute its own clock when it parses the snapshot.
        tag.putLong(SAVE_TIME, -1L);
        // Fields the client reads but that sekclib cannot sync because the capability provider is
        // AddonNinjaData rather than NinjaData: push them through the NBT snapshot too.
        tag.putBoolean(GUDODAMA_FORM_TAG, this.gudodamaForm);
        tag.putInt(GATE_COUNT_TAG, this.gateCount);
        // Session-only gate numbers: the DPS and the strain the client needs for overlays must
        // reach it, but a relog must start every hold from zero. They are not in serializeNBT().
        tag.putLong(GATE_STARTED_AT_TAG, this.gateStartedAt);
        tag.putFloat(GATE_ELAPSED_TAG, this.gateElapsedSeconds);
        tag.putFloat(GATE_STRAIN_TAG, this.gateStrainSeconds);
        tag.putFloat(GATE_STRAIN_BASELINE_TAG, this.gateStrainBaseline);
        tag.putFloat(GATE_DPS_TAG, this.gateDPS);
        tag.putBoolean(SAGE_MODE_TAG, this.sageMode);
        tag.putInt(SIX_PATHS_ORBS_TAG, this.sixPathsOrbs);
        tag.putInt(TENSEIGAN_ORBS_TAG, this.tenseiganOrbs);
        tag.putInt(SEAL_VESSEL_TAG, this.sealVesselIntegrity);
        tag.putFloat(SENSING_RADIUS_TAG, this.sensingRadius);
        tag.putInt(NIGHT_VISION_TAG, this.nightVisionTicks);
        tag.putString(HENGE_TARGET_TAG, this.hengeTarget);
        tag.putString(HENGE_ENTITY_TYPE_TAG, this.hengeEntityType);
        tag.putString(HENGE_NAME_TAG, this.hengeName);
        CompoundTag absorptionTag = new CompoundTag();
        for (java.util.Map.Entry<AbsorptionData.Nature, Integer> entry : this.absorptionData.snapshot().entrySet()) {
            absorptionTag.putInt(entry.getKey().name(), entry.getValue());
        }
        tag.put(ABSORPTION_TAG, absorptionTag);
        CompoundTag toggleTag = new CompoundTag();
        for (ResourceLocation id : this.toggleAbilityData.getAbilitiesHashSet()) {
            toggleTag.putBoolean(id.toString(), true);
        }
        tag.put(TOGGLE_ABILITIES_TAG, toggleTag);
        CompoundTag modeClocksTag = new CompoundTag();
        for (Map.Entry<ResourceLocation, ModeClock> entry : this.modeClocks.entrySet()) {
            CompoundTag clockTag = new CompoundTag();
            clockTag.putLong(MODE_CLOCK_STARTED_TAG, entry.getValue().startedAtTick);
            clockTag.putFloat(MODE_CLOCK_ELAPSED_TAG, entry.getValue().elapsedSeconds);
            modeClocksTag.put(entry.getKey().toString(), clockTag);
        }
        tag.put(MODE_CLOCKS_TAG, modeClocksTag);
        CompoundTag modeStrainTag = new CompoundTag();
        for (Map.Entry<ResourceLocation, Float> entry : this.modeStrain.entrySet()) {
            modeStrainTag.putFloat(entry.getKey().toString(), entry.getValue());
        }
        tag.put(MODE_STRAIN_TAG, modeStrainTag);
        CompoundTag modeStrainBaselineTag = new CompoundTag();
        for (Map.Entry<ResourceLocation, Float> entry : this.modeStrainBaseline.entrySet()) {
            modeStrainBaselineTag.putFloat(entry.getKey().toString(), entry.getValue());
        }
        tag.put(MODE_STRAIN_BASELINE_TAG, modeStrainBaselineTag);
        tag.putFloat(COMMON_STRAIN_TAG, this.commonStrainSeconds);
        tag.putInt(RESTED_TIMER_TAG, this.restedTimer);
        tag.putFloat(EYE_SENIN_BONUS_TAG, this.eyeSeninBonus);
        tag.putFloat(ENCHANT_SENIN_BONUS_TAG, this.enchantSeninBonus);
        tag.putFloat(SENIN_CAPACITY_BONUS_TAG, this.seninCapacityBonus);
        tag.putFloat(BATTERY_STORED_TAG, this.batteryStored);
        tag.putFloat(BATTERY_TOTAL_TAG, this.batteryTotal);
        tag.putInt(MODE_REMAINING_SECONDS_TAG, this.modeRemainingSeconds);
        tag.putInt(SENIN_REMAINING_SECONDS_TAG, this.seninRemainingSeconds);
        tag.putInt(MODE_REMAINING_TICKS_TAG, this.modeRemainingTicks);
        tag.putInt(SENIN_REMAINING_TICKS_TAG, this.seninRemainingTicks);
        return tag;
    }

    @Override
    public void deserializeNBT(Tag tag) {
        if (tag instanceof CompoundTag compoundTag) {
            long currentTime = System.currentTimeMillis();
            long saveTime = compoundTag.getLong(SAVE_TIME);
            int ticksPassed = Math.max((int) ((currentTime - saveTime) / 1000 * 20), 0);
            this.chakra = compoundTag.getFloat(CHAKRA_TAG);
            this.stamina = compoundTag.getFloat(STAMINA_TAG);
            this.ninjaModeEnabled = compoundTag.getBoolean(NINJA_MODE_ENABLED);
            this.doubleJumpData.canDoubleJumpServer = compoundTag.getBoolean(DOUBLE_JUMP_TAG);
            if (this.doubleJumpData.canDoubleJumpServer) {
                this.doubleJumpData.canDoubleJumpClient = true;
                this.doubleJumpData.diffUpdateTicksClient = 0;
            }
            CompoundTag cooldownData = compoundTag.getCompound(COOLDOWN_TAG);
            for (String key : cooldownData.getAllKeys()) {
                String migratedKey = key;
                ResourceLocation parsed = ResourceLocation.tryParse(key);
                if (parsed != null) {
                    migratedKey = toAddonAbilityId(parsed).toString();
                }
                this.cooldownTickEvents.put(migratedKey, new CooldownTickEvent(cooldownData.getInt(key) - ticksPassed));
            }
            this.substitutions = compoundTag.getFloat(SUBSTITUTION_TAG);
            if (compoundTag.contains(MARKER_TAG)) {
                CompoundTag marker = compoundTag.getCompound(MARKER_TAG);
                this.markerLocation = new Vec3(marker.getDouble("x"), marker.getDouble("y"),
                        marker.getDouble("z"));
            }
            if (compoundTag.contains(MARKER_DIMENSION_TAG)) {
                this.markerDimension = new ResourceLocation(compoundTag.getString(MARKER_DIMENSION_TAG));
            }
            if (compoundTag.contains(DEATHMARK_TAG)) {
                CompoundTag mark = compoundTag.getCompound(DEATHMARK_TAG);
                this.deathmarkLocation = new Vec3(mark.getDouble("x"), mark.getDouble("y"),
                        mark.getDouble("z"));
            }
            if (compoundTag.contains(DEATHMARK_DIMENSION_TAG)) {
                this.deathmarkDimension = new ResourceLocation(
                        compoundTag.getString(DEATHMARK_DIMENSION_TAG));
            }
            Tag supplyChestTag = compoundTag.get(SUPPLY_CHEST_TAG);
            if (supplyChestTag instanceof CompoundTag supplyChestCompound) {
                this.supplyChest.load(supplyChestCompound);
            } else if (supplyChestTag instanceof ListTag supplyChestList) {
                // Contents written before the chest grew amounts, still a plain item list.
                this.supplyChest.loadLegacy(supplyChestList);
            }
            if (compoundTag.contains(KAMUI_RETURN_TAG)) {
                CompoundTag kamui = compoundTag.getCompound(KAMUI_RETURN_TAG);
                this.kamuiReturnLocation = new Vec3(kamui.getDouble("x"), kamui.getDouble("y"),
                        kamui.getDouble("z"));
            }
            if (compoundTag.contains(KAMUI_RETURN_DIMENSION_TAG)) {
                this.kamuiReturnDimension = new ResourceLocation(compoundTag.getString(KAMUI_RETURN_DIMENSION_TAG));
            }
            this.seninMana = compoundTag.getFloat(SENIN_MANA_TAG);
            this.sageFrogCount = Math.max(0, compoundTag.getInt(SAGE_FROG_COUNT_TAG));
            this.shieldPoints = compoundTag.getFloat(SHIELD_TAG);
            CompoundTag masteryTag = compoundTag.getCompound(MASTERY_TAG);
            // Counts are authoritative, so a load replaces whatever was there rather than adding to it.
            this.masteryData.getCasts().clear();
            for (String key : masteryTag.getAllKeys()) {
                ResourceLocation ability = ResourceLocation.tryParse(key);
                if (ability != null) {
                    this.masteryData.setCasts(toAddonAbilityId(ability), masteryTag.getInt(key));
                }
            }
            CompoundTag skillTag = compoundTag.getCompound(SKILLS_TAG);
            // Learned nodes are authoritative too, so a load replaces the set.
            this.skillData.reset();
            for (String key : skillTag.getAllKeys()) {
                ResourceLocation skill = ResourceLocation.tryParse(key);
                if (skill != null) {
                    this.skillData.unlock(skill);
                }
            }
            this.skillData.addPoints(compoundTag.getInt(SKILL_POINTS_TAG));
            CompoundTag scrollTag = compoundTag.getCompound(SCROLLS_TAG);
            for (String key : scrollTag.getAllKeys()) {
                ResourceLocation knowledge = ResourceLocation.tryParse(key);
                if (knowledge != null) {
                    this.skillData.learnScroll(toAddonAbilityId(knowledge));
                }
            }
            CompoundTag discountTag = compoundTag.getCompound(SCROLL_DISCOUNTS_TAG);
            for (String key : discountTag.getAllKeys()) {
                this.skillData.getScrollDiscounts().put(key, discountTag.getFloat(key));
            }
            // Clamped once the learned nodes are back: without the gathering technique the pool is
            // zero, so a value saved by an older build cannot linger as a bar a fresh ninja owns.
            this.setSeninMana(this.seninMana);
            this.claimedBossMilestones.clear();
            CompoundTag bossTag = compoundTag.getCompound(BOSS_MILESTONES_TAG);
            for (String boss : bossTag.getAllKeys()) {
                this.claimedBossMilestones.add(boss);
            }
            // Progression version: missing tag on a non-empty save means an old save.
            if (compoundTag.contains(PROGRESSION_VERSION_TAG)) {
                this.progressionVersion = compoundTag.getInt(PROGRESSION_VERSION_TAG);
            } else if (!compoundTag.isEmpty()) {
                this.progressionVersion = 0;
                this.legacyProgression = true;
            } else {
                this.progressionVersion = 1;
            }
            if (compoundTag.contains(LEGACY_GATE_CAP_TAG)) {
                this.legacyGateCap = compoundTag.getInt(LEGACY_GATE_CAP_TAG);
            }
            this.legacyModeExceptions.clear();
            if (compoundTag.contains(LEGACY_MODE_EXCEPTIONS_TAG)) {
                CompoundTag legacyModesTag = compoundTag.getCompound(LEGACY_MODE_EXCEPTIONS_TAG);
                for (String key : legacyModesTag.getAllKeys()) {
                    ResourceLocation id = ResourceLocation.tryParse(key);
                    if (id != null) {
                        this.legacyModeExceptions.add(toAddonAbilityId(id));
                    }
                }
            }
            if (compoundTag.contains(LEGACY_PROGRESSION_TAG)) {
                this.legacyProgression = compoundTag.getBoolean(LEGACY_PROGRESSION_TAG);
            }
            this.ninjaRank = compoundTag.getString(NINJA_RANK_TAG);
            this.natureAffinity = compoundTag.getString(NATURE_AFFINITY_TAG);
            this.handbookGiven = compoundTag.getBoolean(HANDBOOK_GIVEN_TAG);
            this.mangekyoAwakening = compoundTag.getBoolean(MANGEKYO_AWAKENING_TAG);
            // The sync snapshot is built from serializeNBT(), so the journal reaches the HUD for
            // free; a save from before the handbook had chapters simply yields an empty journal.
            this.guidebookData.deserializeNBT(compoundTag.get(GUIDEBOOK_TAG));
            this.bountyData.deserializeNBT(compoundTag.get(BOUNTY_TAG));
            this.menuClickAll = compoundTag.getBoolean(MENU_CLICK_ALL_TAG);
            this.chakraBonus = compoundTag.getFloat(CHAKRA_BONUS_TAG);
            this.staminaBonus = compoundTag.getFloat(STAMINA_BONUS_TAG);
            if (compoundTag.contains(CHAKRA_REGEN_BONUS_TAG)
                    && !compoundTag.getBoolean(REGEN_FRACTIONS_TAG)) {
                // Legacy save: the regen bonuses were flat points per second. Convert to fractions
                // (/20) and clamp to the new scroll caps, so a hoard of old flow scrolls cannot
                // overshoot the new pool. The flag is written on the next save, so this runs once.
                this.chakraRegenBonus = Math.min(
                        com.sekwah.narutoaddon.item.StatScrollItem.Stat.CHAKRA_REGEN.cap,
                        compoundTag.getFloat(CHAKRA_REGEN_BONUS_TAG) / 20.0f);
                this.staminaRegenBonus = Math.min(
                        com.sekwah.narutoaddon.item.StatScrollItem.Stat.STAMINA_REGEN.cap,
                        compoundTag.getFloat(STAMINA_REGEN_BONUS_TAG) / 20.0f);
            } else {
                this.chakraRegenBonus = compoundTag.getFloat(CHAKRA_REGEN_BONUS_TAG);
                this.staminaRegenBonus = compoundTag.getFloat(STAMINA_REGEN_BONUS_TAG);
            }
            this.vitalityBonus = compoundTag.getInt(VITALITY_BONUS_TAG);
            this.strengthBonus = compoundTag.getInt(STRENGTH_BONUS_TAG);
            this.foodReserve = Math.max(compoundTag.getFloat(FOOD_RESERVE_TAG), 0.0f);
            this.greatRegenBuffer = Math.max(compoundTag.getFloat(GREAT_REGEN_BUFFER_TAG), 0.0f);
            this.greatRegenActive = compoundTag.getBoolean(GREAT_REGEN_ACTIVE_TAG);
            this.hundredSealFreeUntil = compoundTag.getLong(HUNDRED_SEAL_FREE_UNTIL_TAG);
            this.hundredSealCooldownUntil = compoundTag.getLong(HUNDRED_SEAL_COOLDOWN_UNTIL_TAG);
            this.hundredSealFreeChakra = compoundTag.getBoolean(HUNDRED_SEAL_FREE_CHAKRA_TAG);
            this.disabledAbilityData.getAbilities().clear();
            CompoundTag disabledTag = compoundTag.getCompound(DISABLED_ABILITIES_TAG);
            for (String key : disabledTag.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id != null) {
                    this.disabledAbilityData.getAbilities().add(toAddonAbilityId(id));
                }
            }
            // Any technique can be put aside from the menu - a one-shot cast like the fireball is
            // exactly what a player wants off their keys. Menu buttons (the supply chest) are the
            // only exception: they open rather than cast, so there is nothing to block.
            this.disabledAbilityData.getAbilities().removeIf(id -> {
                Ability ability = NarutoAbilities.byId(id);
                return ability == null || !ability.canBeDisabledFromMenu();
            });
        }
    }

    /** Reads the client snapshot produced by {@link #serializeSyncNBT()}. */
    public void deserializeSyncNBT(Tag tag) {
        if (tag instanceof CompoundTag compoundTag) {
            CompoundTag working = compoundTag;
            if (!compoundTag.contains(SAVE_TIME) || compoundTag.getLong(SAVE_TIME) < 0L) {
                working = compoundTag.copy();
                working.putLong(SAVE_TIME, System.currentTimeMillis());
            }
            this.deserializeNBT(working);
        } else {
            this.deserializeNBT(tag);
        }
        if (tag instanceof CompoundTag compoundTag) {
            int incomingModeTicks = compoundTag.contains(MODE_REMAINING_TICKS_TAG)
                    ? compoundTag.getInt(MODE_REMAINING_TICKS_TAG)
                    : legacySecondsToTicks(compoundTag.getInt(MODE_REMAINING_SECONDS_TAG));
            int incomingSeninTicks = compoundTag.contains(SENIN_REMAINING_TICKS_TAG)
                    ? compoundTag.getInt(SENIN_REMAINING_TICKS_TAG)
                    : legacySecondsToTicks(compoundTag.getInt(SENIN_REMAINING_SECONDS_TAG));
            this.applyTimerAnchor(incomingModeTicks, true);
            this.applyTimerAnchor(incomingSeninTicks, false);
            this.gudodamaForm = compoundTag.getBoolean(GUDODAMA_FORM_TAG);
            this.gateCount = compoundTag.getInt(GATE_COUNT_TAG);
            this.gateStartedAt = compoundTag.getLong(GATE_STARTED_AT_TAG);
            this.gateElapsedSeconds = compoundTag.getFloat(GATE_ELAPSED_TAG);
            this.gateStrainSeconds = compoundTag.getFloat(GATE_STRAIN_TAG);
            this.gateStrainBaseline = compoundTag.contains(GATE_STRAIN_BASELINE_TAG)
                    ? compoundTag.getFloat(GATE_STRAIN_BASELINE_TAG)
                    : this.gateStrainSeconds;
            this.gateDPS = compoundTag.getFloat(GATE_DPS_TAG);
            this.sageMode = compoundTag.getBoolean(SAGE_MODE_TAG);
            this.sixPathsOrbs = compoundTag.getInt(SIX_PATHS_ORBS_TAG);
            this.tenseiganOrbs = compoundTag.getInt(TENSEIGAN_ORBS_TAG);
            this.sealVesselIntegrity = compoundTag.getInt(SEAL_VESSEL_TAG);
            this.sensingRadius = compoundTag.getFloat(SENSING_RADIUS_TAG);
            this.nightVisionTicks = compoundTag.getInt(NIGHT_VISION_TAG);
            this.hengeTarget = compoundTag.getString(HENGE_TARGET_TAG);
            this.hengeEntityType = compoundTag.getString(HENGE_ENTITY_TYPE_TAG);
            this.hengeName = compoundTag.getString(HENGE_NAME_TAG);
            CompoundTag absorptionTag = compoundTag.getCompound(ABSORPTION_TAG);
            java.util.Map<AbsorptionData.Nature, Integer> allCounts = new java.util.EnumMap<>(AbsorptionData.Nature.class);
            for (String key : absorptionTag.getAllKeys()) {
                try {
                    allCounts.put(AbsorptionData.Nature.valueOf(key), absorptionTag.getInt(key));
                } catch (IllegalArgumentException ignored) {
                    // Unknown nature key from an older save; drop it.
                }
            }
            this.absorptionData.clear();
            this.absorptionData.apply(allCounts);
            this.toggleAbilityData.getAbilitiesHashSet().clear();
            CompoundTag toggleTag = compoundTag.getCompound(TOGGLE_ABILITIES_TAG);
            for (String key : toggleTag.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id != null) {
                    this.toggleAbilityData.getAbilitiesHashSet().add(toAddonAbilityId(id));
                }
            }
            this.modeClocks.clear();
            CompoundTag modeClocksTag = compoundTag.getCompound(MODE_CLOCKS_TAG);
            for (String key : modeClocksTag.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id == null) {
                    continue;
                }
                CompoundTag clockTag = modeClocksTag.getCompound(key);
                ModeClock clock = new ModeClock();
                clock.startedAtTick = clockTag.getLong(MODE_CLOCK_STARTED_TAG);
                clock.elapsedSeconds = clockTag.getFloat(MODE_CLOCK_ELAPSED_TAG);
                this.modeClocks.put(id, clock);
            }
            // Session-only state: read from the snapshot only, never from the save file. The client
            // needs the same numbers the server charges with, but a relog starts both from zero.
            this.modeStrain.clear();
            CompoundTag modeStrainTag = compoundTag.getCompound(MODE_STRAIN_TAG);
            for (String key : modeStrainTag.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id != null) {
                    this.modeStrain.put(canonicalModeId(id), modeStrainTag.getFloat(key));
                }
            }
            this.modeStrainBaseline.clear();
            CompoundTag modeStrainBaselineTag = compoundTag.getCompound(MODE_STRAIN_BASELINE_TAG);
            for (String key : modeStrainBaselineTag.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id != null) {
                    this.modeStrainBaseline.put(canonicalModeId(id), modeStrainBaselineTag.getFloat(key));
                }
            }
            this.setCommonStrainSeconds(compoundTag.getFloat(COMMON_STRAIN_TAG));
            this.modesActiveLastTick.clear();
            this.restedTimer = compoundTag.getInt(RESTED_TIMER_TAG);
            this.batteryStored = compoundTag.getFloat(BATTERY_STORED_TAG);
            this.batteryTotal = compoundTag.getFloat(BATTERY_TOTAL_TAG);
            this.eyeSeninBonus = compoundTag.getFloat(EYE_SENIN_BONUS_TAG);
            this.enchantSeninBonus = compoundTag.getFloat(ENCHANT_SENIN_BONUS_TAG);
            // The clone battery has to be known before the pool is trusted: deserializeNBT above
            // clamped it to the ceiling this side knew at the time, which on the client does not
            // include the pair (nor the eye and the enchantment just read). Restore the value the
            // server sent now that the ceiling is right.
            this.seninCapacityBonus = Math.max(0.0f, compoundTag.getFloat(SENIN_CAPACITY_BONUS_TAG));
            this.setSeninMana(compoundTag.getFloat(SENIN_MANA_TAG));
        }
    }

    /** Converts a legacy whole-second timer field into the tick anchor used by the smooth timer. */
    private static int legacySecondsToTicks(int seconds) {
        if (seconds == Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (seconds <= 0) {
            return 0;
        }
        long ticks = (long) seconds * 20L;
        return ticks >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) ticks;
    }

    /**
     * Takes a new server anchor. The client only resets its locally running counter when the server
     * actually re-anchored (a different value); a periodic snapshot carrying the same anchor must
     * not rewind the countdown that has already been walked down locally.
     */
    private void applyTimerAnchor(int incomingTicks, boolean chakra) {
        if (this.serverSide) {
            if (chakra) {
                this.modeRemainingTicks = incomingTicks;
                this.modeRemainingSeconds = ticksToCeilSeconds(incomingTicks);
            } else {
                this.seninRemainingTicks = incomingTicks;
                this.seninRemainingSeconds = ticksToCeilSeconds(incomingTicks);
            }
            return;
        }
        if (!this.timerAnchored) {
            this.lastReceivedModeAnchorTicks = Integer.MIN_VALUE;
            this.lastReceivedSeninAnchorTicks = Integer.MIN_VALUE;
            this.timerAnchored = true;
        }
        if (chakra) {
            if (incomingTicks != this.lastReceivedModeAnchorTicks) {
                this.lastReceivedModeAnchorTicks = incomingTicks;
                this.modeRemainingTicks = incomingTicks;
                this.modeRemainingSeconds = ticksToCeilSeconds(incomingTicks);
            }
        } else if (incomingTicks != this.lastReceivedSeninAnchorTicks) {
            this.lastReceivedSeninAnchorTicks = incomingTicks;
            this.seninRemainingTicks = incomingTicks;
            this.seninRemainingSeconds = ticksToCeilSeconds(incomingTicks);
        }
    }

    /**
     * Migrates a legacy base-mod ability id to its addon sibling when one exists. Saves written before
     * wave 2a stored techniques under the {@code narutomod} namespace; the same technique is now
     * registered under {@code narutoaddon}. When no sibling exists (base-only abilities) the original
     * id is returned unchanged.
     */
    public static ResourceLocation toAddonAbilityId(ResourceLocation id) {
        if (id == null || !"narutomod".equals(id.getNamespace())) {
            return id;
        }
        if (NarutoRegistries.ABILITIES == null) {
            return id;
        }
        ResourceLocation addonId = new ResourceLocation("narutoaddon", id.getPath());
        if (NarutoRegistries.ABILITIES.getValue(addonId) != null) {
            return addonId;
        }
        return id;
    }

    @Nonnull
    @Override
    public <T> LazyOptional<T> getCapability(@Nonnull Capability<T> cap, @Nullable Direction side) {
        return NinjaCapabilityHandler.NINJA_DATA.orEmpty(cap, holder);
    }

    @Override
    public HashMap<String, CooldownTickEvent> getCooldownEvents() {
        return cooldownTickEvents;
    }
}
