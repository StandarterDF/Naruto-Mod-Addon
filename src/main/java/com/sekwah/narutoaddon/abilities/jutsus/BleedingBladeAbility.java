package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SwordItem;

/**
 * The edge left in the wound: a cut that will not close on its own.
 *
 * <p>Most blows are paid for once. This one is paid for twice: the blade is held so that the cut it
 * leaves keeps a body open for five seconds after the sword has moved on, and a wound that is still
 * bleeding is a wound the caster can walk away from and let do the work. It is the cheapest way a
 * swordsman has of dealing with a body that will not stay down, and the reason a duel against one is
 * a matter of not being touched at all.</p>
 *
 * <p>The stance itself does nothing but leave a mark and a mark on the weapon arm; the wound it
 * leaves is the same {@code narutomod:bleed_until} the bone blade of the Kaguya leaves, and the
 * upkeep that bleeds it dry lives in {@code KenjutsuTaijutsuEvents} rather than here.</p>
 *
 * <p>Like the sword guard of {@code KamaeAbility}, the stance is held while a blade is in the
 * hand: sheathing the blade suspends its mark instead of switching the stance off, and drawing
 * the blade again resumes it.</p>
 */
public class BleedingBladeAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A blade doing nothing is silent; the wound it leaves is not this class's business. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "bleeding_blade");

    /** The mark the melee hook reads: kept a few ticks ahead while the stance is held. */
    public static final String UNTIL_TAG = "narutomod:bleeding_blade_until";

    /** Persistent mark that the stance has actually been raised at least once. Distinguishes an
     *  opening raise from a resumed one after the blade was sheathed, so a suspended stance is not
     *  mistaken for a fresh one. */
    public static final String OPEN_TAG = "narutomod:bleeding_blade_open";

    /** How long a cut from this blade keeps bleeding, in ticks. */
    public static final int BLEED_TICKS = 100;

    /** Stamina paid for every tick the stance is up. */
    private static final float COST_PER_TICK = 0.1f;
    private static final int STAMINA_REGEN_DELAY = 10;

    /**
     * How far ahead the mark is kept. It only has to outlive the tick it was written on, but the
     * small grace lets a blow resolved a moment after the stance drops still open a wound.
     */
    private static final int MARK_GRACE = 5;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        boolean hasSword = player.getMainHandItem().getItem() instanceof SwordItem;
        // The tick that raises the stance is told apart from a resumed one by the open mark: a
        // stance that has already been raised once is only suspended while the blade is away.
        boolean opening = !isOpen(player);
        if (!hasSword) {
            if (opening) {
                // Starting the stance without a blade is refused outright; canStartToggle usually
                // catches this first, but guard the tick path too.
                player.displayClientMessage(Component.translatable("jutsu.fail.bleeding_blade.sword",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
                return false;
            }
            // Suspended: the stance stays in the toggle set, but costs nothing and opens no wound.
            return true;
        }
        float cost = this.masteryCost(ninjaData, COST_PER_TICK);
        if (ninjaData.getStamina() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useStamina(cost, STAMINA_REGEN_DELAY);
        return true;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!(player.getMainHandItem().getItem() instanceof SwordItem)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.bleeding_blade.sword",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // A fresh switch-on means any open mark left from a previous session is stale: the toggle
        // set is not saved, only this tag was. canStartToggle is only called on a real start, so a
        // suspended stance resuming later keeps its mark.
        if (!ToggleState.isActive(ninjaData, ID)) {
            player.getPersistentData().remove(OPEN_TAG);
        }
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.getMainHandItem().getItem() instanceof SwordItem)) {
            // Suspended: take the "acting now" mark away, but keep the toggle. Wounds already open
            // keep bleeding; this stance simply stops opening new ones.
            player.getPersistentData().remove(UNTIL_TAG);
            return;
        }
        // A stance is mastered by the time it is held, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        player.getPersistentData().putLong(UNTIL_TAG, player.level().getGameTime() + MARK_GRACE);
        player.getPersistentData().putBoolean(OPEN_TAG, true);
    }

    /** Opens the wound the sword just made, on the same mark the bone blade uses. */
    public static void onMeleeHit(Player caster, LivingEntity victim) {
        victim.getPersistentData().putLong(CamelliaDanceAbility.BLEED_TAG,
                caster.level().getGameTime() + BLEED_TICKS);
        victim.getPersistentData().putUUID(CamelliaDanceAbility.BLEED_BY_TAG, caster.getUUID());
    }

    /** @return whether the stance is up right now, asked by the melee hook. */
    public static boolean isUp(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /** @return whether the stance has been raised at least once, so a resumed stance is not
     *  mistaken for a fresh opening. */
    private static boolean isOpen(Player player) {
        return player.getPersistentData().getBoolean(OPEN_TAG);
    }

    /** @return whether the stance is in the synced toggle set, for anything that asks the data. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    /** The stance is mastered by holding it, so the tick credit is paid from {@link #performServer}. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // Nothing about this stance is drawn on the client.
    }

    /** Lowering the stance takes its mark and its open mark with it; wounds already open keep bleeding. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        player.getPersistentData().remove(UNTIL_TAG);
        player.getPersistentData().remove(OPEN_TAG);
    }
}
