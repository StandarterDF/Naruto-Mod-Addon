package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Army rations, the pill a ninja swallows when there is no time to sit down and recover.
 *
 * <p>It hands back a lump of chakra and stamina straight away, keeps the swallower moving and
 * digging quicker for half a minute and closes with a short regeneration, so it is the field answer
 * to the meditation technique: less chakra in total, but no clones to look after and nothing to wait
 * for. One pill every minute.</p>
 */
public class MilitaryPillItem extends Item {

    /** Chakra handed back the moment the pill goes down. */
    public static final float CHAKRA_RESTORED = 35.0f;

    /** Stamina handed back the moment the pill goes down. */
    public static final float STAMINA_RESTORED = 35.0f;

    /** How long the speed and haste last, in ticks. */
    private static final int RUSH_DURATION = 20 * 30;

    /** How long the regeneration lasts, in ticks. */
    private static final int HEAL_DURATION = 20 * 8;

    /** Item cooldown, in ticks. */
    private static final int COOLDOWN = 20 * 60;

    public MilitaryPillItem(Properties properties) {
        super(properties);
    }

    /**
     * The ration is swallowed even with the hunger bar full: it is a field medicine, not a meal. The
     * food properties already say {@code alwaysEat()}, but the vanilla path re-reads them through
     * {@code Player#canEat} and pack-side food hooks; starting the use here makes the pill edible at
     * full hunger by construction.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    /**
     * The animation and the use time belong to the ration, not to a pack's food table. A race/diet
     * rule that hides or rewrites food properties would otherwise leave the pill with a zero use
     * time and nothing to animate, even though the swallow has already started.
     */
    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.EAT;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 32;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        int before = stack.getCount();
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (!level.isClientSide && entity instanceof Player player) {
            // A diet rule may refuse the vanilla swallow halfway through: the ration is field
            // medicine, so it still has to leave the hand. The normal path already shrank it.
            if (!player.getAbilities().instabuild && result.getCount() == before) {
                result.shrink(1);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1.0F, 1.0F);
                player.gameEvent(GameEvent.EAT);
            }
            player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
                ninjaData.addChakra(CHAKRA_RESTORED);
                ninjaData.addStamina(STAMINA_RESTORED);
            });
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, RUSH_DURATION, 0));
            player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, RUSH_DURATION, 0));
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, HEAL_DURATION, 0));
            player.getCooldowns().addCooldown(this, COOLDOWN);
        }
        return result;
    }
}
