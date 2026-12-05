package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.events.SenriganThreatEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The Senrigan: the far eye, worn as a stance.
 *
 * <p>It gives the body nothing - no extra chakra, no armour, no aura worth writing home about - and
 * that is the point. What it opens is a viewpoint: with the eye held, the caster can send their
 * sight through any shadow clone of their own and look out of that clone's eyes for as long as the
 * stance lasts. The technique that actually moves the viewpoint is {@link SenriganSightAbility}.</p>
 *
 * <p>Because it is a viewpoint rather than a weapon, it is the cheap eye to hold: the price is paid
 * every tick, but a caster who is only watching does not need to spend anything else.</p>
 *
 * <p>While the stance is open the caster gains perfect night vision, and every creature within 32
 * blocks, growing to 48 with mastery, loses its invisibility - nothing hides from the far eye.</p>
 */
public class SenriganAbility extends AbstractDojutsuAbility {

    /** Pure sight, so the eye itself makes no noise. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "senrigan");

    /** Base chakra cost identifying the eye; live upkeep follows the shared mode curve. */
    private static final float CHAKRA_PER_TICK = 0.3f;

    /** Radius within which the far eye strips invisibility, before and after full mastery. */
    private static final double INVISIBILITY_RADIUS = 32.0d;
    private static final double INVISIBILITY_RADIUS_MAX = 48.0d;

    @Override
    protected ResourceLocation eyeId() {
        return ID;
    }

    @Override
    protected boolean enabled() {
        return NarutoConfig.senriganEnabled;
    }

    @Override
    protected String disabledKey() {
        return "jutsu.fail.senrigan.disabled";
    }

    @Override
    protected float chakraPerTick() {
        return CHAKRA_PER_TICK;
    }

    /** @return the eye's base per-tick price; live upkeep comes from the shared mode curve. */
    public static float chakraPerTick(INinjaData ninjaData) {
        return CHAKRA_PER_TICK;
    }

    @Override
    protected void aura(ServerLevel level, Player player, INinjaData ninjaData) {
        // A thin gold ring around the head, slow enough to read as attention rather than a buff.
        if (player.tickCount % 6 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, player.getX(),
                    player.getY() + player.getBbHeight() * 0.95d, player.getZ(),
                    1, 0.16d, 0.06d, 0.16d, 0.005d);
        }
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        super.performServer(player, ninjaData, ticksActive);
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (player.tickCount % 20 != 0) {
            return;
        }
        // A perfect eye does not need a torch: refresh well before the effect runs out.
        player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 240, 0, true, false, false));
        // Nothing hides from the far eye, not even a body nobody else can see.
        double radius = Mastery.scaled(ninjaData, this,
                (float) INVISIBILITY_RADIUS, (float) INVISIBILITY_RADIUS_MAX);
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(radius))) {
            if (other.hasEffect(MobEffects.INVISIBILITY)) {
                other.removeEffect(MobEffects.INVISIBILITY);
            }
        }
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        super.handleAbilityEnded(player, ninjaData, ticksActive);
        player.removeEffect(MobEffects.NIGHT_VISION);
        if (player instanceof ServerPlayer serverPlayer) {
            SenriganThreatEvents.clearFor(serverPlayer);
        }
    }

    /** @return whether the caster has the Senrigan open right now. */
    public static boolean isActive(INinjaData ninjaData) {
        return isEyeActive(ninjaData, ID);
    }

    /**
     * The combo the player actually presses for the eye. The settings menu is opened by holding the
     * last key of this same combo while the eye is already open, so it has to follow the layout.
     */
    public static long combo() {
        return com.sekwah.narutoaddon.abilities.ComboLayout.comboFor(ID, -1L);
    }
}