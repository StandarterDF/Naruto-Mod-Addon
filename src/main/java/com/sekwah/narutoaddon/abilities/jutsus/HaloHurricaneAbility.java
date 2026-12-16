package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.item.HaloHurricaneShurikenItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Scorch Release: Halo Hurricane Jet Black Arrow Style Zero.
 *
 * <p>The wind disc of the Rasenshuriken and the black flame of Amaterasu forced into one weapon: a
 * shuriken of black fire that can be carried as a blade and thrown as a disc. The technique itself
 * does not fly anywhere - it forges the weapon into the caster's hand, and the weapon is what fights
 * until its uses are spent.</p>
 *
 * <p>It has no combo of its own. The technique is reached by tapping the Rasenshuriken combo: a hold
 * of that combo still throws the ordinary disc, while a short tap forges this one. That keeps the
 * board unchanged and makes the technique read as an extension of the Rasenshuriken the caster must
 * already know (see {@code AbilityUnlocks}).</p>
 *
 * <p>The registry path stays {@code izanami} on purpose. The ability grew out of the old Izanami
 * node, and keeping the id keeps every save, mastery entry, scroll and unlocked node intact - see
 * {@code WEBChanges} for the swap.</p>
 */
public class HaloHurricaneAbility extends Ability implements Ability.Cooldown {

    /** The forge is a quiet shaping, not a shout. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    /**
     * How far the forged shuriken has been practised: the average of this technique and the
     * Rasenshuriken it is built on, but never below the Rasenshuriken's own mastery - training the
     * disc first must never make the black version worse than the plain one.
     */
    public static float combinedMastery(INinjaData ninjaData) {
        if (ninjaData == null) {
            return 0.0f;
        }
        float halo = Mastery.level(ninjaData, ID);
        float rasen = Mastery.level(ninjaData, RasenshurikenJutsuAbility.ID);
        return Math.max(rasen, (halo + rasen) * 0.5f);
    }

    /** @return the forged weapon's uses, from eight to twelve at full mastery. */
    public static int shurikenUses(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, HaloHurricaneShurikenItem.USES, 12);
    }


    /**
     * Kept in the old namespace/path so mastery, scrolls, the skill node and every existing save
     * keep pointing at the technique that replaced Izanami.
     */
    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "izanami");

    /**
     * Share of the caster's maximum chakra the forge costs before mastery. The weapon is eight to
     * twelve rasenshuriken discs with Amaterasu folded into each, so it is priced as a share of the
     * pool rather than as a flat sum a large bar barely feels. Mastery and the skill tree cut it
     * from there, which is why the price tops out at this share.
     */
    private static final float FORGE_SHARE = 0.8f;

    /** Twenty seconds before the eye can forge another one; the uses are the real limit. */
    private static final int COOLDOWN = 400;

    private static final int CHAKRA_REGEN_DELAY = 20;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /**
     * @return the registered technique, or {@code null} when the addon's registry is not available.
     */
    private static HaloHurricaneAbility registered() {
        return NarutoAbilities.byId(ID) instanceof HaloHurricaneAbility halo ? halo : null;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!SharinganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!AbilityUnlocks.isUnlocked(ninjaData, RasenshurikenJutsuAbility.ID)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.halo_hurricane.rasenshuriken",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The disc gives the shape, the black flame the filling: a caster who never learned to call
        // Amaterasu has nothing to fold into the Rasenshuriken.
        if (!AbilityUnlocks.isUnlocked(ninjaData, AmaterasuAbility.ID)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.halo_hurricane.amaterasu",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (HaloHurricaneShurikenItem.hasShuriken(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.halo_hurricane.have",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.forgeCost(ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        // Forging the disc costs a share of the whole pool (0.8 max): the largest class, full share
        // to Sharingan.
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 10.0f);
        return true;
    }

    /**
     * What the forge takes from the pool: {@link #FORGE_SHARE} of the maximum, then cut by mastery
     * and the skill tree.
     *
     * <p>The pool share is deliberately not run through the chakra-capacity cost factor: the share
     * already grows with the bar, and multiplying it again would charge a large pool twice for the
     * same technique. Sage Mode keeps its ordinary nature-energy discount.</p>
     */
    private float forgeCost(INinjaData ninjaData) {
        float base = ninjaData.getMaxChakra() * FORGE_SHARE;
        float cost = Mastery.cost(ninjaData, this, base);
        if (ninjaData.isSageMode()) {
            cost *= this.sageModeCostMultiplier();
        }
        return cost;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        HaloHurricaneShurikenItem.grant(player);
    }

    /**
     * The short-tap road of the Rasenshuriken combo.
     *
     * <p>A tap that never charged normally ends with "failed" and nothing to show. A caster who has
     * learned this technique instead forges the black shuriken; a hold long enough to throw still
     * throws the ordinary disc. The method answers whether it consumed the tap, so the caller can
     * keep the old failure path for everybody else.</p>
     */
    public static boolean grantFromRasenshurikenTap(Player player, INinjaData ninjaData) {
        if (ninjaData == null) {
            return false;
        }
        if (!AbilityUnlocks.isUnlocked(ninjaData, ID)
                || !AbilityUnlocks.isUnlocked(ninjaData, RasenshurikenJutsuAbility.ID)) {
            return false;
        }
        HaloHurricaneAbility ability = registered();
        if (ability == null) {
            return false;
        }
        String key = ability.getTranslationKey(ninjaData);
        if (ability.checkCooldown(player, ninjaData, key)) {
            return true;
        }
        // The tap pays the same price as the menu road: the forge is the technique, not a free
        // side effect of the Rasenshuriken channel.
        if (!ability.handleCost(player, ninjaData, 0)) {
            return true;
        }
        if (!HaloHurricaneShurikenItem.grant(player)) {
            return false;
        }
        ability.registerCooldown(player, ninjaData, key);
        return true;
    }
}
