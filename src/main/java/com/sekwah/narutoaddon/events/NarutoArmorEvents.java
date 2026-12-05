package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.armor.NarutoArmorItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Hands out what the mod's armour is for.
 *
 * <p>The pieces are ninja kit, so what they carry is chakra rather than armour points: headbands
 * help a caster get their chakra back, ANBU masks widen the pool, flak jackets and the Akatsuki
 * cloak put more into the body. The bonuses live on the items themselves (see
 * {@link NarutoArmorItem.Bonus}) and are summed here every tick from whatever is actually worn, so
 * taking a piece off takes its bonus with it with no bookkeeping.</p>
 *
 * <p>Server side only: the numbers that matter are the chakra pool and the player's own health
 * attribute, both of which the client reads synced copies of.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class NarutoArmorEvents {

    /**
     * Fixed identity for the armour's max health modifier, so the same one is replaced rather than
     * stacked up every time the worn set changes.
     */
    private static final UUID HEALTH_MODIFIER_ID = UUID.fromString("6c1f4d2a-7b3e-4a51-9d2f-0f5b8c1a7e42");
    private static final String HEALTH_MODIFIER_NAME = "narutomod.armor.health";

    // Cached enchantment lookups: registry access every tick is expensive.
    private static Enchantment CACHED_CHAKRA_BOOST;
    private static Enchantment CACHED_STAMINA_BOOST;
    private static Enchantment CACHED_CHAKRA_REGEN;
    private static Enchantment CACHED_STAMINA_REGEN;
    private static Enchantment CACHED_SENIN_BOOST;
    private static Enchantment CACHED_SENIN_REGEN;
    private static boolean enchantmentsResolved = false;
    private static net.minecraft.core.RegistryAccess cachedRegistryAccess;

    private static void resolveEnchantments(net.minecraft.world.level.Level level) {
        // Re-resolve when the registry access changes (new world / reloaded datapacks).
        if (enchantmentsResolved && level.registryAccess() == cachedRegistryAccess) {
            return;
        }
        var reg = level.registryAccess().registry(Registries.ENCHANTMENT).orElse(null);
        if (reg == null) {
            return;
        }
        CACHED_CHAKRA_BOOST = reg.get(new ResourceLocation("narutoaddon", "chakra_boost"));
        CACHED_STAMINA_BOOST = reg.get(new ResourceLocation("narutoaddon", "stamina_boost"));
        CACHED_CHAKRA_REGEN = reg.get(new ResourceLocation("narutoaddon", "chakra_regen"));
        CACHED_STAMINA_REGEN = reg.get(new ResourceLocation("narutoaddon", "stamina_regen"));
        CACHED_SENIN_BOOST = reg.get(new ResourceLocation("narutoaddon", "senin_chakra"));
        CACHED_SENIN_REGEN = reg.get(new ResourceLocation("narutoaddon", "senin_regen"));
        cachedRegistryAccess = level.registryAccess();
        enchantmentsResolved = true;
    }

    /**
     * What the worn set pours back into the chakra pool on its own, in points per second: the sum of
     * the pieces' {@code chakraRegenPerSecond} bonuses plus one point per level of the chakra regen
     * enchantment. This is the same number {@link #onLivingTick} pays in once a second; the mode
     * timer asks for it without waiting for that tick, so its forecast counts the inflow the caster
     * will actually receive.
     *
     * <p>Server side and read-only: it only looks at the four armour slots, so it is cheap enough to
     * call from the once-a-second forecast.</p>
     */
    public static float passiveChakraRegenPerSecond(Player player) {
        resolveEnchantments(player.level());
        float regen = 0.0f;
        for (ItemStack piece : player.getInventory().armor) {
            NarutoArmorItem.Bonus bonus = piece.getItem() instanceof NarutoArmorItem armor
                    ? armor.getBonus()
                    : com.sekwah.narutoaddon.item.armor.ArmorBonuses.bonusFor(piece);
            if (bonus != null && !bonus.isEmpty()) {
                regen += bonus.chakraRegenPerSecond();
            }
            if (CACHED_CHAKRA_REGEN != null) {
                regen += EnchantmentHelper.getItemEnchantmentLevel(CACHED_CHAKRA_REGEN, piece);
            }
        }
        return regen;
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            float chakraCapacity = 0.0f;
            float maxHealth = 0.0f;
            float chakraRegen = 0.0f;
            float enchantChakra = 0.0f;
            float enchantStamina = 0.0f;
            float enchantChakraRegen = 0.0f;
            float enchantStaminaRegen = 0.0f;
            float enchantSenin = 0.0f;
            float enchantSeninRegen = 0.0f;
            for (ItemStack piece : player.getInventory().armor) {
                // A piece the addon registered carries its bonus on the item; a piece aliased from the
                // base 1.8.1 (masks, flak jackets, ANBU armour, the Akatsuki cloak) cannot, so its
                // bonus comes from the table filled in item/NarutoItems.
                NarutoArmorItem.Bonus bonus = piece.getItem() instanceof NarutoArmorItem armor
                        ? armor.getBonus()
                        : com.sekwah.narutoaddon.item.armor.ArmorBonuses.bonusFor(piece);
                if (bonus != null && !bonus.isEmpty()) {
                    chakraCapacity += bonus.chakraCapacity();
                    maxHealth += bonus.maxHealth();
                    chakraRegen += bonus.chakraRegenPerSecond();
                }
                // Enchantment bonuses.
                resolveEnchantments(player.level());
                if (CACHED_CHAKRA_BOOST != null) enchantChakra += 10.0f * EnchantmentHelper.getItemEnchantmentLevel(CACHED_CHAKRA_BOOST, piece);
                if (CACHED_STAMINA_BOOST != null) enchantStamina += 10.0f * EnchantmentHelper.getItemEnchantmentLevel(CACHED_STAMINA_BOOST, piece);
                if (CACHED_CHAKRA_REGEN != null) enchantChakraRegen += EnchantmentHelper.getItemEnchantmentLevel(CACHED_CHAKRA_REGEN, piece);
                if (CACHED_STAMINA_REGEN != null) enchantStaminaRegen += EnchantmentHelper.getItemEnchantmentLevel(CACHED_STAMINA_REGEN, piece);
                if (CACHED_SENIN_BOOST != null) enchantSenin += 10.0f * EnchantmentHelper.getItemEnchantmentLevel(CACHED_SENIN_BOOST, piece);
                if (CACHED_SENIN_REGEN != null) enchantSeninRegen += EnchantmentHelper.getItemEnchantmentLevel(CACHED_SENIN_REGEN, piece);
            }

            ninjaData.setArmorChakraBonus(chakraCapacity);
            ninjaData.setEnchantChakraBonus(enchantChakra);
            ninjaData.setEnchantStaminaBonus(enchantStamina);
            ninjaData.setEnchantSeninBonus(enchantSenin);
            if (enchantChakraRegen > 0 && player.tickCount % 20 == 0) {
                ninjaData.addChakra(enchantChakraRegen);
            }
            if (enchantStaminaRegen > 0 && player.tickCount % 20 == 0) {
                ninjaData.addStamina(enchantStaminaRegen);
            }
            if (enchantSeninRegen > 0 && player.tickCount % 20 == 0) {
                ninjaData.addSeninMana(enchantSeninRegen);
            }

            // The custom pool is topped up rather than the natural regeneration being poked at: an
            // armour bonus should not be able to be switched off by spending chakra.
            if (chakraRegen > 0.0f && player.tickCount % 20 == 0) {
                ninjaData.addChakra(chakraRegen);
            }

            // Only rebuild the modifier when the worn set actually changed; writing it every tick
            // would make the attribute dirty non stop.
            if (ninjaData.getArmorHealthBonus() != maxHealth) {
                AttributeInstance attribute = player.getAttribute(Attributes.MAX_HEALTH);
                if (attribute != null) {
                    attribute.removeModifier(HEALTH_MODIFIER_ID);
                    if (maxHealth > 0.0f) {
                        attribute.addTransientModifier(new AttributeModifier(HEALTH_MODIFIER_ID,
                                HEALTH_MODIFIER_NAME, maxHealth, AttributeModifier.Operation.ADDITION));
                    }
                }
                ninjaData.setArmorHealthBonus(maxHealth);
            }
        });
    }

    /**
     * Prints an armour piece's bonus on its tooltip.
     *
     * <p>Pieces this mod registers print their own lines in {@code NarutoArmorItem}, but the armour
     * that is only aliased from the base 1.8.1 - the ANBU masks, the flak jackets, the ANBU field
     * armour, the Akatsuki cloak and every village headband - is the base class and prints nothing,
     * because its bonus lives in {@code ArmorBonuses} rather than on the item. Both kinds end up with
     * the same three lines, in the fork's wording.</p>
     */
    @SubscribeEvent
    public static void onItemTooltip(net.minecraftforge.event.entity.player.ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.getItem() instanceof NarutoArmorItem) {
            // Our own piece already prints its bonus in its own appendHoverText.
            return;
        }
        NarutoArmorItem.Bonus bonus = com.sekwah.narutoaddon.item.armor.ArmorBonuses.bonusFor(stack);
        if (bonus == null || bonus.isEmpty()) {
            return;
        }
        if (bonus.chakraCapacity() > 0.0f) {
            event.getToolTip().add(net.minecraft.network.chat.Component
                    .translatable("narutomod.armor.bonus.chakra", amount(bonus.chakraCapacity()))
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        if (bonus.maxHealth() > 0.0f) {
            event.getToolTip().add(net.minecraft.network.chat.Component
                    .translatable("narutomod.armor.bonus.health", amount(bonus.maxHealth()))
                    .withStyle(net.minecraft.ChatFormatting.RED));
        }
        if (bonus.chakraRegenPerSecond() > 0.0f) {
            event.getToolTip().add(net.minecraft.network.chat.Component
                    .translatable("narutomod.armor.bonus.regen", amount(bonus.chakraRegenPerSecond()))
                    .withStyle(net.minecraft.ChatFormatting.GREEN));
        }
    }

    /** Prints a whole number without a trailing ".0", exactly as the fork's tooltip does. */
    private static String amount(float value) {
        return value == Math.round(value) ? String.valueOf(Math.round(value)) : String.valueOf(value);
    }
}
