package com.sekwah.narutoaddon.capabilities;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.bridge.AbilityProxy;
import com.sekwah.narutomod.config.NarutoConfig;


import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.function.Consumer;

/**
 * Adapter that makes the base mod's ninja data look like our {@link INinjaData}.
 * Common fields (chakra, stamina, substitution, cooldowns, ...) are delegated to
 * the base capability; our-only fields live in an internal {@link NinjaData}.
 */
public class AddonNinjaData implements INinjaData, net.minecraftforge.common.capabilities.ICapabilityProvider {

    /** Key the ninja mode rides under in the addon snapshot; see {@link #serializeSyncNBT()}. */
    private static final String NINJA_MODE_TAG = "NinjaModeEnabled";

    private final com.sekwah.narutomod.capabilities.INinjaData base;
    private final NinjaData addon;

    public AddonNinjaData(com.sekwah.narutomod.capabilities.INinjaData base, boolean isServer) {
        this.base = base;
        this.addon = new NinjaData(isServer);
    }

    public com.sekwah.narutomod.capabilities.INinjaData getBase() {
        return base;
    }

    public NinjaData getAddon() {
        return addon;
    }

    // ---- common fields delegated to base ----
    @Override
    public float getChakra() {
        if (addon.isHundredSealFreeChakra()) {
            // Report the caster's whole addon maximum while costs are suspended, so a price
            // larger than the base pool still reads as affordable.
            return this.getMaxChakra();
        }
        return base.getChakra();
    }

    @Override
    public float getActualChakra() {
        return base.getChakra();
    }

    /**
     * The bar's maximum is the base pool's, and the capacity bonuses of this layer reach it through
     * {@code BaseNinjaDataCapacityMixin}: that mixin raises the base capability's own private
     * maximum once per server tick, right after the base has re-read its configured value, so the
     * pool, every rule that reads the maximum (the charge technique's "the bar is full" test,
     * mastery credit per point restored, chakra crystals and batteries working out their room, the
     * exhaustion line) and the synced bar all agree on the same, larger number. Delegating is
     * therefore enough here - adding the bonus again would count it twice.
     */
    @Override
    public float getMaxChakra() { return base.getMaxChakra(); }
    /** Battery reserve is an addon-layer snapshot, refreshed on the server before each sync. */
    @Override
    public float getBatteryStored() { return addon.getBatteryStored(); }
    @Override
    public float getBatteryTotal() { return addon.getBatteryTotal(); }
    @Override
    public int getModeRemainingSeconds() { return addon.getModeRemainingSeconds(); }
    @Override
    public int getSeninRemainingSeconds() { return addon.getSeninRemainingSeconds(); }
    @Override
    public float getStamina() { return base.getStamina(); }
    @Override
    public float getSubstitutionCount() { return base.getSubstitutionCount(); }
    @Override
    public float getMaxSubstitutions() { return addon.getMaxSubstitutions(); }
    /** Same rule as {@link #getMaxChakra()}: the stamina bar's ceiling is the base pool's. */
    @Override
    public float getMaxStamina() { return base.getMaxStamina(); }

    // ---- capacity the addon layer adds on top of the configured pools ----

    /**
     * Chakra the addon's capacity rules put on top of the configured pool: the tree's capacity and
     * all-rounded nodes, the charge technique's mastery, the armour and eye bonuses and everything
     * picked up from scrolls.
     *
     * <p>Not spelled out as a sum of the individual fields on purpose: it is the difference between
     * the layer's own maximum ({@code NinjaData#getMaxChakra()}, which already holds the full
     * formula) and the value the layer read from its own config, so there is exactly one place to
     * extend when another capacity rule is added. The layer refreshes its copy of the configured
     * value every tick, so the difference is the bonus alone.</p>
     *
     * <p>The comparison is against the addon's config, not the base mod's: the base pool is whatever
     * the server configured for the base mod, and the addon only adds its own rules on top of it.
     * Comparing with the base value would silently force the base pool to the addon's number.</p>
     */
    public float capacityBonus() {
        return addon.getMaxChakra() - com.sekwah.narutoaddon.config.NarutoConfig.maxChakra;
    }

