package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.GenjutsuJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.CloneModes;
import com.sekwah.narutoaddon.world.ShadowCloneIndex;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Routes what a clone earns at a kill to the clone: the drops go into the caster's supply chest.
 *
 * <p>The drops would otherwise be left on the ground, where they would rot before anyone walked
 * over. Instead they are handed to the clone and end up in the caster's supply chest (or in the
 * clone's own bag, handed over when it pops). Every clone does this, not only a hunting worker -
 * one that was summoned for a fight is just as able to pick up what it kills. Anything the clone
 * missed is still on the ground, and {@code ClonePickupLootGoal} walks it over to pick that up too.
 * Experience for the kill is credited separately, see {@link KillCreditEvents}.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ShadowCloneEvents {

    /**
     * The copy wears the caster's defensive stances as a small guard of its own, and the rest of the
     * body the modes lend: a read by the Sharingan, the Wheel of Dharma, the gates' hardening, the
     * outer shell, the lightning charge's answer. A clone has one point of health and no capability,
     * so all of this lives in {@link CloneModes#mitigateBlow} and is applied to the blow before it
     * reaches the one-point body.
     *
     * <p>The caster's own hand is exempt: popping a clone with a swing is how clones have always
     * been dismissed, and a guard must not take that away.</p>
     */
    @SubscribeEvent
    public static void onCloneHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (!(event.getEntity() instanceof ShadowCloneEntity clone) || clone.level().isClientSide) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        Player caster = clone.getOwner();
        if (caster != null && CloneModes.casterOf(event.getSource().getEntity()) == caster) {
            return;
        }
        CloneModes.mitigateBlow(clone, event);
    }

    /**
     * Keeps a copy's own ranged shot from being swallowed by the target's hurt-immunity window.
     *
     * <p>After any landed blow a living target carries {@code invulnerableTime = 20}. While that
     * timer is above 10 (the first half second), vanilla {@code LivingEntity#hurt} rejects a hit
     * whose amount does not exceed the previous one and returns false, and
     * {@code AbstractArrow#onHitEntity} answers false by reversing the projectile (the visible
     * ricochet). A clone's arrow carries only a few points of damage, so a second copy's shot, a
     * shot following a sword or kunai hit, or a volley arriving in the same tick bounced off the
     * mob even though it had hit. Clearing the timer right before the impact resolves lets the
     * arrow land in full, the same way addon techniques clear it for their own hits; the damage
     * stays an ordinary arrow attributed to the clone. Friendly bodies, the caster, creative and
     * spectator players are left alone so this never turns a stray shot into friendly fire or
     * bypasses invulnerability.</p>
     */
    @SubscribeEvent
    public static void onCloneArrowImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof AbstractArrow arrow) || arrow.level().isClientSide) {
            return;
        }
        if (!(arrow.getOwner() instanceof ShadowCloneEntity clone)) {
            return;
        }
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity target)) {
            return;
        }
        Player caster = clone.getOwner();
        if (caster == null || target == caster || target instanceof ShadowCloneEntity) {
            return;
        }
        if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return;
        }
        if (Friends.isOwnSide(caster, target)) {
            return;
        }
        if (target.invulnerableTime > 0) {
            target.invulnerableTime = 0;
        }
    }

    /**
     * A clone carrying a totem of undying survives the blow that would have popped it, once.
     *
     * <p>The totem cannot be handled in {@code die()}: by the time that runs the clone has already
     * taken the lethal damage and is on its way out, so restoring health there would spend the
     * totem and still pop the clone in the same breath. Instead the blow is caught here, before the
     * damage is applied, exactly where vanilla checks a player's totem. A blow from the caster is
     * the exception: their own hand always pops a clone, totem or not.</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLethalDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ShadowCloneEntity clone)) {
            return;
        }
        if (clone.level().isClientSide || event.isCanceled()) {
            return;
        }
        // A shadow-hold holder has one point of health and no totem save: popping it must break the
        // hold instead of leaving a second life on the seal.
        if (clone.isShadowHolder()) {
            return;
        }
        // Same rule as vanilla checkTotemDeathProtection: /kill and anything else that bypasses
        // invulnerability cannot be bought off with a totem.
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        // Final damage this blow carries: only a blow that would actually pop the clone spends a
        // totem, so armour and absorption still get their say.
        if (event.getAmount() < clone.getHealth()) {
            return;
        }
        if (clone.isFromCaster(event.getSource())) {
            return;
        }
        if (!clone.useTotemOfUndying()) {
            return;
        }
        event.setCanceled(true);
    }

    /**
     * A caster's own swing pops their clone: it is the quickest way to dismiss one that is in the
     * way, and it is how clones were cleared in 1.7.10.
     *
     * <p>This runs off the click rather than off the damage so it cannot be swallowed on the way.
     * A clone copies the caster's offhand and keeps that shield up while it fights, and a blocked
     * blow deals no damage at all - so a caster trying to dismiss a clone that was busy would find
     * every swing stopped by their own shield. Weakness or a hit that works out to zero would skip
     * the damage call the same way. Popping the clone here means the gesture always works.</p>
     *
     * <p>The event also fires on the client; only the server may pop anything, or the smoke and the
     * poof sound would play twice.</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackOwnClone(AttackEntityEvent event) {
        Player caster = event.getEntity();
        if (caster.level().isClientSide) {
            return;
        }
        if (!(event.getTarget() instanceof ShadowCloneEntity clone) || !clone.isOwnedBy(caster)) {
            return;
        }
        if (ImpureResurrectionEvents.isSummon(clone)) {
            return;
        }
        // A sparring copy is meant to be hit: the spar turns the blow into experience and keeps the
        // copy on its feet (see SummonMedicineEvents). Popping it on the first swing would end the
        // training session before it started.
        if (com.sekwah.narutoaddon.abilities.jutsus.CloneSparringAbility.isSparring(clone)) {
            return;
        }
        event.setCanceled(true);
        clone.dispel();
    }

    /**
     * When a player dies, every shadow clone they own pops with them. Loaded copies are dispelled
     * immediately; copies in unloaded chunks are marked in the persistent clone index so they
     * remove themselves the moment their chunk comes back.
     */
    @SubscribeEvent
    public static void onOwnerDeath(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide
                || !(event.getEntity() instanceof Player owner)) {
            return;
        }
        MinecraftServer server = owner.getServer();
        if (server == null) {
            return;
        }
        UUID ownerId = owner.getUUID();
        ShadowCloneIndex index = ShadowCloneIndex.get(server);
        for (ShadowCloneIndex.Entry entry : index.ownedBy(ownerId)) {
            index.markPendingDispel(entry.cloneId());
        }
        for (ServerLevel level : server.getAllLevels()) {
            List<ShadowCloneEntity> owned = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ShadowCloneEntity clone && clone.isAlive()
                        && clone.getOwnerUUID().map(ownerId::equals).orElse(false)) {
                    owned.add(clone);
                }
            }
            for (ShadowCloneEntity clone : owned) {
                clone.dispel();
            }
        }
    }

    /**
     * A clone bags its kill's drops instead of leaving them to rot in the field.
     *
     * <p>Runs at {@link EventPriority#LOWEST} so drops added by other handlers land in the bag too:
     * captured-mob scrolls ({@code ImpureResurrectionEvents}, priority LOW), great blades
     * ({@code GreatSwordDrops}) and anything a mod appends to the event would otherwise be added
     * after the list was already cleared and simply fall on the ground.</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDrops(LivingDropsEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        // A killed player's drops stay on the ground, including a captured-player scroll.
        if (event.getEntity() instanceof Player
                || ImpureResurrectionEvents.isSummon(event.getEntity())) {
            return;
        }
        // Summoned iron guardians leave nothing by design; their own handler clears the list at
        // this same priority, so do not grab the drops before it does.
        if (event.getEntity() instanceof net.minecraft.world.entity.animal.IronGolem
                && event.getEntity().getPersistentData()
                        .getBoolean(com.sekwah.narutoaddon.abilities.jutsus.IronGuardianAbility.SUMMON_KEY)) {
            return;
        }
        // The blow's own owner first: a mob the caster hit earlier carries the caster as its kill
        // credit for a hundred ticks, and reading only that would leave a clone's kill on the ground.
        Entity killer = event.getSource() == null ? null : event.getSource().getEntity();
        ShadowCloneEntity clone = killer instanceof ShadowCloneEntity fromBlow ? fromBlow
                : event.getEntity().getKillCredit() instanceof ShadowCloneEntity fromCredit ? fromCredit
                : null;
        if (clone == null) {
            return;
        }
        if (!com.sekwah.narutoaddon.config.NarutoConfig.clonesPickUpLoot) {
            return;
        }
        // Before the caster can open the supply chest there is nowhere to put a kill's drops, so
        // they are left on the ground for the caster to pick up themselves.
        if (!clone.canGatherLoot()) {
            return;
        }
        List<ItemEntity> drops = new ArrayList<>(event.getDrops());
        if (drops.isEmpty()) {
            return;
        }
        for (ItemEntity drop : drops) {
            clone.collect(drop.getItem());
        }
        event.getDrops().clear();
    }

    /**
     * An open eye catches the mob that cut down the caster's clone: a Sharingan gives a 5% chance
     * and a Rinnegan a 10% chance to place the same Genjutsu illusion the caster could have cast on
     * that mob. Only one eye can be open at a time - opening another closes the first one - so the
     * two chances never compete. Nothing happens without the Genjutsu technique learned, while the
     * eye is closed, for a player/own-clone/ally killer, for a dead or already held mob, or when
     * the victim is beyond the caster's illusion health ceiling.
     */
    public static void onCloneKilledByMob(ShadowCloneEntity clone, DamageSource source) {
        if (clone == null || clone.level().isClientSide
                || !(clone.level() instanceof ServerLevel)) {
            return;
        }
        Entity killerEntity = source == null ? null : source.getEntity();
        if (killerEntity == null || killerEntity instanceof Player) {
            return;
        }
        if (!(killerEntity instanceof Mob killer) || killer instanceof ShadowCloneEntity) {
            return;
        }
        if (!killer.isAlive()) {
            return;
        }
        Player caster = clone.getOwner();
        if (caster == null || !caster.isAlive() || caster.isSpectator()) {
            return;
        }
        if (Friends.isOwnSide(caster, killer)) {
            return;
        }
        INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null
                || !AbilityUnlocks.isUnlocked(ninjaData, GenjutsuJutsuAbility.ID)) {
            return;
        }
        boolean rinnegan = RinneganAbility.isActive(ninjaData);
        // Eyes are mutually exclusive (AbstractDojutsuAbility closes the previous one), so this is
        // simply "Rinnegan 10%, otherwise an open Sharingan 5%".
        boolean sharingan = !rinnegan && SharinganAbility.isActive(ninjaData);
        if (!rinnegan && !sharingan) {
            return;
        }
        GenjutsuJutsuAbility genjutsu = NarutoAbilities.GENJUTSU.get();
        if (!genjutsu.canHold(caster, killer, ninjaData)
                || GenjutsuEvents.isHeldBy(killer, caster)) {
            return;
        }
        int chance = rinnegan ? 10 : 5;
        if (caster.getRandom().nextInt(100) >= chance) {
            return;
        }
        if (genjutsu.subdueCloneKiller(caster, ninjaData, killer)) {
            WorkerTrace.event(clone, "EYE_GENJUTSU",
                    "technique=clone_killer_genjutsu victim=" + killer.getName().getString()
                            + " eye=" + (rinnegan ? "rinnegan" : "sharingan")
                            + " chance=" + chance + "%");
        }
    }

    /**
     * Pops copies whose world-clock deadline has passed, even when they are not being ticked.
     *
     * <p>A clone ages by the world clock (see {@code ShadowCloneEntity#expiresAtGameTime}), so a copy
     * outside every player's entity-ticking range stops counting ticks but not time. Without this
     * sweep such a copy would stand frozen until its chunk happened to be ticked again, which is
     * exactly how a squad summoned in one breath came apart over a stretch of minutes - the ones near
     * the caster popped on time, the ones left at a distant worksite did not. Once a second is enough:
     * the deadline is whole ticks and the difference is invisible at twenty times that rate.</p>
     *
     * <p>Only loaded entities are reached from here - an entity in an unloaded chunk does not exist in
     * memory to be popped. When its chunk comes back it ticks once and expires there, which is the
     * same deadline, just witnessed later.</p>
     */
    @SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END
                || event.getServer().getTickCount() % 20 != 0) {
            return;
        }
        for (net.minecraft.server.level.ServerLevel level : event.getServer().getAllLevels()) {
            List<ShadowCloneEntity> expired = null;
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ShadowCloneEntity clone && clone.isAlive()
                        && clone.isExpiredByClock()) {
                    if (expired == null) {
                        expired = new ArrayList<>();
                    }
                    expired.add(clone);
                }
            }
            if (expired == null) {
                continue;
            }
            for (ShadowCloneEntity clone : expired) {
                clone.dispel();
            }
        }
    }
}
