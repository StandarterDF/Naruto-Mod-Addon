package com.sekwah.narutoaddon.abilities.jutsus;

import com.mojang.datafixers.util.Pair;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/**
 * Eats for the ninja: a hold digests the food in the pack into a reserve, a tap switches the feeding
 * stance on and off.
 *
 * <p>Holding does not feed anybody - it slowly breaks the food down, one item at a time, and keeps
 * the result as a plain number in the caster's data. Mastery shortens the time each item takes. A
 * tap puts the technique into the stance set (the one the jutsu menu and the tick loop already know
 * about) and from then on the reserve is spent a little at a time to hold the hunger and saturation
 * bars at the top. Another tap, or an empty reserve, switches it off again.</p>
 *
 * <p>Nothing here creates food out of chakra: the food in the pack is the price, and the hold is the
 * work. Only real meals are digested - pills and other always-eatable consumables are left alone,
 * and so is anything that would poison its eater. Restoring saturation costs more of the reserve
 * than restoring hunger, because saturation is the half of the bar that keeps the body going on its
 * own.</p>
 */
public class ChakraFeedingAbility extends Ability implements Ability.Channeled, Ability.HandleEnded {

    /** V C. */
    public static final long COMBO = 31L;

    public static final ResourceLocation ID = new ResourceLocation("narutomod", "chakra_feeding");

    /** Ticks one item takes to digest without any mastery. */
    private static final int ABSORB_INTERVAL = 40;

    /** Ticks one item takes at full mastery, so a mastered ninja empties a pack four times as fast. */
    private static final int MIN_ABSORB_INTERVAL = 10;

    /** Ticks between the last absorbed item and the next, kept on the player because mastery shortens it. */
    private static final String ABSORB_TIMER_TAG = "narutomod:feed_absorb_timer";

    /** Ticks between two feeding steps while the stance runs. */
    private static final int FEED_INTERVAL = 5;

    /** Ticks since the last feeding step, kept on the player so the rhythm survives a relog. */
    private static final String FEED_TIMER_TAG = "narutomod:feed_timer";

    /** The top of the hunger and saturation bars, in their own units. */
    private static final int FULL_FOOD_LEVEL = 20;

    private static final float FULL_SATURATION = 20.0f;

    /** Reserve points burnt for one point of hunger. */
    private static final float HUNGER_COST = 1.0f;

    /** Reserve points burnt for one point of saturation: the costlier half of a meal. */
    private static final float SATURATION_COST = 2.0f;

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    /** A tap is a real cast here: it is what switches the feeding stance, so it must not need the hold. */
    @Override
    public boolean canActivateBelowMinCharge() {
        return true;
    }

    /** The reserve number is the only feedback this technique needs, not the generic channel messages. */
    @Override
    public boolean hideChannelMessages() {
        return true;
    }

    /**
     * The technique is a stance in everything but {@link ActivationType}: holding the combo digests
     * food, a tap flips the feeding on or off, which the framework can only spell as CHANNELED. The
     * half that stays on belongs in the jutsu menu like any other stance, and the menu's left click
     * sends the tap that flips it.
     */
    @Override
    public boolean isMenuControllable() {
        return true;
    }

