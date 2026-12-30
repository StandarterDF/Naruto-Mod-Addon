package com.sekwah.narutoaddon.network.c2s;

import com.mojang.logging.LogUtils;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.CastGate;
import com.sekwah.narutoaddon.abilities.ComboRequirement;
import com.sekwah.narutoaddon.abilities.EyeRequirement;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraThreadAbility;
import com.sekwah.narutoaddon.abilities.jutsus.KamuiTravelAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ShadowGrabAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SubstitutionJutsuAbility;
import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.events.ByakuganEvents;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.gameevents.NarutoGameEvents;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundChakraThreadPacket;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.triggers.NarutoAdvancements;
import com.sekwah.narutoaddon.util.FrogState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Tell the server that the user wants to cast a specific ability.
 */
public class ServerAbilityChannelPacket {

    private static final Logger LOGGER = LogUtils.getLogger();

    private final ResourceLocation abilityResource;
    private final ChannelStatus status;
    @Nullable
    private final Vec3 threadAnchor;

    public ServerAbilityChannelPacket(ResourceLocation abilityResource, ChannelStatus status) {
        this(abilityResource, status, null);
    }

    /**
     * @param threadAnchor the block point the caster's client raycast hit on the press frame, sent
     *                     only with a chakra-thread START as a server-validated hint
     */
    public ServerAbilityChannelPacket(ResourceLocation abilityResource, ChannelStatus status,
                                      @Nullable Vec3 threadAnchor) {
        this.abilityResource = abilityResource;
        this.status = status;
        this.threadAnchor = threadAnchor;
    }

    @Nullable
    public Vec3 threadAnchor() {
        return this.threadAnchor;
    }

    public enum ChannelStatus {
        START,
        STOP,
        MIN_ACTIVATE,
        /** The thread's reel arrived or hit a wall; the server closes it as a completed pull. */
        COMPLETE
    }

    /** STOP and COMPLETE both end a hold and must never be refused by start-only gates. */
    private static boolean isRelease(ChannelStatus status) {
        return status == ChannelStatus.STOP || status == ChannelStatus.COMPLETE;
    }

    public static void encode(ServerAbilityChannelPacket msg, FriendlyByteBuf outBuffer) {
        outBuffer.writeResourceLocation(msg.abilityResource);
        outBuffer.writeInt(msg.status.ordinal());
        boolean hasAnchor = msg.threadAnchor != null;
        outBuffer.writeBoolean(hasAnchor);
        if (hasAnchor) {
            outBuffer.writeDouble(msg.threadAnchor.x);
            outBuffer.writeDouble(msg.threadAnchor.y);
            outBuffer.writeDouble(msg.threadAnchor.z);
        }
    }

    public static ServerAbilityChannelPacket decode(FriendlyByteBuf inBuffer) {
        ResourceLocation abilityResource = inBuffer.readResourceLocation();
        int status = inBuffer.readInt();
        Vec3 anchor = inBuffer.readBoolean()
                ? new Vec3(inBuffer.readDouble(), inBuffer.readDouble(), inBuffer.readDouble())
                : null;
        return new ServerAbilityChannelPacket(abilityResource, ChannelStatus.values()[status], anchor);
    }

