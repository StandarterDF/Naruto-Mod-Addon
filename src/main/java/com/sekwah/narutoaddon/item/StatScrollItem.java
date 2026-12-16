package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * A scroll that does not teach a technique but trains the body: reading it grants a small permanent
 * bonus to one of the caster's attributes. They are found in the world rather than bought, so that
 * exploring keeps mattering even after every technique has been learned.
 *
 * <p>The size of the gift is rolled when the scroll is read, not when it is found, so copies of the
 * same stat stack together: a Scroll of Chakra is +1 to +7 when opened, while the flow scrolls are
 * rarer and much smaller on purpose - a few percent of regeneration per scroll added up to a body
 * that healed itself faster than any fight could hurt it.</p>
 *
 * <p>Every stat has a ceiling, so a hoard of scrolls cannot turn a ninja into a god: past the limit
 * the scroll is still consumed, but it pays experience instead of the stat.</p>
 */
public class StatScrollItem extends Item {

    /** Stack data key holding the rolled bonus of this particular scroll. */
    public static final String BONUS_TAG = "bonus";

    public enum Stat {
        CHAKRA("chakra", 1.0f, 7.0f, 100.0f) {
            @Override
            public void grant(Player player, INinjaData data, float amount) {
                data.addChakraBonus(amount);
                data.addChakra(amount);
            }

            @Override
            public float current(INinjaData data) {
                return data.getChakraBonus();
            }
        },
        STAMINA("stamina", 1.0f, 7.0f, 150.0f) {
            @Override
            public void grant(Player player, INinjaData data, float amount) {
                data.addStaminaBonus(amount);
                data.addStamina(amount);
            }

            @Override
            public float current(INinjaData data) {
                return data.getStaminaBonus();
            }
        },
        CHAKRA_REGEN("chakra_regen", 0.01f, 0.025f, 0.5f) {
            @Override
            public void grant(Player player, INinjaData data, float amount) {
                data.addChakraRegenBonus(amount);
            }

            @Override
            public float current(INinjaData data) {
                return data.getChakraRegenBonus();
            }
        },
        STAMINA_REGEN("stamina_regen", 0.01f, 0.025f, 0.3f) {
            @Override
            public void grant(Player player, INinjaData data, float amount) {
                data.addStaminaRegenBonus(amount);
            }

            @Override
            public float current(INinjaData data) {
                return data.getStaminaRegenBonus();
            }
        },
        VITALITY("vitality", 1.0f, 7.0f, 40.0f) {
            @Override
            public void grant(Player player, INinjaData data, float amount) {
                data.addVitalityBonus((int) amount);
                applyAttribute(player, data, Attributes.MAX_HEALTH,
                        "narutomod:stat_scroll_vitality",
                        UUID.fromString("b2c3d4e5-f6a7-8901-bcde-f23456789012"),
                        data.getVitalityBonus());
            }

            @Override
            public float current(INinjaData data) {
                return data.getVitalityBonus();
            }
        },
        STRENGTH("strength", 1.0f, 3.0f, 5.0f) {
            @Override
            public void grant(Player player, INinjaData data, float amount) {
                data.addStrengthBonus((int) amount);
                applyAttribute(player, data, Attributes.ATTACK_DAMAGE,
                        "narutomod:stat_scroll_strength",
                        UUID.fromString("c3d4e5f6-a7b8-9012-cdef-345678901234"),
                        data.getStrengthBonus());
            }

            @Override
            public float current(INinjaData data) {
                return data.getStrengthBonus();
            }
        };

        public final String id;
        public final float min;
        public final float max;
        /** Total bonus this stat accepts; reading more scrolls of it pays experience instead. */
        public final float cap;

        Stat(String id, float min, float max, float cap) {
            this.id = id;
            this.min = min;
            this.max = max;
            this.cap = cap;
        }

        public abstract void grant(Player player, INinjaData data, float amount);

        /** The total bonus already gained from scrolls of this stat. */
        public abstract float current(INinjaData data);

