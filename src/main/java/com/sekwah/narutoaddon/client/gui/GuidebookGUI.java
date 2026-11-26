package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.guidebook.GuidebookChapters;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The journal counter, drawn as one short line in the top-right corner.
 *
 * <p>Reading a note is the only way to find out what its vague hint means, and there is no other way
 * to see how many of the 388 are left. The number comes from the player's synced journal, not from
 * the book item: a book can be lost or copied, the journal cannot.</p>
 */
public class GuidebookGUI implements PlayerGUI {

    private static final int MARGIN = 8;
    private static final int TOP = 8;
    private static final int LABEL_COLOUR = 0xFFF2F2F2;

    private final Minecraft minecraft;

    /** Cached from the client capability in tick(), because only the HUD thread draws it. */
    private int notesRead;

    public GuidebookGUI(Minecraft minecraft) {
        this.minecraft = minecraft;
    }

    @Override
    public void tick(Player player) {
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        this.notesRead = data == null ? 0 : data.getGuidebookData().readCount();
    }

    @Override
    public void render(GuiGraphics guiGraphics, Matrix4f worldMatrix, Vec3 cameraPos) {
        if (this.notesRead <= 0 || this.minecraft.font == null) {
            return;
        }
        Component line = Component.translatable("naruto.gui.guidebook.progress",
                Math.min(this.notesRead, GuidebookChapters.TOTAL_NOTES), GuidebookChapters.TOTAL_NOTES);
        int x = guiGraphics.guiWidth() - this.minecraft.font.width(line) - MARGIN;
        guiGraphics.drawString(this.minecraft.font, line, Math.max(x, MARGIN), TOP, LABEL_COLOUR, true);
    }
}
