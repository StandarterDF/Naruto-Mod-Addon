package com.sekwah.narutoaddon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Client-side readout of the Senrigan's eye over living bodies.
 *
 * <p>Every body in the eye's bubble is marked with a small neon diamond at the centre of its body,
 * drawn through walls at {@code AFTER_WEATHER} with the depth test off. A body standing clear of
 * the crowd also carries its name under the diamond; in a pack of three or more the name is dropped
 * and only the diamond remains, because a dozen overlapping names is noise rather than information.
 * </p>
 *
 * <p>The one body the crosshair is actually on is handled differently: its diamond goes away, it
 * gains the vanilla glowing outline (see {@code SenriganFocusGlowMixin}), and the compact health and
 * fate card appears over its head. That is the only card the eye draws, so the picture stays quiet
 * even when the whole field is full of bodies.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenriganThreatOverlay {

    /** The eye's bubble. The server rolls a body's fate at 32, so the card may be empty at the rim. */
    private static final double RANGE = 35.0d;

    /** Over how many blocks at the rim the marker fades out instead of blinking off. */
    private static final double RIM_FADE = 4.0d;

    /** A body with at least this many neighbours inside {@link #CROWD_RADIUS} loses its name. */
    private static final double CROWD_RADIUS = 3.5d;
    private static final int CROWD_LIMIT = 2;

    /** How wide a name may grow before it is cut. Normal names never reach it. */
    private static final int LABEL_WIDTH = 200;

    /** Name scale in blocks per font pixel. */
    private static final float NAME_SCALE = 0.015f;

    /** Card scale in blocks per font pixel. */
    private static final float CARD_SCALE = 0.018f;

    /** Loot icons shown on the card before the rest become a "+N". */
    private static final int MAX_LOOT_ICONS = 4;

    /** How often the nearby-body list is rebuilt, in client ticks; marks are still built every frame. */
    private static final int SCAN_INTERVAL_TICKS = 2;

    /** Extra reach of the cached query so a fast-moving caster does not outrun the scan between refreshes. */
    private static final double SCAN_MARGIN = 6.0d;

    /** Upper bound on floating names one frame may draw; the nearest bodies win. */
    private static final int MAX_NAME_LABELS = 12;

    private static final int FULL_BRIGHT = 0xF000F0;

    /**
     * Nearby living bodies, refreshed every {@link #SCAN_INTERVAL_TICKS} ticks. The per-frame pass
     * still checks liveness, distance and the crosshair against the fresh positions, so movement stays
     * smooth; only the world query itself is throttled.
     */
    private static final List<LivingEntity> nearbyCache = new ArrayList<>();
    private static ClientLevel scannedLevel;
    private static int scanTtl;

    /**
     * The body the crosshair is on, or null. Written once per frame by {@link #render} and read by
     * {@code SenriganFocusGlowMixin}; both are on the client thread.
     */
    private static LivingEntity focusedEntity;

    /**
     * Render types rebuilt without the depth test. The item renderer asks for ordinary depth-tested
     * types, and the type's own setup re-enables LEQUAL at flush time, so calling
     * {@link RenderSystem#disableDepthTest()} around the flush is not enough: the icons would still
     * disappear behind a wall. Each requested type is mapped once to a twin that keeps its vertex
     * format and atlas but never touches the depth test.
     */
    private static final Map<RenderType, RenderType> XRAY_TYPES = new IdentityHashMap<>();
    private static int xrayCounter;

    private static final RenderStateShard.TransparencyStateShard TRANSLUCENT =
            new RenderStateShard.TransparencyStateShard("narutoaddon_translucent",
                    () -> {
                        RenderSystem.enableBlend();
                        RenderSystem.defaultBlendFunc();
                    },
                    () -> {
                        RenderSystem.disableBlend();
                        RenderSystem.defaultBlendFunc();
                    });

    private static final RenderStateShard.TransparencyStateShard GLINT_TRANSPARENCY =
            new RenderStateShard.TransparencyStateShard("narutoaddon_glint",
                    () -> {
                        RenderSystem.enableBlend();
                        RenderSystem.blendFuncSeparate(
                                GlStateManager.SourceFactor.SRC_COLOR, GlStateManager.DestFactor.ONE,
                                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
                    },
                    () -> {
                        RenderSystem.disableBlend();
                        RenderSystem.defaultBlendFunc();
                    });

    private static final RenderStateShard.TexturingStateShard ITEM_GLINT_TEXTURING =
            new RenderStateShard.TexturingStateShard("narutoaddon_item_glint",
                    () -> setupGlintTexturing(8.0f), RenderSystem::resetTextureMatrix);
    private static final RenderStateShard.TexturingStateShard ENTITY_GLINT_TEXTURING =
            new RenderStateShard.TexturingStateShard("narutoaddon_entity_glint",
                    () -> setupGlintTexturing(0.16f), RenderSystem::resetTextureMatrix);

    /** The vanilla "always" shard: setup and cleanup leave the depth state exactly as it was. */
    private static final RenderStateShard.DepthTestStateShard NO_DEPTH =
            new RenderStateShard.DepthTestStateShard("always", GL11.GL_ALWAYS);

    private static final RenderStateShard.CullStateShard NO_CULL = new RenderStateShard.CullStateShard(false);
    private static final RenderStateShard.LightmapStateShard LIGHTMAP = new RenderStateShard.LightmapStateShard(true);
    private static final RenderStateShard.OverlayStateShard OVERLAY = new RenderStateShard.OverlayStateShard(true);
    private static final RenderStateShard.WriteMaskStateShard COLOR_WRITE =
            new RenderStateShard.WriteMaskStateShard(true, false);

    private SenriganThreatOverlay() {
    }

    /** Whether the given body is the one the crosshair is on; read by the glow mixin. */
    public static boolean isFocused(Entity entity) {
        return entity != null && entity == focusedEntity;
    }

    public static void clearFocus() {
        focusedEntity = null;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        INinjaData ninjaData = mc.player == null ? null
                : mc.player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !SenriganAbility.isActive(ninjaData)) {
            ClientThreatDrops.clear();
            focusedEntity = null;
            clearScan();
        } else if (scanTtl > 0) {
            scanTtl--;
        }
    }

    private static void clearScan() {
        nearbyCache.clear();
        scannedLevel = null;
        scanTtl = 0;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) {
            ClientThreatDrops.clear();
            focusedEntity = null;
            clearScan();
            return;
        }
        INinjaData ninjaData = mc.player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !SenriganAbility.isActive(ninjaData)
                || !com.sekwah.narutoaddon.client.senrigan.SenriganVisionSettings.get().showsThreats()) {
            ClientThreatDrops.clear();
            focusedEntity = null;
            clearScan();
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        Vector3f forward = camera.getLookVector();
        Vec3 look = new Vec3(forward.x(), forward.y(), forward.z());
        float partial = event.getPartialTick();

        if (scanTtl <= 0 || scannedLevel != mc.level) {
            nearbyCache.clear();
            nearbyCache.addAll(mc.level.getEntitiesOfClass(LivingEntity.class,
                    mc.player.getBoundingBox().inflate(RANGE + SCAN_MARGIN),
                    entity -> entity != mc.player && !(entity instanceof ArmorStand)));
            scannedLevel = mc.level;
            scanTtl = SCAN_INTERVAL_TICKS;
        }
        List<LivingEntity> nearby = nearbyCache;
        if (nearby.isEmpty()) {
            focusedEntity = null;
            return;
        }

        List<Mark> marks = new ArrayList<>(nearby.size());
        LivingEntity focus = null;
        double nearestHit = Double.MAX_VALUE;
        // The card belongs to the body the crosshair is actually on, not to the one nearest the line
        // of sight: glancing past a cow while walking must not open it. So this is a real pick
        // against the hitbox - vanilla's rule - only with the eye's reach instead of the arm's.
        Vec3 rayEnd = cam.add(look.scale(RANGE + RIM_FADE));
        for (LivingEntity entity : nearby) {
            if (entity.isRemoved() || !entity.isAlive() || entity.isSpectator()) {
                continue;
            }
            // Armour stands are scenery with a hitbox, not a body the eye reads.
            if (entity instanceof ArmorStand) {
                continue;
            }
            Vec3 position = entity.getPosition(partial);
            double distance = position.distanceTo(cam);
            if (distance > RANGE) {
                continue;
            }
            float pct = Mth.clamp(entity.getHealth() / Math.max(1f, entity.getMaxHealth()), 0f, 1f);
            float fade = (float) Mth.clamp((RANGE - distance) / RIM_FADE, 0.0d, 1.0d);
            fade = fade * fade * (3f - 2f * fade);

            AABB box = entity.getBoundingBox()
                    .move(position.subtract(entity.position()))
                    .inflate(entity.getPickRadius());
            // A body the camera is already inside (a tall one leaning over the eye) has no entry
            // point to find, so it is taken as hit at zero distance.
            double along = box.contains(cam)
                    ? 0d
                    : box.clip(cam, rayEnd).map(hit -> hit.distanceTo(cam)).orElse(Double.MAX_VALUE);
            if (along < nearestHit) {
                nearestHit = along;
                focus = entity;
            }

            marks.add(new Mark(entity, position.x, position.y, position.z,
                    entity.getBbHeight() * 0.5d, distance, fade, pct, colourOf(entity)));
        }
        // The eye closed on that body, or the caster looked away: the glow has to go with it.
        focusedEntity = focus;
        if (marks.isEmpty()) {
            return;
        }

        PoseStack pose = new PoseStack();
        // AFTER_WEATHER hands over the level pose stack, which at this point holds the camera view
        // and nothing else. The modelview is pinned to identity so this matrix is the only transform,
        // exactly like the vanilla entity pass.
        pose.mulPoseMatrix(event.getPoseStack().last().pose());

        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        try {
            drawDiamonds(pose, cam, marks);
            drawNames(mc, pose, cam, marks, crowdCounts(marks));
            drawFocusCard(mc, pose, cam, marks);
        } finally {
            RenderSystem.lineWidth(1.0f);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    // ---------------------------------------------------------------------------------------
    // Passive mode: a diamond on every body except the focused one.
    // ---------------------------------------------------------------------------------------

    private static void drawDiamonds(PoseStack pose, Vec3 cam, List<Mark> marks) {
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        long time = Minecraft.getInstance().level == null ? 0L : Minecraft.getInstance().level.getGameTime();

        boolean any = false;
        for (Mark mark : marks) {
            if (mark.entity() == focusedEntity) {
                continue;
            }
            // A body farther away keeps a roughly constant screen size, so a far diamond does not
            // shrink into a single pixel and a close one does not become a plate.
            float size = 0.075f + (float) mark.distance() * 0.0018f;
            float pulse = 0.85f + 0.15f * Mth.sin(time * 0.15f + mark.entity().getId());
            float alpha = 0.90f * mark.fade() * pulse;
            float[] rgb = mark.rgb();

            pose.pushPose();
            pose.translate((float) (mark.x() - cam.x), (float) (mark.y() + mark.halfHeight() - cam.y),
                    (float) (mark.z() - cam.z));
            pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
            Matrix4f matrix = pose.last().pose();
            builder.vertex(matrix, 0f, size, 0f).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
            builder.vertex(matrix, size, 0f, 0f).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
            builder.vertex(matrix, 0f, -size, 0f).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
            builder.vertex(matrix, -size, 0f, 0f).color(rgb[0], rgb[1], rgb[2], alpha).endVertex();
            pose.popPose();
            any = true;
        }
        if (!any) {
            builder.endOrDiscardIfEmpty();
            return;
        }

        beginAdditive();
        BufferUploader.drawWithShader(builder.end());
        endAdditive();
    }

    /**
     * Names under the diamonds of bodies that stand clear of the crowd. A body with two or more
     * neighbours inside 3.5 blocks is left as a diamond only: in a pack the names would overlap into
     * a wall of text that names nobody.
     *
     * <p>{@code neighbours} holds the crowd count for each mark, in the same order, and is computed
     * once per frame by {@link #crowdCounts(List)}.</p>
     */
    private static void drawNames(Minecraft mc, PoseStack pose, Vec3 cam, List<Mark> marks, int[] neighbours) {
        // Keep the nearest MAX_NAME_LABELS bodies that are allowed a name. In a large crowd the
        // rest stay as diamonds: a wall of identical far-away labels costs text batches and reads
        // no better than a marker.
        int[] chosen = new int[MAX_NAME_LABELS];
        int chosenCount = 0;
        for (int i = 0; i < marks.size(); i++) {
            Mark mark = marks.get(i);
            if (mark.entity() == focusedEntity || neighbours[i] >= CROWD_LIMIT) {
                continue;
            }
            if (chosenCount < MAX_NAME_LABELS) {
                chosen[chosenCount++] = i;
            } else {
                int farthest = 0;
                for (int j = 1; j < MAX_NAME_LABELS; j++) {
                    if (marks.get(chosen[j]).distance() > marks.get(chosen[farthest]).distance()) {
                        farthest = j;
                    }
                }
                if (mark.distance() < marks.get(chosen[farthest]).distance()) {
                    chosen[farthest] = i;
                }
            }
        }
        if (chosenCount == 0) {
            return;
        }

        Font font = mc.font;
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        boolean any = false;

        for (int c = 0; c < chosenCount; c++) {
            Mark mark = marks.get(chosen[c]);
            float size = 0.075f + (float) mark.distance() * 0.0018f;
            String name = font.plainSubstrByWidth(identityName(mark.entity()), LABEL_WIDTH);
            int alpha = Mth.clamp((int) (mark.fade() * 0.75f * 255f), 0, 255);
            int colour = (alpha << 24) | 0xFFFFFF;

            pose.pushPose();
            pose.translate((float) (mark.x() - cam.x), (float) (mark.y() + mark.halfHeight() - cam.y),
                    (float) (mark.z() - cam.z));
            pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            pose.scale(-NAME_SCALE, -NAME_SCALE, NAME_SCALE);
            // Just below the diamond in screen pixels, not in blocks: the diamond grows with distance
            // and the name has to follow it.
            float y = size / NAME_SCALE + 1.5f;
            font.drawInBatch(name, -font.width(name) / 2f, y, colour, false,
                    pose.last().pose(), buffer, Font.DisplayMode.SEE_THROUGH, 0, FULL_BRIGHT);
            pose.popPose();
            any = true;
        }
        if (!any) {
            return;
        }

        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        buffer.endBatch();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    /**
     * How many other marked bodies sit inside {@link #CROWD_RADIUS} of each mark, indexed like
     * {@code marks}. Counted once per frame through a spatial hash: the marks are bucketed into
     * cells of the crowd radius, so a body only ever looks at its own cell and the 26 around it
     * instead of at every other mark. The count still stops at {@link #CROWD_LIMIT}, because that
     * is all the name rule needs.
     */
    private static int[] crowdCounts(List<Mark> marks) {
        int[] counts = new int[marks.size()];
        if (marks.size() <= CROWD_LIMIT) {
            return counts;
        }
        Map<Cell, List<Integer>> grid = new HashMap<>();
        for (int i = 0; i < marks.size(); i++) {
            grid.computeIfAbsent(cellOf(marks.get(i)), key -> new ArrayList<>()).add(i);
        }
        double limit = CROWD_RADIUS * CROWD_RADIUS;
        for (int i = 0; i < marks.size(); i++) {
            Mark mark = marks.get(i);
            Cell cell = cellOf(mark);
            int count = 0;
            search:
            for (int ox = -1; ox <= 1; ox++) {
                for (int oy = -1; oy <= 1; oy++) {
                    for (int oz = -1; oz <= 1; oz++) {
                        List<Integer> bucket = grid.get(new Cell(cell.x() + ox, cell.y() + oy, cell.z() + oz));
                        if (bucket == null) {
                            continue;
                        }
                        for (int index : bucket) {
                            if (index == i) {
                                continue;
                            }
                            Mark other = marks.get(index);
                            double dx = other.x() - mark.x();
                            double dy = other.y() - mark.y();
                            double dz = other.z() - mark.z();
                            if (dx * dx + dy * dy + dz * dz < limit && ++count >= CROWD_LIMIT) {
                                break search;
                            }
                        }
                    }
                }
            }
            counts[i] = count;
        }
        return counts;
    }

    /** The crowd-radius cell a mark falls in. */
    private static Cell cellOf(Mark mark) {
        return new Cell((int) Math.floor(mark.x() / CROWD_RADIUS),
                (int) Math.floor(mark.y() / CROWD_RADIUS),
                (int) Math.floor(mark.z() / CROWD_RADIUS));
    }

    /** One cell of the crowd grid; a full 3D key without packing world coordinates into a long. */
    private record Cell(int x, int y, int z) {
    }

    // ---------------------------------------------------------------------------------------
    // Focus mode: the compact health and loot card over the body the crosshair is on.
    // ---------------------------------------------------------------------------------------

    private static void drawFocusCard(Minecraft mc, PoseStack pose, Vec3 cam, List<Mark> marks) {
        Mark mark = null;
        for (Mark candidate : marks) {
            if (candidate.entity() == focusedEntity) {
                mark = candidate;
                break;
            }
        }
        if (mark == null) {
            return;
        }
        LivingEntity entity = mark.entity();
        Font font = mc.font;
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        MultiBufferSource icons = type -> buffer.getBuffer(seeThrough(type));

        List<ItemStack> loot = ClientThreatDrops.get(entity.getId());
        int shown = Math.min(loot.size(), MAX_LOOT_ICONS);
        String more = loot.size() > shown ? "+" + (loot.size() - shown) : "";

        // The plate is sized from the text below, so the name is not cut to fit a fixed card: a
        // cut-off "Железный голе" reads as a bug, not as a short name. The cap only stops a
        // deliberately silly custom name from spanning half the screen.
        String name = font.plainSubstrByWidth(identityName(entity), LABEL_WIDTH);
        String title = name + " " + Mth.ceil(entity.getHealth()) + "/" + Mth.ceil(entity.getMaxHealth());

        float iconSize = font.lineHeight;
        float gap = 2f;
        float moreWidth = more.isEmpty() ? 0f : font.width(more) * 0.6f + 2f;
        float rowWidth = shown * iconSize + Math.max(0, shown - 1) * gap + moreWidth;
        float width = Math.max(font.width(title), rowWidth);
        float rowTop = font.lineHeight + 2f;
        float height = rowTop + (shown > 0 ? iconSize + 6f : 0f);

        pose.pushPose();
        pose.translate((float) (mark.x() - cam.x),
                (float) (mark.y() + entity.getBbHeight() + 0.5d - cam.y),
                (float) (mark.z() - cam.z));
        pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        pose.scale(-CARD_SCALE, -CARD_SCALE, CARD_SCALE);
        Matrix4f matrix = pose.last().pose();

        drawPlate(matrix, mark, width, height);

        int hpColour = 0xFF000000 | Mth.hsvToRgb(mark.healthPct() / 3f, 0.85f, 1f);
        font.drawInBatch(title, -font.width(title) / 2f, 0f, hpColour, false,
                matrix, buffer, Font.DisplayMode.SEE_THROUGH, 0, FULL_BRIGHT);

        if (shown > 0) {
            float x = -rowWidth / 2f;
            for (int i = 0; i < shown; i++) {
                ItemStack stack = loot.get(i);
                if (stack.isEmpty()) {
                    continue;
                }
                pose.pushPose();
                pose.translate(x + iconSize / 2f, rowTop + iconSize / 2f, 0f);
                // The billboard pose is rotated 180 degrees for a y-down font space; item models are
                // not authored for that, so two negative axes cancel the flip for the icon.
                pose.scale(-iconSize, -iconSize, 1f);
                mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.GUI, FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, pose, icons, mc.level, 0);
                pose.popPose();

                String amount = "x" + stack.getCount();
                pose.pushPose();
                pose.translate(x + iconSize / 2f, rowTop + iconSize + 1f, 0f);
                pose.scale(0.6f, 0.6f, 1f);
                int amountWidth = font.width(amount);
                font.drawInBatch(amount, -amountWidth / 2f, 0f, 0xFFFFFFFF, false,
                        pose.last().pose(), buffer, Font.DisplayMode.SEE_THROUGH, 0, FULL_BRIGHT);
                pose.popPose();

                x += iconSize + gap;
            }
            if (!more.isEmpty()) {
                pose.pushPose();
                pose.translate(x, rowTop + iconSize * 0.5f + 1f, 0f);
                pose.scale(0.6f, 0.6f, 1f);
                font.drawInBatch(more, 0f, 0f, 0xFFB8C4D0, false,
                        pose.last().pose(), buffer, Font.DisplayMode.SEE_THROUGH, 0, FULL_BRIGHT);
                pose.popPose();
            }
        }
        pose.popPose();

        // The whole card is a "through the wall" readout: text and icons are flushed with the depth
        // test still off, and the item types were swapped for depth-free twins above.
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        buffer.endBatch();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    /** The dark backing plate of the card, plus a coloured hairline along its top edge. */
    private static void drawPlate(Matrix4f matrix, Mark mark, float width, float height) {
        float x0 = -width / 2f - 2.5f;
        float x1 = width / 2f + 2.5f;
        float y0 = -1.5f;
        float y1 = height + 1.5f;
        float alpha = 0.42f * mark.fade();
        float[] rgb = mark.rgb();

        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        builder.vertex(matrix, x0, y0, 0f).color(0.02f, 0.03f, 0.05f, alpha).endVertex();
        builder.vertex(matrix, x0, y1, 0f).color(0.02f, 0.03f, 0.05f, alpha).endVertex();
        builder.vertex(matrix, x1, y1, 0f).color(0.02f, 0.03f, 0.05f, alpha).endVertex();
        builder.vertex(matrix, x1, y0, 0f).color(0.02f, 0.03f, 0.05f, alpha).endVertex();
        // One-pixel accent in the marker colour: the plate and the diamond read as one marker.
        builder.vertex(matrix, x0, y0, 0f).color(rgb[0], rgb[1], rgb[2], 0.85f * mark.fade()).endVertex();
        builder.vertex(matrix, x0, y0 + 1f, 0f).color(rgb[0], rgb[1], rgb[2], 0.85f * mark.fade()).endVertex();
        builder.vertex(matrix, x1, y0 + 1f, 0f).color(rgb[0], rgb[1], rgb[2], 0.85f * mark.fade()).endVertex();
        builder.vertex(matrix, x1, y0, 0f).color(rgb[0], rgb[1], rgb[2], 0.85f * mark.fade()).endVertex();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferUploader.drawWithShader(builder.end());
    }

    // ---------------------------------------------------------------------------------------
    // State, colours and the see-through item pipeline.
    // ---------------------------------------------------------------------------------------

    private static void beginAdditive() {
        RenderSystem.enableBlend();
        // Additive: the marker is light, not paint, so it adds to whatever is behind it.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
    }

    private static void endAdditive() {
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
    }

    /** The name the eye reads: the true body behind a henge, or the ordinary display name. */
    private static String identityName(LivingEntity entity) {
        String revealed = ClientMobHengeData.trueName(entity.getId());
        return revealed.isEmpty() ? entity.getDisplayName().getString() : revealed;
    }

    /** Hostile bodies burn neon pink-red; peaceful ones sit in the eye's cold cyan. */
    private static float[] colourOf(LivingEntity entity) {
        boolean hostile = entity instanceof Enemy;
        String originalType = ClientMobHengeData.originalType(entity.getId());
        if (!originalType.isEmpty()) {
            hostile = net.minecraft.world.entity.EntityType.byString(originalType)
                    .map(type -> type.getCategory() == net.minecraft.world.entity.MobCategory.MONSTER)
                    .orElse(hostile);
        }
        if (hostile) {
            return new float[]{1.0f, 0.22f, 0.45f};
        }
        return new float[]{0.30f, 0.95f, 1.00f};
    }

    /**
     * A twin of the requested render type that keeps its vertex format and atlas but skips the depth
     * test, so an item model drawn in the world can be seen through a wall. The depth shard is the
     * vanilla "always" one, which touches no GL state at all: the caller's disableDepthTest stands.
     */
    private static RenderType seeThrough(RenderType requested) {
        RenderType cached = XRAY_TYPES.get(requested);
        if (cached != null) {
            return cached;
        }
        String typeName = requested.toString().toLowerCase(Locale.ROOT);
        boolean glint = typeName.contains("glint");
        RenderType.CompositeState.CompositeStateBuilder state = RenderType.CompositeState.builder();
        if (glint) {
            boolean entityGlint = typeName.contains("entity_glint");
            boolean armorEntityGlint = typeName.contains("armor_entity_glint");
            boolean armorGlint = typeName.contains("armor_glint");
            boolean direct = typeName.contains("direct");
            boolean translucent = typeName.contains("translucent");
            RenderStateShard.ShaderStateShard shader;
            if (armorEntityGlint) {
                shader = new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeArmorEntityGlintShader);
            } else if (entityGlint) {
                shader = direct
                        ? new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeEntityGlintDirectShader)
                        : new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeEntityGlintShader);
            } else if (armorGlint) {
                shader = new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeArmorGlintShader);
            } else if (translucent) {
                shader = new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeGlintTranslucentShader);
            } else if (direct) {
                shader = new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeGlintDirectShader);
            } else {
                shader = new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeGlintShader);
            }
            state.setShaderState(shader)
                    .setTextureState(new RenderStateShard.TextureStateShard(
                            entityGlint || armorGlint
                                    ? ItemRenderer.ENCHANTED_GLINT_ENTITY
                                    : ItemRenderer.ENCHANTED_GLINT_ITEM,
                            true, false))
                    .setTransparencyState(GLINT_TRANSPARENCY)
                    .setTexturingState(entityGlint || armorEntityGlint
                            ? ENTITY_GLINT_TEXTURING : ITEM_GLINT_TEXTURING);
        } else if (requested.format() == DefaultVertexFormat.BLOCK) {
            state.setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeTranslucentShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setTransparencyState(TRANSLUCENT)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY);
        } else {
            state.setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeEntityTranslucentShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setTransparencyState(TRANSLUCENT)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY);
        }
        RenderType created = RenderType.create("narutoaddon_senrigan_loot_" + (xrayCounter++),
                requested.format(), requested.mode(), 2048, false, true,
                state.setDepthTestState(NO_DEPTH)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(true));
        // A resource reload can hand out new type instances; the map is a cache, not a history.
        if (XRAY_TYPES.size() > 64) {
            XRAY_TYPES.clear();
        }
        XRAY_TYPES.put(requested, created);
        return created;
    }

    private static void setupGlintTexturing(float scale) {
        long millis = (long) (Util.getMillis()
                * Minecraft.getInstance().options.glintSpeed().get() * 8.0);
        float u = (float) (millis % 110000L) / 110000.0f;
        float v = (float) (millis % 30000L) / 30000.0f;
        Matrix4f matrix = new Matrix4f().translation(-u, v, 0.0f);
        matrix.rotateZ((float) (Math.PI / 18.0)).scale(scale);
        RenderSystem.setTextureMatrix(matrix);
    }

    /** One body prepared for the pass: its interpolated place, distance, fade and colours. */
    private record Mark(LivingEntity entity, double x, double y, double z, double halfHeight,
                        double distance, float fade, float healthPct, float[] rgb) {
    }
}
