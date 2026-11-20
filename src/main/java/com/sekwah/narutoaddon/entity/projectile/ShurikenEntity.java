package com.sekwah.narutoaddon.entity.projectile;

import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.sounds.NarutoSounds;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

public class ShurikenEntity extends NoArrowAbstractArrow {

    private int prevRotateTicks = 0;

    private int rotateTicks = 0;

    private int rotOffset = 0;

    /**
     * Game tick at which this blade removes itself, or -1 for an ordinary thrown shuriken that
     * follows vanilla's one-minute lifetime. Set by techniques that leave hundreds of blades in the
     * world (Blade Rain), so the field is cleaned up on the technique's own schedule.
     */
    private int fadeAtTick = -1;

    /** A technique blade lives this long, hit or miss: long enough to be seen, short enough to clear. */
    public static final int RAIN_LIFETIME = 200;

    /** True for a blade thrown by a technique rather than by hand; such a blade never hits its owner. */
    private boolean techniqueBlade = false;

    public ShurikenEntity(EntityType<? extends ShurikenEntity> type, Level worldIn) {
        super(type, worldIn);
        this.rotateTicks = worldIn.random.nextInt(140);
        this.rotOffset = (worldIn.random.nextInt(100) - 50);
    }

    public ShurikenEntity(Level worldIn, LivingEntity shooter) {
        super(NarutoEntities.SHURIKEN.get(), shooter, worldIn);
    }

    public ShurikenEntity(Level level, double x, double y, double z) {
        super(NarutoEntities.SHURIKEN.get(), x, y, z, level);
    }

    public ShurikenEntity(EntityType<? extends ShurikenEntity> kunaiEntityEntityType, LivingEntity shooter, Level worldIn) {
        super(kunaiEntityEntityType, shooter, worldIn);
    }

    /** @param ticks how long the blade may live, counted from now.  */
    public void setFadeAfterTicks(int ticks) {
        this.fadeAtTick = this.tickCount + Math.max(1, ticks);
    }

    /** Marks the blade as a technique's, which makes it unable to hit the one who cast it. */
    public void markTechniqueBlade() {
        this.techniqueBlade = true;
    }

    @Override
    public void tick() {
        super.tick();
        this.prevRotateTicks = this.rotateTicks;
        if (!this.inGround) {
            this.rotateTicks += 1;
        }
        if (!this.level().isClientSide && this.fadeAtTick >= 0 && this.tickCount >= this.fadeAtTick) {
            this.discard();
        }
    }

    /** A technique's blade flies through its caster: the rain must never hurt the one who called it. */
    @Override
    protected boolean canHitEntity(Entity target) {
        if (this.techniqueBlade && target == this.getOwner()) {
            return false;
        }
        return super.canHitEntity(target);
    }

    @Override
    public void setSoundEvent(SoundEvent pSound) {
        super.setSoundEvent(this.getDefaultHitGroundSoundEvent());
    }

    public int getRotateTicks() {
        return rotateTicks;
    }

    public int getPrevRotateTicks() {
        return prevRotateTicks;
    }

    public int getRotOffset() {
        return rotOffset;
    }

    @Override
    protected SoundEvent getDefaultHitGroundSoundEvent() {
        return com.sekwah.narutomod.sounds.NarutoSounds.KUNAI_THUD.get();
    }


    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }


    @Override
    protected ItemStack getPickupItem() {
        return new ItemStack(NarutoItems.SHURIKEN.get());
    }
}
