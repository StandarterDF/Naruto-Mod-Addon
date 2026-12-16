package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/**
 * The field workbench, shaped out of chakra instead of carried as a scroll.
 *
 * <p>Ninja travel light, and a crafting table is the one thing a camp always needs and never has.
 * The old answer was a scroll that opened the ordinary three by three grid; this technique is the
 * same table with no item in between. A short cast opens the grid, so recipes and the recipe book
 * keep working exactly as they do at home. It is deliberately not a portable furnace or an anvil -
 * one convenience is enough, and the rest of the camp still has to be built.</p>
 *
 * <p>The table is not a real block, so the menu's own validity check and its result computation
 * (which both go through {@link ContainerLevelAccess}) have to be faked: the access hands out the
 * caster's level and position and runs the callbacks instead of testing for a block that is not
 * there.</p>
 */
public class ChakraWorkbenchAbility extends Ability {

    /** What one opening costs: less than a technique, more than a free look at the chest. */
    private static final float COST = 10.0f;

    private static final int CHAKRA_REGEN_DELAY = 20;

    /** A quiet cast: a table appearing in the hand disturbs nothing around it. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    /**
     * The table is offered in the jutsu menu as a button: a tap in the menu is the same thing as a
     * tap with the combo, so the caster does not have to remember the seal to craft.
     */
    @Override
    public boolean isMenuControllable() {
        return true;
    }

    /**
     * There is nothing to switch off: the row is a button, not a stance, so a right click on it
     * must not grey the technique out.
     */
    @Override
    public boolean canBeDisabledFromMenu() {
        return false;
    }

    @Override
    public boolean logInChat() {
        return false;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        Level level = player.level();
        BlockPos pos = player.blockPosition();
        ContainerLevelAccess access = new ContainerLevelAccess() {
            @Override
            public <T> Optional<T> evaluate(BiFunction<Level, BlockPos, T> function) {
                return Optional.of(function.apply(level, pos));
            }

            @Override
            public void execute(BiConsumer<Level, BlockPos> consumer) {
                consumer.accept(level, pos);
            }
        };
        serverPlayer.openMenu(new SimpleMenuProvider(
                (id, inventory, owner) -> new CraftingMenu(id, inventory, access) {
                    @Override
                    public boolean stillValid(Player p) {
                        return true;
                    }
                },
                Component.translatable("narutoaddon:chakra_workbench")));
    }
}
