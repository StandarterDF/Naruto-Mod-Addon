package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.network.AddonDataSync;
import com.sekwah.narutoaddon.skills.SkillPoints;
import com.sekwah.narutoaddon.util.ExperienceUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Exchange experience for skill points.
 *
 * <p>The client asks for a number of points - its buttons offer one, ten, or everything affordable -
 * and the server is the only side that moves either currency. A request larger than the experience on
 * hand is trimmed down to what is actually affordable rather than refused, so a stale button (the
 * caster spent experience in the same tick) still buys what it can instead of failing outright.</p>
 *
 * <p>Experience is not simply subtracted and then paid for: {@code Player#giveExperiencePoints} posts
 * {@code PlayerXpEvent.XpChange}, and another mod may legitimately cancel that change or rewrite the
 * amount. Points are therefore granted from the experience that actually left the bar, never from the
 * amount that was asked for, so a refused charge cannot be turned into free skill points.</p>
 */
public class ServerBuySkillPointsPacket {

    /** The amount asked for, or a non-positive value for "as many as the experience on hand affords". */
    private final int requested;

    public ServerBuySkillPointsPacket(int requested) {
        this.requested = requested;
    }

    public static void encode(ServerBuySkillPointsPacket msg, FriendlyByteBuf outBuffer) {
        outBuffer.writeVarInt(msg.requested);
    }

    public static ServerBuySkillPointsPacket decode(FriendlyByteBuf inBuffer) {
        return new ServerBuySkillPointsPacket(inBuffer.readVarInt());
    }

    public static class Handler {
        public static void handle(ServerBuySkillPointsPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) {
                    return;
                }
                player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
                    if (!ninjaData.isNinjaModeEnabled()) {
                        return;
                    }
                    int affordable = SkillPoints.affordable(player);
                    int wanted = msg.requested <= 0 ? affordable
                            : Math.min(msg.requested, SkillPoints.MAX_PURCHASE);
                    int bought = Math.min(wanted, affordable);
                    if (bought <= 0) {
                        player.displayClientMessage(experienceShortfall(), true);
                        return;
                    }
                    int cost = SkillPoints.exchangeCost(bought);
                    // Neither witness alone is enough: the level/progress pair can round by a point or
                    // two on a big purchase, while the bookkeeping total can be stuck at zero after a
                    // command that only set levels. Both under-report at worst, so the larger delta is
                    // the closest thing to the experience that really left the bar.
                    int heldBefore = ExperienceUtils.currentPoints(player);
                    int totalBefore = player.totalExperience;
                    player.giveExperiencePoints(-cost);
                    int spent = Math.max(heldBefore - ExperienceUtils.currentPoints(player),
                            totalBefore - player.totalExperience);
                    if (spent <= 0) {
                        // Another handler refused the charge - nothing was paid, so nothing is granted.
                        player.displayClientMessage(experienceShortfall(), true);
                        return;
                    }
                    // Only whole points that were actually covered by experience, and never more than the
                    // request, so an event that trims the amount down pays proportionally less.
                    int granted = Math.min(bought, spent / SkillPoints.XP_PER_POINT);
                    int charged = SkillPoints.exchangeCost(granted);
                    int refund = spent - charged;
                    if (refund > 0) {
                        // Change the granted points do not cover goes back, so the caster only ever pays
                        // the listed price for what they received.
                        player.giveExperiencePoints(refund);
                    }
                    if (granted <= 0) {
                        player.displayClientMessage(experienceShortfall(), true);
                        return;
                    }
                    ninjaData.getSkillData().addPoints(granted);
                    AddonDataSync.send(player);
                    player.level().playSound(null, player, SoundEvents.EXPERIENCE_ORB_PICKUP,
                            SoundSource.PLAYERS, 0.7f, 1.2f);
                    player.displayClientMessage(Component.translatable("naruto.skill.points.bought",
                            Component.literal(Integer.toString(granted)).withStyle(ChatFormatting.GOLD),
                            Component.literal(String.format("%,d", charged))
                                    .withStyle(ChatFormatting.AQUA)).withStyle(ChatFormatting.GREEN), true);
                });
            });
            ctx.get().setPacketHandled(true);
        }

        /**
         * The one line shown whenever a purchase ends with no points: not enough experience, or the
         * charge was refused by another handler, which from the caster's side is the same dead end.
         */
        private static Component experienceShortfall() {
            return Component.translatable("naruto.skill.fail.experience",
                    Component.literal(String.format("%,d", SkillPoints.XP_PER_POINT))
                            .withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.RED);
        }
    }
}