        /** Rolled once, when the scroll is created by loot or first read by a crafter's copy. */
        public float roll(RandomSource random) {
            if (this.min == Math.rint(this.min) && this.max == Math.rint(this.max)) {
                return this.min + random.nextInt((int) (this.max - this.min) + 1);
            }
            return Mth.nextFloat(random, this.min, this.max);
        }

        /** Applies a permanent attribute bonus scaled by the total count of that scroll read. */
        protected static void applyAttribute(Player player, INinjaData data,
                                            net.minecraft.world.entity.ai.attributes.Attribute attr,
                                            String name, UUID uuid, int total) {
            StatScrollItem.applyAttribute(player, attr, name, uuid, total);
        }
    }

    /** Base experience a scroll pays once its stat is at the limit; bigger scrolls pay more. */
    private static final int CAPPED_BASE_EXPERIENCE = 15;

    /**
     * The payout curve: the multiplier after {@code n} capped reads is
     * {@code ((BASE_CURVE + n) / BASE_CURVE) ^ EXPONENT}. It starts at exactly 10% growth per read and
     * slows down as the series goes on, so early scrolls feel rewarding and a hoard of fifty cannot
     * buy a fortune.
     */
    private static final double CURVE_BASE = 25.0d;
    private static final double CURVE_EXPONENT = 2.5d;

    /** Hard ceiling for a single read, however long the series gets. */
    private static final int CAPPED_MAX_EXPERIENCE = 5_000;

    /** Player persistent data key holding, per stat id, how many capped reads were already paid. */
    private static final String CAPPED_TAG = "narutoaddon_stat_scrolls";

    private final Stat stat;

    public StatScrollItem(Properties properties, Stat stat) {
        super(properties);
        this.stat = stat;
    }

    /**
     * A loot copy of this scroll. It deliberately carries no rolled bonus, so copies of the same
     * stat stack together; the gift is rolled when the scroll is read. Old stacks that still carry
     * the tag keep using their stored value.
     */
    public ItemStack createRolled() {
        return new ItemStack(this);
    }

    /** The rolled bonus of this stack, or null for a copy made before the roll existed (crafted). */
    @Nullable
    public static Float bonusOf(ItemStack stack) {
        if (stack.isEmpty() || stack.getTag() == null || !stack.getTag().contains(BONUS_TAG)) {
            return null;
        }
        return stack.getTag().getFloat(BONUS_TAG);
    }

    /** Applies (or re-applies) a permanent attribute bonus, idempotently. */
    public static void applyAttribute(Player player,
                                     net.minecraft.world.entity.ai.attributes.Attribute attr,
                                     String name, UUID uuid, int total) {
        net.minecraft.world.entity.ai.attributes.AttributeInstance instance = player.getAttribute(attr);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(uuid);
        if (existing != null) {
            instance.removeModifier(uuid);
        }
        if (total > 0) {
            instance.addPermanentModifier(new AttributeModifier(uuid, name, total,
                    AttributeModifier.Operation.ADDITION));
        }
    }

