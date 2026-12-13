package com.sekwah.narutoaddon.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.item.weapons.KubikiribochoArt;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One of the great swords: a heavy blade that grows heavier the longer a fight goes on.
 *
 * <p>Every hit landed in quick succession after the last one adds a step to the swing, and the
 * damage of the next blow grows with it. Let the chain run out and the sword drops back to its
 * starting weight, so it rewards staying on a target rather than trading a blow and backing off.</p>
 *
 * <p>The chain lives on the stack itself, so two of the same sword in a hotbar do not share it.</p>
 *
 * <p>The damage is added by {@code ComboSwordEvents}, not here: swing damage is worked out before
 * the hit lands, which is too early to look at a chain that this hit has not joined yet.</p>
 */
public class ComboSwordItem extends SwordItem {

    private static final String COMBO_TAG = "narutomod:combo";
    private static final String LAST_HIT_TAG = "narutomod:combo_time";

    /** Damage added per step of the chain. */
    private final float damagePerStep;

    /** How many steps the chain can hold. */
    private final int maxCombo;

    /** How long, in ticks, the chain is kept after a hit before it drops back to nothing. */
    private final int comboWindow;

    /** Chakra drawn out of the target by every hit, for the blades that are supposed to do that. */
    private final float chakraPerHit;

    /** How many Kenjutsu skill nodes must be unlocked to swing at normal speed. */
    private final int kenjutsuPointsRequired;

    /** Whether this blade grows sharper with every kill it takes. */
    private final boolean gainsKills;

    /** Bonus damage per kill for a blade that gains kills. */
    public static final float DAMAGE_PER_KILL = 0.05f;

    /** How much a gaining blade earns for one kill, and the ceiling of that bonus. */
    private final float killGainPerKill;
    private final float killBonusCap;

    /** NBT key holding the kill count of a gaining blade. */
    public static final String KILLS_TAG = "narutomod:kills";

    /** Stable id for the kill-bonus damage modifier. */
    private static final UUID KILL_BONUS_UUID =
            UUID.fromString("a1b2c3d4-e5f6-7890-abcd-ef1234567890");

    /** Base attack speed passed to the constructor (stored because SwordItem hides it). */
    private final float baseAttackSpeed;

    /**
     * Skill-tree unlock key that gates this blade's right-click art, or null when the blade has no
     * art of its own (or when the art is gated by its subclass). The key is checked on the server
     * only, at the top of {@link #use}; passives such as kill growth are never gated by it.
     */
    private final String requiredArt;

    /**
     * Speed multiplier applied while the caster has not trained enough Kenjutsu: the blade is
     * simply too heavy for them, so every swing takes many times longer. It is a
     * {@code MULTIPLY_TOTAL} modifier so it scales with the blade's own weight instead of
     * flattening every sword to the same speed.
     */
    public static final float HEAVY_SPEED_MULTIPLIER = -0.9f;

    /** Modifier id of the heavy-blade penalty, owned by {@code ComboSwordAttributeEvents}. */
    public static final UUID HEAVY_PENALTY_UUID =
            new UUID(0x6E6172754D4F44L, 0x4B454E4A555453L);

    /** Every id of the Kenjutsu branch, built once because the check runs while a player ticks. */
    private static Set<ResourceLocation> kenjutsuNodes;

    /**
     * Skill-tree key that gates the Kubikiribocho's guard. That blade is a plain
     * {@link ComboSwordItem}, so its art key is named here and passed to the constructor.
     */
    public static final String KUBIKIRIBOCHO_ART = "mechanic:kubikiribocho_art";

    public ComboSwordItem(Tier tier, int attackDamage, float attackSpeed, Properties properties,
                          float damagePerStep, int maxCombo, int comboWindow, float chakraPerHit) {
        this(tier, attackDamage, attackSpeed, properties, damagePerStep, maxCombo, comboWindow,
                chakraPerHit, 0, false);
    }

