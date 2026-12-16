package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.abilities.ModeFlight;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The three Akimichi clan pills: spinach (green), curry (yellow) and chili (red).
 *
 * <p>Each one is a food-grade item that, on consumption, lends the eater a share of extra damage
 * for a short window and then leaves them in a weakened state. The boost is a <b>fraction of every
 * blow they land</b>, not a flat handful of attack points: a pack whose weapon reads thousands of
 * damage would barely notice the vanilla strength effect, while the tooltip has always promised
 * percentages. The red pill is the most extreme: it grants flight for its window and drops the
 * eater to a single point of health afterwards, followed by {@code critical_exhaustion}.</p>
 */
public class AkimichiPillItem extends Item {

    /** The three Akimichi pills. */
    public enum PillType {
        SPINACH,
        CURRY,
        CHILI
    }

    /** How long the spinach strength lasts, in ticks (60 s). */
    private static final int SPINACH_STRENGTH_TICKS = 20 * 60;
    /** Nausea that follows the spinach pill, in ticks (10 s). */
    private static final int SPINACH_NAUSEA_TICKS = 200;
    /** How long the curry strength lasts, in ticks (30 s). */
    private static final int CURRY_STRENGTH_TICKS = 20 * 30;
    /** How long the chili strength and flight last, in ticks (10 s). */
    private static final int CHILI_DURATION_TICKS = 20 * 10;
    /** Critical exhaustion after the chili pill, in ticks (30 s). Unused: {@code AkimichiPillEvents}
     *  hardcodes the same {@code 20 * 30} when it applies the effect. */
    private static final int CRITICAL_EXHAUSTION_TICKS = 20 * 30;

    /** How much of the eater's damage each pill adds, as a fraction: +100%, +300%, +1000%. */
    private static final float SPINACH_BOOST = 1.0f;
    private static final float CURRY_BOOST = 3.0f;
    private static final float CHILI_BOOST = 10.0f;

    /** Cooldown shared by every pill, in ticks (60 s). */
    private static final int COOLDOWN_TICKS = 20 * 60;

    /** Persistent-data keys used by the pill timers (see {@code AkimichiPillEvents}). */
    public static final String SPINACH_NAUSEA_AT_TAG = "narutoaddon:akimichiSpinachNauseaAt";
    public static final String CHILI_UNTIL_TAG = "narutoaddon:akimichiChiliUntil";
    /** Legacy per-pill flight snapshot; only read once so an old save cannot keep its wings. */
    public static final String CHILI_SAVED_TAG = "narutoaddon:akimichiChiliSaved";
    /** When the eater's damage boost runs out, and how much it adds while it lasts. */
    public static final String BOOST_UNTIL_TAG = "narutoaddon:akimichiBoostUntil";
    public static final String BOOST_FACTOR_TAG = "narutoaddon:akimichiBoostFactor";

    private final PillType pillType;

    public AkimichiPillItem(PillType pillType, Properties properties) {
        super(properties);
        this.pillType = pillType;
    }

    public PillType getPillType() {
        return pillType;
    }

    /**
     * A pill goes down even with the hunger bar full: it is medicine, not a meal. The food
     * properties already say {@code alwaysEat()}, but the vanilla path re-reads them through
     * {@code Player#canEat} and pack-side food hooks; starting the use here makes the pill edible at
     * full hunger by construction. The animation and the use time are fixed by this class.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    /**
     * The animation and the use time belong to the pill, not to a pack's food table. A race/diet
     * rule that hides or rewrites food properties would otherwise leave the pill with a zero use
     * time and nothing to animate, even though the swallow has already started.
     */
    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.EAT;
    }

    /** Akimichi pills are small and swallow quickly; see {@code .fast()} in {@code NarutoItems}. */
    @Override
    public int getUseDuration(ItemStack stack) {
        return 16;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        int before = stack.getCount();
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (level.isClientSide || !(entity instanceof Player player)) {
            return result;
        }

        // A diet rule may refuse the vanilla swallow halfway through: the pill is medicine, so it
        // still has to leave the hand. The normal path already shrinks the stack, hence the guard.
        if (!player.getAbilities().instabuild && result.getCount() == before) {
            result.shrink(1);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1.0F, 1.0F);
            player.gameEvent(GameEvent.EAT);
        }
        // One boost at a time: the cooldown below is the primary gate, this is belt and braces.
        long now = level.getGameTime();
        switch (pillType) {
            case SPINACH -> {
                grantBoost(player, now + SPINACH_STRENGTH_TICKS, SPINACH_BOOST);
                player.getPersistentData().putLong(SPINACH_NAUSEA_AT_TAG, now + SPINACH_STRENGTH_TICKS);
            }
            case CURRY -> {
                grantBoost(player, now + CURRY_STRENGTH_TICKS, CURRY_BOOST);
                player.setHealth(player.getHealth() * 0.5f);
            }
            case CHILI -> {
                grantBoost(player, now + CHILI_DURATION_TICKS, CHILI_BOOST);
                grantFlight(player, now);
            }
        }
        player.getCooldowns().addCooldown(this, COOLDOWN_TICKS);
        return result;
    }

    /**
     * Lends the eater the pill's edge for its window.
     *
     * <p>One boost is held at a time, and a weaker pill never takes the edge off a stronger one that
     * is still running: eating spinach on top of chili is wasted, while chili over spinach replaces
     * the window outright. The two fields are never mixed, or a short strong pill followed by a long
     * weak one would quietly turn into a long strong one.</p>
     */
    private static void grantBoost(Player player, long until, float factor) {
        CompoundTag data = player.getPersistentData();
        long currentUntil = data.getLong(BOOST_UNTIL_TAG);
        float currentFactor = data.getFloat(BOOST_FACTOR_TAG);
        if (currentUntil > player.level().getGameTime() && currentFactor >= factor) {
            return;
        }
        data.putLong(BOOST_UNTIL_TAG, until);
        data.putFloat(BOOST_FACTOR_TAG, factor);
    }

    /** Lends the player wings for the chili window through the shared flight ledger. */
    private static void grantFlight(Player player, long now) {
        CompoundTag data = player.getPersistentData();
        ModeFlight.lendFlying(player, "akimichi_chili", player.getAbilities().getFlyingSpeed());
        data.putLong(CHILI_UNTIL_TAG, now + CHILI_DURATION_TICKS);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        String key = switch (pillType) {
            case SPINACH -> "item.narutoaddon.spinach_pill.tooltip";
            case CURRY -> "item.narutoaddon.curry_pill.tooltip";
            case CHILI -> "item.narutoaddon.chili_pill.tooltip";
        };
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
    }
}
