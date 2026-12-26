package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.BlackFlameArts;
import com.sekwah.narutoaddon.abilities.jutsus.BleedingBladeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ElementalEdgeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.FlameFistAbility;
import com.sekwah.narutoaddon.abilities.jutsus.HiramekareiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.WaterHandAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.ProtectionEnchantment;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What the kenjutsu and hand stances do to a blow that is already landing.
 *
 * <p>Four of the sword stances are nothing but a claim about the next hit: the hammer is heavier, the
 * edge leaves a wound open, the element rides the steel, the water hand pushes what it touches. The
 * flame fist adds fire to a landed blow and answers a mob that strikes its wearer. None of that can
 * be done from the technique, because a technique is not told when a blow connects - the caster's
 * own hits resolve in the damage pipeline and nowhere else. So the stances write a mark while they
 * are up, and this class reads the mark at the one moment it means something.</p>
 *
 * <p>Every branch is a no-op when the mark has run out, so the common case - a player swinging a
 * sword with no stance up - costs the comparisons and nothing else. A travelling wave's own blow is
 * excluded because it already carries the elemental effect exactly once.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class KenjutsuStanceEvents {

    private KenjutsuStanceEvents() {
    }

    /**
     * A melee blow from a caster holding a stance: the weight of the hammer, the wound of the
     * bleeding blade, the element on the edge, the push of water and the fire of the flame fist.
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        // Only a blow the caster threw with their own hand: a projectile or a technique of theirs is
        // not a sword stroke, and the stances all speak about the blade.
        if (!(event.getSource().getDirectEntity() instanceof Player caster)
                || event.getSource().getEntity() != caster) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim == caster || TravellingArcEntity.isWaveBlow()) {
            return;
        }

        if (HiramekareiAbility.isUp(caster)) {
            event.setAmount(event.getAmount() * HiramekareiAbility.DAMAGE_FACTOR);
            if (caster.isShiftKeyDown()) {
                HiramekareiAbility.crushUnderfoot(caster, victim);
            }
        }
        if (BleedingBladeAbility.isUp(caster)) {
            BleedingBladeAbility.onMeleeHit(caster, victim);
        }
        if (ElementalEdgeAbility.isUp(caster)) {
            ElementalEdgeAbility.onMeleeHit(caster, victim);
        }
        if (WaterHandAbility.isUp(caster)) {
            WaterHandAbility.onMeleeHit(caster, victim);
            if (!Friends.isOwnSide(caster, victim) && WaterHandAbility.isNetherMob(victim)) {
                event.setAmount(event.getAmount() * 1.25f);
            }
        }
        if (FlameFistAbility.isUp(caster)) {
            // The fire is added to the blow that is already landing, before the stance ignites the
            // target, so the stance's own flame is not counted as a pre-existing burn bonus.
            event.setAmount(event.getAmount() + FlameFistAbility.bonusDamage(caster, victim));
            FlameFistAbility.onMeleeHit(caster, victim);
        }
    }

    /** A mob that strikes a flame-fist wearer is set alight in answer. */
    @SubscribeEvent
    public static void onCasterHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (!(event.getEntity() instanceof Player caster) || !FlameFistAbility.isUp(caster)) {
            return;
        }
        if (event.getSource().getDirectEntity() instanceof Mob attacker
                && !Friends.isOwnSide(caster, attacker)) {
            INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                    .resolve().orElse(null);
            if (BlackFlameArts.isActive(ninjaData) && caster.level() instanceof ServerLevel level) {
                AmaterasuEvents.infuse(level, attacker, caster, BlackFlameArts.burnTicks(ninjaData));
                double y = attacker.getY() + attacker.getBbHeight() * 0.6d;
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, attacker.getX(), y, attacker.getZ(),
                        10, 0.25d, 0.3d, 0.25d, 0.02d);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, attacker.getX(), y, attacker.getZ(),
                        5, 0.2d, 0.25d, 0.2d, 0.01d);
                return;
            }
            int burnTicks = ProtectionEnchantment.getFireAfterDampener(attacker,
                    FlameFistAbility.burnTicks(ninjaData));
            if (attacker.getRemainingFireTicks() < burnTicks) {
                attacker.setRemainingFireTicks(burnTicks);
            }
        }
    }
}
