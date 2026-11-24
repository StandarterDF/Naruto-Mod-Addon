package com.sekwah.narutoaddon.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sekwah.narutoaddon.client.ClientBeastCarry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Draws the beast a player is carrying in their arms.
 *
 * <p>The body is not in the world, so the server sends its NBT and {@link ClientBeastCarry} rebuilds
 * a stand-in. Third person draws it after the carrier's own model, in front of the chest; the arms
 * themselves are bent by {@code CarryArmsMixin}. First person uses the very same pass Carry On uses:
 * the hand event's pose, a fixed transform in front of the eye, and the hand itself is cancelled so
 * the body is not drawn through an empty arm.</p>
 *
 * <p>The body is scaled down by its footprint, the way Carry On shrinks a carried cow: a chicken is
 * almost its own size, a horse is a compact bundle. It is placed so its centre sits at chest height
 * and its back is against the carrier, facing the same way. Its head is held straight ahead instead
 * of copying the carrier's look: a held animal that snaps its head at every mouse movement reads as
 * a twitch, not as a grip.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BeastCarryRenderEvents {

    /** Fraction of the carrier's height at which the load is centred (chest height). */
    private static final double CHEST_SHARE = 0.61d;

    /** How far the load is held out from the carrier, as a share of their width. */
    private static final double HOLD_SHARE = 0.90d;

    private BeastCarryRenderEvents() {
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) {
            return;
        }
        Entity beast = ClientBeastCarry.carried(player.getId());
        if (beast != null) {
            renderBeast(player, beast, event.getPoseStack(), event.getMultiBufferSource(),
                    event.getPackedLight(), event.getPartialTick());
        }
    }

    /**
     * Draws the carried body for one player from a pose that already sits at the carrier's feet.
     * Public because the henge renderer replaces the player's own model and cancels
     * {@link RenderPlayerEvent.Pre}, which also suppresses the matching {@code Post}; without this
     * hook a disguised carrier would lose the beast in their arms.
     */
    public static void renderCarried(AbstractClientPlayer player, PoseStack pose,
                                     MultiBufferSource buffer, int packedLight, float partial) {
        Entity beast = ClientBeastCarry.carried(player.getId());
        if (beast != null) {
            renderBeast(player, beast, pose, buffer, packedLight, partial);
        }
    }

    /**
     * First person, copied from Carry On's {@code CarriedObjectRender#drawFirstPersonEntity}: the
     * same hand pose, the same 0.8 scale, the same 180-degree turn and the same offset in front of
     * the eye. The hand event is cancelled either way, so the empty arm does not draw through the
     * body. Only the main-hand event draws; both are cancelled.
     */
    @SubscribeEvent
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        AbstractClientPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        Entity beast = ClientBeastCarry.carried(player.getId());
        if (beast == null) {
            return;
        }

        if (event.getHand() == InteractionHand.MAIN_HAND) {
            float partial = event.getPartialTick();
            // Carry On zeroes the stand-in's rotation here; the hand pose supplies the direction.
            syncStandIn(player, beast, 0.0f, partial);

            float height = beast.getBbHeight();
            float width = beast.getBbWidth();

            EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.scale(0.8f, 0.8f, 0.8f);
            pose.mulPose(Axis.YP.rotationDegrees(180.0f));
            pose.translate(0.0d, -height - 0.1d, width + 0.1d);
            dispatcher.setRenderShadow(false);
            dispatcher.render(beast, 0.0d, 0.0d, 0.0d, 0.0f, 0.0f, pose,
                    event.getMultiBufferSource(), event.getPackedLight());
            dispatcher.setRenderShadow(true);
            pose.popPose();
        }
        event.setCanceled(true);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void renderBeast(AbstractClientPlayer player, Entity beast, PoseStack pose,
                                    MultiBufferSource buffer, int packedLight, float partial) {
        if (Minecraft.getInstance().level == null) {
            return;
        }

        float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        syncStandIn(player, beast, yaw, partial);

        EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(beast);
        if (renderer == null) {
            return;
        }

        float scale = scaleFor(beast);
        float scaledHeight = beast.getBbHeight() * scale;
        float spread = beast.getBbWidth() * scale;
        float yawRadians = yaw * Mth.DEG_TO_RAD;
        float forwardX = -Mth.sin(yawRadians);
        float forwardZ = Mth.cos(yawRadians);
        double chestHeight = player.getBbHeight() * CHEST_SHARE;
        double forward = player.getBbWidth() * HOLD_SHARE + spread * 0.25d;

        pose.pushPose();
        // The pose already sits at the carrier's feet, in world-aligned axes.
        pose.translate(forwardX * forward, chestHeight - scaledHeight * 0.5d, forwardZ * forward);
        pose.scale(scale, scale, scale);
        renderer.render(beast, yaw, partial, pose, buffer, packedLight);
        pose.popPose();
    }

    /**
     * The stand-in is never ticked, so everything the renderer reads has to be copied from the
     * carrier here. Old positions are set equal to the current ones as well: a renderer that
     * interpolates from a stale {@code xOld}/{@code yOld} would make the body trail the carrier and
     * snap back once a tick.
     */
    private static void syncStandIn(AbstractClientPlayer player, Entity beast, float yaw, float partial) {
        double x = Mth.lerp(partial, player.xOld, player.getX());
        double y = Mth.lerp(partial, player.yOld, player.getY());
        double z = Mth.lerp(partial, player.zOld, player.getZ());
        beast.setPos(x, y, z);
        beast.xOld = x;
        beast.yOld = y;
        beast.zOld = z;
        beast.setDeltaMovement(0.0d, 0.0d, 0.0d);
        beast.tickCount = player.tickCount;
        beast.setYRot(yaw);
        beast.yRotO = yaw;
        if (beast instanceof LivingEntity living) {
            living.yBodyRot = yaw;
            living.yBodyRotO = yaw;
            // Straight ahead, at body level: the head must not chase the carrier's camera.
            living.setYHeadRot(yaw);
            living.yHeadRotO = yaw;
            living.setXRot(0.0f);
            living.xRotO = 0.0f;
            living.hurtTime = 0;
            living.deathTime = 0;
            living.attackAnim = 0.0f;
            living.oAttackAnim = 0.0f;
        }
    }

    /**
     * Carry On's size curve: a chicken is drawn near its own size, a cow and a horse are shrunk into
     * something that can plausibly be held. The bounds keep the load from filling the screen.
     */
    private static float scaleFor(Entity beast) {
        float footprint = beast.getBbWidth() * beast.getBbHeight();
        return Mth.clamp(0.82f - 0.09f * footprint, 0.45f, 0.85f);
    }
}
