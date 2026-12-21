package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ChakraSealBombTrapEntity;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;

/**
 * Chakra Seal Bomb: plants a seal trap on the aimed ground. The trap is armed from the seal held
 * in the main hand - an ordinary Chakra Seal, a Compressed Chakra Seal I or a Compressed Chakra
 * Seal II - consumes exactly one seal and waits for a non-ally to step on it. A player may keep at
 * most eight armed traps at a time; the technique has a one-second cooldown.
 */
public class ChakraSealBombAbility extends Ability implements Ability.Cooldown {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "chakra_seal_bomb");

    public static final int COOLDOWN_TICKS = 20;
    public static final double PLACE_REACH = 8.0d;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public boolean logInChat() {
        return false;
    }

    /** @return 0 ordinary, 1 compressed I, 2 compressed II, or -1 when not holding any seal. */
    public static int tierOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return -1;
        }
        if (stack.is(NarutoItems.COMPRESSED_CHAKRA_SEAL_2.get())) {
            return 2;
        }
        if (stack.is(NarutoItems.COMPRESSED_CHAKRA_SEAL_1.get())) {
            return 1;
        }
        if (stack.is(NarutoItems.CHAKRA_SEAL.get())) {
            return 0;
        }
        return -1;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        int tier = tierOf(player.getMainHandItem());
        if (tier < 0) {
            player.displayClientMessage(Component.translatable("jutsu.fail.chakra_seal_bomb.seal",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (ChakraSealBombTrapEntity.countActive(player) >= ChakraSealBombTrapEntity.MAX_ACTIVE_PER_PLAYER) {
            player.displayClientMessage(Component.translatable("jutsu.fail.chakra_seal_bomb.limit",
                    ChakraSealBombTrapEntity.MAX_ACTIVE_PER_PLAYER).withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!(player.level() instanceof ServerLevel level) || findPlacement(player, level) == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.chakra_seal_bomb.ground",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)
                || !(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        int tier = tierOf(held);
        if (tier < 0) {
            return;
        }
        BlockPos place = findPlacement(player, level);
        if (place == null) {
            return;
        }
        ChakraSealBombTrapEntity trap = new ChakraSealBombTrapEntity(level,
                place.getX() + 0.5d, place.getY() + 0.05d, place.getZ() + 0.5d, tier, player);
        level.addFreshEntity(trap);
        if (level.getServer() != null) {
            com.sekwah.narutoaddon.world.ChakraSealBombTrapIndex.get(level.getServer())
                    .register(player.getUUID(), trap.getUUID());
        }
        if (!player.isCreative()) {
            held.shrink(1);
        }
        player.getInventory().setChanged();
        serverPlayer.inventoryMenu.broadcastChanges();
        level.playSound(null, trap.getX(), trap.getY(), trap.getZ(),
                SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 0.8f, 1.4f);
        level.sendParticles(tier == 2 ? ParticleTypes.PORTAL : ParticleTypes.ENCHANT,
                trap.getX(), trap.getY() + 0.1d, trap.getZ(), tier == 2 ? 20 : 10,
                0.35d, 0.05d, 0.35d, 0.02d);
        if (tier == 2) {
            player.displayClientMessage(Component.translatable("jutsu.chakra_seal_bomb.placed")
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }

    @Override
    public int getCooldown() {
        return COOLDOWN_TICKS;
    }

    /** The one-second placement wait is flat; mastery and mode reductions do not shorten it. */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        ninjaData.getCooldownEvents().put(translationKey, new CooldownTickEvent(COOLDOWN_TICKS));
    }

    /** @return the air block on the aimed surface where the seal can be planted, or null. */
    @Nullable
    private static BlockPos findPlacement(Player player, ServerLevel level) {
        HitResult result = player.pick(PLACE_REACH, 0.0f, false);
        if (!(result instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos place = hit.getBlockPos().relative(hit.getDirection());
        BlockState state = level.getBlockState(place);
        if (!state.isAir() && !state.canBeReplaced()) {
            place = hit.getBlockPos().above();
            state = level.getBlockState(place);
            if (!state.isAir() && !state.canBeReplaced()) {
                return null;
            }
        }
        BlockPos belowPos = place.below();
        BlockState below = level.getBlockState(belowPos);
        if (below.isAir() || below.getCollisionShape(level, belowPos).isEmpty()) {
            return null;
        }
        if (!level.mayInteract(player, place)) {
            return null;
        }
        return place;
    }
}
