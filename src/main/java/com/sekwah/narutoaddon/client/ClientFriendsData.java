package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.network.s2c.ClientboundFriendNoticePacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundFriendsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.UUID;

/**
 * The client's copy of the friends picture, filled by {@link ClientboundFriendsPacket}.
 *
 * <p>Only the screen reads it, so there is no per-tick work here. Notices are turned into chat lines
 * and, for a new request, a toast, which is what makes a request visible without opening the menu:
 * the player sees "X wants to add you as a friend" wherever they are.</p>
 *
 * <p>The picture belongs to one connection, so it is dropped when the client leaves the server and
 * when the client body is replaced (a respawn or a dimension change). The server answers the latter
 * with a fresh picture; without the drop, a list from the previous server would be shown instead.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientFriendsData {

    private static List<ClientboundFriendsPacket.Entry> friends = List.of();
    private static List<ClientboundFriendsPacket.Entry> incoming = List.of();
    private static List<ClientboundFriendsPacket.Entry> outgoing = List.of();

    /** Bumped on every change, so an open screen notices that the lists may have shrunk. */
    private static int revision;

    private ClientFriendsData() {
    }

    public static void apply(ClientboundFriendsPacket packet) {
        friends = List.copyOf(packet.friends());
        incoming = List.copyOf(packet.incoming());
        outgoing = List.copyOf(packet.outgoing());
        revision++;
    }

    /** Forgets everything, so no list survives a disconnect or the replacement of the client body. */
    public static void clear() {
        friends = List.of();
        incoming = List.of();
        outgoing = List.of();
        revision++;
    }

    /** @return a counter that changes whenever any of the three lists changes. */
    public static int revision() {
        return revision;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void onPlayerCloned(ClientPlayerNetworkEvent.Clone event) {
        clear();
    }

    public static List<ClientboundFriendsPacket.Entry> friends() {
        return friends;
    }

    public static List<ClientboundFriendsPacket.Entry> incoming() {
        return incoming;
    }

    public static List<ClientboundFriendsPacket.Entry> outgoing() {
        return outgoing;
    }

    public static boolean hasIncoming() {
        return !incoming.isEmpty();
    }

    public static void notice(byte type, String name) {
        Minecraft minecraft = Minecraft.getInstance();
        String key = switch (type) {
            case ClientboundFriendNoticePacket.REQUEST -> "naruto.friends.chat.request";
            case ClientboundFriendNoticePacket.ACCEPTED -> "naruto.friends.chat.accepted";
            case ClientboundFriendNoticePacket.DECLINED -> "naruto.friends.chat.declined";
            case ClientboundFriendNoticePacket.REMOVED -> "naruto.friends.chat.removed";
            case ClientboundFriendNoticePacket.CANCELLED -> "naruto.friends.chat.cancelled";
            default -> null;
        };
        if (key != null) {
            minecraft.gui.getChat().addMessage(Component.translatable(key, name));
        }
        if (type == ClientboundFriendNoticePacket.REQUEST) {
            SystemToast.add(minecraft.getToasts(), SystemToast.SystemToastIds.TUTORIAL_HINT,
                    Component.translatable("naruto.friends.toast.request.title"),
                    Component.translatable("naruto.friends.toast.request.body", name));
        }
    }

    /** @return whether this uuid is already on the friends list, used to colour rows. */
    public static boolean isFriend(UUID id) {
        for (ClientboundFriendsPacket.Entry entry : friends) {
            if (entry.id().equals(id)) {
                return true;
            }
        }
        return false;
    }
}
