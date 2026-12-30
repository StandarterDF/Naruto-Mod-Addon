package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.menu.SupplyChestContainer;
import com.sekwah.narutoaddon.menu.SupplyChestMenu;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Opens the caster's supply chest, the one place their worker clones bring a harvest.
 *
 * <p>The chest is not a block - there is only ever one of it and its slots live in the caster's own
 * data, see {@code INinjaData#getSupplyChest}. That is exactly what lets a worker drop something
 * into it from anywhere, with no chunk to keep loaded; this technique is simply how the caster looks
 * inside. It costs nothing, since it is a look rather than a cast.</p>
 *
 * <p>Holding the last key of the combo instead of tapping it summons a small item-collector clone:
 * one hit point, no fight, standing still for a minute and pulling dropped items into its own bag.
 * When the clone pops, the bag goes to the caster's supply chest if that has been learned, otherwise
 * it falls on the ground where the clone stood. Tap for the chest, hold for the collector.</p>
 */
public class StorageChestAbility extends Ability implements Ability.Channeled, Ability.Cooldown {

    /** Looking inside is free, but reopening it in a loop must not train the technique. */
    private static final int COOLDOWN = 20 * 10;

    /**
     * The chest is used now and then, not every few seconds, and the ten-second cooldown is there
     * only to stop a reopen loop from being practice. At the ordinary rate that makes it the
     * slowest bar in the book, so one opening is worth six casts: ninety percent lands in about
     * forty openings, a few minutes of real use instead of a grind. Mastery only shortens the
     * cooldown, never adds slots or storage.
     */
    @Override
    public float masteryGain() {
        return 6.0f;
    }

    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }


    /** Persistent-data mark written on a collector clone. */
    public static final String COLLECTOR_KEY = "narutomod:item_collector_clone";

    /** How long a collector clone sticks around, in ticks (one minute). */
    private static final int COLLECTOR_LIFETIME = 20 * 60;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }


    /**
     * The chest is offered in the jutsu menu as a button: a tap in the menu is the same thing as a
     * tap with the combo, so the caster does not have to remember the seal to look inside.
     */
    @Override
    public boolean isMenuControllable() {
        return true;
    }

    /**
     * There is nothing to switch off: the row is a button, not a stance, so a right click on it must
     * not grey the technique out.
     */
    @Override
    public boolean canBeDisabledFromMenu() {
        return false;
    }

    @Override
    public boolean hideChannelMessages() {
        return true;
    }

    @Override
    public boolean logInChat() {
        return false;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        return true;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    /**
     * The chest's cooldown is checked when the cast is resolved ({@link #performServer}); a hold that
     * outlasts the remaining cooldown would otherwise be refused before it even started. Keeping the
     * check at the release is also what makes the wait readable: the refusal names the seconds left.
     */
    @Override
    public boolean canStartChannel(Player player, INinjaData ninjaData) {
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // Opening the chest costs nothing, so the only thing stopping a loop of taps from maxing the
        // technique out in minutes is the cooldown. A refused tap is not a cast either.
        String key = this.getTranslationKey(ninjaData);
        if (this.checkCooldown(player, ninjaData, key)) {
            com.sekwah.narutoaddon.bridge.CastResult.failed(player, this);
            // Only a released hold is followed by the channel close that would overwrite this.
            if (ticksActive >= 0) {
                ChannelEnd.markSilent(player);
            }
            return;
        }
        this.registerCooldown(player, ninjaData, key);

        // A tap (or the minimum-activation packet) opens the chest. Anything that actually held the
        // channel - even for a single tick - is read as a request for a collector clone instead.
        if (ticksActive < 0) {
            if (player instanceof ServerPlayer serverPlayer) {
                SupplyChestContainer chest = ninjaData.getSupplyChest();
                SupplyChestMenu.openScreen(serverPlayer, chest);
            }
            return;
        }

        // Only one collector clone per caster: pop any older one still standing. It has to be a real
        // dispel rather than a bare discard, otherwise the bag the old collector was carrying would
        // vanish with it instead of going to the caster's chest (or falling where it stood).
        for (ShadowCloneEntity existing : level.getEntitiesOfClass(ShadowCloneEntity.class,
                player.getBoundingBox().inflate(256.0d),
                clone -> clone.isAlive() && clone.isOwnedBy(player)
                        && clone.getPersistentData().getBoolean(COLLECTOR_KEY))) {
            existing.dispel();
        }

        ShadowCloneEntity clone = new ShadowCloneEntity(NarutoEntities.SHADOW_CLONE.get(), level);
        clone.setOwner(player);
        clone.setLifetime(Mastery.scaledTicks(ninjaData, this, COLLECTOR_LIFETIME));
        clone.setHealth(1.0f);

        // No fight, no wandering: the collector just stands where it was summoned.
        clone.goalSelector.removeAllGoals(goal -> true);
        clone.targetSelector.removeAllGoals(goal -> true);

        clone.getPersistentData().putBoolean(COLLECTOR_KEY, true);

        clone.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0f);
        if (level.addFreshEntity(clone) && player instanceof ServerPlayer serverPlayer
                && !serverPlayer.isCreative()) {
            NarutoAdvancements.fireEvent(serverPlayer, "clone_event", "collector");
        }

        level.sendParticles(ParticleTypes.CLOUD, clone.getX(),
                clone.getY() + clone.getBbHeight() / 2.0d, clone.getZ(),
                12, 0.3d, 0.4d, 0.3d, 0.01d);
        level.playSound(null, player, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4f, 1.4f);
    }
}
