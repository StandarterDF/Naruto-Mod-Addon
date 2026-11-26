package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import com.sekwah.narutoaddon.capabilities.size.EntitySize;
import net.minecraft.world.entity.player.Player;

/**
 * How much a player's body is stretched to fit the mob whose body they are wearing, on the server.
 *
 * <p>The model itself is the mob's, drawn in the player's place; the server hitbox has to follow, or
 * a chicken-sized ninja would stand in a two-metre box. The client does not read the session: the
 * server broadcasts one combined scale per entity id through the ordinary size packet, which
 * already knows how to rebuild the hitbox, camera height and third-person distance. Keeping one
 * path for both the size technique and a worn body is what keeps the camera from being left behind
 * when the body is given back, and it is also why one player can now see another's real size.
 *
 * <p>On the client {@link #of(Player)} answers 1: {@link EntitySize#get(Player)} already carries the
 * combined value from that packet, so adding the morph a second time would double it.
 */
public final class MorphScale {

    private MorphScale() {
    }

    public static float of(Player player) {
        if (player == null || player.level().isClientSide()) {
            return 1.0f;
        }
        return MindTransferManager.scaleOf(player);
    }

    /**
     * The scale the body is drawn and collided with: the size dial multiplied by the worn body on
     * the server, and the already-combined broadcast value on the client.
     */
    public static float combined(Player player) {
        if (player == null) {
            return EntitySize.DEFAULT;
        }
        return EntitySize.get(player) * of(player);
    }
}
