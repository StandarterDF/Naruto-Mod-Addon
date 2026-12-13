package com.sekwah.narutoaddon.item.weapons;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The Executioner's Blade's right-click art: a standing blade wave instead of a guard.
 *
 * <p>The sword is an executioner's tool, so its art is the same blow sent forward: a vertical
 * crescent travels along the look, cutting every body it crosses for exactly what a swing of the
 * blade would have dealt - the caster's attack damage plus the weapon's own percentage slice. The
 * caster must be standing on solid ground: the blade is planted before it is swung, so the wave is
 * not a free flight art. The guard remains in the clone AI, which does not use this player-facing
 * item path.</p>
 */
public final class KubikiribochoArt {

    /** Stamina the wave costs and the short interval before the blade can send another. */
    public static final float STAMINA_COST = 12.0f;
    public static final int COOLDOWN = 20;

    /** How far the wave travels and how narrow its aim is. */
    public static final double RANGE = 16.0d;
    public static final double ARC_COS = 0.90d;

    private KubikiribochoArt() {
    }

    /**
     * Sends the wave, or returns false when the caster is out of stamina or the blade is cooling
     * down. Server side only; the caller checks the side first.
     */
    public static boolean swing(Player player, ItemStack stack) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        // The blade is planted and swung from the ground: without a solid footing under the caster
        // the wave would be a free flying art, which the executioner's tool never was.
        if (!player.onGround()) {
            player.displayClientMessage(Component.translatable("jutsu.fail.kubikiribocho.ground"), true);
            return false;
        }
        if (player.getCooldowns().isOnCooldown(stack.getItem())) {
            return false;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null) {
            return false;
        }
        if (ninjaData.getStamina() < STAMINA_COST) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    stack.getHoverName()), true);
            return false;
        }
        ninjaData.useStamina(STAMINA_COST, 10);
        player.getCooldowns().addCooldown(stack.getItem(), COOLDOWN);

        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        level.addFreshEntity(new TravellingArcEntity(level, player, RANGE, ARC_COS, damage,
                TravellingArcEntity.KIND_KUBIKIRIBOCHO, false, 0, 0.0f));
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9f, 0.8f);
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        return true;
    }
}
