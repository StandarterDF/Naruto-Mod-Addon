package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.client.ClientFriendsData;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerFriendActionPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundFriendsPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The friends screen, opened from the skill menu.
 *
 * <p>It is one scrollable page with three lists: requests waiting for an answer at the top,
 * requests the caster is still waiting on, and the accepted friends. Each row carries the one
 * action that makes sense for it, drawn as a clickable word instead of a widget, because the rows
 * themselves scroll and a screen full of floating buttons would scroll badly.</p>
 *
 * <p>Nothing here decides anything: a click is only a request to the server, which validates it and
 * sends the whole list back. The screen is redrawn from {@link ClientFriendsData}, so it always
 * shows what the server has actually agreed to.</p>
 */
public class FriendsScreen extends Screen {

    private static final int PANEL_WIDTH = 380;
    /** Free space kept between the panel and the window edge when the window is narrower than the panel. */
    private static final int PANEL_MARGIN = 8;
    private static final int HEADER_HEIGHT = 18;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 2;

    /** Widest the name field ever gets; it shrinks with the panel on a narrow window. */
    private static final int NAME_FIELD_WIDTH = 190;
    private static final int ADD_BUTTON_WIDTH = 70;
    /** Space between the name field and the add button, and the panel's inner padding. */
    private static final int ADD_ROW_GAP = 8;
    private static final int PANEL_PADDING = 12;

    /** Free space between the right edge of a row and the action word, so it does not hug the border. */
    private static final int ACTION_INSET = 12;
    /** Free space between the action word and its hover/click box, so the highlight breathes a little. */
    private static final int ACTION_HIT_PAD = 4;
    /** Skin head shown at the start of every row, the same way the Kamui travel menu shows it. */
    private static final int HEAD_SIZE = 14;
    /** Space between the row edge and the head, and between the head and the name. */
    private static final int HEAD_PADDING = 3;
    private static final int HEAD_GAP = 4;

    private final Screen parent;

    private EditBox nameField;
    private Button addButton;

    private double scroll;

    /** The revision of {@link ClientFriendsData} the scroll was last clamped against. */
    private int seenRevision = -1;

    /** Clickable words built while drawing, so a scrolled row knows where it actually is. */
    private final List<Hit> hits = new ArrayList<>();

    public FriendsScreen(Screen parent) {
        super(Component.translatable("naruto.friends.title"));
        this.parent = parent;
    }

    private int panelWidth() {
        // As wide as the panel wants, but never wider than the window: at 320 px the old fixed
        // 380 px panel pushed the action words and the add button off the right edge.
        int available = this.width - PANEL_MARGIN * 2;
        return Math.max(Math.min(160, this.width), Math.min(PANEL_WIDTH, available));
    }

    private int left() {
        return this.width / 2 - this.panelWidth() / 2;
    }

    private int top() {
        return 24;
    }

    private int panelBottom() {
        return this.height - 32;
    }

    private int contentTop() {
        return this.top() + 62;
    }

