package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.abilities.ModeFlight;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps the Tenseigan's chakra mode honest: flight, strength, damage reduction and walking on
 * water and lava are reasserted while the eye is open.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class TenseiganEvents {

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        if (!TenseiganAbility.isActive(ninjaData)) {
            return;
        }
        // The halo regrows one orb every 75 ticks (3.75 s) at zero mastery and every 50 ticks
        // (2.5 s) at full mastery: fast enough to keep shooting without making a charged shot free.
        if (player.tickCount % TenseiganAbility.orbRegenTicks(ninjaData) == 0
                && TenseiganAbility.orbs(ninjaData) < TenseiganAbility.MAX_ORBS) {
            TenseiganAbility.setOrbs(ninjaData, TenseiganAbility.orbs(ninjaData) + 1);
        }
        // Water and lava walking: keep the caster on the surface every tick.
        BlockState below = player.level().getBlockState(player.blockPosition().below());
        if (below.is(Blocks.WATER) || below.is(Blocks.LAVA)) {
            Vec3 d = player.getDeltaMovement();
            player.setDeltaMovement(d.x, 0.0d, d.z);
            player.fallDistance = 0.0f;
        }
        // Flight: keep the wings lent while the mode is up, through the shared ledger so closing the
        // eye cannot strip wings another stance is still holding (or hand back stale ones).
        ModeFlight.lend(player, "tenseigan");
        // Strength and the rest of the mode, refreshed on a slower beat. Canon's Tenseigan Chakra
        // Mode is both strong and fast, so the mode also lends Speed I; a cloak or another mode with
        // a higher amplifier simply keeps its own. Kept short on purpose: a longer effect outlived
        // the eye for several seconds and read as a leftover buff after closing it.
        if (player.tickCount % 10 == 0) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 30, 0, false, false, false));
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        if (!TenseiganAbility.isActive(ninjaData)
                && !OtsutsukiWillAbility.isActive(ninjaData)) {
            return;
        }
        float factor = 1.0f;
        if (TenseiganAbility.isActive(ninjaData)) {
            factor *= 0.75f;
        }
        // The will is worn on top of the eye: its own refusal stacks with the eye's, which is what
        // makes the form feel like a god's body rather than a second Strength effect.
        if (OtsutsukiWillAbility.isActive(ninjaData)) {
            factor *= OtsutsukiWillAbility.incomingDamageFactor(ninjaData);
        }
        event.setAmount(event.getAmount() * factor);
    }

    /**
     * The eye is the only thing that lent the wings. On a normal death {@code PlayerEvents} already
     * clears the shared ledger; this only makes sure a spent eye is not left marked as flying on the
     * next body before any stance has had a chance to re-lend.
     */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (!event.isWasDeath()) {
            return;
        }
        Player player = event.getEntity();
        ModeFlight.withdraw(player, "tenseigan");
    }
}