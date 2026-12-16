package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.renderer.ClientRevealRenderer;
import com.sekwah.narutoaddon.client.renderer.XrayClusterer;
import com.sekwah.narutoaddon.network.s2c.ClientboundRevealPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Screen-space cards for what the Senrigan pulse found: a name, a distance and the best loot.
 *
 * <p>The geometry lives in the world (see {@link ClientRevealRenderer}), but the words do not.
 * Item models drawn as 3D billboards use depth-tested render types, so behind a wall their icons
 * vanish; HUD icons are always crisp and visible, and GUI item rendering respects shaders. Each
 * card is projected from its cluster centre through the captured view and projection of the last
 * world frame, then clamped into the screen so a vein at the edge still reads.</p>
 *
 * <p>Only one card is drawn, and only for the find nearest the crosshair line: two plates on screen
 * read as two competing answers to a single glance, and the caster can act on one of them.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class XrayLabelsOverlay {

    private XrayLabelsOverlay() {
    }

    /** One cluster prepared for the screen: where it lands, what it is called, what it holds. */
    private record Label(XrayClusterer.Cluster cluster, int screenX, int screenY, double distance,
                         float dot, ClientboundRevealPacket.ContainerInfo container,
                         Component name, ItemStack icon, int count) {
    }

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) {
            return;
        }
        INinjaData ninjaData = mc.player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !SenriganAbility.isActive(ninjaData)) {
            return;
        }
        float fade = ClientRevealData.alpha();
        if (fade < 0.2f) {
            return;
        }
        if (!ClientRevealRenderer.hasProjection()) {
            return;
        }
        List<XrayClusterer.Cluster> clusters = ClientRevealRenderer.cachedClusters();
        if (clusters == null || clusters.isEmpty()) {
            return;
        }
        Matrix4f view = ClientRevealRenderer.viewMatrix();
        Matrix4f projection = ClientRevealRenderer.projectionMatrix();
        Vec3 cam = ClientRevealRenderer.cameraPosition();

        float partial = mc.getPartialTick();
        Vec3 eye = mc.player.getEyePosition(partial);
        Vec3 look = mc.player.getViewVector(partial).normalize();

        Map<BlockPos, ClientboundRevealPacket.ContainerInfo> containersByPos = new HashMap<>();
        for (ClientboundRevealPacket.ContainerInfo info : ClientRevealData.containers()) {
            if (info != null && info.pos() != null) {
                containersByPos.putIfAbsent(info.pos(), info);
            }
        }

        List<Label> labels = new ArrayList<>();
        for (XrayClusterer.Cluster cluster : clusters) {
            if (cluster == null || cluster.blocks().isEmpty()) {
                continue;
            }
            Vec3 rel = cluster.center().subtract(cam);
            Vector4f clip = new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1f);
            clip.mul(view);
            clip.mul(projection);
            if (clip.w <= 0.05f) {
                continue;
            }
            float ndcX = clip.x / clip.w;
            float ndcY = clip.y / clip.w;
            if (Math.abs(ndcX) > 1.15f || Math.abs(ndcY) > 1.15f) {
                continue;
            }
            int screenX = Math.round((ndcX * 0.5f + 0.5f) * mc.getWindow().getGuiScaledWidth());
            int screenY = Math.round((1f - (ndcY * 0.5f + 0.5f)) * mc.getWindow().getGuiScaledHeight());

            Vec3 to = cluster.center().subtract(eye);
            double dist = to.length();
            float dot = (float) look.dot(to.scale(1.0d / Math.max(0.001d, dist)));
            if (dot < 0.94f) {
                continue;
            }

            ClientboundRevealPacket.ContainerInfo found = null;
            if (cluster.kind() == ClientboundRevealPacket.KIND_CONTAINER) {
                for (BlockPos block : cluster.blocks()) {
                    found = containersByPos.get(block);
                    if (found != null) {
                        break;
                    }
                }
            }
            ItemStack icon;
            if (found != null && !found.icon().isEmpty()) {
                icon = found.icon().copy();
            } else {
                // The coarse kind byte cannot name a modded ore: every ore outside the vanilla
                // families shares KIND_ORE_OTHER, so iconFor(kind) would label moonstone as
                // whichever ore happened to be scanned first (for example zinc). Read the real
                // block at the cluster instead and fall back to the kind icon only if it is gone.
                icon = representativeItem(mc, cluster);
                if (icon.isEmpty()) {
                    icon = ClientRevealData.iconFor(cluster.kind());
                }
            }
            Component name = icon.isEmpty()
                    ? Component.translatable("jutsu.senrigan.pulse.label.unknown")
                    : icon.getHoverName();
            labels.add(new Label(cluster, screenX, screenY, dist, dot, found, name, icon, cluster.count()));
        }
        if (labels.isEmpty()) {
            return;
        }
        // One card, and only the find nearest the crosshair line. Two ore cards on screen read as
        // two competing answers to a single glance, and the caster can only act on one of them.
        labels.sort(Comparator.comparingDouble(Label::dot).reversed());
        labels = new ArrayList<>(List.of(labels.get(0)));

        GuiGraphics gui = event.getGuiGraphics();
        Font font = mc.font;
        int guiWidth = mc.getWindow().getGuiScaledWidth();
        int guiHeight = mc.getWindow().getGuiScaledHeight();
        int textAlpha = Mth.clamp((int) (fade * 255f), 0, 255);
        int headerColour = (textAlpha << 24) | 0xF2F2F2;
        int distanceColour = (textAlpha << 24) | 0x7FD4FF;
        int plateAlpha = Mth.clamp((int) (fade * 0x99), 0, 255);
        int plate = (plateAlpha << 24);
        int accentAlpha = Mth.clamp((int) (fade * 0xCC), 0, 255);

        List<int[]> placed = new ArrayList<>(4);
        int maxTextWidth = 240 - 24;
        for (Label label : labels) {
            // A container is one find, not a vein: its card is its name, and the contents row
            // below says everything else. Ores keep the vein count.
            boolean containerCard = label.cluster().kind() == ClientboundRevealPacket.KIND_CONTAINER;
            String header = containerCard
                    ? label.name().getString()
                    : Component.translatable("jutsu.senrigan.pulse.label.count",
                            label.name(), label.count()).getString();
            String distance = Component.translatable("jutsu.senrigan.pulse.distance",
                    (int) Math.round(label.distance())).getString();
            if (font.width(header) > maxTextWidth) {
                header = font.plainSubstrByWidth(header, maxTextWidth);
            }
            if (font.width(distance) > maxTextWidth) {
                distance = font.plainSubstrByWidth(distance, maxTextWidth);
            }
            List<ItemStack> row = new ArrayList<>(4);
            if (label.container() != null && label.container().items() != null) {
                for (ItemStack stack : label.container().items()) {
                    if (stack != null && !stack.isEmpty()) {
                        row.add(stack.copy());
                        if (row.size() >= 4) {
                            break;
                        }
                    }
                }
            }
            int width = Math.max(font.width(header), font.width(distance)) + 24;
            width = Mth.clamp(width, 96, 240);
            int height = 20 + (row.isEmpty() ? 10 : 18);
            int maxX = Math.max(4, guiWidth - width - 4);
            int maxY = Math.max(4, guiHeight - height - 4);
            int x = Mth.clamp(label.screenX() - width / 2, 4, maxX);
            int y = Mth.clamp(label.screenY() - height - 10, 4, maxY);

            // The list above is already cut to the single nearest card, so this guard never fires;
            // it only keeps cards from stacking unreadable text if more than one is ever drawn.
            if (overlaps(placed, x, y, width, height)) {
                continue;
            }
            placed.add(new int[]{x, y, width, height});

            gui.fill(x, y, x + width, y + height, plate);
            float[] rgb = ClientRevealRenderer.kindColour(label.cluster().kind());
            int ri = Mth.clamp((int) (rgb[0] * 255f), 0, 255);
            int gi = Mth.clamp((int) (rgb[1] * 255f), 0, 255);
            int bi = Mth.clamp((int) (rgb[2] * 255f), 0, 255);
            int accent = (accentAlpha << 24) | (ri << 16) | (gi << 8) | bi;
            gui.fill(x, y, x + width, y + 1, accent);
            gui.fill(x, y + height - 1, x + width, y + height, accent);

            // Icons do not fade: GuiGraphics owns its blend and a half-transparent item is
            // harder to recognise than a solid one on a fading plate.
            if (!label.icon().isEmpty()) {
                gui.renderItem(label.icon(), x + 3, y + 2);
            }
            gui.drawString(font, header, x + 21, y + 4, headerColour, true);
            gui.drawString(font, distance, x + 21, y + 4 + font.lineHeight, distanceColour, false);

            if (!row.isEmpty()) {
                int ix = x + 3;
                int iy = y + 21;
                for (ItemStack stack : row) {
                    gui.renderItem(stack, ix, iy);
                    // Count over the bottom-right of the icon, like a hotbar stack, right-aligned
                    // so "x64" never bleeds into the next icon.
                    String amount = "x" + stack.getCount();
                    float scale = 0.6f;
                    float amountWidth = font.width(amount) * scale;
                    float amountHeight = font.lineHeight * scale;
                    gui.pose().pushPose();
                    gui.pose().translate(ix + 16f - amountWidth - 1f,
                            iy + 16f - amountHeight - 1f, 0f);
                    gui.pose().scale(scale, scale, 1f);
                    gui.drawString(font, amount, 0f, 0f, (textAlpha << 24) | 0xFFFFFF, true);
                    gui.pose().popPose();
                    ix += 18;
                }
            }
        }
    }

    /** The item of the real block under a cluster, so its card carries its own name and icon. */
    private static ItemStack representativeItem(Minecraft mc, XrayClusterer.Cluster cluster) {
        if (mc.level == null) {
            return ItemStack.EMPTY;
        }
        for (BlockPos pos : cluster.blocks()) {
            BlockState state = mc.level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            ItemStack stack = new ItemStack(state.getBlock().asItem());
            if (!stack.isEmpty()) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Axis-aligned rectangle overlap, used to keep projected cards from piling up. */
    private static boolean overlaps(List<int[]> placed, int x, int y, int width, int height) {
        for (int[] rect : placed) {
            if (x < rect[0] + rect[2] && x + width > rect[0]
                    && y < rect[1] + rect[3] && y + height > rect[1]) {
                return true;
            }
        }
        return false;
    }
}