    @Override
    protected void init() {
        int left = this.left();
        int top = this.top();
        int panelWidth = this.panelWidth();
        // The add row keeps its old size on a wide panel and gives width back to the button first
        // when the panel shrinks, so nothing is pushed past the right edge.
        int fieldWidth = Math.max(60, Math.min(NAME_FIELD_WIDTH,
                panelWidth - PANEL_PADDING * 2 - ADD_ROW_GAP - ADD_BUTTON_WIDTH));
        this.nameField = new EditBox(this.font, left + PANEL_PADDING, top + 36, fieldWidth, 20,
                Component.translatable("naruto.friends.add.hint"));
        this.nameField.setMaxLength(16);
        this.nameField.setHint(Component.translatable("naruto.friends.add.hint"));
        this.addRenderableWidget(this.nameField);

        this.addButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("naruto.friends.add"),
                        button -> this.sendRequest())
                .pos(left + PANEL_PADDING + fieldWidth + ADD_ROW_GAP, top + 36)
                .size(ADD_BUTTON_WIDTH, 20).build());

        this.clampScroll();
    }

    /** Sends the typed name to the server. The field is cleared so the same request is not sent twice. */
    private void sendRequest() {
        if (this.nameField == null) {
            return;
        }
        String name = this.nameField.getValue().trim();
        if (name.isEmpty()) {
            return;
        }
        PacketHandler.sendToServer(ServerFriendActionPacket.request(name));
        this.nameField.setValue("");
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        for (Hit hit : this.hits) {
            if (hit.contains(mouseX, mouseY)) {
                PacketHandler.sendToServer(new ServerFriendActionPacket(hit.action(), hit.target(), ""));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        double max = this.maxScroll();
        if (max <= 0) {
            this.scroll = 0;
            return false;
        }
        this.scroll = Mth.clamp(this.scroll - delta * 18.0d, 0.0d, max);
        return true;
    }

    @Override
    public void tick() {
        // The lists can shrink between frames (an accepted request, a removed friend, a fresh
        // snapshot), which leaves the scroll past the end; putting it back here keeps the screen
        // from showing an empty page over a short list.
        if (this.seenRevision != ClientFriendsData.revision()) {
            this.seenRevision = ClientFriendsData.revision();
            // Clickable words were built for the old rows; rebuilding them next frame is enough,
            // but a click in between must not act on a row that no longer exists.
            this.hits.clear();
        }
        this.clampScroll();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.nameField != null && this.nameField.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                this.sendRequest();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private int contentHeight() {
        int height = 0;
        height += this.sectionHeight(ClientFriendsData.incoming());
        height += this.sectionHeight(ClientFriendsData.outgoing());
        height += this.sectionHeight(ClientFriendsData.friends());
        return height;
    }

    /** Height of the part of the page that is actually visible between the toolbar and the bottom. */
    private int viewHeight() {
        return this.panelBottom() - this.contentTop() - 6;
    }

    /** How far the page can be scrolled; zero when everything already fits. */
    private double maxScroll() {
        return Math.max(0, this.contentHeight() - this.viewHeight());
    }

    /** Puts the scroll back inside the page after the window, the data or the list size changed. */
    private void clampScroll() {
        this.scroll = Mth.clamp(this.scroll, 0.0d, this.maxScroll());
    }

    private int sectionHeight(List<ClientboundFriendsPacket.Entry> entries) {
        return HEADER_HEIGHT + Math.max(1, entries.size()) * (ROW_HEIGHT + ROW_GAP);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics);
        this.hits.clear();
        this.clampScroll();

        int left = this.left();
        int top = this.top();
        int right = left + this.panelWidth();
        int bottom = this.panelBottom();

        guiGraphics.fill(left, top, right, bottom, 0xC0101010);
        guiGraphics.fill(left, top, right, top + 1, 0xFF585858);
        guiGraphics.fill(left, bottom - 1, right, bottom, 0xFF585858);
        guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, top + 10, 0xFFFFFF);
        guiGraphics.drawString(this.font, Component.translatable("naruto.friends.add.label"),
                left + 12, top + 24, 0xFFD37F, false);

        int y = this.contentTop() - (int) this.scroll;
        int viewTop = this.contentTop();
        int viewBottom = bottom - 6;
        y = this.drawSection(guiGraphics, left + 12, right - 12, y, viewTop, viewBottom, mouseX, mouseY,
                "naruto.friends.section.incoming", ClientFriendsData.incoming(), Action.ACCEPT);
        y = this.drawSection(guiGraphics, left + 12, right - 12, y, viewTop, viewBottom, mouseX, mouseY,
                "naruto.friends.section.outgoing", ClientFriendsData.outgoing(), Action.CANCEL);
        this.drawSection(guiGraphics, left + 12, right - 12, y, viewTop, viewBottom, mouseX, mouseY,
                "naruto.friends.section.friends", ClientFriendsData.friends(), Action.REMOVE);

        if (this.contentHeight() > viewBottom - viewTop) {
            guiGraphics.drawString(this.font, Component.translatable("naruto.friends.scroll"),
                    left + 12, bottom - 14, 0x808080, false);
        }

        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    /**
     * Draws one list and returns the y the next one starts at. Rows outside the view are skipped
     * before they cost anything, and a skipped row leaves no clickable area behind.
     */
    private int drawSection(GuiGraphics guiGraphics, int left, int right, int y, int viewTop, int viewBottom,
                            int mouseX, int mouseY, String headerKey,
                            List<ClientboundFriendsPacket.Entry> entries, Action action) {
        if (y + HEADER_HEIGHT > viewTop && y < viewBottom) {
            guiGraphics.drawString(this.font, Component.translatable(headerKey), left, y + 4,
                    ChatFormatting.GOLD.getColor(), false);
        }
        y += HEADER_HEIGHT;
        if (entries.isEmpty()) {
            if (y + ROW_HEIGHT > viewTop && y < viewBottom) {
                guiGraphics.drawString(this.font, Component.translatable("naruto.friends.empty"),
                        left + 6, y + 6, 0x707070, false);
            }
            return y + ROW_HEIGHT + ROW_GAP;
        }
        for (ClientboundFriendsPacket.Entry entry : entries) {
            int rowBottom = y + ROW_HEIGHT;
            if (rowBottom > viewTop && y < viewBottom) {
                boolean rowHovered = mouseX >= left && mouseX < right && mouseY >= y && mouseY < rowBottom;
                guiGraphics.fill(left, y, right, rowBottom, rowHovered ? 0x50FFFFFF : 0x30FFFFFF);
                int headX = left + HEAD_PADDING;
                int headY = y + (ROW_HEIGHT - HEAD_SIZE) / 2;
                PlayerFaceRenderer.draw(guiGraphics, skinFor(entry.id()), headX, headY, HEAD_SIZE);
                guiGraphics.drawString(this.font, entry.name(),
                        headX + HEAD_SIZE + HEAD_GAP, y + 6, 0xFFFFFF, false);
                int actionX = this.drawAction(guiGraphics, right, y, action, entry.id(), mouseX, mouseY);
                if (action == Action.ACCEPT) {
                    this.drawActionAt(guiGraphics, actionX - 8, y, "naruto.friends.decline",
                            0xFF7070, ServerFriendActionPacket.DECLINE, entry.id(), mouseX, mouseY);
                }
            }
            y += ROW_HEIGHT + ROW_GAP;
        }
        return y;
    }

    /** Draws the primary action on a row and registers its click area. */
    private int drawAction(GuiGraphics guiGraphics, int right, int y, Action action, UUID target,
                           int mouseX, int mouseY) {
        String key = switch (action) {
            case ACCEPT -> "naruto.friends.accept";
            case CANCEL -> "naruto.friends.cancel";
            case REMOVE -> "naruto.friends.remove";
        };
        int colour = action == Action.ACCEPT ? 0x7FF07F : 0xFF9070;
        int width = this.font.width(Component.translatable(key));
        int x = right - ACTION_INSET - width;
        byte packetAction = switch (action) {
            case ACCEPT -> ServerFriendActionPacket.ACCEPT;
            case CANCEL -> ServerFriendActionPacket.CANCEL;
            case REMOVE -> ServerFriendActionPacket.REMOVE;
        };
        this.drawActionWord(guiGraphics, key, x, y, width, colour, packetAction, target, mouseX, mouseY);
        return x;
    }

    /** Adds the decline word to the left of the accept word on an incoming request. */
    private void drawActionAt(GuiGraphics guiGraphics, int right, int y, String key, int colour,
                              byte action, UUID target, int mouseX, int mouseY) {
        int width = this.font.width(Component.translatable(key));
        int x = Math.max(this.left() + 6, right - width);
        this.drawActionWord(guiGraphics, key, x, y, width, colour, action, target, mouseX, mouseY);
    }

    /**
     * Draws one clickable word, brightening it and underlining it while the pointer is over it so the
     * row action reads as a button without turning into a widget that would have to scroll.
     */
    private void drawActionWord(GuiGraphics guiGraphics, String key, int x, int y, int width, int colour,
                                byte action, UUID target, int mouseX, int mouseY) {
        int x1 = x - ACTION_HIT_PAD;
        int x2 = x + width + ACTION_HIT_PAD;
        boolean hovered = mouseX >= x1 && mouseX < x2 && mouseY >= y && mouseY < y + ROW_HEIGHT;
        int textColour = hovered ? brighten(colour) : colour;
        guiGraphics.drawString(this.font, Component.translatable(key), x, y + 6, textColour, false);
        if (hovered) {
            guiGraphics.fill(x, y + 16, x + width, y + 17, textColour);
        }
        this.hits.add(new Hit(action, target, x1, y, x2, y + ROW_HEIGHT));
    }

    /** Pushes a colour towards white, used for hover text. */
    private static int brighten(int colour) {
        int r = Math.min(255, ((colour >> 16) & 0xFF) + 0x40);
        int g = Math.min(255, ((colour >> 8) & 0xFF) + 0x40);
        int b = Math.min(255, (colour & 0xFF) + 0x40);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /**
     * Skin of the player behind the entry, falling back to the offline skin when the profile is not
     * known locally - exactly what the Kamui travel menu does for its cards, so both lists match.
     */
    private static ResourceLocation skinFor(UUID id) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null) {
            PlayerInfo info = minecraft.getConnection().getPlayerInfo(id);
            if (info != null) {
                return info.getSkinLocation();
            }
        }
        return DefaultPlayerSkin.getDefaultSkin(id);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    private enum Action {
        ACCEPT,
        CANCEL,
        REMOVE
    }

    private record Hit(byte action, UUID target, int x1, int y1, int x2, int y2) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= this.x1 && mouseX <= this.x2 && mouseY >= this.y1 && mouseY <= this.y2;
        }
    }
}
