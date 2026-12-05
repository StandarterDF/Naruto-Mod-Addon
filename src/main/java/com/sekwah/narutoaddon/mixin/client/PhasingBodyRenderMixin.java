package com.sekwah.narutoaddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sekwah.narutoaddon.client.ClientPhasing;
import com.sekwah.narutoaddon.client.PhasingRenderPass;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedList;
import java.util.List;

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
 *
 * <p>Layers are hidden by emptying {@code LivingEntityRenderer#layers} for the duration of one
 * {@code render} call instead of redirecting {@code RenderLayer#render} inside the loop. A
 * {@code @Redirect} is a single-owner injection point: any other mod redirecting the same call
 * (Apoli/Origins does exactly that with its {@code preventFeatureRendering}) wins at equal
 * priority, our redirect is reported as "skipped" and the mandatory injection check then throws
 * {@code InjectionError} during client init, taking the whole game down. The layer list itself is
 * private to the renderer instance, so temporarily clearing it conflicts with nobody and still
 * works when the loop is wrapped by another mod.</p>
 */
@Mixin(LivingEntityRenderer.class)
public abstract class PhasingBodyRenderMixin {

    @Shadow
    @Final
    protected List<RenderLayer<LivingEntity, EntityModel<LivingEntity>>> layers;

    /**
     * Layers taken away for the current {@code render} call, one entry per call so nested renders of
     * the same renderer instance stay consistent. {@code null} means "this body kept its layers".
     * {@link LinkedList} is used on purpose: it is the queue that tolerates {@code null} entries.
     * Created lazily so the mixin adds no constructor injection to the target.
     */
    @Unique
    private Deque<List<RenderLayer<LivingEntity, EntityModel<LivingEntity>>>> narutoaddon$hiddenLayers;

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
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"))
    private void narutoaddon$hideLayersOfPhasingBody(LivingEntity entity, float bodyYaw, float partialTicks,
                                                     PoseStack poseStack, MultiBufferSource buffer,
                                                     int packedLight, CallbackInfo ci) {
        if (PhasingRenderPass.inWorld()
                && entity instanceof Player player && ClientPhasing.isPhasing(player.getId())) {
            this.narutoaddon$layerStack().push(new ArrayList<>(this.layers));
            this.layers.clear();
        } else {
            this.narutoaddon$layerStack().push(null);
        }
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN"))
    private void narutoaddon$restoreLayersOfPhasingBody(LivingEntity entity, float bodyYaw, float partialTicks,
                                                        PoseStack poseStack, MultiBufferSource buffer,
                                                        int packedLight, CallbackInfo ci) {
        List<RenderLayer<LivingEntity, EntityModel<LivingEntity>>> hidden = this.narutoaddon$layerStack().poll();
        if (hidden != null) {
            this.layers.addAll(hidden);
        }
    }

    @Unique
    private Deque<List<RenderLayer<LivingEntity, EntityModel<LivingEntity>>>> narutoaddon$layerStack() {
        Deque<List<RenderLayer<LivingEntity, EntityModel<LivingEntity>>>> stack = this.narutoaddon$hiddenLayers;
        if (stack == null) {
            stack = new LinkedList<>();
            this.narutoaddon$hiddenLayers = stack;
        }
        return stack;
    }
}
