package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.bounty.BountyContract;
import com.sekwah.narutoaddon.bounty.BountyData;
import com.sekwah.narutoaddon.bounty.BountyHints;
import com.sekwah.narutoaddon.bounty.BountyTier;
import com.sekwah.narutoaddon.bounty.ContractProfile;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.gui.flat.FlatCardButton;
import com.sekwah.narutoaddon.client.gui.flat.FlatScrollArea;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerBountyAbandonPacket;
import com.sekwah.narutoaddon.network.c2s.ServerBountyRemovePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The ninja tablet screen: a two-pane journal in the handbook's flat style. The left column lists
 * the contract holder's bounties with a status tint; the right pane prints the selected target,
 * its coordinates, distance, reward and the rumours the note leaked.
 *
 * <p>Data comes from the local player's synced {@link BountyData}, so the screen updates on its
 * own when the server changes a contract. The action button dismisses a finished contract or
 * gives up an active one through C2S packets.</p>
 */
public class TabletScreen extends Screen {

    private static final int PANEL_WIDTH = 322;
    private static final int PANEL_HEIGHT = 206;
    private static final int HEADER = 34;
    private static final int FOOTER = 22;
    private static final int LIST_WIDTH = 112;
    private static final int ROW_HEIGHT = 13;
    private static final int LINE_HEIGHT = 10;

    private static final int INFO = 0xFFE4E4E4;
    private static final int AQUA = 0xFF55D7F0;
    private static final int GOLD = 0xFFFFC857;
    private static final int ROW_MUTED = 0xFF9A9A9A;

    private final FlatScrollArea list = new FlatScrollArea();
    private String selectedId = "";
    private FlatCardButton actionButton;

    private TabletScreen() {
        super(Component.translatable("naruto.bounty.tablet.title"));
    }

    /** Opens the tablet for the local player; called from the item's right click. */
    public static void open() {
        Minecraft.getInstance().setScreen(new TabletScreen());
    }

