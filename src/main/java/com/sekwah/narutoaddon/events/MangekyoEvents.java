package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundAddonDataPacket;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The loss that opens the Mangekyo.
 *
 * <p>The eye is not bought with points: one of its conditions is a death the caster caused and
 * cannot take back - a friend from their own list, or an animal they tamed. The kill is recorded as
 * a saved flag and the Mangekyo node stays blocked until it is there; the static rules of the tree
 * already handle everything else.</p>
 *
 * <p>The flag is only written for a caster who has the Sharingan unlocked at all: killing somebody
 * before the eye is open is a tragedy, not an awakening. A clone's kill counts for its caster, since
 * the hand that ordered it is the same hand.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MangekyoEvents {

    private MangekyoEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide) {
            return;
        }
        LivingEntity victim = event.getEntity();
        Player killer = killerOf(event.getSource());
        if (killer == null || killer == victim) {
            return;
        }
        if (!isQualifyingLoss(killer, victim)) {
            return;
        }
        INinjaData ninjaData = killer.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null || ninjaData.hasMangekyoAwakening()) {
            return;
        }
        // The eye has to be open to remember the loss: a caster who never unlocked the Sharingan
        // has nothing to awaken yet, and will have to face the same choice again later.
        if (!SkillTree.hasUnlock(ninjaData.getSkillData().getUnlocked(), "ability:sharingan")) {
            return;
        }
        ninjaData.setMangekyoAwakening(true);
        killer.displayClientMessage(Component.translatable("naruto.mangekyo.awakened")
                .withStyle(ChatFormatting.DARK_RED), true);
        if (killer instanceof ServerPlayer serverPlayer) {
            // The flag is saved in the snapshot anyway; this just makes the skill tree show the node
            // as ready in the same tick instead of after the next sync beat.
            PacketHandler.sendToPlayer(
                    new ClientboundAddonDataPacket(ninjaData.serializeSyncNBT()), serverPlayer);
        }
    }

    /** The player behind a blow, including a clone acting for its caster. */
    private static Player killerOf(DamageSource source) {
        Entity direct = source.getEntity();
        if (direct instanceof Player player) {
            return player;
        }
        return CloneModes.casterOf(direct);
    }

    /** A friend from the caster's own list, or an animal the caster tamed. */
    private static boolean isQualifyingLoss(Player killer, LivingEntity victim) {
        if (Friends.areFriends(killer, victim)) {
            return true;
        }
        // Only the two vanilla families a player tames by hand: wolves, cats, parrots and the like
        // through TamableAnimal, and horses, donkeys, mules, llamas and trader llamas through
        // AbstractHorse. A broader OwnableEntity check would also count summons and other mods'
        // owned bodies, which is not what "your own tamed animal" means here.
        if (victim instanceof TamableAnimal tamable && tamable.isTame()) {
            return killer.getUUID().equals(tamable.getOwnerUUID());
        }
        if (victim instanceof AbstractHorse horse && horse.isTamed()) {
            return killer.getUUID().equals(horse.getOwnerUUID());
        }
        return false;
    }
}
