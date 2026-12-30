package com.sekwah.narutoaddon.network;

import com.sekwah.narutoaddon.network.c2s.*;
import com.sekwah.narutoaddon.network.s2c.ClientTestPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundCameraPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundMindTimerPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundMorphPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundAuraCodePacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundOrbStatePacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundHengePacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundGenjutsuTimerPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundImpureSummonTimerPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundRasenganPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundChakraThreadPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundBeastCarryPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundKamuiFriendsPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundKamuiTravelMarkersPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundPhasingPacket;
import com.sekwah.narutoaddon.network.s2c.KamuiVortexS2CPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundFriendNoticePacket;import com.sekwah.narutoaddon.network.s2c.ClientboundFriendsPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundOreSensePacket;import com.sekwah.narutoaddon.network.s2c.ClientboundOreVeinPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundRevealPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundPaperBombOwnersPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundSensingPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundEnemyChakraPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundSenriganPossessionPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundThreatDropsPacket;
import com.sekwah.narutoaddon.network.s2c.SyncSenriganStructuresPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundSizePacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundSupplyChestContentsPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundSupplyChestPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundWorldDominionPacket;
import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.network.s2c.ClientboundAddonDataPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundGreatRegenPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PacketHandler {

    /** Singleton-style handle used by some call sites; delegates to the static channel. */
    public static final PacketHandler INSTANCE = new PacketHandler();

    private static final Logger LOGGER = LoggerFactory.getLogger("NarutoMod:PacketHandler");

    /**
     * Wire format of the addon channel, deliberately independent of the mod version.
     *
     * <p>Packet ids are positional: the number handed to {@code registerMessage} means nothing on
     * its own, it only has to match on both sides. The mod version cannot guard that, because every
     * snapshot build reports the same string ("1.0.0-SNAPSHOT"), so two builds with different
     * packet tables happily connect and then mis-read each other's ids.</p>
     *
     * <p>Bump this value whenever the packet set or the payload format of an existing packet
     * changes (new/removed packet, added/removed/reordered field, changed field type). Never change
     * it for a build that only touches code paths the network format does not depend on. History:
     * "1" - release 1.0.0 packet set; "2" - adds ClientboundKamuiFriendsPacket,
     * SyncSenriganStructuresPacket and ServerKamuiTravelPacket at the end of the list;
     * "3" - ClientboundSizePacket gains a leading entity id and ServerKamuiTravelPacket gains a
     * leading {@code boolean close} (the target UUID follows only when it is a travel pick, not a
     * close report); "4" - appends ClientboundOrbStatePacket for viewer-side orb halos; "5" - appends KamuiVortexS2CPacket for the Kamui swirl post effect; "6" - KamuiVortexS2CPacket replaces its trailing {@code boolean emerge} with a {@code varint phase} (absorb / emerge / held); "7" - appends ServerboundTargetLockPacket (combo-start target lock hint); "8" - appends ServerSupplyChestShiftPacket (the supply chest freezes while Shift is held); "9" - appends ClientboundPaperBombOwnersPacket (the placer's own paper bombs are drawn opaque); "10" - appends ClientboundEnemyChakraPacket (the Byakugan scales a body's picture with its hidden chakra reserve); "11" - appends ClientboundSenriganPossessionPacket (the client mirrors the first-hotbar-slot lock while possessing a clone); "12" - ClientboundSenriganPossessionPacket gains a second boolean (whether the main-hand slot is actually locked); "13" - ClientboundSenriganPossessionPacket gains a third boolean (whether the borrowed kunai/ammo slot is locked); "14" - appends ClientboundGreatRegenPacket for per-tick reserve updates while Great Regeneration runs; "15" - appends ClientboundKamuiTravelMarkersPacket (marker sync/open flag) and ServerKamuiMarkerPacket (toggle visibility/delete/rename marker); "16" - ClientboundKamuiTravelMarkersPacket carries an optional rename marker id (opens the naming prompt right after a marker is placed); "17" - ClientboundSupplyChestPacket carries per-window amounts plus result rows and appends ServerSupplyChestViewPacket (supply chest search/sort/visible rows); "18" - appends ClientboundSupplyChestContentsPacket (chest templates for client-side localization) and ServerSupplyChestTextsPacket (localized search names/tooltips back to the server); "19" - appends ClientboundImpureSummonTimerPacket; "20" - appends ClientboundRasenganPacket (the held Rasengan sphere's charge and coating for viewers); "21" - appends ClientboundChakraThreadPacket (the block anchor, rope length and speed scale for the caster's client-side rope physics) and ServerAbilityChannelPacket gains the trailing COMPLETE status; "22" - appends ServerBountyRemovePacket (tablet screen dismisses a finished contract); "23" - ServerAbilityChannelPacket gains an optional trailing chakra-thread anchor (boolean + x/y/z) for the press-frame client raycast; "24" - appends ServerBountyAbandonPacket (tablet screen gives up an active contract).</p>
     */
    public static final String PROTOCOL_VERSION = "24";

    public static final SimpleChannel NARUTO_CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(NarutoAddonMod.MOD_ID, "naruto_data"))
            .networkProtocolVersion(() -> PROTOCOL_VERSION)
            .clientAcceptedVersions(version -> PROTOCOL_VERSION.equals(version))
            .serverAcceptedVersions(version -> PROTOCOL_VERSION.equals(version))
            .simpleChannel();

    public static void init() {
        // Server to client packs
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientTestPacket.class, ClientTestPacket::encode, ClientTestPacket::decode, ClientTestPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundSupplyChestPacket.class, ClientboundSupplyChestPacket::encode, ClientboundSupplyChestPacket::decode, ClientboundSupplyChestPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundWorldDominionPacket.class, ClientboundWorldDominionPacket::encode, ClientboundWorldDominionPacket::decode, ClientboundWorldDominionPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundAddonDataPacket.class, ClientboundAddonDataPacket::encode, ClientboundAddonDataPacket::decode, ClientboundAddonDataPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundSensingPacket.class, ClientboundSensingPacket::encode, ClientboundSensingPacket::decode, ClientboundSensingPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundThreatDropsPacket.class, ClientboundThreatDropsPacket::encode, ClientboundThreatDropsPacket::decode, ClientboundThreatDropsPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundSizePacket.class, ClientboundSizePacket::encode, ClientboundSizePacket::decode, ClientboundSizePacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundOreSensePacket.class, ClientboundOreSensePacket::encode, ClientboundOreSensePacket::decode, ClientboundOreSensePacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundOreVeinPacket.class, ClientboundOreVeinPacket::encode, ClientboundOreVeinPacket::decode, ClientboundOreVeinPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundRevealPacket.class, ClientboundRevealPacket::encode, ClientboundRevealPacket::decode, ClientboundRevealPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundFriendsPacket.class, ClientboundFriendsPacket::encode, ClientboundFriendsPacket::decode, ClientboundFriendsPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundCameraPacket.class, ClientboundCameraPacket::encode, ClientboundCameraPacket::decode, ClientboundCameraPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundMorphPacket.class, ClientboundMorphPacket::encode, ClientboundMorphPacket::decode, ClientboundMorphPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundMindTimerPacket.class, ClientboundMindTimerPacket::encode, ClientboundMindTimerPacket::decode, ClientboundMindTimerPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundFriendNoticePacket.class, ClientboundFriendNoticePacket::encode, ClientboundFriendNoticePacket::decode, ClientboundFriendNoticePacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundAuraCodePacket.class, ClientboundAuraCodePacket::encode, ClientboundAuraCodePacket::decode, ClientboundAuraCodePacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundHengePacket.class, ClientboundHengePacket::encode, ClientboundHengePacket::decode, ClientboundHengePacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundPhasingPacket.class, ClientboundPhasingPacket::encode, ClientboundPhasingPacket::decode, ClientboundPhasingPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundGenjutsuTimerPacket.class, ClientboundGenjutsuTimerPacket::encode, ClientboundGenjutsuTimerPacket::decode, ClientboundGenjutsuTimerPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundBeastCarryPacket.class, ClientboundBeastCarryPacket::encode, ClientboundBeastCarryPacket::decode, ClientboundBeastCarryPacket.Handler::handle);

        // Client to server packets
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerJutsuCastingPacket.class, ServerJutsuCastingPacket::encode, ServerJutsuCastingPacket::decode, ServerJutsuCastingPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerAbilityActivatePacket.class, ServerAbilityActivatePacket::encode, ServerAbilityActivatePacket::decode, ServerAbilityActivatePacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerAbilityChannelPacket.class, ServerAbilityChannelPacket::encode, ServerAbilityChannelPacket::decode, ServerAbilityChannelPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerToggleNinjaPacket.class, ServerToggleNinjaPacket::encode, ServerToggleNinjaPacket::decode, ServerToggleNinjaPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerSupplyChestScrollPacket.class, ServerSupplyChestScrollPacket::encode, ServerSupplyChestScrollPacket::decode, ServerSupplyChestScrollPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerboundSizeScrollPacket.class, ServerboundSizeScrollPacket::encode, ServerboundSizeScrollPacket::decode, ServerboundSizeScrollPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerUnlockSkillPacket.class, ServerUnlockSkillPacket::encode, ServerUnlockSkillPacket::decode, ServerUnlockSkillPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerBuySkillPointsPacket.class, ServerBuySkillPointsPacket::encode, ServerBuySkillPointsPacket::decode, ServerBuySkillPointsPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerFriendActionPacket.class, ServerFriendActionPacket::encode, ServerFriendActionPacket::decode, ServerFriendActionPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerWorldDominionPacket.class, ServerWorldDominionPacket::encode, ServerWorldDominionPacket::decode, ServerWorldDominionPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerToggleAbilityDisabledPacket.class, ServerToggleAbilityDisabledPacket::encode, ServerToggleAbilityDisabledPacket::decode, ServerToggleAbilityDisabledPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerboundMindAbilityPacket.class, ServerboundMindAbilityPacket::encode, ServerboundMindAbilityPacket::decode, ServerboundMindAbilityPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerSentrySealNamePacket.class, ServerSentrySealNamePacket::encode, ServerSentrySealNamePacket::decode, ServerSentrySealNamePacket.Handler::handle);

        // Packets added after the 1.0.0 layout. Always append here, never insert above: ids are
        // assigned by position, so an insertion in the middle silently renumbers every packet after
        // it. Bump PROTOCOL_VERSION when this block changes.
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundKamuiFriendsPacket.class, ClientboundKamuiFriendsPacket::encode, ClientboundKamuiFriendsPacket::decode, ClientboundKamuiFriendsPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), SyncSenriganStructuresPacket.class, SyncSenriganStructuresPacket::encode, SyncSenriganStructuresPacket::decode, SyncSenriganStructuresPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerKamuiTravelPacket.class, ServerKamuiTravelPacket::encode, ServerKamuiTravelPacket::decode, ServerKamuiTravelPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundOrbStatePacket.class, ClientboundOrbStatePacket::encode, ClientboundOrbStatePacket::decode, ClientboundOrbStatePacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), KamuiVortexS2CPacket.class, KamuiVortexS2CPacket::encode, KamuiVortexS2CPacket::decode, KamuiVortexS2CPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerboundTargetLockPacket.class, ServerboundTargetLockPacket::encode, ServerboundTargetLockPacket::decode, ServerboundTargetLockPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerSupplyChestShiftPacket.class, ServerSupplyChestShiftPacket::encode, ServerSupplyChestShiftPacket::decode, ServerSupplyChestShiftPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundPaperBombOwnersPacket.class, ClientboundPaperBombOwnersPacket::encode, ClientboundPaperBombOwnersPacket::decode, ClientboundPaperBombOwnersPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundEnemyChakraPacket.class, ClientboundEnemyChakraPacket::encode, ClientboundEnemyChakraPacket::decode, ClientboundEnemyChakraPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundSenriganPossessionPacket.class, ClientboundSenriganPossessionPacket::encode, ClientboundSenriganPossessionPacket::decode, ClientboundSenriganPossessionPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundGreatRegenPacket.class, ClientboundGreatRegenPacket::encode, ClientboundGreatRegenPacket::decode, ClientboundGreatRegenPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundKamuiTravelMarkersPacket.class, ClientboundKamuiTravelMarkersPacket::encode, ClientboundKamuiTravelMarkersPacket::decode, ClientboundKamuiTravelMarkersPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerKamuiMarkerPacket.class, ServerKamuiMarkerPacket::encode, ServerKamuiMarkerPacket::decode, ServerKamuiMarkerPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerSupplyChestViewPacket.class, ServerSupplyChestViewPacket::encode, ServerSupplyChestViewPacket::decode, ServerSupplyChestViewPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundSupplyChestContentsPacket.class, ClientboundSupplyChestContentsPacket::encode, ClientboundSupplyChestContentsPacket::decode, ClientboundSupplyChestContentsPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerSupplyChestTextsPacket.class, ServerSupplyChestTextsPacket::encode, ServerSupplyChestTextsPacket::decode, ServerSupplyChestTextsPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundImpureSummonTimerPacket.class, ClientboundImpureSummonTimerPacket::encode, ClientboundImpureSummonTimerPacket::decode, ClientboundImpureSummonTimerPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundRasenganPacket.class, ClientboundRasenganPacket::encode, ClientboundRasenganPacket::decode, ClientboundRasenganPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ClientboundChakraThreadPacket.class, ClientboundChakraThreadPacket::encode, ClientboundChakraThreadPacket::decode, ClientboundChakraThreadPacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerBountyRemovePacket.class, ServerBountyRemovePacket::encode, ServerBountyRemovePacket::decode, ServerBountyRemovePacket.Handler::handle);
        NARUTO_CHANNEL.registerMessage(getPacketID(), ServerBountyAbandonPacket.class, ServerBountyAbandonPacket::encode, ServerBountyAbandonPacket::decode, ServerBountyAbandonPacket.Handler::handle);
    }

    private static int packetId = 0;
    /**
     * When called grabs a new packet id and increments.
     *
     * <p>Ids are positional, so the order of the {@code registerMessage} calls in {@link #init()} is
     * part of the wire format: append new packets at the end. Both sides are kept in lockstep by
     * {@link #PROTOCOL_VERSION}, which a channel refuses to open when it does not match.</p>
     */
    private static int getPacketID() {
        return packetId++;
    }

    public void send(net.minecraftforge.network.PacketDistributor.PacketTarget target, Object msg) {
        NARUTO_CHANNEL.send(target, msg);
    }

    public static void sendToServer(Object obj) {
        NARUTO_CHANNEL.sendToServer(obj);
    }

    // These are for handling from server side to players.
    public static void sendToPlayer(Object obj, ServerPlayer player) {
        NARUTO_CHANNEL.sendTo(obj, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    public static void sentToTrackingAndSelf(Object obj, ServerPlayer player) {
        NARUTO_CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), obj);
    }

    public static void sentToTracking(Object obj, Entity entity) {
        NARUTO_CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity), obj);
    }

}
