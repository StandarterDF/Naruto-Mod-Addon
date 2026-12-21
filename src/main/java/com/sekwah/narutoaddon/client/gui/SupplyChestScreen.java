package com.sekwah.narutoaddon.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.sekwah.narutoaddon.menu.SupplyChestMenu;
import com.sekwah.narutoaddon.menu.SupplyChestMenu.SortMode;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerSupplyChestScrollPacket;
import com.sekwah.narutoaddon.network.c2s.ServerSupplyChestShiftPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.glfw.GLFW;

/**
 * Draws the supply chest: a vanilla chest window over however many rows the chest currently holds.
 *
 * <p>The window is built at its full height for the size the chest had when it was opened and never
 * changes shape, so a chest that keeps growing past the visible rows does not move anything on screen;
 * the mouse wheel scrolls the rest into view - the little bar on the right only shows where the
 * scroll is - and the server keeps
 * the client's idea of the chest's size up to date so newly filled rows are always reachable. The
 * sheet is vanilla's own double chest texture, cut to the right
 * height, so nothing about the interface around it changes, and the world behind is not dimmed the
 * way it would be by the usual screen background.</p>
 *
 * <p>The chest panel itself is centred on screen; a narrow strip of square buttons sits outside its
 * left edge instead of widening the centred container image. The header carries a vanilla creative
 * search field: the label on the left and the dark inset input on the right.</p>
 */
public class SupplyChestScreen extends AbstractContainerScreen<SupplyChestMenu> {

    /** Vanilla's double chest sheet, cut down to the rows actually shown. */
    private static final ResourceLocation TEXTURE =
            new ResourceLocation("textures/gui/container/generic_54.png");

    /** Where the caster's inventory sits in the vanilla sheet, below the chest rows. */
    private static final int PLAYER_INV_SOURCE_Y = 126;
    private static final int PLAYER_INV_SOURCE_HEIGHT = 96;

    /** The search field sits where vanilla's creative search tab puts it inside the header. */
    private static final int SEARCH_FIELD_X = 80;
    private static final int SEARCH_FIELD_Y = 4;
    private static final int SEARCH_FIELD_WIDTH = 90;
    private static final int SEARCH_FIELD_HEIGHT = 12;
    private static final int SEARCH_TEXT_X = SEARCH_FIELD_X + 2;
    private static final int SEARCH_TEXT_Y = SEARCH_FIELD_Y + 2;
    private static final int SEARCH_TEXT_WIDTH = SEARCH_FIELD_WIDTH - 4;
    private static final int SEARCH_TEXT_HEIGHT = 9;

    /** Square buttons in the narrow sidebar floating to the left of the chest. */
    private static final int BUTTON_SIZE = 20;
    private static final int BUTTON_GAP = 2;
    private static final int SIDEBAR_PADDING = 4;
    private static final int SIDEBAR_HEIGHT =
            SIDEBAR_PADDING * 2 + BUTTON_SIZE * 3 + BUTTON_GAP * 2;

    /** The sidebar is detached from the chest and sits a little lower than its top edge. */
    private static final int SIDEBAR_GAP = 3;
    private static final int SIDEBAR_TOP_OFFSET = 6;

    /** How many rows of the chest this window shows. */
    private final int rows;

    /** Vanilla-style controls: creative search in the header, square buttons in the left sidebar. */
    private EditBox search;
    private Button sortButton;
    private Button directionButton;
    private Button rowsButton;

    /**
     * Whether Shift was held on the last client tick. The chest is frozen while it is: the server keeps
     * the grid still and the screen draws an emptied slot as the item with a zero next to it.
     */
    private boolean shiftHeld;

    public SupplyChestScreen(SupplyChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.rows = menu.getVisibleRows();
        this.imageWidth = SupplyChestMenu.IMAGE_WIDTH;
        this.imageHeight = SupplyChestMenu.imageHeight(this.rows);
        this.inventoryLabelX = 8;
        this.inventoryLabelY = SupplyChestMenu.playerInvY(this.rows) - 11;
    }

