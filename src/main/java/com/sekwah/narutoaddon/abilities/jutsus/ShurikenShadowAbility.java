package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.compat.CuriosCompat;
import com.sekwah.narutoaddon.entity.projectile.ShurikenEntity;
import com.sekwah.narutoaddon.events.ShadowShurikenEvents;
import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Shadow shuriken: one thrown blade becomes two, or three with mastery.
 *
 * <p>The caster never lets go of anything - the copies are chakra shaped like a shuriken, thrown
 * along the same line their hand would have taken. Each one lands for a little less than a real
 * blade, so the technique is not a way to throw twice as hard; it is a way to make a single opening
 * count, because a target cannot see which of them is worth blocking.</p>
 *
 * <p>The copies follow the crosshair: two real spinning blades leave the caster's hand before
 * mastery, and a fully practised cast adds a third along the same line, so a target sees steel coming
 * rather than an instant wound. The first blade carries the real trick - wherever it lands, it
 * vanishes and leaves a pair of one-health shadow clones standing in its place, armed with whatever
 * the caster is holding at that moment. The remaining blades are only steel: they hurt what they meet
 * and leave nothing behind. The copies fight like any combat clone, except that they are not escorts -
 * they hold the ground the blade landed on and look for hostile mobs of their own accord instead of
 * following the caster around; they are not workers either and do not run off to a job.</p>
 */
