package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.KillCredit;
import com.sekwah.narutoaddon.util.ScalingDamage;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Tenseigan branch: a gravity well that pulls everything nearby and detonates after a short time.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class GravityWellAbility extends Ability implements Ability.Cooldown {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "gravity_well");

    private static final float COST = 45.0f;
    private static final int COOLDOWN = 300;
    private static final int CHAKRA_REGEN_DELAY = 20;
    private static final double PULL_RADIUS = 8.0d;
    private static final double DAMAGE_RADIUS = 4.0d;
    /** Detonation damage: 22 base, 33 at full mastery (see {@link Mastery#scaledBonus}). */
    private static final float DAMAGE = 22.0f;
    /**
     * Share of the target's maximum health added to the detonation: 5% at no mastery, 7.5% at full
     * mastery. On a vanilla mob the flat hit wins; on a five-digit health bar the share does.
     */
    private static final float SHARE = 0.05f;
    private static final int LIFETIME_TICKS = 100;

    private static final Map<UUID, Well> WELLS = new HashMap<>();
    private static int tickCounter = 0;

    private static final class Well {
        final Vec3 pos;
        final UUID owner;
        final ResourceKey<Level> dimension;
        final long expiresAt;
        final double pullRadius;
        final double damageRadius;
        final float damage;
        final float share;
        /** The shadow copy that opened the well, or null for the caster's own cast. */
        final UUID cloneSource;

        Well(Vec3 pos, UUID owner, ResourceKey<Level> dimension, long expiresAt,
             double pullRadius, double damageRadius, float damage, float share, UUID cloneSource) {
            this.pos = pos;
            this.owner = owner;
            this.dimension = dimension;
            this.expiresAt = expiresAt;
            this.pullRadius = pullRadius;
            this.damageRadius = damageRadius;
            this.damage = damage;
            this.share = share;
            this.cloneSource = cloneSource;
        }
    }

    @Override
    public int noiseRadius() {
        return 16;
    }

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
        if (!TenseiganAbility.requireOpen(player, ninjaData, this)) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("jutsu.fail.notenoughchakra",
                    net.minecraft.network.chat.Component.translatable(this.getTranslationKey(ninjaData)).withStyle(net.minecraft.ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 look = player.getLookAngle();
        Vec3 pos = player.getEyePosition().add(look.scale(6.0d));
        double pullRadius = Mastery.scaledBonus(ninjaData, this, (float) PULL_RADIUS);
        double damageRadius = Mastery.scaledBonus(ninjaData, this, (float) DAMAGE_RADIUS);
        float damage = Mastery.scaledBonus(ninjaData, this, DAMAGE);
        float share = Mastery.scaled(ninjaData, this, SHARE, 0.075f);
        int lifetime = Mastery.scaledTicks(ninjaData, this, LIFETIME_TICKS);
        WELLS.put(UUID.randomUUID(), new Well(pos, player.getUUID(), level.dimension(),
                level.getGameTime() + lifetime, pullRadius, damageRadius, damage, share, null));
    }

    /** Opens a well for a shadow copy, scaled by its caster's mastery. */
    public static void spawnCloneWell(ServerLevel level, ShadowCloneEntity clone, Player owner,
                                      INinjaData ninjaData, Vec3 pos) {
        double pullRadius = Mastery.scaledBonus(ninjaData, ID, (float) PULL_RADIUS);
        double damageRadius = Mastery.scaledBonus(ninjaData, ID, (float) DAMAGE_RADIUS);
        float damage = Mastery.scaledBonus(ninjaData, ID, DAMAGE);
        float share = Mastery.scaled(ninjaData, ID, SHARE, 0.075f);
        int lifetime = Mastery.scaledTicks(ninjaData, ID, LIFETIME_TICKS);
        WELLS.put(UUID.randomUUID(), new Well(pos, owner.getUUID(), level.dimension(),
                level.getGameTime() + lifetime, pullRadius, damageRadius, damage, share,
                clone.getUUID()));
    }

    /**
     * The well drags enemies only: the caster is standing in its own radius, and an ally should not
     * be pulled into a hole the caster opened.
     */
    private static boolean isHostile(ServerLevel level, Well well, LivingEntity target) {
        if (target.getUUID().equals(well.owner) || target.getUUID().equals(well.cloneSource)) {
            return false;
        }
        if (target instanceof ShadowCloneEntity clone
                && well.owner.equals(clone.getOwnerUUID().orElse(null))) {
            return false;
        }
        Player owner = level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(well.owner);
        return owner == null || !com.sekwah.narutoaddon.friends.Friends.isOwnSide(owner, target);
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        WELLS.clear();
        tickCounter = 0;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (++tickCounter % 2 != 0) {
            return;
        }
        MinecraftServer server = event.getServer();
        Iterator<Map.Entry<UUID, Well>> it = WELLS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Well> entry = it.next();
            Well well = entry.getValue();
            ServerLevel level = server.getLevel(well.dimension);
            if (level == null) {
                it.remove();
                continue;
            }
            long now = level.getGameTime();
            if (now >= well.expiresAt) {
                Player owner = server.getPlayerList().getPlayer(well.owner);
                ShadowCloneEntity sourceClone = null;
                if (well.cloneSource != null) {
                    if (level.getEntity(well.cloneSource) instanceof ShadowCloneEntity sc) {
                        sourceClone = sc;
                    }
                }
                AABB box = new AABB(
                        well.pos.x - well.damageRadius, well.pos.y - well.damageRadius, well.pos.z - well.damageRadius,
                        well.pos.x + well.damageRadius, well.pos.y + well.damageRadius, well.pos.z + well.damageRadius);
                for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> e.isAlive() && !e.isRemoved())) {
                    if (target.distanceToSqr(well.pos) > well.damageRadius * well.damageRadius) {
                        continue;
                    }
                    if (!isHostile(level, well, target)) {
                        continue;
                    }
                    float amount = ScalingDamage.percentOrFlat(target,
                            com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(owner, well.damage),
                            well.share);
                    if (sourceClone != null) {
                        KillCredit.creditHelper(sourceClone, target);
                        target.hurt(sourceClone.damageSources().indirectMagic(sourceClone, owner), amount);
                    } else if (owner != null) {
                        target.hurt(owner.damageSources().playerAttack(owner), amount);
                    } else {
                        target.hurt(level.damageSources().magic(), amount);
                    }
                }
                level.sendParticles(ParticleTypes.PORTAL, well.pos.x, well.pos.y, well.pos.z,
                        40, 1.0d, 1.0d, 1.0d, 0.05d);
                level.sendParticles(ParticleTypes.SMOKE, well.pos.x, well.pos.y, well.pos.z,
                        40, 1.0d, 1.0d, 1.0d, 0.05d);
                it.remove();
            } else {
                AABB box = new AABB(
                        well.pos.x - well.pullRadius, well.pos.y - well.pullRadius, well.pos.z - well.pullRadius,
                        well.pos.x + well.pullRadius, well.pos.y + well.pullRadius, well.pos.z + well.pullRadius);
                for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> e.isAlive() && !e.isRemoved())) {
                    if (target.distanceToSqr(well.pos) > well.pullRadius * well.pullRadius) {
                        continue;
                    }
                    if (!isHostile(level, well, target)) {
                        continue;
                    }
                    Vec3 dir = well.pos.subtract(target.position());
                    if (dir.lengthSqr() > 0.001d) {
                        target.setDeltaMovement(dir.normalize().scale(0.35d));
                        target.hurtMarked = true;
                    }
                }
            }
        }
    }
}