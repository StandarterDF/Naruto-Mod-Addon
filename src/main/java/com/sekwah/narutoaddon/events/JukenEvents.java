package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.JukenStanceAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.enemychakra.EnemyChakra;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Gentle Fist hooks: while a player has the Juken stance up, their melee hits carry the
 * anatomical-scale multiplier, an armor-piercing bonus and drain the target's chakra. Every swing
 * also throws a narrow crescent of chakra that carries the hand's own blow a few blocks further.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class JukenEvents {

    /** How far the chakra wave thrown by a strike reaches, in blocks, at zero mastery. Grows up to +3 blocks with mastery. */
    private static final double WAVE_RANGE = 5.0d;

    /** Half-angle of the wave's crescent, so the full fan is 30 degrees at zero mastery: a palm, not a wall. Grows up to +15 degrees with mastery. */
    private static final double WAVE_HALF_ANGLE_DEGREES = 15.0d;

    /** The body the hand itself struck this swing, so the wave does not bill it a second time. */
    private static final String HIT_TARGET = "narutoaddon:juken_hit_target";
    private static final String HIT_AT = "narutoaddon:juken_hit_at";

    /** The charge the hand's own blow was struck with; vanilla resets it right after the hit. */
    private static final String HIT_CHARGE = "narutoaddon:juken_hit_charge";

    /** How long after the hand's own blow the wave still counts as its carry, in ticks. */
    private static final long EXEMPT_WINDOW = 4L;

    /** Stamina one palm strike takes, before mastery makes the art cheaper. */
    private static final float STAMINA_PER_STRIKE = 8.0f;

    /** Ticks the stamina bar waits before it starts coming back after a strike. */
    private static final int STAMINA_REGEN_DELAY = 20;

    private JukenEvents() {
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getSource().getDirectEntity() instanceof LivingEntity striker) {
            LivingEntity target = event.getEntity();
            if (!CloneModes.isCasterStrike(striker, target)) {
                return;
            }
            Player caster = CloneModes.casterOf(striker);
            if (caster == null) {
                return;
            }
            // The gentle fist is a bare-handed art: a blade keeps its own rules.
            if (!striker.getMainHandItem().isEmpty()) {
                return;
            }
            if (target.isSpectator() || com.sekwah.narutoaddon.friends.Friends.isOwnSide(caster, target)) {
                return;
            }
            INinjaData data = CloneModes.dataOf(striker);
            if (data == null) {
                return;
            }
            boolean stanceActive = JukenStanceAbility.isActive(data);
            boolean cloneSelf = !stanceActive && striker instanceof ShadowCloneEntity
                    && ByakuganAbility.isActive(data)
                    && AbilityUnlocks.isUnlocked(data, JukenStanceAbility.ID);
            if (!stanceActive && !cloneSelf) {
                return;
            }
            // A wave's own blow runs through this same hook (so it inherits the gentle-fist
            // multipliers exactly once), but it is not the hand: it must not pay the hand's stamina
            // or leave the hand's marks. Those marks are what let the next wave skip the body the
            // hand just hit; written by a wave, they made every following wave skip the body the
            // previous wave had struck, and the stream passed through a mob without hurting it.
            if (!TravellingArcEntity.isWaveBlow()) {
                // The palm's stamina and chakra are paid on every swing in tryClonePalmWave (the
                // clone's own swing hook), exactly as the caster pays in onLivingTick.
                // Remember the body for a few ticks: the wave thrown by the same swing carries this
                // blow outward, and the body already at arm's length must not be struck twice. The
                // charge is taken now because Player#attack resets the ticker before the wave spawns.
                striker.getPersistentData().putInt(HIT_TARGET, target.getId());
                striker.getPersistentData().putLong(HIT_AT, striker.level().getGameTime());
                striker.getPersistentData().putFloat(HIT_CHARGE,
                        striker instanceof Player player ? player.getAttackStrengthScale(0.5f) : 1.0f);
            }
            event.setAmount(event.getAmount() * AnatomicalScaleEvents.damageMultiplier(caster, target));
            // Mastery of the stance adds on top of the anatomical knowledge: a palm that has been
            // practised lands harder than the first one ever thrown, and the wave sent by the same
            // swing inherits it exactly once - the wave's own hit runs through this same handler.
            event.setAmount(event.getAmount() * (1.0f + ByakuganAbility.MASTERY_DAMAGE_BONUS
                    * Mastery.level(data, NarutoAbilities.JUKEN_STANCE.get())));
            event.setAmount(event.getAmount() + target.getArmorValue() * 0.15f);
            // The inner pool is a Byakugan reading: only a caster who has bought the node can
            // reach it. The debuffs the pool hands out are not gated - they are what a drained
            // body suffers, whoever follows the drain up.
            if (EnemyChakra.canReach(data)) {
                EnemyChakra.drain(target, 6.0f);
            }
            if (striker.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.END_ROD, target.getX(),
                        target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                        4, 0.1d, 0.1d, 0.1d, 0.05d);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        // The server sees every swing - at a body or at empty air - as exactly one tick with
        // swingTime == 1, so this is the one place both kinds of strike pass through.
        if (player.swingTime != 1) {
            return;
        }
        // The gentle fist is a bare-handed art: a blade keeps its own rules.
        if (!player.getMainHandItem().isEmpty()) {
            return;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }
        if (!(JukenStanceAbility.isActive(data) && ByakuganAbility.isActive(data))) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        // Every swing costs stamina, whether it lands on a body or on empty air. The gentle fist is
        // chakra spent through the palms: without a price the stance was a free permanent buff.
        // Mastery makes the art cheaper, as it does for every other priced technique.
        float cost = Mastery.cost(data, NarutoAbilities.byId(JukenStanceAbility.ID), STAMINA_PER_STRIKE);
        if (data.getStamina() < cost) {
            // Too spent to push chakra through the hands: the palm still swings, but the wave that
            // carries it does not leave the arm. No message, or a fast attacker would be spammed.
            return;
        }
        data.useStamina(cost, STAMINA_REGEN_DELAY);
        float chakraCost = Mastery.cost(data, NarutoAbilities.byId(JukenStanceAbility.ID), JukenStanceAbility.STRIKE_CHAKRA);
        if (data.getChakra() < chakraCost) {
            // No chakra to push through the palm: the swing happens, the wave does not leave the arm.
            return;
        }
        data.useChakra(chakraCost, STAMINA_REGEN_DELAY);
        long hitAt = player.getPersistentData().getLong(HIT_AT);
        boolean carriesHandBlow = hitAt != 0L && level.getGameTime() - hitAt <= EXEMPT_WINDOW;
        // The wave carries the blow the hand would have landed: the same attack value, scaled by
        // the same charge the vanilla strike uses (0.2 + strength^2 * 0.8). A hand hit resets the
        // charge ticker, so its own value is taken from the strike itself. The Juken multipliers
        // are not added here - the wave's hit runs through the same LivingHurtEvent handler as a
        // punch, so it inherits them exactly once.
        float charge = carriesHandBlow
                ? player.getPersistentData().getFloat(HIT_CHARGE)
                : player.getAttackStrengthScale(0.5f);
        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE)
                * (0.2f + charge * charge * 0.8f);
        // A crescent that leaves the hand and crosses the ground in front of the caster: the same
        // flight the vacuum blade and the grass cut use, so the wave is a body moving through the
        // world rather than a fan of motes that hangs in the air.
        float mastery = Mastery.level(data, NarutoAbilities.JUKEN_STANCE.get());
        double range = WAVE_RANGE + 3.0d * mastery;                       // 5 -> 8 blocks
        double halfAngle = WAVE_HALF_ANGLE_DEGREES + 15.0d * mastery;     // 15 -> 30 degrees each side
        TravellingArcEntity wave = new TravellingArcEntity(level, player, range,
                Math.cos(Math.toRadians(halfAngle)), damage,
                TravellingArcEntity.KIND_JUKEN, false, 0, 0.0f);
        if (carriesHandBlow) {
            wave.setExemptEntity(player.getPersistentData().getInt(HIT_TARGET));
        }
        level.addFreshEntity(wave);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.4f, 1.2f);
    }

    /**
     * A bare-handed copy with the Byakugan open fights with the Gentle Fist on its own: either the
     * caster's Juken stance is up, or the caster has learned the stance node while the eye is open.
     * A weapon in the main hand turns the art off, exactly as it does for the caster.
     */
    public static boolean isCloneGentleFist(ShadowCloneEntity clone) {
        if (clone == null || !clone.getMainHandItem().isEmpty()) {
            return false;
        }
        INinjaData data = CloneModes.dataOf(clone);
        return data != null && ByakuganAbility.isActive(data)
                && (JukenStanceAbility.isActive(data)
                || AbilityUnlocks.isUnlocked(data, JukenStanceAbility.ID));
    }

    /** How far this copy's Gentle Fist wave travels, from 5 blocks at zero mastery to 8. */
    public static double cloneWaveRange(ShadowCloneEntity clone) {
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null) {
            return 0.0d;
        }
        float mastery = Mastery.level(data, NarutoAbilities.JUKEN_STANCE.get());
        return WAVE_RANGE + 3.0d * mastery;
    }

    /** Whether the copy has both pools to pay for one palm wave right now. */
    public static boolean canCloneCastPalmWave(ShadowCloneEntity clone) {
        if (!isCloneGentleFist(clone)) {
            return false;
        }
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null) {
            return false;
        }
        float staminaCost = Mastery.cost(data, NarutoAbilities.JUKEN_STANCE.get(), STAMINA_PER_STRIKE);
        float chakraCost = Mastery.cost(data, NarutoAbilities.JUKEN_STANCE.get(),
                JukenStanceAbility.STRIKE_CHAKRA);
        return clone.getCloneStamina() >= staminaCost && clone.getCloneChakra() >= chakraCost;
    }

    /**
     * One Gentle Fist swing by a copy: pays the same stamina and chakra a caster pays in
     * {@link #onLivingTick} and throws the same crescent of palm chakra. Called by the clone melee
     * goal for both a close swing (where {@code exemptTargetId} is the body the hand struck, so it
     * is not billed twice) and a ranged palm wave ({@code -1}).
     *
     * @return whether the wave was paid for and spawned
     */
    public static boolean tryClonePalmWave(ShadowCloneEntity clone, int exemptTargetId) {
        if (clone == null || clone.level().isClientSide || clone.isMeditating()) {
            return false;
        }
        if (!(clone.level() instanceof ServerLevel level)) {
            return false;
        }
        if (!isCloneGentleFist(clone)) {
            return false;
        }
        INinjaData data = CloneModes.dataOf(clone);
        if (data == null) {
            return false;
        }
        float staminaCost = Mastery.cost(data, NarutoAbilities.JUKEN_STANCE.get(), STAMINA_PER_STRIKE);
        float chakraCost = Mastery.cost(data, NarutoAbilities.JUKEN_STANCE.get(),
                JukenStanceAbility.STRIKE_CHAKRA);
        if (clone.getCloneStamina() < staminaCost || clone.getCloneChakra() < chakraCost) {
            return false;
        }
        clone.useCloneStamina(staminaCost);
        clone.useCloneChakra(chakraCost);

        float mastery = Mastery.level(data, NarutoAbilities.JUKEN_STANCE.get());
        double range = WAVE_RANGE + 3.0d * mastery;
        double halfAngle = WAVE_HALF_ANGLE_DEGREES + 15.0d * mastery;
        float damage = (float) clone.getAttributeValue(Attributes.ATTACK_DAMAGE);
        TravellingArcEntity wave = new TravellingArcEntity(level, clone, range,
                Math.cos(Math.toRadians(halfAngle)), damage,
                TravellingArcEntity.KIND_JUKEN, false, 0, 0.0f);
        if (exemptTargetId >= 0) {
            wave.setExemptEntity(exemptTargetId);
        }
        level.addFreshEntity(wave);
        level.playSound(null, clone.getX(), clone.getY(), clone.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.4f, 1.2f);
        WorkerTrace.event(clone, "GENTLE_FIST_WAVE",
                "technique=juken_palm_wave range=" + String.format(java.util.Locale.ROOT, "%.1f", range)
                        + " damage=" + String.format(java.util.Locale.ROOT, "%.1f", damage)
                        + " exemptTarget=" + exemptTargetId);
        return true;
    }
}
