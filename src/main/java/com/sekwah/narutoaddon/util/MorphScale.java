package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager;
import net.minecraft.world.entity.player.Player;

/**
 * How much a player's body is stretched to fit the mob whose body they are wearing, on the server.
 *
 * <p>The model itself is the mob's, drawn in the player's place; the server hitbox has to follow, or
 * a chicken-sized ninja would stand in a two-metre box. The client does not read this: it is told a
 * single combined scale through the ordinary size packet, which already knows how to rebuild its
 * hitbox, camera height and third-person distance. Keeping one path for both the size technique and
 * a worn body is what keeps the camera from being left behind when the body is given back.</p>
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
}
