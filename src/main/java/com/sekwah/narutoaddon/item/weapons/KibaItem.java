package com.sekwah.narutoaddon.item.weapons;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.jutsus.KirinAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.ComboSwordItem;
import com.sekwah.narutoaddon.item.NinjaTier;
import com.sekwah.narutoaddon.util.ElementalStates;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Kiba, the twin lightning blades: a pair of swords that answer a thunderstorm.
 *
 * <p>While a storm rages, every swing calls a bolt down on the target - extra lightning damage,
 * sparks and thunder - out to sixteen blocks. On a clear day the blades are simply swords. They
 * also keep their wearer quick on their feet: as long as one of them is carried, the ninja moves
 * faster, and the bonus is applied once no matter how many blades are in the pack.</p>
 */
public class KibaItem extends SwordItem {

    /** NBT key holding the kill count of this blade. */
    public static final String KILLS_TAG = "Kills";

    /** Skill-tree key that gates the blade's Kirin; the storm passive and its speed stay free. */
    public static final String ART_UNLOCK = "mechanic:kiba_art";

    /** Stable id for the passive speed bonus, so it is never stacked. */
    private static final UUID SPEED_UUID =
            UUID.fromString("4b1b2a3c-5d6e-7f80-9a1b-2c3d4e5f6a7b");

    /** How much faster the blades keep their wearer, as a total multiplier. */
    private static final double SPEED_BONUS = 0.15d;

    /** Extra melee damage earned from kills, at the ceiling. */
    public static final float MAX_MELEE_BONUS = 12.0f;

    /** Kills that take the blades from their base to their ceiling. */
    public static final int KILLS_CAP = 5000;

    /** How far away a target may be and still be struck by the storm. */
    public static final double STORM_RANGE = 16.0d;

    /**
     * The blade's own Kirin. It answers the same sky as the technique, over the same reach, but it
     * is a third as hard: the sword can call the storm without the hand signs, the chakra cost and
     * the wait, so it pays for that in power.
     */
    public static final float KIRIN_SHARE = 1.0f / 3.0f;
    public static final float KIRIN_STAMINA = 25.0f;
    public static final int KIRIN_COOLDOWN = 20 * 20;

    public KibaItem(Item.Properties properties) {
        super(NinjaTier.GREAT_SWORD, 6, -2.0f, properties);
    }

