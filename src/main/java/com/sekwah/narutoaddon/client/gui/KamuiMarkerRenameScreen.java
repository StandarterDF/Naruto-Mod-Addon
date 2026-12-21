package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.client.gui.flat.FlatCardButton;
import com.sekwah.narutoaddon.client.gui.flat.FlatEditBox;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerKamuiMarkerPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * One-field prompt for naming a Kamui travel marker, opened from the pencil button of the marker
 * manager. An empty field sends an empty name, which resets the marker to its numbered default.
 */
public class KamuiMarkerRenameScreen extends Screen {

    @Nullable
    private final Screen parent;
    private final UUID markerId;
    @Nullable
    private final String initial;

    private FlatEditBox nameField;
    private boolean emptyName;

    public KamuiMarkerRenameScreen(@Nullable Screen parent, UUID markerId, @Nullable String initial) {
        super(Component.translatable("naruto.gui.kamui.markers.rename.title"));
        this.parent = parent;
        this.markerId = markerId;
        this.initial = initial;
    }

    @Override
    protected void init() {
        int left = this.width / 2 - 100;
        int top = this.height / 2 - 24;
        this.nameField = new FlatEditBox(this.font, left, top, 200, 20,
                Component.translatable("naruto.gui.kamui.markers.rename.hint"));
        this.nameField.setMaxLength(32);
        this.nameField.setValue(this.initial == null ? "" : this.initial);
        this.nameField.setResponder(value -> this.emptyName = false);
        this.addRenderableWidget(this.nameField);
        this.setInitialFocus(this.nameField);

        int buttonY = top + 34;
        this.addRenderableWidget(new FlatCardButton(left, buttonY, 95, 20,
                Component.translatable("naruto.gui.kamui.markers.rename.save"), this::save));
        this.addRenderableWidget(new FlatCardButton(left + 105, buttonY, 95, 20,
                Component.translatable("gui.cancel"), this::onClose));
    }

    private void save() {
        String name = this.nameField.getValue() == null ? "" : this.nameField.getValue().trim();
        if (name.isEmpty()) {
            this.emptyName = true;
            return;
        }
        PacketHandler.sendToServer(new ServerKamuiMarkerPacket(
                ServerKamuiMarkerPacket.ACTION_RENAME, this.markerId, name));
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
    public void renderBackground(GuiGraphics graphics) {
        FlatTheme.overlay(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 60, 0xFFFFFF);
        graphics.drawCenteredString(this.font,
                Component.translatable("naruto.gui.kamui.markers.rename.hint"),
                this.width / 2, this.height / 2 - 46, 0xFFA0A0A0);
        if (this.emptyName) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("naruto.gui.kamui.markers.rename.empty"),
                    this.width / 2, this.height / 2 - 34, 0xFFFF5555);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}
