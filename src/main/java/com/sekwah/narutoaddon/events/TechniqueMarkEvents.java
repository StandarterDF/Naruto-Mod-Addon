package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.events.GenjutsuEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The timed marks the newer techniques leave on bodies.
 *
 * <p>Several techniques need to say "this body is affected until tick N" rather than hold a
 * reference to it: a severed tenketsu, a suggestion that has to survive a relog, a sleeping mob that
 * has to be woken by the first hit. The marks live in the entity's persistent data - the same place
 * the soft fist and the genjutsu already keep theirs - and the effects they imply are enforced here,
 * on the server, for as long as the mark is in the future.</p>
 *
 * <p>Everything in this class is a consequence of a mark, never a cast: the techniques themselves
 * stay self-contained and only write the mark.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class TechniqueMarkEvents {

    /** A mind that was talked around by the Sharingan will not pick the caster back up. */
    private static final String SUGGESTION = "narutomod:suggestion_until";
    private static final String SUGGESTION_SOURCE = "narutomod:suggestion_source";

    /** A body put to sleep by the Nemu palm, and the mark that says when it wakes on its own. */
    private static final String SLEEP = "narutomod:nemuri_until";

    /** An entity frozen by the stasis. */
    private static final String STASIS = "narutomod:stasis_until";

    /** A mind held by the moon's illusion. */
    private static final String TSUKUYOMI = "narutomod:tsukuyomi_until";

    /** The silent kill stance: quiet feet and a harder blow from behind. */
    private static final String SILENT_KILL = "narutomod:silent_kill_until";

    /** The drunken fist: an unreadable sway that dodges and misses in equal measure. */
    private static final String DRUNKEN_FIST = "narutomod:drunken_fist_until";

    /** The last technique still sitting in the caster's hand. */
    private static final String RESIDUAL_FORCE = "narutomod:residual_force_until";

    private TechniqueMarkEvents() {
    }

    /** Marks wear off; sleeping bodies get their mind back when the mark does. */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        long now = entity.level().getGameTime();
        CompoundTag data = entity.getPersistentData();

        if (data.contains(SLEEP)) {
            if (now >= data.getLong(SLEEP)) {
                wake(entity);
            }
        }

        // The moon's illusion lets go of the mind the same way sleep does.
        if (data.contains(TSUKUYOMI) && now >= data.getLong(TSUKUYOMI)) {
            data.remove(TSUKUYOMI);
            if (entity instanceof Mob mob) {
                mob.setNoAi(false);
            }
        }


        // Frozen bodies keep still until the seam closes; the non-living ones (arrows, charges,
        // falling blocks) are handled on the level tick, because this event only sees living bodies.
        if (data.contains(STASIS) && now >= data.getLong(STASIS)) {
            data.remove(STASIS);
            restoreGravity(entity, data);
        }
    }

    /**
     * A mind held by the moon cannot knit a body back together.
     *
     * <p>The ban is on the heal itself rather than on one source: natural regeneration, the
     * Regeneration effect, a golden apple, a healing technique feeding its caster - everything that goes
     * through {@code LivingEntity#heal} is refused while the Tsukuyomi mark still runs. A direct
     * {@code setHealth} (a respawn, a command) is not a heal and is left alone, because the point is
     * to stop the victim recovering in the fight, not to make them unkillable-and-unrescuable.</p>
     */
    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (data.contains(TSUKUYOMI) && data.getLong(TSUKUYOMI) > entity.level().getGameTime()) {
            event.setCanceled(true);
        }
    }

    /** Sleep lasts only until the first hit lands. */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        // A mind held by an illusion cannot wound the one who cast it, not even through a technique.
        if (victim instanceof Player casterPlayer) {
            boolean activeVictim = false;
            for (Player p : casterPlayer.level().players()) {
                if (GenjutsuEvents.isUnderGenjutsu(p)) {
                    java.util.UUID c = GenjutsuEvents.getCasterUUID(p);
                    if (c != null && c.equals(casterPlayer.getUUID())) {
                        activeVictim = true;
                        break;
                    }
                }
            }
            if (activeVictim) {
                net.minecraft.world.entity.Entity src = event.getSource().getEntity();
                if (src instanceof Player attacker && GenjutsuEvents.isUnderGenjutsu(attacker)) {
                    java.util.UUID casterId = GenjutsuEvents.getCasterUUID(attacker);
                    if (casterId != null && casterId.equals(casterPlayer.getUUID())) {
                        event.setCanceled(true);
                        return;
                    }
                }
                if (src == null) {
                    java.util.Set<String> env = java.util.Set.of("fall", "lava", "inFire", "onFire", "drown",
                            "starve", "cactus", "sweetBerryBush", "wither", "freeze", "hotFloor", "inWall",
                            "cramming", "flyIntoWall", "outOfWorld", "generic", "genericKill", "sting");
                    if (!env.contains(event.getSource().getMsgId())) {
                        event.setCanceled(true);
                        return;
                    }
                }
            }
        }
        if (!victim.level().isClientSide && victim.getPersistentData().contains(SLEEP)) {
            wake(victim);
        }
        // The drunken sway: one blow in four goes past the caster, roughly one in seven of the
        // caster's own blows lands nowhere. Rolled before anything else so the rest of the pipeline sees a clean
        // hit or none at all.
        long now = victim.level().getGameTime();
        if (victim instanceof Player swaying
                && swaying.getPersistentData().getLong(DRUNKEN_FIST) > now
                && swaying.getRandom().nextFloat() < 0.25f) {
            event.setCanceled(true);
            return;
        }
        if (event.getSource().getEntity() instanceof Player swinger
                && swinger.getPersistentData().getLong(DRUNKEN_FIST) > now
                && swinger.getRandom().nextFloat() < 0.15f) {
            event.setCanceled(true);
            return;
        }
        // Silent kill: a blow from behind while the stance is held lands half again as hard.
        if (event.getSource().getEntity() instanceof Player assassin
                && assassin.getPersistentData().getLong(SILENT_KILL) > now
                && isBehind(victim, assassin)) {
            event.setAmount(event.getAmount() * 1.5f);
        }
        // Residual force: the weight of the last technique is still in the hand.
        if (event.getSource().getEntity() instanceof Player caster
                && event.getSource().getDirectEntity() == caster
                && caster.getPersistentData().getLong(RESIDUAL_FORCE) > now) {
            event.setAmount(event.getAmount() + 5.0f);
            victim.knockback(0.5d, caster.getX() - victim.getX(), caster.getZ() - victim.getZ());
            caster.getPersistentData().remove(RESIDUAL_FORCE);
        }
        // A suggestion lasts only until the one who planted it strikes.
        if (event.getSource().getEntity() instanceof Player attacker) {
            CompoundTag victimData = victim.getPersistentData();
            if (victimData.getString(SUGGESTION_SOURCE).equals(attacker.getStringUUID())) {
                victimData.remove(SUGGESTION);
                victimData.remove(SUGGESTION_SOURCE);
            }
        }
    }

    /**
     * A suggestion keeps a mob from picking the caster back up as its target.
     */
    @SubscribeEvent
    public static void onTargetChange(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) {
            return;
        }
        LivingEntity chosen = event.getNewTarget();
        if (chosen == null) {
            return;
        }

        CompoundTag data = mob.getPersistentData();
        if (data.getLong(SUGGESTION) > mob.level().getGameTime()
                && data.getString(SUGGESTION_SOURCE).equals(chosen.getStringUUID())) {
            event.setNewTarget(null);
        }
    }

    /** @return whether the attacker stands behind the victim's facing. */
    private static boolean isBehind(LivingEntity victim, LivingEntity attacker) {
        double dx = attacker.getX() - victim.getX();
        double dz = attacker.getZ() - victim.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 0.001d) {
            return false;
        }
        var look = victim.getLookAngle();
        return (look.x * dx + look.z * dz) / length < -0.35d;
    }

    /** Ends a sleep early and gives the body its mind back. */
    private static void wake(LivingEntity entity) {        entity.getPersistentData().remove(SLEEP);
        if (entity instanceof Mob mob) {
            mob.setNoAi(false);
        }
    }

    /** Carrying a body takes both arms, so the carrier cannot swing at anything. */
    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (com.sekwah.narutoaddon.abilities.jutsus.BeastCarryAbility.isCarrying(event.getEntity())) {
            event.setCanceled(true);
            return;
        }
        // A mind held by an illusion cannot strike the one who cast it.
        Player attacker = (Player) event.getEntity();
        if (GenjutsuEvents.isUnderGenjutsu(attacker)) {
            java.util.UUID casterId = GenjutsuEvents.getCasterUUID(attacker);
            if (casterId != null && event.getTarget() instanceof Player target && target.getUUID().equals(casterId)) {
                event.setCanceled(true);
            }
        }
    }


    /**
     * Holds the non-living things the stasis froze - arrows, lit charges, falling blocks - and gives
     * their gravity back when the seam closes. They are not {@link LivingEntity}s, so the living tick
     * above never sees them; this pass is cheap because it only looks at a level every twenty ticks.
     */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        if (now % 20L != 0L) {
            return;
        }
        for (Entity entity : level.getEntities().getAll()) {
            CompoundTag data = entity.getPersistentData();
            if (!data.contains(STASIS)) {
                continue;
            }
            if (now >= data.getLong(STASIS)) {
                data.remove(STASIS);
                restoreGravity(entity, data);
            } else {
                entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            }
        }
    }

    /** Gives a frozen body its gravity back, but only if the freeze is what took it away. */
    private static void restoreGravity(Entity entity, CompoundTag data) {
        if (data.getBoolean("narutomod:stasis_restore_gravity")) {
            data.remove("narutomod:stasis_restore_gravity");
            entity.setNoGravity(false);
        }
    }
}
