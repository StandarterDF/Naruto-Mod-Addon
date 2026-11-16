package com.sekwah.narutoaddon.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.sekwah.narutoaddon.client.ClientMorphData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What the caster sees while their mind is inside another body: the rim closing in and a countdown.
 *
 * <p>The transfer has a deadline the player could not read anywhere - not in the health bar, which is
 * the body's now, and not in chat, which has scrolled away within seconds. The vignette makes the
 * state impossible to miss without covering the middle of the screen, and darkens as the hold runs
 * out.</p>
 *
 * <p>The countdown borrows the experience bar: the number sits in the level slot and the bar fills
 * with the time left. That row is between the hearts and the hotbar, so a body with three rows of
 * hearts cannot push the timer off the screen or lay text over the health. Experience is blocked
 * while a body is worn (see the manager), so the borrowed bar hides nothing the player could use.</p>
 *
 * <p>Everything is drawn from the client's own copy of the timer, which the server refreshes a few
 * times a second and the client ticks down in between. When the hold ends - for any reason - the
 * morph is cleared and the rim, the bar and the number vanish with it.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MindTransferHud {

    private static final ResourceLocation VIGNETTE =
            new ResourceLocation("narutoaddon", "textures/gui/mind_vignette.png");

    private static final int LABEL_COLOUR = 0xFF7CFC6B;
    private static final int URGENT_COLOUR = 0xFFFF6060;

    /** The vanilla experience bar is 182 pixels wide and starts at half-width minus 91. */
    private static final int BAR_WIDTH = 182;

    /** Below this many ticks (five seconds) the line turns red and the rim starts to pulse. */
    private static final int URGENT_TICKS = 100;

    /** Barely visible at the start, unmistakable at the end. */
    private static final float BASE_ALPHA = 0.22f;
    private static final float MAX_ALPHA = 0.78f;

    private MindTransferHud() {
    }

    @SubscribeEvent
    public static void renderVignette(RenderGuiEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || minecraft.options.hideGui
                || !ClientMorphData.has(minecraft.player.getId())) {
            return;
        }
        int remaining = ClientMorphData.remainingTicks();
        int total = ClientMorphData.totalTicks();
        if (remaining <= 0 || total <= 0) {
            return;
        }
        float left = Mth.clamp(remaining / (float) total, 0f, 1f);
        float urgency = 1f - left;
        float alpha = BASE_ALPHA + (MAX_ALPHA - BASE_ALPHA) * urgency * urgency;
        if (remaining < URGENT_TICKS) {
            float pulse = 0.5f + 0.5f * Mth.sin(minecraft.level.getGameTime() * 0.45f);
            alpha += 0.10f * pulse * (1f - remaining / (float) URGENT_TICKS);
        }
        alpha = Mth.clamp(alpha, 0f, MAX_ALPHA);

        GuiGraphics graphics = event.getGuiGraphics();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
        graphics.blit(VIGNETTE, 0, 0, graphics.guiWidth(), graphics.guiHeight(),
                0f, 0f, 512, 512, 512, 512);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    @SubscribeEvent
    public static void hideVanillaExperience(RenderGuiOverlayEvent.Pre event) {
        // The bar and the level slot are borrowed for the countdown while the body is worn: the
        // player cannot earn experience as a mob anyway (see the manager), so nothing is hidden.
        if (!isMorphed()) {
            return;
        }
        if (event.getOverlay() == VanillaGuiOverlay.EXPERIENCE_BAR.type()) {
            event.setCanceled(true);
        }
    }

    /** The two-line start hint: what body this is, and what the buttons do. */
    @SubscribeEvent
    public static void renderHint(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type() || !ClientMorphData.isHintVisible()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        GuiGraphics graphics = event.getGuiGraphics();
        int width = graphics.guiWidth();

        String type = ClientMorphData.type(minecraft.player.getId());
        Component body = net.minecraft.world.entity.EntityType.byString(type)
                .<Component>map(entityType -> Component.translatable(entityType.getDescriptionId()))
                .orElse(Component.translatable("narutoaddon:mind_transfer"));
        Component first = Component.translatable("naruto.gui.mind_transfer.hint_body", body);
        Component second = Component.translatable("naruto.gui.mind_transfer.hint_use");

        int firstWidth = minecraft.font.width(first);
        int secondWidth = minecraft.font.width(second);
        int boxWidth = Math.max(firstWidth, secondWidth);
        int y = 8;
        graphics.fill(width / 2 - boxWidth / 2 - 4, y - 3, width / 2 + boxWidth / 2 + 4, y + 22, 0x50000000);
        graphics.drawString(minecraft.font, first, width / 2 - firstWidth / 2, y, 0xFFFFFFFF, true);
        graphics.drawString(minecraft.font, second, width / 2 - secondWidth / 2, y + 12, 0xFFE7D9FF, true);
    }

    @SubscribeEvent
    public static void renderTimer(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type() || !isMorphed()) {
            return;
        }
        int total = ClientMorphData.totalTicks();
        if (total <= 0) {
            // The morph packet can beat the first timer packet by a tick; show nothing until then.
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        GuiGraphics graphics = event.getGuiGraphics();
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();

        int remaining = ClientMorphData.remainingTicks();
        boolean urgent = remaining < URGENT_TICKS;
        int colour = urgent ? URGENT_COLOUR : LABEL_COLOUR;
        float left = Mth.clamp(remaining / (float) total, 0f, 1f);

        // The vanilla experience bar lives between the hearts and the hotbar, so nothing here can
        // ever sit on the health rows no matter how many of them the body has.
        int barX = width / 2 - BAR_WIDTH / 2;
        int barY = height - 29;
        graphics.fill(barX, barY, barX + BAR_WIDTH, barY + 5, 0xA0000000);
        graphics.fill(barX + 1, barY + 1, barX + BAR_WIDTH - 1, barY + 4, 0x50000000);
        if (remaining > 0) {
            graphics.fill(barX + 1, barY + 1,
                    barX + 1 + Math.max(1, Math.round((BAR_WIDTH - 2) * left)), barY + 4, colour);
        }

        // The number sits in the level slot, in the gap between the two halves of the hearts row.
        String seconds = Integer.toString(remaining <= 0 ? 0 : (remaining + 19) / 20);
        graphics.drawString(minecraft.font, seconds, width / 2 - minecraft.font.width(seconds) / 2,
                height - 31, colour, true);
    }

    /** @return whether the local player is wearing a body and the countdown is live. */
    private static boolean isMorphed() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.level != null && !minecraft.options.hideGui
                && ClientMorphData.has(minecraft.player.getId());
    }
}