    public ComboSwordItem(Tier tier, int attackDamage, float attackSpeed, Properties properties,
                          float damagePerStep, int maxCombo, int comboWindow, float chakraPerHit,
                          int kenjutsuPointsRequired) {
        this(tier, attackDamage, attackSpeed, properties, damagePerStep, maxCombo, comboWindow,
                chakraPerHit, kenjutsuPointsRequired, false);
    }

    public ComboSwordItem(Tier tier, int attackDamage, float attackSpeed, Properties properties,
                          float damagePerStep, int maxCombo, int comboWindow, float chakraPerHit,
                          int kenjutsuPointsRequired, boolean gainsKills) {
        this(tier, attackDamage, attackSpeed, properties, damagePerStep, maxCombo, comboWindow,
                chakraPerHit, kenjutsuPointsRequired, gainsKills, DAMAGE_PER_KILL, 0.0f);
    }

    public ComboSwordItem(Tier tier, int attackDamage, float attackSpeed, Properties properties,
                          float damagePerStep, int maxCombo, int comboWindow, float chakraPerHit,
                          int kenjutsuPointsRequired, boolean gainsKills,
                          float killGainPerKill, float killBonusCap) {
        this(tier, attackDamage, attackSpeed, properties, damagePerStep, maxCombo, comboWindow,
                chakraPerHit, kenjutsuPointsRequired, gainsKills, killGainPerKill, killBonusCap,
                null);
    }

    public ComboSwordItem(Tier tier, int attackDamage, float attackSpeed, Properties properties,
                          float damagePerStep, int maxCombo, int comboWindow, float chakraPerHit,
                          int kenjutsuPointsRequired, boolean gainsKills,
                          float killGainPerKill, float killBonusCap, @Nullable String requiredArt) {
        super(tier, attackDamage, attackSpeed, properties);
        this.damagePerStep = damagePerStep;
        this.maxCombo = maxCombo;
        this.comboWindow = comboWindow;
        this.chakraPerHit = chakraPerHit;
        this.kenjutsuPointsRequired = kenjutsuPointsRequired;
        this.baseAttackSpeed = attackSpeed;
        this.gainsKills = gainsKills;
        this.killGainPerKill = Math.max(0.0f, killGainPerKill);
        this.killBonusCap = Math.max(0.0f, killBonusCap);
        this.requiredArt = requiredArt;
    }

    public float getDamagePerStep() {
        return this.damagePerStep;
    }

    public int getMaxCombo() {
        return this.maxCombo;
    }

    public int getComboWindow() {
        return this.comboWindow;
    }

    public float getChakraPerHit() {
        return this.chakraPerHit;
    }

    public int getKenjutsuPointsRequired() {
        return this.kenjutsuPointsRequired;
    }

    /** The skill-tree unlock that gates this blade's right-click art, or null when nothing does. */
    @Nullable
    public String requiredArt() {
        return this.requiredArt;
    }

