package com.sekwah.narutoaddon.client.gui.flat;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * The shared scrolling viewport: a rectangle, a content height, a pixel offset and a thin scrollbar.
 *
 * <p>Screens place their own cards at {@code baseY - offset()} and draw them between
 * {@link #begin} and {@link #end}, so rows outside the rectangle are clipped by the scissor instead
 * of spilling over the title or off the bottom. Clicks are only routed while the pointer is inside
 * {@link #contains}, which is what keeps a card scrolled out of sight from being pressed.</p>
 */
public final class FlatScrollArea {

    private int x;
    private int y;
    private int width;
    private int height;
    private int contentHeight;
    private int offset;

    public FlatScrollArea setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        return this;
    }

    public FlatScrollArea setContentHeight(int contentHeight) {
        this.contentHeight = contentHeight;
        clamp();
        return this;
    }

    public int offset() {
        return this.offset;
    }

    public int maxOffset() {
        return Math.max(0, this.contentHeight - this.height);
    }

    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= this.x && mouseX < this.x + this.width
                && mouseY >= this.y && mouseY < this.y + this.height;
    }

    /** Wheel delta as Minecraft reports it; scrolls up when positive. */
    public boolean scroll(double delta) {
        if (maxOffset() <= 0) {
            this.offset = 0;
            return false;
        }
        this.offset = Mth.clamp(this.offset - (int) Math.round(delta * 18.0d), 0, maxOffset());
        return true;
    }

    public void clamp() {
        this.offset = Mth.clamp(this.offset, 0, maxOffset());
    }

    /** Jumps to a pixel offset, clamped to the scrollable range. */
    public void setOffset(int offset) {
        this.offset = Mth.clamp(offset, 0, maxOffset());
    }

    public void begin(GuiGraphics graphics) {
        graphics.enableScissor(this.x, this.y, this.x + this.width, this.y + this.height);
    }

    public void end(GuiGraphics graphics) {
        graphics.disableScissor();
    }

    public void renderScrollbar(GuiGraphics graphics) {
        FlatTheme.scrollbar(graphics, this.x + this.width + 3, this.y, this.height, this.offset,
                maxOffset());
    }

    public int x() {
        return this.x;
    }

    public int y() {
        return this.y;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }
}
