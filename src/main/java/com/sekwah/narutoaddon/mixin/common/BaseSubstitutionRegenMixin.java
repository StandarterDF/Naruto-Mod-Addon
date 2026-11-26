package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.skills.SkillEffect;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.world.entity.player.Player;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Speeds up the base substitution refund with the tree's substitution-regeneration node.
 *
 * <p>The base mod regenerates substitutions in its own server tick with a single configured step:</p>
 *
 * <pre>
 *     // NinjaData#updateDataServer(Player), called once per tick
 *     this.substitutions += NarutoConfig.substitutionRegenRate;
 *     this.substitutions = Math.min(Math.max(this.substitutions, 0), this.maxSubstitutions);
 * </pre>
 *
 * <p>{@code NarutoConfig} is a global static config, so every player on the server gets the same
 * rate and the addon's {@code SkillEffect.SUBSTITUTION_REGEN} node ({@code endurance_regen},
 * {@code +0.3}) had no reader at all: learning it changed nothing.</p>
 *
 * <p>The redirect replaces only the value read from that field, multiplying it by
 * {@code 1 + SkillTree.bonus(...)} for the player being ticked. The base's own clamp on the next
 * line still runs on the result, so the substitution bar continues to stop at the base ceiling
 * (raised for this player by {@code BaseNinjaDataCapacityMixin}) and can never go negative or
 * above its maximum. The configured rate is left untouched, so other listeners of the same config
 * field, other players and the config reload itself are unaffected.</p>
 */
@Mixin(com.sekwah.narutomod.capabilities.NinjaData.class)
public abstract class BaseSubstitutionRegenMixin {

    // remap = false: the target is the base mod, whose classes are not in this workspace's
    // mapping set (same rule as BaseNinjaDataCapacityMixin and KeyHandlerMixin).
    @Redirect(
            method = "updateDataServer",
            at = @At(
                    value = "FIELD",
                    opcode = Opcodes.GETSTATIC,
                    target = "Lcom/sekwah/narutomod/config/NarutoConfig;substitutionRegenRate:F"
            ),
            remap = false
    )
    private float narutoaddon$substitutionRegenRate(Player player) {
        float rate = com.sekwah.narutomod.config.NarutoConfig.substitutionRegenRate;
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (data == null) {
            return rate;
        }
        float bonus = SkillTree.bonus(data.getSkillData().getUnlocked(),
                SkillEffect.SUBSTITUTION_REGEN);
        if (bonus <= 0.0f) {
            return rate;
        }
        return rate * (1.0f + bonus);
    }
}
