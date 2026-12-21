package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.client.gui.flat.FlatCardButton;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerKamuiTravelPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundKamuiFriendsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The Kamui travel menu, opened by a held cast that found no creature to drag in.
 *
 * <p>A fixed grid of six slots, two columns by three rows, centred on the screen. Every slot is
 * drawn even when there are fewer friends than slots, so the grid keeps its symmetry; the spare
 * ones read as empty placeholders. A filled slot is a card: the friend's skin head, their name and
 * either the distance to them (same dimension) or the dimension they are in. Online friends can be
 * picked, offline ones are shown but greyed because there is nowhere to step to.</p>
 *
 * <p>The list is sorted before it is paged - online friends first, then the rest by name - so the
 * first page always holds everyone the caster can actually step to. More than six friends adds a
 * second page: {@code <} / {@code >} flank the cancel button, and the mouse wheel turns pages too.</p>
 *
 * <p>The menu only sends a request, exactly like the Dominion of the World menu: the server
 * re-checks the eye, the chakra and the friendship, and moves the caster itself. Closing the screen
 * also reports the close back, so the travel window a held cast earned is forgotten with the menu
 * instead of staying spendable until its deadline.</p>
 */
public class KamuiFriendsScreen extends Screen {

    private static final int COLUMNS = 2;
    private static final int ROWS = 3;
    private static final int ITEMS_PER_PAGE = COLUMNS * ROWS;
    private static final int CARD_WIDTH = 156;
    private static final int CARD_HEIGHT = 38;
    private static final int GAP = 10;
    private static final int HEAD_SIZE = 24;
    private static final int CARD_PADDING = 6;
    /** Gap between the name line and the location line inside a card. */
    private static final int LINE_GAP = 2;
    /** How far the title sits above the top row of the grid. */
    private static final int TITLE_OFFSET = 24;
    /** How far the cancel button sits below the bottom row of the grid. */
    private static final int CANCEL_OFFSET = 22;
    private static final int PAGE_ARROW_SIZE = 20;
    private static final int PAGE_ARROW_GAP = 10;
    private static final float TITLE_SCALE = 1.4F;

    private final List<ClientboundKamuiFriendsPacket.Entry> friends;

    private int currentPage;
    private int totalPages = 1;
    private int gridLeft;
    private int gridTop;
    private int gridWidth;
    private int gridHeight;
    /** Y of the cancel row; the location of the page label when there is more than one page. */
    private int cancelRowY;
    /** Whether the server has already been told the menu is gone (a pick spends the token itself). */
    private boolean closeReported;

    public KamuiFriendsScreen(List<ClientboundKamuiFriendsPacket.Entry> friends) {
        super(Component.translatable("naruto.gui.kamui.friends"));
        // Online friends first, then everybody else by name: the useful rows must never be buried
        // on page two because the server happened to list the offline friends first.
        List<ClientboundKamuiFriendsPacket.Entry> sorted = new ArrayList<>(friends);
        sorted.sort(Comparator.comparing(ClientboundKamuiFriendsPacket.Entry::online).reversed()
                .thenComparing(ClientboundKamuiFriendsPacket.Entry::name, String.CASE_INSENSITIVE_ORDER));
        this.friends = List.copyOf(sorted);
    }

    @Override
    protected void init() {
        this.totalPages = Math.max(1, (this.friends.size() + ITEMS_PER_PAGE - 1) / ITEMS_PER_PAGE);
        this.currentPage = Mth.clamp(this.currentPage, 0, this.totalPages - 1);

        int cardWidth = COLUMNS == 1 ? CARD_WIDTH
                : Math.max(120, Math.min(CARD_WIDTH, (this.width - 16 - (COLUMNS - 1) * GAP) / COLUMNS));
        this.gridWidth = COLUMNS * cardWidth + (COLUMNS - 1) * GAP;
        this.gridHeight = ROWS * CARD_HEIGHT + (ROWS - 1) * GAP;
        this.gridLeft = (this.width - this.gridWidth) / 2;
        int titleTextHeight = Mth.ceil(this.font.lineHeight * TITLE_SCALE);
        int minTop = 2 + TITLE_OFFSET + titleTextHeight;
        int bottomReserve = CANCEL_OFFSET + 20 + (this.totalPages > 1 ? 14 : 0) + 2;
        int maxTop = this.height - this.gridHeight - bottomReserve;
        int preferredTop = (this.height - this.gridHeight) / 2;
        this.gridTop = maxTop >= minTop ? Mth.clamp(preferredTop, minTop, maxTop) : minTop;
        this.cancelRowY = this.gridTop + this.gridHeight + CANCEL_OFFSET;

        int start = this.currentPage * ITEMS_PER_PAGE;
        for (int slot = 0; slot < ITEMS_PER_PAGE; slot++) {
            int index = start + slot;
            ClientboundKamuiFriendsPacket.Entry entry = index < this.friends.size()
                    ? this.friends.get(index)
                    : null;
            int column = slot % COLUMNS;
            int row = slot / COLUMNS;
            FriendCard card = new FriendCard(
                    this.gridLeft + column * (cardWidth + GAP),
                    this.gridTop + row * (CARD_HEIGHT + GAP),
                    cardWidth, CARD_HEIGHT, entry);
            card.active = entry != null && entry.online();
            this.addRenderableWidget(card);
        }

        int cancelWidth = 120;
        int cancelX = (this.width - cancelWidth) / 2;
        this.addRenderableWidget(new FlatCardButton(cancelX, this.cancelRowY, cancelWidth, 20,
                Component.translatable("gui.cancel"), this::onClose));

        if (this.totalPages > 1) {
            FlatCardButton previous = new FlatCardButton(
                    cancelX - PAGE_ARROW_GAP - PAGE_ARROW_SIZE, this.cancelRowY,
                    PAGE_ARROW_SIZE, PAGE_ARROW_SIZE, Component.literal("<"), () -> this.turn(-1));
            previous.active = this.currentPage > 0;
            this.addRenderableWidget(previous);

            FlatCardButton next = new FlatCardButton(
                    cancelX + cancelWidth + PAGE_ARROW_GAP, this.cancelRowY,
                    PAGE_ARROW_SIZE, PAGE_ARROW_SIZE, Component.literal(">"), () -> this.turn(1));
            next.active = this.currentPage < this.totalPages - 1;
            this.addRenderableWidget(next);
        }
    }

