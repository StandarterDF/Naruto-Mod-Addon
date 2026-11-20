package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerSentrySealNamePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * A one-field screen for naming a sentry seal, opened by right-clicking the block.
 *
 * <p>It follows the sign's pattern rather than a menu: the screen is purely client-side, and the
 * finished name travels back as one small packet. An empty field sends an empty string, which the
 * server treats as "restore the ordinary name".</p>
 */
public class SentrySealNameScreen extends Screen {

    private final BlockPos pos;
    @Nullable
    private final String initial;

    private EditBox nameField;

    public SentrySealNameScreen(BlockPos pos, @Nullable String initial) {
        super(Component.translatable("naruto.gui.sentry.name.title"));
        this.pos = pos;
        this.initial = initial;
    }

    @Override
    protected void init() {
        int left = this.width / 2 - 100;
        int top = this.height / 2 - 24;
        this.nameField = new EditBox(this.font, left, top, 200, 20,
                Component.translatable("naruto.gui.sentry.name.title"));
        this.nameField.setMaxLength(32);
        this.nameField.setValue(this.initial == null ? "" : this.initial);
        this.addRenderableWidget(this.nameField);
        this.setInitialFocus(this.nameField);

        int buttonY = top + 34;
        this.addRenderableWidget(Button.builder(
                        Component.translatable("naruto.gui.sentry.name.save"),
                        button -> this.save())
                .bounds(left, buttonY, 95, 20).build());
        this.addRenderableWidget(Button.builder(
                        Component.translatable("naruto.gui.sentry.name.cancel"),
                        button -> this.onClose())
                .bounds(left + 105, buttonY, 95, 20).build());
    }

    private void save() {
        PacketHandler.NARUTO_CHANNEL.sendToServer(
                new ServerSentrySealNamePacket(this.pos, this.nameField.getValue()));
        this.onClose();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) { // Enter / numpad Enter
            this.save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 60, 0xFFFFFF);
        graphics.drawCenteredString(this.font,
                Component.translatable("naruto.gui.sentry.name.hint"),
                this.width / 2, this.height / 2 - 46, 0xA0A0A0);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