    public static class Handler {
        public static void handle(ServerAbilityChannelPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                final ServerPlayer player = ctx.get().getSender();
                if(player == null || player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR) {
                    return;
                }
                final boolean predictedThreadStart = msg.status == ChannelStatus.START
                        && ChakraThreadAbility.ID.equals(msg.abilityResource)
                        && msg.threadAnchor != null;
                player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
                    if(!ninjaData.isNinjaModeEnabled()) {
                        dropPredictedThread(player, predictedThreadStart);
                        player.displayClientMessage(Component.translatable("jutsu.not_a_ninja").withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    // A second press of the mind-transfer combo is the way home, and it must not be
                    // stopped by the ordinary cast gates (unlock, eye, seal, cloak): the caster is
                    // already inside another body and only wants to leave it.
                    if (MindTransferManager.isControlling(player)
                            && "mind_transfer".equals(msg.abilityResource.getPath())) {
                        if (!isRelease(msg.status)) {
                            MindTransferManager.end(player.getUUID());
                            // The hold that carried the mind into the body is long over; nothing
                            // should be channeled. Clear only our own row so a different hold the
                            // caster happened to run inside the body is not cut short.
                            if (msg.abilityResource.equals(ninjaData.getCurrentlyChanneledAbility())) {
                                ChannelEnd.end(player, ninjaData);
                            }
                        }
                        return;
                    }
                    // A mind held by an illusion cannot start a hold; releasing one already running stays possible.
                    if (GenjutsuEvents.isUnderGenjutsu(player) && !isRelease(msg.status)) {
                        dropPredictedThread(player, predictedThreadStart);
                        player.displayClientMessage(Component.translatable("jutsu.fail.genjutsu.held").withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    // A frog cannot start a hold either; letting an old one go is always allowed so a
                    // transformed body can never be stuck inside a channel.
                    if (FrogState.isFrog(ninjaData) && !isRelease(msg.status)) {
                        dropPredictedThread(player, predictedThreadStart);
                        player.displayClientMessage(Component.translatable("jutsu.fail.frog").withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    Ability ability = NarutoAbilities.byId(msg.abilityResource);
                    if(ability == null) {
                        dropPredictedThread(player, predictedThreadStart);
                        LOGGER.error("Ability doesnt exist {}", msg.abilityResource);
                        return;
                    }
                    // Teleport techniques cannot start inside the Kamui travel dimension; releasing
                    // an already running hold is still allowed so no channel can get stuck.
                    if (!isRelease(msg.status)
                            && KamuiTravelAbility.denyTeleport(player, msg.abilityResource)) {
                        dropPredictedThread(player, predictedThreadStart);
                        return;
                    }
                    if (!AbilityUnlocks.isUnlocked(ninjaData, msg.abilityResource)) {
                        dropPredictedThread(player, predictedThreadStart);
                        player.displayClientMessage(Component.translatable("jutsu.fail.notunlocked",
                                Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                                .withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    // Switched off in the jutsu menu, see DisabledAbilityData.
                    if (ninjaData.isAbilityDisabled(msg.abilityResource)) {
                        dropPredictedThread(player, predictedThreadStart);
                        player.displayClientMessage(Component.translatable("jutsu.fail.techdisabled",
                                Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                                .withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    // Kamui is a Sharingan technique only. The other VBVV forms are separate instant
                    // techniques, so a channel packet for Kamui itself must never start under another eye.
                    if (msg.status == ChannelStatus.START
                            && "kamui".equals(msg.abilityResource.getPath())
                            && !SharinganAbility.isActive(ninjaData)) {
                        dropPredictedThread(player, predictedThreadStart);
                        player.displayClientMessage(Component.translatable("jutsu.fail.kamui.sharingan",
                                Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                                .withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    // Starting a hold of a context technique needs its eye/mode; releasing never does.
                    if (msg.status == ChannelStatus.START && !ComboRequirement.allows(player, ninjaData, msg.abilityResource)) {
                        dropPredictedThread(player, predictedThreadStart);
                        return;
                    }
                    // A branch technique runs on its eye. Releasing a hold and tapping the size dial
                    // back to normal stay possible after the eye closed, so nobody is stuck big.
                    if (!isRelease(msg.status) && msg.status != ChannelStatus.MIN_ACTIVATE
                            && !EyeRequirement.allows(player, ninjaData, msg.abilityResource)) {
                        dropPredictedThread(player, predictedThreadStart);
                        return;
                    }
                    // The Six Paths mode supersedes the Rinnegan that opened it: the eye's own holds
                    // may not start while the ritual holds. Letting an old hold go stays possible.
                    if (!isRelease(msg.status) && !CastGate.sixPathsAllows(player, ninjaData, ability)) {
                        dropPredictedThread(player, predictedThreadStart);
                        return;
                    }
                    // A Byakugan palm has closed the caster's channels. A hold may still be let go,
                    // so a sealed caster never loses the technique they already had in hand.
                    if (ByakuganEvents.isSealed(player) && !isRelease(msg.status)) {
                        dropPredictedThread(player, predictedThreadStart);
                        player.displayClientMessage(Component.translatable("jutsu.fail.tenketsu")
                                .withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    // The chakra cloak leaves no room to start a hold, but releasing one that is
                    // already running stays possible.
                    if (!isRelease(msg.status) && !ChakraCloakAbility.leavesRoomFor(player, ability)) {
                        dropPredictedThread(player, predictedThreadStart);
                        player.displayClientMessage(Component.translatable("jutsu.fail.chakra_cloak.locked",
                                Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                                .withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    // Channeled abilities: START records the hold, STOP releases and pays it,
                    // MIN_ACTIVATE may fire below the minimum charge.
                    if (ability.activationType() == Ability.ActivationType.CHANNELED) {
                        if (msg.status == ChannelStatus.START) {
                            ninjaData.setCurrentlyChanneledAbility(player, ability);
                            if (ability instanceof ChakraThreadAbility thread) {
                                thread.hintAnchor(player, msg.threadAnchor());
                            }
                        } else if (msg.status == ChannelStatus.STOP) {
                            NarutoRegistries.ABILITIES.getResourceKey(ability).ifPresent(resourceKey -> {
                                // Compared the safe way round: a hold can end on the server before
                                // the keys come up (a thread that snapped, chakra that ran out), so
                                // there may be nothing channeled by the time the stop packet lands.
                                if(resourceKey.location().equals(ninjaData.getCurrentlyChanneledAbility())) {
                                    int ticksChanneled = ninjaData.getCurrentlyChanneledTicks();
                                    // START and STOP can arrive inside one server tick: the base
                                    // loop that normally pays the opening tick has not seen the
                                    // channel yet, so the release buys it itself. A refused opening
                                    // tick closes the hold without a result instead of casting for
                                    // free. A hold that did run at least one tick is unchanged.
                                    boolean paid = ticksChanneled > 0
                                            || ability.handleCost(player, ninjaData, 0);
                                    if (paid) {
                                        com.sekwah.narutoaddon.util.TechniqueDamage.run(player, ability,
                                                () -> ability.performServer(player, ninjaData, ticksChanneled));
                                        // A tap that never held the channel is not a cast worth mastering,
                                        // and a cast marked failed by performServer (an early release,
                                        // a cancelled hold) earns neither mastery nor the cast trigger.
                                        if (ticksChanneled > 0
                                                && com.sekwah.narutoaddon.bridge.CastResult.counted(player, ability)) {
                                            ability.recordMastery(player, ninjaData);
                                            NarutoAdvancements.onChanneledCast(player, ability);
                                        }
                                        ninjaData.setCurrentlyChanneledAbility(player, null);
                                    } else {
                                        // handleCost already said why; do not paint "you stopped
                                        // holding" over it.
                                        ChannelEnd.end(player, ninjaData);
                                    }
                                }
                            });
                        } else if (msg.status == ChannelStatus.COMPLETE) {
                            if (ability instanceof ChakraThreadAbility thread) {
                                NarutoRegistries.ABILITIES.getResourceKey(ability).ifPresent(resourceKey -> {
                                    if (resourceKey.location().equals(ninjaData.getCurrentlyChanneledAbility())) {
                                        thread.completeChannel(player, ninjaData,
                                                ninjaData.getCurrentlyChanneledTicks());
                                    }
                                });
                            }
                        } else if(msg.status == ChannelStatus.MIN_ACTIVATE) {
                            // A Substitution tap during the Shadow Imitation release window hands the
                            // hold to a shadow clone instead of performing the ordinary substitution.
                            if (ability instanceof SubstitutionJutsuAbility
                                    && ShadowGrabAbility.tryHandoff(player, ninjaData)) {
                                return;
                            }
                            if (ability instanceof Ability.Channeled channeled && channeled.canActivateBelowMinCharge()) {
                                if(ability.handleCost(player, ninjaData, -1)) {
                                    if (ability.castingSound() != null) {
                                        player.level().playSound(null, player, ability.castingSound(), SoundSource.PLAYERS, 0.5f, 1.0f);
                                    }
                                    ability.emitNoise(player);
                                    // A technique that speaks for itself (genjutsu names the mind it
                                    // took) turns the generic line off; it must stay off on this
                                    // path too, or a refused cast still looks like a success.
                                    if (ability.logInChat()) {
                                        player.displayClientMessage(Component.translatable("jutsu.cast", Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.GREEN), true);
                                    }
                                    com.sekwah.narutoaddon.util.TechniqueDamage.run(player, ability,
                                            () -> ability.performServer(player, ninjaData, -1));
                                    ability.recordMastery(player, ninjaData);
                                    NarutoAdvancements.onChanneledCast(player, ability);
                                }
                            } else {
                                player.displayClientMessage(Component.translatable("jutsu.channel.needed", Component.translatable(ability.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
                            }
                        }
                    }
                });
            });
            ctx.get().setPacketHandled(true);
        }

        /**
         * A refused chakra-thread start drops the rope the caster's client began on its press frame;
         * a provisional rope is cleared without any swing momentum.
         */
        private static void dropPredictedThread(ServerPlayer player, boolean predictedThreadStart) {
            if (predictedThreadStart) {
                PacketHandler.sendToPlayer(ClientboundChakraThreadPacket.inactive(), player);
            }
        }
    }
}
