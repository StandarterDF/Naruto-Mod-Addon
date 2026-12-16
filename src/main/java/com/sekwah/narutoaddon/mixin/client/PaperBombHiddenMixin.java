package com.sekwah.narutoaddon.mixin.client;

import com.sekwah.narutoaddon.client.ClientPaperBombOwners;
import com.sekwah.narutomod.block.weapons.PaperBombBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the local player's own paper bombs opaque.
 *
 * <p>The base block's {@code animateTick} unconditionally switches any visible bomb to
 * {@code hidden=true} on the client, which is what made a bomb the player had just planted turn
 * translucent in their hands and then pop back to opaque after moving away and reloading the
 * chunk. Cancelling that tick for positions in {@link ClientPaperBombOwners} leaves the owner's
 * copy in the opaque state while every other client keeps the base behaviour.</p>
 */
@Mixin(PaperBombBlock.class)
public abstract class PaperBombHiddenMixin {

    // The target is a base-mod class (not in the Minecraft mapping set), so the refmap cannot
    // reliably bridge the readable name and the SRG name. Both spellings are listed, exactly like
    // BaseArmorMaterialRepairMixin: the deobfuscated workspace has animateTick, a published jar has
    // m_6819_, and require = 0 lets the absent spelling be skipped.
    @Inject(method = {"animateTick", "m_6819_"}, at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void narutoaddon$keepOwnerOpaque(BlockState state, Level level, BlockPos pos,
                                             RandomSource random, CallbackInfo ci) {
        if (ClientPaperBombOwners.isOwned(pos)) {
            ci.cancel();
        }
    }
}
