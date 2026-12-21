package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Suggestion: a look that quietly takes the caster out of a creature's mind.
 *
 * <p>An open Sharingan can plant one small thought in a mind that is already fixed on the caster -
 * <em>this one is not here</em> - and the creature drops what it was doing. It does not become a
 * friend and it is not held still: it simply forgets the caster for eight seconds, and up to twelve
 * at full mastery, and the fight it
 * was in has to be started again from the beginning. A creature too strong to have a mind worth
 * bending, measured by a body that can take a hundred points of punishment, shrugs it off.</p>
 *
 * <p>The window is for walking away or for setting up the next technique, and it closes the moment
 * the caster spoils it by attacking: the mark left here is what the caster's own blows clear. On a
 * trader the same whisper buys a better price instead: the caster is left under a long
 * hero-of-the-village bargain while the creature's mind is untouched.</p>
 */
public class SuggestionAbility extends Ability implements Ability.Cooldown {

    /** A suggestion is said, not shouted: it carries about as far as a conversation. */
    @Override
    public int noiseRadius() {
        return 6;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "suggestion");

    /** Game time at which the creature starts seeing the caster again. Read by the upkeep hook. */
    public static final String UNTIL_TAG = "narutomod:suggestion_until";

    /** UUID string of the ninja the creature has been made to forget. */
    public static final String SOURCE_TAG = "narutomod:suggestion_source";

    /** How far down the look ray the suggestion can be laid. Walls stop it, as they stop every eye. */
    private static final double RANGE = 8.0d;

    /** What it costs and how long before the eye can suggest again. */
    private static final float COST = 35.0f;
    private static final int COOLDOWN = 400;

    /** How long the creature forgets the caster - the same 8 seconds the tag stores, in ticks. */
    private static final int FORGET_TICKS = 160;

    /** How long a trader keeps the suggested price: a full minute of haggling. */
    public static final int DISCOUNT_TICKS = 20 * 60;

    /** The mark a suggested merchant carries: until when, and for whom, its prices are lower. */
    public static final String MERCHANT_UNTIL_TAG = "narutomod:suggested_price_until";
    public static final String MERCHANT_OWNER_TAG = "narutomod:suggested_price_owner";

    /**
     * How much of the asking price the suggestion takes off. The discount starts at the flat bargain
     * a fresh caster can drive and grows with mastery of the technique and of the eye behind it, up
     * to three quarters - a quarter of the asking price, never free because the offer itself clamps
     * at one item.
     */
    private static final float DISCOUNT_AT_START = 0.30f;
    private static final float DISCOUNT_AT_MASTERY = 0.75f;

    /**
     * How practised the technique must be before a trader's sold-out offers are restocked. Below
     * this the whisper only haggles a price; from this level it also clears the out-of-stock mark
     * on every exhausted offer of the merchant.
     */
    private static final float RESTOCK_AT_MASTERY = 0.50f;

    /** Mastery is filed under the addon registry ids, whatever namespace the technique constants use. */
    private static final ResourceLocation SUGGESTION_MASTERY = new ResourceLocation("narutoaddon", "suggestion");
    private static final ResourceLocation SHARINGAN_MASTERY = new ResourceLocation("narutoaddon", "sharingan");

    /**
     * Where a body stops being a mind that can be nudged. Anything that can absorb a hundred points
     * of damage is a boss as far as a suggestion is concerned; the test is the health pool rather
     * than the entity class because the mod's own bosses are ordinary subclassed mobs.
     */
    private static final float BOSS_HEALTH = 100.0f;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.sharinganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SharinganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!(Targeting.softTarget(player, RANGE, e -> e instanceof Mob) instanceof Mob mob) || !isValidTarget(mob)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.suggestion.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (isTooStrong(mob)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.suggestion.boss",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!(Targeting.softTarget(player, RANGE, e -> e instanceof Mob) instanceof Mob mob)) {
            return;
        }
        // The look was paid for a moment ago; the mob can have died or wandered out of reach since.
        if (!isValidTarget(mob) || isTooStrong(mob)) {
            return;
        }

