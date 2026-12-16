package com.sekwah.narutoaddon.util;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;

public class GuiUtils {

    /** Default GUI lightmap value used by {@code GuiGraphics#drawString}. */
    private static final int GUI_LIGHT = 15728880;

    /**
     * Draws a centred string with a four-way outline.
     *
     * <p>All five passes go into the GUI vertex buffer and are flushed once, instead of five
     * separate {@code drawString} calls that each end the batch. The picture is identical to the
     * old per-pass calls; on the HUD, where several bars and counters use this every frame, cutting
     * five batch flushes down to one removes most of the surrounding draw-call overhead.</p>
     */
    public static void centeredTextOutlined(GuiGraphics guiGraphics, Font font, String text, int x, int y, int color, int backgroundColor) {
        int width = font.width(text) / 2;
        float textX = x - width;
        Matrix4f matrix = guiGraphics.pose().last().pose();
        MultiBufferSource buffer = guiGraphics.bufferSource();
        boolean bidirectional = font.isBidirectional();

        font.drawInBatch(text, textX + 1, y, backgroundColor, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, GUI_LIGHT, bidirectional);
        font.drawInBatch(text, textX - 1, y, backgroundColor, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, GUI_LIGHT, bidirectional);
        font.drawInBatch(text, textX, y + 1, backgroundColor, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, GUI_LIGHT, bidirectional);
        font.drawInBatch(text, textX, y - 1, backgroundColor, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, GUI_LIGHT, bidirectional);
        font.drawInBatch(text, textX, y, color, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, GUI_LIGHT, bidirectional);
        guiGraphics.flush();
    }

    public static void centeredText(GuiGraphics guiGraphics, Font font, Component component, int x, int y) {
        centeredText(guiGraphics, font, component, x, y, 16777215);
    }
    public static void centeredText(GuiGraphics guiGraphics, Font font, Component component, int x, int y, int color) {
        int width = font.width(component) / 2;
        guiGraphics.drawString(font, component, x - width, y, color, false);
    }

    public static void centeredText(GuiGraphics guiGraphics, Font font, String text, int x, int y, int color) {
        int width = font.width(text) / 2;
        guiGraphics.drawString(font, text, (float) x - width, (float) y, color, false);
    }
}
