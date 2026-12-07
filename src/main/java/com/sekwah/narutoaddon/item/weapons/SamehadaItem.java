package com.sekwah.narutoaddon.item.weapons;

import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.ComboSwordItem;
import com.sekwah.narutoaddon.util.SuppressedEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Samehada, the living blade: it eats chakra and it remembers being fed.
 *
 * <p>Whatever it cuts loses chakra, and the bigger the thing is the more there is to take - a
 * chicken barely moistens the blade, an armoured beast fills the sword's own pool in a few bites.
 * A victim that has no pool of its own (anything but a caster) simply has the chakra pulled out of
 * its flesh, which is why the amount follows its maximum health rather than anything it carries.</p>
 *
 * <p>Everything the blade takes is kept in the blade itself, up to {@code effectiveMax} - a ceiling
 * that grows as the blade learns to feed - and that store is weight: the fuller it is, the harder
 * the sword hits, up to {@code damageCap}. A bite that would overfill the blade is poured straight
 * back to the wielder instead of being lost. The store can instead be spent on the blade's cloak -
 * a shroud of its own chakra that refills the wielder's chakra and nature energy while it lasts,
 * bought at {@link #CLOAK_CHAKRA_PER_SECOND} of the blade's store a second. The cloak is toggled
 * with sneak + right-click, because plain right-click still raises the guard, and while it is up the
 * store gives no damage at all: the same chakra cannot be both worn and swung. Leaving the cloak -
 * by hand or by running dry - locks the blade's cloak out for five minutes.</p>
 *
 * <p>Against any creature the blade is generous instead: it feeds its caster, and a peaceful one
 * feeds it more often than a hostile one. The roll gets easier the more the caster has let the blade
 * eat, but that progress is deliberately slow - the taste for it is mastered at half the pace of any
 * technique. Once mastered the meal no longer just fills the stomach, it settles it too. While the
 * cloak is up the shroud feeds its wearer on a fixed beat as well, so a long fight does not starve
 * the body that is visibly drinking chakra.</p>
 *
 * <p>The feed amount never grows: mastery makes the blade offer it more often and stretches both
 * of its ceilings. Death can take that mastery back, and a ceiling lower than the store does not
 * erase the chakra already in the blade - an overfilled blade simply trickles the excess back to
 * its wielder until the two agree again.</p>
 */
public class SamehadaItem extends ComboSwordItem {

    /** Where the blade's own feeding mastery is filed. Not a technique, hence its own id. */
    public static final ResourceLocation FEEDING_MASTERY =
            new ResourceLocation("narutoaddon", "samehada_feeding");

    /** Skill-tree key that gates the cloak; the blade's guard and its chakra drain stay free. */
    public static final String ART_UNLOCK = "mechanic:samehada_art";

    /** NBT key holding the chakra this blade has devoured, the source of its damage growth. */
    public static final String CHAKRA_EATEN_TAG = "narutomod:chakra_eaten";

    /** NBT key marking the blade's cloak as up. Synced with the stack, as the tooltip reads it. */
    public static final String CLOAK_TAG = "narutomod:samehada_cloak";

    /**
     * How much chakra the blade can hold. It is both the ceiling of its damage store and the fuel
     * the cloak burns; a full sword therefore gives either the hardest hit or fifty seconds of
     * cloak, never both.
     */
    public static final float MAX_CHAKRA_EATEN = 2500.0f;

    /** Damage the blade earns from devouring chakra, at the ceiling. */
    public static final float MAX_CHAKRA_DAMAGE_BONUS = 15.0f;

    /**
     * How much a feeding level stretches both ceilings: a blade that has never fed a caster holds
     * {@link #MAX_CHAKRA_EATEN}, one that has fully learned the taste holds half again as much.
     */
    private static final float FEEDING_CAP_BONUS = 0.5f;

    /** Chakra the blade draws out of a victim at the very least and at the very most per hit. */
    private static final float MIN_CHAKRA_BITE = 25.0f;
    private static final float MAX_CHAKRA_BITE = 100.0f;

    /** Chakra drawn out of a victim per point of its maximum health, on top of the minimum bite. */
    private static final float CHAKRA_PER_HEALTH = 0.15f;

    /** Share of the bite the wielder gets to keep; the rest stays in the blade. */
    private static final float OWNER_BITE_SHARE = 0.3f;

    /**
     * What the cloak burns while the wearer is on land, and what it burns under water. The blade is
     * at home in water: submerged it draws on the same stolen chakra at half the rate, which makes
     * the water effects it lends into a real part of the mode rather than decoration.
     */
    public static final float CLOAK_CHAKRA_PER_SECOND = 50.0f;
    public static final float CLOAK_CHAKRA_PER_SECOND_UNDERWATER = 25.0f;
    public static final float CLOAK_SENIN_REGEN_PER_TICK = 1.0f;

    /** How long the blade refuses to raise its cloak again after it has been dropped. */
    public static final int CLOAK_LOCKOUT_TICKS = 20 * 60 * 5;

    /** Player tag holding the game time the cloak lockout runs out. */
    public static final String CLOAK_LOCK_TAG = "narutomod:samehada_cloak_lock";

    /**
     * What the cloak does to the body. The fusion with Samehada is what this models: a frame held
     * together by stolen chakra and at home in water, so it lends strength and speed, knits wounds
     * shut and lets the wearer breathe and swim. Five effects, no more - the aura shell is the
     * look, and the particles stay off; the icons are left visible so the wearer can actually see
     * the mode is doing something.
     *
     * <p>Each application is twenty seconds long and is refreshed while the cloak is up, then
     * handed back when it drops. Whatever the wearer was already under - a potion, another mode -
     * is remembered and restored with the time it had left instead of being stripped. Short
     * applications are not an option: an effect with a few seconds left flickers on the client
     * (night vision is the worst offender), so the timer has to stay well clear of the last ten
     * seconds at all times.</p>
     */
    private static final int EFFECT_TICKS = 20 * 20;
    private static final int EFFECT_INTERVAL = 10;

    /** Where the cloak's effects are claimed, so dropping it can hand the slots back. */
    private static final String EFFECT_SOURCE = "samehada_cloak";
    private static final MobEffect[] CLOAK_EFFECTS = {
            MobEffects.DAMAGE_BOOST, MobEffects.MOVEMENT_SPEED, MobEffects.REGENERATION,
            MobEffects.WATER_BREATHING, MobEffects.DOLPHINS_GRACE
    };

    /** Chance of a peaceful hit feeding the caster before any mastery at all. */
    private static final float FEED_CHANCE_BASE = 0.2f;

    /**
     * How much of the peaceful chance a hostile victim still gives. The blade prefers a calm meal,
     * but it will take a bite out of whatever it cuts: without this, a caster who never farms
     * animals could never feed the blade at all.
     */
    public static final float HOSTILE_FEED_SHARE = 0.35f;

    /** Hunger points one feed restores; mastery only changes how often this lands. */
    private static final int FEED_HUNGER = 2;

    /** Saturation modifier of one feed, the same units vanilla food uses. */
    private static final float FEED_SATURATION = 0.6f;

    /**
     * How often the raised cloak feeds its wearer, in ticks. The shroud is already drinking from
     * the blade's store, so it also settles the stomach: one Saturation meal every five seconds.
     * Vanilla's Saturation effect is instantaneous, so one application is one point of hunger and
     * two points of saturation.
     */
    private static final int CLOAK_FEED_INTERVAL = 100;

    /** Feeding is mastered at half speed, so a proc is worth half a cast. */
    private static final float FEED_CREDIT = 0.5f;

    /** Level from which a feed also fills the saturation bar, not just the hunger bar. */
    private static final float FULL_MASTERY = 0.95f;

    public SamehadaItem(Tier tier, int attackDamage, float attackSpeed, Properties properties,
                        float damagePerStep, int maxCombo, int comboWindow) {
        super(tier, attackDamage, attackSpeed, properties, damagePerStep, maxCombo, comboWindow,
                0.0f, 2);
    }

    /** Chakra this victim gives up to one hit of the blade. */
    public float chakraBite(LivingEntity victim) {
        return Math.min(MAX_CHAKRA_BITE,
                MIN_CHAKRA_BITE + victim.getMaxHealth() * CHAKRA_PER_HEALTH);
    }

    /** How much of a bite the wielder keeps for themselves. */
    public static float ownerShare(float stolen) {
        return Math.max(0.0f, stolen) * OWNER_BITE_SHARE;
    }

    /**
     * The single source of truth for the feeding stretch of both ceilings. A null data means there
     * is no caster at hand (a tooltip, or a raw NBT read): the ceiling is then the largest one any
     * caster could reach, so a death-decayed feeding level can never silently erase chakra that is
     * already in the blade.
     */
    private static float capacityFactor(INinjaData data) {
        float level = data == null ? 1.0f : Mastery.level(data, FEEDING_MASTERY);
        return 1.0f + FEEDING_CAP_BONUS * Math.max(0.0f, level);
    }

    /** How much chakra this blade can hold at this caster's feeding level. */
    public static float effectiveMax(INinjaData data) {
        return MAX_CHAKRA_EATEN * capacityFactor(data);
    }

    /** Damage the blade's full store earns at this caster's feeding level. */
    public static float damageCap(INinjaData data) {
        return MAX_CHAKRA_DAMAGE_BONUS * capacityFactor(data);
    }

    /** @return how much chakra this blade has devoured, overfill from a death decay included. */
    public static double getChakraEaten(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        double stored = tag == null ? 0.0d : tag.getDouble(CHAKRA_EATEN_TAG);
        return Math.min(effectiveMax(null), Math.max(0.0d, stored));
    }

    /**
     * Fills the blade up to this caster's ceiling. A death can lower that ceiling below what the
     * blade already holds; in that case nothing fits and the whole bite is returned for the caller
     * to hand to the owner, while the full blade bleeds the overfill away on its own.
     *
     * @return chakra that did not fit and must be given back to the owner
     */
    public static double addChakraEaten(ItemStack stack, double amount, INinjaData data) {
        if (amount <= 0.0d) {
            return 0.0d;
        }
        double current = getChakraEaten(stack);
        double room = Math.max(0.0d, (double) effectiveMax(data) - current);
        double accepted = Math.min(amount, room);
        setChakraEaten(stack, current + accepted);
        return amount - accepted;
    }

    /** Spends chakra out of the blade, never below nothing nor past the largest possible ceiling. */
    public static void setChakraEaten(ItemStack stack, double amount) {
        stack.getOrCreateTag().putDouble(CHAKRA_EATEN_TAG,
                Math.min(effectiveMax(null), Math.max(0.0d, amount)));
    }

    /**
     * Damage the blade earns from everything it has devoured. The weight of the store is only felt
     * while the blade is not wearing it: a cloak spends the same chakra on its shroud, not on its
     * edge.
     */
    public static float getChakraDamageBonus(ItemStack stack, INinjaData data) {
        if (isCloakActive(stack)) {
            return 0.0f;
        }
        double ratio = Math.min(1.0d, getChakraEaten(stack) / effectiveMax(data));
        return (float) (damageCap(data) * ratio);
    }

    /** @return whether the blade's cloak is up. */
    public static boolean isCloakActive(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(CLOAK_TAG);
    }

    /** @return seconds before the blade may raise its cloak again, or zero when it is ready. */
    public static int cloakLockoutSeconds(Player player) {
        long remaining = player.getPersistentData().getLong(CLOAK_LOCK_TAG)
                - player.level().getGameTime();
        return remaining <= 0L ? 0 : (int) Math.ceil(remaining / 20.0d);
    }

    /**
     * Sneak + right-click: raises the cloak, or drops it if it is already up. The cloak is paid for
     * out of the blade's own store only, so it can be raised at any moment the sword has anything
     * left in it and the five-minute lockout has run out.
     */
    public static void toggleCloak(Player player, ItemStack stack) {
        if (player.level().isClientSide) {
            return;
        }
        if (isCloakActive(stack)) {
            endCloak(player, stack);
            player.displayClientMessage(Component.translatable("narutoaddon.samehada.cloak.off")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        int lockout = cloakLockoutSeconds(player);
        if (lockout > 0) {
            player.displayClientMessage(Component.translatable("narutoaddon.samehada.cloak.locked",
                    lockout).withStyle(ChatFormatting.RED), true);
            return;
        }
        if (getChakraEaten(stack) <= 0.0d) {
            player.displayClientMessage(Component.translatable("narutoaddon.samehada.cloak.empty")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        stack.getOrCreateTag().putBoolean(CLOAK_TAG, true);
        player.displayClientMessage(Component.translatable("narutoaddon.samehada.cloak.on")
                .withStyle(ChatFormatting.AQUA), true);
        applyEffects(player);
        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 0.9f, 0.7f);
        }
    }

    /**
     * Drops the cloak and starts its five-minute lockout. Called by the toggle, by the store
     * running dry and by sheathing the blade.
     */
    public static void endCloak(Player player, ItemStack stack) {
        if (!isCloakActive(stack)) {
            return;
        }
        stack.getOrCreateTag().putBoolean(CLOAK_TAG, false);
        clearEffects(player);
        player.getPersistentData().putLong(CLOAK_LOCK_TAG,
                player.level().getGameTime() + CLOAK_LOCKOUT_TICKS);
        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.CONDUIT_DEACTIVATE, SoundSource.PLAYERS, 0.8f, 0.8f);
        }
    }

    /**
     * The blade's own tick. With the cloak up it burns a fixed amount of store every tick and pours
     * into the wielder only what their chakra bar can take - the rest is simply burned, so a full
     * bar never cuts the cloak short. Without the cloak a full blade hands its excess back the same
     * way, spending only what actually reached the wielder.
     */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        if (level.isClientSide || !(entity instanceof Player player) || !player.isAlive()) {
            return;
        }
        if (!selected || player.getMainHandItem() != stack) {
            // Sheathing the blade always takes the cloak down, but leaves a full blade's store be.
            if (isCloakActive(stack)) {
                endCloak(player, stack);
            }
            return;
        }
        if (isCloakActive(stack)) {
            tickCloak(stack, player);
        } else {
            tickFullBlade(stack, player);
        }
    }

    /** Burns the cloak's fixed upkeep from the sword; only the part that fits is poured into the wearer. */
    private static void tickCloak(ItemStack stack, Player player) {
        double stored = getChakraEaten(stack);
        float perTick = cloakPerTick(player);
        if (stored <= perTick) {
            setChakraEaten(stack, 0.0d);
            endCloak(player, stack);
            player.displayClientMessage(Component.translatable("narutoaddon.samehada.cloak.dry")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        setChakraEaten(stack, stored - perTick);

        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            // The shroud gathers chakra for its wearer whether or not the ninja stance is up, and
            // nature energy goes straight into the tank: the sword pays, the caster only wears it.
            transfer(data, perTick);
            data.addSeninMana(CLOAK_SENIN_REGEN_PER_TICK);
        });

        if (player.tickCount % EFFECT_INTERVAL == 0) {
            applyEffects(player);
        }
        // The raised shroud feeds the one wearing it: a Saturation meal every five seconds, so a
        // long fight does not starve a body that is visibly drinking chakra from a living blade.
        if (player.tickCount % CLOAK_FEED_INTERVAL == 0) {
            player.addEffect(new MobEffectInstance(MobEffects.SATURATION, 1, 0, false, false, true));
        }
    }

    /** A full blade without the cloak trickles its excess back to its wielder. */
    private static void tickFullBlade(ItemStack stack, Player player) {
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            double stored = getChakraEaten(stack);
            if (stored < effectiveMax(data)) {
                return;
            }
            double given = transfer(data, cloakPerTick(player));
            if (given > 0.0d) {
                // Only chakra that actually entered the bar is spent, so a full bar costs nothing.
                setChakraEaten(stack, stored - given);
            }
        });
    }

    /** Pours at most {@code wanted} into the caster's chakra bar and returns what actually got in. */
    private static double transfer(INinjaData data, double wanted) {
        float room = Math.max(0.0f, data.getMaxChakra() - data.getChakra());
        double given = Math.min(wanted, room);
        if (given > 0.0d) {
            data.addChakra((float) given);
        }
        return given;
    }

    /** Fixed cloak upkeep: the blade burns this much of its store every tick, land or water. */
    private static float cloakPerTick(Player player) {
        return (player.isUnderWater()
                ? CLOAK_CHAKRA_PER_SECOND_UNDERWATER
                : CLOAK_CHAKRA_PER_SECOND) / 20.0f;
    }

    /** Keeps the fusion's effects on the wielder while the cloak is up. Particles stay off. */
    private static void applyEffects(Player player) {
        for (MobEffect effect : CLOAK_EFFECTS) {
            SuppressedEffects.apply(player, EFFECT_SOURCE, cloakEffect(effect));
        }
    }

    /** One application of a cloak effect, built fresh so each claim holds its own instance. */
    private static MobEffectInstance cloakEffect(MobEffect effect) {
        return new MobEffectInstance(effect, EFFECT_TICKS, 0, false, false, true);
    }

    /**
     * Takes the cloak's own effects off again and restores whatever they covered, so dropping the
     * cloak leaves the wearer under exactly the potions and modes they had before it went up.
     */
    private static void clearEffects(Player player) {
        for (MobEffect effect : CLOAK_EFFECTS) {
            SuppressedEffects.release(player, EFFECT_SOURCE, cloakEffect(effect));
        }
    }

    /** How far the caster has come in getting the blade to feed them, from nothing to nearly one. */
    public float feedingLevel(INinjaData data) {
        return Mastery.level(data, FEEDING_MASTERY);
    }

    /** Chance of a peaceful hit feeding the caster at this level of mastery. */
    public float feedChance(float level) {
        return FEED_CHANCE_BASE + (1.0f - FEED_CHANCE_BASE) * level;
    }

    /**
     * Rolls the blade's appetite against a peaceful kill and, on a hit, feeds the caster.
     *
     * @return true if the caster was actually fed
     */
    public boolean feedCaster(Player caster, INinjaData data) {
        float level = feedingLevel(data);
        return feedCaster(caster, data, feedChance(level));
    }

    /**
     * The same roll with the chance chosen by the caller, so a hostile victim can keep a share of
     * the peaceful appetite instead of being refused outright.
     */
    public boolean feedCaster(Player caster, INinjaData data, float chance) {
        if (caster.getRandom().nextFloat() >= chance) {
            return false;
        }
        float level = feedingLevel(data);
        FoodData food = caster.getFoodData();
        food.eat(FEED_HUNGER, FEED_SATURATION);
        if (level >= FULL_MASTERY) {
            // Fully settled: the blade fills the saturation bar to whatever the stomach now holds.
            food.setSaturation(food.getFoodLevel());
        }
        Mastery.recordCredit(caster, data, FEEDING_MASTERY, FEED_CREDIT);
        return true;
    }

    /**
     * Whether the creature counts as peaceful for the blade: a beast or a villager, not something
     * that came to kill the caster. The caster's own pets are excluded by the caller.
     */
    public static boolean isPeaceful(LivingEntity victim) {
        return victim instanceof Animal
                || victim instanceof WaterAnimal
                || victim instanceof AmbientCreature
                || victim instanceof AbstractVillager;
    }

    /**
     * Sneak + right-click raises the cloak; plain right-click is left to the blade's guard.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand == InteractionHand.MAIN_HAND && player.isShiftKeyDown()) {
            if (!ComboSwordItem.hasArtUnlock(player, stack, ART_UNLOCK)) {
                return InteractionResultHolder.fail(stack);
            }
            toggleCloak(player, stack);
            return InteractionResultHolder.success(stack);
        }
        return super.use(level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.samehada.drain")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.samehada.feed")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.samehada.bite")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.samehada.leech")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.samehada.devoured",
                Component.literal(String.valueOf(Math.round(getChakraEaten(stack)))).withStyle(ChatFormatting.GOLD),
                Component.literal(String.valueOf((long) MAX_CHAKRA_EATEN)).withStyle(ChatFormatting.GOLD),
                Component.literal(String.valueOf(Math.round(effectiveMax(null)))).withStyle(ChatFormatting.GOLD),
                Component.literal(String.valueOf(Math.round(getChakraDamageBonus(stack, null) * 10.0f) / 10.0f))
                        .withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.samehada.surge")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.samehada.cloak",
                Math.round(CLOAK_CHAKRA_PER_SECOND),
                Math.round(CLOAK_CHAKRA_PER_SECOND_UNDERWATER))
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("item.narutoaddon.samehada.cloak_effects")
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("item.narutoaddon.samehada.cloak_rules",
                CLOAK_LOCKOUT_TICKS / 20 / 60)
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable(isCloakActive(stack)
                        ? "item.narutoaddon.samehada.cloak_active"
                        : "item.narutoaddon.samehada.cloak_idle")
                .withStyle(isCloakActive(stack) ? ChatFormatting.AQUA : ChatFormatting.DARK_GRAY));
    }
}