    /** Re-applies the permanent attribute bonuses, so they survive a respawn or a lost modifier. */
    public static void applyBonuses(Player player, INinjaData data) {
        applyAttribute(player, Attributes.MAX_HEALTH,
                "narutomod:stat_scroll_vitality",
                UUID.fromString("b2c3d4e5-f6a7-8901-bcde-f23456789012"),
                data.getVitalityBonus());
        applyAttribute(player, Attributes.ATTACK_DAMAGE,
                "narutomod:stat_scroll_strength",
                UUID.fromString("c3d4e5f6-a7b8-9012-cdef-345678901234"),
                data.getStrengthBonus());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        // A crafted copy never went through the loot roll: roll its gift now, so every scroll is a
        // real find rather than a fixed number.
        float amount = bonusOf(stack) != null ? bonusOf(stack) : this.stat.roll(player.getRandom());
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (!ninjaData.isNinjaModeEnabled()) {
                player.displayClientMessage(Component.translatable("jutsu.not_a_ninja")
                        .withStyle(ChatFormatting.RED), true);
                return;
            }
            float room = this.stat.cap - this.stat.current(ninjaData);
            if (room <= 0.0f) {
                // The stat is maxed out: the scroll is still read, and pays experience. Every capped
                // read of this stat makes the next one worth 10% more, so a hoard keeps its value.
                int experience = this.cappedExperience(player, amount);
                player.giveExperiencePoints(experience);
                player.displayClientMessage(Component.translatable("naruto.stat_scroll.capped",
                                this.statName(), format(this.stat.cap), experience)
                        .withStyle(ChatFormatting.AQUA), false);
                stack.shrink(1);
                return;
            }
            float granted = Math.min(amount, room);
            this.stat.grant(player, ninjaData, granted);
            player.displayClientMessage(Component.translatable("naruto.stat_scroll.read",
                            this.describe(granted)).withStyle(ChatFormatting.GREEN), false);
            stack.shrink(1);
        });
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public Component getName(ItemStack stack) {
        Float bonus = bonusOf(stack);
        if (bonus == null) {
            return super.getName(stack);
        }
        return Component.translatable("naruto.stat_scroll.named",
                super.getName(stack), format(bonus));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        Float bonus = bonusOf(stack);
        Component gift = bonus != null
                ? this.describe(bonus)
                : Component.translatable("naruto.stat_scroll.random",
                        format(this.stat.min), format(this.stat.max), this.statName());
        tooltip.add(Component.translatable("naruto.stat_scroll.teaches", gift)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("naruto.stat_scroll.cap",
                        format(this.stat.cap), this.statName())
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    /** "+5 max chakra" for one concrete amount. */
    private Component describe(float amount) {
        return Component.translatable("naruto.stat_scroll.bonus", format(amount), this.statName());
    }

    /**
     * Formats a bonus for the player-facing text: the recovery scrolls read as percentages of the
     * natural flow (their values are fractions), every other stat reads as whole points.
     */
    private String format(float amount) {
        if (this.stat == Stat.CHAKRA_REGEN || this.stat == Stat.STAMINA_REGEN) {
            double p = amount * 100.0;
            String s = p == Math.rint(p)
                    ? Long.toString((long) p)
                    : String.format(Locale.ROOT, "%.1f", p);
            return "+" + s + "%";
        }
        return signed(amount);
    }

    /**
     * Experience paid by a scroll whose stat is already at the limit. The first such scroll pays the
     * scroll's own value (15 + 15 per point: +1 gives 30, +7 gives 120). Every further read pays more
     * than the previous one, but the growth slows down as the series goes on, and a single read never
     * pays more than {@link #CAPPED_MAX_EXPERIENCE}.
     *
     * <p>The counter lives in the player's persistent data, keyed by stat, so a death or a relog does
     * not reset the streak.</p>
     */
    private int cappedExperience(Player player, float amount) {
        CompoundTag history = player.getPersistentData().getCompound(CAPPED_TAG);
        int paid = history.getInt(this.stat.id);
        double base = CAPPED_BASE_EXPERIENCE + Math.round(amount * 15.0f);
        // 30, 33, 36, 40, 43, 47, 51, 56, ... then progressively flatter.
        double multiplier = Math.pow((CURVE_BASE + paid) / CURVE_BASE, CURVE_EXPONENT);
        int experience = (int) Math.min(Math.round(base * multiplier), CAPPED_MAX_EXPERIENCE);
        history.putInt(this.stat.id, paid + 1);
        player.getPersistentData().put(CAPPED_TAG, history);
        return experience;
    }

    private Component statName() {
        return Component.translatable("item.narutoaddon.stat_scroll." + this.stat.id)
                .withStyle(ChatFormatting.GOLD);
    }

    /** "+5" for whole numbers, "+0.18" for the flow scrolls. */
    private static String signed(float amount) {
        String value = amount == Math.rint(amount)
                ? Long.toString((long) amount)
                : String.format(Locale.ROOT, "%.2f", amount);
        return "+" + value;
    }
}
