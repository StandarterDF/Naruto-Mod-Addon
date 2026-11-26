package com.sekwah.narutoaddon.mixin.common;

import com.sekwah.narutoaddon.events.SenriganThreatEvents;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

/**
 * Puts a body's read fate into the loot roll itself, not into the drops afterwards.
 *
 * <p>Replacing the drops once they exist ({@code LivingDropsEvent}) is too late: other mods hand loot
 * out earlier, inside {@code LootTable#getRandomItems} - the pack's telekinesis enchantment moves the
 * generated stacks straight into the killer's inventory there. A fate applied afterwards therefore
 * arrived as a second, different pile while the player had already been given the vanilla roll.</p>
 *
 * <p>So the fate replaces the roll at its very top: the private
 * {@code getRandomItems(LootContext)} hands back the card's stacks and never reaches the vanilla
 * generation, the stack splitter or the global loot modifiers. Every consumer downstream - vanilla
 * spawning, telekinesis, a clone collector - sees the same stacks the card named.</p>
 *
 * <p>This used to redirect the {@code ForgeHooks#modifyLoot} call instead. That is a trap: the
 * redirect needs {@code remap = false} for the Forge method, and the flag also covers the
 * {@code method} selector of the injection, so the selector was never written into the refmap.
 * In a development game ({@code getRandomItems}) it resolved, in a production game (SRG names,
 * {@code m_230923_}) it did not, the mixin failed to apply and took the whole addon mixin config
 * with it. Injecting at the head of the roll has no mixed-class target at all, so it cannot drift
 * like that. The inject is also marked {@code require = 0}: if a future pack reshapes the roll and the
 * selector stops resolving, the fate feature degrades to vanilla drops instead of taking the whole
 * mixin config - and with it the game - down.</p>
 */
@Mixin(LootTable.class)
public class LootTableFateMixin {

    /**
     * The roll itself. A fate that belongs to the killer is returned as the whole list; the vanilla
     * body of the method (and everything other mods inject into it) is skipped.
     */
    @Inject(method = "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void narutoaddon$fateRoll(LootContext context, CallbackInfoReturnable<ObjectArrayList<ItemStack>> cir) {
        ObjectArrayList<ItemStack> loot = new ObjectArrayList<>();
        if (SenriganThreatEvents.feedFate(context, loot::add)) {
            cir.setReturnValue(loot);
        }
    }

    /**
     * Safety net for whoever rolls a table through the raw entry point rather than the normal one:
     * the fate stacks still go into the sink and the vanilla generation is skipped.
     */
    @Inject(method = "getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"), cancellable = true)
    private void narutoaddon$feedFate(LootContext context, Consumer<ItemStack> sink, CallbackInfo ci) {
        if (SenriganThreatEvents.feedFate(context, sink)) {
            ci.cancel();
        }
    }
}
