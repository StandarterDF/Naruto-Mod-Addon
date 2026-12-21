package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.TechniqueDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/**
 * The Asura path: the caster's arm opens and three seekers leave it.
 *
 * <p>There is no projectile entity and no timed strike: {@link #performServer} hands the caster
 * three ASURA_MISSILE items to keep in the inventory, and each one is thrown at a target by hand
 * ({@code item/AsuraMissileItem} spends it through {@link #fireOne}). The caster chooses when and
 * whom to strike; the end-rod flight is only a visual trail.</p>
 */
public class AsuraMissilesAbility extends Ability implements Ability.Cooldown {

    /** Three seekers leaving an arm are heard clearly. */
    @Override
    public int noiseRadius() {
        return 16;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "asura_missiles");

    /** What the volley costs, and how long the arm needs before it can fire another. */
    private static final float COST = 55.0f;
    private static final int COOLDOWN = 440;

    /** How far the seekers may look for a body. */
    private static final double RANGE = 24.0d;

    /** Unused: the old volley capped one seeker per body at this many (the dead {@link #targets}
     *  helper scaled it up to four at full mastery). The hand-thrown missiles replaced the volley. */
    private static final int MAX_TARGETS = 3;

    /** What one arrival takes out of the body it finds: this much at no mastery... */
    private static final float DAMAGE_BASE = 10.0f;

    /** ...plus this much per point of mastery, so 30 at full mastery. */
    private static final float DAMAGE_PER_MASTERY = 20.0f;

    /** Unused: the old staggered arrivals (5, 10 and 15 ticks after the cast); the hand-thrown
     *  missiles replaced the timed volley. */
    private static final int ARRIVAL_STAGGER = 5;

    /** How many motes are drawn along a seeker's flight. */
    private static final int TRAIL_POINTS = 10;

    /** Ticks before the caster's own regeneration resumes after paying for the volley. */
    private static final int CHAKRA_REGEN_DELAY = 20;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.rinneganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!RinneganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        // The missiles are a real spend on the eye: mid share to Rinnegan (55).
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "rinnegan"), 2.0f);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // Rework: the ability now hands the caster three missiles to keep in the inventory. Each one
        // is thrown at a target by hand, so the caster chooses when and whom to strike.
        net.minecraft.world.item.ItemStack missiles = new net.minecraft.world.item.ItemStack(com.sekwah.narutoaddon.item.NarutoItems.ASURA_MISSILE.get(), 3);
        if (!player.getInventory().add(missiles)) {
            player.drop(missiles, false);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 1.0f, 1.4f);
        level.sendParticles(ParticleTypes.END_ROD, player.getX(),
                player.getY() + player.getBbHeight() * 0.7d, player.getZ(),
                16, 0.3d, 0.3d, 0.3d, 0.08d);
    }

    /**
     * Unused helper: the hand-thrown missiles replaced the volley. It would have picked the nearest
     * living creatures the caster is not on the side of, closest first. Spectators and creative
     * players are skipped everywhere in the mod for the same reason: they are not part of the fight.
     */
    private List<LivingEntity> targets(Player caster, INinjaData ninjaData) {
        return caster.level().getEntitiesOfClass(LivingEntity.class,
                        caster.getBoundingBox().inflate(RANGE), entity -> canStrike(caster, entity))
                .stream()
                .filter(entity -> entity.distanceToSqr(caster) <= RANGE * RANGE)
                .sorted(Comparator.comparingDouble(entity -> entity.distanceToSqr(caster)))
                .limit(Mastery.scaledInt(ninjaData, this, MAX_TARGETS, 4))
                .toList();
    }

    private static boolean canStrike(Player caster, LivingEntity target) {
        if (target == caster || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !Friends.isOwnSide(caster, target);
    }

    /**
     * Fires a single seeker at the given target: the trail is drawn, then the body is struck.
     *
     * <p>This is the only place a seeker deals damage. The technique calls it once per chosen
     * target from its own volley, and {@code item/AsuraMissileItem} calls it when a thrown missile
     * is spent, so the item and the technique cannot drift apart again.</p>
     */
    public static void fireOne(ServerLevel level, Player caster, LivingEntity target) {
        if (caster.level() != level || target.level() != level || !target.isAlive()) {
            return;
        }
        // The same side check the volley uses: a seeker never strikes an ally of its caster.
        if (!canStrike(caster, target)) {
            return;
        }
        drawTrail(level, caster, target);
        TechniqueDamage.hurtAs(target, level.damageSources().indirectMagic(caster, caster),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(caster, damage(caster)), "asura_missiles");
        level.sendParticles(ParticleTypes.END_ROD, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                12, 0.25d, 0.25d, 0.25d, 0.02d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.7f, 1.7f);
    }

    /**
     * A shadow clone's seeker: the copy launches it from its own body, while damage scaling,
     * mastery and kill credit still belong to the caster. Used by the clone adaptive arts.
     */
    public static void fireFromClone(ServerLevel level, ShadowCloneEntity clone, Player owner,
                                     LivingEntity target) {
        if (clone == null || owner == null || clone.level() != level || target.level() != level
                || !clone.isAlive() || !target.isAlive() || target == clone) {
            return;
        }
        if (!canStrike(owner, target)) {
            return;
        }
        Vec3 start = new Vec3(clone.getX(),
                clone.getY() + clone.getBbHeight() * 0.7d, clone.getZ());
        drawTrail(level, start, target);
        com.sekwah.narutoaddon.util.KillCredit.creditHelper(clone, target);
        TechniqueDamage.hurtAs(target, level.damageSources().indirectMagic(clone, clone),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(owner, damage(owner)),
                "asura_missiles");
        level.sendParticles(ParticleTypes.END_ROD, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                12, 0.25d, 0.25d, 0.25d, 0.02d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.7f, 1.7f);
    }

    /** A seeker hits harder the better its caster knows the technique: 10 at no mastery, 30 at full. */
    private static float damage(Player caster) {
        float mastery = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .map(ninjaData -> Mastery.level(ninjaData, NarutoAbilities.ASURA_MISSILES.get()))
                .orElse(0.0f);
        return DAMAGE_BASE + DAMAGE_PER_MASTERY * mastery;
    }

    /** A line of end rods from the caster's hand to the body the seeker is about to reach. */
    private static void drawTrail(ServerLevel level, Player caster, LivingEntity target) {
        drawTrail(level, JutsuEffects.handPosition(caster), target);
    }

    private static void drawTrail(ServerLevel level, Vec3 start, LivingEntity target) {
        Vec3 end = target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d);
        Vec3 span = end.subtract(start);
        for (int i = 1; i <= TRAIL_POINTS; i++) {
            Vec3 at = start.add(span.scale(i / (double) (TRAIL_POINTS + 1)));
            level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z,
                    1, 0.01d, 0.01d, 0.01d, 0.0d);
        }
    }
}
