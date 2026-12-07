package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.Targeting;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Dharma: Expulsion: pushes a body held in the caster's cube back out through the gate.
 *
 * <p>The reverse of {@link DimensionBanishAbility}. The caster stands inside the cube, aims at
 * something the cube is holding and sends it back where the banish took it from: the origin is the
 * one written on the body when it was stored, so a mob returns to its own pasture rather than to the
 * caster's feet. When that origin is gone (the world was removed, the body was put there by a
 * command) the caster's own gate point is used, and the overworld spawn is the last resort.</p>
 *
 * <p>Only a body can be held in the cube in the first place - a player is refused when the cube is
 * filled - so this only ever expels a mob. It is the shift arm of the VBVV form, see
 * {@code ComboGroup}.</p>
 */
public class DimensionExpelAbility extends Ability implements Ability.Cooldown {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "dimension_expel");

    private static final float COST = 30.0f;
    private static final int COOLDOWN = 100;
    private static final int CHAKRA_REGEN_DELAY = 20;

    /**
     * How far the caster can reach inside their room. The room is 48 blocks across and a banished
     * body is dropped in its centre, while the gate lands the caster in a corner: the diagonal is
     * about 23 blocks, so the old 16-block reach could not touch the storage at all.
     */
    private static final double RANGE = 32.0d;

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
        if (!DimensionStepAbility.isInDharmaCube(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.dimension_expel.outside",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        Entity looked = Targeting.softTarget(player, RANGE, e -> e instanceof Mob);
        if (!(looked instanceof Mob) || !DimensionStepAbility.isInDharmaCube(looked)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.dimension_expel.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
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
        Entity looked = Targeting.softTarget(player, RANGE, e -> e instanceof Mob);
        if (!(looked instanceof Mob mob) || !DimensionStepAbility.isInDharmaCube(mob)) {
            return;
        }
        Destination exit = exitFor(mob, level, player);
        if (exit == null) {
            return;
        }
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5d,
                mob.getZ(), 24, 0.3d, 0.5d, 0.3d, 0.3d);
        Entity moved = DimensionBanishAbility.moveTo(mob, exit.level(), exit.x(), exit.y(), exit.z());
        if (moved == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.dimension_expel.failed",
                    mob.getDisplayName()).withStyle(ChatFormatting.RED), true);
            return;
        }
        // The body is out: the origin it carried is spent, so a second banish writes a fresh one.
        moved.getPersistentData().remove(DimensionBanishAbility.ORIGIN_KEY);
        exit.level().sendParticles(ParticleTypes.PORTAL, exit.x(), exit.y() + 1.0d, exit.z(),
                24, 0.3d, 0.5d, 0.3d, 0.3d);
        exit.level().playSound(null, exit.x(), exit.y(), exit.z(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.6f, 1.2f);
        player.displayClientMessage(Component.translatable("jutsu.dharma.expel", mob.getDisplayName())
                .withStyle(ChatFormatting.AQUA), true);
    }

    /** A resolved exit: a world that exists, and a position inside it. */
    private record Destination(ServerLevel level, double x, double y, double z) {
    }

    /**
     * Where a body held in the cube goes when it is expelled: the point it was taken from, then the
     * caster's gate point, then the overworld spawn. The same order the banish writes down, so the
     * body always has somewhere to land.
     */
    private static Destination exitFor(Mob mob, ServerLevel from, Player caster) {
        MinecraftServer server = from.getServer();
        if (server == null) {
            return null;
        }
        CompoundTag origin = mob.getPersistentData().getCompound(DimensionBanishAbility.ORIGIN_KEY);
        if (!origin.isEmpty()) {
            ServerLevel level = levelOf(server, origin.getString("dimension"));
            if (level != null) {
                return new Destination(level, origin.getDouble("x"), origin.getDouble("y"),
                        origin.getDouble("z"));
            }
        }
        CompoundTag gate = caster.getPersistentData().getCompound(DimensionStepAbility.RETURN_KEY);
        if (!gate.isEmpty()) {
            ServerLevel level = levelOf(server, gate.getString("dim"));
            if (level != null) {
                return new Destination(level, gate.getDouble("x"), gate.getDouble("y"),
                        gate.getDouble("z"));
            }
        }
        ServerLevel overworld = server.overworld();
        if (overworld == null) {
            return null;
        }
        BlockPos spawn = overworld.getSharedSpawnPos();
        return new Destination(overworld, spawn.getX() + 0.5d, spawn.getY(), spawn.getZ() + 0.5d);
    }

    private static ServerLevel levelOf(MinecraftServer server, String dimension) {
        ResourceLocation id = ResourceLocation.tryParse(dimension == null ? "" : dimension);
        if (id == null) {
            return null;
        }
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }
}
