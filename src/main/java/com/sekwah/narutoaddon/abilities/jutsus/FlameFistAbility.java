package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.BlackFlameArts;
import com.sekwah.narutoaddon.abilities.ElementalPower;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.Nature;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.util.ElementalStates;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.ProtectionEnchantment;
import net.minecraft.world.phys.Vec3;

/**
 * The flame fist: fire worn over the hand rather than thrown as a flurry.
 *
 * <p>The stance leaves a short mark for the melee hook, because a technique cannot see a punch land.
 * Every blow sets its target alight, and a mob that strikes the caster is answered in kind. The tap
 * of the same combo sends Flame Wave instead; holding is only the switch that wears or drops the
 * stance, not a channel that has to be kept down.</p>
 */
public class FlameFistAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A small flame around the knuckles is heard only nearby. */
    @Override
    public int noiseRadius() {
        return 4;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "flame_fist");

    /** The mark the melee hook reads: kept a few ticks ahead while the fist is wrapped. */
    public static final String UNTIL_TAG = "narutomod:flame_fist_until";

    /** What opening the fist costs, and what holding it costs every tick. */
    private static final float OPEN_COST = 15.0f;
    private static final float UPKEEP = 0.1f;

    private static final int STAMINA_REGEN_DELAY = 10;

    /** How long a struck target, or a mob that struck the caster, stays alight. */
    public static final int BURN_SECONDS = 3;

    /** Burn at full mastery: 8 seconds against the base 3 (lerped in {@link #burnTicks}), so the stance grows without becoming a fire lock. */
    public static final int BURN_SECONDS_MAX = 8;

    /** Extra fire damage a blow carries, before the shared elemental multipliers. */
    private static final float BONUS_DAMAGE_MIN = 2.0f;
    private static final float BONUS_DAMAGE_MAX = 12.0f;

    /**
     * How far ahead the mark is kept. It only has to outlive the tick it was written on, but the
     * small grace lets a blow resolved a moment after the stance drops still carry fire.
     */
    private static final int MARK_GRACE = 5;

    /** The flame is only drawn every few ticks: enough to be seen, not enough to fog the screen. */
    private static final int PARTICLE_INTERVAL = 4;
    private static final int PARTICLE_COUNT = 3;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        boolean opening = !isUp(player);
        float cost = BlackFlameArts.cost(
                this.masteryCost(ninjaData, opening ? OPEN_COST + UPKEEP : UPKEEP), ninjaData);
        if (ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // A stance is mastered by the time it is held, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        player.getPersistentData().putLong(UNTIL_TAG, player.level().getGameTime() + MARK_GRACE);

        // The flame wrapping the caster keeps the cold off body and mind: powder snow never builds
        // up freezing (and its slow) while the fist is lit.
        if (player.getTicksFrozen() > 0 || player.isInPowderSnow || ElementalStates.isChilled(player)) {
            ElementalStates.warm(player);
        }

        if (player.level() instanceof ServerLevel level && player.tickCount % PARTICLE_INTERVAL == 0) {
            Vec3 hand = JutsuEffects.handPosition(player);
            boolean blackFlame = BlackFlameArts.isActive(ninjaData);
            level.sendParticles(blackFlame ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                    hand.x, hand.y, hand.z, PARTICLE_COUNT, 0.15d, 0.2d, 0.15d, 0.02d);
            if (blackFlame) {
                level.sendParticles(ParticleTypes.SQUID_INK, hand.x, hand.y, hand.z,
                        1, 0.1d, 0.15d, 0.1d, 0.0d);
            }
        }
    }

    /** One blow carrying the stance's fire. */
    public static void onMeleeHit(Player caster, LivingEntity victim) {
        INinjaData data = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (BlackFlameArts.isActive(data) && caster.level() instanceof ServerLevel level) {
            AmaterasuEvents.infuse(level, victim, caster, BlackFlameArts.burnTicks(data));
            double y = victim.getY() + victim.getBbHeight() * 0.6d;
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, victim.getX(), y, victim.getZ(),
                    10, 0.25d, 0.3d, 0.25d, 0.02d);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, victim.getX(), y, victim.getZ(),
                    5, 0.2d, 0.25d, 0.2d, 0.01d);
            return;
        }
        ElementalPower.applyStateEffects(victim, Nature.FIRE);
        setOnFire(victim, burnTicks(data));
    }

    /** The burn duration for the caster's current mastery, with the base duration at 0%. */
    public static int burnTicks(INinjaData ninjaData) {
        float mastery = ninjaData == null ? 0.0f
                : Mth.clamp(Mastery.level(ninjaData, NarutoAbilities.FLAME_FIST.get()), 0.0f, 1.0f);
        return Math.round(Mth.lerp(mastery, BURN_SECONDS * 20.0f, BURN_SECONDS_MAX * 20.0f));
    }

    /**
     * Extra fire damage a blow carries while the fist is wrapped, before the same multipliers every
     * other fire technique reads. It is added to the blow that is already landing rather than dealt
     * as a second hurt, so it cannot be eaten by the victim's invulnerability window.
     */
    public static float bonusDamage(Player caster, LivingEntity victim) {
        INinjaData data = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        float mastery = data == null ? 0.0f
                : Mth.clamp(Mastery.level(data, NarutoAbilities.FLAME_FIST.get()), 0.0f, 1.0f);
        float base = Mth.lerp(mastery, BONUS_DAMAGE_MIN, BONUS_DAMAGE_MAX);
        float factor = BlackFlameArts.isActive(data)
                ? ElementalPower.blackFlameFactor(caster, data, victim, Nature.FIRE)
                : ElementalPower.damageFactor(caster, victim, Nature.FIRE);
        return base * factor;
    }

    /** Applies the burn while preserving vanilla fire protection and longer burns. */
    private static void setOnFire(LivingEntity victim, int ticks) {
        int protectedTicks = ProtectionEnchantment.getFireAfterDampener(victim, ticks);
        if (victim.getRemainingFireTicks() < protectedTicks) {
            victim.setRemainingFireTicks(protectedTicks);
        }
    }

    /** @return whether the fist is wrapped right now, asked by the melee hook. */
    public static boolean isUp(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /** @return whether the stance is in the synced toggle set, for anything that asks the data. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    /** The stance is mastered by holding it, so the tick credit is paid from {@link #performServer}. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The flame is drawn from the server's particles.
    }

    /** Letting the fist go takes the melee mark with it. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        player.getPersistentData().remove(UNTIL_TAG);
    }
}
