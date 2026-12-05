package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.client.ClientFriendsData;
import com.sekwah.narutoaddon.client.gui.flat.FlatCardButton;
import com.sekwah.narutoaddon.client.gui.flat.FlatEditBox;
import com.sekwah.narutoaddon.client.gui.flat.FlatScrollArea;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerFriendActionPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundFriendsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The friends menu, rebuilt on the Kamui travel menu's design system.
 *
 * <p>A centred column: the name field and its add button, three flat tabs with live counts, then a
 * two-column scrolling grid of friend cards. Cards carry their actions inside the frame, so an
 * incoming request reads as a card with "Принять / Отклонить" rather than a row with floating
 * words. As before, every click is only a request: the server validates it and sends the whole list
 * back, and the screen redraws from {@link ClientFriendsData}.</p>
 */
public class FriendsScreen extends Screen {

    private static final int MAX_WIDTH = 380;
    private static final int MARGIN = 20;
    private static final int GAP = 8;
    private static final int FIELD_HEIGHT = 20;
    private static final int CARD_HEIGHT = 46;
    private static final int ROW_STEP = CARD_HEIGHT + GAP;

    private final Screen parent;
    private final FlatScrollArea scroll = new FlatScrollArea();
    private final List<FriendRow> rows = new ArrayList<>();

    private FlatEditBox nameField;
    private int tab;
    private int seenRevision = -1;

    public FriendsScreen(Screen parent) {
        super(Component.translatable("naruto.friends.title"));
        this.parent = parent;
    }

    private int contentWidth() {
        return Math.min(MAX_WIDTH, this.width - MARGIN * 2);
    }

    private int contentLeft() {
        return (this.width - contentWidth()) / 2;
    }

    private int columns() {
        return this.scroll.width() >= 300 ? 2 : 1;
    }

    private int cardWidth() {
        return (this.scroll.width() - (columns() - 1) * GAP) / columns();
    }

    private int tabsTop() {
        return 76;
    }

    private int gridTop() {
        return 104;
    }

    private int doneTop() {
        return this.height - 44;
    }

    @Override
    protected void init() {
        this.rows.clear();
        int left = contentLeft();
        int width = contentWidth();

        int addWidth = 100;
        int fieldWidth = width - addWidth - GAP;
        this.nameField = new FlatEditBox(this.font, left, 40, fieldWidth, FIELD_HEIGHT,
                Component.translatable("naruto.friends.add.hint"));
        this.nameField.setMaxLength(16);
        this.nameField.setValue("");
        this.addRenderableWidget(this.nameField);
        this.addRenderableWidget(new FlatCardButton(left + fieldWidth + GAP, 40, addWidth,
                FIELD_HEIGHT, Component.translatable("naruto.friends.add"), this::sendRequest));

        int tabWidth = (width - GAP * 2) / 3;
        this.addRenderableWidget(new FlatCardButton(left, tabsTop(), tabWidth, 20,
                Component.translatable("naruto.friends.tab.friends", ClientFriendsData.friends().size()),
                () -> this.select(0)).setSelected(this.tab == 0));
        this.addRenderableWidget(new FlatCardButton(left + tabWidth + GAP, tabsTop(), tabWidth, 20,
                Component.translatable("naruto.friends.tab.incoming", ClientFriendsData.incoming().size()),
                () -> this.select(1)).setSelected(this.tab == 1));
        this.addRenderableWidget(new FlatCardButton(left + (tabWidth + GAP) * 2, tabsTop(), tabWidth, 20,
                Component.translatable("naruto.friends.tab.outgoing", ClientFriendsData.outgoing().size()),
                () -> this.select(2)).setSelected(this.tab == 2));

        int gridBottom = doneTop() - GAP;
        this.scroll.setBounds(left, gridTop(), width, Math.max(10, gridBottom - gridTop()));
        this.rebuildRows();

        this.addRenderableWidget(new FlatCardButton((this.width - 120) / 2, doneTop(), 120, 20,
                Component.translatable("naruto.friends.close"), this::onClose));
    }

    private void select(int tab) {
        if (this.tab == tab) {
            return;
        }
        this.tab = tab;
        this.scroll.clamp();
        this.rebuildWidgets();
    }

    private List<ClientboundFriendsPacket.Entry> entries() {
        return switch (this.tab) {
            case 1 -> ClientFriendsData.incoming();
            case 2 -> ClientFriendsData.outgoing();
            default -> ClientFriendsData.friends();
        };
    }

    private void rebuildRows() {
        this.rows.clear();
        List<ClientboundFriendsPacket.Entry> entries = this.entries();
        int rowsCount = (entries.size() + columns() - 1) / columns();
        this.scroll.setContentHeight(rowsCount * ROW_STEP);
        for (int i = 0; i < entries.size(); i++) {
            int column = i % columns();
            int row = i / columns();
            int x = this.scroll.x() + column * (cardWidth() + GAP);
            int baseY = this.scroll.y() + row * ROW_STEP;
            this.rows.add(new FriendRow(entries.get(i), this.tab, x, baseY, cardWidth(), CARD_HEIGHT));
        }
    }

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

