package com.sekwah.narutoaddon.item.weapons;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.ComboSwordItem;
import com.sekwah.narutoaddon.item.NinjaTier;
import com.sekwah.narutoaddon.util.WeaponArtDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Kabutowari: a hammer-axe built to crack any guard.
 *
 * <p>Its blows bypass a share of armour and go through shields. Right-click slams the ground: a
 * short shockwave that hurts and slows everything around, stacks Shatter and breaks any raised
 * shield. The passive growth comes from points of armour broken, not from kills alone.</p>
 */
public class KabutowariItem extends SwordItem {

    /** NBT key holding the number of armour points this hammer has broken through. */
    public static final String ARMOR_BREAKS_TAG = "narutomod:armor_breaks";

    /** Skill-tree key that gates the ground slam; the passive armour break stays free. */
    public static final String ART_UNLOCK = "mechanic:kabutowari_art";

    /** Points of breakage that take the hammer from its base to its damage ceiling. */
    public static final int BREAKS_CAP = 3000;

    /** Extra damage the hammer earns from its break count, at the ceiling. */
    public static final float MAX_BREAK_BONUS = 28.0f;

    /** Shatter stacks a victim carries, and how long they last after the last blow. */
    public static final String SHATTER_TAG = "narutomod:shatter_stacks";
    public static final String SHATTER_UNTIL_TAG = "narutomod:shatter_until";
    public static final int MAX_SHATTER_STACKS = 5;
    public static final long SHATTER_DURATION = 120L;

    /** Share of the armour's reduction the first blow bypasses, and what each stack adds. */
    public static final float BASE_PIERCE = 0.15f;
    public static final float PIERCE_PER_STACK = 0.04f;

    /** The ground slam: reach, cooldown, stamina, damage multiplier and what it applies. */
    public static final double HAMMER_RADIUS = 4.0d;
    public static final int HAMMER_COOLDOWN = 100;
    public static final float HAMMER_STAMINA = 20.0f;
    public static final float HAMMER_DAMAGE_FACTOR = 1.5f;
    public static final int HAMMER_SHATTER = 3;
    public static final int HAMMER_SLOWNESS_TICKS = 60;
    public static final int SHIELD_COOLDOWN = 100;

    public KabutowariItem(Tier tier, int attackDamage, float attackSpeed, Properties properties) {
        super(tier, attackDamage, attackSpeed, properties);
    }

    public KabutowariItem(Properties properties) {
        this(NinjaTier.GREAT_SWORD, 12, -2.4f, properties);
    }

    /** @return how many armour points this hammer has broken through. */
    public static int getBreaks(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(ARMOR_BREAKS_TAG);
    }

    /** Records a break, never past the ceiling or an int's worth. */
    public static void addBreak(ItemStack stack, int amount) {
        if (amount <= 0 || !(stack.getItem() instanceof KabutowariItem)) {
            return;
        }
        int current = getBreaks(stack);
        if (current >= Math.min(BREAKS_CAP, Integer.MAX_VALUE - 8)) {
            return;
        }
        stack.getOrCreateTag().putInt(ARMOR_BREAKS_TAG, Math.min(BREAKS_CAP, current + amount));
    }

    /** Extra damage this hammer earns from its break count. */
    public static float damageBonus(ItemStack stack) {
        float ratio = Math.min(1.0f, getBreaks(stack) / (float) BREAKS_CAP);
        return MAX_BREAK_BONUS * ratio;
    }

    /** Puts Shatter on a victim, refreshing its timer and never passing the stack cap. */
    public static void applyShatter(LivingEntity victim, int amount) {
        if (amount <= 0) {
            return;
        }
        CompoundTag data = victim.getPersistentData();
        long now = victim.level().getGameTime();
        int current = data.getLong(SHATTER_UNTIL_TAG) > now ? data.getInt(SHATTER_TAG) : 0;
        data.putInt(SHATTER_TAG, Math.min(MAX_SHATTER_STACKS, current + amount));
        data.putLong(SHATTER_UNTIL_TAG, now + SHATTER_DURATION);
    }

    /** @return how many Shatter stacks the victim currently carries. */
    public static int shatterStacks(LivingEntity victim) {
        CompoundTag data = victim.getPersistentData();
        return data.getLong(SHATTER_UNTIL_TAG) > victim.level().getGameTime()
                ? Math.min(MAX_SHATTER_STACKS, data.getInt(SHATTER_TAG))
                : 0;
    }

    /** Share of the armour's reduction the victim's current Shatter bypasses. */
    public static float shatterPierce(LivingEntity victim) {
        return BASE_PIERCE + PIERCE_PER_STACK * shatterStacks(victim);
    }

    /** Right-click: a ground slam that hurts and slows everything around and breaks shields. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (hand != InteractionHand.MAIN_HAND || !(level instanceof ServerLevel serverLevel)) {
            return InteractionResultHolder.pass(stack);
        }
        // The slam is a main-hand art; an off-hand click is passed on as before it was gated.
        if (!ComboSwordItem.hasArtUnlock(player, stack, ART_UNLOCK)) {
            return InteractionResultHolder.fail(stack);
        }
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null || ninjaData.getStamina() < HAMMER_STAMINA) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    stack.getHoverName()).withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        ninjaData.useStamina(HAMMER_STAMINA, 10);
        player.getCooldowns().addCooldown(this, HAMMER_COOLDOWN);

        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE)
                * HAMMER_DAMAGE_FACTOR;
        List<LivingEntity> targets = serverLevel.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(HAMMER_RADIUS),
                e -> e != player && e.isAlive() && !e.isSpectator()
                        && !Friends.isOwnSide(player, e)
                        && !(e instanceof Player other && (other.isCreative() || other.isSpectator())));
        for (LivingEntity target : targets) {
            if (target.distanceToSqr(player) > HAMMER_RADIUS * HAMMER_RADIUS) {
                continue;
            }
            applyShatter(target, HAMMER_SHATTER);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    HAMMER_SLOWNESS_TICKS, 2, false, true));
            breakShield(target);
            com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
            target.hurt(player.damageSources().playerAttack(player),
                    WeaponArtDamage.heavy(target, damage));
        }

        serverLevel.sendParticles(ParticleTypes.EXPLOSION,
                player.getX(), player.getY() + 0.4d, player.getZ(),
                8, HAMMER_RADIUS * 0.5d, 0.25d, HAMMER_RADIUS * 0.5d, 0.02d);
        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.9f, 0.6f);
        player.swing(InteractionHand.MAIN_HAND);
        return InteractionResultHolder.consume(stack);
    }

    /** A raised shield is not a wall for this hammer: it is put on a short cooldown. */
    public static void breakShield(LivingEntity target) {
        if (target instanceof Player blocker && blocker.isBlocking()) {
            ItemStack shield = blocker.getUseItem();
            blocker.getCooldowns().addCooldown(shield.getItem(), SHIELD_COOLDOWN);
            blocker.stopUsingItem();
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.kabutowari.desc")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.kabutowari.hammer")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.narutoaddon.kabutowari.breaks",
                Component.literal(String.valueOf(getBreaks(stack))).withStyle(ChatFormatting.GOLD),
                Component.literal(String.valueOf(Math.round(damageBonus(stack) * 10.0f) / 10.0f))
                        .withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.GRAY));
    }
}
