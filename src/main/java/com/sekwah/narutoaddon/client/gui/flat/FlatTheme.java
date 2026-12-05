package com.sekwah.narutoaddon.client.gui.flat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The one palette and the small drawing helpers every reworked screen shares.
 *
 * <p>The colours are lifted from the Kamui travel menu, the screen the rest of the menus are being
 * brought in line with: a near-black translucent card ({@code 0xA0101010}), a one-pixel grey frame
 * ({@code 0xFF3A3A3A}), a white title scaled up above the content and a muted grey second line. The
 * accent is the Sharingan red the Kamui cards light up with on hover, so "active" and "hovered" read
 * the same way across every menu.</p>
 */
public final class FlatTheme {

    /** Full-screen scrim drawn instead of the vanilla dirt-gradient background. */
    public static final int OVERLAY = 0xC4000000;

    public static final int CARD = 0xA0101010;
    public static final int CARD_HOVER = 0xC0202020;
    public static final int CARD_ACTIVE = 0xB02A1414;
    public static final int CARD_DISABLED = 0x70101010;

    public static final int BORDER = 0xFF3A3A3A;
    public static final int BORDER_HOVER = 0xFFE6E6E6;
    public static final int BORDER_ACTIVE = 0xFFD9524E;
    public static final int BORDER_DISABLED = 0x40808080;

    public static final int TEXT = 0xFFFFFFFF;
    public static final int TEXT_MUTED = 0xFFA0A0A0;
    public static final int TEXT_DISABLED = 0xFF707070;
    public static final int ACCENT = 0xFFD9524E;
    public static final int GOOD = 0xFF7FF07F;

    /** How much the title is enlarged above the body text. */
    public static final float TITLE_SCALE = 1.4f;

    private FlatTheme() {
    }

    /** The dark scrim every screen paints before its widgets. */
    public static void overlay(GuiGraphics graphics) {
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), OVERLAY);
    }

    /** A 1px frame with a flat fill, the building block of every card and panel. */
    public static void frame(GuiGraphics graphics, int left, int top, int right, int bottom,
                             int background, int border) {
        graphics.fill(left, top, right, bottom, background);
        graphics.fill(left, top, right, top + 1, border);
        graphics.fill(left, bottom - 1, right, bottom, border);
        graphics.fill(left, top, left + 1, bottom, border);
        graphics.fill(right - 1, top, right, bottom, border);
    }

    /** Scaled, centred white title; {@code y} is the top of the text block. */
    public static void title(GuiGraphics graphics, Font font, int screenWidth, int y, Component title) {
        graphics.pose().pushPose();
        graphics.pose().translate(screenWidth / 2.0f, y, 0.0f);
        graphics.pose().scale(TITLE_SCALE, TITLE_SCALE, 1.0f);
        graphics.drawCenteredString(font, title, 0, 0, TEXT);
        graphics.pose().popPose();
    }

    /** Muted, centred second line under the title. */
    public static void subtitle(GuiGraphics graphics, Font font, int screenWidth, int y, Component text) {
        graphics.drawCenteredString(font, text, screenWidth / 2, y, TEXT_MUTED);
    }

    /** Clips a line to the width, ending it with an ellipsis. */
    public static String fit(Font font, String text, int maxWidth) {
        if (maxWidth <= 0 || font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "\u2026";
        int room = Math.max(0, maxWidth - font.width(ellipsis));
        return font.plainSubstrByWidth(text, room) + ellipsis;
    }

    /** The thin scrollbar used by every scrolling grid: a dark track and a light thumb. */
    public static void scrollbar(GuiGraphics graphics, int x, int y, int height, int offset, int maxOffset) {
        graphics.fill(x, y, x + 2, y + height, 0x40000000);
        if (maxOffset <= 0) {
            return;
        }
        int thumb = Math.max(12, (int) ((long) height * height / (height + maxOffset)));
        int travel = height - thumb;
        int thumbY = y + (travel <= 0 ? 0 : travel * offset / maxOffset);
        graphics.fill(x, thumbY, x + 2, thumbY + thumb, 0x80FFFFFF);
    }
}
