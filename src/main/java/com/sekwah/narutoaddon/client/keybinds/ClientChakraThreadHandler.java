package com.sekwah.narutoaddon.client.keybinds;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraThreadAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.ClientChakraThreadPhysics;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.c2s.ServerAbilityChannelPacket;
import com.sekwah.narutoaddon.network.c2s.ServerboundTargetLockPacket;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Drives the chakra thread from its own key.
 *
 * <p>The thread is a channel, so the key is read as two edges rather than as a cast: the first tick
 * it is down starts the hold, and the tick it comes back up stops it. The server validates the
 * unlock, the eye and the current channel exactly as it does for the combo path, so this handler
 * only translates a key into the same packets the combo used to send. Opening a screen releases the
 * key on the client, which is why the held state is tracked separately from {@code isDown()}: a
 * caster who presses the inventory key mid-throw should not keep paying for a thread they can no
 * longer aim.</p>
 *
 * <p>On the press frame the handler also runs the same aim ray as the server ({@link Targeting})
 * using the local eye and view rotation, starts a provisional rope immediately and sends the block
 * point with the START packet. Without that the rope waited a full round trip for the server to
 * resolve an aim from its already-lagging position and rotation, so a thread thrown in flight
 * often latched behind or beside the caster. The server re-validates the point (range, visible
 * block face) before using it, and the local rope is provisional until the server answers.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientChakraThreadHandler {

    private static final ResourceLocation CHAKRA_THREAD = new ResourceLocation(NarutoAddonMod.MOD_ID, "chakra_thread");

    /** Whether the previous tick saw the key held with no screen open. */
    private static boolean wasHeld;

    private ClientChakraThreadHandler() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            if (wasHeld) {
                ClientChakraThreadPhysics.onKeyReleased(null);
            }
            wasHeld = false;
            return;
        }
        boolean held = minecraft.screen == null && AddonKeyMappings.CHAKRA_THREAD.isDown();
        if (held == wasHeld) {
            return;
        }
        wasHeld = held;
        if (!held) {
            // Release the local rope before the server answers: a swing keeps its momentum, a reel
            // bleeds it so the caster does not slam into the wall.
            ClientChakraThreadPhysics.onKeyReleased(minecraft.player);
            PacketHandler.sendToServer(new ServerAbilityChannelPacket(CHAKRA_THREAD,
                    ServerAbilityChannelPacket.ChannelStatus.STOP));
            return;
        }
        Vec3 anchor = beginLocalThread(minecraft.player);
        PacketHandler.sendToServer(new ServerAbilityChannelPacket(CHAKRA_THREAD,
                ServerAbilityChannelPacket.ChannelStatus.START, anchor));
    }

    /**
     * Resolves the press-frame aim locally. A caught creature keeps using the server-side pull,
     * while a block starts the local rope at once and returns its anchor as a hint for the START
     * packet. Chakra and other gates stay server-side; a refused start drops the provisional rope.
     */
    @Nullable
    private static Vec3 beginLocalThread(Player player) {
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !ninjaData.isNinjaModeEnabled()
                || !AbilityUnlocks.isUnlocked(ninjaData, ChakraThreadAbility.ID)
                || ninjaData.isAbilityDisabled(ChakraThreadAbility.ID)) {
            PacketHandler.sendToServer(new ServerboundTargetLockPacket((UUID) null));
            return null;
        }
        double range = ChakraThreadAbility.rangeFor(ninjaData);
        Entity looked = Targeting.softTarget(player, range, e -> e instanceof LivingEntity);
        if (looked instanceof LivingEntity living && ChakraThreadAbility.canCatch(player, living)) {
            PacketHandler.sendToServer(new ServerboundTargetLockPacket(living.getUUID()));
            return null;
        }
        PacketHandler.sendToServer(new ServerboundTargetLockPacket((UUID) null));
        BlockHitResult hit = Targeting.lookedAtBlock(player, range);
        if (hit == null) {
            return null;
        }
        Vec3 anchor = hit.getLocation();
        Vec3 centre = player.position().add(0.0d, player.getBbHeight() * 0.5d, 0.0d);
        ClientChakraThreadPhysics.beginLocal(anchor, centre.distanceTo(anchor),
                ChakraThreadAbility.ropeScaleFor(ninjaData));
        return anchor;
    }
}
