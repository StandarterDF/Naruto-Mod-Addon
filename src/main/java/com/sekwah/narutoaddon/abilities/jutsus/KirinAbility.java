package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;

import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.util.ElementalStates;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Kirin: the sky itself answers the caster, but only in a thunderstorm.
 *
 * <p>This is deliberately not a bolt shape drawn by the mod - a real {@link LightningBolt} is put
 * down on each enemy within range, so vanilla does everything a lightning strike does: it burns, it
 * turns a nearby creeper charged, it pulses a lightning rod (see {@code events/LightningEvents}) and
 * it hurts whatever is standing there. The technique only decides which enemies are struck and how
 * it treats soaked targets.</p>
 *
 * <p>Water conducts. A wet creature struck by the bolt takes extra damage. That makes the water
 * breath and this technique a real combination rather than two unrelated elements: soak a crowd,
 * then call the storm.</p>
 *
 * <p>The strike is an area-of-effect attack: one bolt is called down on every enemy within 30 blocks
 * of the caster, with soaked targets taking an additional bonus.</p>
 */
public class KirinAbility extends Ability implements Ability.Cooldown {

    /**
     * 1 3 2 2 - the storm's own bind, the longest one the branch uses. Kirin is called once a fight
     * and hits everything in thirty blocks, so it can afford the keys; the cut of the vacuum blade
     * is swung mid-melee and was moved to the short bind for exactly that reason.
     */

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "kirin");

    /** Chakra paid for one strike: the old 80 plus the twenty that buys the storm's own charge. */
    private static final float COST = 100.0f;

    /** Cooldown in ticks: half a minute. Mastery shortens it like any other technique. */
    private static final int COOLDOWN = 20 * 30;

    /** Radius of the area-of-effect: one bolt per enemy within this distance of the caster. */
    private static final double AOE_RADIUS = 30.0d;

    /** Damage one bolt deals with no mastery, and what a fully mastered Kirin adds on top. */
    private static final float BASE_DAMAGE = 30.0f;
    private static final float MASTERY_DAMAGE = 70.0f;

    /** Extra damage a soaked target takes on top of the vanilla bolt: eight plus four from the storm. */
    private static final float WET_BONUS_DAMAGE = 12.0f;

    /**
     * Two seconds in which rain may not ground the lightning mode. Without it a storm - which Kirin
     * needs - switched the charge off before the bolt could be called, so the pair never worked.
     */
    private static final int STORM_GRACE_TICKS = 40;
    public static final String STORM_GRACE_TAG = "narutoaddon:kirin_storm_grace_until";

    private static final int CHAKRA_REGEN_DELAY = 20;

    /**
     * @return what one bolt deals at this caster's mastery, before the wet bonus. Shared with the
     *     Kiba blades, whose own call is a third of the technique: the sword's version has to scale
     *     with the same mastery, or it would be a fixed number that stops growing.
     */
    public static float strikeDamage(INinjaData ninjaData) {
        return BASE_DAMAGE + MASTERY_DAMAGE * Mastery.level(ninjaData, NarutoAbilities.KIRIN.get());
    }

    /** @return the extra a soaked target takes from one bolt. */
    public static float wetBonusDamage() {
        return WET_BONUS_DAMAGE;
    }

    /** @return the radius one call of Kirin reaches, in blocks. */
    public static double aoeRadius() {
        return AOE_RADIUS;
    }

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
        if (!player.level().isThundering()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.kirin.nostorm",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        // Calling the bolt is a real spend on the mode: mid share to Lightning Mode (100).
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "lightning_mode"), 2.0f);
        // Opened on the cast, not on the hit: the charge has to survive from the seals all the way
        // to the bolt. The remaining grace simply runs out if the strike never lands.
        player.getPersistentData().putLong(STORM_GRACE_TAG,
                player.level().getGameTime() + STORM_GRACE_TICKS);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level) || !level.isThundering()) {
            return;
        }
        Player caster = player;
        float damage = strikeDamage(ninjaData);
        // The storm's own damage, carrying the caster. A vanilla lightning-bolt source has no
        // attacker, and a kill without one is nobody's: no experience, no advancement, no credit
        // for the kill. The bolt spawned below still does what a bolt does; this is the blow the
        // technique actually deals.
        DamageSource source = NarutoDamageTypes.getDamageSource(level,
                NarutoDamageTypes.KIRIN, caster, caster);
        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class,
                new net.minecraft.world.phys.AABB(caster.position(), caster.position()).inflate(AOE_RADIUS),
                target -> target.isAlive() && target != caster
                        // Own side, asked the way every other blast in the mod asks it: the caster's
                        // own shadow clones, their pets, their team and their friends are spared.
                        // The old test only looked one way and only at teams and the friends list,
                        // so Kirin happily dropped lightning on the caster's own copies.
                        && !Friends.isOwnSide(caster, target)
                        && !target.isSpectator()
                        && !(target instanceof Player p && p.isCreative()));
        for (LivingEntity target : enemies) {
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
            if (bolt != null) {
                bolt.moveTo(target.getX(), target.getY(), target.getZ());
                bolt.setCause(caster instanceof ServerPlayer serverPlayer ? serverPlayer : null);
                // The sky does not pick sides: a real bolt burns and electrifies everything within
                // three blocks of where it lands, the caster's own body included. Where one of the
                // caster's own stands that close, the bolt is drawn without its bite - the target
                // still takes the technique's damage, and nobody else takes anything.
                bolt.setVisualOnly(ownSideNear(level, caster, target));
                level.addFreshEntity(bolt);
            }
            float total = damage + (ElementalStates.isWet(target) ? WET_BONUS_DAMAGE : 0.0f);
            target.hurt(source, com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(ninjaData, total));
        }
        // The charge is spent on the storm, not kept as a free speed boost after the burst. Going
        // through the shared end path takes the mark, the speed modifier and both toggle sets with
        // it, so the mode cannot come back on the next tick from the other set.
        if (LightningModeAbility.isActive(caster)) {
            Ability mode = NarutoAbilities.byId(LightningModeAbility.ID);
            if (mode != null) {
                ToggleState.deactivate(caster, ninjaData, mode);
                caster.displayClientMessage(Component.translatable("jutsu.lightning_mode.kirin")
                        .withStyle(ChatFormatting.AQUA), true);
            }
        }
    }

    /**
     * @return whether one of the caster's own bodies stands inside the reach of the bolt itself (three
     *     blocks of where it lands), which is what decides whether the bolt is allowed to bite
     */
    public static boolean ownSideNear(ServerLevel level, Player caster, LivingEntity target) {
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class,
                target.getBoundingBox().inflate(3.0d),
                other -> other != target && other.isAlive() && Friends.isOwnSide(caster, other));
        return !near.isEmpty();
    }
}
