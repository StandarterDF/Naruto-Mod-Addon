package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.client.ClientKamuiTravelMarkers;
import com.sekwah.narutoaddon.client.gui.flat.FlatCardButton;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerKamuiMarkerPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundKamuiTravelMarkersPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * The Kamui marker manager, opened by a held VBVV inside the travel dimension.
 *
 * <p>Styled like the friend travel menu ({@link KamuiFriendsScreen}): a two-by-three grid of cards
 * with paging and a cancel button. Each card is one map marker of the origin dimension pair the
 * caster came from: its number, its coordinates in the source world (travel coordinates multiplied
 * by eight), an eye button to show or hide it in the world and a red cross to delete it. Hidden
 * markers stay in the list with the eye crossed out so they can be brought back.</p>
 *
 * <p>The screen only sends requests; the server changes the saved markers and answers with a fresh
 * marker sync, which refreshes this screen in place while it is open.</p>
 */
public class KamuiMarkerManagerScreen extends Screen {

    private static final int COLUMNS = 1;
    private static final int ROWS = 6;
    private static final int CARD_WIDTH = 300;
    private static final int CARD_HEIGHT = 24;
    private static final int GAP = 4;
    private static final int CARD_PADDING = 6;
    private static final int TITLE_OFFSET = 24;
    private static final int CANCEL_OFFSET = 22;
    private static final int PAGE_ARROW_SIZE = 20;
    private static final int PAGE_ARROW_GAP = 10;
    private static final float TITLE_SCALE = 1.4F;
    private static final int ICON_SIZE = 14;

    /** Travel blocks to source blocks; kept local to avoid a client/server class tie. */
    private static final double SCALE = 8.0d;

    private List<ClientboundKamuiTravelMarkersPacket.Entry> markers = List.of();
    private String originDimension = "";

    private int currentPage;
    private int totalPages = 1;
    private int gridLeft;
    private int gridTop;
    private int gridWidth;
    private int gridHeight;
    private int cancelRowY;

    public KamuiMarkerManagerScreen() {
        super(Component.translatable("naruto.gui.kamui.markers"));
        this.reloadCache();
    }

    private void reloadCache() {
        this.originDimension = ClientKamuiTravelMarkers.originDimension();
        this.markers = ClientKamuiTravelMarkers.markers();
    }

    /** Called by the packet handler when a fresh marker sync arrives while this screen is open. */
    public void onMarkersUpdated() {
        this.reloadCache();
        if (this.minecraft != null) {
            this.rebuildWidgets();
        }
    }