    private void act(byte action, UUID target) {
        PacketHandler.sendToServer(new ServerFriendActionPacket(action, target, ""));
    }

    @Override
    public void tick() {
        if (this.seenRevision != ClientFriendsData.revision()) {
            this.seenRevision = ClientFriendsData.revision();
            // Counts are printed into the tab labels, so a new snapshot has to rebuild the widgets
            // as well as the rows; the typed name is already empty after a send.
            this.rebuildWidgets();
        }
        this.scroll.clamp();
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        FlatTheme.overlay(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        FlatTheme.title(graphics, this.font, this.width, 14, this.title);

        this.scroll.begin(graphics);
        if (this.rows.isEmpty()) {
            graphics.drawCenteredString(this.font, Component.translatable("naruto.friends.empty"),
                    this.width / 2, this.scroll.y() + this.scroll.height() / 2 - 4, FlatTheme.TEXT_MUTED);
        } else {
            for (FriendRow row : this.rows) {
                row.render(graphics, mouseX, mouseY, partialTick);
            }
        }
        this.scroll.end(graphics);
        this.scroll.renderScrollbar(graphics);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && this.scroll.contains(mouseX, mouseY)) {
            for (FriendRow row : this.rows) {
                if (row.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
            return false;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.scroll.contains(mouseX, mouseY)) {
            return this.scroll.scroll(delta);
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.nameField != null && this.nameField.isFocused()
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            this.sendRequest();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    /** One card: head, name, and the actions that belong to the selected tab. */
    private class FriendRow {

        private final ClientboundFriendsPacket.Entry entry;
        private final int actionTab;
        private final int x;
        private final int baseY;
        private final int width;
        private final int height;
        private final ResourceLocation skin;
        private final List<FlatCardButton> actions = new ArrayList<>();

        private FriendRow(ClientboundFriendsPacket.Entry entry, int actionTab, int x, int baseY,
                          int width, int height) {
            this.entry = entry;
            this.actionTab = actionTab;
            this.x = x;
            this.baseY = baseY;
            this.width = width;
            this.height = height;
            this.skin = skinFor(entry.id());

            int actionY = baseY + height - 18;
            if (actionTab == 0) {
                this.addAction("naruto.friends.remove", ServerFriendActionPacket.REMOVE,
                        x + width - 86, actionY, 80);
            } else if (actionTab == 1) {
                int half = (width - GAP - 12) / 2;
                this.addAction("naruto.friends.accept", ServerFriendActionPacket.ACCEPT,
                        x + 6, actionY, half);
                this.addAction("naruto.friends.decline", ServerFriendActionPacket.DECLINE,
                        x + 6 + half + GAP, actionY, half);
            } else {
                this.addAction("naruto.friends.cancel", ServerFriendActionPacket.CANCEL,
                        x + width - 86, actionY, 80);
            }
        }

        private void addAction(String key, byte id, int x, int y, int width) {
            FlatCardButton button = new FlatCardButton(x, y, width, 16,
                    Component.translatable(key), () -> FriendsScreen.this.act(id, this.entry.id()));
            this.actions.add(button);
        }

        private void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int y = this.baseY - FriendsScreen.this.scroll.offset();
            if (y + this.height < FriendsScreen.this.scroll.y()
                    || y > FriendsScreen.this.scroll.y() + FriendsScreen.this.scroll.height()) {
                return;
            }
            boolean hovered = mouseX >= this.x && mouseX < this.x + this.width
                    && mouseY >= y && mouseY < y + this.height;
            FlatTheme.frame(graphics, this.x, y, this.x + this.width, y + this.height,
                    hovered ? FlatTheme.CARD_HOVER : FlatTheme.CARD,
                    hovered ? FlatTheme.BORDER_HOVER : FlatTheme.BORDER);
            PlayerFaceRenderer.draw(graphics, this.skin, this.x + 6, y + 6, 24);
            graphics.drawString(FriendsScreen.this.font,
                    FlatTheme.fit(FriendsScreen.this.font, this.entry.name(), this.width - 40),
                    this.x + 36, y + 10, FlatTheme.TEXT, false);
            for (int i = 0; i < this.actions.size(); i++) {
                FlatCardButton action = this.actions.get(i);
                action.setY(y + this.height - 18);
                action.render(graphics, mouseX, mouseY, partialTick);
            }
        }

        private boolean mouseClicked(double mouseX, double mouseY, int button) {
            int y = this.baseY - FriendsScreen.this.scroll.offset();
            if (y + this.height < FriendsScreen.this.scroll.y()
                    || y > FriendsScreen.this.scroll.y() + FriendsScreen.this.scroll.height()) {
                return false;
            }
            for (FlatCardButton action : this.actions) {
                action.setY(y + this.height - 18);
                if (action.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
            return false;
        }
    }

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
}