    /** Stamina the addon's rules add on top of the configured pool (same rule as {@link #capacityBonus()}). */
    public float staminaCapacityBonus() {
        return addon.getMaxStamina() - com.sekwah.narutoaddon.config.NarutoConfig.maxStamina;
    }

    /** Extra substitutions the tree hands out on top of the configured budget. */
    public float substitutionBonus() {
        return addon.getMaxSubstitutions()
                - (float) com.sekwah.narutoaddon.config.NarutoConfig.maxSubstitutions;
    }

    @Override
    public void setChakra(float amount) { base.setChakra(amount); }
    @Override
    public void setStamina(float amount) { base.setStamina(amount); }
    /**
     * Pays from the base pool and tells this layer about it.
     *
     * <p>Two things the base pool cannot know happen here. The cost multiplier - training weights
     * and the sage's light body - is applied to the amount before the base sees it, because every
     * technique spends through this method and the base's {@code useStamina} has no notion of it.
     * The pause before recovery starts is recorded on the layer as well, because the layer is what
     * regenerates the pool now ({@code NinjaData#creditBonusRegen}); the base's own cooldown is kept
     * meaning, it just gates a rate that is zero while {@code overrideBasePool} is on.</p>
     */
    @Override
    public void useStamina(float amount, int cooldown) {
        base.useStamina(amount * addon.staminaCostMultiplier(), cooldown);
        addon.noteStaminaSpent(cooldown);
    }
    @Override
    public void useChakra(float amount, int cooldown) {
        // Hundred Strength Seal: every chakra cost is suspended while the window runs. Returning
        // before the base pool sees the bill makes every technique, stance and holding channel free
        // at the one choke point where they all pay.
        if (addon.isHundredSealFreeChakra()) {
            return;
        }
        base.useChakra(amount, cooldown);
        addon.noteChakraSpent(cooldown);
    }
    @Override
    public void useSubstitution(float amount) { base.useSubstitution(amount); }
    @Override
    public void addChakra(float amount) { base.addChakra(amount); }
    @Override
    public void addStamina(float amount) { base.addStamina(amount); }
    @Override
    public void setInvisibleTicks(int ticks) { base.setInvisibleTicks(ticks); }
    @Override
    public boolean getInvisible() { return base.getInvisible(); }
    @Override
    public Vec3 getSubstitutionLoc() { return base.getSubstitutionLoc(); }
    @Override
    public ResourceLocation getSubstitutionDimension() { return base.getSubstitutionDimension(); }
    @Override
    public void setSubstitutionLoc(Vec3 loc, ResourceLocation dimension) { base.setSubstitutionLoc(loc, dimension); }
    @Override
    public com.sekwah.narutoaddon.capabilities.DoubleJumpData getDoubleJumpData() { return addon.getDoubleJumpData(); }
    @Override
    public HashMap<String, com.sekwah.narutoaddon.capabilities.CooldownTickEvent> getCooldownEvents() { return addon.getCooldownEvents(); }
    @Override
    public ResourceLocation getCurrentlyChanneledAbility() { return base.getCurrentlyChanneledAbility(); }
    @Override
    public int getCurrentlyChanneledTicks() { return base.getCurrentlyChanneledTicks(); }
    @Override
    public void setCurrentlyChanneledAbility(Player player, Ability ability) {
        base.setCurrentlyChanneledAbility(player, AbilityProxy.getProxy(ability));
    }
    @Override
    public com.sekwah.narutoaddon.capabilities.toggleabilitydata.ToggleAbilityData getToggleAbilityData() { return addon.getToggleAbilityData(); }
    @Override
    public void updateDataServer(Player player) {
        // The base mod ticks its own capability itself, from
        // com.sekwah.narutomod.capabilities.NinjaCapabilityHandler#onPlayerUpdate (both server and
        // client side). This adapter therefore ticks only the addon layer
        // (NinjaData#updateAddonLayer), which owns the addon cooldown map and delayed events. Calling
        // the base layer here as well would run the base capability a second time, doubling
        // regen and speeding up channels (invisibleTicks, ticksChanneled).
        addon.updateAddonLayer(player, base);
    }
    @Override
    public void scheduleDelayedTickEvent(Consumer<Player> consumer, int tickDelay) { base.scheduleDelayedTickEvent(consumer, tickDelay); }
    @Override
    public void updateDataClient(Player player) {
        // The base mod ticks its own capability itself, from
        // com.sekwah.narutomod.capabilities.NinjaCapabilityHandler#onPlayerUpdate (client side), so
        // this adapter only ticks the addon layer to keep the double jump flag it owns from getting
        // stuck. Ticking the base layer here as well would run the base capability a second time.
        addon.updateDataClient(player);
    }
    @Override
    public void setIsNinja(boolean enableNinja) { base.setIsNinja(enableNinja); }
    @Override
    public boolean isNinjaModeEnabled() { return base.isNinjaModeEnabled(); }