    /** Turns the page, if that direction exists. @return whether the page actually changed. */
    private boolean turn(int delta) {
        int target = Mth.clamp(this.currentPage + delta, 0, this.totalPages - 1);
        if (target == this.currentPage) {
            return false;
        }
        this.currentPage = target;
        this.rebuildWidgets();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.totalPages > 1 && delta != 0 && this.turn(delta > 0 ? -1 : 1)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    private void pick(ClientboundKamuiFriendsPacket.Entry entry) {
        if (!entry.online()) {
            return;
        }
        // The request goes first: the channel is ordered, so the server handles it before the close
        // report that onClose() sends right after it. A successful step spends the token itself; a
        // refused pick is followed by that close report, so the window dies with the screen either way.
        PacketHandler.sendToServer(new ServerKamuiTravelPacket(entry.id()));
        this.onClose();
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        FlatTheme.overlay(graphics);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.renderTitle(guiGraphics);
        this.renderStatusLine(guiGraphics);
        if (this.totalPages > 1) {
            guiGraphics.drawCenteredString(this.font,
                    Component.translatable("naruto.gui.kamui.friends.page", this.currentPage + 1, this.totalPages),
                    this.width / 2, this.cancelRowY + 26, 0xFFA0A0A0);
        }
    }

    /** The title, scaled up and lifted above the grid rather than pinned to the screen edge. */
    private void renderTitle(GuiGraphics guiGraphics) {
        int textHeight = Mth.ceil(this.font.lineHeight * TITLE_SCALE);
        int y = this.gridTop - TITLE_OFFSET - textHeight;
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(this.width / 2.0F, y, 0.0F);
        guiGraphics.pose().scale(TITLE_SCALE, TITLE_SCALE, 1.0F);
        guiGraphics.drawCenteredString(this.font, this.title, 0, 0, 0xFFFFFF);
        guiGraphics.pose().popPose();
    }

    /** Why every card is grey, tucked into the gap between the title and the grid. */
    private void renderStatusLine(GuiGraphics guiGraphics) {
        Component message;
        int color;
        if (this.friends.isEmpty()) {
            message = Component.translatable("naruto.gui.kamui.friends.empty");
            color = 0xFFA0A0A0;
        } else if (!this.anyOnline()) {
            message = Component.translatable("naruto.gui.kamui.friends.none_online");
            color = 0xFFFF8080;
        } else {
            return;
        }
        guiGraphics.drawCenteredString(this.font, message, this.width / 2, this.gridTop - 14, color);
    }

    /** A human readable name of the dimension the friend is in, or its id when it is unknown. */
    private Component dimensionLabel(ClientboundKamuiFriendsPacket.Entry entry) {
        String id = entry.dimension();
        if (id == null || id.isEmpty()) {
            return Component.translatable("naruto.gui.kamui.friends.offline_short");
        }
        switch (id) {
            case "minecraft:overworld":
                return Component.translatable("naruto.gui.kamui.friends.dim.overworld");
            case "minecraft:the_nether":
                return Component.translatable("naruto.gui.kamui.friends.dim.nether");
            case "minecraft:the_end":
                return Component.translatable("naruto.gui.kamui.friends.dim.end");
            default:
                String path = id;
                int colon = path.indexOf(':');
                if (colon >= 0) {
                    path = path.substring(colon + 1);
                }
                return Component.literal(path);
        }
    }

    /** The second line of a card: distance when close enough to measure, otherwise the dimension. */
    private Component locationLine(ClientboundKamuiFriendsPacket.Entry entry) {
        if (!entry.online()) {
            return Component.translatable("naruto.gui.kamui.friends.offline_short");
        }
        if (entry.distance() >= 0) {
            return Component.translatable("naruto.gui.kamui.friends.distance", entry.distance());
        }
        return this.dimensionLabel(entry);
    }

    /** Whether at least one listed friend can actually be stepped to. */
    private boolean anyOnline() {
        for (ClientboundKamuiFriendsPacket.Entry entry : this.friends) {
            if (entry.online()) {
                return true;
            }
        }
        return false;
    }

    /** Skin of the friend, falling back to the offline skin when the profile is not known locally. */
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
        this.reportClosed();
        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
    }

