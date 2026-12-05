package com.sekwah.narutoaddon.client.gui;

import com.sekwah.narutoaddon.client.gui.flat.FlatCardButton;
import com.sekwah.narutoaddon.client.gui.flat.FlatSlider;
import com.sekwah.narutoaddon.client.gui.flat.FlatTheme;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerWorldDominionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Dominion of the World, rebuilt as a flat centred panel.
 *
 * <p>A time slider with four preset cards, then three weather cards. The slider only sends when it
 * is released; a preset moves the slider and sends at once. The packet format is unchanged, so the
 * server-side validation and the existing keys keep working.</p>
 */
public class WorldDominionScreen extends Screen {

    private static final int MAX_WIDTH = 320;
    private static final int GAP = 8;
    private static final int CARD_HEIGHT = 20;
    private static final int TICKS_PER_DAY = 23999;

    private FlatSlider timeSlider;
    /** The weather the caster last picked, so the active frame follows the click immediately. */
    private int weather;

    public WorldDominionScreen() {
        super(Component.translatable("naruto.gui.senrigan.world"));
    }

    private int contentWidth() {
        return Math.min(MAX_WIDTH, this.width - 40);
    }

    private int contentLeft() {
        return (this.width - contentWidth()) / 2;
    }

    @Override
    protected void init() {
        int left = contentLeft();
        int width = contentWidth();

        int initialTime = 6000;
        if (Minecraft.getInstance().level != null) {
            initialTime = (int) (Minecraft.getInstance().level.getDayTime() % 24000L);
            this.weather = currentWeather();
        }
        this.timeSlider = new FlatSlider(left, 74, width, 26, initialTime / (double) TICKS_PER_DAY,
                Component.empty());
        this.timeSlider.onChange(value -> this.updateTimeMessage());
        this.timeSlider.onCommit(this::sendTime);
        this.updateTimeMessage();
        this.addRenderableWidget(this.timeSlider);

        int presetWidth = (width - GAP * 3) / 4;
        String[] presets = {"morning", "day", "sunset", "night"};
        int[] presetTicks = {1000, 6000, 12000, 18000};
        for (int i = 0; i < presets.length; i++) {
            int ticks = presetTicks[i];
            this.addRenderableWidget(new FlatCardButton(left + i * (presetWidth + GAP), 108,
                    presetWidth, CARD_HEIGHT,
                    Component.translatable("naruto.gui.senrigan.world." + presets[i]),
                    () -> this.applyPreset(ticks)));
        }

        int weatherWidth = (width - GAP * 2) / 3;
        this.addRenderableWidget(weatherCard((byte) 4, left, 156, weatherWidth,
                "naruto.gui.senrigan.world.clear"));
        this.addRenderableWidget(weatherCard((byte) 5, left + weatherWidth + GAP, 156, weatherWidth,
                "naruto.gui.senrigan.world.rain"));
        this.addRenderableWidget(weatherCard((byte) 6, left + (weatherWidth + GAP) * 2, 156, weatherWidth,
                "naruto.gui.senrigan.world.thunder"));

        this.addRenderableWidget(new FlatCardButton((this.width - 120) / 2, this.height - 44, 120, 20,
                Component.translatable("gui.done"), this::onClose));
    }

    private FlatCardButton weatherCard(byte action, int x, int y, int width, String key) {
        return new FlatCardButton(x, y, width, CARD_HEIGHT, Component.translatable(key), () -> {
            this.weather = action;
            PacketHandler.sendToServer(new ServerWorldDominionPacket(action, 0));
        }) {
            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                setSelected(WorldDominionScreen.this.weather == action);
                super.renderWidget(graphics, mouseX, mouseY, partialTick);
            }
        };
    }

    private void applyPreset(int ticks) {
        this.timeSlider.setValue(ticks / (double) TICKS_PER_DAY);
        this.updateTimeMessage();
        this.sendTime();
    }

    /** The number of ticks the slider currently stands for, rounded to whole in-game minutes. */
    private int timeTicks() {
        int ticks = (int) Math.round(this.timeSlider.value() * TICKS_PER_DAY);
        return Mth.clamp((ticks / 1000) * 1000, 0, 23000);
    }

    private void updateTimeMessage() {
        int tick = this.timeTicks();
        int hour = ((tick / 1000) + 6) % 24;
        int minute = ((tick % 1000) * 60) / 1000;
        String clock = String.format(Locale.ROOT, "%02d:%02d", hour, minute);
        this.timeSlider.setMessage(Component.translatable("naruto.gui.senrigan.world.timeline",
                clock, Component.translatable(this.phaseKey(tick))));
    }

    private String phaseKey(int tick) {
        if (tick >= 23000 || tick < 1000) {
            return "naruto.gui.senrigan.world.phase.dawn";
        }
        if (tick < 12000) {
            return "naruto.gui.senrigan.world.phase.day";
        }
        if (tick < 13000) {
            return "naruto.gui.senrigan.world.phase.dusk";
        }
        return "naruto.gui.senrigan.world.phase.night";
    }

    private void sendTime() {
        PacketHandler.sendToServer(new ServerWorldDominionPacket((byte) 0, this.timeTicks()));
    }

    private static int currentWeather() {
        if (Minecraft.getInstance().level == null) {
            return 4;
        }
        if (Minecraft.getInstance().level.isThundering()) {
            return 6;
        }
        return Minecraft.getInstance().level.isRaining() ? 5 : 4;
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
        FlatTheme.subtitle(graphics, this.font, this.width, 34,
                Component.translatable("naruto.gui.senrigan.world.subtitle"));
        graphics.drawString(this.font, Component.translatable("naruto.gui.senrigan.world.weather"),
                contentLeft(), 142, FlatTheme.TEXT_MUTED, false);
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
}
