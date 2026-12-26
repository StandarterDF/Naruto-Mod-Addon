package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.events.ImpureResurrectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * A scroll that keeps a defeated creature's body and soul bound to its owner. Using it spends
 * chakra to bring the creature back as an impure summon that fights for the owner; the scroll is
 * held by the summon and comes back (with the summon's current health) when that summon dies or is
 * recalled.
 */
public class CapturedMobScrollItem extends Item {

    public static final String TAG_MOB_TYPE = "MobType";
    public static final String TAG_MOB_NBT = "MobNBT";
    public static final String TAG_MAX_HEALTH = "MaxHealth";
    public static final String TAG_HEALTH = "Health";
    public static final String TAG_OWNER_UUID = "OwnerUUID";
    public static final String TAG_OWNER_NAME = "OwnerName";
    public static final String TAG_MOB_NAME = "MobName";
    public static final String TAG_PLAYER_DATA = "PlayerData";

    /** Minimum chakra the summon always costs, however small the creature is. */
    public static final float MIN_SUMMON_COST = 20.0f;

    /** Health the scroll knits back while resting in its owner's inventory. */
    public static final int REGEN_INTERVAL_TICKS = 200;
    public static final float REGEN_BASE = 1.0f;
    public static final float REGEN_MASTERY = 4.0f;

    public CapturedMobScrollItem(Properties properties) {
        super(properties);
    }

    public static boolean isPlayerScroll(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(TAG_PLAYER_DATA, net.minecraft.nbt.Tag.TAG_COMPOUND);
    }

    public static CompoundTag getPlayerData(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? new CompoundTag() : tag.getCompound(TAG_PLAYER_DATA);
    }

    public static float getHealth(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0.0f : tag.getFloat(TAG_HEALTH);
    }

    public static float getMaxHealth(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0.0f : tag.getFloat(TAG_MAX_HEALTH);
    }

    public static String getMobName(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return "";
        }
        String name = tag.getString(TAG_MOB_NAME);
        return name.isEmpty() ? tag.getString(TAG_MOB_TYPE) : name;
    }

    /** Returns the creature name as a component, translating names saved as JSON. */
    public static MutableComponent getMobNameComponent(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return Component.empty();
        }
        String raw = tag.getString(TAG_MOB_NAME);
        if (raw.isEmpty()) {
            raw = tag.getString(TAG_MOB_TYPE);
        }
        if (raw.startsWith("{") || raw.startsWith("[")) {
            try {
                Component parsed = Component.Serializer.fromJson(raw);
                if (parsed != null) {
                    return parsed.copy();
                }
            } catch (RuntimeException ignored) {
                // Fall through to a literal so a corrupted tag never breaks the tooltip.
            }
        }
        return Component.literal(raw);
    }

    public static UUID getOwner(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return null;
        }
        try {
            String raw = tag.getString(TAG_OWNER_UUID);
            return raw.isEmpty() ? null : UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static String getOwnerName(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? "" : tag.getString(TAG_OWNER_NAME);
    }

    public static void setHealth(ItemStack stack, float health) {
        CompoundTag tag = stack.getOrCreateTag();
        float max = Math.max(0.0f, tag.getFloat(TAG_MAX_HEALTH));
        tag.putFloat(TAG_HEALTH, Math.max(0.0f, Math.min(health, max)));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }
        UUID owner = getOwner(stack);
        if (owner == null || !owner.equals(player.getUUID())) {
            player.displayClientMessage(Component.translatable("jutsu.fail.impure_resurrection.notowner",
                    Component.translatable("item.narutoaddon.captured_mob_scroll").withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.consume(stack);
        }
        float health = getHealth(stack);
        if (health <= 0.0f) {
            player.displayClientMessage(Component.translatable("jutsu.fail.impure_resurrection.wounded",
                    getMobNameComponent(stack).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.consume(stack);
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (ninjaData == null) {
            return InteractionResultHolder.pass(stack);
        }
        float baseCost = Math.max(MIN_SUMMON_COST, (float) Math.ceil(getMaxHealth(stack) * 0.5f));
        float cost = Mastery.cost(ninjaData, NarutoAbilities.IMPURE_RESURRECTION.get(), baseCost);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    getMobNameComponent(stack).withStyle(ChatFormatting.YELLOW)), true);
            return InteractionResultHolder.consume(stack);
        }
        boolean summoned = ImpureResurrectionEvents.beginSummonFromScroll(serverLevel, serverPlayer, stack);
        if (!summoned) {
            player.displayClientMessage(Component.translatable("jutsu.fail.impure_resurrection.invalid",
                    getMobNameComponent(stack).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.consume(stack);
        }
        ninjaData.useChakra(cost, 20);
        stack.shrink(1);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || !(entity instanceof ServerPlayer player) || stack.isEmpty()) {
            return;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_MOB_TYPE, net.minecraft.nbt.Tag.TAG_STRING)) {
            return;
        }
        UUID owner = getOwner(stack);
        if (owner == null || !owner.equals(player.getUUID())) {
            return;
        }
        float max = tag.getFloat(TAG_MAX_HEALTH);
        float health = tag.getFloat(TAG_HEALTH);
        if (max <= 0.0f || health >= max) {
            return;
        }
        if (player.tickCount % REGEN_INTERVAL_TICKS != 0) {
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        float mastery = ninjaData == null ? 0.0f
                : Mastery.level(ninjaData, NarutoAbilities.IMPURE_RESURRECTION.get());
        float masteryNorm = Math.max(0.0f, Math.min(1.0f, mastery / Mastery.FULL_LEVEL));
        float healed = REGEN_BASE + REGEN_MASTERY * masteryNorm;
        tag.putFloat(TAG_HEALTH, Math.min(max, Math.max(0.0f, health) + healed));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_MOB_TYPE, net.minecraft.nbt.Tag.TAG_STRING)) {
            tooltip.add(Component.translatable("item.narutoaddon.captured_mob_scroll.empty")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        String subjectKey = isPlayerScroll(stack)
                ? "item.narutoaddon.captured_mob_scroll.player"
                : "item.narutoaddon.captured_mob_scroll.mob";
        tooltip.add(Component.translatable(subjectKey,
                        getMobNameComponent(stack).withStyle(ChatFormatting.GOLD))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.captured_mob_scroll.health",
                        Math.round(getHealth(stack)), Math.round(getMaxHealth(stack)))
                .withStyle(ChatFormatting.GRAY));
        String ownerName = getOwnerName(stack);
        if (!ownerName.isEmpty()) {
            tooltip.add(Component.translatable("item.narutoaddon.captured_mob_scroll.owner",
                            Component.literal(ownerName).withStyle(ChatFormatting.AQUA))
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("item.narutoaddon.captured_mob_scroll.use")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
