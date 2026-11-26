package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.bridge.AbilityProxy;
import com.sekwah.narutoaddon.bridge.ChannelEnd;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Refuses to open a channel for an addon technique the caster may not use.
 *
 * <p>The addon's own channel packet checks the tree node, the eye and the menu switch before it lets
 * a hold start, but the base mod's packet - the road a key combo takes - has none of that: it goes
 * straight to {@code NinjaData#setCurrentlyChanneledAbility}. Nothing was checking the start there,
 * and the first upkeep tick is too late to matter: the base's loop treats a failed {@code handleCost}
 * as "the chakra ran out" and hands the hold to {@code performServer} anyway, so the technique went
 * off one tick after being refused. That is how Chibaku Tensei could be cast with the technique
 * unlearned and no Rinnegan open: the channel started, the upkeep refused it, and the ball was built
 * from the refusal.</p>
 *
 * <p>The gate here only wraps our own techniques ({@link AbilityProxy}); the base's own are left
 * exactly as they were. Cancelling keeps the player where they were, with the refusal message the
 * addon's {@code CastGate} wrote on the action bar.</p>
 */
@Mixin(com.sekwah.narutomod.capabilities.NinjaData.class)
public abstract class BaseChannelStartGateMixin {

    @Shadow(remap = false)
    private ResourceLocation currentlyChanneled;

    @Shadow(remap = false)
    private int ticksChanneled;

    // remap = false: the target is the base mod's own class, whose names are not reobfuscated.
    @Inject(method = "setCurrentlyChanneledAbility", at = @At("HEAD"), cancellable = true, remap = false)
    private void narutoaddon$refuseLockedChannel(Player player,
                                                 com.sekwah.narutomod.abilities.Ability ability,
                                                 CallbackInfo ci) {
        // Only a start is gated: a null here is the hold ending, which must always be allowed so a
        // caster can never be stuck inside a channel they are not allowed to run.
        if (ability == null || player == null || player.level().isClientSide) {
            return;
        }
        if (!(ability instanceof AbilityProxy proxy)) {
            return;
        }
        // A second mind-transfer combo while wearing another body is the way back, not a new
        // cast. It is handled before the ordinary gates so nothing (an eye, a seal, a disabled
        // row) can keep the caster trapped inside the body.
        if (proxy.getDelegate() instanceof com.sekwah.narutoaddon.abilities.jutsus.MindTransferAbility
                && com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager.isControlling(player)) {
            com.sekwah.narutoaddon.abilities.mindtransfer.MindTransferManager.end(player.getUUID());
            ci.cancel();
            return;
        }
        if (!proxy.allowsStart(player, (com.sekwah.narutomod.capabilities.INinjaData) (Object) this)) {
            ci.cancel();
        }
    }

    /**
     * Closes a channel that ended for a server-side reason without the base's generic "you stopped
     * holding" line.
     *
     * <p>The base has a single close path for every reason: the player let go, the upkeep could not
     * be paid, a target vanished, the technique finished itself. Its message names the first reason
     * unconditionally and lands on the action bar in the same tick as the real refusal, replacing it.
     * When the addon marked the close as its own (see {@link ChannelEnd}) the state is cleared here
     * exactly as the base would have done, only without the message.</p>
     */
    @Inject(method = "setCurrentlyChanneledAbility", at = @At("HEAD"), cancellable = true, remap = false)
    private void narutoaddon$silenceServerEnd(Player player,
                                             com.sekwah.narutomod.abilities.Ability ability,
                                             CallbackInfo ci) {
        if (ability != null || player == null || player.level().isClientSide) {
            return;
        }
        if (!ChannelEnd.consume(player)) {
            return;
        }
        // Same clearing the base does for a null ability, minus the "you stopped holding" message.
        this.currentlyChanneled = null;
        this.ticksChanneled = 0;
        ci.cancel();
    }
}