    @Nullable
    private static BountyData localBounties() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        return data == null ? null : data.getBountyData();
    }

    private static List<BountyContract> contracts() {
        BountyData data = localBounties();
        if (data == null) {
            return List.of();
        }
        List<BountyContract> contracts = new ArrayList<>(data.getContracts());
        // Keep hunts still in progress at the top; completed and failed contracts settle below.
        contracts.sort((first, second) -> first.isActive() == second.isActive() ? 0
                : (first.isActive() ? -1 : 1));
        return contracts;
    }

    // ---------------------------------------------------------------------------------------------
    // Layout
    // ---------------------------------------------------------------------------------------------

    private int panelWidth() {
        return Math.min(PANEL_WIDTH, Math.max(200, this.width - 8));
    }

    private int panelHeight() {
        return Math.min(PANEL_HEIGHT, Math.max(120, this.height - 8));
    }

    private int panelLeft() {
        return (this.width - this.panelWidth()) / 2;
    }

    private int panelTop() {
        return (this.height - this.panelHeight()) / 2;
    }

    private int pageTop() {
        return this.panelTop() + HEADER;
    }

    private int pageBottom() {
        return this.panelTop() + this.panelHeight() - FOOTER;
    }

    private int contentsLeft() {
        return this.panelLeft() + 8;
    }

    private int dividerX() {
        return this.panelLeft() + LIST_WIDTH;
    }

    private int pageLeft() {
        return this.dividerX() + 10;
    }

    private int pageRight() {
        return this.panelLeft() + this.panelWidth() - 8;
    }

    private int listTop() {
        return this.pageTop() + 13;
    }

    private int textWidth() {
        return this.pageRight() - this.pageLeft() - 4;
    }

    @Override
    protected void init() {
        this.list.setBounds(this.contentsLeft(), this.listTop(), this.dividerX() - this.contentsLeft() - 4,
                this.pageBottom() - this.listTop());
        int bottom = this.panelTop() + this.panelHeight();
        this.actionButton = this.addRenderableWidget(new FlatCardButton(this.pageRight() - 132,
                bottom - 19, 70, 14, Component.translatable("naruto.bounty.tablet.remove"),
                this::actionSelected));
        this.actionButton.active = false;
        this.addRenderableWidget(new FlatCardButton(this.pageRight() - 58, bottom - 19, 50, 14,
                Component.translatable("naruto.guide.close"), this::onClose));
    }

    private void actionSelected() {
        if (this.selectedId.isEmpty()) {
            return;
        }
        UUID id;
        try {
            id = UUID.fromString(this.selectedId);
        } catch (IllegalArgumentException broken) {
            return;
        }
        BountyData data = localBounties();
        BountyContract selected = data == null ? null : data.find(id);
        if (selected == null) {
            return;
        }
        if (selected.isActive()) {
            PacketHandler.sendToServer(new ServerBountyAbandonPacket(id));
        } else {
            PacketHandler.sendToServer(new ServerBountyRemovePacket(id));
        }
        this.selectedId = "";
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 0.8f));
    }

    // ---------------------------------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && this.list.contains(mouseX, mouseY)) {
            List<BountyContract> contracts = contracts();
            int row = (int) ((mouseY - this.list.y() + this.list.offset()) / ROW_HEIGHT);
            if (row >= 0 && row < contracts.size()) {
                this.selectedId = contracts.get(row).getId().toString();
                Minecraft.getInstance().getSoundManager()
                        .play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0f));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.list.contains(mouseX, mouseY) && this.list.scroll(delta)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------------------------------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics graphics) {
        FlatTheme.overlay(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);

        int left = this.panelLeft();
        int top = this.panelTop();
        int right = left + this.panelWidth();
        int bottom = top + this.panelHeight();
        FlatTheme.frame(graphics, left, top, right, bottom, 0xE60C0C0C, FlatTheme.BORDER);
        graphics.fill(left + 1, top + 1, right - 1, top + 2, FlatTheme.ACCENT);
        graphics.fill(this.contentsLeft() - 4, this.pageTop(), this.dividerX(), this.pageBottom(), 0x50000000);
        graphics.fill(this.dividerX(), this.pageTop(), this.dividerX() + 1, this.pageBottom(), FlatTheme.BORDER);
        graphics.fill(this.pageLeft() - 6, this.pageTop(), this.pageRight() + 4, this.pageBottom(), 0x18FFFFFF);

        graphics.pose().pushPose();
        graphics.pose().translate(left + this.panelWidth() / 2.0f, top + 7, 0.0f);
        graphics.pose().scale(FlatTheme.TITLE_SCALE, FlatTheme.TITLE_SCALE, 1.0f);
        graphics.drawCenteredString(this.font, this.title, 0, 0, FlatTheme.TEXT);
        graphics.pose().popPose();
        graphics.drawCenteredString(this.font, Component.translatable("naruto.bounty.tablet.subtitle"),
                Math.round(left + this.panelWidth() / 2.0f), top + 19, FlatTheme.TEXT_MUTED);
        graphics.fill(left + 8, top + HEADER - 4, right - 8, top + HEADER - 3, FlatTheme.BORDER);

        graphics.drawString(this.font, Component.translatable("naruto.bounty.tablet.contents"),
                this.contentsLeft(), this.pageTop() + 2, FlatTheme.TEXT_MUTED, false);

        List<BountyContract> contracts = contracts();
        BountyContract selected = this.selectedContract(contracts);
        this.renderList(graphics, contracts, mouseX, mouseY);
        this.renderDetails(graphics, selected);
        this.renderFooter(graphics, contracts);

        if (this.actionButton != null) {
            boolean activeContract = selected != null && selected.isActive();
            this.actionButton.active = selected != null;
            this.actionButton.setMessage(Component.translatable(activeContract
                    ? "naruto.bounty.tablet.abandon" : "naruto.bounty.tablet.remove"));
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Nullable
    private BountyContract selectedContract(List<BountyContract> contracts) {
        BountyContract selected = null;
        for (BountyContract contract : contracts) {
            if (contract.getId().toString().equals(this.selectedId)) {
                selected = contract;
                break;
            }
        }
        if (selected == null && !contracts.isEmpty()) {
            selected = contracts.get(0);
            this.selectedId = selected.getId().toString();
        }
        if (selected == null) {
            this.selectedId = "";
        }
        return selected;
    }

    private void renderList(GuiGraphics graphics, List<BountyContract> contracts, int mouseX, int mouseY) {
        this.list.setContentHeight(contracts.size() * ROW_HEIGHT);
        int hovered = -1;
        if (this.list.contains(mouseX, mouseY)) {
            hovered = (int) ((mouseY - this.list.y() + this.list.offset()) / ROW_HEIGHT);
        }
        this.list.begin(graphics);
        for (int i = 0; i < contracts.size(); i++) {
            BountyContract contract = contracts.get(i);
            int y = this.list.y() - this.list.offset() + i * ROW_HEIGHT;
            if (y + ROW_HEIGHT < this.list.y() || y > this.list.y() + this.list.height()) {
                continue;
            }
            boolean active = contract.getId().toString().equals(this.selectedId);
            if (active) {
                graphics.fill(this.contentsLeft() - 3, y, this.list.x() + this.list.width(), y + ROW_HEIGHT,
                        0x40D9524E);
                graphics.fill(this.contentsLeft() - 3, y, this.contentsLeft() - 1, y + ROW_HEIGHT,
                        FlatTheme.ACCENT);
            } else if (i == hovered) {
                graphics.fill(this.contentsLeft() - 3, y, this.list.x() + this.list.width(), y + ROW_HEIGHT,
                        0x20FFFFFF);
            }
            int colour = statusColour(contract.getState());
            if (!active && contract.getState() == BountyContract.STATE_READY) {
                colour = ROW_MUTED;
            }
            String label = FlatTheme.fit(this.font, contract.getName(), this.list.width() - 4);
            graphics.drawString(this.font, label, this.contentsLeft() + 2, y + 3, colour, false);
        }
        this.list.end(graphics);
        this.list.renderScrollbar(graphics);
    }

    private void renderDetails(GuiGraphics graphics, @Nullable BountyContract contract) {
        int x = this.pageLeft();
        int width = this.textWidth();
        int y = this.pageTop() + 2;
        int bottom = this.pageBottom() - 2;
        if (contract == null) {
            for (FormattedCharSequence line : this.font.split(
                    Component.translatable("naruto.bounty.tablet.empty"), width)) {
                graphics.drawString(this.font, line, x, y, FlatTheme.TEXT_MUTED, false);
                y += LINE_HEIGHT;
            }
            return;
        }
        BountyTier tier = BountyTier.byId(contract.getTier());
        graphics.drawString(this.font, Component.literal(contract.getName()).copy()
                .withStyle(net.minecraft.ChatFormatting.BOLD), x, y, FlatTheme.ACCENT, false);
        y += 14;

        List<DetailLine> lines = new ArrayList<>();
        lines.add(new DetailLine(Component.translatable("naruto.bounty.tablet.rank",
                Component.translatable(tier.titleKey())), GOLD));
        lines.add(new DetailLine(Component.translatable("naruto.bounty.tablet.status",
                Component.translatable(statusKey(contract.getState()))),
                statusColour(contract.getState())));
        lines.add(new DetailLine(Component.translatable("naruto.bounty.tablet.coords",
                contract.getX(), contract.getY(), contract.getZ()), AQUA));
        lines.add(new DetailLine(this.distanceLine(contract), FlatTheme.TEXT_MUTED));
        lines.add(new DetailLine(Component.empty(), INFO));

        lines.add(new DetailLine(Component.translatable("naruto.bounty.tablet.reward_title")
                .withStyle(net.minecraft.ChatFormatting.BOLD), FlatTheme.TEXT));
        lines.add(new DetailLine(Component.translatable("naruto.bounty.tablet.xp",
                contract.getExperienceReward()), FlatTheme.GOOD));
        Component itemName = rewardName(contract.getRewardItem());
        int percent = Math.round(tier.dropChance() * 100.0f);
        lines.add(new DetailLine(Component.translatable("naruto.bounty.tablet.item",
                itemName, percent), GOLD));
        lines.add(new DetailLine(Component.empty(), INFO));

        lines.add(new DetailLine(Component.translatable("naruto.bounty.tablet.intel_title")
                .withStyle(net.minecraft.ChatFormatting.BOLD), FlatTheme.TEXT));
        for (ContractProfile.Hint hint : contract.getHints()) {
            lines.add(new DetailLine(Component.literal("\u2022 ").withStyle(net.minecraft.ChatFormatting.DARK_GRAY)
                    .append(BountyHints.describe(hint)), FlatTheme.TEXT_MUTED));
        }

        for (DetailLine line : lines) {
            if (y + LINE_HEIGHT > bottom) {
                break;
            }
            if (line.text().getString().isEmpty()) {
                y += 4;
                continue;
            }
            for (FormattedCharSequence wrapped : this.font.split(line.text(), width)) {
                if (y + LINE_HEIGHT > bottom) {
                    break;
                }
                graphics.drawString(this.font, wrapped, x, y, line.colour(), false);
                y += LINE_HEIGHT;
            }
        }
    }

    private Component distanceLine(BountyContract contract) {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return Component.empty();
        }
        if (!player.level().dimension().location().toString().equals(contract.getDimension())) {
            return Component.translatable("naruto.bounty.tablet.other_dimension");
        }
        double dx = contract.getX() + 0.5d - player.getX();
        double dy = contract.getY() - player.getY();
        double dz = contract.getZ() + 0.5d - player.getZ();
        int distance = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
        return Component.translatable("naruto.bounty.tablet.distance", distance);
    }

    private static Component rewardName(String itemId) {
        ResourceLocation key = ResourceLocation.tryParse(itemId);
        Item item = key == null ? null : ForgeRegistries.ITEMS.getValue(key);
        return item == null || item == Items.AIR
                ? Component.literal(itemId) : Component.translatable(item.getDescriptionId());
    }

    private void renderFooter(GuiGraphics graphics, List<BountyContract> contracts) {
        int active = 0;
        for (BountyContract contract : contracts) {
            if (contract.isActive()) {
                active++;
            }
        }
        Component counter = Component.translatable("naruto.bounty.tablet.footer",
                active, BountyData.MAX_ACTIVE, contracts.size());
        graphics.drawString(this.font, counter, this.panelLeft() + 10,
                this.panelTop() + this.panelHeight() - 15, FlatTheme.TEXT_MUTED, false);
    }

    private static String statusKey(int state) {
        return switch (state) {
            case BountyContract.STATE_SPAWNED -> "naruto.bounty.status.spawned";
            case BountyContract.STATE_COMPLETED -> "naruto.bounty.status.completed";
            case BountyContract.STATE_FAILED -> "naruto.bounty.status.failed";
            default -> "naruto.bounty.status.ready";
        };
    }

    private static int statusColour(int state) {
        return switch (state) {
            case BountyContract.STATE_SPAWNED -> GOLD;
            case BountyContract.STATE_COMPLETED -> FlatTheme.GOOD;
            case BountyContract.STATE_FAILED -> 0xFFD9524E;
            default -> FlatTheme.TEXT;
        };
    }

    private record DetailLine(Component text, int colour) {
    }
}
