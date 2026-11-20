package com.sekwah.narutoaddon.mixin.common;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.HashSet;

/**
 * Gives the base mod's toggle loop a copy of the stance set so it cannot blow up under its own feet.
 *
 * <p>The base ticks every stance with {@code data.getToggleAbilityData().getAbilitiesHashSet()
 * .forEach(...)}, and inside that loop a stance that can no longer pay is ended with
 * {@code removeAbilityEnded} - which removes the very entry being iterated. {@code HashSet} does not
 * tolerate that, so the first refused upkeep throws {@code ConcurrentModificationException} and takes
 * the server down ("Ticking player", {@code NinjaCapabilityHandler.lambda$onPlayerUpdate$2}). The
 * addon makes it much easier to hit, because its stances - eyes, cloaks, Sage Mode, flight - cost
 * chakra every tick and are meant to be refused when the bar runs dry.</p>
 *
 * <p>The redirect hands both loops (server and client) a snapshot of the set per tick. Ending a
 * stance still removes the real entry, because the removal goes through the toggle data's own
 * method; only the iteration is protected. The getter itself is deliberately left alone: the base's
 * own sync tracker writes the decoded set back through it, so a copy returned from there would break
 * synchronization.</p>
 */
@Mixin(targets = "com.sekwah.narutomod.capabilities.NinjaCapabilityHandler")
public class BaseToggleLoopSnapshotMixin {

    /**
     * Both loops in the base's tick live in one compiled lambda, so the two calls are told apart by
     * ordinal: the first is the server half, the second the client half.
     *
     * <p>No {@code require = 0} here on purpose: if a future base build renames the lambda, the addon
     * should refuse to start and be updated rather than come up quietly with the crash still in it.</p>
     */
    @Redirect(method = "lambda$onPlayerUpdate$2", remap = false,
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lcom/sekwah/narutomod/capabilities/toggleabilitydata/ToggleAbilityData;getAbilitiesHashSet()Ljava/util/HashSet;"))
    private static HashSet<ResourceLocation> narutoaddon$snapshotForServerTick(
            com.sekwah.narutomod.capabilities.toggleabilitydata.ToggleAbilityData data) {
        return new HashSet<>(data.getAbilitiesHashSet());
    }

    /** The client half of the same tick, which walks the same set one stance at a time. */
    @Redirect(method = "lambda$onPlayerUpdate$2", remap = false,
            at = @At(value = "INVOKE", ordinal = 1,
                    target = "Lcom/sekwah/narutomod/capabilities/toggleabilitydata/ToggleAbilityData;getAbilitiesHashSet()Ljava/util/HashSet;"))
    private static HashSet<ResourceLocation> narutoaddon$snapshotForClientTick(
            com.sekwah.narutomod.capabilities.toggleabilitydata.ToggleAbilityData data) {
        return new HashSet<>(data.getAbilitiesHashSet());
    }
}
