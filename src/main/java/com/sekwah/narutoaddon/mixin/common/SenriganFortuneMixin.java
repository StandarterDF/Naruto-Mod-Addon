package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.config.NarutoConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Passive effect of the Senrigan stance "Luck's Gaze": grants Fortune III to
 * block drops while the stance is open. A tool that already carries Fortune III or better needs no
 * help and is left alone.
 *
 * <p>The drops are computed here rather than by calling {@link Block#getDrops} with the lucky copy.
 * That static method is the very one this mixin hooks, so calling it re-entered the hook, and when
 * the copy did not read back as Fortune III (a bare hand: {@code ItemStack.EMPTY} cannot carry the
 * enchantment) the nested call kept injecting itself until the server stack overflowed - the crash
 * on breaking a block while a mind transfer had stashed the caster's inventory away. Building the
 * loot params directly skips the hooked method and cannot recurse.</p>
 */
@Mixin(Block.class)
public class SenriganFortuneMixin {

    @Inject(method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;",
            at = @At("HEAD"), cancellable = true)
    private static void narutoaddon$fortune(BlockState state, ServerLevel level, BlockPos pos,
                                            BlockEntity blockEntity, Entity entity, ItemStack tool,
                                            CallbackInfoReturnable<List<ItemStack>> cir) {
        if (!(entity instanceof ServerPlayer player)) return;
        if (!NarutoConfig.senriganEnabled) return;
        // A bare hand has no tool to imbue: ItemStack.EMPTY is a singleton and an enchantment put on
        // it is both unreadable and shared with every empty stack in the game. Fortune would change
        // nothing there anyway, since blocks that drop with a tool need it in hand to drop at all.
        if (tool.isEmpty()) return;
        if (EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE, tool) >= 3) return;
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (ninjaData == null || !SenriganAbility.isActive(ninjaData)) return;
        ItemStack lucky = tool.copy();
        lucky.enchant(Enchantments.BLOCK_FORTUNE, 3);
        // Same parameter set as the vanilla overload, only without going through the hooked method.
        LootParams.Builder builder = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.TOOL, lucky)
                .withOptionalParameter(LootContextParams.THIS_ENTITY, player)
                .withOptionalParameter(LootContextParams.BLOCK_ENTITY, blockEntity);
        cir.setReturnValue(state.getDrops(builder));
    }
}
