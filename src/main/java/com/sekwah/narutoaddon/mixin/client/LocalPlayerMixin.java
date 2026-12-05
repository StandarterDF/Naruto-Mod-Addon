package com.sekwah.narutoaddon.mixin.client;

import com.mojang.authlib.GameProfile;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.utility.DoubleJumpAbility;
import com.sekwah.narutoaddon.capabilities.DoubleJumpData;
import com.sekwah.narutoaddon.skills.SkillEffect;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.ProfilePublicKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

import static com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA;

/**
 * Turns the jump key into a second jump, the way the technique reads: press once to leave the
 * ground, press again in the air and the body is thrown up once more.
 *
 * <p>The press is what matters here. The jump has to fire on the edge - the tick the key goes down
 * while the caster is already airborne - and not on a timer. It used to be armed with
 * {@code diffUpdateTicksClient > 5}, a leftover from the base mod that only says "the synced flag has
 * settled for five ticks"; with it, an air press made before that counter passed was simply eaten, so
 * the second jump took two or three presses before one of them landed after the fifth tick, and
 * holding the key produced a jump a quarter of a second late instead of on the press. The counter is
 * no longer consulted: the flag says whether a jump is owed, the edge says when it is spent.</p>
 *
 * <p>A held key never repeats - the edge is false for as long as it stays down - so a caster who
 * keeps jump held after leaving the ground does not fire it by accident, and {@code clientJump()}
 * clears the flag on the spot so one press can never be spent twice.</p>
 */
@Mixin(LocalPlayer.class)
public class LocalPlayerMixin extends AbstractClientPlayer {

    /** Whether the jump key was down on the previous tick, for edge detection. */
    @Unique
    private boolean narutoaddon$jumpWasDown;

    /** Whether the jump key went down this tick, read once the tick's input has been refreshed. */
    @Unique
    private boolean narutoaddon$jumpPressed;

    public LocalPlayerMixin(ClientLevel p_234112_, GameProfile p_234113_) {
        super(p_234112_, p_234113_);
    }

    /**
     * Records the jump key's edge for this tick.
     *
     * <p>Placed after {@code this.input.tick(...)} because that is what reads the keyboard into
     * {@code input.jumping}: before it the field still holds last tick's key state, and an edge taken
     * from it would fire a tick late.</p>
     */
    @Inject(method = "aiStep", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/player/Input;tick(ZF)V"))
    private void narutoaddon$trackJumpPress(CallbackInfo ci) {
        // Read through the real class rather than a shadow: the input field is declared on
        // LocalPlayer itself, one step below the class this mixin extends, and a plain reference is
        // remapped with the rest of the jar instead of depending on the refmap.
        boolean down = ((LocalPlayer) (Object) this).input.jumping;
        this.narutoaddon$jumpPressed = down && !this.narutoaddon$jumpWasDown;
        this.narutoaddon$jumpWasDown = down;
    }

    @Inject(method = "aiStep", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/player/LocalPlayer;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"))
    public void aiStep(CallbackInfo ci) {
        // The block this sits in is only reached while the jump key is held in the air, so an edge
        // here is an air press and nothing else.
        if (!this.narutoaddon$jumpPressed) {
            return;
        }
        ItemStack itemstack = this.getItemBySlot(EquipmentSlot.CHEST);
        if (!itemstack.canElytraFly(this) && !this.onGround() && !this.isFallFlying() && !this.isInWater() && !this.hasEffect(MobEffects.LEVITATION)) {
            this.getCapability(NINJA_DATA).ifPresent(ninjaData -> {
                if(!ninjaData.isNinjaModeEnabled()) {
                    return;
                }
                if (!AbilityUnlocks.isUnlocked(ninjaData, NarutoAbilities.DOUBLE_JUMP.getId())) {
                    return;
                }
                // The menu switch has to stop the hop on the client too: the server refuses the
                // packet, but the lift below is applied before it is sent, so a disabled double
                // jump still threw the body into the air with nothing behind it.
                if (ninjaData.isAbilityDisabled(NarutoAbilities.DOUBLE_JUMP.getId())) {
                    return;
                }
                // A frog has no second leap, and the server refuses the cast anyway. Applying the
                // lift here while the server kept its flag armed was the infinite frog bounce: the
                // client spent its own flag, the server never spent its copy, and stuckCheck handed
                // the jump back twenty ticks later.
                if (com.sekwah.narutoaddon.util.FrogState.wearsFrogForm(ninjaData)) {
                    return;
                }
                DoubleJumpData doubleJumpData = ninjaData.getDoubleJumpData();
                if(doubleJumpData != null) {
                    if(doubleJumpData.canDoubleJumpClient) {
                        if(ninjaData.getStamina() < DoubleJumpAbility.STAMINA_COST) {
                            this.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina", Component.translatable("ability.double_jump").withStyle(ChatFormatting.YELLOW)), true);
                            return;
                        }
                        if(ninjaData.getChakra() < DoubleJumpAbility.CHAKRA_COST) {
                            this.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra", Component.translatable("ability.double_jump").withStyle(ChatFormatting.YELLOW)), true);
                            return;
                        }
                        doubleJumpData.clientJump();
                        Vec3 movement = this.getDeltaMovement();
                        // The endurance branch turns the standard hop into a real leap: the lift is
                        // the same 0.5 by default and grows with every node bought.
                        float lift = DoubleJumpAbility.jumpLift(ninjaData)
                                * (1.0F + SkillTree.bonus(ninjaData.getSkillData().getUnlocked(),
                                        SkillEffect.DOUBLE_JUMP_POWER));
                        this.lerpMotion(movement.x, lift, movement.z);
                        NarutoAbilities.triggerAbility(NarutoAbilities.DOUBLE_JUMP.getId());
                    }
                }
            });
        }
    }

}