    @Override
    protected void init() {
        super.init();
        this.search = new EditBox(this.font,
                this.leftPos + SEARCH_TEXT_X, this.topPos + SEARCH_TEXT_Y,
                SEARCH_TEXT_WIDTH, SEARCH_TEXT_HEIGHT,
                Component.translatable("naruto.gui.supply.search"));
        this.search.setBordered(false);
        this.search.setMaxLength(100);
        this.search.setValue(this.menu.getQuery());
        this.search.setHint(Component.empty());
        this.search.setTextColor(0xFFFFFF);
        this.search.setTooltip(Tooltip.create(Component.translatable("naruto.gui.supply.search.tip")));
        this.search.setResponder(value -> this.sendViewRequest());
        this.addRenderableWidget(this.search);

        int buttonX = this.sidebarLeft() + SIDEBAR_PADDING;
        int buttonY = this.sidebarTop() + SIDEBAR_PADDING;
        int step = BUTTON_SIZE + BUTTON_GAP;
        this.sortButton = this.roundedButton(Component.empty(), button -> this.cycleSortMode(),
                buttonX, buttonY);
        this.addRenderableWidget(this.sortButton);

        this.directionButton = this.roundedButton(Component.empty(), button -> this.toggleDirection(),
                buttonX, buttonY + step);
        this.addRenderableWidget(this.directionButton);

        this.rowsButton = this.roundedButton(Component.empty(), button -> this.cycleRows(),
                buttonX, buttonY + step * 2);
        this.rowsButton.setTooltip(Tooltip.create(Component.translatable("naruto.gui.supply.rows.tip")));
        this.addRenderableWidget(this.rowsButton);
        this.refreshControls();
    }

    private Button roundedButton(Component message, Button.OnPress onPress, int x, int y) {
        return new RoundedButton(Button.builder(message, onPress)
                .bounds(x, y, BUTTON_SIZE, BUTTON_SIZE));
    }

    private int sidebarLeft() {
        return this.leftPos - SIDEBAR_GAP - SupplyChestMenu.SIDEBAR_WIDTH;
    }

    private int sidebarTop() {
        return this.topPos + SIDEBAR_TOP_OFFSET;
    }

    private void refreshControls() {
        if (this.sortButton == null) {
            return;
        }
        SortMode mode = this.menu.getSortMode();
        this.sortButton.setMessage(Component.translatable(mode.shortTranslationKey()));
        this.sortButton.setTooltip(Tooltip.create(Component.translatable("naruto.gui.supply.sort.tip",
                Component.translatable(mode.translationKey()))));
        this.directionButton.setMessage(Component.literal(this.menu.isSortDescending() ? "↓" : "↑"));
        this.directionButton.setTooltip(Tooltip.create(Component.translatable(
                this.menu.isSortDescending()
                        ? "naruto.gui.supply.sort.descending"
                        : "naruto.gui.supply.sort.ascending")));
        this.rowsButton.setMessage(Component.literal(Integer.toString(this.menu.getRequestedRows())));
    }

    private void sendViewRequest() {
        if (this.search != null) {
            this.menu.requestView(this.search.getValue(), this.menu.getSortMode(),
                    this.menu.isSortDescending(), this.menu.getRequestedRows());
        }
    }

    private void cycleSortMode() {
        SortMode next = this.menu.getSortMode().next();
        this.menu.requestView(this.search.getValue(), next, next.defaultDescending(),
                this.menu.getRequestedRows());
        this.refreshControls();
    }

    private void toggleDirection() {
        this.menu.requestView(this.search.getValue(), this.menu.getSortMode(),
                !this.menu.isSortDescending(), this.menu.getRequestedRows());
        this.refreshControls();
    }

