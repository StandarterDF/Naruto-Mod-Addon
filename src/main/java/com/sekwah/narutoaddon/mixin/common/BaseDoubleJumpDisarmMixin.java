package com.sekwah.narutoaddon.mixin.common;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the base mod's own double jump from firing alongside this mod's copy of it.
 *
 * <p>The base mod arms its jump flag on every tick the caster stands on the ground, and its own
 * client mixin - {@code com.sekwah.narutomod.mixin.client.LocalPlayerMixin}, which lives in the base
 * jar and cannot be removed from here - turns that flag into a lift plus a cast of
 * {@code narutomod:double_jump}. This mod has the same feature written again
 * ({@code mixin/client/LocalPlayerMixin} and the {@code narutoaddon:double_jump} ability, which is
 * the gated one: skill tree node, chakra and stamina cost, mastery credit, the endurance branch's
 * extra lift). Both mixins inject at the same instruction in {@code LocalPlayer#aiStep} and read two
 * <em>different</em> flags - the base capability's own {@code DoubleJumpData} and the one this mod
 * keeps - so one airtime produced two casts: two boosts, two sounds, twice the cost, and the jump
 * was available to ninjas who never bought the tree's node.</p>
 *
 * <p>Disarming the base's flag on its own server tick is what leaves exactly one trigger. The flag is
 * set true in two places - at the tail of {@code updateDataServer} when the caster is on the ground,
 * and by the base's {@code WaterWalkAbility} when its steady water-walk check passes - and is never
 * written to the save file, so a tail injection on {@code updateDataServer} clears it every server
 * tick and disarms both writers;
 * the client sees the false through the base's sync tracker ({@code equals} compares exactly this
 * field) and its mixin stops firing. The base's {@code DoubleJumpAbility} stays registered - nothing
 * else in the base casts it, the combo map has no entry for it - it simply has no flag to pass its
 * own cost check.</p>
 */
@Mixin(com.sekwah.narutomod.capabilities.NinjaData.class)
public abstract class BaseDoubleJumpDisarmMixin {

    // remap = false throughout: this mixin targets the base mod, whose class and field names are its
    // own and are not touched by the reobfuscation (see BaseArmorMaterialRepairMixin for the case
    // where the name does move).
    @Shadow(remap = false)
    private com.sekwah.narutomod.capabilities.DoubleJumpData doubleJumpData;

    @Inject(method = "updateDataServer", at = @At("TAIL"), remap = false)
    private void narutoaddon$disarmBaseDoubleJump(Player player, CallbackInfo ci) {
        this.doubleJumpData.canDoubleJumpServer = false;
    }
}