    // ---- our-only fields delegated to internal NinjaData ----
    @Override
    public float getChakraCapacityBonus() { return addon.getChakraCapacityBonus(); }
    @Override
    public void setChakraCapacityBonus(float bonus) { addon.setChakraCapacityBonus(bonus); }
    @Override
    public float getSeninCapacityBonus() { return addon.getSeninCapacityBonus(); }
    @Override
    public void setSeninCapacityBonus(float bonus) { addon.setSeninCapacityBonus(bonus); }
    @Override
    public float getArmorChakraBonus() { return addon.getArmorChakraBonus(); }
    @Override
    public void setArmorChakraBonus(float bonus) { addon.setArmorChakraBonus(bonus); }
    @Override
    public float getArmorHealthBonus() { return addon.getArmorHealthBonus(); }
    @Override
    public void setArmorHealthBonus(float bonus) { addon.setArmorHealthBonus(bonus); }
    @Override
    public float getEyeChakraBonus() { return addon.getEyeChakraBonus(); }
    @Override
    public void setEyeChakraBonus(float bonus) { addon.setEyeChakraBonus(bonus); }
    @Override
    public float getEyeSeninBonus() { return addon.getEyeSeninBonus(); }
    @Override
    public void setEyeSeninBonus(float bonus) { addon.setEyeSeninBonus(bonus); }
    @Override
    public void setEnchantChakraBonus(float bonus) { addon.setEnchantChakraBonus(bonus); }
    @Override
    public float getEnchantChakraBonus() { return addon.getEnchantChakraBonus(); }
    @Override
    public void setEnchantStaminaBonus(float bonus) { addon.setEnchantStaminaBonus(bonus); }
    @Override
    public float getEnchantStaminaBonus() { return addon.getEnchantStaminaBonus(); }
    @Override
    public void setEnchantSeninBonus(float bonus) { addon.setEnchantSeninBonus(bonus); }
    @Override
    public float getEnchantSeninBonus() { return addon.getEnchantSeninBonus(); }
    // The enchantment share is priced from the addon layer's own ceiling, not the base pool: the
    // layer is where every capacity rule (tree, armour, eye, charge, scrolls) actually lives.
    @Override
    public float getBaseMaxChakra() { return addon.getBaseMaxChakra(); }
    @Override
    public float getBaseMaxStamina() { return addon.getBaseMaxStamina(); }
    @Override
    public float getBaseMaxSeninMana() { return addon.getBaseMaxSeninMana(); }
    @Override
    public boolean isGudodamaForm() { return addon.isGudodamaForm(); }
    @Override
    public void setGudodamaForm(boolean active) { addon.setGudodamaForm(active); }
    @Override
    public float getShieldPoints() { return addon.getShieldPoints(); }
    @Override
    public void setShieldPoints(float points) { addon.setShieldPoints(points); }
    @Override
    public int getGateCount() { return addon.getGateCount(); }
    @Override
    public void setGateCount(int gates) { addon.setGateCount(gates); }
    @Override
    public float getGateBacklashCarry() { return addon.getGateBacklashCarry(); }
    @Override
    public void setGateBacklashCarry(float carry) { addon.setGateBacklashCarry(carry); }
    @Override
    public long getGateStartedAt() { return addon.getGateStartedAt(); }
    @Override
    public float getGateElapsedSeconds() { return addon.getGateElapsedSeconds(); }
    @Override
    public float getGateStrainSeconds() { return addon.getGateStrainSeconds(); }
    @Override
    public float getGateEntryStrainSeconds() { return addon.getGateEntryStrainSeconds(); }
    @Override
    public float getGateDPS() { return addon.getGateDPS(); }
    @Override
    public void setGateDPS(float dps) { addon.setGateDPS(dps); }
    @Override
    public void resetGateSession() { addon.resetGateSession(); }
    @Override
    public void clearGateStrain() { addon.clearGateStrain(); }
    @Override
    public float getChakraBonus() { return addon.getChakraBonus(); }
    @Override
    public void addChakraBonus(float amount) { addon.addChakraBonus(amount); }
    @Override
    public float getStaminaBonus() { return addon.getStaminaBonus(); }
    @Override
    public void addStaminaBonus(float amount) { addon.addStaminaBonus(amount); }
    @Override
    public float getChakraRegenBonus() { return addon.getChakraRegenBonus(); }
    @Override
    public void addChakraRegenBonus(float amount) { addon.addChakraRegenBonus(amount); }
    @Override
    public float getEnchantChakraRegenMultiplier() { return addon.getEnchantChakraRegenMultiplier(); }
    @Override
    public void setEnchantChakraRegenMultiplier(float multiplier) { addon.setEnchantChakraRegenMultiplier(multiplier); }
    @Override
    public float getEnchantStaminaRegenMultiplier() { return addon.getEnchantStaminaRegenMultiplier(); }
    @Override
    public void setEnchantStaminaRegenMultiplier(float multiplier) { addon.setEnchantStaminaRegenMultiplier(multiplier); }
    @Override
    public float getEnchantSeninRegenMultiplier() { return addon.getEnchantSeninRegenMultiplier(); }
    @Override
    public void setEnchantSeninRegenMultiplier(float multiplier) { addon.setEnchantSeninRegenMultiplier(multiplier); }
    @Override
    public float getTechniqueCostMultiplier() { return addon.getTechniqueCostMultiplier(); }
    @Override
    public void setTechniqueCostMultiplier(float multiplier) { addon.setTechniqueCostMultiplier(multiplier); }
    @Override
    public float getModeStrainMultiplier() { return addon.getModeStrainMultiplier(); }
    @Override
    public void setModeStrainMultiplier(float multiplier) { addon.setModeStrainMultiplier(multiplier); }
    @Override
    public void applySharedChakraRegen(float perSecond, int ticks) { addon.applySharedChakraRegen(perSecond, ticks); }
    @Override
    public void applySharedChakraCapacity(float amount, int ticks) { addon.applySharedChakraCapacity(amount, ticks); }
    @Override
    public float getStaminaRegenBonus() { return addon.getStaminaRegenBonus(); }
    @Override
    public void addStaminaRegenBonus(float amount) { addon.addStaminaRegenBonus(amount); }
    @Override
    public int getVitalityBonus() { return addon.getVitalityBonus(); }
    @Override
    public void addVitalityBonus(int amount) { addon.addVitalityBonus(amount); }
    @Override
    public int getStrengthBonus() { return addon.getStrengthBonus(); }
    @Override
    public void addStrengthBonus(int amount) { addon.addStrengthBonus(amount); }
    @Override
    public Vec3 getMarkerLoc() { return addon.getMarkerLoc(); }
    @Override
    public ResourceLocation getMarkerDimension() { return addon.getMarkerDimension(); }
    @Override
    public void setMarkerLoc(Vec3 loc, ResourceLocation dimension) { addon.setMarkerLoc(loc, dimension); }
    @Override
    public Vec3 getDeathmarkLoc() { return addon.getDeathmarkLoc(); }
    @Override
    public ResourceLocation getDeathmarkDimension() { return addon.getDeathmarkDimension(); }
    @Override
    public void setDeathmarkLoc(Vec3 loc, ResourceLocation dimension) { addon.setDeathmarkLoc(loc, dimension); }
    @Override
    public com.sekwah.narutoaddon.menu.SupplyChestContainer getSupplyChest() { return addon.getSupplyChest(); }
    @Override
    public Vec3 getKamuiReturnLoc() { return addon.getKamuiReturnLoc(); }
    @Override
    public ResourceLocation getKamuiReturnDimension() { return addon.getKamuiReturnDimension(); }
    @Override
    public void setKamuiReturnLoc(Vec3 loc, ResourceLocation dimension) { addon.setKamuiReturnLoc(loc, dimension); }
    @Override
    public float getSeninMana() { return addon.getSeninMana(); }
    @Override
    public void setSeninMana(float mana) { addon.setSeninMana(mana); }
    @Override
    public void addSeninMana(float mana) { addon.addSeninMana(mana); }
    @Override
    public float getMaxSeninMana() { return addon.getMaxSeninMana(); }
    @Override
    public boolean isSageMode() { return addon.isSageMode(); }
    @Override
    public void setSageMode(boolean sage) { addon.setSageMode(sage); }
    @Override
    public int getSixPathsOrbs() { return addon.getSixPathsOrbs(); }
    @Override
    public void setSixPathsOrbs(int orbs) { addon.setSixPathsOrbs(orbs); }
    @Override
    public int getTenseiganOrbs() { return addon.getTenseiganOrbs(); }
    @Override
    public void setTenseiganOrbs(int orbs) { addon.setTenseiganOrbs(orbs); }
    @Override
    public int getSealVesselIntegrity() { return addon.getSealVesselIntegrity(); }
    @Override
    public void setSealVesselIntegrity(int integrity) { addon.setSealVesselIntegrity(integrity); }
    @Override
    public float getSensingRadius() { return addon.getSensingRadius(); }
    @Override
    public void setSensingRadius(float radius) { addon.setSensingRadius(radius); }
    @Override
    public float getFoodReserve() { return addon.getFoodReserve(); }
    @Override
    public void setFoodReserve(float amount) { addon.setFoodReserve(amount); }
    @Override
    public int getNightVisionTicks() { return addon.getNightVisionTicks(); }
    @Override
    public void setNightVisionTicks(int ticks) { addon.setNightVisionTicks(ticks); }
    @Override
    public String getHengeTarget() { return addon.getHengeTarget(); }
    @Override
    public void setHengeTarget(String uuid) { addon.setHengeTarget(uuid); }
    @Override
    public String getHengeEntityType() { return addon.getHengeEntityType(); }
    @Override
    public void setHengeEntityType(String entityType) { addon.setHengeEntityType(entityType); }
    @Override
    public String getHengeName() { return addon.getHengeName(); }
    @Override
    public void setHengeName(String name) { addon.setHengeName(name); }
    @Override
    public int getHengeTicks() { return addon.getHengeTicks(); }
    @Override
    public void setHengeTicks(int ticks) { addon.setHengeTicks(ticks); }
    @Override
    public boolean isHenged() { return addon.isHenged(); }
    @Override
    public int getSageFrogCount() { return addon.getSageFrogCount(); }
    @Override
    public void setSageFrogCount(int count) { addon.setSageFrogCount(count); }
    @Override
    public com.sekwah.narutoaddon.capabilities.absorption.AbsorptionData getAbsorptionData() { return addon.getAbsorptionData(); }
    @Override
    public com.sekwah.narutoaddon.capabilities.disabledabilitydata.DisabledAbilityData getDisabledAbilityData() { return addon.getDisabledAbilityData(); }
    @Override
    public boolean isAbilityDisabled(ResourceLocation abilityId) { return addon.isAbilityDisabled(abilityId); }
    @Override
    public float tickModeElapsed(ResourceLocation modeId) { return addon.tickModeElapsed(modeId); }
    @Override
    public float getModeElapsedSeconds(ResourceLocation modeId) { return addon.getModeElapsedSeconds(modeId); }
    @Override
    public void resetModeElapsed(ResourceLocation modeId) { addon.resetModeElapsed(modeId); }
    @Override
    public float getModeStrainSeconds(ResourceLocation modeId) { return addon.getModeStrainSeconds(modeId); }
    @Override
    public void setModeStrainSeconds(ResourceLocation modeId, float seconds) { addon.setModeStrainSeconds(modeId, seconds); }
    @Override
    public void addModeStrainSeconds(ResourceLocation modeId, float seconds) { addon.addModeStrainSeconds(modeId, seconds); }
    @Override
    public float getLiveModeStrainSeconds(ResourceLocation modeId) { return addon.getLiveModeStrainSeconds(modeId); }
    @Override
    public float getPeakModeStrainSeconds() { return addon.getPeakModeStrainSeconds(); }
    @Override
    public void clearModeStrain() { addon.clearModeStrain(); }
    @Override
    public void relieveStrainFraction(float fraction) { addon.relieveStrainFraction(fraction); }
    @Override
    public float getCommonStrainSeconds() { return addon.getCommonStrainSeconds(); }
    @Override
    public void setCommonStrainSeconds(float seconds) { addon.setCommonStrainSeconds(seconds); }
    @Override
    public void clearCommonStrain() { addon.clearCommonStrain(); }
    @Override
    public float getGreatRegenBuffer() { return addon.getGreatRegenBuffer(); }
    @Override
    public void setGreatRegenBuffer(float amount) { addon.setGreatRegenBuffer(amount); }
    @Override
    public boolean isGreatRegenActive() { return addon.isGreatRegenActive(); }
    @Override
    public void setGreatRegenActive(boolean active) { addon.setGreatRegenActive(active); }
    @Override
    public long getHundredSealFreeUntil() { return addon.getHundredSealFreeUntil(); }
    @Override
    public void setHundredSealFreeUntil(long gameTime) { addon.setHundredSealFreeUntil(gameTime); }
    @Override
    public long getHundredSealCooldownUntil() { return addon.getHundredSealCooldownUntil(); }
    @Override
    public void setHundredSealCooldownUntil(long gameTime) { addon.setHundredSealCooldownUntil(gameTime); }
    @Override
    public boolean isHundredSealFreeChakra() { return addon.isHundredSealFreeChakra(); }
    @Override
    public void setHundredSealFreeChakra(boolean active) { addon.setHundredSealFreeChakra(active); }
    @Override
    public float getCloneModeLoad() { return addon.getCloneModeLoad(); }
    @Override
    public int getRestedTimer() { return addon.getRestedTimer(); }
    @Override
    public void setRestedTimer(int ticks) { addon.setRestedTimer(ticks); }
    @Override
    public boolean isMenuClickAll() { return addon.isMenuClickAll(); }
    @Override
    public void setMenuClickAll(boolean enabled) { addon.setMenuClickAll(enabled); }
    @Override
    public boolean hasClaimedBossMilestone(String bossId) { return addon.hasClaimedBossMilestone(bossId); }
    @Override
    public void claimBossMilestone(String bossId) { addon.claimBossMilestone(bossId); }
    @Override
    public java.util.Set<String> getClaimedBossMilestones() { return addon.getClaimedBossMilestones(); }
    @Override
    public void clearBossMilestones() { addon.clearBossMilestones(); }

