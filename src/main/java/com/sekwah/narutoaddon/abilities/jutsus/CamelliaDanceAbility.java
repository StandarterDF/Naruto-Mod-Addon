package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.item.weapons.BoneBladeItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The Camellia Dance: what a Kaguya does to a body that has come too close.
 *
 * <p>Their blood lets them grow bone out of their own body, and the dance is the simplest use of it -
 * a blade where there was an arm, and a cut that keeps working after the blade is gone. For ten
 * seconds before mastery, up to fifteen at full mastery, every blow the caster lands carries a little
 * more than the swing, and a quarter of it cuts straight through armour, because no plate stops a
 * shard of bone that grew inside the wound.</p>
 *
 * <p>The technique is a mark rather than a state: nothing about it runs, and the blows are
 * ordinary blows. It is the hit itself that reads {@link #UNTIL_TAG} and does the extra cutting, so
 * the ability stays a small class with no listeners, see {@code ClanTechniqueEvents}.</p>
 */
public class CamelliaDanceAbility extends Ability implements Ability.Cooldown {

    /** A blade of bone growing out of a body is heard across a courtyard. */
    @Override
    public int noiseRadius() {
        return 12;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "camellia_dance");

    /** The mark the hit hook reads: the tick the bone is drawn back in. */
    public static final String UNTIL_TAG = "narutomod:camellia_until";

    /** The bleed the dance leaves: a mark for whatever reads it, and a stand-in effect for the harm. */
    public static final String BLEED_TAG = "narutomod:bleed_until";

    /**
     * Who opened the wound. The bleed ticks damage without an attacker - that is what keeps it from
     * re-entering the cut hook that applied it - so the owner has to be written down here for the
     * kill to still count as theirs.
     */
    public static final String BLEED_BY_TAG = "narutomod:bleed_by";

    /**
     * What a landed blow carries on top of the swing, and how much of the whole cuts past armour.
     * The bonus grows with mastery of the dance itself: a fresh cut is a shard, a mastered one is a
     * wound that goes through the body.
     */
    public static final float BONUS_DAMAGE = 2.0f;
    public static final float MASTERED_BONUS = 2.0f;
    public static final float ARMOUR_BYPASS = 0.25f;

    /** @return the extra cut of this caster, from the plain bonus to double it at full mastery. */
    public static float bonusDamage(INinjaData ninjaData) {
        return BONUS_DAMAGE + MASTERED_BONUS * Mastery.level(ninjaData, ID);
    }

    /** How long a cut keeps bleeding before mastery, in ticks. */
    public static final int BLEED_TICKS = 60;

    /** @return the bleed duration for this caster, from sixty to ninety ticks at full mastery. */
    public static int bleedTicks(INinjaData ninjaData) {
        return Mastery.scaledTicks(ninjaData, ID, BLEED_TICKS);
    }

    /** Ten seconds with the blade out before mastery. */
    private static final int DURATION = 200;

    private static final float COST = 20.0f;
    private static final int COOLDOWN = 300;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** How much bone dust is scattered when the blade comes out. */
    private static final int DRAW_PARTICLES = 18;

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
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        player.getPersistentData().putLong(UNTIL_TAG,
                level.getGameTime() + Mastery.scaledTicks(ninjaData, this, DURATION));
        growBlade(player, ninjaData);

        Vec3 hand = JutsuEffects.handPosition(player);
        level.sendParticles(ParticleTypes.CRIT, hand.x, hand.y, hand.z,
                DRAW_PARTICLES, 0.25d, 0.25d, 0.25d, 0.05d);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 0.8f, 1.4f);
    }

    /**
     * Grows the bone blade. A blade already in hand has its strikes renewed to what the caster's
     * mastery is worth rather than a second one being stacked on top. Otherwise the blade is put
     * into the inventory, or straight into an empty main hand so the dance can be used at once; a
     * weapon already held is never taken away, and a full inventory only means the blade is dropped
     * at the caster's feet. A stack of diamonds stays a stack of diamonds.
     */
    private static void growBlade(Player player, INinjaData ninjaData) {
        float mastery = Mastery.level(ninjaData, ID);
        ItemStack held = player.getMainHandItem();
        if (held.getItem() instanceof BoneBladeItem) {
            BoneBladeItem.renew(held, mastery);
            return;
        }
        ItemStack blade = BoneBladeItem.create(mastery);
        if (held.isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, blade);
            return;
        }
        if (!player.getInventory().add(blade)) {
            player.drop(blade, false);
        }
    }
}
