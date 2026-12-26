package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.sekwah.narutoaddon.client.ClientAuraCodes;
import com.sekwah.narutoaddon.client.renderer.ModeAura;
import com.sekwah.narutoaddon.client.renderer.ModeAuraLayer;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Draws a mob's stance aura as a normal render layer, inside the same pose the body is drawn in.
 *
 * <p>The code comes from {@code ClientAuraCodes}, stamped by {@code network/MobAuraBroadcast}; mob
 * styles are server-side persistent data and cannot be read on the client. Shadow clones already
 * have their own layer, so this skips them.</p>
 *
 * <p>A layer, not a {@code RenderLivingEvent.Post} hook: Forge fires Post after the renderer has
 * popped the entity transform, so drawing a model there put the shell at the wrong place and
 * orientation. A layer runs alongside the armour and held-item layers, with the body's own pose
 * stack, so every mob model lines up with its aura.</p>
 */
public class MobModeAuraLayer<T extends LivingEntity, M extends EntityModel<T>>
        extends RenderLayer<T, M> {

    /** Bits of the per-texture mask: which of the villager hat parts that texture actually paints. */
    private static final int HAT_MASK = 1;
    private static final int RIM_MASK = 2;

    /**
     * Vanilla villager textures are authored on a 64x64 sheet. The hat box lives at u32..64,
     * v0..18 and the brim at u30..64, v47..64; both shapes are always present in the model, and
     * the base skin leaves those regions transparent unless a type or profession overlay paints
     * them. The aura sheet is opaque everywhere, so drawing the raw model lit up the farmer's
     * straw hat on every villager.
     */
    private static final int SHEET = 64;
    private static final int HAT_U0 = 32;
    private static final int HAT_U1 = 64;
    private static final int HAT_V0 = 0;
    private static final int HAT_V1 = 18;
    private static final int RIM_U0 = 30;
    private static final int RIM_U1 = 64;
    private static final int RIM_V0 = 47;
    private static final int RIM_V1 = 64;

    private static final ResourceLocation VILLAGER_BASE =
            new ResourceLocation("minecraft", "textures/entity/villager/villager.png");
    private static final Map<ResourceLocation, Integer> HAT_MASKS = new ConcurrentHashMap<>();

    public MobModeAuraLayer(RenderLayerParent<T, M> renderer) {
        super(renderer);
    }

    /** Drops the sampled hat masks when resource packs reload, so new textures are read again. */
    public static void clearHatCache() {
        HAT_MASKS.clear();
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                       T entity, float limbSwing, float limbSwingAmount, float partialTick,
                       float ageInTicks, float netHeadYaw, float headPitch) {
        if (!(entity instanceof Mob mob) || mob instanceof ShadowCloneEntity) {
            return;
        }
        ModeAura aura = ModeAura.fromCode(ClientAuraCodes.get(mob.getId()));
        if (aura == null) {
            return;
        }
        ModelPart hat = null;
        ModelPart rim = null;
        boolean oldHat = true;
        boolean oldRim = true;
        if (this.getParentModel() instanceof VillagerModel<?> villagerModel) {
            ModelPart head = villagerModel.getHead();
            if (head.hasChild("hat")) {
                ModelPart hatPart = head.getChild("hat");
                if (hatPart.hasChild("hat_rim")) {
                    hat = hatPart;
                    rim = hatPart.getChild("hat_rim");
                    oldHat = hat.visible;
                    oldRim = rim.visible;
                    if (mob instanceof Villager villager) {
                        int mask = hatMask(villager);
                        hat.visible = oldHat && (mask & HAT_MASK) != 0;
                        rim.visible = oldRim && (mask & RIM_MASK) != 0;
                    } else {
                        // Wandering traders and other VillagerModel bodies have no profession
                        // overlay: only the model's own skin can paint the hat, never the brim.
                        rim.visible = false;
                    }
                }
            }
        }
        try {
            ModeAuraLayer.drawShell(this.getParentModel(), poseStack, buffer, aura,
                    aura.alphaAt(ageInTicks), ageInTicks, true);
        } finally {
            if (hat != null) {
                hat.visible = oldHat;
            }
            if (rim != null) {
                rim.visible = oldRim;
            }
        }
    }

    /** Which hat parts this villager's actual skin layers paint, as the HAT/RIM mask bits. */
    private static int hatMask(Villager villager) {
        VillagerData data = villager.getVillagerData();
        int mask = textureMask(VILLAGER_BASE);
        ResourceLocation type = BuiltInRegistries.VILLAGER_TYPE.getKey(data.getType());
        if (type != null) {
            mask |= textureMask(villagerTexture("type", type));
        }
        if (!villager.isBaby() && data.getProfession() != VillagerProfession.NONE) {
            ResourceLocation profession = BuiltInRegistries.VILLAGER_PROFESSION.getKey(data.getProfession());
            if (profession != null) {
                mask |= textureMask(villagerTexture("profession", profession));
            }
        }
        return mask;
    }

    private static ResourceLocation villagerTexture(String folder, ResourceLocation key) {
        return new ResourceLocation(key.getNamespace(),
                "textures/entity/villager/" + folder + "/" + key.getPath() + ".png");
    }

    /**
     * Reads a villager skin once and records whether it has opaque pixels in the hat and brim UV
     * regions. Sampled from the real resource, so resource packs and modded professions match the
     * silhouette vanilla actually draws for them.
     */
    private static int textureMask(ResourceLocation texture) {
        return HAT_MASKS.computeIfAbsent(texture, location -> {
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(location);
            if (resource.isEmpty()) {
                return 0;
            }
            try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
                int width = image.getWidth();
                int height = image.getHeight();
                if (width <= 0 || height <= 0) {
                    return 0;
                }
                boolean hat = hasOpaquePixel(image,
                        scaled(HAT_U0, width), scaled(HAT_V0, height),
                        scaled(HAT_U1, width), scaled(HAT_V1, height));
                boolean rim = hasOpaquePixel(image,
                        scaled(RIM_U0, width), scaled(RIM_V0, height),
                        scaled(RIM_U1, width), scaled(RIM_V1, height));
                return (hat ? HAT_MASK : 0) | (rim ? RIM_MASK : 0);
            } catch (IOException | RuntimeException unreadable) {
                return 0;
            }
        });
    }

    private static int scaled(int texel, int size) {
        return Math.max(0, Math.min(size, Math.round(texel * size / (float) SHEET)));
    }

    private static boolean hasOpaquePixel(NativeImage image, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if ((image.getPixelRGBA(x, y) >>> 24) != 0) {
                    return true;
                }
            }
        }
        return false;
    }
}
