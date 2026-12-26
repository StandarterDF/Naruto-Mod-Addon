package com.sekwah.narutoaddon.capabilities;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.absorption.AbsorptionData;
import com.sekwah.narutoaddon.capabilities.disabledabilitydata.DisabledAbilityData;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookData;
import com.sekwah.narutoaddon.capabilities.mastery.MasteryData;
import com.sekwah.narutoaddon.capabilities.skills.SkillData;
import com.sekwah.narutoaddon.capabilities.mastery.MeditationData;
import com.sekwah.narutoaddon.capabilities.toggleabilitydata.ToggleAbilityData;
import com.sekwah.narutoaddon.menu.SupplyChestContainer;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.INBTSerializable;

import java.util.HashMap;
import java.util.Set;
import java.util.function.Consumer;

public interface INinjaData extends INBTSerializable<Tag> {
    float getChakra();

    /**
     * The chakra actually stored in the pool, ignoring temporary reporting overrides such as the
     * Hundred Strength Seal's free-cast window. Items and effects that move real chakra in or out
     * of the pool must use this instead of {@link #getChakra()}.
     */
    default float getActualChakra() {
        return getChakra();
    }

    float getMaxChakra();
    float getStamina();

    /**
     * Charge held in, and total capacity of, the ninja's own chakra batteries across Curios slots and
     * the inventory. Session-only numbers carried in the sync snapshot for the combined chakra bar;
     * the pool techniques spend from is still {@link #getChakra()}/{@link #getMaxChakra()}.
     */
    float getBatteryStored();
    float getBatteryTotal();

    /**
     * Seconds until the combined chakra-and-battery reserve runs out at the current drain and
     * regeneration, rounded up. This is the timer for held toggles; sage mode has its own pool and
     * is not part of this sum. {@link Integer#MAX_VALUE} means the pool cannot empty (regeneration
     * keeps pace), and zero means no forecast is running or the pool is already dry.
     */
    int getModeRemainingSeconds();

    /**
     * Sage's own seconds-left against the nature-energy pool, computed from the SAGE curve with no
     * regeneration and the same Six Paths multiplier the server drains with. Zero when sage mode is
     * off; {@link Integer#MAX_VALUE} when the pool cannot empty.
     */
    int getSeninRemainingSeconds();

    /**
     * Extra chakra capacity on top of the configured maximum. Handed out by the live chakra
     * meditation clones - twenty-five to a hundred points per clone, growing with the Chakra
     * Charge mastery - and cleared again as soon as they are gone.
     */
    float getChakraCapacityBonus();
    void setChakraCapacityBonus(float bonus);

    /**
     * Extra nature energy capacity on top of the configured maximum, handed out by the live senin
     * meditation clones - twenty-five to a hundred points per clone, growing with the Senjutsu
     * Charging mastery - and cleared with them. Kept apart from the chakra bonus because the two
     * pairs can stand at the same time.
     */
    float getSeninCapacityBonus();
    void setSeninCapacityBonus(float bonus);

    /**
     * Extra chakra capacity that comes from the armour the caster is wearing, kept apart from
     * {@link #getChakraCapacityBonus()} so the two do not overwrite each other. Recomputed every
     * tick from the equipped pieces and not written to disk.
     */
    float getArmorChakraBonus();
    void setArmorChakraBonus(float bonus);

    /**
     * Capacity the pool enchantments add to the chakra bar, in points, as a share of the ceiling the
     * ninja would have without them. Recomputed every tick from the worn armour and never written to
     * disk.
     */
    float getEnchantChakraBonus();
    void setEnchantChakraBonus(float bonus);
    float getEnchantStaminaBonus();
    void setEnchantStaminaBonus(float bonus);
    float getEnchantSeninBonus();
    void setEnchantSeninBonus(float bonus);

    /**
     * The pool ceiling with the enchantment share taken back out. The share is always priced from
     * this number, so the enchantment can never grow by feeding on its own bonus.
     */
    float getBaseMaxChakra();
    float getBaseMaxStamina();
    float getBaseMaxSeninMana();

