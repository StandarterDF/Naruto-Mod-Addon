package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.client.gui.flat.FlatCardButton;
import com.sekwah.narutoaddon.client.gui.flat.FlatEditBox;
import com.sekwah.narutoaddon.client.gui.flat.FlatScrollArea;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.client.gui.flat.FlatToggleCard;
import com.sekwah.narutoaddon.client.senrigan.SenriganOreRegistry;
import com.sekwah.narutoaddon.client.senrigan.SenriganVisionSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The far eye's vision filter: which layers it draws and which ores it ignores.
 *
 * <p>Two flat tabs share one frame. "Общее" is a two-column grid of layer switches; "Руды" is the
 * dynamic ore table discovered from the pack's {@code forge:ores} tags, searchable by ore or mod
 * name and scrolled with the shared {@link FlatScrollArea}. Every card follows the Kamui palette,
 * so an active ore and an active layer light up the same way.</p>
 */
public class SenriganVisionScreen extends Screen {

    private static final int MAX_WIDTH = 360;
    private static final int GAP = 8;
    private static final int TAB_HEIGHT = 20;
    private static final int CARD_HEIGHT = 30;
    private static final int ROW_STEP = CARD_HEIGHT + GAP;

    private final SenriganVisionSettings settings = SenriganVisionSettings.get();
    private final FlatScrollArea scroll = new FlatScrollArea();
    private final List<OreCard> oreCards = new ArrayList<>();

    private boolean oresTab;
    private String query = "";
    private FlatEditBox search;

    public SenriganVisionScreen() {
        super(Component.translatable("naruto.senrigan.menu.title"));
    }

    private int contentWidth() {
        return Math.min(MAX_WIDTH, this.width - 40);
    }

    private int contentLeft() {
        return (this.width - contentWidth()) / 2;
    }

    private int tabsTop() {
        return 52;
    }

    private int bodyTop() {
        return 84;
    }

    private int doneTop() {
        // Above the vanilla hotbar, which still shows through the translucent scrim.
        return this.height - 44;
    }

    @Override
    protected void init() {
        this.oreCards.clear();
        int left = contentLeft();
        int width = contentWidth();

        int tabWidth = Math.min(120, (width - GAP) / 2);
        int tabsWidth = tabWidth * 2 + GAP;
        int tabsLeft = (this.width - tabsWidth) / 2;
        this.addRenderableWidget(new FlatCardButton(tabsLeft, tabsTop(), tabWidth, TAB_HEIGHT,
                Component.translatable("naruto.senrigan.menu.tab.general"), () -> this.switchTab(false))
                .setSelected(!this.oresTab));
        this.addRenderableWidget(new FlatCardButton(tabsLeft + tabWidth + GAP, tabsTop(), tabWidth,
                TAB_HEIGHT, Component.translatable("naruto.senrigan.menu.tab.ores"),
                () -> this.switchTab(true)).setSelected(this.oresTab));

        if (!this.oresTab) {
            this.initGeneral(left, width);
        } else {
            this.initOres(left, width);
        }

        this.addRenderableWidget(new FlatCardButton((this.width - 120) / 2, doneTop(), 120, TAB_HEIGHT,
                Component.translatable("gui.done"), this::onClose));
    }

    private void switchTab(boolean ores) {
        if (this.oresTab == ores) {
            return;
        }
        this.oresTab = ores;
        this.rebuildWidgets();
    }

