package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.armor.NarutoArmorItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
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

    /** Natural-recovery multiplier one enchantment level adds, per worn piece. */
    private static final float ENCHANT_REGEN_PER_LEVEL = 0.5f;

    /**
     * Pool enchantments: two percent of the unenchanted ceiling per level, summed over the four
     * pieces. A full set of III is twelve levels and therefore a quarter of the bare pool, whether
     * that pool is a hundred points or a thousand - which is the point of a share over a flat ten.
     */
    private static final float POOL_SHARE_PER_LEVEL = 0.02f;
    /** Defensive ceiling: even if the level list grows, a share never doubles a pool. */
    private static final float MAX_POOL_SHARE = 1.0f;

    /**
     * The capacity a pool enchantment adds: a share of the ceiling the ninja would have without it.
     * Priced from {@code getBaseMax*}, never from the live maximum, so the bonus cannot compound
     * with itself tick after tick.
     */
    private static float poolShare(float base, float levels) {
        return base * Math.min(MAX_POOL_SHARE, POOL_SHARE_PER_LEVEL * levels);
    }

    /** Chakra-efficiency: five percent per level, never past eighty-five percent in total. */
    private static final float EFFICIENCY_PER_LEVEL = 0.05f;
    private static final float MAX_EFFICIENCY = 0.85f;

    /** Barrier: a fixed thirty percent of the blow, paid for with chakra, one second apart. */
    private static final float BARRIER_ABSORB = 0.30f;
    private static final int BARRIER_COOLDOWN = 20;
    private static final String BARRIER_READY_TAG = "narutoaddon:chakra_barrier_ready";

    // Cached enchantment lookups: registry access every tick is expensive.
    private static Enchantment CACHED_CHAKRA_BOOST;
    private static Enchantment CACHED_STAMINA_BOOST;
    private static Enchantment CACHED_CHAKRA_REGEN;
    private static Enchantment CACHED_STAMINA_REGEN;
    private static Enchantment CACHED_SENIN_BOOST;
    private static Enchantment CACHED_SENIN_REGEN;
    private static Enchantment CACHED_CHAKRA_EFFICIENCY;
    private static Enchantment CACHED_CHAKRA_BARRIER;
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
        CACHED_CHAKRA_EFFICIENCY = reg.get(new ResourceLocation("narutoaddon", "chakra_efficiency"));
        CACHED_CHAKRA_BARRIER = reg.get(new ResourceLocation("narutoaddon", "chakra_barrier"));
        cachedRegistryAccess = level.registryAccess();
        enchantmentsResolved = true;
    }

    /**
     * What the worn set pours back into the chakra pool on its own, in points per second: the sum of
     * the pieces' {@code chakraRegenPerSecond} bonuses, scaled by the chakra regeneration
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
        }
        // The enchantment is a rate multiplier, not a separate inflow: the forecast has to grow with
        // it exactly like the payment in onLivingTick.
        float multiplier = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .map(com.sekwah.narutoaddon.capabilities.INinjaData::getEnchantChakraRegenMultiplier)
                .orElse(1.0f);
        return regen * multiplier;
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
            float enchantChakraLevels = 0.0f;
            float enchantStaminaLevels = 0.0f;
            float enchantChakraRegenLevels = 0.0f;
            float enchantStaminaRegenLevels = 0.0f;
            float enchantSeninLevels = 0.0f;
            float enchantSeninRegenLevels = 0.0f;
            float enchantEfficiencyLevels = 0.0f;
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
                if (CACHED_CHAKRA_BOOST != null) enchantChakraLevels += EnchantmentHelper.getItemEnchantmentLevel(CACHED_CHAKRA_BOOST, piece);
                if (CACHED_STAMINA_BOOST != null) enchantStaminaLevels += EnchantmentHelper.getItemEnchantmentLevel(CACHED_STAMINA_BOOST, piece);
                if (CACHED_CHAKRA_REGEN != null) enchantChakraRegenLevels += EnchantmentHelper.getItemEnchantmentLevel(CACHED_CHAKRA_REGEN, piece);
                if (CACHED_STAMINA_REGEN != null) enchantStaminaRegenLevels += EnchantmentHelper.getItemEnchantmentLevel(CACHED_STAMINA_REGEN, piece);
                if (CACHED_SENIN_BOOST != null) enchantSeninLevels += EnchantmentHelper.getItemEnchantmentLevel(CACHED_SENIN_BOOST, piece);
                if (CACHED_SENIN_REGEN != null) enchantSeninRegenLevels += EnchantmentHelper.getItemEnchantmentLevel(CACHED_SENIN_REGEN, piece);
                if (CACHED_CHAKRA_EFFICIENCY != null) enchantEfficiencyLevels += EnchantmentHelper.getItemEnchantmentLevel(CACHED_CHAKRA_EFFICIENCY, piece);
            }

            ninjaData.setArmorChakraBonus(chakraCapacity);
            // Pool enchantments pay a share of the pool the ninja would have without them. The base
            // is read after the armour bonus is written, so swapping a piece shows up at once, and
            // it excludes the previous share, so there is no feedback loop. A locked nature pool
            // bases at zero and therefore gets nothing until the sage branch is bought.
            ninjaData.setEnchantChakraBonus(poolShare(ninjaData.getBaseMaxChakra(), enchantChakraLevels));
            ninjaData.setEnchantStaminaBonus(poolShare(ninjaData.getBaseMaxStamina(), enchantStaminaLevels));
            ninjaData.setEnchantSeninBonus(poolShare(ninjaData.getBaseMaxSeninMana(), enchantSeninLevels));
            // Regeneration enchantments raise the natural flow instead of pouring points into the bar.
            // Levels from all four pieces add up, so a full set of III is a real acceleration, and the
            // chakra one is read by the same code that pays chakra, stamina and nature energy every tick.
            ninjaData.setEnchantChakraRegenMultiplier(1.0f + ENCHANT_REGEN_PER_LEVEL * enchantChakraRegenLevels);
            ninjaData.setEnchantStaminaRegenMultiplier(1.0f + ENCHANT_REGEN_PER_LEVEL * enchantStaminaRegenLevels);
            ninjaData.setEnchantSeninRegenMultiplier(1.0f + ENCHANT_REGEN_PER_LEVEL * enchantSeninRegenLevels);
            // Chakra economy: the same fraction comes off technique prices and off the rate mode
            // fatigue builds. The cap is applied once here, so no number of levels or pieces can
            // cross the owner's ceiling (85 %) and make a technique free.
            float efficiency = Math.min(MAX_EFFICIENCY, EFFICIENCY_PER_LEVEL * enchantEfficiencyLevels);
            ninjaData.setTechniqueCostMultiplier(1.0f - efficiency);
            ninjaData.setModeStrainMultiplier(1.0f - efficiency);

            // The custom pool is topped up rather than the natural regeneration being poked at: an
            // armour bonus should not be able to be switched off by spending chakra. The enchantment
            // still scales it, which is why the piece bonus is paid through the same multiplier.
            if (chakraRegen > 0.0f && player.tickCount % 20 == 0) {
                ninjaData.addChakra(chakraRegen * ninjaData.getEnchantChakraRegenMultiplier());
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
     * Chakra Barrier: a fixed thirty percent of an incoming blow is taken off, paid for with chakra.
     * The enchantment level only buys a cheaper payment - the absorbed share never changes - and the
     * barrier can answer once a second. If the caster cannot pay, the blow lands untouched.
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide
                || event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        if (player.isCreative() || player.isSpectator()
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        resolveEnchantments(player.level());
        if (CACHED_CHAKRA_BARRIER == null) {
            return;
        }
        int level = 0;
        for (ItemStack piece : player.getInventory().armor) {
            level = Math.max(level, EnchantmentHelper.getItemEnchantmentLevel(CACHED_CHAKRA_BARRIER, piece));
        }
        if (level <= 0) {
            return;
        }
        long now = player.level().getGameTime();
        if (player.getPersistentData().getLong(BARRIER_READY_TAG) > now) {
            return;
        }
        var ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        // I pays a full percent of the pool on top of the flat price; III is the cheap tier.
        float share = level == 1 ? 0.01f : level == 2 ? 0.005f : 0.0025f;
        float cost = 25.0f + ninjaData.getMaxChakra() * share;
        if (ninjaData.getChakra() < cost) {
            return;
        }
        ninjaData.useChakra(cost, 10);
        player.getPersistentData().putLong(BARRIER_READY_TAG, now + BARRIER_COOLDOWN);
        event.setAmount(event.getAmount() * (1.0f - BARRIER_ABSORB));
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
