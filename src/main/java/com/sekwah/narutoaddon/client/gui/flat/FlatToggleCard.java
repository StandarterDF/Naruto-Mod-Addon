package com.sekwah.narutoaddon.client.gui.flat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/**
 * A flat card that carries a switch: the label on the left, {@code ВКЛ}/{@code ВЫКЛ} on the right.
 * Used for the general Senrigan layers and for ore cards, so "on" always means the same bright
 * frame and the same green status word.
 */
public class FlatToggleCard extends FlatCardButton {

    private final BooleanSupplier state;
    private final Runnable onToggle;
    private Component onLabel = Component.translatable("naruto.senrigan.menu.on");
    private Component offLabel = Component.translatable("naruto.senrigan.menu.off");

    public FlatToggleCard(int x, int y, int width, int height, Component message,
                          BooleanSupplier state, Runnable onToggle) {
        super(x, y, width, height, message, null);
        this.state = state;
        this.onToggle = onToggle;
    }

    /** Replaces the two status words (a screen may prefer "ВКЛ"/"ВЫКЛ" or a custom pair). */
    public FlatToggleCard setStatusLabels(Component on, Component off) {
        this.onLabel = on;
        this.offLabel = off;
        return this;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        setSelected(this.state.getAsBoolean());
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean on = this.state.getAsBoolean();
        int labelColour = !this.active ? FlatTheme.TEXT_DISABLED : FlatTheme.TEXT;
        Component status = on ? this.onLabel : this.offLabel;
        int statusWidth = minecraft.font.width(status);
        int labelRoom = Math.max(1, this.width - 16 - statusWidth - 4);
        graphics.drawString(minecraft.font, FlatTheme.fit(minecraft.font, this.getMessage().getString(), labelRoom),
                this.getX() + 8, this.getY() + (this.height - 8) / 2, labelColour, false);
        int statusColour = !this.active ? FlatTheme.TEXT_DISABLED
                : on ? FlatTheme.GOOD : FlatTheme.TEXT_MUTED;
        graphics.drawString(minecraft.font, status,
                this.getX() + this.width - 8 - statusWidth,
                this.getY() + (this.height - 8) / 2, statusColour, false);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (this.active && this.onToggle != null) {
            this.onToggle.run();
        }
    }
}