public class ShurikenShadowAbility extends Ability implements Ability.Cooldown {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "shuriken_shadow");

    /**
     * What a thrown shuriken deals, see {@code ShurikenItem}. Kept here rather than taken from the
     * item so the two copies can be tuned without the projectile following them.
     */
    private static final double SHURIKEN_DAMAGE = 2.5d;

    /** A shadow blade is thinner than the steel it copies, hence a fraction of the damage. */
    private static final double DAMAGE_FRACTION = 0.6d;

    /** Two blades in the air before mastery, three at full mastery. */
    private static final int COPIES = 2;

    /** How many blades a fully mastered cast sends out. */
    private static final int MASTERED_COPIES = 3;

    /**
     * The steel the copies are shaped around: two real kunai, taken from the pouch or the Curios
     * kunai slot. The blades themselves are chakra, but the technique has to copy something, so a
     * caster without two kunai has nothing to throw the shadow of.
     */
    private static final int KUNAI_PER_CAST = 2;

    /**
     * Chakra for one cast. Two fighting copies for a fraction of what the single-clone technique
     * asks would make the cheaper jutsu the better one, so the price sits above the plain shadow
     * clone and only mastery works it down.
     */
    private static final float COST = 30.0f;

    /**
     * Seconds before the blades may be thrown again, and what a fully mastered caster waits.
     *
     * <p>The technique leaves two fighters on the field, so the real price of it is the wait rather
     * than the chakra - at four seconds it was simply a clone farm, one cast after another. Twenty
     * seconds, halved by full mastery, makes it something to open a fight with instead of a way to
     * keep a squad topped up. The reduction is spelled out here rather than taken from the global
     * mastery factor (40%), because the point is exactly the halving; the tree's cooldown nodes are
     * applied after it, capped, rather than being left out entirely.</p>
     */
    private static final int COOLDOWN = 20 * 20;

    private static final int MASTERED_COOLDOWN = 10 * 20;

    private static final int CHAKRA_REGEN_DELAY = 20;

    @Override
    public int noiseRadius() {
        return 16;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /**
     * Twenty seconds, straight down to ten as the technique is mastered.
     *
     * <p>Written out instead of leaning on {@code Mastery#reduceCooldown}: the global factor is 40%
     * and this technique's wait is the price, so the curve here is exactly half instead of a flat
     * share. The skill tree's cooldown nodes are then taken off that halved wait - they promise a
     * saving on every technique - with {@code Mastery#applySkillCooldown}'s ceiling still leaving a
     * tenth of it in place.</p>
     */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        float mastery = Mth.clamp(Mastery.level(ninjaData, this), 0.0f, 1.0f);
        int cooldown = Math.round(COOLDOWN - (COOLDOWN - MASTERED_COOLDOWN) * mastery);
        cooldown = Mastery.applySkillCooldown(ninjaData, cooldown);
        if (cooldown > 0) {
            ninjaData.getCooldownEvents().put(translationKey,
                    new com.sekwah.narutoaddon.capabilities.CooldownTickEvent(cooldown));
        }
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // Checked here and taken in performServer, the same road the clone summons use for their
        // seals: a refused cast must not eat the steel.
        if (!hasKunai(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.shuriken_shadow.nokunai",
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
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    /** @return whether the caster carries the two kunai the shadows are copied from. */
    private static boolean hasKunai(Player player) {
        if (player.isCreative()) {
            return true;
        }
        int found = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (isKunai(stack)) {
                found += stack.getCount();
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (isKunai(stack)) {
                found += stack.getCount();
            }
        }
        // Kunai kept in the Curios kunai slot are worn, not carried, and count the same way the
        // chakra seals in their own slot do.
        return found + CuriosCompat.count(player, NarutoItems.KUNAI.get()) >= KUNAI_PER_CAST;
    }

    /** Takes the two kunai out of the pouch first, then out of the Curios kunai slot. */
    private static void consumeKunai(Player player) {
        if (player.isCreative()) {
            return;
        }
        int left = KUNAI_PER_CAST;
        left = takeKunai(player.getInventory().items, left);
        left = takeKunai(player.getInventory().offhand, left);
        while (left > 0 && CuriosCompat.consumeOne(player, NarutoItems.KUNAI.get())) {
            left--;
        }
    }

    /** Shrinks kunai stacks in one list until the count is met; @return how many are still wanted. */
    private static int takeKunai(List<ItemStack> stacks, int wanted) {
        for (ItemStack stack : stacks) {
            if (wanted <= 0) {
                break;
            }
            if (!isKunai(stack)) {
                continue;
            }
            int taken = Math.min(wanted, stack.getCount());
            stack.shrink(taken);
            wanted -= taken;
        }
        return wanted;
    }

    private static boolean isKunai(ItemStack stack) {
        return stack.is(NarutoItems.KUNAI.get());
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        // The kunai are consumed once per cast; mastery may add another chakra-shaped blade.
        consumeKunai(player);
        level.playSound(null, player, SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.9f, 1.2f);

        int copies = Mastery.scaledInt(ninjaData, this, COPIES, MASTERED_COPIES);
        float damageMultiplier = Mastery.scaled(ninjaData, this, 1.0f, 1.4f);
        // The copies are real flying blades, so they use the mod's own shuriken entity and its
        // spinning renderer rather than an instant hit. Extra blades are spread evenly through
        // the same narrow fan.
        for (int i = 0; i < copies; i++) {
            ShurikenEntity blade = new ShurikenEntity(level, player);
            blade.getPersistentData().putBoolean(ShadowShurikenEvents.BLADE_TAG, true);
            // Only the first blade carries the trick. The blades fly the same line and land on the
            // same body in the same tick, so a pair left by the first one is exactly what another
            // one would meet: had each blade left a copy of its own, the next would spend itself
            // on the first one's copy and the cast would come out as a single clone.
            if (i == 0) {
                blade.getPersistentData().putBoolean(ShadowShurikenEvents.CLONE_TAG, true);
            }
            blade.getPersistentData().putString(ShadowShurikenEvents.OWNER_TAG, player.getStringUUID());
            // A blade of a technique never comes back at the one who threw it.
            blade.markTechniqueBlade();
            float spread = copies == 1 ? 0.0f : -1.2f + (2.4f * i / (copies - 1));
            blade.shootFromRotation(player, player.getXRot(), player.getYRot() + spread,
                    0.0f, 3.0f, 0.6f);
            blade.setBaseDamage(SHURIKEN_DAMAGE * DAMAGE_FRACTION * damageMultiplier);
            blade.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            level.addFreshEntity(blade);
        }
    }
}
