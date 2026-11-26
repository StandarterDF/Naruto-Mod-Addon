package com.sekwah.narutoaddon.client.renderer;

import com.sekwah.narutoaddon.item.armor.NarutoArmorItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-only half of {@link NarutoArmorItem}: the worn model and the item extensions.
 *
 * <p>The armour item itself lives in the common package and is loaded on a dedicated server, so it
 * must not carry a {@link HumanoidModel} field or build the extensions itself. The model is kept
 * here, keyed by the item, and looked up lazily when the renderer asks for it - the model is baked
 * on a resource reload, long after {@code initializeClient} ran.</p>
 */
public final class NarutoArmorClient {

    private static final Map<NarutoArmorItem, HumanoidModel<? extends LivingEntity>> ARMOR_MODELS =
            new ConcurrentHashMap<>();

    private NarutoArmorClient() {
    }

    /** Wires an armour item to the model baked for it; {@code null} drops the model. */
    public static void setArmorModel(NarutoArmorItem item, @Nullable HumanoidModel<? extends LivingEntity> model) {
        if (model == null) {
            ARMOR_MODELS.remove(item);
        } else {
            ARMOR_MODELS.put(item, model);
        }
    }

    /** Vanilla client extensions for one addon armour piece. */
    public static IClientItemExtensions createExtensions(NarutoArmorItem item) {
        return new IClientItemExtensions() {

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return NarutoRenderEvents.NARUTO_RENDERER;
            }

            @Override
            public HumanoidModel<?> getHumanoidArmorModel(LivingEntity entityLiving, ItemStack itemStack,
                                                          EquipmentSlot armorSlot, HumanoidModel<?> _default) {
                HumanoidModel<? extends LivingEntity> model = ARMOR_MODELS.get(item);
                return model != null ? model : _default;
            }
        };
    }
}
