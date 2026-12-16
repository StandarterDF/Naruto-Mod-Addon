package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.block.SentrySealBlock;
import com.sekwah.narutoaddon.block.SentrySealBlockEntity;
import com.sekwah.narutoaddon.block.SentrySealTracker;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * The two world-facing jobs of the sentry seal.
 *
 * <p>The optional half keeps hostile spawns out of a warded perimeter: on a server where the ward is
 * meant to be a real base defence rather than a doorbell, turning it on makes the seal suppress
 * monster spawns in its radius. Spawner-driven spawns are left alone - a dungeon should stay a
 * dungeon even if a ward is planted next to it.</p>
 *
 * <p>The other half is the blast. A creeper or a paper bomb that detonates within reach of a seal
 * spends its explosion on the ward: the blast is cancelled before it hurts anything, the nearest
 * seal breaks, and its owner is told which seal paid for it. Only the nearest seal is spent, so a
 * row of wards does not vanish to one explosion.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SentrySealEvents {

    /** How close to a seal a creeper or paper bomb has to be for the blast to be swallowed, in blocks. */
    private static final double ABSORB_RADIUS = 8.0d;

    private SentrySealEvents() {
    }

    @SubscribeEvent
    public static void onPositionCheck(MobSpawnEvent.PositionCheck event) {
        if (!NarutoConfig.sentrySealSuppressesSpawns) {
            return;
        }
        if (!(event.getEntity() instanceof Enemy)) {
            return;
        }
        if (event.getSpawnType() == MobSpawnType.SPAWNER) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (SentrySealTracker.anyWithin(level, event.getX(), event.getY(), event.getZ(),
                NarutoConfig.sentrySealRadius)) {
            event.setResult(Event.Result.DENY);
        }
    }

    /**
     * A creeper or paper-bomb blast next to a ward is eaten by the ward.
     *
     * <p>Cancelling at {@code Start} means nothing is damaged, no block is broken and no entity is
     * hurt; a creeper's own code still discards it afterwards, and a paper bomb is already gone when
     * it calls explode, so neither can try again. The seal is removed with no drops - that is the
     * price of the save.</p>
     */
    @SubscribeEvent
    public static void onExplosionStart(ExplosionEvent.Start event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        net.minecraft.world.entity.Entity source = event.getExplosion().getDirectSourceEntity();
        boolean absorbedKind = source instanceof Creeper
                || source instanceof com.sekwah.narutoaddon.entity.item.PaperBombEntity
                || source instanceof com.sekwah.narutomod.entity.item.PaperBombEntity;
        if (!absorbedKind) {
            return;
        }
        BlockPos sealPos = SentrySealTracker.nearest(level,
                event.getExplosion().getPosition(), ABSORB_RADIUS);
        if (sealPos == null) {
            return;
        }
        BlockState state = level.getBlockState(sealPos);
        if (!(state.getBlock() instanceof SentrySealBlock)) {
            // A stale tracker entry from a chunk that unloaded between ticks: drop it and let the
            // explosion happen.
            SentrySealTracker.unregister(level, sealPos);
            return;
        }
        UUID owner = null;
        Component sealName = Component.translatable("block.narutoaddon.sentry_seal");
        if (level.getBlockEntity(sealPos) instanceof SentrySealBlockEntity seal) {
            owner = seal.getOwner();
            sealName = seal.displayName();
        }

        event.setCanceled(true);
        level.removeBlock(sealPos, false);
        level.playSound(null, sealPos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.2f, 0.8f);
        SentrySealBlockEntity.notify(level, owner, Component.translatable(
                "block.narutoaddon.sentry_seal.absorbed",
                sealName, sealPos.getX(), sealPos.getY(), sealPos.getZ()));
    }
}