    private void initGeneral(int left, int width) {
        int column = (width - GAP) / 2;
        this.addRenderableWidget(new FlatToggleCard(left, bodyTop(), column, CARD_HEIGHT,
                Component.translatable("naruto.senrigan.menu.threats"),
                () -> this.settings.threats,
                () -> this.toggle(() -> this.settings.threats = !this.settings.threats)));
        this.addRenderableWidget(new FlatToggleCard(left + column + GAP, bodyTop(), column, CARD_HEIGHT,
                Component.translatable("naruto.senrigan.menu.structures"),
                () -> this.settings.structures,
                () -> this.toggle(() -> this.settings.structures = !this.settings.structures)));
        this.addRenderableWidget(new FlatToggleCard(left, bodyTop() + ROW_STEP, column, CARD_HEIGHT,
                Component.translatable("naruto.senrigan.menu.containers"),
                () -> this.settings.containers,
                () -> this.toggle(() -> this.settings.containers = !this.settings.containers)));
        this.addRenderableWidget(new FlatToggleCard(left + column + GAP, bodyTop() + ROW_STEP, column,
                CARD_HEIGHT, Component.translatable("naruto.senrigan.menu.mechanisms"),
                () -> this.settings.mechanisms,
                () -> this.toggle(() -> this.settings.mechanisms = !this.settings.mechanisms)));
        this.addRenderableWidget(new FlatToggleCard(left, bodyTop() + ROW_STEP * 2, column, CARD_HEIGHT,
                Component.translatable("naruto.senrigan.menu.ores"),
                () -> this.settings.ores,
                () -> this.toggle(() -> this.settings.ores = !this.settings.ores)));
    }

    private void initOres(int left, int width) {
        boolean stacked = width < 330;
        int buttonWidth = 92;
        int searchWidth = stacked ? width : width - buttonWidth * 2 - GAP * 2;
        this.search = new FlatEditBox(this.font, left, bodyTop(), searchWidth, TAB_HEIGHT,
                Component.translatable("naruto.senrigan.menu.search"));
        this.search.setMaxLength(40);
        this.search.setValue(this.query);
        this.search.setResponder(value -> {
            this.query = value;
            this.scroll.clamp();
            this.rebuildOreCards();
        });
        this.addRenderableWidget(this.search);

        int buttonsY = stacked ? bodyTop() + TAB_HEIGHT + GAP : bodyTop();
        int buttonsLeft = stacked ? left : left + searchWidth + GAP;
        this.addRenderableWidget(new FlatCardButton(buttonsLeft, buttonsY, buttonWidth, TAB_HEIGHT,
                Component.translatable("naruto.senrigan.menu.enable_all"), () -> this.setAllOres(true)));
        this.addRenderableWidget(new FlatCardButton(buttonsLeft + buttonWidth + GAP, buttonsY,
                buttonWidth, TAB_HEIGHT, Component.translatable("naruto.senrigan.menu.disable_all"),
                () -> this.setAllOres(false)));

        int gridTop = buttonsY + TAB_HEIGHT + GAP;
        int gridBottom = doneTop() - GAP;
        this.scroll.setBounds(left, gridTop, width, Math.max(10, gridBottom - gridTop));
        this.rebuildOreCards();
    }

    private void toggle(Runnable change) {
        change.run();
        this.settings.save();
        this.rebuildWidgets();
    }

    private void setAllOres(boolean enabled) {
        List<String> ids = new ArrayList<>();
        for (SenriganOreRegistry.OreEntry entry : SenriganOreRegistry.entries()) {
            ids.add(entry.id());
        }
        this.settings.setAllOres(enabled, ids);
        if (enabled) {
            this.settings.ores = true;
        }
        this.settings.save();
        this.rebuildWidgets();
    }

