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

    /** Natural-recovery multiplier one enchantment level adds, per worn piece, by bar. */
    private static final float ENCHANT_CHAKRA_REGEN_PER_LEVEL = 0.15f;
    private static final float ENCHANT_STAMINA_REGEN_PER_LEVEL = 0.05f;
    private static final float ENCHANT_SENIN_REGEN_PER_LEVEL = 0.02f;

    /**
     * Pool enchantments: two percent of the unenchanted ceiling per level, summed over the four
     * pieces. A full set of III is twelve levels and therefore twenty-four percent of the bare pool,
     * whether that pool is a hundred points or a thousand - which is the point of a share over a
     * flat ten.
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

    /**
     * Barrier: each worn piece takes its own share off the blow, and the shares multiply, so a full
     * set of level I, II and III leaves 65.6 %, 41 % and 24 % of the damage taken - about 34 %, 59 %
     * and 76 % protection (see {@link #onLivingHurt}). Every piece also pays its own price out of
     * the pool, capped so a full set stays payable: the numbers underneath are the uncapped formula,
     * {@code BARRIER_COST_CAP} is what one piece may ever cost.
     */
    private static final float[] BARRIER_SHARE = {0.0f, 0.10f, 0.20f, 0.30f};
    /** Flat chakra one piece costs per absorbed blow, by its level. */
    private static final float[] BARRIER_FLAT = {0.0f, 5.0f, 3.0f, 1.0f};
    /** Share of the maximum pool one piece costs per absorbed blow, by its level. */
    private static final float[] BARRIER_POOL_SHARE = {0.0f, 0.03f, 0.02f, 0.01f};
    /**
     * The most one piece may cost, whatever the pool grows to: a big pool must not turn the barrier
     * into a technique nobody can pay for. A full level III set therefore costs 20 chakra a hit at
     * any pool size, and a full level I set 60.
     */
    private static final float[] BARRIER_COST_CAP = {0.0f, 15.0f, 10.0f, 5.0f};
    /** Highest level any piece can carry; keeps the tables above safe to index. */
    private static final int MAX_BARRIER_LEVEL = BARRIER_SHARE.length - 1;
    private static final int BARRIER_COOLDOWN = 20;
    private static final String BARRIER_READY_TAG = "narutoaddon:chakra_barrier_ready";

    /**
     * Game time of the last blow this player's barrier paid for, by player id. The armour-damage hook
     * reads it to leave the worn set untouched for exactly that hit; kept off the player's NBT so a
     * hit every second does not keep writing the save.
     */
    private static final java.util.Map<java.util.UUID, Long> BARRIER_ARMOR_SKIP =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Called from {@code PlayerArmorBarrierMixin} when vanilla is about to wear the armour down.
     *
     * <p>The barrier already paid chakra for this blow, so the set should not also lose durability
     * for it. The marker is stamped with the game time of the hit: a stale marker left by a source
     * that bypasses armour is ignored on any later tick, and a hit that arrives again in the same tick
     * only ever consumes the marker once.</p>
     *
     * @return true when this hit was paid for by the barrier and the armour should be spared.
     */
    public static boolean consumeArmorSkip(Player player) {
        Long stamp = BARRIER_ARMOR_SKIP.remove(player.getUUID());
        return stamp != null && stamp == player.level().getGameTime();
    }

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
     * What the worn set adds to the natural chakra recovery on its own, in points per second: the
     * pieces' recovery shares ({@code chakraRegenFraction}) summed, applied to the base natural flow
     * and scaled by the chakra regeneration enchantment. The shares now live inside the natural
     * flow's additive pool (tree + armour + scroll) in {@code NinjaData#currentChakraRegenPerTick},
     * so the forecast's passive trickle already carries them; this helper reports the armour's own
     * slice for callers that ask about the kit alone.
     *
     * <p>Server side and read-only: it only looks at the four armour slots, so it is cheap enough to
     * call from the once-a-second forecast.</p>
     */
    public static float passiveChakraRegenPerSecond(Player player) {
        resolveEnchantments(player.level());
        float fraction = 0.0f;
        for (ItemStack piece : player.getInventory().armor) {
            NarutoArmorItem.Bonus bonus = piece.getItem() instanceof NarutoArmorItem armor
                    ? armor.getBonus()
                    : com.sekwah.narutoaddon.item.armor.ArmorBonuses.bonusFor(piece);
            if (bonus != null && !bonus.isEmpty()) {
                fraction += bonus.chakraRegenFraction();
            }
        }
        if (fraction <= 0.0f) {
            return 0.0f;
        }
        // The enchantment is a rate multiplier, not a separate inflow: the armour's slice grows with
        // it exactly like the rest of the natural flow.
        float multiplier = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .map(com.sekwah.narutoaddon.capabilities.INinjaData::getEnchantChakraRegenMultiplier)
                .orElse(1.0f);
        float basePerSecond = (com.sekwah.narutoaddon.config.NarutoConfig.overrideBasePool
                ? com.sekwah.narutoaddon.config.NarutoConfig.chakraRegen : 0.0f) * 20.0f;
        return basePerSecond * fraction * multiplier;
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            float chakraCapacity = 0.0f;
            float maxHealth = 0.0f;
            float chakraRegenFraction = 0.0f;
            float enchantChakraLevels = 0.0f;
            float enchantStaminaLevels = 0.0f;
            float enchantChakraRegenLevels = 0.0f;
            float enchantStaminaRegenLevels = 0.0f;
            float enchantSeninLevels = 0.0f;
            float enchantSeninRegenLevels = 0.0f;
            float enchantEfficiencyLevels = 0.0f;
            for (ItemStack piece : player.getInventory().armor) {
                // A piece the addon registered carries its bonus on the item; a piece aliased from the
                // base 1.8.1 (masks, flak jackets, ANBU armour, the Akatsuki cloak and the village
                // headbands) cannot, so its bonus comes from the table filled in item/NarutoItems.
                NarutoArmorItem.Bonus bonus = piece.getItem() instanceof NarutoArmorItem armor
                        ? armor.getBonus()
                        : com.sekwah.narutoaddon.item.armor.ArmorBonuses.bonusFor(piece);
                if (bonus != null && !bonus.isEmpty()) {
                    chakraCapacity += bonus.chakraCapacity();
                    maxHealth += bonus.maxHealth();
                    chakraRegenFraction += bonus.chakraRegenFraction();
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
            ninjaData.setEnchantChakraRegenMultiplier(1.0f + ENCHANT_CHAKRA_REGEN_PER_LEVEL * enchantChakraRegenLevels);
            ninjaData.setEnchantStaminaRegenMultiplier(1.0f + ENCHANT_STAMINA_REGEN_PER_LEVEL * enchantStaminaRegenLevels);
            ninjaData.setEnchantSeninRegenMultiplier(1.0f + ENCHANT_SENIN_REGEN_PER_LEVEL * enchantSeninRegenLevels);
            // Chakra economy: the same fraction comes off technique prices and off the rate mode
            // fatigue builds. The cap is applied once here, so no number of levels or pieces can
            // cross the owner's ceiling (85 %) and make a technique free.
            float efficiency = Math.min(MAX_EFFICIENCY, EFFICIENCY_PER_LEVEL * enchantEfficiencyLevels);
            ninjaData.setTechniqueCostMultiplier(1.0f - efficiency);
            ninjaData.setModeStrainMultiplier(1.0f - efficiency);

            // The armour's recovery share joins the natural flow's additive pool (tree + armour +
            // scroll) inside NinjaData#currentChakraRegenPerTick, so it is stored here and the pool
            // applies it with the enchantment multiplier. No direct top-up: the bonus cannot be
            // switched off by spending chakra, and it scales with the natural flow, not a flat pour.
            if (ninjaData instanceof com.sekwah.narutoaddon.capabilities.AddonNinjaData adapter) {
                adapter.getAddon().setArmorChakraRegenFraction(chakraRegenFraction);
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
     * Chakra Barrier: every worn piece takes its own share off an incoming blow, paid for with
     * chakra, and the barrier can answer once a second.
     *
     * <p>The pieces stack the way layered barriers really would: the shares multiply rather than add,
     * so four level I pieces take 10 % four times over - {@code 100 * 0.9^4 = 65.6} damage left, about
     * 34 % protection - instead of a flat 40 % and certainly not 120 %. A mixed set composes the same
     * way: a level II and a level I piece leave {@code 100 * 0.8 * 0.9 = 72} damage. The price is a
     * plain sum of what each piece costs on its own, capped per piece (I 15, II 10, III 5) so a large
     * pool never makes the barrier unpayable. If the caster cannot pay the whole sum, the blow lands
     * untouched, the cooldown is not spent and the armour wears as usual; when the barrier does pay,
     * the set is spared its durability for that hit.</p>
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
        // A marker left by a previous blow that never reached the armour hook (a source that bypasses
        // armour) must not spare durability for this unrelated hit.
        BARRIER_ARMOR_SKIP.remove(player.getUUID());
        long now = player.level().getGameTime();
        if (player.getPersistentData().getLong(BARRIER_READY_TAG) > now) {
            return;
        }
        var ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return;
        }
        // Each piece answers for itself: its share multiplies the blow, its price adds to the bill.
        float factor = 1.0f;
        float cost = 0.0f;
        float maxChakra = ninjaData.getMaxChakra();
        for (ItemStack piece : player.getInventory().armor) {
            int level = Math.min(MAX_BARRIER_LEVEL,
                    EnchantmentHelper.getItemEnchantmentLevel(CACHED_CHAKRA_BARRIER, piece));
            if (level <= 0) {
                continue;
            }
            factor *= 1.0f - BARRIER_SHARE[level];
            cost += Math.min(BARRIER_FLAT[level] + maxChakra * BARRIER_POOL_SHARE[level],
                    BARRIER_COST_CAP[level]);
        }
        if (factor >= 1.0f) {
            return;
        }
        if (ninjaData.getChakra() < cost) {
            return;
        }
        ninjaData.useChakra(cost, 10);
        player.getPersistentData().putLong(BARRIER_READY_TAG, now + BARRIER_COOLDOWN);
        // The set already paid in chakra for this blow, so it must not also lose durability for it.
        BARRIER_ARMOR_SKIP.put(player.getUUID(), now);
        event.setAmount(event.getAmount() * factor);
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
        if (bonus.chakraRegenFraction() > 0.0f) {
            event.getToolTip().add(net.minecraft.network.chat.Component
                    .translatable("narutomod.armor.bonus.regen", percent(bonus.chakraRegenFraction()))
                    .withStyle(net.minecraft.ChatFormatting.GREEN));
        }
    }

    /** Prints a whole number without a trailing ".0", exactly as the fork's tooltip does. */
    private static String amount(float value) {
        return value == Math.round(value) ? String.valueOf(Math.round(value)) : String.valueOf(value);
    }

    /** Turns a fraction into the whole percentage the tooltip shows, rounded rather than truncated. */
    private static String percent(float fraction) {
        return (int) Math.round(fraction * 100.0f) + "%";
    }
}
