package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.projectile.ShurikenEntity;
import com.sekwah.narutoaddon.events.ShadowShurikenEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;

/**
 * Shadow shuriken: one thrown blade becomes two.
 *
 * <p>The caster never lets go of anything - the copies are chakra shaped like a shuriken, thrown
 * along the same line their hand would have taken. Each one lands for a little less than a real
 * blade, so the technique is not a way to throw twice as hard; it is a way to make a single opening
 * count, because a target cannot see which of the two is worth blocking.</p>
 *
 * <p>The copies follow the crosshair: two real spinning blades leave the caster's hand along the
 * same line, so a target sees steel coming rather than an instant wound. The first blade carries the
 * real trick - wherever it lands, it vanishes and leaves a pair of one-health shadow clones standing
 * in its place, armed with whatever the caster is holding at that moment. The second blade is only
 * steel: it hurts what it meets and leaves nothing behind. The copies fight like any combat clone,
 * except that they are not escorts - they hold the ground the blade landed on and look for hostile
 * mobs of their own accord instead of following the caster around; they are not workers either and
 * do not run off to a job.</p>
 */
public class ShurikenShadowAbility extends Ability implements Ability.Cooldown {

    /** B A A V - the throwing branch's blend of the clone and weapon seals. */
    public static final long COMBO = 3123L;

    public static final ResourceLocation ID = new ResourceLocation("narutomod", "shuriken_shadow");

    /**
     * What a thrown shuriken deals, see {@code ShurikenItem}. Kept here rather than taken from the
     * item so the two copies can be tuned without the projectile following them.
     */
    private static final double SHURIKEN_DAMAGE = 2.5d;

    /** A shadow blade is thinner than the steel it copies, hence a fraction of the damage. */
    private static final double DAMAGE_FRACTION = 0.6d;

    /** One blade in the hand, two in the air. */
    private static final int COPIES = 2;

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
     * mastery factor (40%), because the point is exactly the halving, and the tree's cooldown nodes
     * must not push it below the floor either.</p>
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
    public long defaultCombo() {
        return COMBO;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /**
     * Twenty seconds, straight down to ten as the technique is mastered.
     *
     * <p>Written out instead of leaning on {@code Mastery#reduceCooldown}: the global factor is 40%
     * and the skill tree adds its own discount on top, which would leave a mastered caster waiting
     * about seven seconds and keep the clone farm alive. This technique's wait is the price, so the
     * curve here is exactly half and the floor stands on its own.</p>
     */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        float mastery = Mth.clamp(Mastery.level(ninjaData, this), 0.0f, 1.0f);
        int cooldown = Math.round(COOLDOWN - (COOLDOWN - MASTERED_COOLDOWN) * mastery);
        if (cooldown > 0) {
            ninjaData.getCooldownEvents().put(translationKey,
                    new com.sekwah.narutoaddon.capabilities.CooldownTickEvent(cooldown));
        }
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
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

        level.playSound(null, player, SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.9f, 1.2f);

        // The copies are real flying blades, so they use the mod's own shuriken entity and its
        // spinning renderer rather than an instant hit. The second one is thrown a hair to the side
        // so the two are visibly separate in the air.
        for (int i = 0; i < COPIES; i++) {
            ShurikenEntity blade = new ShurikenEntity(level, player);
            blade.getPersistentData().putBoolean(ShadowShurikenEvents.BLADE_TAG, true);
            // Only the first blade carries the trick. Both blades fly the same line and land on the
            // same body in the same tick, so a pair left by the first one is exactly what the second
            // one would meet: had each blade left a copy of its own, the second would spend itself
            // on the first one's copy and the cast would come out as a single clone.
            if (i == 0) {
                blade.getPersistentData().putBoolean(ShadowShurikenEvents.CLONE_TAG, true);
            }
            blade.getPersistentData().putString(ShadowShurikenEvents.OWNER_TAG, player.getStringUUID());
            // A blade of a technique never comes back at the one who threw it.
            blade.markTechniqueBlade();
            float spread = i == 0 ? -1.2f : 1.2f;
            blade.shootFromRotation(player, player.getXRot(), player.getYRot() + spread,
                    0.0f, 3.0f, 0.6f);
            blade.setBaseDamage(SHURIKEN_DAMAGE * DAMAGE_FRACTION);
            blade.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            level.addFreshEntity(blade);
        }
    }
}