    /**
     * Any hold is free to start - the price is the food it digests - and so is switching the stance
     * off. Switching it on with an empty reserve has nothing to spend and is refused with the reason
     * on the action bar.
     */
    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (chargeAmount == -1 && !ToggleState.isActive(ninjaData, ID) && ninjaData.getFoodReserve() <= 0.0f) {
            player.displayClientMessage(Component.translatable("jutsu.chakra_feeding.empty")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    /** Digests one useful item at a time while the hold lasts. */
    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (player.level().isClientSide) {
            return;
        }
        // Mastery is paid for the time the technique is held, not for the tap that switches it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        CompoundTag data = player.getPersistentData();
        if (ticksChanneled == 0) {
            // A fresh hold always waits a full interval for its first item, and says what the pack
            // currently holds so the technique does not feel silent for the first two seconds.
            data.putInt(ABSORB_TIMER_TAG, 0);
            if (findFood(player).isEmpty()) {
                player.displayClientMessage(Component.translatable("jutsu.chakra_feeding.nofood")
                        .withStyle(ChatFormatting.GRAY), true);
            } else {
                this.showReserve(player, ninjaData);
            }
        }

        int interval = (int) (ABSORB_INTERVAL - MIN_ABSORB_INTERVAL * Mastery.level(ninjaData, this));
        int timer = data.getInt(ABSORB_TIMER_TAG) + 1;
        if (timer < interval) {
            data.putInt(ABSORB_TIMER_TAG, timer);
            return;
        }
        data.putInt(ABSORB_TIMER_TAG, 0);

        ItemStack meal = findFood(player);
        if (!meal.isEmpty()) {
            this.absorb(player, ninjaData, meal);
        }
    }

    /**
     * A tap arrives here as {@code ticksActive == -1} and switches the feeding stance. The stance
     * itself is ticked by the stance loop through the two-argument form, which arrives as
     * {@code ticksActive == 0}; a hold that simply ends only leaves the reserve where it is.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (ticksActive < 0) {
            this.toggleStance(player, ninjaData);
            return;
        }
        if (ticksActive == 0 && ToggleState.isActive(ninjaData, ID)) {
            this.feed(player, ninjaData);
        }
    }

    /** A tap is not a cast worth mastery; the hold already earned it tick by tick. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /** Switches the stance on or off. An empty reserve can never be switched on. */
    private void toggleStance(Player player, INinjaData ninjaData) {
        if (ToggleState.isActive(ninjaData, ID)) {
            ToggleState.deactivate(player, ninjaData, this);
            player.displayClientMessage(Component.translatable("jutsu.chakra_feeding.off")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (ninjaData.getFoodReserve() <= 0.0f) {
            player.displayClientMessage(Component.translatable("jutsu.chakra_feeding.empty")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        // The toggle set is keyed by the registry id, not by the class constant.
        com.sekwah.narutoaddon.abilities.Ability self = com.sekwah.narutoaddon.abilities.NarutoAbilities.CHAKRA_FEEDING.get();
        ResourceLocation key = self == null ? null
                : com.sekwah.narutoaddon.abilities.NarutoAbilities.idOf(self);
        if (key != null) {
            ninjaData.getToggleAbilityData().addAbility(key);
        }
        player.getPersistentData().putInt(FEED_TIMER_TAG, 0);
        this.showReserve(player, ninjaData);
    }

    /** Turns the stance off by itself once there is nothing left to spend. */
    private void stopDepleted(Player player, INinjaData ninjaData) {
        ToggleState.deactivate(player, ninjaData, this);
        player.displayClientMessage(Component.translatable("jutsu.chakra_feeding.depleted")
                .withStyle(ChatFormatting.RED), true);
    }

    /** One feeding step: a little hunger, a little saturation, paid out of the reserve. */
    private void feed(Player player, INinjaData ninjaData) {
        float reserve = ninjaData.getFoodReserve();
        if (reserve <= 0.0f) {
            // Nothing to spend: end it quietly. The line about running dry was already sent when the
            // last bite went down (and an old toggle entry from a previous save must not announce
            // itself on login).
            ToggleState.deactivate(player, ninjaData, this);
            return;
        }

        CompoundTag data = player.getPersistentData();
        int timer = data.getInt(FEED_TIMER_TAG) + 1;
        if (timer < FEED_INTERVAL) {
            data.putInt(FEED_TIMER_TAG, timer);
            return;
        }
        data.putInt(FEED_TIMER_TAG, 0);

        FoodData food = player.getFoodData();
        boolean hungry = food.getFoodLevel() < FULL_FOOD_LEVEL;
        boolean dry = food.getSaturationLevel() < Math.min(FULL_SATURATION, food.getFoodLevel());
        boolean restored = false;

        if (hungry && reserve >= HUNGER_COST) {
            // Hunger is a whole number, so it goes a point at a time.
            food.setFoodLevel(food.getFoodLevel() + 1);
            reserve -= HUNGER_COST;
            restored = true;
        }
        // Saturation never sits above the hunger bar, exactly like a real meal. Its last sliver
        // still spends whatever is left in the reserve instead of stranding a fraction of a point.
        float cap = Math.min(FULL_SATURATION, food.getFoodLevel());
        float missingSaturation = cap - food.getSaturationLevel();
        if (missingSaturation > 0.0f && reserve > 0.0f) {
            float added = Math.min(missingSaturation, reserve / SATURATION_COST);
            food.setSaturation(food.getSaturationLevel() + added);
            reserve -= added * SATURATION_COST;
            restored = true;
        }

        ninjaData.setFoodReserve(Math.max(0.0f, reserve));
        if (reserve <= 0.0f || (!restored && (hungry || dry))) {
            // Either the last bite just went down, or what is left cannot buy even one point.
            this.stopDepleted(player, ninjaData);
        }
    }

    /** The stance holds no timer of its own, so there is nothing to clear. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        player.getPersistentData().remove(FEED_TIMER_TAG);
    }

    /**
     * The first useful meal in the pack, the hotbar before the rest, so the item that actually
     * disappears is the one the caster can see. Pills are consumables rather than food, and a dish
     * that would poison its eater is not worth digesting when there is anything else.
     */
    private static ItemStack findFood(Player player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || !stack.isEdible()) {
                continue;
            }
            FoodProperties properties = stack.getFoodProperties(player);
            if (properties == null || properties.getNutrition() <= 0 || properties.canAlwaysEat()) {
                continue;
            }
            if (isHarmful(properties)) {
                continue;
            }
            return stack;
        }
        return ItemStack.EMPTY;
    }

    /** A dish that would leave an effect the body does not want. */
    private static boolean isHarmful(FoodProperties properties) {
        for (Pair<MobEffectInstance, Float> pair : properties.getEffects()) {
            MobEffectInstance effect = pair.getFirst();
            if (effect != null && !effect.getEffect().isBeneficial()) {
                return true;
            }
        }
        return false;
    }

    /** Breaks the item down and adds what it is worth to the reserve. The food itself is the price. */
    private void absorb(Player player, INinjaData ninjaData, ItemStack meal) {
        FoodProperties properties = meal.getFoodProperties(player);
        if (properties == null) {
            return;
        }
        double value = properties.getNutrition() * (1.0d + properties.getSaturationModifier() * 2.0d);
        meal.shrink(1);
        ninjaData.setFoodReserve(ninjaData.getFoodReserve() + (float) value);
        this.showReserve(player, ninjaData);
    }

    /** How much food is in the reserve right now, not how much the last item was worth. */
    private void showReserve(Player player, INinjaData ninjaData) {
        player.displayClientMessage(Component.translatable("jutsu.chakra_feeding.reserve",
                Mth.floor(ninjaData.getFoodReserve())).withStyle(ChatFormatting.GREEN), true);
    }
}
