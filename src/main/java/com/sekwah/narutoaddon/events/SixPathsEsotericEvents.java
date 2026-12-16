package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LimboAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.TechniqueDamage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The world side of the Six Paths: a shadow that only an eye can see.
 *
 * <p>The power is deliberately run from the tick rather than from the cast: a limbo shadow lives on
 * its own for three minutes ({@link LimboAbility#DURATION}) and keeps striking while the caster fights
 * elsewhere. Nothing here
 * scans the whole world - a shadow is found because it ticks.</p>
 *
 * @see LimboAbility
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class SixPathsEsotericEvents {

    /** How far a dojutsu can pick a limbo shadow out of the air. */
    private static final double LIMBO_SIGHT_RANGE = 48.0d;

    /** How long a dojutsu's sight of the shadow lasts before it has to be renewed. */
    private static final int LIMBO_GLOW_TICKS = 30;

    /** How often the sight of nearby eyes is checked. */
    private static final int LIMBO_GLOW_REFRESH = 10;

    /**
     * Whether the Six Paths mode is up on this caster right now.
     *
     * <p>The answer comes from the stance itself ({@link SixPathsModeAbility#isActive}), the same
     * gate the Truth-Seeking Orbs use, not from the ritual's opening stamp. That stamp only lasts a
     * minute, while the mode lives on its chakra upkeep for as long as the caster keeps paying, so
     * reading it made every esoteric art refuse a body that was plainly wearing the mode once the
     * minute was over.</p>
     *
     * @return whether the Six Paths mode is currently up on this caster.
     */
    public static boolean isSixPathsActive(Player player) {
        return player != null && SixPathsModeAbility.isActive(player);
    }

    /**
     * Keeps every limbo shadow honest.
     */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        if (entity instanceof ShadowCloneEntity clone && LimboAbility.isLimboShadow(clone)) {
            maintainLimbo(clone);
        }
    }

    /**
     * A limbo shadow is immortal: no blow, fall or effect may take it down before its three minutes
     * are up. The hurt and the death are both cancelled, and its health is restored.
     */
    @SubscribeEvent
    public static void onLimboHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (event.getEntity() instanceof ShadowCloneEntity clone && LimboAbility.isLimboShadow(clone)) {
            event.setCanceled(true);
            clone.setHealth(clone.getMaxHealth());
        }
    }

    @SubscribeEvent
    public static void onLimboDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (event.getEntity() instanceof ShadowCloneEntity clone && LimboAbility.isLimboShadow(clone)) {
            event.setCanceled(true);
            clone.setHealth(clone.getMaxHealth());
        }
    }

    /**
     * One tick of a limbo shadow: it stays unseen, it lets a dojutsu find it, and it hits whatever
     * stands beside it. When its time is up - or its caster is gone - it is taken off the field.
     */
    private static void maintainLimbo(ShadowCloneEntity shadow) {
        CompoundTag data = shadow.getPersistentData();
        long now = shadow.level().getGameTime();
        Player owner = ownerOf(shadow);
        if (owner == null || now >= data.getLong(LimboAbility.UNTIL_TAG)) {
            shadow.discard();
            return;
        }
        shadow.setInvisible(true);
        if (shadow.tickCount % LIMBO_GLOW_REFRESH == 0) {
            revealToDojutsu(shadow);
        }
        if (shadow.tickCount % LimboAbility.STRIKE_INTERVAL == 0) {
            strike(shadow, owner);
        }
    }

    /** @return the caster the shadow was made from, or null if that player is not here any more. */
    @Nullable
    private static Player ownerOf(ShadowCloneEntity shadow) {
        CompoundTag data = shadow.getPersistentData();
        if (!data.hasUUID(LimboAbility.OWNER_TAG) || !(shadow.level() instanceof ServerLevel level)) {
            return null;
        }
        UUID owner = data.getUUID(LimboAbility.OWNER_TAG);
        return level.getPlayerByUUID(owner);
    }

    /**
     * Marks the shadow for anyone close enough with an eye open.
     *
     * <p>Vanilla has one glow for the whole world, so the compromise is time rather than audience:
     * the outline is only refreshed while a Byakugan, Sharingan or Rinnegan is actually looking, and
     * fades a second and a half after the last of them looks away. Without any eye open the shadow
     * is simply not there.</p>
     */
    private static void revealToDojutsu(ShadowCloneEntity shadow) {
        if (!(shadow.level() instanceof ServerLevel level)) {
            return;
        }
        boolean watched = false;
        for (Player watcher : level.getEntitiesOfClass(Player.class,
                shadow.getBoundingBox().inflate(LIMBO_SIGHT_RANGE))) {
            if (!watcher.isAlive() || watcher.isSpectator()) {
                continue;
            }
            INinjaData data = watcher.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
            if (data == null) {
                continue;
            }
            if (ByakuganAbility.isActive(data) || SharinganAbility.isActive(data) || RinneganAbility.isActive(data)) {
                watched = true;
                break;
            }
        }
        if (watched) {
            shadow.addEffect(new MobEffectInstance(MobEffects.GLOWING, LIMBO_GLOW_TICKS, 0, false, false));
        }
    }

    /**
     * The shadow's blow: unseen, unblockable in every sense that matters, and aimed at the nearest
     * body that is not on the caster's side.
     */
    private static void strike(ShadowCloneEntity shadow, Player owner) {
        if (!(shadow.level() instanceof ServerLevel level)) {
            return;
        }
        LivingEntity victim = nearestVictim(level, shadow, owner);
        if (victim == null) {
            return;
        }
        com.sekwah.narutoaddon.util.KillCredit.credit(owner, victim);
        INinjaData ninjaData = owner.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        TechniqueDamage.hurtAs(victim, owner.damageSources().indirectMagic(shadow, owner),
                com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData,
                        LimboAbility.strikeDamage(ninjaData)), "limbo");
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, victim.getX(),
                victim.getY() + victim.getBbHeight() * 0.5d, victim.getZ(),
                10, 0.25d, 0.35d, 0.25d, 0.02d);
    }

    /** The closest body in reach that the caster would call an enemy. */
    @Nullable
    private static LivingEntity nearestVictim(ServerLevel level, ShadowCloneEntity shadow, Player owner) {
        double best = LimboAbility.STRIKE_RANGE * LimboAbility.STRIKE_RANGE;
        LivingEntity victim = null;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
                shadow.getBoundingBox().inflate(LimboAbility.STRIKE_RANGE))) {
            if (!isEnemyOf(owner, shadow, candidate)) {
                continue;
            }
            double distance = candidate.distanceToSqr(shadow);
            if (distance <= best) {
                best = distance;
                victim = candidate;
            }
        }
        return victim;
    }

    /** Anything alive that is neither the shadow, nor the caster's side, nor untouchable. */
    private static boolean isEnemyOf(Player owner, ShadowCloneEntity shadow, LivingEntity candidate) {
        if (candidate == shadow || !candidate.isAlive() || candidate.isSpectator()) {
            return false;
        }
        if (candidate instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        return !Friends.isOwnSide(owner, candidate);
    }
}
