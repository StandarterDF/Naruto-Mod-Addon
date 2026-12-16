package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiPhaseAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The mode line: active mode labels and the Gate counter at a glance.
 *
 * <p>A caster can have an eye open, a body mode active and sage mode running all at the same time,
 * and each of those is drawn on the body in a way that is hard to read from the inside: the aura is
 * behind the camera, and a cloak looks much like the next cloak. The line shows which modes are
 * active and the current Gate rank without opening the jutsu menu and without a single texture.</p>
 *
 * <p>Only active labels and the Gate counter are shown, and only for state the server has already
 * synced: the eye helpers and the toggle set are the same state the modes run on, so the line can
 * never claim a mode is up when it is not. It is capped at {@link #MAX_LINES} short lines in the
 * top-left corner - the one part of the screen the chakra and stamina bars, which sit at the bottom
 * centre, never reach.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ModeHudOverlay {

    /** Left edge of the line, clear of the hotbar and of the bars at the bottom. */
    private static final int X = 8;

    /** Top edge of the line, the first free row of the HUD. */
    private static final int Y = 8;

    private static final int LINE_HEIGHT = 10;

    /**
     * Never more than this many lines, so a caster with everything up still sees the world.
     *
     * <p>One body pair (the divided and settled cloaks travel together), one eye, one auxiliary,
     * Sage, and a vessel can all be up at once - five or six short labels in Russian, which do not
     * fit in three 150-pixel lines. Four lines keep every slot visible before the "+N" fold kicks in.</p>
     */
    private static final int MAX_LINES = 4;

    /** How wide a line may grow before the next label wraps, in GUI pixels. */
    private static final int MAX_WIDTH = 150;

    private static final int LABEL_COLOUR = 0xFFF2F2F2;

    /** Default GUI lightmap value used by {@code GuiGraphics#drawString}. */
    private static final int GUI_LIGHT = 15728880;

    private static final Component SEPARATOR = Component.literal(", ");

    /**
     * Last rendered block. Rebuilding the label list and measuring every candidate line costs a
     * little on every frame; the labels only actually change when one of the synced values in
     * {@link #stateKey} changes or the language is reloaded, so the baked lines are kept until then.
     */
    private static String cachedKey = "";
    private static FormattedCharSequence[] cachedLines = new FormattedCharSequence[0];

    private ModeHudOverlay() {
    }

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.level == null) {
            return;
        }
        Player player = minecraft.player;
        if (!player.isAlive()) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !ninjaData.isNinjaModeEnabled()) {
            return;
        }
        String key = stateKey(player, ninjaData, minecraft);
        if (!key.equals(cachedKey)) {
            cachedKey = key;
            List<Component> labels = activeLabels(player, ninjaData);
            if (labels.isEmpty()) {
                cachedLines = new FormattedCharSequence[0];
                return;
            }
            List<Component> wrapped = wrap(minecraft.font, labels);
            FormattedCharSequence[] baked = new FormattedCharSequence[wrapped.size()];
            for (int line = 0; line < baked.length; line++) {
                baked[line] = wrapped.get(line).getVisualOrderText();
            }
            cachedLines = baked;
        }
        if (cachedLines.length == 0) {
            return;
        }
        GuiGraphics guiGraphics = event.getGuiGraphics();
        Font font = minecraft.font;
        Matrix4f matrix = guiGraphics.pose().last().pose();
        MultiBufferSource buffer = guiGraphics.bufferSource();
        for (int line = 0; line < cachedLines.length; line++) {
            font.drawInBatch(cachedLines[line], X, Y + line * LINE_HEIGHT, LABEL_COLOUR, true,
                    matrix, buffer, Font.DisplayMode.NORMAL, 0, GUI_LIGHT);
        }
        guiGraphics.flush();
    }

    /**
     * Compact snapshot of every live value the block shows, plus the active language (translation
     * text and therefore line width change on a language reload). Two equal keys always produce the
     * same lines; anything visible changing produces a different key.
     */
    private static String stateKey(Player player, INinjaData ninjaData, Minecraft minecraft) {
        boolean sixPaths = ToggleState.isActive(ninjaData, SixPathsModeAbility.ID);
        boolean kamui = ToggleState.isActive(ninjaData, KamuiPhaseAbility.ID);
        int kamuiSeconds = -1;
        if (kamui) {
            int maxSeconds = NarutoConfig.kamuiPhaseMaxSeconds;
            kamuiSeconds = maxSeconds <= 0 ? 0
                    : Math.max(0, maxSeconds - (int) Math.floor(ninjaData.getModeElapsedSeconds(KamuiPhaseAbility.ID)));
        }
        StringBuilder key = new StringBuilder(64);
        key.append(GateCounterOverlay.gatesOpen(player, ninjaData)).append(',')
                .append(ByakuganAbility.isActive(ninjaData)).append(',')
                .append(SharinganAbility.isActive(ninjaData)).append(',')
                .append(RinneganAbility.isActive(ninjaData)).append(',')
                .append(SenriganAbility.isActive(ninjaData)).append(',')
                .append(TenseiganAbility.isActive(ninjaData)).append(',')
                .append(DharmaEyeAbility.isActive(ninjaData)).append(',')
                .append(sixPaths).append(':').append(sixPaths ? ninjaData.getSixPathsOrbs() : -1).append(',')
                .append(ToggleState.isActive(ninjaData, CurseSealOneAbility.ID)
                        || ToggleState.isActive(ninjaData, CurseSealTwoAbility.ID)).append(',')
                .append(ToggleState.isActive(ninjaData, ChakraCloakAbility.ID)).append(',')
                .append(ToggleState.isActive(ninjaData, TailedCloakAbility.ID)).append(',')
                .append(ToggleState.isActive(ninjaData, DividedCloakAbility.ID)).append(',')
                .append(ToggleState.isActive(ninjaData, PerfectCloakAbility.ID)).append(',')
                .append(ninjaData.getSealVesselIntegrity()).append(',')
                .append(ToggleState.isActive(ninjaData, LightningModeAbility.ID)).append(',')
                .append(kamui).append(':').append(kamuiSeconds).append(',')
                .append(GudodamaFormAbility.isActive(ninjaData) ? 1
                        : (SusanooAbility.isActive(ninjaData) || SusanooKagutsuchiAbility.isActive(ninjaData)) ? 2 : 0).append(',')
                .append(ninjaData.isSageMode()).append(',')
                .append(ninjaData.getNightVisionTicks() > 0).append(',')
                .append(ninjaData.getRestedTimer() / 20).append(',')
                .append(minecraft.getLanguageManager().getSelected());
        return key.toString();
    }

    /**
     * @return one short label per mode that is up, in the order the modes are listed in the menu: the
     *         gate rank first (it is the one stance with no other source), then eyes, body modes,
     *         the modes that are not toggles at all, and the rest timer last
     */
    private static List<Component> activeLabels(Player player, INinjaData ninjaData) {
        List<Component> labels = new ArrayList<>();
        Component gates = GateCounterOverlay.line(player, ninjaData);
        if (gates != null) {
            labels.add(gates);
        }
        if (ByakuganAbility.isActive(ninjaData)) {
            labels.add(label("byakugan"));
        }
        if (SharinganAbility.isActive(ninjaData)) {
            labels.add(label("sharingan"));
        }
        if (RinneganAbility.isActive(ninjaData)) {
            labels.add(label("rinnegan"));
        }
        if (SenriganAbility.isActive(ninjaData)) {
            labels.add(label("senrigan"));
        }
        if (TenseiganAbility.isActive(ninjaData)) {
            // The eye is a state, not a counter: its orbs sit behind the Six Paths halo unseen, so a
            // number here would claim a resource the player cannot see on the body.
            labels.add(label("tenseigan"));
        }
        if (DharmaEyeAbility.isActive(ninjaData)) {
            labels.add(label("dharma"));
        }
        // The body modes are read through ToggleState: a stance opened from the jutsu menu sits in the
        // addon's set under its narutoaddon id, one opened with its combo sits in the base set under
        // the narutomod id, and a raw set lookup only ever saw one of the two.
        if (ToggleState.isActive(ninjaData, SixPathsModeAbility.ID)) {
            labels.add(Component.translatable("naruto.gui.mode.six_paths_orbs",
                    Math.max(0, ninjaData.getSixPathsOrbs())));
        }
        if (ToggleState.isActive(ninjaData, CurseSealOneAbility.ID)
                || ToggleState.isActive(ninjaData, CurseSealTwoAbility.ID)) {
            labels.add(label("curse_seal"));
        }
        if (ToggleState.isActive(ninjaData, ChakraCloakAbility.ID)) {
            labels.add(label("chakra_cloak"));
        }
        if (ToggleState.isActive(ninjaData, TailedCloakAbility.ID)) {
            labels.add(label("tailed_cloak"));
        }
        if (ToggleState.isActive(ninjaData, DividedCloakAbility.ID)) {
            labels.add(label("divided_cloak"));
        }
        if (ToggleState.isActive(ninjaData, PerfectCloakAbility.ID)) {
            labels.add(label("perfect_cloak"));
        }
        if (ninjaData.getSealVesselIntegrity() > 0) {
            labels.add(Component.translatable("naruto.gui.mode.vessel",
                    ninjaData.getSealVesselIntegrity()));
        }
        if (ToggleState.isActive(ninjaData, LightningModeAbility.ID)) {
            labels.add(label("lightning_mode"));
        }
        if (ToggleState.isActive(ninjaData, KamuiPhaseAbility.ID)) {
            labels.add(phaseLabel(ninjaData));
        }
        // One auxiliary line at a time. The flame stage is the same construct as the bare ribs, so
        // it shares their label instead of taking a second slot on the line.
        if (GudodamaFormAbility.isActive(ninjaData)) {
            labels.add(label("gudodama_form"));
        } else if (SusanooAbility.isActive(ninjaData) || SusanooKagutsuchiAbility.isActive(ninjaData)) {
            labels.add(label("susanoo"));
        }
        // Sage mode is entered with a cast rather than kept as a toggle, so it is read from its own
        // synced flag - the same one the nature energy bar is drawn from. It is a state, not a body
        // slot: it reads beside a cloak rather than taking the cloak's place.
        if (ninjaData.isSageMode()) {
            labels.add(label("sage_mode"));
        }
        // Night vision is a timed tap rather than a toggle, so its synced lifetime is the active state.
        if (ninjaData.getNightVisionTicks() > 0) {
            labels.add(Component.translatable("naruto.skill.mind_nightvision.name"));
        }
        // The rest timer a caster checks before re-entering a stance: how much of the rested
        // regeneration window is left. It arrives in the same synced snapshot the chakra timer reads.
        // The gate afterglow is a separate clock and is not mixed in here - it cools on its own time constant.
        int rested = ninjaData.getRestedTimer();
        if (rested > 0) {
            labels.add(Component.translatable("naruto.gui.mode.rest", rested / 20));
        }
        return labels;
    }

    private static Component label(String mode) {
        return Component.translatable("naruto.gui.mode." + mode);
    }

    /**
     * The phasing label carries the time the body can stay smoke. The stance ends on its own after
     * {@link NarutoConfig#kamuiPhaseMaxSeconds} (120 seconds by default), so this is the number a
     * caster needs while walking through a wall. The elapsed clock is the same synced one the
     * chakra forecast reads, so the line and the bar cannot disagree; a zero limit means the
     * stance is unbounded and gets the plain label.
     */
    private static Component phaseLabel(INinjaData ninjaData) {
        int maxSeconds = NarutoConfig.kamuiPhaseMaxSeconds;
        if (maxSeconds <= 0) {
            return label("kamui_phasing");
        }
        float elapsed = ninjaData.getModeElapsedSeconds(KamuiPhaseAbility.ID);
        int left = Math.max(0, maxSeconds - (int) Math.floor(elapsed));
        return Component.translatable("naruto.gui.mode.kamui_phasing_timer", mmss(left));
    }

    /** Same {@code mm:ss} shape the chakra bar timer uses, so both countdowns read alike. */
    private static String mmss(int total) {
        return String.format(Locale.ROOT, "%02d:%02d", total / 60, total % 60);
    }

    /**
     * Packs the labels into at most {@link #MAX_LINES} lines, wrapping on width rather than on a fixed
     * count because the labels are translated and a Russian one is not the same length as an English
     * one. Whatever does not fit is folded into a count on the last line rather than dropped in
     * silence.
     */
    private static List<Component> wrap(Font font, List<Component> labels) {
        List<Component> lines = new ArrayList<>();
        MutableComponent current = Component.empty();
        boolean firstInLine = true;
        int placed = 0;
        for (Component label : labels) {
            MutableComponent candidate = firstInLine
                    ? Component.empty().append(label)
                    : Component.empty().append(current).append(SEPARATOR).append(label);
            if (!firstInLine && font.width(candidate) > MAX_WIDTH) {
                if (lines.size() == MAX_LINES - 1) {
                    break;
                }
                lines.add(current);
                current = Component.empty().append(label);
                placed++;
                continue;
            }
            current = candidate;
            firstInLine = false;
            placed++;
        }
        lines.add(current);
        int hidden = labels.size() - placed;
        if (hidden > 0) {
            int last = lines.size() - 1;
            lines.set(last, Component.empty().append(lines.get(last))
                    .append(Component.translatable("naruto.gui.mode.more", hidden)));
        }
        return lines;
    }
}
