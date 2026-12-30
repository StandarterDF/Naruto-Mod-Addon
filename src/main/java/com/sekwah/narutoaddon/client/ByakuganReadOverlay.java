package com.sekwah.narutoaddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side overlay for the Byakugan: while the eye is open every living body inside its vision
 * bubble carries three small lines above its head - name and health, armour, and the effects running
 * through it. Drawn in the world as a billboard, so it reads through walls the same way the eye sees
 * through them. Nothing here touches the server or the world model.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ByakuganReadOverlay {

    /** A light grey for the effect line. */
    private static final int EFFECTS_COLOUR = 0xFFCCCCCC;

    /** Built text lines per entity, refreshed once per game tick instead of every frame. */
    private static final Map<Integer, Card> CARDS = new HashMap<>();
    private static int frameStamp;

    private ByakuganReadOverlay() {
    }

    /** The rendered lines of one body for one tick. */
    private static final class Card {

        final LivingEntity owner;
        final long tick;
        final String line1;
        final String line2;
        final String line3;
        final int width1;
        final int width2;
        final int width3;
        int stamp;

        Card(LivingEntity owner, long tick, String line1, String line2, String line3,
             int width1, int width2, int width3, int stamp) {
            this.owner = owner;
            this.tick = tick;
            this.line1 = line1;
            this.line2 = line2;
            this.line3 = line3;
            this.width1 = width1;
            this.width2 = width2;
            this.width3 = width3;
            this.stamp = stamp;
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        Player player = mc.player;
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null || !ByakuganAbility.isActive(data)) {
            if (!CARDS.isEmpty()) {
                CARDS.clear();
            }
            return;
        }

        float radius = ByakuganAbility.visionRadius(data);
        double radiusSqr = (double) radius * radius;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        Font font = mc.font;
        long tick = mc.level.getGameTime();
        int stamp = ++frameStamp;

        for (LivingEntity entity : ClientSensingData.sensed().keySet()) {
            if (entity == player || entity.isRemoved() || entity.distanceToSqr(player) > radiusSqr) {
                continue;
            }

            Card card = CARDS.get(entity.getId());
            if (card == null || card.owner != entity || card.tick != tick) {
                card = buildCard(entity, tick, font, stamp);
                CARDS.put(entity.getId(), card);
            } else {
                card.stamp = stamp;
            }

            // Same rule as the Senrigan card: the lines run downward from the anchor, so the anchor
            // sits a whole card height above the head instead of planting the first line on it.
            float cardHeight = (2 + (card.line3.isEmpty() ? 0 : 1)) * font.lineHeight;
            // Same interpolation the level's entity pass uses (xOld -> current position): entity.getX()
            // only advances once per tick, which would leave the card stepping at 20 Hz behind a model
            // that renders smoothly at the game's frame rate.
            double ex = Mth.lerp(partial, entity.xOld, entity.getX());
            double ey = Mth.lerp(partial, entity.yOld, entity.getY());
            double ez = Mth.lerp(partial, entity.zOld, entity.getZ());
            double dx = ex - cam.x;
            double dy = ey + entity.getBbHeight() + 0.35D + cardHeight * 0.025D - cam.y;
            double dz = ez - cam.z;

            poseStack.pushPose();
            poseStack.translate((float) dx, (float) dy, (float) dz);
            poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            poseStack.scale(-0.025f, -0.025f, 0.025f);

            font.drawInBatch(card.line1, -card.width1 / 2f, 0f, 0xFFFFFFFF, false,
                    poseStack.last().pose(), buffer, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
            font.drawInBatch(card.line2, -card.width2 / 2f, (float) font.lineHeight, 0xFF66D9FF, false,
                    poseStack.last().pose(), buffer, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
            if (!card.line3.isEmpty()) {
                font.drawInBatch(card.line3, -card.width3 / 2f, (float) (font.lineHeight * 2), EFFECTS_COLOUR,
                        false, poseStack.last().pose(), buffer, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
            }

            poseStack.popPose();
        }

        if (!CARDS.isEmpty()) {
            CARDS.entrySet().removeIf(entry -> entry.getValue().stamp != stamp);
        }
        buffer.endBatch();
    }

    private static Card buildCard(LivingEntity entity, long tick, Font font, int stamp) {
        String revealed = ClientMobHengeData.trueName(entity.getId());
        String name = revealed.isEmpty() ? entity.getDisplayName().getString() : revealed;
        String line1 = name
                + String.format(" %.1f / %.1f", entity.getHealth(), entity.getMaxHealth());
        String line2 = Component.translatable("naruto.gui.byakugan.armor",
                entity.getArmorValue()).getString();

        StringBuilder effects = new StringBuilder();
        int effectCount = 0;
        for (MobEffectInstance effect : entity.getActiveEffects()) {
            if (effectCount >= 4) {
                break;
            }
            if (effectCount > 0) {
                effects.append(", ");
            }
            effects.append(effect.getEffect().getDisplayName().getString())
                    .append(" ").append(effect.getAmplifier() + 1);
            effectCount++;
        }
        String line3 = effects.toString();
        return new Card(entity, tick, line1, line2, line3,
                font.width(line1), font.width(line2), line3.isEmpty() ? 0 : font.width(line3), stamp);
    }
}