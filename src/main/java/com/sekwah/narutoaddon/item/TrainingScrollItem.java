package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.network.AddonDataSync;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.RegistryObject;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A technique scroll that does not teach: it is practice and a discount, not a key.
 *
 * <p>The deep scrolls ({@link JutsuScrollItem}) are what opens a technique in the tree. These are
 * the ordinary find: one names a technique in its own data, and what it does depends on the reader.
 * A technique they have already learned absorbs the scroll as a couple of percent of mastery; a
 * technique already mastered gives experience instead; a technique they have not learned yet gives a
 * one-time 15% discount on its node in the skill tree. The discount is only recorded once - a second
 * scroll of a technique whose discount is already banked tells the reader to go and learn it.</p>
 *
 * <p>One item covers every technique: the technique id lives in the stack's data, so the loot can
 * hand out a scroll for anything without an item per technique. The display name and tooltip are
 * resolved from that id, and a stack with no id (a legacy or hand-spawned one) falls back to a plain
 * "Technique Scroll" name.</p>
 */
public class TrainingScrollItem extends Item {

    /** Stack data key holding the technique id this scroll is about. */
    public static final String TECHNIQUE_TAG = "technique";

    /** How much mastery one read is worth, as a fraction of the bar. */
    private static final float MASTERY_GAIN = 0.02f;

    /** At or above this the technique counts as fully mastered, so the scroll pays experience. */
    private static final float FULL_MASTERY = 0.95f;

    /** The one-time discount a scroll gives to an unlearned technique's node. */
    public static final float DISCOUNT = 0.15f;

    /** Experience one scroll pays once there is nothing left to learn from it. */
    private static final int FULL_EXPERIENCE = 40;

    /**
     * Roll weights for a random technique scroll: an art the opener has not unlocked is twice as
     * likely as one they own. Both weights are equal (1:1) once nothing new is left, which keeps a
     * fully learned ninja's scrolls spread evenly instead of piling onto a few arts.
     */
    private static final int KNOWN_WEIGHT = 1;
    private static final int UNKNOWN_WEIGHT = 2;

    /** Every technique a scroll may name, built once from the registered abilities with a tree node. */
    private static List<ResourceLocation> pool;

    public TrainingScrollItem(Properties properties) {
        super(properties);
    }

    /** A scroll about one technique. */
    public static ItemStack create(ResourceLocation technique) {
        ItemStack stack = new ItemStack(NarutoItems.TECHNIQUE_SCROLL.get());
        stack.getOrCreateTag().putString(TECHNIQUE_TAG, technique.toString());
        return stack;
    }

    /** A scroll about a random technique that has a node in the tree. */
    public static ItemStack randomScroll(RandomSource random) {
        return randomScroll(random, null);
    }

    /**
     * A scroll about a random technique that has a node in the tree.
     *
     * <p>A flat roll over every technique would name one the caster already knows almost every time
     * (the pool is over two hundred arts), which reads as a useless drop even though the item is
     * fine. When the opener is known, an art they have not unlocked is given twice the weight of one
     * they own: they still can draw a duplicate, just less often. Once everything is unlocked the
     * two weights meet and the roll is uniform again, so a finished ninja is not handed the same few
     * arts over and over.</p>
     */
    public static ItemStack randomScroll(RandomSource random, @Nullable Player player) {
        return randomScroll(random, player, Set.of());
    }

    /**
     * Same roll as {@link #randomScroll(RandomSource, Player)}, but never names a technique from
     * one of the excluded skill branches. Boss fishing uses this to keep Dharma and Tenseigan (and
     * every technique behind those eyes) out of the broad late-boss scroll pool.
     */
    public static ItemStack randomScroll(RandomSource random, @Nullable Player player,
                                         Set<SkillBranch> excludedBranches) {
        List<ResourceLocation> known = excludedBranches == null || excludedBranches.isEmpty()
                ? pool() : poolExcluding(excludedBranches);
        if (known.isEmpty()) {
            return new ItemStack(NarutoItems.TECHNIQUE_SCROLL.get());
        }
        INinjaData data = player == null ? null
                : player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (data == null) {
            return create(known.get(random.nextInt(known.size())));
        }
        int total = 0;
        int[] weights = new int[known.size()];
        for (int i = 0; i < known.size(); i++) {
            weights[i] = AbilityUnlocks.isUnlocked(data, known.get(i)) ? KNOWN_WEIGHT : UNKNOWN_WEIGHT;
            total += weights[i];
        }
        int roll = random.nextInt(total);
        for (int i = 0; i < known.size(); i++) {
            roll -= weights[i];
            if (roll < 0) {
                return create(known.get(i));
            }
        }
        return create(known.get(known.size() - 1));
    }

