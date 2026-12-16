package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.item.NarutoItems;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.function.Supplier;

/**
 * The Warden hoards one of the seven great blades of the Mist.
 *
 * <p>There is a single roll for the whole set rather than one roll per blade, so a Warden yields at
 * most one sword: the roll decides whether anything drops, and only then which blade it is.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class GreatSwordDrops {

    /** Chance that a Warden leaves one of the great blades behind. */
    private static final float DROP_CHANCE = 0.10f;

    /**
     * The seven blades. The Suppliers are captured at class load; the registry objects themselves are
     * resolved with {@code .get()} inside the event, when the item registry may still be filling.
     */
    private static final List<Supplier<? extends Item>> SWORDS = List.of(
            NarutoItems.SAMEHADA,
            NarutoItems.KUBIKIRIBOCHO,
            NarutoItems.NUIBARI,
            NarutoItems.KIBA,
            NarutoItems.KABUTOWARI,
            NarutoItems.HIRAMEKAREI,
            NarutoItems.SHIBUKI);

    private GreatSwordDrops() {
    }

    @SubscribeEvent
    public static void onLivingDrops(LivingDropsEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide || !(dead instanceof Warden)) {
            return;
        }
        Player killer = BossMilestoneEvents.resolveKillingPlayer(dead, event.getSource());
        if (killer == null || !BossMilestoneEvents.hasWitherSwordUnlock(killer)) {
            return;
        }
        if (dead.getRandom().nextFloat() >= DROP_CHANCE) {
            return;
        }
        Item sword = SWORDS.get(dead.getRandom().nextInt(SWORDS.size())).get();
        event.getDrops().add(new ItemEntity(dead.level(), dead.getX(), dead.getY(), dead.getZ(),
                new ItemStack(sword)));
    }
}