    boolean isGudodamaForm();

    void setGudodamaForm(boolean active);
    /**
     * The max health bonus the worn armour last put on the player's attribute, remembered so the
     * modifier is only rebuilt when it actually changes rather than every tick. Server side only.
     */
    float getArmorHealthBonus();
    void setArmorHealthBonus(float bonus);

    /**
     * Extra chakra capacity handed out by an open eye, see {@code RinneganAbility}. Kept apart from
     * the armour and meditation bonuses for the same reason those two are kept apart, and cleared as
     * soon as the eye closes. Recomputed every tick and never written to disk.
     */
    float getEyeChakraBonus();
    void setEyeChakraBonus(float bonus);

    /**
     * Extra nature energy capacity handed out by an open eye, see {@code RinneganAbility}. Same rules
     * as {@link #getEyeChakraBonus()}.
     */
    float getEyeSeninBonus();
    void setEyeSeninBonus(float bonus);

    /**
     * Armour points bought with chakra, spent as they soak up damage. Zero when there is no shield.
     */
    float getShieldPoints();
    void setShieldPoints(float points);

    /**
     * How many of the eight inner gates are currently open, from none to all eight.
     */
    int getGateCount();
    void setGateCount(int gates);

    /**
     * Unpaid fraction of a point of health owed to the open gates, carried between drain ticks.
     */
    float getGateBacklashCarry();
    void setGateBacklashCarry(float carry);

    /** World tick the current gates hold started at, or -1 when no hold is running. Session only. */
    long getGateStartedAt();

    /** Seconds since the first gate of the current hold was opened. Session only. */
    float getGateElapsedSeconds();

    /** Live residual strain in equivalent active seconds; cools while the gates are shut. */
    float getGateStrainSeconds();

    /** Strain frozen when the current hold began - the offset the rising curve charges. */
    float getGateEntryStrainSeconds();

    /** Current gate health drain in HP per second, synced for overlays and debug. */
    float getGateDPS();
    void setGateDPS(float dps);

    /** Ends the current hold's clock; earned strain remains for the next entry. */
    void resetGateSession();

    /** Clears all residual gate strain, used by a natural morning wake-up. */
    void clearGateStrain();

    float getSubstitutionCount();

    /**
     * How many substitution charges the pool can hold: the configured base plus whatever the skill
     * tree has bought. The technique starts at a single charge and grows by one per upgrade node.
     */
    float getMaxSubstitutions();

    float getMaxStamina();
    void setChakra(float amount);
    void setStamina(float amount);
    void useChakra(float amount, int cooldown);
    void useStamina(float amount, int cooldown);
    void useSubstitution(float amount);
    void addChakra(float amount);
    void addStamina(float amount);

    // Stat scrolls: permanent bonuses from scrolls found in the world.
    float getChakraBonus();
    void addChakraBonus(float amount);
    float getStaminaBonus();
    void addStaminaBonus(float amount);
    float getChakraRegenBonus();
    void addChakraRegenBonus(float amount);

    /**
     * Multiplier the armour's regeneration enchantments put on natural recovery, 1.0 when nothing is
     * worn. Recomputed from the four armour slots every tick; it scales the rate rather than adding a
     * flat amount, so a deep chakra pool and a shallow nature-energy pool both keep their own pace.
     */
    float getEnchantChakraRegenMultiplier();
    void setEnchantChakraRegenMultiplier(float multiplier);
    float getEnchantStaminaRegenMultiplier();
    void setEnchantStaminaRegenMultiplier(float multiplier);
    float getEnchantSeninRegenMultiplier();
    void setEnchantSeninRegenMultiplier(float multiplier);

    /** Multiplier on technique chakra costs from the chakra-efficiency enchantment; 1 = none. */
    float getTechniqueCostMultiplier();
    void setTechniqueCostMultiplier(float multiplier);

    /** Multiplier on mode-fatigue accumulation from the same enchantment; 1 = none. */
    float getModeStrainMultiplier();
    void setModeStrainMultiplier(float multiplier);

