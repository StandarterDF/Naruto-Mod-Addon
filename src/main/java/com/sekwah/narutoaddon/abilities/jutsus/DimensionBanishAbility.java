package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutoaddon.world.DharmaCells;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;

import java.util.function.Function;

/**
 * Dharma: banishes a looked-at mob into the dharma cube.
 *
 * <p>The body is not destroyed, only held: the point it was taken from is written onto it (see
 * {@link #ORIGIN_KEY}), so {@link DimensionExpelAbility} can send it back where it came from. Only a
 * mob can be taken - a player is refused, because the cube is the caster's own space and a person is
 * not something to be stored there.</p>
 */
public class DimensionBanishAbility extends Ability implements Ability.Cooldown {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "dimension_banish");

    /**
     * NBT on a body held in the cube: where it was taken from, as a compound
     * ({@code dimension}, {@code x}, {@code y}, {@code z}). Written on the way in and cleared by the
     * way out, so the same body can be stored, dropped on the floor of the cube and taken again.
     */
    public static final String ORIGIN_KEY = "narutoaddon:dharma_origin";

    /** Height at which a banished body is dropped: two blocks above the floor of its room. */
    public static final double ARRIVAL_Y = 65.0d;

    private static final float COST = 50.0f;
    private static final int COOLDOWN = 100;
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
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        Entity looked = Targeting.softTarget(player, 20.0d, e -> e instanceof LivingEntity);
        // The cube is the caster's own space: a body is stored there, never a person. A player is
        // answered with its own line instead of the generic "nothing in front of you".
        if (looked instanceof Player) {
            player.displayClientMessage(Component.translatable("jutsu.fail.dimension_banish.player",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!(looked instanceof Mob)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.dimension_banish.notarget",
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
        Entity looked = Targeting.softTarget(player, 20.0d, e -> e instanceof LivingEntity);
        if (!(looked instanceof Mob mob)) {
            return;
        }
        ServerLevel target = level.getServer().getLevel(DimensionStepAbility.DHARMA_DIMENSION);
        if (target == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.dimension_banish.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1.0d, player.getZ(),
                32, 0.3d, 0.5d, 0.3d, 0.4d);

        // The way back is written before the body moves: changeDimension copies the persistent data
        // onto the new entity, so a copy of the mob in the cube still remembers its home.
        CompoundTag origin = new CompoundTag();
        origin.putString("dimension", level.dimension().location().toString());
        origin.putDouble("x", mob.getX());
        origin.putDouble("y", mob.getY());
        origin.putDouble("z", mob.getZ());
        mob.getPersistentData().put(ORIGIN_KEY, origin);

        // The body is dropped into the caster's own room, not a shared centre. The caster is the one
        // who owns the box, so the room is chosen by their name exactly as the gate chooses it.
        String playerName = player.getGameProfile().getName();
        double arrivalX = DharmaCells.centerX(playerName);
        double arrivalZ = DharmaCells.centerZ(playerName);

        // changeDimension returns the entity that actually landed in the target level: for anything
        // but a player it is a fresh copy, and moving the old one (as this used to) left the mob
        // nowhere at all - the technique looked like it did nothing.
        Entity moved = moveTo(mob, target, arrivalX, ARRIVAL_Y, arrivalZ);
        if (moved == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.dimension_banish.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        moved.getPersistentData().putBoolean("narutoaddon:banished", true);
        target.sendParticles(ParticleTypes.REVERSE_PORTAL, arrivalX, ARRIVAL_Y + 1.0d, arrivalZ,
                32, 0.3d, 0.5d, 0.3d, 0.4d);
    }

    /**
     * Moves a body into (or out of) the cube. The chunk it lands in is loaded first: a mob dropped
     * into a chunk nobody has visited yet would otherwise be added to a world that is not there.
     *
     * @return the entity that actually landed in the destination, or null when the move was refused
     */
    @Nullable
    static Entity moveTo(Entity entity, ServerLevel destination, double x, double y, double z) {
        BlockPos arrival = BlockPos.containing(x, y, z);
        destination.getChunkAt(arrival);
        Entity moved = entity.changeDimension(destination, new net.minecraftforge.common.util.ITeleporter() {
            @Override
            public Entity placeEntity(Entity moving, ServerLevel currentWorld, ServerLevel destWorld, float yaw,
                                      Function<Boolean, Entity> repositionEntity) {
                return repositionEntity.apply(false);
            }
        });
        if (moved != null) {
            moved.moveTo(x, y, z, moved.getYRot(), moved.getXRot());
            moved.setDeltaMovement(0.0d, 0.0d, 0.0d);
        }
        return moved;
    }
}
