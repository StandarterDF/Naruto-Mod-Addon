package com.sekwah.narutoaddon.client.gui.flat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * A flat, dark card that acts as a button: no vanilla bevel, a 1px frame and a clear hover/active
 * state. It is the single button used by the reworked menus, so a "Готово" at the bottom of one
 * screen looks exactly like a tab or a weather card on another.
 *
 * <p>Subclasses may override {@link #renderContent} to draw an icon, a second line or a status word
 * inside the frame; the frame itself, the hover logic and the click routing stay here.</p>
 */
public class FlatCardButton extends AbstractWidget {

    private final Runnable onPress;
    private boolean selected;
    private int accent = FlatTheme.ACCENT;

    public FlatCardButton(int x, int y, int width, int height, Component message, Runnable onPress) {
        super(x, y, width, height, message);
        this.onPress = onPress;
    }

    /** Marks the card as the active one of its group: an accent frame and a slightly warmer fill. */
    public FlatCardButton setSelected(boolean selected) {
        this.selected = selected;
        return this;
    }

    public boolean isSelected() {
        return this.selected;
    }

    /** Lets a screen use a different accent for one group without changing the palette. */
    public FlatCardButton setAccent(int accent) {
        this.accent = accent;
        return this;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean enabled = this.active;
        boolean hovered = enabled && this.isHovered;
        int background;
        int border;
        if (!enabled) {
            background = FlatTheme.CARD_DISABLED;
            border = FlatTheme.BORDER_DISABLED;
        } else if (this.selected) {
            background = hovered ? FlatTheme.CARD_HOVER : FlatTheme.CARD_ACTIVE;
            border = this.accent;
        } else if (hovered) {
            background = FlatTheme.CARD_HOVER;
            border = FlatTheme.BORDER_HOVER;
        } else {
            background = FlatTheme.CARD;
            border = FlatTheme.BORDER;
        }
        FlatTheme.frame(graphics, this.getX(), this.getY(), this.getX() + this.width,
                this.getY() + this.height, background, border);
        this.renderContent(graphics, mouseX, mouseY);
    }

    /** Draws what sits inside the frame. Default: the message, centred and muted when disabled. */
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        int colour = this.active ? (this.selected ? FlatTheme.TEXT : FlatTheme.TEXT_MUTED)
                : FlatTheme.TEXT_DISABLED;
        net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
        String label = FlatTheme.fit(font, this.getMessage().getString(), Math.max(1, this.width - 4));
        graphics.drawCenteredString(font, label,
                this.getX() + this.width / 2, this.getY() + (this.height - 8) / 2, colour);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (this.onPress != null) {
            this.onPress.run();
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