    /**
     * A temporary chakra regeneration lent by another body - the divided cloak. In points per second,
     * like the scroll bonus, and it lapses on its own after {@code ticks} unless it is refreshed, so
     * an ally who walks out of the cloak's reach stops being carried.
     */
    void applySharedChakraRegen(float perSecond, int ticks);

    /**
     * A temporary chakra capacity lent by the divided cloak, folded into the ally's maximum while
     * they stay under it and lapsing on its own after {@code ticks}.
     */
    void applySharedChakraCapacity(float amount, int ticks);
    float getStaminaRegenBonus();
    void addStaminaRegenBonus(float amount);
    int getVitalityBonus();
    void addVitalityBonus(int amount);
    int getStrengthBonus();
    void addStrengthBonus(int amount);
    void setInvisibleTicks(int ticks);
    boolean getInvisible();

    Vec3 getSubstitutionLoc();
    ResourceLocation getSubstitutionDimension();
    void setSubstitutionLoc(Vec3 loc, ResourceLocation dimension);

    /**
     * Where the player's chakra marker log currently stands, see {@code ChakraMarkerJutsuAbility}.
     * Null until they have planted one.
     */
    Vec3 getMarkerLoc();
    ResourceLocation getMarkerDimension();
    void setMarkerLoc(Vec3 loc, ResourceLocation dimension);

    /**
     * Where the Senrigan deathmark left its log, see {@code SenriganDeathstepEvents}. Kept apart
     * from the chakra marker on purpose: dying while the mark is armed must not move the way home
     * the caster planted with the marker technique.
     */
    Vec3 getDeathmarkLoc();
    ResourceLocation getDeathmarkDimension();
    void setDeathmarkLoc(Vec3 loc, ResourceLocation dimension);

    /**
     * The caster's supply chest, see {@code StorageChestAbility}: one block-free container that all
     * of the caster's worker clones drop their harvest into. It lives in the caster's own data, so a
     * worker can deposit from anywhere without a chunk being loaded, and it survives a logout.
     */
    SupplyChestContainer getSupplyChest();

    /**
     * Where a caster who stepped into the Kamui pocket is to be spat back out, see
     * {@code KamuiJutsuAbility}. Set on the way in and cleared on the way out.
     */
    Vec3 getKamuiReturnLoc();
    ResourceLocation getKamuiReturnDimension();
    void setKamuiReturnLoc(Vec3 loc, ResourceLocation dimension);

    /**
     * Nature energy gathered by standing still and spent by sage mode, see {@code SageModeAbility}.
     * Synced, because the HUD draws a bar for it.
     */
    float getSeninMana();
    void setSeninMana(float mana);
    void addSeninMana(float mana);
    float getMaxSeninMana();

    /**
     * Whether sage mode is currently up. Server side state with a client copy, and deliberately not
     * written to disk: death and logging out end it.
     */
    boolean isSageMode();
    void setSageMode(boolean sage);

    /**
     * How many Truth-Seeking Orbs the Six Paths mode has left. Synced, because the orbs are drawn
     * around the caster on the client. See {@code SixPathsModeAbility}.
     */
    int getSixPathsOrbs();
    void setSixPathsOrbs(int orbs);

    /**
     * How many Truth-Seeking Orbs the Tenseigan caster still has in the halo behind the back, 0..6.
     * Synced, because the halo is drawn on the client, and spent by {@code OrbShotAbility}: one orb
     * leaves the ring per shot, and a held shot swallows one more per second.
     */
    int getTenseiganOrbs();
    void setTenseiganOrbs(int orbs);

    /**
     * Integrity left in the Eight Trigrams vessel, or zero when there is none. Synced, because the
     * HUD reads the vessel from it. Written by the server tick from the vessel's own mark, see
     * {@code TailedBeastEvents}. See {@code SealVesselAbility}.
     */
    int getSealVesselIntegrity();
    void setSealVesselIntegrity(int integrity);