    /**
     * Sneak + right-click calls the storm from the blades: Kirin over every enemy in the technique's
     * reach, for a third of its damage. Plain right-click stays a normal sword click.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()) {
            return super.use(level, player, hand);
        }
        if (!ComboSwordItem.hasArtUnlock(player, stack, ART_UNLOCK)) {
            return InteractionResultHolder.fail(stack);
        }
        if (!level.isClientSide) {
            callKirin(player, stack);
        }
        return InteractionResultHolder.success(stack);
    }

    /**
     * The blade's Kirin: the same bolts the technique drops, at {@link #KIRIN_SHARE} of its damage.
     * The caster's own Kirin mastery is what the damage is a third of, so a master's sword still
     * grows with the technique instead of being stuck at one number.
     */
    public static boolean callKirin(Player player, ItemStack stack) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null) {
            return false;
        }
        if (!AbilityUnlocks.isUnlocked(ninjaData, KirinAbility.ID)) {
            player.displayClientMessage(Component.translatable("narutoaddon.kiba.kirin.learn")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!level.isRaining() && !level.isThundering()) {
            player.displayClientMessage(Component.translatable("narutoaddon.kiba.kirin.weather")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (player.getCooldowns().isOnCooldown(stack.getItem())) {
            return false;
        }
        if (ninjaData.getStamina() < KIRIN_STAMINA) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    stack.getHoverName()).withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useStamina(KIRIN_STAMINA, 10);
        player.getCooldowns().addCooldown(stack.getItem(), KIRIN_COOLDOWN);

        float damage = KirinAbility.strikeDamage(ninjaData) * KIRIN_SHARE;
        float wet = KirinAbility.wetBonusDamage() * KIRIN_SHARE;
        DamageSource source = NarutoDamageTypes.getDamageSource(level,
                NarutoDamageTypes.KIRIN, player, player);
        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class,
                new AABB(player.position(), player.position()).inflate(KirinAbility.aoeRadius()),
                target -> target.isAlive() && target != player
                        && !target.isSpectator()
                        && !Friends.isOwnSide(player, target)
                        && !(target instanceof Player other && other.isCreative()));
        for (LivingEntity target : enemies) {
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
            if (bolt != null) {
                bolt.moveTo(target.getX(), target.getY(), target.getZ());
                bolt.setCause(player instanceof ServerPlayer serverPlayer ? serverPlayer : null);
                bolt.setVisualOnly(KirinAbility.ownSideNear(level, player, target));
                level.addFreshEntity(bolt);
            }
            com.sekwah.narutoaddon.util.KillCredit.credit(player, target);
            // One hit, wet bonus included: a second hurt in the same tick would only be paid if it
            // outweighed the first, which a third of the bonus never does.
            target.hurt(source, damage + (ElementalStates.isWet(target) ? wet : 0.0f));
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 1.0f, 1.15f);
        player.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        boolean result = super.hurtEnemy(stack, target, attacker);
        Level level = attacker.level();
        if (!level.isClientSide && target.isDeadOrDying()) {
            stack.getOrCreateTag().putInt(KILLS_TAG, getKills(stack) + 1);
        }
        return result;
    }

    /** @return how many kills this blade has taken. */
    public static int getKills(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(KILLS_TAG);
    }

    /** Extra melee damage the blades earn from their kill count. */
    public static float meleeBonus(int kills) {
        return MAX_MELEE_BONUS * Math.min(1.0f, Math.max(0, kills) / (float) KILLS_CAP);
    }

    /** Total bodies a thunder strike reaches (the primary target included). */
    public static int maxTargets(int kills) {
        return 4 + Math.min(4, Math.max(0, kills) / 1250);
    }

    /** Shock damage of one strike in the current weather. */
    public static float shockDamage(int kills, boolean thundering, boolean raining) {
        float ratio = Math.min(1.0f, Math.max(0, kills) / (float) KILLS_CAP);
        if (thundering) {
            return 12.0f + 8.0f * ratio;
        }
        if (raining) {
            return 10.0f + 6.0f * ratio;
        }
        return 8.0f + 6.0f * ratio;
    }

    /** @return whether this player is carrying at least one Kiba blade. */
    public static boolean hasKiba(Player player) {
        if (player.getMainHandItem().getItem() instanceof KibaItem) {
            return true;
        }
        if (player.getOffhandItem().getItem() instanceof KibaItem) {
            return true;
        }
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof KibaItem) {
                return true;
            }
        }
        return false;
    }

    /** Per-tick maintenance: keeps the passive speed bonus in line with what is carried. */
    public static void tick(Player player) {
        if (player.level().isClientSide) {
            return;
        }
        if (player.tickCount % 20 != 0) {
            return;
        }
        applyPassive(player);
    }

    private static void applyPassive(Player player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        boolean has = hasKiba(player);
        AttributeModifier existing = speed.getModifier(SPEED_UUID);
        if (!has) {
            if (existing != null) {
                speed.removeModifier(SPEED_UUID);
            }
            return;
        }
        if (existing == null) {
            speed.addTransientModifier(new AttributeModifier(SPEED_UUID,
                    "narutomod:kiba_speed", SPEED_BONUS, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        int kills = getKills(stack);
        tooltip.add(Component.translatable("item.narutoaddon.kiba.storm")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.kiba.speed")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.kiba.kills", kills)
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.narutoaddon.kiba.targets", maxTargets(kills))
                .withStyle(ChatFormatting.AQUA));
        boolean thundering = level != null && level.isThundering();
        boolean raining = level != null && level.isRaining();
        tooltip.add(Component.translatable("item.narutoaddon.kiba.damage",
                Math.round(shockDamage(kills, thundering, raining)))
                .withStyle(ChatFormatting.YELLOW));
        tooltip.add(Component.translatable("item.narutoaddon.kiba.clear",
                Math.round(shockDamage(kills, false, false)))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.kiba.rain",
                Math.round(shockDamage(kills, false, true)))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.kiba.storm_info",
                Math.round(shockDamage(kills, true, true)),
                maxTargets(kills) - 1)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.kiba.kirin",
                (int) KirinAbility.aoeRadius(),
                Math.round(KIRIN_STAMINA),
                KIRIN_COOLDOWN / 20)
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.narutoaddon.kiba.melee",
                Component.literal(String.valueOf(Math.round(meleeBonus(kills) * 10.0f) / 10.0f))
                        .withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.GRAY));
    }
}
