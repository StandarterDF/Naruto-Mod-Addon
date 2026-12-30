package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.GateTigerEntity;
import com.sekwah.narutoaddon.util.ChakraScaling;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * The Daytime Tiger: a compressed-air projectile fired straight ahead.
 *
 * <p>The caster punches the air and a tiger-shaped shockwave leaves along the look direction, with
 * no target required. It flies up to thirty-six blocks until it meets the first body or solid
 * block, strikes that body for full damage and bursts, hitting the bodies around it for half. It
 * breaks no blocks: the force is aimed at bodies, not at the world.</p>
 */
public class GateTigerAbility extends Ability implements Ability.Cooldown {

    /** A blast of compressed air is heard a long way off. */
    @Override
    public int noiseRadius() {
        return 32;
    }

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "gate_tiger");

    /** How many of the inner gates have to be open before the air can be punched. */
    private static final int GATES_REQUIRED = 4;

    private static final float COST = 40.0f;
    private static final int STAMINA_REGEN_DELAY = 20;
    private static final int COOLDOWN = 300;

    /** Primary body: 50 damage or 7.5% max health, whichever is higher, scaled by gates/mastery. */
    private static final float DAMAGE = 50.0f;
    private static final float SHARE_PER_SCALE = 0.075f;

    /** How wide the burst around the point of impact is. */
    private static final float BLAST_RADIUS = 4.5f;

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
        if (ninjaData.getGateCount() < GATES_REQUIRED) {
            player.displayClientMessage(Component.translatable("jutsu.fail.gate_tiger.gates",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        float scale = EightGatesAbility.techniqueScale(ninjaData);
        float flat = ChakraScaling.scaleFlat(player, DAMAGE * scale);
        float share = SHARE_PER_SCALE * scale;
        GateTigerEntity tiger = GateTigerEntity.launch(player, flat, share, BLAST_RADIUS);
        level.addFreshEntity(tiger);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.2f, 0.7f);
    }
}