    @Override
    public int getProgressionVersion() { return addon.getProgressionVersion(); }
    @Override
    public void setProgressionVersion(int version) { addon.setProgressionVersion(version); }
    @Override
    public int getLegacyGateCap() { return addon.getLegacyGateCap(); }
    @Override
    public void setLegacyGateCap(int cap) { addon.setLegacyGateCap(cap); }
    @Override
    public java.util.Set<net.minecraft.resources.ResourceLocation> getLegacyModeExceptions() { return addon.getLegacyModeExceptions(); }
    @Override
    public void setLegacyModeExceptions(java.util.Set<net.minecraft.resources.ResourceLocation> modes) { addon.setLegacyModeExceptions(modes); }
    @Override
    public boolean isLegacyProgression() { return addon.isLegacyProgression(); }
    @Override
    public void setLegacyProgression(boolean legacy) { addon.setLegacyProgression(legacy); }
    @Override
    public String getNinjaRank() { return addon.getNinjaRank(); }
    @Override
    public void setNinjaRank(String rank) { addon.setNinjaRank(rank); }
    @Override
    public String getNatureAffinity() { return addon.getNatureAffinity(); }
    @Override
    public void setNatureAffinity(String affinity) { addon.setNatureAffinity(affinity); }
    @Override
    public boolean isHandbookGiven() { return addon.isHandbookGiven(); }
    @Override
    public void setHandbookGiven(boolean given) { addon.setHandbookGiven(given); }
    @Override
    public boolean hasMangekyoAwakening() { return addon.hasMangekyoAwakening(); }
    @Override
    public void setMangekyoAwakening(boolean awakened) { addon.setMangekyoAwakening(awakened); }
    @Override
    public com.sekwah.narutoaddon.capabilities.guidebook.GuidebookData getGuidebookData() { return addon.getGuidebookData(); }
    @Override
    public com.sekwah.narutoaddon.bounty.BountyData getBountyData() { return addon.getBountyData(); }
    @Override
    public com.sekwah.narutoaddon.capabilities.mastery.MeditationData getMeditationData() { return addon.getMeditationData(); }
    @Override
    public com.sekwah.narutoaddon.capabilities.mastery.MasteryData getMasteryData() { return addon.getMasteryData(); }
    @Override
    public com.sekwah.narutoaddon.capabilities.skills.SkillData getSkillData() { return addon.getSkillData(); }