    private List<SenriganOreRegistry.OreEntry> filteredOres() {
        String needle = this.query.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            return SenriganOreRegistry.entries();
        }
        List<SenriganOreRegistry.OreEntry> found = new ArrayList<>();
        for (SenriganOreRegistry.OreEntry entry : SenriganOreRegistry.entries()) {
            if (entry.name().toLowerCase(Locale.ROOT).contains(needle)
                    || entry.modName().toLowerCase(Locale.ROOT).contains(needle)) {
                found.add(entry);
            }
        }
        return found;
    }

    private void rebuildOreCards() {
        this.oreCards.clear();
        if (!this.oresTab) {
            return;
        }
        // The grid is measured against the scroll viewport, not the outer content width: the
        // scrollbar sits just outside it, and using the wider value cut the right border off.
        int column = (this.scroll.width() - GAP) / 2;
        List<SenriganOreRegistry.OreEntry> entries = this.filteredOres();
        int rows = (entries.size() + 1) / 2;
        this.scroll.setContentHeight(rows * ROW_STEP);
        for (int i = 0; i < entries.size(); i++) {
            int col = i % 2;
            int row = i / 2;
            OreCard card = new OreCard(entries.get(i), this.scroll.x() + col * (column + GAP),
                    this.scroll.y() + row * ROW_STEP, column, CARD_HEIGHT);
            this.oreCards.add(card);
        }
    }

    private int enabledOreCount() {
        int count = 0;
        for (SenriganOreRegistry.OreEntry entry : SenriganOreRegistry.entries()) {
            if (this.settings.isOreEnabled(entry.id())) {
                count++;
            }
        }
        return count;
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        FlatTheme.overlay(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        FlatTheme.title(graphics, this.font, this.width, 16, this.title);
        int total = SenriganOreRegistry.entries().size();
        FlatTheme.subtitle(graphics, this.font, this.width, 34,
                Component.translatable("naruto.senrigan.menu.subtitle", enabledOreCount(), total));

        if (this.oresTab) {
            this.scroll.begin(graphics);
            for (OreCard card : this.oreCards) {
                card.setY(card.baseY() - this.scroll.offset());
                card.render(graphics, mouseX, mouseY, partialTick);
            }
            this.scroll.end(graphics);
            this.scroll.renderScrollbar(graphics);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.oresTab && button == 0 && this.scroll.contains(mouseX, mouseY)) {
            for (OreCard card : this.oreCards) {
                card.setY(card.baseY() - this.scroll.offset());
                if (card.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
            return false;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.oresTab && this.scroll.contains(mouseX, mouseY)) {
            return this.scroll.scroll(delta);
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.onClose();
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
        this.settings.save();
        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
    }

    /** One ore switch: icon, localised name, source mod and a status word. */
    private class OreCard extends FlatCardButton {

        private final SenriganOreRegistry.OreEntry entry;
        private final int baseY;

        private OreCard(SenriganOreRegistry.OreEntry entry, int x, int y, int width, int height) {
            super(x, y, width, height, Component.literal(entry.name()), () -> {
            });
            this.entry = entry;
            this.baseY = y;
        }

        private int baseY() {
            return this.baseY;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            setSelected(SenriganVisionScreen.this.settings.isOreEnabled(this.entry.id()));
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
            boolean on = SenriganVisionScreen.this.settings.isOreEnabled(this.entry.id());
            ItemStack icon = this.entry.icon();
            graphics.renderItem(icon, this.getX() + 6, this.getY() + (this.height - 16) / 2);
            int textX = this.getX() + 28;
            int textWidth = this.width - 28 - 34;
            graphics.drawString(SenriganVisionScreen.this.font,
                    FlatTheme.fit(SenriganVisionScreen.this.font, this.entry.name(), textWidth),
                    textX, this.getY() + 5, FlatTheme.TEXT, false);
            graphics.drawString(SenriganVisionScreen.this.font,
                    FlatTheme.fit(SenriganVisionScreen.this.font, this.entry.modName(), textWidth),
                    textX, this.getY() + 16, FlatTheme.TEXT_MUTED, false);
            Component status = Component.translatable(on
                    ? "naruto.senrigan.menu.on" : "naruto.senrigan.menu.off");
            int colour = on ? FlatTheme.GOOD : FlatTheme.TEXT_MUTED;
            graphics.drawString(SenriganVisionScreen.this.font, status,
                    this.getX() + this.width - 6 - SenriganVisionScreen.this.font.width(status),
                    this.getY() + (this.height - 8) / 2, colour, false);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            SenriganVisionScreen.this.settings.setOreEnabled(this.entry.id(),
                    !SenriganVisionScreen.this.settings.isOreEnabled(this.entry.id()));
            SenriganVisionScreen.this.settings.save();
        }
    }
}
