package com.sekwah.narutoaddon.entity;

import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The ground seal that marks where an impure summon will rise from its captured scroll.
 *
 * <p>Using a captured mob or player scroll no longer brings the servant into the world on the
 * same tick: it places this seal at the spot in front of the caster instead. The renderer unfurls
 * the seal for {@link #TICKS} ticks (one second), then {@link ImpureResurrectionEvents} summons the
 * stored scroll at that exact spot and the seal vanishes. The scroll is kept inside this entity
 * until then, so it is returned (to the owner or as a dropped item) if the owner is gone, dead or
 * in another dimension when the second runs out, or if the summon cannot be completed.</p>
 */
public class ImpureResurrectionSealEntity extends Entity {

    /** How long the seal remains before the summon rises, in ticks (one second). */
    public static final int TICKS = 20;

    private static final String OWNER_TAG = "Owner";
    private static final String SCROLL_TAG = "Scroll";
    private static final String PLAYER_SCROLL_TAG = "PlayerScroll";

    @Nullable
    private UUID ownerUUID;
    private ItemStack scroll = ItemStack.EMPTY;
    private boolean playerScroll;

    public ImpureResurrectionSealEntity(EntityType<? extends ImpureResurrectionSealEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public ImpureResurrectionSealEntity(Level level, ServerPlayer owner, ItemStack scroll, boolean playerScroll,
                                        double x, double y, double z, float yaw) {
        this(NarutoEntities.IMPURE_RESURRECTION_SEAL.get(), level);
        this.ownerUUID = owner.getUUID();
        this.scroll = scroll.copy();
        this.playerScroll = playerScroll;
        this.moveTo(x, y, z, yaw, 0.0f);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel serverLevel) || this.tickCount < TICKS) {
            return;
        }
        this.finishSummon(serverLevel);
    }

    private void finishSummon(ServerLevel level) {
        ServerPlayer owner = this.ownerUUID == null || level.getServer() == null ? null
                : level.getServer().getPlayerList().getPlayer(this.ownerUUID);
        boolean summoned = false;
        if (owner != null && owner.isAlive() && owner.level() == level) {
            summoned = this.playerScroll
                    ? ImpureResurrectionEvents.summonPlayerFromScroll(level, owner, this.scroll,
                            this.getX(), this.getY(), this.getZ(), this.getYRot())
                    : ImpureResurrectionEvents.summonFromScroll(level, owner, this.scroll,
                            this.getX(), this.getY(), this.getZ(), this.getYRot());
        }
        if (!summoned) {
            this.returnScroll(level, owner);
        }
        this.discard();
    }

    /** Hands the untouched scroll back instead of losing it when the summon could not happen. */
    private void returnScroll(ServerLevel level, @Nullable ServerPlayer owner) {
        if (this.scroll.isEmpty()) {
            return;
        }
        ItemStack stack = this.scroll.copy();
        if (owner != null && owner.isAlive() && owner.level() == level && owner.getInventory().add(stack)) {
            return;
        }
        level.addFreshEntity(new ItemEntity(level, this.getX(), this.getY() + 0.25d, this.getZ(), stack));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.ownerUUID != null) {
            tag.putUUID(OWNER_TAG, this.ownerUUID);
        }
        tag.putBoolean(PLAYER_SCROLL_TAG, this.playerScroll);
        if (!this.scroll.isEmpty()) {
            tag.put(SCROLL_TAG, this.scroll.save(new CompoundTag()));
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.ownerUUID = tag.hasUUID(OWNER_TAG) ? tag.getUUID(OWNER_TAG) : null;
        this.playerScroll = tag.getBoolean(PLAYER_SCROLL_TAG);
        this.scroll = tag.contains(SCROLL_TAG, Tag.TAG_COMPOUND)
                ? ItemStack.of(tag.getCompound(SCROLL_TAG)) : ItemStack.EMPTY;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return new AABB(this.getX() - 1.4d, this.getY() - 0.1d, this.getZ() - 1.4d,
                this.getX() + 1.4d, this.getY() + 0.5d, this.getZ() + 1.4d);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }
}