    /**
     * The single gate every great blade's right-click art goes through.
     *
     * <p>It is checked on the server only: the client is left to play the animation and the server
     * refuses the art itself, the same way a technique is refused. The passives of a blade (kill
     * growth, chakra drain, speed) are never routed through here, so a locked blade still fights
     * normally. The refusal reuses the technique message, so the player is told to buy the node
     * instead of getting a silent click.</p>
     *
     * @param player    the caster
     * @param stack     the blade being used, for its display name in the message
     * @param unlockKey the skill-tree key the art needs, or null when the blade has no art
     * @return whether the art may be used
     */
    public static boolean hasArtUnlock(Player player, ItemStack stack, @Nullable String unlockKey) {
        if (unlockKey == null || unlockKey.isEmpty() || player.level().isClientSide) {
            return true;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData != null
                && SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), unlockKey)) {
            return true;
        }
        player.displayClientMessage(Component.translatable("jutsu.fail.notunlocked",
                stack.getHoverName()).withStyle(ChatFormatting.RED), true);
        return false;
    }

    public boolean gainsKills() {
        return this.gainsKills;
    }

    /** @return how many kills this blade has taken. */
    public static int getKills(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(KILLS_TAG);
    }

    /** Records one more kill on the blade, never past an int's worth. */
    public static void addKill(ItemStack stack) {
        int kills = getKills(stack);
        if (kills >= Integer.MAX_VALUE - 8) {
            return;
        }
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(KILLS_TAG, kills + 1);
    }

    /** Bonus damage this blade currently deals from its kill count, capped at its ceiling. */
    public float killBonus(ItemStack stack) {
        if (!gainsKills || killGainPerKill <= 0.0f || killBonusCap <= 0.0f) {
            return 0.0f;
        }
        float bonus = Math.min(killBonusCap, getKills(stack) * killGainPerKill);
        return Math.round(bonus * 100.0f) / 100.0f;
    }

    /** How many kills this blade needs to reach its damage ceiling. */
    public int killsToCap() {
        if (killGainPerKill <= 0.0f || killBonusCap <= 0.0f) {
            return 0;
        }
        return (int) Math.ceil(killBonusCap / killGainPerKill);
    }

    /** The damage ceiling of the kill growth, for the tooltip. */
    public float killBonusCap() {
        return killBonusCap;
    }

    /**
     * A blade that gains kills grows sharper with every one: the kill count rides along on the
     * stack, so the bonus survives a relog and a handover, and the attribute is recomputed from
     * it every time the game asks for the blade's modifiers.
     */
    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> base = super.getAttributeModifiers(slot, stack);
        if (slot != EquipmentSlot.MAINHAND || !gainsKills) {
            return base;
        }
        float bonus = killBonus(stack);
        if (bonus <= 0.0f) {
            return base;
        }
        ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
        builder.putAll(base);
        builder.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(KILL_BONUS_UUID,
                "Kubikiribocho kills", bonus, AttributeModifier.Operation.ADDITION));
        return builder.build();
    }

    /** Returns the base attack speed passed to the constructor. */
    public float getAttackSpeed() {
        return this.baseAttackSpeed;
    }

    /**
     * Check if the player has enough Kenjutsu skill nodes unlocked.
     * Each unlocked KENJUTSU branch node counts as one point.
     */
    public boolean playerMeetsRequirement(Player player) {
        if (this.kenjutsuPointsRequired <= 0) {
            return true;
        }
        final int[] unlockedCount = {0};
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            for (ResourceLocation nodeId : ninjaData.getSkillData().getUnlocked()) {
                if (kenjutsuNodeIds().contains(nodeId)) {
                    unlockedCount[0]++;
                }
            }
        });
        return unlockedCount[0] >= this.kenjutsuPointsRequired;
    }

    /** Cached set of node ids that belong to the Kenjutsu branch. */
    private static Set<ResourceLocation> kenjutsuNodeIds() {
        Set<ResourceLocation> nodes = kenjutsuNodes;
        if (nodes == null) {
            nodes = new HashSet<>();
            for (Skill skill : Skill.all()) {
                if (skill.branch() == SkillBranch.KENJUTSU) {
                    nodes.add(skill.id());
                }
            }
            kenjutsuNodes = nodes;
        }
        return nodes;
    }

    /**
     * The chain as it stands, or nothing at all if the last hit was too long ago.
     */
    public int getCombo(ItemStack stack, long gameTime) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(COMBO_TAG) || !tag.contains(LAST_HIT_TAG)) {
            return 0;
        }
        if (gameTime - tag.getLong(LAST_HIT_TAG) > this.comboWindow) {
            return 0;
        }
        return tag.getInt(COMBO_TAG);
    }

    /**
     * Adds a step to the chain and starts the window over. Returns the chain this hit joins.
     */
    public int extendCombo(ItemStack stack, long gameTime) {
        int combo = Math.min(getCombo(stack, gameTime) + 1, this.maxCombo);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(COMBO_TAG, combo);
        tag.putLong(LAST_HIT_TAG, gameTime);
        return combo;
    }

    /**
     * Damage this many steps of the chain is worth.
     */
    public float getBonusDamage(int combo) {
        return this.damagePerStep * combo;
    }

    /**
     * Right-click raises the blade guard. Every one of the great swords is heavy enough to turn a
     * blow; the move is the same one the tree teaches, so a sword is a shield as well as a weapon.
     */
    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BLOCK;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // A shield takes priority over the blade's guard: if the caster is carrying one, right-click
        // must block with the shield instead of starting the sword's parry stance.
        ItemStack offHand = player.getItemInHand(InteractionHand.OFF_HAND);
        ItemStack mainHand = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (offHand.getItem() instanceof net.minecraft.world.item.ShieldItem
                || mainHand.getItem() instanceof net.minecraft.world.item.ShieldItem) {
            return InteractionResultHolder.pass(player.getItemInHand(hand));
        }
        if (hand == InteractionHand.MAIN_HAND && !hasArtUnlock(player, mainHand, this.requiredArt)) {
            return InteractionResultHolder.fail(mainHand);
        }
        // The Executioner's Blade sends its wave instead of raising a guard. Clones never reach
        // this path - they keep their own block goal - so their guard is untouched.
        if (hand == InteractionHand.MAIN_HAND && mainHand.is(NarutoItems.KUBIKIRIBOCHO.get())) {
            if (!level.isClientSide) {
                KubikiribochoArt.swing(player, mainHand);
            }
            player.swing(hand);
            return InteractionResultHolder.consume(mainHand);
        }
        if (hand == InteractionHand.MAIN_HAND && !level.isClientSide) {
            com.sekwah.narutoaddon.abilities.jutsus.ParryAbility.raiseGuard(player);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);

        tooltip.add(Component.translatable("item.narutoaddon.combo_sword.chain",
                Component.literal(String.valueOf(this.maxCombo)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.combo_sword.growth",
                Component.literal(String.valueOf(Math.round(this.damagePerStep * 100.0f) / 100.0f)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.GRAY));
        if (this.chakraPerHit > 0.0f) {
            tooltip.add(Component.translatable("item.narutoaddon.combo_sword.drain",
                    Component.literal(String.valueOf(Math.round(this.chakraPerHit * 100.0f) / 100.0f)).withStyle(ChatFormatting.AQUA))
                    .withStyle(ChatFormatting.GRAY));
        }

        int combo = stack.getTag() == null ? 0 : stack.getTag().getInt(COMBO_TAG);
        if (combo > 0) {
            tooltip.add(Component.translatable("item.narutoaddon.combo_sword.current",
                    Component.literal(String.valueOf(combo)).withStyle(ChatFormatting.GOLD))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        if (this.kenjutsuPointsRequired > 0) {
            tooltip.add(Component.translatable("item.narutoaddon.combo_sword.kenjutsu_requirement",
                    Component.literal(String.valueOf(this.kenjutsuPointsRequired))
                            .withStyle(ChatFormatting.RED))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        if (this.killBonusCap > 0.0f) {
            tooltip.add(Component.translatable("item.narutoaddon.combo_sword.kill_cap",
                    Component.literal(String.valueOf(Math.round(this.killBonusCap * 10.0f) / 10.0f))
                            .withStyle(ChatFormatting.RED),
                    Component.literal(String.valueOf(killsToCap())).withStyle(ChatFormatting.GOLD))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        if (this.gainsKills) {
            int kills = getKills(stack);
            tooltip.add(Component.translatable("item.narutoaddon.combo_sword.kills",
                    Component.literal(String.valueOf(kills)).withStyle(ChatFormatting.GOLD),
                    Component.literal(String.valueOf(Math.round(killBonus(stack) * 100.0f) / 100.0f)).withStyle(ChatFormatting.RED))
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
