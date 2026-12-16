package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.world.PaperBombOwners;
import com.sekwah.narutomod.block.weapons.PaperBombBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Lets a player walk over the paper bombs they planted without setting them off.
 *
 * <p>The base block detonates from {@code entityInside} as soon as any entity overlaps its tiny
 * floor shape, which is why a placer stepping on their own bomb triggered it and only the blast
 * damage was spared by {@code PaperBombPlacerEvents}. The owner of the block is recorded in
 * {@link PaperBombOwners}; when that same player enters the block, the trigger is cancelled so
 * the bomb stays planted. Every other entity - other players, mobs, projectiles - still reaches
 * the base handler and sets the bomb off as before.</p>
 */
@Mixin(PaperBombBlock.class)
public abstract class PaperBombOwnerStepMixin {

    // The target is a base-mod class (not in the Minecraft mapping set), so the refmap cannot
    // reliably bridge the readable name and the SRG name. Both spellings are listed, exactly like
    // PaperBombHiddenMixin: the deobfuscated workspace has entityInside, a published jar has
    // m_7892_, and require = 0 lets the absent spelling be skipped.
    @Inject(method = {"entityInside", "m_7892_"}, at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void narutoaddon$letOwnerWalkOver(BlockState state, Level level, BlockPos pos,
                                              Entity entity, CallbackInfo ci) {
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(entity instanceof Player player)) {
            return;
        }
        UUID owner = PaperBombOwners.get(serverLevel).ownerOf(pos);
        if (owner != null && owner.equals(player.getUUID())) {
            ci.cancel();
        }
    }
}