    @Override
    public Tag serializeNBT() { return addon.serializeNBT(); }

    /**
     * The addon snapshot, plus the base mod's ninja flag.
     *
     * <p>The flag itself lives in the base capability and sekclib only announces it when it
     * <em>changes</em>, so a client that joins with the flag already set can end up believing it is
     * not a ninja until the caster toggles the mode: the Jutsu menu then offers to become one and
     * the chakra bars stay hidden while the server has the flag on. Carrying it in our own snapshot
     * (sent on login and on every delta) makes the client start in the right state.</p>
     */
    public net.minecraft.nbt.CompoundTag serializeSyncNBT() {
        net.minecraft.nbt.CompoundTag tag = addon.serializeSyncNBT();
        tag.putBoolean(NINJA_MODE_TAG, base.isNinjaModeEnabled());
        return tag;
    }

    public void deserializeSyncNBT(net.minecraft.nbt.Tag tag) {
        addon.deserializeSyncNBT(tag);
        if (tag instanceof net.minecraft.nbt.CompoundTag compoundTag && compoundTag.contains(NINJA_MODE_TAG)) {
            base.setIsNinja(compoundTag.getBoolean(NINJA_MODE_TAG));
        }
    }

    @Override
    public void deserializeNBT(Tag nbt) { addon.deserializeNBT(nbt); }

    @Override
    public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(net.minecraftforge.common.capabilities.Capability<T> cap, net.minecraft.core.Direction side) {
        return net.minecraftforge.common.util.LazyOptional.empty();
    }
}
