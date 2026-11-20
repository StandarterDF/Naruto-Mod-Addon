package com.sekwah.narutoaddon.block;

import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The brain of the sentry seal: a small scan loop, an alarm, and a per-mob memory so that a field of
 * seals does not report the same intruder once per seal.
 *
 * <p>Scanning every tick would be wasteful for a block that only cares about a perimeter, so the
 * scan runs once a second, staggered by position so a field full of seals does not all scan on the
 * same tick. A mob gets one warning per {@link #ALERT_COOLDOWN}: the first seal that sees it writes
 * the time into the mob's own persistent data, and every other seal - and the same seal on a later
 * scan - skips that mob until the timestamp passes.</p>
 *
 * <p>The warning goes to the owner's chat, not to the whole server: a ward is a private alarm, and
 * an owner with a hundred seals should not get a hundred copies of one mob. The chime and sparks
 * still play at the reporting seal so anyone standing there notices too.</p>
 */
public class SentrySealBlockEntity extends BlockEntity {

    /** How often the seal looks for intruders, in ticks. */
    private static final int SCAN_INTERVAL = 20;

    /** How long one mob stays "already reported" for one owner, in ticks. */
    private static final int ALERT_COOLDOWN = 20 * 60;

    private static final String OWNER_TAG = "Owner";
    private static final String ALERT_TAG = "narutoaddon:sentry_alert:";

    private int alarmCooldown;

    @Nullable
    private UUID owner;

    public SentrySealBlockEntity(BlockPos pos, BlockState state) {
        super(NarutoBlocks.SENTRY_SEAL_ENTITY.get(), pos, state);
    }

    public void setOwner(@Nullable Entity entity) {
        if (entity instanceof LivingEntity living) {
            this.owner = living.getUUID();
            this.setChanged();
        }
    }

    @Nullable
    public UUID getOwner() {
        return this.owner;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            SentrySealTracker.register(serverLevel, this.worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        if (this.level instanceof ServerLevel serverLevel) {
            SentrySealTracker.unregister(serverLevel, this.worldPosition);
        }
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (this.owner != null) {
            tag.putUUID(OWNER_TAG, this.owner);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        this.owner = tag.hasUUID(OWNER_TAG) ? tag.getUUID(OWNER_TAG) : null;
    }

    /** The per-tick work of a placed seal. */
    public static void serverTick(Level level, BlockPos pos, BlockState state, SentrySealBlockEntity seal) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (seal.alarmCooldown > 0) {
            seal.alarmCooldown--;
        }
        // Stagger the scan by the block's own position, so a row of seals does not spike together.
        if ((level.getGameTime() + pos.asLong()) % SCAN_INTERVAL != 0L) {
            return;
        }
        double radius = NarutoConfig.sentrySealRadius;
        List<Mob> intruders = level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(radius),
                mob -> mob.isAlive() && mob instanceof Enemy);
        if (intruders.isEmpty()) {
            return;
        }

        long now = level.getGameTime();
        List<Mob> fresh = new ArrayList<>();
        for (Mob mob : intruders) {
            CompoundTag data = mob.getPersistentData();
            String key = ALERT_TAG + (seal.owner == null ? "any" : seal.owner);
            if (data.getLong(key) > now) {
                continue;
            }
            data.putLong(key, now + ALERT_COOLDOWN);
            fresh.add(mob);
        }
        if (fresh.isEmpty()) {
            return;
        }

        for (Mob mob : fresh) {
            notify(serverLevel, seal.owner, Component.translatable(
                    "block.narutoaddon.sentry_seal.alert",
                    pos.getX(), pos.getY(), pos.getZ(), mob.getDisplayName()));
        }
        if (seal.alarmCooldown <= 0) {
            seal.alarmCooldown = ALERT_COOLDOWN;
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 0.9f, 1.7f);
            serverLevel.sendParticles(ParticleTypes.END_ROD,
                    pos.getX() + 0.5d, pos.getY() + 0.3d, pos.getZ() + 0.5d,
                    8, 0.35d, 0.15d, 0.35d, 0.01d);
        }
    }

    /** Delivers a warning to one player, if that player is around to read it. */
    public static void notify(ServerLevel level, @Nullable UUID owner, Component message) {
        if (owner == null) {
            return;
        }
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
        if (player != null) {
            player.sendSystemMessage(message);
        }
    }
}