    @Override
    protected void init() {
        this.reloadCache();
        int titleTextHeight = Mth.ceil(this.font.lineHeight * TITLE_SCALE);
        int minTop = 2 + TITLE_OFFSET + titleTextHeight;
        // Cards per page follow the window height: on a large GUI scale (240 logical pixels tall)
        // six rows plus title, cancel and page line would run off the bottom edge, so show five.
        int fixedChrome = CANCEL_OFFSET + 20 + 14 + 2;
        int available = this.height - minTop - fixedChrome;
        int rowsPerPage = Math.max(1, Math.min(ROWS, (available + GAP) / (CARD_HEIGHT + GAP)));
        this.totalPages = Math.max(1, (this.markers.size() + rowsPerPage - 1) / rowsPerPage);
        this.currentPage = Mth.clamp(this.currentPage, 0, this.totalPages - 1);

        int cardWidth = Math.max(160, Math.min(CARD_WIDTH, this.width - 16));
        this.gridWidth = COLUMNS * cardWidth + (COLUMNS - 1) * GAP;
        this.gridHeight = rowsPerPage * CARD_HEIGHT + (rowsPerPage - 1) * GAP;
        this.gridLeft = (this.width - this.gridWidth) / 2;
        int bottomReserve = CANCEL_OFFSET + 20 + (this.totalPages > 1 ? 14 : 0) + 2;
        int maxTop = this.height - this.gridHeight - bottomReserve;
        int preferredTop = (this.height - this.gridHeight) / 2;
        this.gridTop = maxTop >= minTop ? Mth.clamp(preferredTop, minTop, maxTop) : minTop;
        this.cancelRowY = this.gridTop + this.gridHeight + CANCEL_OFFSET;

        int start = this.currentPage * rowsPerPage;
        for (int slot = 0; slot < rowsPerPage; slot++) {
            int index = start + slot;
            ClientboundKamuiTravelMarkersPacket.Entry entry = index < this.markers.size()
                    ? this.markers.get(index)
                    : null;
            int column = slot % COLUMNS;
            int row = slot / COLUMNS;
            MarkerCard card = new MarkerCard(
                    this.gridLeft + column * (cardWidth + GAP),
                    this.gridTop + row * (CARD_HEIGHT + GAP),
                    cardWidth, CARD_HEIGHT, entry, index);
            card.active = entry != null;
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
                    Component.translatable("naruto.gui.kamui.markers.page", this.currentPage + 1, this.totalPages),
                    this.width / 2, this.cancelRowY + 26, 0xFFA0A0A0);
        }
    }

    private Component titleComponent() {
        if (this.originDimension == null || this.originDimension.isEmpty()) {
            return Component.translatable("naruto.gui.kamui.markers");
        }
        return Component.translatable("naruto.gui.kamui.markers.title_dim", this.dimensionLabel(this.originDimension));
    }

    private void renderTitle(GuiGraphics guiGraphics) {
        int textHeight = Mth.ceil(this.font.lineHeight * TITLE_SCALE);
        int y = this.gridTop - TITLE_OFFSET - textHeight;
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(this.width / 2.0F, y, 0.0F);
        guiGraphics.pose().scale(TITLE_SCALE, TITLE_SCALE, 1.0F);
        guiGraphics.drawCenteredString(this.font, this.titleComponent(), 0, 0, 0xFFFFFF);
        guiGraphics.pose().popPose();
    }

    private void renderStatusLine(GuiGraphics guiGraphics) {
        if (this.markers.isEmpty()) {
            guiGraphics.drawCenteredString(this.font,
                    Component.translatable("naruto.gui.kamui.markers.empty"),
                    this.width / 2, this.gridTop - 14, 0xFFA0A0A0);
        }
    }

    private Component dimensionLabel(String id) {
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

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
    }

    /** One slot of the grid: a marker card with eye and delete buttons, or an empty placeholder. */
    private class MarkerCard extends AbstractWidget {

        private final ClientboundKamuiTravelMarkersPacket.Entry entry;
        private final int index;

        private MarkerCard(int x, int y, int width, int height,
                           ClientboundKamuiTravelMarkersPacket.Entry entry, int index) {
            super(x, y, width, height, entry == null
                    ? Component.translatable("naruto.gui.kamui.markers.empty_slot")
                    : Component.literal("Marker " + (index + 1)));
            this.entry = entry;
            this.index = index;
        }

        private int eyeX() {
            return this.renameX() - 2 - ICON_SIZE;
        }

        private int renameX() {
            return this.deleteX() - 2 - ICON_SIZE;
        }

        private int deleteX() {
            return this.getX() + this.width - CARD_PADDING - ICON_SIZE;
        }

        private int iconY() {
            return this.getY() + (this.height - ICON_SIZE) / 2;
        }

        @Override
        protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            int x = this.getX();
            int y = this.getY();
            int right = x + this.width;
            int bottom = y + this.height;
            if (this.entry == null) {
                renderFrame(guiGraphics, x, y, right, bottom, 0x40101010, 0x30FFFFFF);
                guiGraphics.drawCenteredString(KamuiMarkerManagerScreen.this.font,
                        Component.translatable("naruto.gui.kamui.markers.empty_slot"),
                        x + this.width / 2, y + (this.height - 8) / 2, 0xFF707070);
                return;
            }

            boolean visible = this.entry.visible();
            boolean hoverEye = contains(mouseX, mouseY, eyeX(), iconY(), ICON_SIZE, ICON_SIZE);
            boolean hoverRename = contains(mouseX, mouseY, renameX(), iconY(), ICON_SIZE, ICON_SIZE);
            boolean hoverDelete = contains(mouseX, mouseY, deleteX(), iconY(), ICON_SIZE, ICON_SIZE);
            boolean hovered = this.isHoveredOrFocused();
            int background = !visible ? 0x70101010 : hovered ? 0xC0401414 : 0xA0101010;
            int border = !visible ? 0x40808080 : hovered ? 0xFFD9524E : 0xFF3A3A3A;
            renderFrame(guiGraphics, x, y, right, bottom, background, border);

            int textX = x + CARD_PADDING + 12;
            int textWidth = Math.max(20, eyeX() - 4 - textX);
            int lineHeight = KamuiMarkerManagerScreen.this.font.lineHeight;
            int textY = y + (this.height - lineHeight) / 2;
            int nameColor = visible ? 0xFFFFFFFF : 0xFFAAAAAA;

            // A small marker icon on the left of the single-line card, tinted with the marker's
            // own stable colour so cards and world diamonds match.
            int markerColor = ClientKamuiTravelMarkers.markerColor(this.entry.id());
            int iconColor = visible ? (0xFF000000 | markerColor) : 0xFF777777;
            int iconTop = y + (this.height - 12) / 2;
            guiGraphics.fill(x + CARD_PADDING + 4, iconTop + 2, x + CARD_PADDING + 8, iconTop + 12, iconColor);
            guiGraphics.fill(x + CARD_PADDING + 2, iconTop, x + CARD_PADDING + 10, iconTop + 3, iconColor);

            long originX = Math.round(this.entry.x() * SCALE);
            long originZ = Math.round(this.entry.z() * SCALE);
            String title = this.entry.name() == null || this.entry.name().isEmpty()
                    ? Component.translatable("naruto.gui.kamui.markers.marker", this.index + 1).getString()
                    : this.entry.name();
            String coords = Component.translatable("naruto.gui.kamui.markers.coords", originX, originZ).getString();
            guiGraphics.drawString(KamuiMarkerManagerScreen.this.font,
                    fit(title + "  " + coords, textWidth), textX, textY, nameColor, false);

            drawEye(guiGraphics, eyeX(), iconY(), ICON_SIZE, visible, hoverEye);
            drawPencil(guiGraphics, renameX(), iconY(), ICON_SIZE, hoverRename);
            drawCross(guiGraphics, deleteX(), iconY(), ICON_SIZE, true, hoverDelete);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            if (this.entry == null) {
                return;
            }
            if (contains(mouseX, mouseY, eyeX(), iconY(), ICON_SIZE, ICON_SIZE)) {
                PacketHandler.sendToServer(new ServerKamuiMarkerPacket(
                        ServerKamuiMarkerPacket.ACTION_TOGGLE_VISIBLE, this.entry.id()));
            } else if (contains(mouseX, mouseY, renameX(), iconY(), ICON_SIZE, ICON_SIZE)) {
                Minecraft minecraft = Minecraft.getInstance();
                minecraft.setScreen(new KamuiMarkerRenameScreen(KamuiMarkerManagerScreen.this,
                        this.entry.id(), this.entry.name()));
            } else if (contains(mouseX, mouseY, deleteX(), iconY(), ICON_SIZE, ICON_SIZE)) {
                PacketHandler.sendToServer(new ServerKamuiMarkerPacket(
                        ServerKamuiMarkerPacket.ACTION_DELETE, this.entry.id()));
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            if (this.entry != null) {
                this.defaultButtonNarrationText(output);
            }
        }
    }

    private static boolean contains(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private static void renderFrame(GuiGraphics guiGraphics, int left, int top, int right, int bottom,
                                    int background, int border) {
        guiGraphics.fill(left, top, right, bottom, background);
        guiGraphics.fill(left, top, right, top + 1, border);
        guiGraphics.fill(left, bottom - 1, right, bottom, border);
        guiGraphics.fill(left, top, left + 1, bottom, border);
        guiGraphics.fill(right - 1, top, right, bottom, border);
    }

    /** Simple pixel eye: open with a pupil, or greyed out with a red slash when hidden. */
    private static void drawEye(GuiGraphics guiGraphics, int x, int y, int size, boolean visible, boolean hovered) {
        int color = !visible ? 0xFF707070 : hovered ? 0xFFFFFFFF : 0xFFBFE8FF;
        int left = x + 2;
        int right = x + size - 2;
        int midY = y + size / 2;
        guiGraphics.fill(left, midY - 1, right, midY + 1, color);
        guiGraphics.fill(left + 2, midY - 3, right - 2, midY - 1, color);
        guiGraphics.fill(left + 2, midY + 1, right - 2, midY + 3, color);
        if (visible) {
            int cx = x + size / 2;
            guiGraphics.fill(cx - 1, midY - 1, cx + 1, midY + 1, 0xFF201010);
        } else {
            for (int i = 2; i < size - 2; i++) {
                guiGraphics.fill(x + i, y + i, x + i + 1, y + i + 1, 0xFFFF5555);
                guiGraphics.fill(x + (size - 1 - i), y + i, x + (size - i), y + i + 1, 0xFFFF5555);
            }
        }
    }

    /** Pixel pencil for renaming a marker. */
    private static void drawPencil(GuiGraphics guiGraphics, int x, int y, int size, boolean hovered) {
        int color = hovered ? 0xFFFFFFFF : 0xFFE0C060;
        int length = size - 5;
        for (int i = 0; i < length; i++) {
            int px = x + 3 + i;
            int py = y + size - 4 - i;
            guiGraphics.fill(px, py, px + 2, py + 2, color);
        }
        // The bright tip of the pencil, top-right, and its dark base, bottom-left.
        guiGraphics.fill(x + 3 + length, y + size - 4 - length, x + 5 + length, y + size - 2 - length, 0xFFFFFFFF);
        guiGraphics.fill(x + 2, y + size - 3, x + 4, y + size - 1, 0xFFC07040);
    }

    /** Pixel cross for deleting a marker. */
    private static void drawCross(GuiGraphics guiGraphics, int x, int y, int size, boolean active, boolean hovered) {
        int color = !active ? 0xFF606060 : hovered ? 0xFFFFAAAA : 0xFFFF5555;
        for (int i = 3; i < size - 3; i++) {
            guiGraphics.fill(x + i, y + i, x + i + 1, y + i + 1, color);
            guiGraphics.fill(x + (size - 1 - i), y + i, x + (size - i), y + i + 1, color);
        }
    }

    private String fit(String text, int maxWidth) {
        if (maxWidth <= 0 || this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "\u2026";
        int room = Math.max(0, maxWidth - this.font.width(ellipsis));
        return this.font.plainSubstrByWidth(text, room) + ellipsis;
    }
}
