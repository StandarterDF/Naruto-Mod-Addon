package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility;
import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The consequences of the clan techniques that cannot live inside them: what a landed blow does to a
 * body made of bone, and how a mind that is elsewhere shares the harm done to the body it wears.
 *
 * <p>A technique knows how to start and how to stop; it does not know when somebody hits it. The
 * bloodline techniques here are all read from the hit that lands - the Camellia Dance sharpens a
 * blow that has already been swung, and a body worn by a transferred mind passes that same harm to
 * the caster's real body through {@link MindTransferManager}. Those two are decided here, on the
 * server; the abilities themselves stay self-contained.</p>
 *
 * <p>Everything that has to be undone eventually is also undone here: a hold that has to close when
 * the caster, the worn body or the mannequin dies, and every kind of leaving the world - logging out,
 * changing dimension, or coming back after a crash.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class ClanTechniqueEvents {

    private ClanTechniqueEvents() {
    }

    /**
     * Every blow is read here: a worn body passes the hit to the caster, and a bone blade adds its
     * own cut.
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        long now = victim.level().getGameTime();

        // The Camellia Dance: only a swing in the caster's own hand counts, not a thrown thing.
        // A clone swings with the caster's hands, so the dance reaches through it too.
        if (event.getSource().getEntity() instanceof net.minecraft.world.entity.LivingEntity attacker
                && event.getSource().getDirectEntity() == attacker
                && attacker != victim) {
            Player caster = CloneModes.casterOf(attacker);
            if (caster != null && caster.getPersistentData().getLong(CamelliaDanceAbility.UNTIL_TAG) > now) {
                cut(caster, attacker, victim, event);
            }
        }
    }

    /**
     * A bone blade's cut: a little more than the blow was worth, a quarter of the whole carried past
     * armour as a second, unblockable hit, and a wound that keeps bleeding. The extra cut grows with
     * mastery of the dance, so a practised Kaguya cuts far deeper than a fresh one.
     */
    private static void cut(Player caster, net.minecraft.world.entity.LivingEntity attacker,
                            LivingEntity victim, LivingHurtEvent event) {
        INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        float bonus = ninjaData == null
                ? CamelliaDanceAbility.BONUS_DAMAGE
                : CamelliaDanceAbility.bonusDamage(ninjaData);
        float total = event.getAmount() + bonus;
        event.setAmount(total);

        int bleedTicks = ninjaData == null
                ? CamelliaDanceAbility.BLEED_TICKS
                : CamelliaDanceAbility.bleedTicks(ninjaData);
        CompoundTag data = victim.getPersistentData();
        data.putLong(CamelliaDanceAbility.BLEED_TAG, victim.level().getGameTime() + bleedTicks);
        data.putUUID(CamelliaDanceAbility.BLEED_BY_TAG, caster.getUUID());
        // Vanilla has no bleed, so wither stands in for it: it drains the same way and reads as a wound.
        victim.addEffect(new MobEffectInstance(MobEffects.WITHER, bleedTicks,
                0, false, false));

        if (victim.level() instanceof ServerLevel level) {
            Vec3 at = victim.position().add(0.0d, victim.getBbHeight() * 0.6d, 0.0d);
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.2d, 0.2d, 0.2d, 0.05d);
        }

        // The second hit carries no entity, so it cannot come back through this hook and cut again.
        // The owner is still written onto the victim, so a kill it lands stays the caster's.
        com.sekwah.narutoaddon.util.KillCredit.credit(caster, victim);
        victim.hurt(attacker.damageSources().magic(),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData,
                        total * CamelliaDanceAbility.ARMOUR_BYPASS));
    }

    /** A caster, a worn body or a mannequin that dies closes the hold before anything is left stranded. */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (MindTransferManager.ejectOnDeath(event)) {
            return;
        }
        MindTransferManager.onDeath(event.getEntity());
    }

    /** A caster who leaves mid-technique brings the mind home with them. */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        MindTransferManager.abort(player);
    }

    /**
     * A hold left behind by a crash is closed when its player returns: the logout hook never ran in
     * that case, and both the invisible caster and the frozen body would otherwise survive a restart.
     */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        MindTransferManager.abort(player);
    }

    /** A mind cannot be worn across worlds: the hold closes and the caster is brought home. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        MindTransferManager.abort(player);
    }
}