    /** The technique this stack is about, or null when it names none. */
    @Nullable
    public static ResourceLocation techniqueOf(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag() || stack.getTag() == null) {
            return null;
        }
        return ResourceLocation.tryParse(stack.getTag().getString(TECHNIQUE_TAG));
    }

    @Override
    public Component getName(ItemStack stack) {
        ResourceLocation technique = techniqueOf(stack);
        if (technique == null) {
            return super.getName(stack);
        }
        return Component.translatable("naruto.scroll.training.name",
                JutsuScrollItem.abilityName(technique));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        ResourceLocation technique = techniqueOf(stack);
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (technique == null || ninjaData == null || NarutoAbilities.byId(technique) == null) {
            return InteractionResultHolder.pass(stack);
        }
        if (!ninjaData.isNinjaModeEnabled()) {
            player.displayClientMessage(Component.translatable("jutsu.not_a_ninja")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.consume(stack);
        }

        // A node can be bought while the technique still reads as locked: the cross-technique gate
        // (AbilityUnlocks) denies a bought art whose base is unknown. Reading practice into an owned
        // node is right; spending the scroll on a discount for a node already paid for is not.
        Skill node = SkillTree.byUnlock("ability:" + technique.getPath());
        boolean nodeBought = node != null
                && SkillTree.isUnlocked(ninjaData.getSkillData().getUnlocked(), node);
        if (nodeBought || AbilityUnlocks.isUnlocked(ninjaData, technique)) {
            readForPractice(player, ninjaData, technique);
        } else if (node == null) {
            // No node to discount (a technique that is not bought in the tree at all): the
            // scroll is still worth practice rather than being a dead item.
            readForPractice(player, ninjaData, technique);
        } else if (ninjaData.getSkillData().addScrollDiscount(node.unlock(), DISCOUNT)) {
            if (player instanceof ServerPlayer serverPlayer) {
                AddonDataSync.send(serverPlayer);
            }
            player.displayClientMessage(Component.translatable("naruto.scroll.training.discount",
                            JutsuScrollItem.abilityName(technique),
                            ninjaData.getSkillData().cost(node), node.cost())
                    .withStyle(ChatFormatting.GREEN), false);
        } else {
            // The discount is already banked. The scroll is kept: it becomes practice once the
            // technique is actually learned.
            player.displayClientMessage(Component.translatable("naruto.scroll.training.discount_already",
                            JutsuScrollItem.abilityName(technique),
                            ninjaData.getSkillData().cost(node))
                    .withStyle(ChatFormatting.YELLOW), false);
            return InteractionResultHolder.fail(stack);
        }
        stack.shrink(1);
        return InteractionResultHolder.consume(stack);
    }

    /** Already learned: a little mastery, or experience once mastery is full. */
    private static void readForPractice(Player player, INinjaData ninjaData, ResourceLocation technique) {
        float mastery = Mastery.rawLevel(ninjaData, technique);
        if (!NarutoConfig.masteryEnabled || mastery >= FULL_MASTERY) {
            player.giveExperiencePoints(FULL_EXPERIENCE);
            player.displayClientMessage(Component.translatable("naruto.scroll.training.full",
                            JutsuScrollItem.abilityName(technique), FULL_EXPERIENCE)
                    .withStyle(ChatFormatting.AQUA), false);
            return;
        }
        float after = Mastery.addPercent(ninjaData, technique, MASTERY_GAIN);
        player.displayClientMessage(Component.translatable("naruto.scroll.training.mastery",
                        JutsuScrollItem.abilityName(technique), Math.round(MASTERY_GAIN * 100.0f),
                        Math.round(after * 100.0f))
                .withStyle(ChatFormatting.GREEN), false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        ResourceLocation technique = techniqueOf(stack);
        if (technique == null) {
            tooltip.add(Component.translatable("naruto.scroll.training.unnamed")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.translatable("naruto.scroll.training.teaches",
                        JutsuScrollItem.abilityName(technique))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("naruto.scroll.training.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    /**
     * Every technique that has a node in the tree, so a scroll always has something to discount or
     * train. Built lazily: the ability registry is only complete once the mod is loading.
     */
    private static List<ResourceLocation> pool() {
        if (pool != null && !pool.isEmpty()) {
            return pool;
        }
        Set<String> path = new HashSet<>();
        for (Skill skill : Skill.all()) {
            if (skill.unlock() != null && skill.unlock().startsWith("ability:")) {
                path.add(skill.unlock().substring("ability:".length()));
            }
        }
        List<ResourceLocation> found = new ArrayList<>();
        for (RegistryObject<Ability> entry : NarutoAbilities.ABILITY.getEntries()) {
            ResourceLocation id = entry.getId();
            if (id != null && path.contains(id.getPath())) {
                found.add(id);
            }
        }
        found.sort(Comparator.comparing(ResourceLocation::toString));
        pool = List.copyOf(found);
        return pool;
    }

    /** The scroll pool minus every technique whose tree node lives in an excluded branch. */
    private static List<ResourceLocation> poolExcluding(Set<SkillBranch> excludedBranches) {
        Set<String> excludedPaths = new HashSet<>();
        for (Skill skill : Skill.all()) {
            if (skill.unlock() != null && skill.unlock().startsWith("ability:")
                    && excludedBranches.contains(skill.branch())) {
                excludedPaths.add(skill.unlock().substring("ability:".length()));
            }
        }
        List<ResourceLocation> filtered = new ArrayList<>();
        for (ResourceLocation id : pool()) {
            if (!excludedPaths.contains(id.getPath())) {
                filtered.add(id);
            }
        }
        return filtered;
    }
}
