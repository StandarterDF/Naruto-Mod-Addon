package com.sekwah.narutoaddon.client;

import com.sekwah.narutoaddon.bounty.BountyContract;
import com.sekwah.narutoaddon.bounty.BountyData;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.ChakraCompassItem;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.item.NinjaTabletItem;
import net.minecraft.client.renderer.item.CompassItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * Item model properties the mod needs on the client.
 *
 * <p>Kept separate from screens so the compass can be given its needle without a GUI being
 * involved. Only ever called from client setup.</p>
 */
public final class NarutoClientItems {

    private NarutoClientItems() {
    }

    public static void register() {
        // The compass needle is not reimplemented here: vanilla's own angle function is reused with
        // our binding as its target, so the needle points exactly like a lodestone compass would.
        // While the other hand carries the ninja tablet, point at the nearest active bounty instead.
        ItemProperties.register(NarutoItems.CHAKRA_COMPASS.get(), new ResourceLocation("angle"),
                new CompassItemPropertyFunction((level, stack, entity) ->
                        compassTarget(level, stack, entity)));
    }

    @Nullable
    private static GlobalPos compassTarget(@Nullable Level level, ItemStack stack, @Nullable Entity holder) {
        if (holder instanceof Player player) {
            GlobalPos contractTarget = activeContractTarget(level, player);
            if (contractTarget != null) {
                return contractTarget;
            }
        }
        return ChakraCompassItem.getTarget(stack);
    }

    @Nullable
    private static GlobalPos activeContractTarget(@Nullable Level level, Player player) {
        if (level == null || !holdsTabletWithCompass(player)) {
            return null;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return null;
        }
        BountyData bounties = data.getBountyData();
        String currentDimension = player.level().dimension().location().toString();
        BountyContract best = null;
        double bestDistance = Double.MAX_VALUE;
        BountyContract fallback = null;
        double fallbackDistance = Double.MAX_VALUE;
        for (BountyContract contract : bounties.getContracts()) {
            if (!contract.isActive()) {
                continue;
            }
            double dx = contract.getX() + 0.5d - player.getX();
            double dz = contract.getZ() + 0.5d - player.getZ();
            double distance = dx * dx + dz * dz;
            if (currentDimension.equals(contract.getDimension())) {
                if (distance < bestDistance) {
                    best = contract;
                    bestDistance = distance;
                }
            } else if (distance < fallbackDistance) {
                fallback = contract;
                fallbackDistance = distance;
            }
        }
        BountyContract chosen = best != null ? best : fallback;
        if (chosen == null) {
            return null;
        }
        ResourceLocation dimensionId = ResourceLocation.tryParse(chosen.getDimension());
        if (dimensionId == null) {
            return null;
        }
        return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimensionId),
                new BlockPos(chosen.getX(), chosen.getY(), chosen.getZ()));
    }

    private static boolean holdsTabletWithCompass(Player player) {
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        boolean mainCompass = main.is(NarutoItems.CHAKRA_COMPASS.get());
        boolean offCompass = off.is(NarutoItems.CHAKRA_COMPASS.get());
        return (mainCompass && NinjaTabletItem.isTablet(off))
                || (offCompass && NinjaTabletItem.isTablet(main));
    }
}