    /**
     * How far the caster's chakra sense reaches, or zero when it is not up. Synced, because the whole
     * technique is a picture drawn on the client: the glow around creatures and the structure markers
     * are rendered from this, see {@code ChakraSensingAbility}.
     */
    float getSensingRadius();
    void setSensingRadius(float radius);

    /**
     * Chakra funded night vision state: above zero while the trick is on, zero while it is off. The
     * name is historical - the trick is no longer a timed buff, it stays lit (and keeps paying its
     * upkeep) until it is tapped off or the pool runs dry. See
     * {@code ChakraSensingAbility#maintain}.
     */
    int getNightVisionTicks();
    void setNightVisionTicks(int ticks);

    /**
     * UUID of the player whose form is currently worn as a disguise, or an empty string when the
     * caster is wearing their own face or the form of a mob. Kept in the owner snapshot and
     * broadcast to every viewer by {@code HengeBroadcast}, because the only thing that uses it is
     * the client side renderer, see {@code HengeRenderEvents}.
     */
    String getHengeTarget();
    void setHengeTarget(String uuid);

    /**
     * Registry id of the mob whose form is currently worn, or an empty string when the disguise is a
     * player (or when nothing is worn). Broadcast the same way as {@link #getHengeTarget()}.
     */
    String getHengeEntityType();
    void setHengeEntityType(String entityType);

    /** Display name of the copied form, broadcast so the name tag can lie along with the shape. */
    String getHengeName();
    void setHengeName(String name);

    /** Ticks of disguise left. Server side only: the client reads the target instead. */
    int getHengeTicks();
    void setHengeTicks(int ticks);

    /** @return whether the caster is currently wearing somebody else's form. */
    boolean isHenged();

    /**
     * How many times a dry nature pool has turned this caster into a frog. Saved with the rest of
     * the character: it is the progression that decides when sage mode may be released by hand.
     */
    int getSageFrogCount();
    void setSageFrogCount(int count);

    DoubleJumpData getDoubleJumpData();

    HashMap<String, CooldownTickEvent> getCooldownEvents();

    ResourceLocation getCurrentlyChanneledAbility();
    int getCurrentlyChanneledTicks();
    void setCurrentlyChanneledAbility(Player player, Ability ability);

    ToggleAbilityData getToggleAbilityData();

    /**
     * Food points digested by Chakra Feeding and not yet spent, see
     * {@code ChakraFeedingAbility}. Saved so a stockpile survives a relog and death, and not synced:
     * the only thing the client sees is the action-bar line the server sends.
     */
    float getFoodReserve();
    void setFoodReserve(float amount);

    /**
     * How many times each technique has been cast by this player, which is what mastery is worked
     * out from. Synced, because the jutsu menu draws a progress bar per technique from it.
     */
    MasteryData getMasteryData();

    /**
     * The skill tree nodes bought with skill points, and the points themselves. Synced, because the
     * skill screen draws the tree from it, and saved, because points and nodes are permanent.
     */
    SkillData getSkillData();

    /**
     * Techniques swallowed through the palm Rinnegan and not yet handed back, per nature. Synced for
     * the HUD and deliberately not saved: borrowed chakra is a held stance, not a possession. See
     * {@code MomoshikiAbsorptionAbility}.
     */
    AbsorptionData getAbsorptionData();

    /**
     * The techniques this caster has switched off in the jutsu menu. Synced, so the menu can grey
     * them out and refuse to send their cast packets, and saved, so the choice survives a relog.
     */
    DisabledAbilityData getDisabledAbilityData();

    /** Whether a technique is currently switched off, see {@link #getDisabledAbilityData()}. */
    boolean isAbilityDisabled(ResourceLocation abilityId);

    /**
     * Advances the session clock of a held mode and returns how long it has run, in seconds. Called
     * from the mode's server-side upkeep only: a missing tick means the stance was closed in between,
     * so the next hold starts with a fresh, cheap drain. Session-only, never saved to disk.
     */
    float tickModeElapsed(ResourceLocation modeId);

