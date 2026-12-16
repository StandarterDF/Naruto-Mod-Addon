package com.sekwah.narutoaddon.client.gui.flat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;

/**
 * A flat slider: a one-pixel-framed dark track with a light fill up to the value and a small knob,
 * the caption drawn above it. Dragging, clicking and keyboard handling stay in
 * {@link AbstractSliderButton}; only the picture is replaced.
 */
public class FlatSlider extends AbstractSliderButton {

    private DoubleConsumer onChanged;
    private Runnable onCommit;

    public FlatSlider(int x, int y, int width, int height, double value, Component message) {
        super(x, y, width, height, message, value);
    }

    /** Called on every value change (drag, click, arrow keys). */
    public FlatSlider onChange(DoubleConsumer onChanged) {
        this.onChanged = onChanged;
        return this;
    }

    /** Called once the mouse is released, so a packet is sent for the final value only. */
    public FlatSlider onCommit(Runnable onCommit) {
        this.onCommit = onCommit;
        return this;
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        super.onRelease(mouseX, mouseY);
        if (this.onCommit != null) {
            this.onCommit.run();
        }
    }

    /** The current 0..1 value. {@code AbstractSliderButton} keeps its own field protected. */
    public double value() {
        return this.value;
    }

    /** Moves the slider from code (a preset), reporting the change like a drag would. */
    public void setValue(double value) {
        double before = this.value;
        this.value = net.minecraft.util.Mth.clamp(value, 0.0d, 1.0d);
        if (before != this.value) {
            this.applyValue();
        }
        this.updateMessage();
    }

    @Override
    protected void updateMessage() {
        // The screen owns the caption: it knows how a raw 0..1 value reads as a time of day.
    }

    @Override
    protected void applyValue() {
        if (this.onChanged != null) {
            this.onChanged.accept(this.value);
        }
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int trackTop = this.getY() + this.height - 8;
        int trackBottom = trackTop + 6;
        FlatTheme.frame(graphics, this.getX(), trackTop, this.getX() + this.width, trackBottom,
                FlatTheme.CARD, this.isFocused() ? FlatTheme.BORDER_ACTIVE : FlatTheme.BORDER);
        int inner = this.width - 2;
        int filled = (int) Math.round(inner * this.value);
        if (filled > 0) {
            graphics.fill(this.getX() + 1, trackTop + 1, this.getX() + 1 + filled, trackBottom - 1,
                    0x80555555);
        }
        int knobX = this.getX() + 1 + filled;
        graphics.fill(knobX - 2, trackTop - 1, knobX + 2, trackBottom + 1, FlatTheme.TEXT);
        graphics.drawCenteredString(Minecraft.getInstance().font, this.getMessage(),
                this.getX() + this.width / 2, this.getY() + 1, FlatTheme.TEXT);
    }
}
