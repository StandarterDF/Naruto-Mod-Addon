package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Rinnegan's pull turned on loose things rather than on bodies.
 *
 * <p>It works like a magnet rather than a sweep: while the stance is on, everything within twelve
 * blocks is dragged to the caster every tick, and the delay that normally keeps a fresh drop from
 * being picked up is dropped with it. That delay is the whole point - without it a caster would pull
 * a pile to their feet and still have to wait for the items to become theirs. The stance is paid for
 * by what it moves: every item in the field costs chakra each tick, so a full chest of loot is a
 * real drain and an empty field is nearly free.</p>
 *
 * <p>It moves only items. A body is the work of {@link UniversalForceAbility}; a thrown item is a
 * smaller application of the same attraction, which is why it shares the eye and not the cooldown.</p>
 */
public class ItemAttractionAbility extends Ability implements Ability.Toggled, Ability.Cooldown {

    /** Switching the palm on and off again is not practice, so a start has to wait its turn. */
    private static final int COOLDOWN = 20 * 10;

    /** A pull that gathers a field is heard a short way off. */
    @Override
    public int noiseRadius() {
        return 10;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "item_attraction");

    /** How far around the caster loose items are gathered. */
    private static final double RANGE = 12.0d;

    /** The impulse every picked item leaves with, in blocks per tick. */
    private static final double PULL_SPEED = 0.35d;

    /** How many motes are drawn along each item's path, and how far apart they sit. */
    private static final int TRAIL_POINTS = 8;

    /** Chakra burnt per item held in the field each tick, on top of the stance curve. */
    private static final float COST_PER_ITEM = 0.5f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!NarutoConfig.rinneganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.disabled",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!RinneganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.rinnegan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        String key = this.getTranslationKey(ninjaData);
        if (this.checkCooldown(player, ninjaData, key)) {
            return false;
        }
        this.registerCooldown(player, ninjaData, key);
        // Switching the pull on feeds the eye once. The stance drains per item per tick, so the
        // opening itself is the small share.
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "rinnegan"), 0.5f);
        return true;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.rinneganEnabled || !RinneganAbility.isActive(ninjaData)) {
            return false;
        }
        int items = nearbyItems(player, ninjaData).size();
        // The empty-field upkeep is the stance curve (mastery is already inside it); every item
        // in the field adds its own flat pull price on top, as reactive work.
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData) + COST_PER_ITEM * items;
        if (ninjaData.getChakra() < cost) {
            if (player.tickCount % 20 == 0) {
                player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            }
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
        Vec3 hand = JutsuEffects.handPosition(player);
        double pullSpeed = Mastery.scaledBonus(ninjaData, this, (float) PULL_SPEED);
        for (ItemEntity item : nearbyItems(player, ninjaData)) {
            Vec3 towards = hand.subtract(item.position());
            if (towards.lengthSqr() < 0.01d) {
                continue;
            }
            item.setDeltaMovement(towards.normalize().scale(pullSpeed));
            item.setNoPickUpDelay();
            item.hurtMarked = true;
            // The item is travelling to the hand by the technique's will, not falling towards it.
            item.fallDistance = 0.0f;
            drawTrail(level, item.position(), hand);
        }
        level.sendParticles(ParticleTypes.END_ROD, player.getX(),
                player.getY() + player.getBbHeight() * 0.6d, player.getZ(),
                10, 0.4d, 0.4d, 0.4d, 0.02d);
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The stance is synced; the pull itself happens on the server.
    }

    /**
     * The per-second surcharge for the items currently in the field, in chakra points: 0.5 per item
     * per tick, converted to a rate. Mirrors the surcharge {@link #handleCost} adds on top of the
     * stance curve, which is not mastery-scaled.
     */
    public static float forecastItemSurchargePerSecond(Player player, INinjaData ninjaData) {
        return COST_PER_ITEM * nearbyItems(player, ninjaData).size() * 20.0f;
    }

    /** Every loose item close enough to be gathered, with the caster's own drops included. */
    private static List<ItemEntity> nearbyItems(Player player, INinjaData ninjaData) {
        double range = Mastery.scaledBonus(ninjaData, ItemAttractionAbility.ID, (float) RANGE);
        return player.level().getEntitiesOfClass(ItemEntity.class,
                player.getBoundingBox().inflate(range),
                item -> item.isAlive() && !item.getItem().isEmpty()
                        && item.distanceToSqr(player) <= range * range);
    }

    /** A thin line of light from the item to the hand it is travelling towards. */
    private static void drawTrail(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 span = to.subtract(from);
        for (int i = 1; i <= TRAIL_POINTS; i++) {
            Vec3 at = from.add(span.scale(i / (double) (TRAIL_POINTS + 1)));
            level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z,
                    1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
    }
}