    /** @return the held time the server last sent for this mode, without advancing the clock. */
    float getModeElapsedSeconds(ResourceLocation modeId);

    /** Ends a mode's hold now, so re-entering starts with a fresh clock. */
    void resetModeElapsed(ResourceLocation modeId);

    /**
     * Strain left by earlier holds at the moment this hold began, in equivalent active seconds.
     * Session only: a relog starts clean. Passed to {@code ModeResourceCurve} alongside the hold's
     * own elapsed time - the live counter, which also includes this hold, is deliberately not
     * returned here, or the ramp would be charged twice.
     */
    float getModeStrainSeconds(ResourceLocation modeId);

    /** Writes a mode's residual strain, in equivalent active seconds. Zero removes the entry. */
    void setModeStrainSeconds(ResourceLocation modeId, float seconds);

    /**
     * Adds residual strain to a mode on top of what it already carries, in equivalent active
     * seconds; negative additions are ignored. The hold baseline is left alone - this only feeds the
     * live counter the next tick cools or reads.
     */
    void addModeStrainSeconds(ResourceLocation modeId, float seconds);

    /**
     * @return the live accumulated strain of a mode right now, in equivalent active seconds - this
     * hold's own ramp plus whatever earlier holds left behind. Unlike {@link #getModeStrainSeconds},
     * which freezes the residue at the start of a hold for the curve, this is the number that grows
     * while the stance is up.
     */
    float getLiveModeStrainSeconds(ResourceLocation modeId);

    /**
     * The largest residual strain any mode is still carrying, in equivalent active seconds. Used by
     * the mode line to show what the last holds left behind, whether or not those modes are on now.
     */
    float getPeakModeStrainSeconds();

    /** Clears every mode's residual strain, e.g. on a natural morning wake-up. */
    void clearModeStrain();

    /**
     * Eases lingering fatigue by taking {@code fraction} of it away: every mode's residual strain,
     * the shared fatigue and the gates' afterglow are multiplied by {@code 1 - fraction}. A meal is
     * not a night's sleep, so it only takes a bite; a fraction of 1 clears everything, exactly like
     * a natural wake-up. Death clears it outright.
     */
    void relieveStrainFraction(float fraction);

    /** Shared residual fatigue from every held mode, stance or open gate. Session only. */
    float getCommonStrainSeconds();

    /** Writes shared residual fatigue in seconds. Negative values are clamped to zero. */
    void setCommonStrainSeconds(float seconds);

    /** Clears shared residual fatigue, e.g. on a natural morning wake-up. */
    void clearCommonStrain();

    /** Chakra stored by Great Regeneration for its release phase. Saved and synced. */
    float getGreatRegenBuffer();
    void setGreatRegenBuffer(float amount);

    /** Whether Great Regeneration's release phase is draining the buffer right now. */
    boolean isGreatRegenActive();
    void setGreatRegenActive(boolean active);

    /** Game time the Hundred Strength Seal's free-cast window ends. */
    long getHundredSealFreeUntil();
    void setHundredSealFreeUntil(long gameTime);

    /** Game time the personal wait between Hundred Strength Seal uses ends. */
    long getHundredSealCooldownUntil();
    void setHundredSealCooldownUntil(long gameTime);

    /** Whether Hundred Strength Seal is suppressing chakra costs right now. */
    boolean isHundredSealFreeChakra();
    void setHundredSealFreeChakra(boolean active);

    /**
     * Extra ramp share the caster's living shadow clones add to every curved mode right now, as a
     * fraction: {@code 0.22} means a mode's ramp climbs 22% faster. Session only - refreshed from the
     * live copies a few times a second and never written to the save. Flat-rate rows ignore it, and
     * the flat base price of a curve is never scaled, only its rising part.
     */
    float getCloneModeLoad();

    /** Ticks of the rested chakra-regeneration window left after a natural wake-up. */
    int getRestedTimer();

    /** Starts (or shortens) the rested chakra-regeneration window. */
    void setRestedTimer(int ticks);

