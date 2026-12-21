package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Pays the caster for kills their helpers made.
 *
 * <p>Vanilla only drops experience when the killing blow came from a player, or from a pet, which
 * carries its owner's name. A mob finished by a shadow clone, or by a creature fighting under a
 * genjutsu, is therefore worth nothing at all - the fight was still won for the caster, but the
 * experience never appears. This hands that experience straight to the caster instead.</p>
 *
 * <p>Only the case vanilla skips is handled: when a player is on the kill credit, vanilla already
 * dropped the orbs (even if a clone or a puppet landed the last hit inside the credit window), and
 * paying again here would double the reward.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class KillCreditEvents {

    private KillCreditEvents() {
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(victim.level() instanceof ServerLevel level)) {
            return;
        }
        // Killing players is not worth experience in vanilla either.
        if (victim instanceof Player) {
            return;
        }
        // A player on the credit does not always mean the player landed the killing blow: a clone's
        // arrow or technique can be the last hit while an earlier player hit is still fresh. Resolve
        // the actual helper first, then fall back to the ordinary helper credit.
        LivingEntity credit = victim.getKillCredit();
        Player owner = resolveHelperOwner(victim, credit);
        if (owner == null || owner == victim) {
            return;
        }
        if (victim.wasExperienceConsumed() || !victim.shouldDropExperience()) {
            return;
        }
        if (!level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            return;
        }
        // Through the event so other mods can see and adjust the reward, exactly as for a player
        // kill; the result is handed over directly rather than dropped as orbs, because the caster
        // is usually nowhere near a clone's kill.
        int reward = ForgeEventFactory.getExperienceDrop(victim, owner, victim.getExperienceReward());
        // Stop vanilla from also dropping orbs at the body: helper hits (and clearing the player
        // credit) can leave lastHurtByPlayerTime above zero, which made vanilla pay a second time
        // as pickup orbs on the ground instead of the direct reward above.
        victim.skipDropExperience();
        if (reward > 0) {
            owner.giveExperiencePoints(reward);
        }
    }

    /**
     * Pays Chibaku Tensei's kills straight to the caster instead of leaving the orbs where the ball
     * killed them.
     *
     * <p>The technique grinds its catch down eight to twenty-six blocks up in the air, and the
     * caster is usually on the ground below - or has already walked off by the time the ball drops.
     * Vanilla does credit those kills and does drop the orbs, but they land under a mountain of
     * rock, far out of the pickup range, so in practice the caster often sees no experience at all
     * for a battlefield they cleared. The reward is unchanged; only the delivery is made direct,
     * exactly as for a clone's kill.</p>
     */
    @SubscribeEvent
    public static void onExperienceDrop(LivingExperienceDropEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        Player caster = event.getAttackingPlayer();
        if (caster == null) {
            return;
        }
        DamageSource source = victim.getLastDamageSource();
        if (source == null || !source.is(NarutoDamageTypes.CHIBAKU_TENSEI)) {
            return;
        }
        int reward = event.getDroppedExperience();
        if (reward <= 0) {
            return;
        }
        event.setDroppedExperience(0);
        caster.giveExperiencePoints(reward);
    }

    /**
     * Finds the caster whose helper (a shadow clone, a clone's projectile, an Amaterasu lit by a
     * clone, or a genjutsu puppet) landed the killing blow.
     */
    private static Player resolveHelperOwner(LivingEntity victim, LivingEntity credit) {
        Player direct = resolveCaster(credit);
        if (direct != null) {
            return direct;
        }
        // The last attacker can be a helper even when stale player credit is still on the victim:
        // being hit by a mob does not overwrite lastHurtByPlayer, only lastHurtByMob.
        LivingEntity lastAttacker = victim.getLastHurtByMob();
        if (lastAttacker != null && lastAttacker != credit) {
            Player helperOwner = resolveCaster(lastAttacker);
            if (helperOwner != null) {
                return helperOwner;
            }
        }
        DamageSource source = victim.getLastDamageSource();
        if (source != null) {
            Player sourceOwner = resolveCaster(helperEntityFrom(source));
            if (sourceOwner != null) {
                return sourceOwner;
            }
            if (source.is(NarutoDamageTypes.AMATERASU)) {
                Player tagged = amaterasuHelperOwner(victim);
                if (tagged != null) {
                    return tagged;
                }
            }
        }
        return null;
    }

    /** A clone itself, or a projectile/puppet that belongs to a clone or genjutsu caster. */
    private static LivingEntity helperEntityFrom(DamageSource source) {
        Entity[] entities = {source.getEntity(), source.getDirectEntity()};
        for (Entity entity : entities) {
            if (entity == null) {
                continue;
            }
            if (entity instanceof ShadowCloneEntity clone) {
                return clone;
            }
            if (entity instanceof Projectile projectile) {
                Entity owner = projectile.getOwner();
                if (owner instanceof ShadowCloneEntity clone) {
                    return clone;
                }
                if (owner instanceof Mob mob && GenjutsuEvents.getCaster(mob) != null) {
                    return mob;
                }
            }
            if (entity instanceof Mob mob && GenjutsuEvents.getCaster(mob) != null) {
                return mob;
            }
        }
        return null;
    }

    /** The caster a clone recorded when it lit the black flame for direct kill pay. */
    private static Player amaterasuHelperOwner(LivingEntity victim) {
        CompoundTag data = victim.getPersistentData();
        if (!data.contains(AmaterasuEvents.HELPER_OWNER_TAG)) {
            return null;
        }
        if (!(victim.level() instanceof ServerLevel level) || level.getServer() == null) {
            return null;
        }
        try {
            UUID id = UUID.fromString(data.getString(AmaterasuEvents.HELPER_OWNER_TAG));
            return level.getServer().getPlayerList().getPlayer(id);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * @return the player a helper fights for, or null when the credit is not a helper of anybody.
     */
    private static Player resolveCaster(LivingEntity credit) {
        if (credit instanceof ShadowCloneEntity clone) {
            return clone.getOwner();
        }
        if (credit instanceof Mob mob) {
            // A puppet under an illusion fights on the caster's behalf, not its own.
            return GenjutsuEvents.getCaster(mob);
        }
        return null;
    }
}
