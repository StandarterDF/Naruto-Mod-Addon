package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import com.sekwah.narutoaddon.util.ScalingDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class HidanScytheItem extends SwordItem {

    /** NBT key holding the kill count of the scythe. */
    public static final String KILLS_TAG = "narutomod:kills";

    /** NBT key holding the number of Jashin rites performed with this scythe. */
    public static final String RITUALS_TAG = "narutomod:rituals";

    /** Bonus damage per kill. */
    public static final float DAMAGE_PER_KILL = 0.005f;

    /**
     * The scythe's own attack damage never goes past this, kill bonus included. The growth is a
     * side trait now, not the way the weapon levels: the Jashin rite is.
     */
    public static final float MAX_WEAPON_DAMAGE = 25.0f;

    /**
     * The right-click rite is the part of the scythe that levels: it tears a share of the victim's
     * maximum health, starting at {@link #BASE_RITUAL_PERCENT} and growing with every performed
     * rite up to {@link #MAX_RITUAL_PERCENT}. A floor keeps it from doing nothing to a small body.
     */
    public static final float BASE_RITUAL_PERCENT = 0.03f;
    public static final float MAX_RITUAL_PERCENT = 0.25f;

    /** Rites that take the share from its floor to its ceiling. */
    public static final int RITUALS_CAP = 500;

    /**
     * Ceiling on a single rite: the shared ceiling of percentage damage, so a boss with thousands of
     * HP cannot be deleted in a few clicks. Used to be its own 270 before the global 250 was added.
     */
    public static final float RITUAL_DAMAGE_CAP = ScalingDamage.PERCENT_CAP;

    /** Cooldown of one rite. The contract already drains chakra every tick; the rite itself is free. */
    public static final int RITUAL_COOLDOWN = 100;

    /** Where the server keeps the rite cooldown, so swapping to a second scythe does not reset it. */
    public static final String RITUAL_CD_TAG = "narutomod:ritual_cd_until";

    /** Rites do not progress on tiny or peaceful targets: no farming a pen of sheep. */
    public static final float MIN_PROGRESS_HEALTH = 15.0f;

    /** Below this a rite is not worth the heart it costs, so it never deals less than this. */
    public static final float MIN_RITUAL_DAMAGE = 5.0f;

    /**
     * The price of a rite: exactly one heart, always. It is dealt through the rite's own damage type,
     * which bypasses armour, resistance, absorption and protection, so the cost never shrinks as the
     * scythe's own contract hardens the caster.
     */
    public static final float RITUAL_SELF_DAMAGE = 2.0f;

    /** Stable id for the kill-bonus damage modifier. */
    private static final UUID KILL_BONUS_UUID =
            UUID.fromString("b2c3d4e5-f6a7-8901-bcde-f12345678901");

    /** Minimum Kenjutsu nodes to use the scythe's contract/effects. */
    public static final int MIN_KENJUTSU_FOR_USE = 5;

    /** Minimum Kenjutsu nodes to grow sharper with kills. */
    public static final int MIN_KENJUTSU_FOR_KILLS = 8;

    private static Set<ResourceLocation> kenjutsuNodes;

    public HidanScytheItem(Tier tier, int attackDamage, float attackSpeed, Properties properties) {
        super(tier, attackDamage, attackSpeed, properties);
    }

    /** Whether the player has enough Kenjutsu nodes to use the scythe's contract. */
    public boolean playerMeetsRequirement(Player player) {
        return kenjutsuCount(player) >= MIN_KENJUTSU_FOR_USE;
    }

    /** How many Kenjutsu branch nodes the player has unlocked. */
    public static int kenjutsuCount(Player player) {
        final int[] count = {0};
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            for (ResourceLocation nodeId : ninjaData.getSkillData().getUnlocked()) {
                if (kenjutsuNodeIds().contains(nodeId)) {
                    count[0]++;
                }
            }
        });
        return count[0];
    }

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

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker instanceof Player player && !player.level().isClientSide) {
            if (kenjutsuCount(player) >= MIN_KENJUTSU_FOR_USE) {
                player.getPersistentData().putUUID("narutomod:hidan_marked", target.getUUID());
                player.displayClientMessage(Component.translatable("naruto.hidan.marked").withStyle(ChatFormatting.DARK_RED), true);
            }
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResultHolder.pass(stack);
        }
        if (kenjutsuCount(player) < MIN_KENJUTSU_FOR_USE) {
            player.displayClientMessage(Component.translatable("naruto.hidan.nomark").withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        UUID markedId = player.getPersistentData().hasUUID("narutomod:hidan_marked")
                ? player.getPersistentData().getUUID("narutomod:hidan_marked") : null;
        if (markedId == null) {
            player.displayClientMessage(Component.translatable("naruto.hidan.nomark").withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        LivingEntity target = serverLevel.getEntity(markedId) instanceof LivingEntity l ? l : null;
        if (target == null || !target.isAlive() || target.distanceTo(player) > 16.0d) {
            player.displayClientMessage(Component.translatable("naruto.hidan.nomark").withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        long now = serverLevel.getGameTime();
        if (player.getPersistentData().getLong(RITUAL_CD_TAG) > now) {
            player.displayClientMessage(Component.translatable("naruto.hidan.cooldown")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        player.getPersistentData().putLong(RITUAL_CD_TAG, now + RITUAL_COOLDOWN);
        player.getCooldowns().addCooldown(stack.getItem(), RITUAL_COOLDOWN);

        float riteDamage = ritualDamage(stack, target);
        float selfDamage = Math.min(RITUAL_SELF_DAMAGE, Math.max(0.0f, player.getHealth() - 1.0f));
        player.hurt(NarutoDamageTypes.getDamageSource(serverLevel, NarutoDamageTypes.JASHIN_RITE),
                selfDamage);
        com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
        boolean landed = target.hurt(
                NarutoDamageTypes.getDamageSource(serverLevel, NarutoDamageTypes.JASHIN_RITE, player),
                riteDamage);
        if (landed && target.getMaxHealth() >= MIN_PROGRESS_HEALTH
                && !(target instanceof net.minecraft.world.entity.animal.Animal)) {
            addRitual(stack);
        }
        serverLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR, target.getX(),
                target.getY() + target.getBbHeight() * 0.5d, target.getZ(), 8, 0.3d, 0.3d, 0.3d, 0.0d);
        return InteractionResultHolder.consume(stack);
    }

    /** @return how many kills this scythe has taken. */
    public static int getKills(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(KILLS_TAG);
    }

    /** Records one more kill on the scythe, never past an int's worth. */
    public static void addKill(ItemStack stack) {
        int kills = getKills(stack);
        if (kills >= Integer.MAX_VALUE - 8) {
            return;
        }
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(KILLS_TAG, kills + 1);
    }

    /** Bonus damage this scythe currently deals from its kill count. */
    public float killBonus(ItemStack stack) {
        return Math.round(getKills(stack) * DAMAGE_PER_KILL * 100.0f) / 100.0f;
    }

    /** The same bonus, but never enough to push the scythe past {@link #MAX_WEAPON_DAMAGE}. */
    public float effectiveKillBonus(ItemStack stack) {
        float room = MAX_WEAPON_DAMAGE - baseAttackDamage(stack);
        return Math.min(killBonus(stack), Math.max(0.0f, room));
    }

    /** The scythe's own attack damage before the kill bonus is added. */
    private float baseAttackDamage(ItemStack stack) {
        float total = 0.0f;
        for (AttributeModifier modifier : super.getAttributeModifiers(EquipmentSlot.MAINHAND, stack)
                .get(Attributes.ATTACK_DAMAGE)) {
            total += modifier.getAmount();
        }
        return total;
    }

    /** @return how many Jashin rites this scythe has performed. */
    public static int getRituals(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(RITUALS_TAG);
    }

    /** Records one more successful rite on the scythe. */
    public static void addRitual(ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(RITUALS_TAG, Math.min(RITUALS_CAP, getRituals(stack) + 1));
    }

    /** Share of the victim's maximum health the rite tears now, from 3% to 25%. */
    public static float ritualPercent(ItemStack stack) {
        float ratio = Math.min(1.0f, getRituals(stack) / (float) RITUALS_CAP);
        return BASE_RITUAL_PERCENT + (MAX_RITUAL_PERCENT - BASE_RITUAL_PERCENT) * ratio;
    }

    /** Damage the right-click rite deals to this body: a share of its maximum health, with a floor and a ceiling. */
    public static float ritualDamage(ItemStack stack, LivingEntity target) {
        return Math.min(RITUAL_DAMAGE_CAP,
                Math.max(MIN_RITUAL_DAMAGE, target.getMaxHealth() * ritualPercent(stack)));
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> base = super.getAttributeModifiers(slot, stack);
        if (slot != EquipmentSlot.MAINHAND) {
            return base;
        }
        float bonus = effectiveKillBonus(stack);
        if (bonus <= 0.0f) {
            return base;
        }
        ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
        builder.putAll(base);
        builder.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(KILL_BONUS_UUID,
                "Hidan scythe kills", bonus, AttributeModifier.Operation.ADDITION));
        return builder.build();
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.hidan_scythe.contract").withStyle(ChatFormatting.DARK_RED));
        tooltip.add(Component.translatable("item.narutoaddon.combo_sword.kenjutsu_requirement",
                Component.literal(String.valueOf(MIN_KENJUTSU_FOR_USE)).withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.hidan_scythe.rituals",
                Component.literal(String.valueOf(getRituals(stack))).withStyle(ChatFormatting.GOLD),
                Component.literal(String.format(java.util.Locale.ROOT, "%.1f", ritualPercent(stack) * 100.0f))
                        .withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.hidan_scythe.selfcost")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.hidan_scythe.break")
                .withStyle(ChatFormatting.DARK_RED));
        int kills = getKills(stack);
        tooltip.add(Component.translatable("item.narutoaddon.hidan_scythe.cap",
                Math.round(MAX_WEAPON_DAMAGE))
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.combo_sword.kills",
                Component.literal(String.valueOf(kills)).withStyle(ChatFormatting.GOLD),
                Component.literal(String.valueOf(Math.round(effectiveKillBonus(stack) * 100.0f) / 100.0f))
                        .withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.GRAY));
    }
}