    /**
     * Whether a click in the jutsu menu may cast any technique, not only the ones that stay on, see
     * {@code MenuClickCommand}. Off by default.
     */
    boolean isMenuClickAll();

    /** Turns {@link #isMenuClickAll()} on or off. */
    void setMenuClickAll(boolean enabled);

    /**
     * Whether this ninja has already collected the one-time reward for a boss milestone. Bosses are
     * tracked by a short id rather than by entity, because the reward is about the hunt, not the
     * individual mob.
     */
    boolean hasClaimedBossMilestone(String bossId);

    /** Marks a boss milestone as collected, so its reward is paid exactly once. */
    void claimBossMilestone(String bossId);

    /** @return a read-only snapshot of the boss milestones already collected. */
    Set<String> getClaimedBossMilestones();

    /** Clears every collected boss milestone, used when restoring a progress preset. */
    void clearBossMilestones();

    /** Progression version of this save: 0 means an un-migrated old save. */
    int getProgressionVersion();
    void setProgressionVersion(int version);

    /** Gate cap granted to a legacy character, bypassing boss/training gates. */
    int getLegacyGateCap();
    void setLegacyGateCap(int cap);

    /** Modes already purchased by a legacy character, exempt from new gating. */
    Set<ResourceLocation> getLegacyModeExceptions();
    void setLegacyModeExceptions(Set<ResourceLocation> modes);

    /** Whether this character uses the legacy progression formula. */
    boolean isLegacyProgression();
    void setLegacyProgression(boolean legacy);
    /**
     * The ninja's current rank id (see {@code ranks/NinjaRank}), or an empty string before their
     * first promotion. Server side only: the client only needs the advancement screen.
     */
    String getNinjaRank();

    void setNinjaRank(String rank);

    /**
     * The element this ninja was born to, as a {@code Nature} id, or an empty string before the
     * choice is made. Synced because the jutsu menu shows the affinity in its prices.
     */
    String getNatureAffinity();

    void setNatureAffinity(String affinity);

    /**
     * Whether the starting handbook was already given. Saved, so turning ninja mode off and on again
     * cannot be used to print more copies of it.
     */
    boolean isHandbookGiven();

    void setHandbookGiven(boolean given);

    /**
     * Whether this ninja has awakened the Mangekyo by taking a life that mattered to them: a friend
     * from their own list, or an animal they tamed. Saved and sent to the client so the skill tree
     * can show the node as blocked or ready.
     */
    boolean hasMangekyoAwakening();

    void setMangekyoAwakening(boolean awakened);

    /**
     * Notes already read and handbook chapters already opened by this ninja. Saved and synced: the
     * book is only a view of it, so losing the item cannot lose the journal.
     */
    GuidebookData getGuidebookData();

    /**
     * Cartographer bounty contracts filed into the ninja tablet. Saved and synced with the rest
     * of the ninja snapshot.
     */
    com.sekwah.narutoaddon.bounty.BountyData getBountyData();

    /**
     * The standing meditating clones of this caster, used to feed them chakra at a distance without
     * scanning the world. Server side only. See {@code ChakraMeditationJutsuAbility}.
     */
    MeditationData getMeditationData();

    void updateDataServer(Player player);

    void scheduleDelayedTickEvent(Consumer<Player> consumer, int tickDelay);

    /**
     * Used to update client tracking information
     * @param player
     */
    void updateDataClient(Player player);

    void setIsNinja(boolean enableNinja);

    boolean isNinjaModeEnabled();

    /**
     * Snapshot pushed to the client. Unlike the NBT used for saving, it also carries the
     * session-only state (gate count, sage mode, toggles, ...) that the client needs for its HUD and
     * overlays but that must not survive a relog.
     */
    net.minecraft.nbt.CompoundTag serializeSyncNBT();

    /** Applies a snapshot produced by {@link #serializeSyncNBT()}. */
    void deserializeSyncNBT(net.minecraft.nbt.Tag tag);
}
