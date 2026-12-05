package com.sekwah.narutoaddon.client.gui.flat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * A text field in the flat style: a dark fill, a 1px frame that brightens while focused, and the
 * hint drawn grey when the field is empty. The widget's inner rectangle is inset from the frame so
 * the text never touches the border.
 */
public class FlatEditBox extends EditBox {

    private final int frameX;
    private final int frameY;
    private final int frameWidth;
    private final int frameHeight;

    public FlatEditBox(Font font, int x, int y, int width, int height, Component hint) {
        super(font, x + 5, y + 5, Math.max(8, width - 10), Math.max(8, height - 10), hint);
        this.frameX = x;
        this.frameY = y;
        this.frameWidth = width;
        this.frameHeight = height;
        setBordered(false);
        setTextColor(FlatTheme.TEXT);
        setHint(hint);
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int border = isFocused() ? FlatTheme.BORDER_ACTIVE : FlatTheme.BORDER;
        FlatTheme.frame(graphics, this.frameX, this.frameY, this.frameX + this.frameWidth,
                this.frameY + this.frameHeight, FlatTheme.CARD, border);
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
    }
}