        // A trader is not a fighter: the same whisper is spent on a better price instead of on a
        // lost target. The mark is written onto *this* merchant, and the trade menu applies it when
        // it opens (see SuggestedTradeMixin): the discount belongs to the mob that was swayed, not to
        // the caster as a village-wide hero effect, which also used to hand out gifts from every
        // villager. The test is the Merchant interface, not AbstractVillager: modded traders
        // (goblins, stoneborn, frog merchants) trade through the same MerchantMenu but are not
        // villagers.
        float factor = Mastery.durationFactor(ninjaData, this);
        if (mob instanceof Merchant merchant) {
            mob.getPersistentData().putLong(MERCHANT_UNTIL_TAG,
                    level.getGameTime() + Math.round(DISCOUNT_TICKS * factor));
            mob.getPersistentData().putString(MERCHANT_OWNER_TAG, player.getUUID().toString());
            if (Mastery.level(ninjaData, SUGGESTION_MASTERY) >= RESTOCK_AT_MASTERY) {
                // A merchant with an exhausted offer still refuses the trade even at a low price:
                // clearing the offer's uses is what turns "out of stock" back into an available row.
                for (MerchantOffer offer : merchant.getOffers()) {
                    if (offer.isOutOfStock()) {
                        offer.resetUses();
                    }
                }
            }
            player.displayClientMessage(Component.translatable("jutsu.suggestion.discount",
                    mob.getDisplayName().copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
            level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                    mob.getY() + mob.getBbHeight() + 0.2d, mob.getZ(),
                    18, 0.35d, 0.25d, 0.35d, 0.4d);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 0.9f, 0.9f);
            return;
        }

        mob.getPersistentData().putLong(UNTIL_TAG, level.getGameTime() + Math.round(FORGET_TICKS * factor));
        mob.getPersistentData().putString(SOURCE_TAG, player.getUUID().toString());

        // The creature loses the caster and everything that reminded it of the caster. Any target is
        // dropped, and so is the memory of the last body that hurt it, or the next hurt goal would
        // hand the caster straight back to it.
        mob.setTarget(null);
        mob.setLastHurtByMob(null);

        level.sendParticles(ParticleTypes.WITCH, mob.getX(),
                mob.getY() + mob.getBbHeight() + 0.3d, mob.getZ(),
                12, 0.35d, 0.25d, 0.35d, 0.01d);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    /** A suggestion needs a living mind that is still in the fight, not a corpse or an onlooker. */
    private boolean isValidTarget(Mob mob) {
        return mob.isAlive() && !mob.isSpectator() && !mob.isRemoved();
    }

    /**
     * @return whether this merchant is still under this caster's suggested price. Read by the trade
     *         menu when it opens, so the discount lands on the one mob that was swayed.
     */
    public static boolean hasSuggestedPrice(Mob merchant, Player player) {
        if (merchant == null || player == null) {
            return false;
        }
        var data = merchant.getPersistentData();
        return data.getLong(MERCHANT_UNTIL_TAG) > player.level().getGameTime()
                && player.getStringUUID().equals(data.getString(MERCHANT_OWNER_TAG));
    }

    /** The amount taken off one offer: the same share the hero-of-the-village bargain used. */
    public static int discountFor(MerchantOffer offer, INinjaData data) {
        if (offer == null) {
            return 0;
        }
        int asking = offer.getBaseCostA().getCount();
        if (asking <= 0) {
            return 0;
        }
        float share = discountShare(data);
        // At least one item off (a half-price bargain on a two-item ask), like the vanilla hero
        // price; the offer's own clamp at one item keeps a full master from ever selling for free.
        return Math.max(1, (int) Math.floor(share * asking));
    }

    /**
     * The share of the asking price the suggestion takes off right now: mastery of the technique and
     * of the Sharingan itself each pull it towards three quarters, so a fresh caster haggles a
     * little and a finished eye drives the price down to a quarter of the asking price.
     */
    public static float discountShare(INinjaData data) {
        if (data == null) {
            return DISCOUNT_AT_START;
        }
        float technique = Mastery.level(data, SUGGESTION_MASTERY);
        float eye = Mastery.level(data, SHARINGAN_MASTERY);
        float mastery = Math.min(1.0f, (technique + eye) * 0.5f);
        return DISCOUNT_AT_START + (DISCOUNT_AT_MASTERY - DISCOUNT_AT_START) * mastery;
    }

    /** @return whether the mob's body is too strong for a small thought to land. */
    private boolean isTooStrong(Mob mob) {
        return mob.getMaxHealth() >= BOSS_HEALTH;
    }
}
