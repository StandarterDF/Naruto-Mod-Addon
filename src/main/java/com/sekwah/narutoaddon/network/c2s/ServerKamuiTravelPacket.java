package com.sekwah.narutoaddon.network.c2s;

import com.sekwah.narutoaddon.abilities.jutsus.KamuiJutsuAbility;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server word about the Kamui travel menu: either a request to step through to one friend
 * picked in it, or a report that the menu was closed without a pick.
 *
 * <p>Only a request: the server verifies that the menu was opened by a real held cast, that the
 * two players are still friends, that the friend is reachable, and that the caster still has the
 * technique enabled, the eye open and enough chakra before moving anybody. The close report is what
 * lets the window earned by that cast die with the screen instead of surviving as a token that any
 * later packet could spend.</p>
 *
 * <p>Wire format: {@code boolean close}, then the target UUID only when this is a travel
 * selection. The added leading flag changes the payload of an existing packet, so
 * {@code PacketHandler.PROTOCOL_VERSION} has to be bumped with it.</p>
 */
public class ServerKamuiTravelPacket {

    /** Null for a close report: there is nobody to travel to. */
    private final UUID target;
    private final boolean closeMenu;

    public ServerKamuiTravelPacket(UUID target) {
        this(target, false);
    }

    private ServerKamuiTravelPacket(UUID target, boolean closeMenu) {
        this.target = target;
        this.closeMenu = closeMenu;
    }

    /** A report that the screen is gone and the travel window may be forgotten. */
    public static ServerKamuiTravelPacket closeReport() {
        return new ServerKamuiTravelPacket(null, true);
    }

    public ServerKamuiTravelPacket(FriendlyByteBuf buffer) {
        this.closeMenu = buffer.readBoolean();
        this.target = this.closeMenu ? null : buffer.readUUID();
    }

    /** The chosen friend, or null when this packet only reports the menu closing. */
    public UUID target() {
        return this.target;
    }

    public boolean closeMenu() {
        return this.closeMenu;
    }

    public void toBytes(FriendlyByteBuf buffer) {
        buffer.writeBoolean(this.closeMenu);
        if (!this.closeMenu) {
            buffer.writeUUID(this.target);
        }
    }

    public static void encode(ServerKamuiTravelPacket msg, FriendlyByteBuf buffer) {
        msg.toBytes(buffer);
    }

    public static ServerKamuiTravelPacket decode(FriendlyByteBuf buffer) {
        return new ServerKamuiTravelPacket(buffer);
    }

    public static class Handler {
        public static void handle(ServerKamuiTravelPacket msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer player = ctx.get().getSender();
                if (player == null) {
                    return;
                }
                // A close report can only ever drop the sender's own window: it carries no target
                // and touches nobody else's token.
                if (msg.closeMenu()) {
                    KamuiJutsuAbility.closeFriendMenu(player);
                } else if (msg.target() != null) {
                    KamuiJutsuAbility.travelToFriend(player, msg.target());
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }
}