    private void cycleRows() {
        int next = this.menu.getRequestedRows() >= SupplyChestMenu.MAX_VISIBLE_ROWS
                ? SupplyChestMenu.MIN_ROWS : this.menu.getRequestedRows() + 1;
        this.menu.requestView(this.search.getValue(), this.menu.getSortMode(),
                this.menu.isSortDescending(), next);
        this.refreshControls();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // While the search field is focused, every key belongs to the field. Otherwise a printable key
        // that EditBox leaves unhandled in keyPressed (it receives the character in charTyped instead)
        // falls through to AbstractContainerScreen, where the inventory key (E on QWERTY, "У" on the
        // Russian layout) closes the whole window mid-word. Escape only leaves the field first; a
        // second Escape, now with no focus, goes to super and closes the screen as usual.
        if (this.search != null && this.search.isFocused() && this.search.isVisible()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.search.setFocused(false);
                this.setFocused(null);
                return true;
            }
            this.search.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        // Deliberately blank: the world behind should look exactly as it does behind any vanilla
        // container, rather than being washed out by the usual dark curtain.
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        // The server cannot see the modifier keys of an open container screen, so the freeze is driven
        // from here, one packet per change rather than one per tick.
        boolean held = hasShiftDown();
        if (held != this.shiftHeld) {
            this.shiftHeld = held;
            PacketHandler.sendToServer(new ServerSupplyChestShiftPacket(this.menu.containerId, held));
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // The sheet is one tall double chest, but vanilla itself cuts it in two for a smaller chest:
        // the top of the sheet is the chest area (a header plus one row per line of slots) and the
        // caster's inventory is a fixed block at the bottom.
        int chestHeight = this.rows * 18 + 17;
        graphics.blit(TEXTURE, this.leftPos, this.topPos, 0, 0,
                SupplyChestMenu.CHEST_WIDTH, chestHeight);
        graphics.blit(TEXTURE, this.leftPos, this.topPos + chestHeight,
                0, PLAYER_INV_SOURCE_Y, SupplyChestMenu.CHEST_WIDTH, PLAYER_INV_SOURCE_HEIGHT);
        this.renderSearchField(graphics);
        this.renderSidebar(graphics);
        this.renderScrollbar(graphics);
    }

    /** Vanilla creative search-tab field: dark inset fill with the same grey border colours. */
    private void renderSearchField(GuiGraphics graphics) {
        int left = this.leftPos + SEARCH_FIELD_X;
        int top = this.topPos + SEARCH_FIELD_Y;
        int right = left + SEARCH_FIELD_WIDTH;
        int bottom = top + SEARCH_FIELD_HEIGHT;
        graphics.fill(left, top, right, bottom, 0xFF8B8B8B);
        graphics.fill(left, top, right - 1, top + 1, 0xFF555555);
        graphics.fill(left, top, left + 1, bottom - 1, 0xFF555555);
        graphics.fill(left + 1, bottom - 1, right, bottom, 0xFFFFFFFF);
        graphics.fill(right - 1, top + 1, right, bottom - 1, 0xFFFFFFFF);
    }

    /** A plain grey beveled Minecraft panel behind the three square sidebar buttons. */
    private void renderSidebar(GuiGraphics graphics) {
        int left = this.sidebarLeft();
        int top = this.sidebarTop();
        int right = left + SupplyChestMenu.SIDEBAR_WIDTH;
        int bottom = top + SIDEBAR_HEIGHT;
        int width = right - left;
        int height = bottom - top;
        // Rounded silhouette like the buttons: black outline outside, grey panel inside.
        fillRounded(graphics, left - 1, top - 1, width + 2, height + 2, 3, 0xFF000000);
        fillRounded(graphics, left, top, width, height, 2, 0xFFC6C6C6);
        // One-pixel bevel following the rounded panel contour.
        graphics.fill(left + 2, top, right - 2, top + 1, 0xFFFFFFFF);
        graphics.fill(left + 1, top + 1, left + 2, top + 2, 0xFFFFFFFF);
        graphics.fill(right - 2, top + 1, right - 1, top + 2, 0xFF555555);
        graphics.fill(left, top + 2, left + 1, bottom - 2, 0xFFFFFFFF);
        graphics.fill(right - 1, top + 2, right, bottom - 2, 0xFF555555);
        graphics.fill(left + 1, bottom - 2, left + 2, bottom - 1, 0xFF555555);
        graphics.fill(right - 2, bottom - 2, right - 1, bottom - 1, 0xFF555555);
        graphics.fill(left + 2, bottom - 1, right - 2, bottom, 0xFF555555);
    }

    /** Fills a rectangle with {@code cut} pixels sliced off each corner, two rows at a time. */
    private static void fillRounded(GuiGraphics graphics, int x, int y, int width, int height,
                                    int cut, int color) {
        for (int row = 0; row < cut; row++) {
            int inset = cut - row;
            graphics.fill(x + inset, y + row, x + width - inset, y + row + 1, color);
        }
        int middleTop = y + cut;
        int middleBottom = y + height - cut;
        if (middleBottom > middleTop) {
            graphics.fill(x, middleTop, x + width, middleBottom, color);
        }
        for (int row = 0; row < cut; row++) {
            int inset = cut - row;
            int line = y + height - 1 - row;
            graphics.fill(x + inset, line, x + width - inset, line + 1, color);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(this.font, Component.translatable("naruto.gui.supply.search"),
                8, 6, 0x404040, false);
        graphics.drawString(this.font, this.playerInventoryTitle,
                this.inventoryLabelX, this.inventoryLabelY, 0x404040, false);
    }

    private void renderScrollbar(GuiGraphics graphics) {
        int maxScroll = this.menu.getMaxScrollRow();
        int totalRows = this.menu.getTotalRows();
        if (maxScroll <= 0 || totalRows <= 0) {
            return;
        }
        int x = this.leftPos + SupplyChestMenu.CHEST_WIDTH - 7;
        int top = this.topPos + SupplyChestMenu.CHEST_Y;
        int height = this.rows * 18;
        graphics.fill(x, top, x + 5, top + height, 0x66000000);
        int thumbHeight = Math.max(10, height * this.rows / totalRows);
        int thumbY = top + (height - thumbHeight) * this.menu.getScrollRow() / maxScroll;
        graphics.fill(x, thumbY, x + 5, thumbY + thumbHeight, 0xFFC6C6C6);
        graphics.fill(x, thumbY, x + 1, thumbY + thumbHeight, 0xFFFFFFFF);
        graphics.fill(x + 4, thumbY, x + 5, thumbY + thumbHeight, 0xFF555555);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        // The item sprites are drawn deep inside super.render, so the amount badges have to go in
        // afterwards to land in front of them instead of under the item icon.
        this.renderAmountBadges(graphics);
        int hoveredIndex = this.hoveredSlot == null ? -1 : this.menu.slots.indexOf(this.hoveredSlot);
        if (this.hoveredSlot != null && this.hoveredSlot.hasItem()) {
            if (hoveredIndex >= 0 && hoveredIndex < this.menu.getWindowSize()) {
                int amount = this.menu.getDisplayAmount(hoveredIndex);
                java.util.List<Component> lines = new java.util.ArrayList<>();
                lines.add(this.hoveredSlot.getItem().getHoverName());
                lines.add(Component.translatable("narutoaddon:supply_chest.amount", amount));
                lines.addAll(this.getTooltipFromContainerItem(this.hoveredSlot.getItem()));
                graphics.renderTooltip(this.font, lines, java.util.Optional.empty(), mouseX, mouseY);
            } else {
                // The caster's own inventory: draw the ordinary vanilla item tooltip.
                graphics.renderTooltip(this.font, this.hoveredSlot.getItem(), mouseX, mouseY);
            }
        }
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        // Tooltips are drawn by hand in render(), so the vanilla pass must not draw a second one.
    }

    private void renderAmountBadges(GuiGraphics graphics) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 300.0F);
        for (int i = 0; i < this.menu.getWindowSize(); i++) {
            int amount = this.menu.getDisplayAmount(i);
            Slot slot = this.menu.slots.get(i);
            if (!slot.hasItem()) {
                continue;
            }
            // While the chest is frozen an emptied slot keeps its icon, so it also gets a zero badge:
            // that is how the caster sees which slot they just cleared. Ordinary slots still draw no
            // badge for one or nothing.
            boolean emptyGhost = this.shiftHeld && amount == 0;
            if (amount <= 1 && !emptyGhost) {
                continue;
            }
            String text = SupplyChestMenu.formatAmount(amount);
            graphics.drawString(this.font, text,
                    this.leftPos + slot.x + 17 - this.font.width(text),
                    this.topPos + slot.y + 9, 0xFFFFFF, true);
        }
        graphics.pose().popPose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int maxScroll = this.menu.getMaxScrollRow();
        if (maxScroll > 0 && delta != 0.0D) {
            int next = Mth.clamp(this.menu.getScrollRow() - (int) Math.signum(delta), 0, maxScroll);
            if (next != this.menu.getScrollRow()) {
                this.menu.setScrollRow(next);
                PacketHandler.sendToServer(
                        new ServerSupplyChestScrollPacket(this.menu.containerId, next));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    /** Square vanilla-style button with slightly rounded corners for the side panel. */
    private static final class RoundedButton extends Button {

        private RoundedButton(Button.Builder builder) {
            super(builder);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean highlighted = this.isHoveredOrFocused();
            int outline;
            int highlight;
            int fill;
            int shadow;
            if (!this.active) {
                outline = 0xFF000000;
                highlight = 0xFF4A4A4A;
                fill = 0xFF2C2C2C;
                shadow = 0xFF1E1E1E;
            } else if (highlighted) {
                outline = 0xFFFFFFFF;
                highlight = 0xFFAFAFAF;
                fill = 0xFF757575;
                shadow = 0xFF5C5C5C;
            } else {
                outline = 0xFF000000;
                highlight = 0xFFAAAAAA;
                fill = 0xFF6F6F6F;
                shadow = 0xFF565656;
            }
            int x = this.getX();
            int y = this.getY();
            // Outer silhouette: the 20x20 square with two-pixel cut corners.
            graphics.fill(x + 2, y, x + 18, y + 1, outline);
            graphics.fill(x + 1, y + 1, x + 19, y + 2, outline);
            graphics.fill(x, y + 2, x + 20, y + 18, outline);
            graphics.fill(x + 1, y + 18, x + 19, y + 19, outline);
            graphics.fill(x + 2, y + 19, x + 18, y + 20, outline);
            // One-pixel bevel inside the outline.
            graphics.fill(x + 2, y + 1, x + 18, y + 2, highlight);
            graphics.fill(x + 1, y + 2, x + 2, y + 18, highlight);
            graphics.fill(x + 2, y + 18, x + 18, y + 19, shadow);
            graphics.fill(x + 18, y + 2, x + 19, y + 18, shadow);
            graphics.fill(x + 2, y + 2, x + 18, y + 18, fill);
            int color = this.getFGColor() | Mth.ceil(this.alpha * 255.0F) << 24;
            this.renderString(graphics, Minecraft.getInstance().font, color);
        }
    }
}
