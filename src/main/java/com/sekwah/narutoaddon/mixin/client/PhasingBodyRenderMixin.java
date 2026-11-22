package com.sekwah.narutoaddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sekwah.narutoaddon.client.ClientPhasing;
import com.sekwah.narutoaddon.client.PhasingRenderPass;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Draws a phasing body as smoke instead of a solid player standing inside a wall.
 *
 * <p>Vanilla has no "is out of phase" concept: {@code noPhysics} is not read by any renderer, so the
 * caster and everybody else saw a fully opaque model with armour, held items and the addon's aura
 * shell on it, clipping through the stone it was walking through. The server broadcasts the stance
 * ({@code network/PhasingBroadcast}) and this mixin borrows vanilla's own ghost path:</p>
 *
 * <ul>
 *     <li>reporting the body as "not fully visible" makes {@code LivingEntityRenderer#render} take
 *     the {@code itemEntityTranslucentCull} branch and draw the model at 0.15 alpha - exactly how
 *     vanilla shows a body only a spectator could see;</li>
 *     <li>the render layers are skipped, because they are drawn by a separate loop at full opacity
 *     and their own {@code isInvisible()} checks do not know about the stance. Vanilla skips layers
 *     for spectators for the same reason.</li>
 * </ul>
 *
 * <p>Nothing here touches {@code Entity#isInvisible()}: setting that would make
 * {@code isInvisibleTo} true as well, and vanilla would then skip the body entirely instead of
 * drawing it translucent.</p>
 *
 * <p>The ghost is a world look only: the inventory preview and other GUI entity renders go through
 * the same method, so the flag is gated on {@code PhasingRenderPass#inWorld()} and the armour keeps
 * showing there.</p>
 */
@Mixin(LivingEntityRenderer.class)
public abstract class PhasingBodyRenderMixin {

    @Inject(method = "isBodyVisible(Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$ghostPhasingBody(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (PhasingRenderPass.inWorld()
                && entity instanceof Player player && ClientPhasing.isPhasing(player.getId())) {
            cir.setReturnValue(false);
        }
    }

    /**
     * Armour, held items, capes, elytra and the addon's aura shell are separate render layers and are
     * drawn at full opacity. A ghost body must not wear solid gear, so they are dropped while the
     * stance is up.
     */
    @Redirect(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private void narutoaddon$skipLayersOfPhasingBody(RenderLayer layer, PoseStack poseStack,
                                                     MultiBufferSource buffer, int packedLight,
                                                     Entity entity, float limbSwing, float limbSwingAmount,
                                                     float partialTicks, float ageInTicks,
                                                     float netHeadYaw, float headPitch) {
        if (PhasingRenderPass.inWorld()
                && entity instanceof Player player && ClientPhasing.isPhasing(player.getId())) {
            return;
        }
        layer.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount, partialTicks,
                ageInTicks, netHeadYaw, headPitch);
    }
}