    /**
     * The screen can also be replaced from outside (another menu opening on top of it) instead of
     * being closed by the player, and then {@link #onClose()} never runs.
     */
    @Override
    public void removed() {
        super.removed();
        this.reportClosed();
    }

    /**
     * Tells the server the door is shut, so the token a held cast earned dies with the menu instead
     * of staying spendable until its deadline. Sent once: a pick already spends it.
     */
    private void reportClosed() {
        if (this.closeReported) {
            return;
        }
        this.closeReported = true;
        PacketHandler.sendToServer(ServerKamuiTravelPacket.closeReport());
    }

    /** One slot of the grid: a friend card, or a dark placeholder that keeps the grid symmetrical. */
    private class FriendCard extends AbstractWidget {

        private final ClientboundKamuiFriendsPacket.Entry entry;
        private ResourceLocation skin;

        private FriendCard(int x, int y, int width, int height,
                           ClientboundKamuiFriendsPacket.Entry entry) {
            super(x, y, width, height, entry == null
                    ? Component.translatable("naruto.gui.kamui.friends.empty_slot")
                    : Component.literal(entry.name()));
            this.entry = entry;
            if (entry != null) {
                this.skin = skinFor(entry.id());
            }
        }

        @Override
        protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            int x = this.getX();
            int y = this.getY();
            int right = x + this.width;
            int bottom = y + this.height;
            if (this.entry == null) {
                renderFrame(guiGraphics, x, y, right, bottom, 0x40101010, 0x30FFFFFF);
                guiGraphics.drawCenteredString(KamuiFriendsScreen.this.font,
                        Component.translatable("naruto.gui.kamui.friends.empty_slot"),
                        x + this.width / 2, y + (this.height - 8) / 2, 0xFF707070);
                return;
            }

            boolean usable = this.entry.online();
            boolean hovered = usable && this.isHoveredOrFocused();
            int background = !usable ? 0x70101010 : hovered ? 0xC0401414 : 0xA0101010;
            // A dark grey frame normally; an online friend lights it up with a Sharingan red on hover.
            int border = !usable ? 0x40808080 : hovered ? 0xFFD9524E : 0xFF3A3A3A;
            renderFrame(guiGraphics, x, y, right, bottom, background, border);

            int headY = y + (this.height - HEAD_SIZE) / 2;
            int headX = x + CARD_PADDING;
            PlayerFaceRenderer.draw(guiGraphics, this.skin, headX, headY, HEAD_SIZE);
            if (!usable) {
                // A translucent wash over the head keeps offline friends visually behind the online ones.
                guiGraphics.fill(headX, headY, headX + HEAD_SIZE, headY + HEAD_SIZE, 0x66000000);
            }

            int textX = headX + HEAD_SIZE + CARD_PADDING;
            int textWidth = right - CARD_PADDING - textX;
            int lineHeight = KamuiFriendsScreen.this.font.lineHeight;
            int blockHeight = lineHeight * 2 + LINE_GAP;
            int nameY = y + (this.height - blockHeight) / 2;
            int locationY = nameY + lineHeight + LINE_GAP;
            int nameColor = usable ? 0xFFFFFFFF : 0xFFAAAAAA;
            int locationColor = usable ? 0xFFA0A0A0 : 0xFF808080;
            guiGraphics.drawString(KamuiFriendsScreen.this.font,
                    fit(this.entry.name(), textWidth), textX, nameY, nameColor, false);
            guiGraphics.drawString(KamuiFriendsScreen.this.font,
                    fit(KamuiFriendsScreen.this.locationLine(this.entry).getString(), textWidth),
                    textX, locationY, locationColor, false);
        }

        private void renderFrame(GuiGraphics guiGraphics, int left, int top, int right, int bottom,
                                 int background, int border) {
            guiGraphics.fill(left, top, right, bottom, background);
            guiGraphics.fill(left, top, right, top + 1, border);
            guiGraphics.fill(left, bottom - 1, right, bottom, border);
            guiGraphics.fill(left, top, left + 1, bottom, border);
            guiGraphics.fill(right - 1, top, right, bottom, border);
        }

        /** Clips a line to the width available inside the card, ending it with an ellipsis. */
        private String fit(String text, int maxWidth) {
            if (maxWidth <= 0 || KamuiFriendsScreen.this.font.width(text) <= maxWidth) {
                return text;
            }
            String ellipsis = "\u2026";
            int room = Math.max(0, maxWidth - KamuiFriendsScreen.this.font.width(ellipsis));
            return KamuiFriendsScreen.this.font.plainSubstrByWidth(text, room) + ellipsis;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            if (this.entry != null) {
                this.defaultButtonNarrationText(output);
            }
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            if (this.entry != null) {
                KamuiFriendsScreen.this.pick(this.entry);
            }
        }
    }
}
