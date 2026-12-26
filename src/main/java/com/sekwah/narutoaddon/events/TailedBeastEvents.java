package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SealBreakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SealVesselAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.util.CloakEntry;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;
import java.util.List;

/**
 * The consequences of the vessel: the ritual that has to be stood still for, the seal wearing down,
 * and the two forms that keep working after the cast that opened them.
 *
 * <p>The techniques of this branch only write what they are doing - a mark, a cost, a few effects -
 * because none of them can see a body walking away from a ritual, a clock running out or a blow that
 * has not landed yet. Those are consequences of a mark, and they live here: the ritual is broken by
 * movement, the vessel is worn down by time and by the forms that borrow it, the frenzy sweeps and
 * stops sparing allies for as long as it lasts, and the settled cloak strikes with its own arms.</p>
 *
 * <p>The stances are also cleaned up here. A stance that ends properly takes its marks and modifiers
 * off in {@code handleAbilityEnded}, but a death, a relog or a mark that ran out while the toggle set
 * was being rebuilt can leave a stale one behind, so every player tick walks the two marks once and
 * retires the ones whose stance is no longer held.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TailedBeastEvents {

    /**
     * One point of vessel wears off every fifteen seconds at no mastery (a hundred points cover the
     * seal's 25-minute base clock). The span scales with the same duration factor as the seal's
     * clock, so the clock and the integrity run out together at every mastery level.
     */
    private static final int SEAL_DECAY_INTERVAL = 300;

    /**
     * A settled cloak costs the vessel a point every five seconds at no Perfect Cloak mastery,
     * slowing to one every twenty seconds at full mastery on top of the wear of time.
     */
    private static final int CLOAK_DRAIN_INTERVAL = 100;

    /** How often the frenzy's red chakra is drawn over the caster. */
    private static final int FRENZY_PARTICLE_INTERVAL = 4;

    /** A beast has four arms, and they strike four bodies at most. */
    private static final int ARMS = 4;

    private TailedBeastEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        // A cloak pulled on last tick dismisses the caster's copies and switches off the modes its
        // shell leaves no room for; the work is deferred here so the toggle loop is never edited
        // from inside itself.
        CloakEntry.enforce(player);
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();

        keepRitual(player, ninjaData, data, now);
        wearVessel(player, ninjaData, data, now);
        keepSealBreak(player, data, now);
        keepPerfectCloak(player, ninjaData, data, now);
        keepChakraCloakTail(player);
        clearLostStances(player, ninjaData, data, now);
        // The vessel's own mark is server-side ink; the HUD reads this copy instead.
        ninjaData.setSealVesselIntegrity(SealVesselAbility.isSealed(player)
                ? SealVesselAbility.integrity(player) : 0);
    }

    /**
     * The ritual is a standing still. A step off the spot, a crouch or a death breaks it, and the
     * chakra is already spent by then; only when the five seconds are up is the vessel actually
     * written.
     */
    private static void keepRitual(Player player, INinjaData ninjaData, CompoundTag data, long now) {
        if (!data.contains(SealVesselAbility.RITUAL_UNTIL_TAG)) {
            return;
        }
        if (!player.isAlive() || player.isShiftKeyDown() || !SealVesselAbility.holdsRitualSpot(player)) {
            SealVesselAbility.interrupt(player);
            return;
        }
        Ability ability = NarutoAbilities.byId(SealVesselAbility.ID);
        if (!(ability instanceof SealVesselAbility vessel)) {
            // The technique is not registered in this instance: there is a mark and nothing to write.
            data.remove(SealVesselAbility.RITUAL_UNTIL_TAG);
            return;
        }
        if (now >= data.getLong(SealVesselAbility.RITUAL_UNTIL_TAG)) {
            vessel.complete(player, ninjaData);
            return;
        }
        if (player.level() instanceof ServerLevel level) {
            SealVesselAbility.drawRitual(level, player);
        }
    }

    /** The vessel wears down on its own and is dropped the moment it is out of time or out of itself. */
    private static void wearVessel(Player player, INinjaData ninjaData, CompoundTag data, long now) {
        if (!data.contains(SealVesselAbility.UNTIL_TAG)) {
            return;
        }
        if (now >= data.getLong(SealVesselAbility.UNTIL_TAG) || SealVesselAbility.integrity(player) <= 0) {
            SealVesselAbility.close(player);
            player.displayClientMessage(Component.translatable("jutsu.seal_vessel.spent")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        // The wear runs on the same duration factor as the seal's clock, so the integrity and the
        // clock reach zero together whatever the mastery level.
        int decayInterval = Math.max(1, Math.round(SEAL_DECAY_INTERVAL
                * Mastery.durationFactor(ninjaData, SealVesselAbility.ID)));
        if (player.tickCount % decayInterval == 0) {
            SealVesselAbility.spendIntegrity(player, 1);
        }
        if (player.tickCount % SealVesselAbility.HELD_CREDIT_INTERVAL == 0) {
            Ability ability = NarutoAbilities.byId(SealVesselAbility.ID);
            if (ability instanceof SealVesselAbility vessel) {
                vessel.creditHeld(player, ninjaData);
            }
        }
    }

    /**
     * The frenzy: a sweep of the beast's chakra every second, and the price paid on the tick the mark
     * lets go. The sweep does not ask who is standing next to the caster - that is the whole danger of
     * forcing the seal open - so it hits allies, pets and the caster's own clones alike.
     */
    private static void keepSealBreak(Player player, CompoundTag data, long now) {
        if (!data.contains(SealBreakAbility.UNTIL_TAG)) {
            return;
        }
        if (data.getLong(SealBreakAbility.UNTIL_TAG) <= now) {
            endSealBreak(player, data);
            return;
        }
        if (player.isAlive() && player.tickCount % SealBreakAbility.SWEEP_INTERVAL == 0) {
            sweep(player);
        }
        if (player.tickCount % FRENZY_PARTICLE_INTERVAL == 0 && player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.FLAME, player.getX(),
                    player.getY() + player.getBbHeight() * 0.7d, player.getZ(),
                    3, 0.4d, 0.5d, 0.4d, 0.01d);
        }
    }

    private static void sweep(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        float damage = SealBreakAbility.sweepDamage(ninjaData);
        List<LivingEntity> caught = level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(SealBreakAbility.SWEEP_RADIUS),
                target -> target != player && target.isAlive() && !target.isSpectator()
                        && !(target instanceof Player other && other.isCreative()));
        for (LivingEntity target : caught) {
            com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
            target.hurt(player.damageSources().magic(),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData, damage));
        }
        if (!caught.isEmpty()) {
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(),
                    player.getY() + 1.0d, player.getZ(), 1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
    }

    /**
     * The body is handed back the way it was found: six points of blood and a fifth of the vessel at
     * first, falling to three and ten with mastery.
     */
    private static void endSealBreak(Player player, CompoundTag data) {
        data.remove(SealBreakAbility.UNTIL_TAG);
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        SealVesselAbility.spendIntegrity(player, SealBreakAbility.integrityCost(ninjaData));
        player.displayClientMessage(Component.translatable("jutsu.seal_break.end")
                .withStyle(ChatFormatting.RED), true);
        player.hurt(player.damageSources().magic(), SealBreakAbility.backlash(ninjaData));
    }

    /**
     * The settled cloak: one point of vessel every five to twenty seconds by mastery, and two arms
     * of chakra that hit the closest bodies that are not on the caster's side. The arms choose their
     * own targets, which is what makes the form worth holding.
     */
    private static void keepPerfectCloak(Player player, INinjaData ninjaData, CompoundTag data,
                                         long now) {
        if (data.getLong(PerfectCloakAbility.UNTIL_TAG) <= now) {
            return;
        }
        float mastery = ninjaData == null ? 0.0f
                : Math.max(0.0f, Math.min(1.0f, Mastery.level(ninjaData, PerfectCloakAbility.ID)));
        int cloakDrainInterval = Math.max(1,
                Math.round(CLOAK_DRAIN_INTERVAL * (1.0f + 3.0f * mastery)));
        if (player.tickCount % cloakDrainInterval == 0) {
            SealVesselAbility.spendIntegrity(player, 1);
        }
        if (player.isAlive() && player.tickCount % PerfectCloakAbility.ARM_INTERVAL == 0) {
            strikeWithArms(player);
        }
    }

    private static void strikeWithArms(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        float mastery = ninjaData == null ? 0.0f : Mastery.level(ninjaData, com.sekwah.narutoaddon.abilities.NarutoAbilities.PERFECT_CLOAK.get());
        // Reduced base reach that grows with mastery: 3 blocks at the start, up to 5 when mastered.
        double radius = 3.0d + (5.0d - 3.0d) * mastery;
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(radius),
                target -> canStrike(player, target));
        near.sort(Comparator.comparingDouble(player::distanceToSqr));
        int strikes = Math.min(ARMS, near.size());
        for (int i = 0; i < strikes; i++) {
            LivingEntity target = near.get(i);
            com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
            target.hurt(player.damageSources().magic(),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(player,
                            PerfectCloakAbility.armDamage(target, mastery)));
            level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
            level.sendParticles(ParticleTypes.SOUL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    10, 0.3d, 0.4d, 0.3d, 0.02d);
        }
    }

    /** Chakra cloak: one tail strikes a nearby enemy. */
    private static void keepChakraCloakTail(Player player) {
        if (!ChakraCloakAbility.isActive(player) || !player.isAlive() || player.tickCount % 20 != 0) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData cloakData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        float cloakMastery = cloakData == null ? 0.0f : Mastery.level(cloakData, com.sekwah.narutoaddon.abilities.NarutoAbilities.TAILED_CLOAK.get());
        // Reduced base reach that grows with mastery: 2.5 blocks at the start, up to 4 when mastered.
        double cloakRadius = 2.5d + (4.0d - 2.5d) * cloakMastery;
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(cloakRadius),
                target -> Friends.isAggressor(player, target));
        if (near.isEmpty()) {
            return;
        }
        near.sort(Comparator.comparingDouble(player::distanceToSqr));
        LivingEntity target = near.get(0);
        // The plain cloak's tail is the weakest of the three arms and grows the least: the tailed
        // cloak and the perfect cloak are meant to be steps up from it.
        com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
        target.hurt(player.damageSources().magic(),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(player, 3.0f + 3.0f * cloakMastery));
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                1, 0.0d, 0.0d, 0.0d, 0.0d);
    }

    /** Anything going for the caster: their hunter, or whoever struck them moments ago. */
    private static boolean canStrike(Player caster, LivingEntity target) {
        return Friends.isAggressor(caster, target);
    }

    /**
     * Remembers every landed blow on a player, so the cloak arms know whom to answer. One recorder
     * serves both pairs of arms - the tail's sweep and the settled cloak's strike. Recording the
     * intent rather than the damage means a blocked hit still counts: they attacked all the same.
     */
    @SubscribeEvent
    public static void onPlayerHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (event.getEntity() instanceof Player victim) {
            Friends.rememberAttacker(victim, event.getSource().getEntity());
        }
    }

    /**
     * The gates of the branch are the vessel itself, and the abilities ask before every upkeep tick.
     * All that is left for this pass is a mark whose stance is no longer held - a death, a relog - so
     * the cloak is not left hanging on a body that is no longer wearing it.
     */
    private static void clearLostStances(Player player, INinjaData ninjaData, CompoundTag data, long now) {
        if (data.contains(DividedCloakAbility.UNTIL_TAG)
                && data.getLong(DividedCloakAbility.UNTIL_TAG) <= now
                && !ToggleState.isActive(ninjaData, DividedCloakAbility.ID)) {
            DividedCloakAbility.clear(player);
        }
        if (data.contains(PerfectCloakAbility.UNTIL_TAG)
                && data.getLong(PerfectCloakAbility.UNTIL_TAG) <= now
                && !ToggleState.isActive(ninjaData, PerfectCloakAbility.ID)) {
            PerfectCloakAbility.clear(player);
        }
        if (data.contains(TailedCloakAbility.UNTIL_TAG)
                && data.getLong(TailedCloakAbility.UNTIL_TAG) <= now
                && !ToggleState.isActive(ninjaData, TailedCloakAbility.ID)) {
            TailedCloakAbility.clear(player);
        }
    }

    /**
     * The frenzy does not know sides. The friends list refuses technique damage between allies as a
     * last line of defence, so while the seal is cracked it is told to stand down for this caster:
     * everything the caster throws lands on whoever it reaches, which is the price of the eight
     * seconds rather than a bug in them.
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        LivingEntity victim = event.getEntity();
        Entity src = event.getSource().getEntity();
        // The caster behind the blow, whether the hand was the caster's own or a copy's: a clone's
        // strikes carry the caster's gates and cloaks exactly as the caster's own do.
        Player caster = CloneModes.casterOf(src);
        if (src instanceof LivingEntity living && living != victim) {
            Friends.rememberAttacker(victim, caster != null ? caster : living);
        }
        if (caster == null || src == victim || caster == victim) {
            return;
        }
        if (SealBreakAbility.isActive(caster) && event.isCanceled()) {
            event.setCanceled(false);
        }
        INinjaData data = CloneModes.dataOf(src);
        int gates = data == null ? 0 : data.getGateCount();
        // Gate 7: muscle fibres ripped - any hit taken deals one extra point.
        if (gates >= 7) {
            event.setAmount(event.getAmount() + 1.0f);
        }
        if (!(src instanceof LivingEntity striker)) {
            return;
        }
        // Every cloak and the open gates hit hard enough to look like a blow: the mini-burst
        // lands on the body struck, so the power reads as one instead of a silent stat bump.
        // Only a direct hand blow qualifies - thorns, fire, arrows and reflections also credit the
        // caster, and treating those as punches threw away every mob that merely touched them.
        boolean handBlow = EightGatesAbility.isHandBlow(striker, event.getSource());
        if (handBlow && PerfectCloakAbility.isActive(caster)) {
            PerfectCloakAbility.onHit(striker, caster, victim);
        } else if (handBlow && TailedCloakAbility.isActive(caster)) {
            TailedCloakAbility.onHit(striker, caster, victim);
        }
        if (handBlow && gates > 0) {
            EightGatesAbility.onHit(striker, caster, victim, event.getSource());
        }
    }
}
