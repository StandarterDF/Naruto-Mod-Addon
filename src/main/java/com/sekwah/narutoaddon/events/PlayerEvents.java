package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.ModeFlight;
import com.sekwah.narutoaddon.abilities.ModeHasteRules;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.jutsus.BodyAdaptationAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraMeditationJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraSensingAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraShieldAbility;
import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.abilities.jutsus.HengeJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SageModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganSightAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenjutsuChargingAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundAddonDataPacket;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.effect.NarutoEffects;
import com.sekwah.narutoaddon.item.AkimichiPillItem;
import com.sekwah.narutoaddon.ranks.NinjaRanks;
import com.sekwah.narutoaddon.skills.SkillEffect;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.ModeStepAssist;
import com.sekwah.narutoaddon.events.SkillTreeEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class PlayerEvents {

    /**
     * Stamina paid for every point of health a landing would otherwise have taken off.
     */
    private static final float SOFT_LANDING_STAMINA_PER_DAMAGE = 2.0f;

    private static final int SOFT_LANDING_STAMINA_REGEN_DELAY = 20 * 3;

    /** Chakra every meal in the {@code narutoaddon:chakra_food} tag gives on top of its own effects. */
    private static final float TAG_CHAKRA = 5.0f;

    /**
     * Nature energy the body gathers on its own per tick, at no mastery of the gathering technique
     * and at full mastery. Passive regen is a trickle that grows with practice; the active
     * {@code SenjutsuChargingAbility} is the real road to a full pool.
     */
    private static final float PASSIVE_SENIN_MIN = 0.002f;
    private static final float PASSIVE_SENIN_MAX = 0.01f;

    /** The tag that marks any food as ninja rations, for datapacks as much as for the mod's own dishes. */
    public static final TagKey<Item> CHAKRA_FOOD = TagKey.create(Registries.ITEM,
            new ResourceLocation("narutoaddon", "chakra_food"));

    @SubscribeEvent
    public static void onEntityUpdate(LivingEvent.LivingTickEvent event) {
        // Do chakra updates and other stuff here unless handled in capabilities
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        // Training weights slow down whoever wears them, then teach the body to carry them, see
        // TrainingWeightsItem.
        com.sekwah.narutoaddon.item.TrainingWeightsItem.tick(player);
        com.sekwah.narutoaddon.item.weapons.KibaItem.tick(player);
        // Stat scrolls: re-apply permanent attribute bonuses so they survive a respawn.
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(nd ->
                com.sekwah.narutoaddon.item.StatScrollItem.applyBonuses(player, nd));
        // Two clones sat down to meditate keep their caster topped up and their jutsu coming back
        // twice as fast, see ChakraMeditationJutsuAbility. The senin pair draws nature energy
        // instead, see SenjutsuChargingAbility.
        ChakraMeditationJutsuAbility.tickAura(player);
        SenjutsuChargingAbility.tickMeditationAura(player);
        // The open gates have to be fed and refreshed every tick they are held, see EightGatesAbility.
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            // One shared attack-speed modifier for the fist, eyes, body, form, gates and tree; the
            // old per-stance modifiers and the cloak's unarmed cap are gone, so this is the only
            // place that can put a speed bonus on the attribute.
            ModeHasteRules.apply(player, ninjaData);
            EightGatesAbility.maintain(player, ninjaData);
            // Sage mode is fed from the nature energy pool and closes itself when it runs dry, see
            // SageModeAbility.
            SageModeAbility.maintain(player, ninjaData);
            // A body in a cloak, a seal or an open gate steps over a lip without jumping, see
            // ModeStepAssist. The same classification is what the shadow clones walk with.
            ModeStepAssist.maintain(player, ninjaData);
            // Nature energy trickles back on its own, very slowly - but only for a caster who has
            // learned to gather it at all, and never while sage mode is open: the mode must run out
            // or it is not a trade at all, see AbilityUnlocks#hasSenjutsu and SageModeAbility.
            if (ninjaData.isNinjaModeEnabled() && AbilityUnlocks.hasSenjutsu(ninjaData)
                    && !ninjaData.isSageMode()) {
                // A trickle that grows with practice: barely anything at first, a real flow once the
                // gathering technique has been used. Toneri's scarf triples it. It does not touch the
                // active Senjutsu Charging technique, only this free per-tick regen.
                float mastery = Mastery.level(ninjaData, com.sekwah.narutoaddon.abilities.NarutoAbilities.SENJUTSU_CHARGING.get());
                float passiveSenin = Mth.lerp(mastery, PASSIVE_SENIN_MIN, PASSIVE_SENIN_MAX)
                        * ninjaData.getEnchantSeninRegenMultiplier()
                        * (1.0f + SkillTree.bonus(ninjaData.getSkillData().getUnlocked(),
                                SkillEffect.SENIN_REGEN));
                if (com.sekwah.narutoaddon.item.ToneriScarfItem.hasScarf(player)) {
                    passiveSenin *= 3.0f;
                }
                ninjaData.addSeninMana(passiveSenin);
            }
            // A disguise is on a plain countdown, see HengeJutsuAbility.
            HengeJutsuAbility.maintain(player, ninjaData);
            // Night vision is fed from the chakra bar and closes itself when it runs dry, see
            // ChakraSensingAbility.
            ChakraSensingAbility.maintain(player, ninjaData);
            // The Senrigan's possession cannot outlive the eye: if the eye closes while the caster
            // is wearing a clone, send them home safely instead of stranding them.
            if (player instanceof ServerPlayer serverPlayer
                    && SenriganSightAbility.isPossessing(serverPlayer)
                    && !SenriganAbility.isActive(ninjaData)) {
                SenriganSightAbility.endPossession(serverPlayer);
            }
            // Ranks are milestones worked out from skill nodes and boss kills, see NinjaRanks.
            if (player instanceof ServerPlayer serverPlayer) {
                NinjaRanks.tick(serverPlayer, ninjaData);
            }
        });
    }

    /**
     * A proper night's sleep is the one way to fill the pool for free, once a day.
     *
     * <p>Only a natural morning wake-up counts: being shaken awake by damage or waking in the middle
     * of the night gives nothing, so a bed cannot be pumped for chakra in the middle of a fight. On
     * the morning the body is rested, so both chakra and nature energy come back full - it is the
     * answer to "I have no clones to sit with and no pills left". The same morning also clears every
     * mode's residual strain and opens the short window of faster chakra regeneration; unlike the
     * pool refill, that part has its own config flag. The same morning clears the gates' residual
     * strain as well, so a rested caster does not open into a hot curve.</p>
     */
    @SubscribeEvent
    public static void onWakeUp(PlayerWakeUpEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || event.wakeImmediately() || !player.level().isDay()) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (!ninjaData.isNinjaModeEnabled()) {
                return;
            }
            if (NarutoConfig.sleepRestoresChakra) {
                ninjaData.setChakra(ninjaData.getMaxChakra());
                ninjaData.setSeninMana(ninjaData.getMaxSeninMana());
            }
            if (NarutoConfig.sleepResetsStrain && player instanceof ServerPlayer serverPlayer) {
                ninjaData.clearModeStrain();
                // The gates cool on their own tau while awake; a real night's sleep wipes the
                // afterglow completely, so the next run starts from a fresh curve.
                ninjaData.clearGateStrain();
                ninjaData.clearCommonStrain();
                ninjaData.setRestedTimer(Math.max(0, NarutoConfig.restedBuffSeconds) * 20);
                // Both fields are session only, so they reach the client through the sync snapshot
                // rather than the saved player data.
                PacketHandler.sendToPlayer(
                        new ClientboundAddonDataPacket(ninjaData.serializeSyncNBT()), serverPlayer);
            }
        });
    }

    /**
     * Any food in the {@code narutoaddon:chakra_food} tag gives a small amount of chakra on the last
     * bite, on top of whatever the dish itself does.
     *
     * <p>The tag is the extension point: a datapack can list another mod's meal and it will feed a
     * ninja's chakra without any code. The mod's own dishes add their own larger amounts through
     * {@link com.sekwah.narutoaddon.item.ChakraFoodItem}, so the tag amount is deliberately modest.</p>
     *
     * <p>An adapted body also digests what a normal stomach would reject: rotten flesh no longer
     * leaves the caster hungry. The effect is applied by the item itself while the food is being
     * finished, which is before this event, so it is simply taken back off - the stance is what
     * makes the meal sit well, not a change to the item.</p>
     *
     * <p>Food is a small nudge, not a replacement for rest: a finished meal eases lingering mode
     * fatigue by {@link NarutoConfig#foodStrainReliefPercentPerFoodPoint} of everything carried per
     * hunger point. A steak takes 4% off every mode's residual strain, the shared fatigue and the
     * gates' afterglow; a snack only a percent. Sleep remains the real recovery, and death clears
     * the lot.</p>
     */
    @SubscribeEvent
    public static void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (event.getItem().is(Items.ROTTEN_FLESH)
                    && BodyAdaptationAbility.isActive(ninjaData)) {
                player.removeEffect(MobEffects.HUNGER);
            }
            if (event.getItem().is(CHAKRA_FOOD) && ninjaData.isNinjaModeEnabled()) {
                ninjaData.addChakra(TAG_CHAKRA);
            }
            // A meal also eases the body: held modes leave fatigue in the muscles and the chakra
            // coils, and food is what a ninja who cannot rely on a bed has to work with. The relief
            // is a share of what is carried, scaled by the food's own hunger value, so a snack is a
            // bite and a full meal is a real rest.
            if (ninjaData.isNinjaModeEnabled() && event.getItem().isEdible()
                    && NarutoConfig.foodStrainReliefPercentPerFoodPoint > 0.0d) {
                FoodProperties food = event.getItem().getFoodProperties(player);
                int points = food == null ? 1 : Math.max(1, food.getNutrition());
                float fraction = (float) NarutoConfig.foodStrainReliefPercentPerFoodPoint
                        * points / 100.0f;
                ninjaData.relieveStrainFraction(Math.min(1.0f, fraction));
            }
        });
    }

    /**
     * A ninja with nowhere to respawn and a chakra marker standing comes back at the marker.
     *
     * <p>Beds and respawn anchors always win: their position is set on the player before this
     * event fires, and the marker is only used when the player has no respawn point at all. The
     * marker is a log standing in the world (see {@code ChakraMarkerJutsuAbility}), so this is the
     * one respawn in the mod that is bought with a technique rather than a block.</p>
     */
    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isEndConquered()
                || !NarutoConfig.markerRespawnEnabled) {
            return;
        }
        if (player.getRespawnPosition() != null) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            Vec3 marker = ninjaData.getMarkerLoc();
            ResourceLocation dimension = ninjaData.getMarkerDimension();
            if (!ninjaData.isNinjaModeEnabled() || marker == null || dimension == null) {
                return;
            }
            ServerLevel target = player.getServer() == null ? null
                    : player.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (target == null) {
                return;
            }
            player.teleportTo(target, marker.x, marker.y, marker.z, player.getYRot(), player.getXRot());
            player.resetFallDistance();
        });
    }

    /**
     * Respawning builds a brand new player with no attribute modifiers on it, so anything written
     * onto the caster's attributes has to be put back by hand. The chakra shield is the only one at
     * the moment, and death takes it with it; death also re-applies the skill tree's health bonuses
     * and sets the body to full health.
     *
     * <p>Runs last on purpose: the capability is copied onto the new player by another handler, and
     * reading the pool before that has happened would see an empty one.</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerClone(PlayerEvent.Clone event) {
        Player player = event.getEntity();
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (event.isWasDeath()) {
                ninjaData.setShieldPoints(0.0f);
                // The gates are the one thing a caster cannot switch off, so death is what shuts them.
                EightGatesAbility.close(player, ninjaData);
                ChakraShieldAbility.removeShield(player);
                // Death puts the body back together, including out of the phasing stance.
                KamuiPhaseAbility.release(player, ninjaData);
                // A toggle set that survived the body would restart the phase on respawn (and reset
                // its phase clock), so the stance is dropped from both sets explicitly too.
                ToggleState.clear(ninjaData, KamuiPhaseAbility.ID);
                player.getPersistentData().remove(KamuiPhaseAbility.START_TAG);
                // Flight is a lease, never a property of the body: the new body starts with whatever
                // the player could do on their own, and a stance that is genuinely still up re-lends
                // itself on its next tick.
                ModeFlight.clear(player);
                // Respawn with full (skill-boosted) health instead of the base pool.
                SkillTreeEvents.applyAll(player, ninjaData);
                player.setHealth(player.getMaxHealth());
            } else if (ninjaData.getShieldPoints() > 0.0f) {
                ChakraShieldAbility.applyShield(player, ninjaData.getShieldPoints());
            }
        });
    }

    /**
     * Puts the shield's armour modifier back after a relogin.
     *
     * <p>The pool itself is saved with the player data, but the modifier that shows it on the armour
     * bar is added as a <em>transient</em> modifier, and transient modifiers are not part of the
     * player's saved attributes. A caster who bought a shield, logged out and came back would keep
     * the points and lose the bar - and the damage would still be taken out of the pool, which reads
     * as damage vanishing into nothing. Death still clears the pool, so this only ever restores a
     * shield that was paid for and not yet broken.</p>
     */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            // A relog must not inherit a lease from the body that left: abilities are saved with the
            // player, so a caster who logged out mid-mode used to come back already flying. The ledger
            // and the per-mode snapshots of older builds are both settled here; stances that are
            // still running re-lend on their first tick.
            ModeFlight.clear(player);
            ModeFlight.dropLegacy(player, "narutomod:kamuiPhaseFlight");
            ModeFlight.dropLegacy(player, "narutomod:six_paths_flight");
            ModeFlight.dropLegacy(player, "narutomod:curse_seal_two_flight");
            ModeFlight.dropLegacy(player, "narutomod:senriganFlight");
            ModeFlight.dropLegacy(player, AkimichiPillItem.CHILI_SAVED_TAG);
            if (ninjaData.getShieldPoints() > 0.0f) {
                ChakraShieldAbility.applyShield(player, ninjaData.getShieldPoints());
            }
            // The gate counter is session state and starts at zero, but the buffs it left were saved
            // with the player and would otherwise linger for a few seconds with no gate open.
            EightGatesAbility.clearLeftovers(player);
            // One-time migration of old saves to the new progression scheme.
            com.sekwah.narutoaddon.progression.ProgressionRules.migrateIfNeeded(player, ninjaData);
            com.sekwah.narutoaddon.progression.ProgressionRules.tryGrantSixPaths(player);
            // The sync snapshot, not the plain one: it also carries the fields the client needs but
            // that are not part of the saved data (the ninja flag, states and toggles).
            PacketHandler.sendToPlayer(new ClientboundAddonDataPacket(ninjaData.serializeSyncNBT()), player);
        });
    }

    /**
     * Hands the client its experience again after a trip to another world.
     *
     * <p>A dimension change builds a brand new client body, so the level, the bar and the total are
     * zero on the new {@code LocalPlayer}. Vanilla's portal path re-sends them because
     * {@code ServerPlayer#changeDimension} resets {@code lastSentExp}; the command-style
     * {@code ServerPlayer#teleportTo(ServerLevel, ...)} the addon's own doors use does <b>not</b>
     * reset it, so {@code doTick} still believes the client knows the experience and never sends
     * {@code ClientboundSetExperiencePacket}. The bar then sits empty and the level number is
     * hidden until the player happens to gain or spend a single point - which reads as "the level is
     * gone for a couple of minutes" after Kamui, a friend step or the Dharma gate.</p>
     */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.connection.send(new ClientboundSetExperiencePacket(
                    player.experienceProgress, player.totalExperience, player.experienceLevel));
        }
    }

    /**
     * Only critical exhaustion forbids healing now. The gates used to cancel every heal on tiers
     * 6-8, but their rising drain eventually overtakes any finite regeneration, so the ban is no
     * longer needed: food, potions and the chakra healing technique work on all eight gates.
     */
    @SubscribeEvent
    public static void livingHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        // Critical exhaustion (red Akimichi pill aftermath) still forbids all regeneration.
        if (player.hasEffect(NarutoEffects.CRITICAL_EXHAUSTION.get())) {
            event.setAmount(0.0f);
        }
    }

    /**
     * Chakra no Ukemi: stamina spent so a landing is taken on the legs rather than the spine.
     *
     * <p>The price is the damage the ground was about to charge, doubled, so a short drop is a
     * couple of points and a lethal one is most of a full bar. There is nothing to cast, it simply
     * happens whenever it is affordable.</p>
     *
     * <p>Stamina is spent before health, point for point: if the bar covers the whole fall it is
     * cushioned, and if it covers only part of it that part is taken and the rest of the damage is
     * left for the caster to take normally. Only whole points of damage are bought, so a nearly
     * empty bar is not spent on a rounding error - a caster with two stamina left still keeps their
     * two stamina for a fall it could actually help with.</p>
     */
    @SubscribeEvent
    public static void livingFall(LivingFallEvent event) {
        // The event fires on both sides; only the server owns stamina, so a client-side pass would
        // only make the bar dip locally while the server still lands the damage.
        if (event.getEntity() instanceof Player player && !player.level().isClientSide) {
            player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
                if (!ninjaData.isNinjaModeEnabled()) {
                    return;
                }

                // A sage lands on nature itself: no damage and no stamina spent, just dust. The
                // distance is zeroed rather than cushioned, so the landing never reaches vanilla.
                if (ninjaData.isSageMode() && NarutoConfig.sageBuffsEnabled) {
                    event.setDistance(0.0f);
                    player.resetFallDistance();
                    if (player.level() instanceof ServerLevel serverLevel) {
                        serverLevel.sendParticles(ParticleTypes.CLOUD, player.getX(),
                                player.getY() + 0.1d, player.getZ(),
                                20, 0.35d, 0.05d, 0.35d, 0.02d);
                    }
                    return;
                }

                // The vanilla sum, minus the jump boost that lifted the caster in the first place:
                // a fall that would not have hurt has nothing to cushion.
                MobEffectInstance jump = player.getEffect(MobEffects.JUMP);
                float jumpBoost = jump == null ? 0.0f : jump.getAmplifier() + 1;
                float damage = (float) Math.ceil(event.getDistance() - 3.0f - jumpBoost);
                if (damage <= 0.0f) {
                    return;
                }

                // The endurance branch makes a cushioned landing cheaper: the same point of damage
                // costs less stamina the more the caster has trained the roll.
                float discount = SkillTree.bonus(ninjaData.getSkillData().getUnlocked(),
                        SkillEffect.SOFT_LANDING);
                float staminaPerDamage = SOFT_LANDING_STAMINA_PER_DAMAGE
                        * Math.max(0.0f, 1.0f - discount);
                if (staminaPerDamage <= 0.0f) {
                    // A fully discounted landing is free; nothing to pay and nothing to leave over.
                    cushion(event, player, 0.0f, jumpBoost, damage);
                    return;
                }

                // Only whole points: a bar too thin for one point buys nothing, which is better than
                // charging the caster for a fraction of a heart they will not notice.
                int affordable = (int) Math.floor(ninjaData.getStamina() / staminaPerDamage);
                float absorbed = Math.min(damage, affordable);
                if (absorbed <= 0.0f) {
                    return;
                }

                ninjaData.useStamina(absorbed * staminaPerDamage, SOFT_LANDING_STAMINA_REGEN_DELAY);
                cushion(event, player, damage - absorbed, jumpBoost, damage);
            });
        }
    }

    /**
     * Cuts the fall down to the damage the stamina did not cover and plays the landing cloud. A
     * remainder of zero is a full cushion; anything above it is handed back to vanilla, which does
     * the usual damage on touchdown.
     */
    private static void cushion(LivingFallEvent event, Player player, float remaining, float jumpBoost,
                                float original) {
        if (remaining <= 0.0f) {
            event.setDistance(0.0f);
        } else {
            // Vanilla turns the distance back into ceil(distance - 3 - jumpBoost), so handing it
            // back the distance for the damage that is left makes exactly that much land.
            event.setDistance(remaining + 3.0f + jumpBoost);
        }
        player.resetFallDistance();
        if (player.level() instanceof ServerLevel serverLevel && remaining < original) {
            serverLevel.sendParticles(ParticleTypes.CLOUD, player.getX(),
                    player.getY() + 0.1d, player.getZ(),
                    20, 0.35d, 0.05d, 0.35d, 0.02d);
        }
    }

    /**
     * A landing from a real height with five or more gates open drives a shockwave into the ground.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onGatesLanding(net.minecraftforge.event.entity.living.LivingFallEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (event.getDistance() < 4.0f) {
            return;
        }
        int gates = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().map(com.sekwah.narutoaddon.capabilities.INinjaData::getGateCount).orElse(0);
        if (gates < 5) {
            return;
        }
        event.setCanceled(true);
        EightGatesAbility.landingShockwave(player, gates);
    }

    @SubscribeEvent
    public static void onGatesHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        if (event.isCanceled() || event.getAmount() <= 0.0f) return;
        if (event.getSource().getEntity() == player) return;
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || ninjaData.getGateCount() <= 0) return;
        event.setAmount(event.getAmount() * EightGatesAbility.extraDamageFactor(ninjaData.getGateCount()));
    }
}
