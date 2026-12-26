package com.sekwah.narutoaddon.item.weapons;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.sekwah.narutoaddon.util.OreBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.TierSortingRegistry;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The bone multitool grown by the Bone Tools technique: one implement that digs like a pickaxe,
 * an axe, a shovel and a hoe, fights like a sword, and tills, strips and flattens on right-click
 * like a hoe and an axe.
 *
 * <p>Left-click breaks whatever is in front of it at its grown tier's speed: stone, wood and dirt as
 * before, and now also the blocks a hoe is meant for - leaves, hay, moss, sculk and sponge - without
 * needing a second tool in the pack. There is no new tilling behaviour; the existing right-click
 * actions stay exactly as they were.</p>
 *
 * <p>Right-click on a block first tries the hoe actions (till, then flatten path) and then the axe
 * action (strip), the same order a ninja would reach for them in the field. Like the bone blade it
 * is not a durable item: it carries a number of uses in its own tag and crumbles on the last one,
 * so it stays a technique rather than a free tool to keep and upgrade.</p>
 */
public class BoneMultitoolItem extends DiggerItem {

    /** NBT key holding the uses left in this particular tool. */
    public static final String USES_TAG = "narutomod:bone_tool_uses";

    /** NBT key holding the grown tier, 0 (wood-like) to 4 (netherite-like). */
    public static final String TIER_TAG = "narutomod:bone_tool_tier";

    /**
     * NBT key holding the Fortune the tool is currently worth. The bone cannot be enchanted, so the
     * luck is grown into it instead and read by {@link #getEnchantmentLevel} when the loot table asks
     * how much fortune the mining tool carries.
     */
    public static final String LUCK_TAG = "narutomod:bone_tool_luck";

    /** Dig speeds per tier, matching wood through netherite - and past it at the top. */
    private static final float[] SPEEDS = {2.0f, 4.0f, 6.0f, 8.0f, 12.0f};

    /**
     * What the tool adds to the wielder's own fist, per tier: a fresh bone tool is barely a club,
     * the top tier matches a netherite sword exactly (1 base + 7 = 8). The swing is slower than a
     * sword's, so even at the top it is a workman's answer rather than a replacement for a blade -
     * that is what the Camellia Dance is for.
     */
    private static final float[] ATTACK_DAMAGES = {0.0f, 2.0f, 3.5f, 5.5f, 7.0f};

    /** How fast the tool swings: slower than a sword, it is first of all a tool. */
    private static final float SWING_SPEED = -2.8f;

    /** Uses per tier: a practised hand grows a tool that lasts. */
    private static final int[] USES = {32, 48, 64, 96, 256};

    /**
     * Practice credited for breaking one block of ordinary ground: stone, dirt, wood, leaves. One
     * block is a tenth of a cast-equivalent, so digging through a hillside teaches slowly - it is
     * repetition, not skill.
     */
    private static final float CREDIT_PLAIN = 0.1f;

    /**
     * Practice credited for one broken ore, in cast-equivalents, ordered by how hard the ore is to
     * find rather than how hard it is to break: a seam of diamonds is worth sixty times a block of
     * stone, ancient debris more still, a lump of coal barely more than dirt. The point is that a
     * miner is rewarded for hunting rare ore instead of strip-mining stone, so the technique grows
     * where the work is actually demanding. With the mastery pace applied these land at roughly
     * 0.4 to 4 casts per block.
     */
    private static final float CREDIT_ANCIENT_DEBRIS = 8.0f;
    private static final float CREDIT_DIAMOND = 6.0f;
    private static final float CREDIT_EMERALD = 5.0f;
    private static final float CREDIT_LAPIS = 3.0f;
    private static final float CREDIT_GOLD = 2.5f;
    private static final float CREDIT_REDSTONE = 2.0f;
    private static final float CREDIT_AMETHYST = 1.5f;
    private static final float CREDIT_IRON = 1.5f;
    /** Any ore another mod adds without a material tag: still worth noticing, unlike plain stone. */
    private static final float CREDIT_OTHER_ORE = 1.2f;
    private static final float CREDIT_COPPER = 1.0f;
    private static final float CREDIT_QUARTZ = 0.8f;
    private static final float CREDIT_COAL = 0.8f;

    /**
     * Mastery gates at which the tool starts carrying a level of Fortune, as the Kaguya learns where
     * to strike a seam: a half-practised hand finds a little extra, a master finds a lot.
     */
    private static final float LUCK_TWO_AT = 0.75f;
    private static final float LUCK_THREE_AT = 0.90f;
    private static final float LUCK_FIVE_AT = 0.95f;

    /** Unused. The real life of a tool comes from {@link #maxUsesFor(int)} via its grown tier. */
    public static final int MAX_USES = 64;

