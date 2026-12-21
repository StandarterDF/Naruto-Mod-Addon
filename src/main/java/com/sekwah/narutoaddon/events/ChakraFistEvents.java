package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.ModeHasteRules;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.utility.ChakraFistAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The two halves of the chakra fist stance that an ability cannot reach: mining speed and melee
 * damage. See {@link ChakraFistAbility} for what it costs.
 *
 * <p>Speed is adjusted on both sides on purpose. The client works out its own break speed to run the
 * digging animation, so changing it only on the server would make every block look like it is being
 * pulled apart in slow motion. The toggle state is synced, so the client knows which stances are up,
 * and nothing is charged here. The multiplier itself is now owned by
 * {@link ModeHasteRules#totalDig(com.sekwah.narutoaddon.capabilities.INinjaData)}: the fist's code
 * multiplier, all haste points and the ×8 cap are summed in one place, with no separate break-speed
 * handler on the Truth-Seeking form.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ChakraFistEvents {

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        if (player == null) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            // getNewSpeed() is the speed vanilla has already worked out, including the tool's own
            // multiplier and any vanilla Haste still in play. ModeHasteRules.totalDig folds the
            // fist's code multiplier together with every mode's haste points and caps the product,
            // so this is the one and only place that scales break speed. It runs even with the fist
            // off: an eye, a cloak, the form or the gates still make the hand dig faster.
            event.setNewSpeed(event.getNewSpeed() * ModeHasteRules.totalDig(ninjaData));
        });
    }

    /**
     * Charged per block that is broken, which is what the stance is really paying for. The player's
     * own break event only fires on the server.
     */
    @SubscribeEvent
    public static void onBlockBroken(BlockEvent.BreakEvent event) {
        Player player = event.getPlayer();
        if (player == null || player.level().isClientSide) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if (!ChakraFistAbility.isActive(ninjaData)) {
                return;
            }
            // Breaking is what the fist is for, so it is the main source of mastery. Paid before the
            // chakra check on purpose: the speed boost was already working while the block was dug,
            // even if the stance is running dry at the very moment it pops.
            Mastery.recordCredit(player, ninjaData, NarutoAbilities.CHAKRA_FIST.get(),
                    ChakraFistAbility.MASTERY_CREDIT_PER_BLOCK);
            float perBlock = Mastery.cost(ninjaData, NarutoAbilities.CHAKRA_FIST.get(),
                    ChakraFistAbility.CHAKRA_PER_BLOCK);
            if (ninjaData.getChakra() >= perBlock) {
                ninjaData.useChakra(perBlock,
                        ChakraFistAbility.REGEN_DELAY_PER_BLOCK);
            } else {
                // Punch itself out rather than run into negative chakra; the stance ends on the next
                // tick when it finds it cannot pay the trickle any more.
                ninjaData.setChakra(0f);
            }
        });
    }

    /**
     * Melee hits land harder, for a few points of chakra each. Only hits with the caster's own body
     * count, an arrow or a thrown trident is a different thing entirely.
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (!(event.getSource().getDirectEntity() instanceof LivingEntity striker)) {
            return;
        }
        if (event.getSource().getEntity() != striker) {
            return;
        }
        Player caster = CloneModes.casterOf(striker);
        INinjaData ninjaData = CloneModes.dataOf(striker);
        if (caster == null || ninjaData == null) {
            return;
        }
        boolean stanceActive = ChakraFistAbility.isActive(ninjaData);
        boolean cloneSelfFist = false;
        if (!stanceActive && striker instanceof com.sekwah.narutoaddon.entity.ShadowCloneEntity clone
                && !clone.isMeditating()
                && AbilityUnlocks.isUnlocked(ninjaData, ChakraFistAbility.ID)) {
            // A fighting copy or hunting worker learned the trade from its caster and can wrap its
            // own strike in chakra even while the caster's stance is off, paying from its own pool.
            cloneSelfFist = true;
        }
        if (!stanceActive && !cloneSelfFist) {
            return;
        }
        float perHit = Mastery.cost(ninjaData, NarutoAbilities.CHAKRA_FIST.get(),
                ChakraFistAbility.CHAKRA_PER_HIT);
        // The copy fights on its own chakra: half of the caster's pool, carried by the clone.
        if (striker instanceof com.sekwah.narutoaddon.entity.ShadowCloneEntity clone) {
            if (!clone.useCloneChakra(perHit)) {
                return;
            }
            if (cloneSelfFist) {
                WorkerTrace.event(clone, "THEMATIC_CHAKRA_FIST",
                        "cost=" + String.format(java.util.Locale.ROOT, "%.1f", perHit)
                                + " left=" + String.format(java.util.Locale.ROOT, "%.1f",
                                        clone.getCloneChakra()));
            }
        } else {
            if (ninjaData.getChakra() < perHit) {
                return;
            }
            ninjaData.useChakra(perHit, ChakraFistAbility.REGEN_DELAY_PER_HIT);
        }
        // A hit only pays mastery when the fist actually landed: the chakra was there and the
        // bonus damage is about to be applied. A swing that could not be afforded is not practice.
        Mastery.recordCredit(caster, ninjaData, NarutoAbilities.CHAKRA_FIST.get(),
                ChakraFistAbility.MASTERY_CREDIT_PER_HIT);
        event.setAmount(event.getAmount() + ChakraFistAbility.bonusMeleeDamage(ninjaData));
    }
}
