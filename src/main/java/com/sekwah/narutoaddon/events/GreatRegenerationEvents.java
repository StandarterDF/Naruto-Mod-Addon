package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.GreatRegenerationAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.AddonDataSync;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Runs Great Regeneration's release phase: spends the banked chakra at 10 points a tick (200/s)
 * regardless of whether the body needs mending, heals two health a tick per 10 points while wounded
 * (40 health a second, 2 health per 10 chakra), scales the caster's maximum health from x1.0 to
 * x2.0 with mastery, and starts the flat ten-minute cooldown the moment the bank runs dry.
 */
@Mod.EventBusSubscriber(modid = "narutoaddon")
public final class GreatRegenerationEvents {

    public static final UUID HEALTH_MODIFIER_ID = UUID.fromString("b61e2f0c-4c8a-4a2e-9a9d-5e6f7c8d9a10");
    private static final String HEALTH_MODIFIER_NAME = "narutoaddon:great_regeneration";

    private GreatRegenerationEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Player player = event.player;
        if (player.level().isClientSide) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            tick(player, ninjaData);
            GreatRegenerationAbility ability = NarutoAbilities.GREAT_REGENERATION.get();
            if (ability != null) {
                ability.tickAutoBank(player, ninjaData);
            }
            if (player instanceof ServerPlayer serverPlayer) {
                AddonDataSync.syncGreatRegen(serverPlayer, ninjaData);
            }
        });
    }

    private static void tick(Player player, INinjaData ninjaData) {
        if (!ninjaData.isGreatRegenActive()) {
            // Clears a leftover modifier from a relog, death or crash the moment the phase is not
            // actually running.
            removeHealthModifier(player);
            return;
        }
        if (!player.isAlive()) {
            stop(player, ninjaData, false);
            return;
        }
        long now = player.level().getGameTime();
        // Reapply every tick so the multiplier always follows current mastery and survives a relog.
        applyHealthModifier(player, com.sekwah.narutoaddon.abilities.mastery.Mastery.level(ninjaData,
                NarutoAbilities.GREAT_REGENERATION.get()));
        float buffer = ninjaData.getGreatRegenBuffer();
        if (buffer <= 0.0f) {
            stop(player, ninjaData, true);
            return;
        }
        // The release drains the reserve every tick it is active, whether or not there is a wound
        // left to mend: a full-health body or a cancelled heal still pays for the running release.
        float spent = Math.min(GreatRegenerationAbility.RELEASE_PER_TICK, buffer);
        float before = player.getHealth();
        if (before < player.getMaxHealth()) {
            player.heal(spent * GreatRegenerationAbility.HEALTH_PER_CHAKRA);
        }
        float healed = player.getHealth() - before;
        ninjaData.setGreatRegenBuffer(buffer - spent);
        if (healed > 0.0f && player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    player.getX(), player.getY() + player.getBbHeight() * 0.6d, player.getZ(),
                    4, 0.4d, 0.5d, 0.4d, 0.02d);
            if (now % 10 == 0) {
                level.sendParticles(ParticleTypes.HEART,
                        player.getX(), player.getY() + player.getBbHeight() * 0.8d, player.getZ(),
                        1, 0.3d, 0.3d, 0.3d, 0.0d);
            }
        }
        if (ninjaData.getGreatRegenBuffer() <= 0.0001f) {
            ninjaData.setGreatRegenBuffer(0.0f);
            stop(player, ninjaData, true);
        }
    }

    private static void stop(Player player, INinjaData ninjaData, boolean startCooldown) {
        ninjaData.setGreatRegenActive(false);
        removeHealthModifier(player);
        if (startCooldown) {
            GreatRegenerationAbility ability = NarutoAbilities.GREAT_REGENERATION.get();
            ability.registerCooldown(player, ninjaData, ability.getTranslationKey(ninjaData));
            player.displayClientMessage(Component.translatable("jutsu.great_regeneration.ended",
                    Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
        }
    }

    /**
     * Applies the maximum-health multiplier. The modifier is a total multiplier of the normalized
     * mastery (0..1, reached at {@link com.sekwah.narutoaddon.abilities.mastery.Mastery#FULL_LEVEL}),
     * so a fully mastered release doubles the caster's maximum health and the growth is linear in
     * mastery.
     */
    public static void applyHealthModifier(Player player, float mastery) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) {
            return;
        }
        float amount = Math.max(0.0f, Math.min(1.0f,
                mastery / com.sekwah.narutoaddon.abilities.mastery.Mastery.FULL_LEVEL));
        AttributeModifier existing = maxHealth.getModifier(HEALTH_MODIFIER_ID);
        if (amount <= 0.0f) {
            if (existing != null) {
                maxHealth.removeModifier(HEALTH_MODIFIER_ID);
                clampHealth(player);
            }
            return;
        }
        if (existing == null || Math.abs(existing.getAmount() - amount) > 1.0E-4d) {
            if (existing != null) {
                maxHealth.removeModifier(existing);
            }
            maxHealth.addTransientModifier(new AttributeModifier(HEALTH_MODIFIER_ID, HEALTH_MODIFIER_NAME,
                    amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
            clampHealth(player);
        }
    }

    /** Takes the multiplier off and leaves the caster no higher than their real maximum. */
    public static void removeHealthModifier(Player player) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) {
            return;
        }
        if (maxHealth.getModifier(HEALTH_MODIFIER_ID) != null) {
            maxHealth.removeModifier(HEALTH_MODIFIER_ID);
            clampHealth(player);
        }
    }

    private static void clampHealth(Player player) {
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    /** A fresh body from respawn never keeps the old attribute modifier or auto-bank toggle. */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        removeHealthModifier(event.getEntity());
        GreatRegenerationAbility.setAutoBankEnabled(event.getEntity(), false);
    }

    /** Another cleanup point in case the connection closes mid-release. */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        removeHealthModifier(event.getEntity());
        GreatRegenerationAbility.setAutoBankEnabled(event.getEntity(), false);
    }
}