    /** Unused. The real dig speed comes from {@link #speedFor(int)} via the {@link #SPEEDS} table. */
    private static final float DIG_SPEED = 7.0f;

    /** @return the grown tier of this tool, 0 (wood-like) to 4 (netherite-like). */
    public static int tierOf(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TIER_TAG)) {
            return 1;
        }
        return Math.max(0, Math.min(SPEEDS.length - 1, tag.getInt(TIER_TAG)));
    }

    /** @return the dig speed of a tier. */
    public static float speedFor(int tier) {
        return SPEEDS[Math.max(0, Math.min(SPEEDS.length - 1, tier))];
    }

    /** @return the attack bonus of a tier, on top of the wielder's own fist. */
    public static float attackFor(int tier) {
        return ATTACK_DAMAGES[Math.max(0, Math.min(ATTACK_DAMAGES.length - 1, tier))];
    }

    /** @return the full life of a tier. */
    public static int maxUsesFor(int tier) {
        return USES[Math.max(0, Math.min(USES.length - 1, tier))];
    }

    /**
     * The harvest rules a grown tier follows. The tool is one item with five NBT tiers, so the
     * item-level Tier is only a fallback; every stack-aware check asks this instead. Vanilla tiers
     * are used so Forge's tier sorting (including tiers added by other mods) decides whether the
     * grown tool is good enough for a block: wood-like cannot harvest stone-tier ores, iron-like
     * can harvest diamond ore but not obsidian, and netherite-like handles everything below it.
     */
    public static Tier harvestTierFor(int tier) {
        return switch (Math.max(0, Math.min(SPEEDS.length - 1, tier))) {
            case 0 -> Tiers.WOOD;
            case 1 -> Tiers.STONE;
            case 2 -> Tiers.IRON;
            case 3 -> Tiers.DIAMOND;
            default -> Tiers.NETHERITE;
        };
    }

    /**
     * The Fortune the tool carries at a given mastery of the Bone Tools technique: none below half,
     * then one, two, three and finally five as the hand learns the seam. There is deliberately no
     * four: the last step is the reward for a nearly finished technique.
     */
    public static int luckFor(float mastery) {
        if (mastery >= LUCK_FIVE_AT) {
            return 5;
        }
        if (mastery >= LUCK_THREE_AT) {
            return 3;
        }
        if (mastery >= LUCK_TWO_AT) {
            return 2;
        }
        if (mastery >= 0.5f) {
            return 1;
        }
        return 0;
    }

    /** @return the Fortune grown into this particular tool. */
    public static int luckOf(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null ? Math.max(0, tag.getInt(LUCK_TAG)) : 0;
    }

    /**
     * The bone cannot be enchanted, but the loot tables still ask the tool how much Fortune it
     * carries - this is where the grown luck answers instead of an enchantment tag.
     */
    @Override
    public int getEnchantmentLevel(ItemStack stack, Enchantment enchantment) {
        int vanilla = super.getEnchantmentLevel(stack, enchantment);
        if (enchantment == net.minecraft.world.item.enchantment.Enchantments.BLOCK_FORTUNE) {
            return Math.max(vanilla, luckOf(stack));
        }
        return vanilla;
    }

    public BoneMultitoolItem(Tier tier) {
        // The damage the constructor is given is only the fallback: the real value lives in the
        // stack's grown tier, see getAttributeModifiers below.
        super(0.0f, SWING_SPEED, tier, BlockTags.MINEABLE_WITH_PICKAXE, new Properties().stacksTo(1));
    }

    /**
     * The tool hits as hard as its grown tier, not as hard as its item type: a wood-like multitool
     * is nearly harmless, and only the top tier, grown at 90% mastery, is a netherite sword's equal.
     */
    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot != EquipmentSlot.MAINHAND) {
            return super.getAttributeModifiers(slot, stack);
        }
        ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
        builder.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,
                "Bone tool damage", attackFor(tierOf(stack)), AttributeModifier.Operation.ADDITION));
        builder.put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID,
                "Bone tool speed", SWING_SPEED, AttributeModifier.Operation.ADDITION));
        return builder.build();
    }

    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)
                || state.is(BlockTags.MINEABLE_WITH_AXE)
                || state.is(BlockTags.MINEABLE_WITH_SHOVEL)
                // Leaves, hay, moss, sculk and the sponge family are hoe blocks: the bone cuts them
                // as readily as it digs, without needing a second implement.
                || state.is(BlockTags.MINEABLE_WITH_HOE)
                || state.is(BlockTags.SWORD_EFFICIENT)) {
            return speedFor(tierOf(stack));
        }
        return super.getDestroySpeed(stack, state);
    }

    /**
     * Harvestability follows the grown tier instead of the fixed fallback tier: the tool only
     * drops blocks its current tier can harvest, so a wood-like multitool cannot take iron ore and
     * an iron-like one cannot take obsidian. The block still has to be one of the multitool's
     * block types (pickaxe, axe, shovel, hoe, or a block that names a required tool tier).
     */
    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        if (!state.is(BlockTags.MINEABLE_WITH_PICKAXE)
                && !state.is(BlockTags.MINEABLE_WITH_AXE)
                && !state.is(BlockTags.MINEABLE_WITH_SHOVEL)
                && !state.is(BlockTags.MINEABLE_WITH_HOE)
                && !state.is(BlockTags.NEEDS_STONE_TOOL)
                && !state.is(BlockTags.NEEDS_IRON_TOOL)
                && !state.is(BlockTags.NEEDS_DIAMOND_TOOL)) {
            return false;
        }
        return TierSortingRegistry.isCorrectTierForDrops(harvestTierFor(tierOf(stack)), state);
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction action) {
        return ToolActions.DEFAULT_PICKAXE_ACTIONS.contains(action)
                || ToolActions.DEFAULT_AXE_ACTIONS.contains(action)
                || ToolActions.DEFAULT_SHOVEL_ACTIONS.contains(action)
                || ToolActions.DEFAULT_HOE_ACTIONS.contains(action)
                || ToolActions.DEFAULT_SWORD_ACTIONS.contains(action);
    }

    /**
     * Right-click on a block: till the soil, flatten a path, or strip a log - whichever the block
     * answers to first, like reaching for the hoe and then the axe.
     */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        BlockState clicked = level.getBlockState(pos);
        BlockState transformed = null;
        if (player != null && !player.isShiftKeyDown()) {
            transformed = clicked.getToolModifiedState(context, ToolActions.HOE_TILL, false);
        }
        if (transformed == null || transformed == clicked) {
            transformed = clicked.getToolModifiedState(context, ToolActions.SHOVEL_FLATTEN, false);
        }
        if (transformed == null || transformed == clicked) {
            transformed = clicked.getToolModifiedState(context, ToolActions.AXE_STRIP, false);
        }
        if (transformed == null || transformed == clicked) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            level.setBlock(pos, transformed, 11);
            level.playSound(null, pos, SoundEvents.HOE_TILL, SoundSource.BLOCKS, 1.0f, 1.0f);
            spendUse(stack, player);
            if (player != null) {
                practice(player, stack, 0.05f);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        super.hurtEnemy(stack, target, attacker);
        if (!attacker.level().isClientSide) {
            spendUse(stack, attacker instanceof Player player ? player : null);
            if (attacker instanceof Player player) {
                practice(player, stack, 0.05f);
            }
        }
        return true;
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity miner) {
        if (!level.isClientSide && this.getDestroySpeed(stack, state) > 1.0f) {
            spendUse(stack, miner instanceof Player player ? player : null);
            if (miner instanceof Player player) {
                // The work is where the practice is, but the hand learns slowly: ordinary ground is
                // worth a tenth of a cast-equivalent per block, while an ore pays by how hard it is
                // to find. A cast of the technique itself is scaled the same way in
                // BoneToolsAbility#masteryGain.
                practice(player, stack, creditFor(state));
            }
        }
        return true;
    }

    /**
     * What one broken block teaches the Bone Tools technique, in cast-equivalents. Rarity, not
     * hardness, decides: diamond and ancient debris are a real lesson, coal is barely above dirt.
     * The Forge material tags are checked as well as the vanilla ones so ores added by other mods
     * pay the right rate, and any untagged ore still beats plain stone.
     */
    private static float creditFor(BlockState state) {
        if (state.is(Tags.Blocks.ORES_NETHERITE_SCRAP)) {
            return CREDIT_ANCIENT_DEBRIS;
        }
        if (state.is(Tags.Blocks.ORES_DIAMOND)) {
            return CREDIT_DIAMOND;
        }
        if (state.is(Tags.Blocks.ORES_EMERALD)) {
            return CREDIT_EMERALD;
        }
        if (state.is(Tags.Blocks.ORES_LAPIS)) {
            return CREDIT_LAPIS;
        }
        if (state.is(Tags.Blocks.ORES_GOLD)) {
            return CREDIT_GOLD;
        }
        if (state.is(Tags.Blocks.ORES_REDSTONE)) {
            return CREDIT_REDSTONE;
        }
        if (state.is(Tags.Blocks.ORES_IRON)) {
            return CREDIT_IRON;
        }
        if (state.is(Tags.Blocks.ORES_COPPER)) {
            return CREDIT_COPPER;
        }
        if (state.is(Tags.Blocks.ORES_QUARTZ)) {
            return CREDIT_QUARTZ;
        }
        if (state.is(Tags.Blocks.ORES_COAL)) {
            return CREDIT_COAL;
        }
        if (state.is(Blocks.AMETHYST_CLUSTER)) {
            return CREDIT_AMETHYST;
        }
        if (OreBlocks.isOre(state)) {
            return CREDIT_OTHER_ORE;
        }
        return CREDIT_PLAIN;
    }

    /**
     * Credits the Bone Tools technique for work done with the tool it grew, in cast-equivalents.
     * Server side only; mastery itself decides whether it counts. Also refreshes the Fortune grown
     * into the tool, so a hand that crosses a threshold mid-life starts finding more at once.
     */
    private static void practice(Player player, ItemStack stack, float credit) {
        player.getCapability(com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA)
                .ifPresent(ninjaData -> {
                    com.sekwah.narutoaddon.abilities.Ability tools =
                            com.sekwah.narutoaddon.abilities.NarutoAbilities.BONE_TOOLS.get();
                    float mastery = com.sekwah.narutoaddon.abilities.mastery.Mastery
                            .level(ninjaData, tools);
                    stack.getOrCreateTag().putInt(LUCK_TAG, luckFor(mastery));
                    com.sekwah.narutoaddon.abilities.mastery.Mastery.recordCredit(
                            player, ninjaData, tools, credit);
                });
    }

    /** Spends one use, crumbling the tool on the last one. */
    private static void spendUse(ItemStack stack, @Nullable Player player) {
        int left = remaining(stack) - 1;
        if (left <= 0) {
            stack.shrink(1);
            if (player != null) {
                player.displayClientMessage(Component.translatable("item.narutoaddon.bone_multitool.broken")
                        .withStyle(ChatFormatting.GRAY), true);
            }
            return;
        }
        stack.getOrCreateTag().putInt(USES_TAG, left);
    }

    /** @return how many uses are left before the bone gives out. */
    public static int remaining(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(USES_TAG) ? tag.getInt(USES_TAG) : maxUsesFor(tierOf(stack));
    }

    /**
     * The tool has no durability at all: the uses in the tag are the only wear it knows, so there
     * is no bar to repair and no anvil that will touch it.
     */
    @Override
    public int getMaxDamage(ItemStack stack) {
        return 0;
    }

    @Override
    public boolean canBeDepleted() {
        return false;
    }

    /** A fresh tool starts with its full, short life. */
    public static ItemStack create() {
        return create(1, 0);
    }

    /** A fresh tool of the given tier starts with that tier's full life. */
    public static ItemStack create(int tier) {
        return create(tier, 0);
    }

    /** A fresh tool of the given tier and grown Fortune starts with that tier's full life. */
    public static ItemStack create(int tier, int luck) {
        tier = Math.max(0, Math.min(SPEEDS.length - 1, tier));
        ItemStack stack = new ItemStack(com.sekwah.narutoaddon.item.NarutoItems.BONE_MULTITOOL.get());
        stack.getOrCreateTag().putInt(TIER_TAG, tier);
        stack.getOrCreateTag().putInt(USES_TAG, maxUsesFor(tier));
        stack.getOrCreateTag().putInt(LUCK_TAG, Math.max(0, luck));
        return stack;
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false;
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) {
        return false;
    }

    @Override
    public int getEnchantmentValue() {
        return 0;
    }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
        return false;
    }

    @Override
    public boolean isRepairable(ItemStack stack) {
        return false;
    }

    /**
     * The uses are shown as a vanilla durability bar even though there is no durability to repair:
     * green while fresh, red when nearly gone, like any tool.
     */
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return remaining(stack) < maxUsesFor(tierOf(stack));
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        float fraction = (float) remaining(stack) / (float) maxUsesFor(tierOf(stack));
        return Math.round(13.0f * Math.max(0.0f, Math.min(1.0f, fraction)));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        float fraction = (float) remaining(stack) / (float) maxUsesFor(tierOf(stack));
        return net.minecraft.util.Mth.hsvToRgb(Math.max(0.0f, Math.min(1.0f, fraction)) / 3.0f, 1.0f, 1.0f);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.bone_multitool.tier",
                Component.translatable("item.narutoaddon.bone_multitool.tier" + tierOf(stack))
                        .withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.bone_multitool.uses",
                Component.literal(String.valueOf(remaining(stack))).withStyle(ChatFormatting.YELLOW),
                Component.literal(String.valueOf(maxUsesFor(tierOf(stack)))).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.bone_multitool.luck",
                Component.literal(String.valueOf(luckOf(stack))).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.bone_multitool.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.bone_multitool.ore_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged;
    }
}
