package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KirinAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OrochimaruBodyAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.util.ElementalStates;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The consequences of the mode marks: the price the seals take, the charge the lightning mode carries,
 * and the upkeep of the stances that write a mark and walk away.
 *
 * <p>The mode techniques themselves only write what they are doing - the mark, the marker, the
 * modifiers - because a technique cannot see somebody else's healing or a blow that has not landed
 * yet. Those are consequences of a mark, and they live here: a body under a curse seal mends at a
 * rate that eases with the caster's mastery of that seal - half up to three quarters for the first
 * stage, a quarter up to half for the second - a charged body answers a touch with a shock, and
 * standing in water grounds the charge outright.</p>
 *
 * <p>The marks also have to be cleaned up. A stance that ends properly takes its own marks and
 * modifiers off in {@code handleAbilityEnded}, but a death, a relog or a mark that simply ran out
 * while the toggle set was being rebuilt can leave a stale one behind, so every player tick walks the
 * marks once and retires the ones that are past. The boons of the stances are given short durations
 * and refreshed by the techniques themselves, so this pass never needs to strip an effect it did not
 * hand out; it only removes the marks and the attribute modifiers it owns.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class ModeSealEvents {

    /** The mark that keeps the answer from firing on every hit of a flurry. */
    private static final String ZAP_READY_TAG = "narutomod:lightning_mode_zap";

    private ModeSealEvents() {
    }

    /**
     * The curse seal's price is paid where healing happens. The factor is asked of the ability and
     * eases with the caster's mastery of that seal: the first stage keeps between half and three
     * quarters of what it is given, the second between a quarter and half. Healing that is ground
     * down to nothing is dropped altogether rather than left as a zero-amount event.
     */
    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        long now = entity.level().getGameTime();
        CompoundTag data = entity.getPersistentData();
        // The seal's price eases with the caster's mastery of that seal, so the factor has to be
        // asked of the ability rather than read as a constant. Only players carry the marks and the
        // ninja data, which is also the only case that reaches here.
        INinjaData ninjaData = entity instanceof Player player
                ? player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null)
                : null;
        float factor;
        if (data.getLong(CurseSealTwoAbility.UNTIL_TAG) > now) {
            factor = CurseSealTwoAbility.healingFactor(ninjaData);
        } else if (data.getLong(CurseSealOneAbility.UNTIL_TAG) > now) {
            factor = CurseSealOneAbility.healingFactor(ninjaData);
        } else {
            return;
        }
        float healed = event.getAmount() * factor;
        if (healed <= 0.0f) {
            event.setCanceled(true);
            return;
        }
        event.setAmount(healed);
    }

    /**
     * A charged body is a bad thing to touch. Anybody who lands a melee blow on the caster takes a
     * shock of its own, once per mastery-scaled cooldown: the mark is set before the answer lands so
     * two casters of the mode cannot bounce the same charge back and forth forever.
     *
     * <p>A thrown weapon does not count - the answer reaches a body close enough to have touched the
     * caster, not an archer across the field.</p>
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player caster) || caster.level().isClientSide) {
            return;
        }
        if (!LightningModeAbility.isActive(caster)) {
            return;
        }
        CompoundTag data = caster.getPersistentData();
        long now = caster.level().getGameTime();
        if (data.getLong(ZAP_READY_TAG) > now) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == caster) {
            return;
        }
        if (event.getSource().getDirectEntity() != attacker) {
            return;
        }
        INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        double range = LightningModeAbility.zapRange(ninjaData);
        if (attacker.distanceToSqr(caster) > range * range) {
            return;
        }

        data.putLong(ZAP_READY_TAG, now + LightningModeAbility.zapCooldown(ninjaData));
        com.sekwah.narutoaddon.util.KillCredit.credit(caster, attacker);
        attacker.hurt(caster.damageSources().magic(),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData,
                        LightningModeAbility.zapDamage(ninjaData)));
        if (caster.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.6d, attacker.getZ(),
                    20, 0.3d, 0.4d, 0.3d, 0.1d);
            level.playSound(null, attacker, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.5f, 1.6f);
        }
    }

    /** The upkeep of the marks: the wet check and the stale ones. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();

        dropWetLightning(player, ninjaData);
        retireExpiredMarks(player, ninjaData, data, now);
    }

    /**
     * Water grounds the lightning mode. Rain, a river and the soaked state a water technique leaves
     * behind all count, and the mode is switched off the same way the caster would have switched it
     * off, so its mark, its speed and its toggle all come away together.
     */
    private static void dropWetLightning(Player player, INinjaData ninjaData) {
        if (!LightningModeAbility.isActive(player)) {
            return;
        }
        // A Kirin cast buys two seconds in which the storm feeds the charge instead of grounding it.
        // Rain is exactly the weather Kirin needs, so without this window the pair could never meet.
        if (player.level().getGameTime() <= player.getPersistentData().getLong(KirinAbility.STORM_GRACE_TAG)) {
            return;
        }
        if (!player.isInWaterOrRain() && !player.isInWater() && !ElementalStates.isWet(player)) {
            return;
        }
        Ability ability = NarutoAbilities.byId(LightningModeAbility.ID);
        if (ability == null) {
            // The technique is not registered in this instance: there is nothing to switch off, only
            // a mark to let go of.
            LightningModeAbility.removeModifiers(player);
            player.getPersistentData().remove(LightningModeAbility.UNTIL_TAG);
            return;
        }
        player.displayClientMessage(Component.translatable("jutsu.lightning_mode.wet")
                .withStyle(ChatFormatting.AQUA), true);
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    25, 0.5d, 0.7d, 0.5d, 0.05d);
        }
        ToggleState.deactivate(player, ninjaData, ability);
    }

    /**
     * Walks the mode marks and retires the ones whose stance is no longer in the toggle set. The
     * attribute modifiers are removed by the ids the techniques own, so nothing else is disturbed;
     * the boons themselves are never stripped here because they are only ever handed out for a
     * second at a time and have run out long before a mark can go stale.
     */
    private static void retireExpiredMarks(Player player, INinjaData ninjaData, CompoundTag data, long now) {
        retire(data, ninjaData, CurseSealOneAbility.UNTIL_TAG, CurseSealOneAbility.ID, now);
        retire(data, ninjaData, CurseSealTwoAbility.UNTIL_TAG, CurseSealTwoAbility.ID, now);
        if (retire(data, ninjaData, ChakraCloakAbility.UNTIL_TAG, ChakraCloakAbility.ID, now)) {
            ChakraCloakAbility.removeModifiers(player);
            player.removeEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED);
            player.removeEffect(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE);
            player.removeEffect(net.minecraft.world.effect.MobEffects.REGENERATION);
        }
        if (retire(data, ninjaData, TailedCloakAbility.UNTIL_TAG, TailedCloakAbility.ID, now)) {
            TailedCloakAbility.removeModifiers(player);
        }
        if (retire(data, ninjaData, LightningModeAbility.UNTIL_TAG, LightningModeAbility.ID, now)) {
            LightningModeAbility.removeModifiers(player);
            data.remove(ZAP_READY_TAG);
        }
        // The shell has no modifier of its own; the mark is the whole of it.
        if (data.contains(OrochimaruBodyAbility.SHELL_UNTIL_TAG)
                && data.getLong(OrochimaruBodyAbility.SHELL_UNTIL_TAG) <= now) {
            data.remove(OrochimaruBodyAbility.SHELL_UNTIL_TAG);
        }
    }

    /**
     * @return whether the mark was stale and has just been removed, which is the caller's signal to
     *         take the stance's modifiers with it.
     */
    private static boolean retire(CompoundTag data, INinjaData ninjaData, String tag, ResourceLocation abilityId,
                                  long now) {
        if (!data.contains(tag) || data.getLong(tag) > now) {
            return false;
        }
        if (ToggleState.isActive(ninjaData, abilityId)) {
            // The stance is still held; its own upkeep refreshed the mark a moment ago and this read
            // must have been taken between the two. Leave it alone.
            return false;
        }
        data.remove(tag);
        return true;
    }
}
