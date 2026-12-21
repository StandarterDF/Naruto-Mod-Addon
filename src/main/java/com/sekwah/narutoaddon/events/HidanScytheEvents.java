package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.item.HidanScytheItem;
import com.sekwah.narutoaddon.util.SuppressedEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HidanScytheEvents {

    /** How long one application lasts, and how often it is renewed while the scythe is held. */
    private static final int EFFECT_DURATION = 200;
    private static final int EFFECT_REFRESH = 10;

    /** Where the contract's loans are claimed, so the break can hand the slots back. */
    private static final String EFFECT_SOURCE = "hidan_contract";

    /** The loans the contract makes: an effect and the level Jashin lends it at. */
    private static final List<Loan> LOANS = List.of(
            new Loan(MobEffects.REGENERATION, 49),
            new Loan(MobEffects.DAMAGE_RESISTANCE, 2),
            new Loan(MobEffects.SATURATION, 10));

    private record Loan(MobEffect effect, int amplifier) {
        private MobEffectInstance instance() {
            return new MobEffectInstance(effect, EFFECT_DURATION, amplifier, false, false, true);
        }
    }

    /**
     * Player tag saying the contract was bound at the end of the last tick. It is how a scythe that
     * has left the hand is noticed: the tick that finds nothing in either hand and this tag set is
     * the tick the contract breaks.
     */
    public static final String CONTRACT_TAG = "narutomod:hidan_contract";

    /** Share of the caster's current health the broken contract takes. */
    private static final float CONTRACT_BREAK_SHARE = 0.5f;

    /** Chakra the contract drains from the pool every tick the scythe is wielded. */
    private static final float CHAKRA_DRAIN_PER_TICK = 25.0f;

    private HidanScytheEvents() {
    }

    /**
     * Chakra per second the Jashin contract drains while the scythe is actually wielded, for the
     * HUD forecast. The contract also burns senin mana, which the chakra timer does not price.
     */
    public static float forecastUpkeepPerSecond(Player player) {
        if (player == null) {
            return 0.0f;
        }
        boolean wielding = HidanScytheItem.kenjutsuCount(player) >= HidanScytheItem.MIN_KENJUTSU_FOR_USE
                && holdsScythe(player);
        return wielding ? CHAKRA_DRAIN_PER_TICK * 20.0f : 0.0f;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        boolean wielding = HidanScytheItem.kenjutsuCount(player) >= HidanScytheItem.MIN_KENJUTSU_FOR_USE
                && holdsScythe(player);
        if (!wielding) {
            // Jashin does not let a contract simply be put down: letting go of the scythe tears a
            // share of the caster's current health and ends everything the contract was lending.
            if (player.getPersistentData().getBoolean(CONTRACT_TAG)) {
                breakContract(player);
            }
            return;
        }
        player.getPersistentData().putBoolean(CONTRACT_TAG, true);
        if (!(player.level() instanceof ServerLevel)) {
            return;
        }
        // Contract with Jashin: while the scythe is held, the caster is kept alive and hardened.
        // Renewed twice a second with a long, visible duration instead of every tick with a short
        // ambient one, which left the HUD timer frozen and the icons flickering.
        if (player.tickCount % EFFECT_REFRESH == 0) {
            for (Loan loan : LOANS) {
                SuppressedEffects.apply(player, EFFECT_SOURCE, loan.instance());
            }
        }
        FoodData food = player.getFoodData();
        food.eat(1, 1.0f);
        food.setSaturation(food.getFoodLevel());

        // Drain chakra and senin mana. The scythe works without chakra, but empties the pool fast.
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            float chakraCost = CHAKRA_DRAIN_PER_TICK;
            if (ninjaData.getChakra() >= chakraCost) {
                ninjaData.useChakra(chakraCost, 0);
            } else {
                ninjaData.setChakra(0.0f);
            }
            if (ninjaData.getSeninMana() > 0.0f) {
                ninjaData.addSeninMana(-5.0f);
                if (ninjaData.getSeninMana() < 0.0f) {
                    ninjaData.setSeninMana(0.0f);
                }
            }
        });
    }

    /** @return whether the scythe is in either hand. */
    private static boolean holdsScythe(Player player) {
        return player.getMainHandItem().getItem() instanceof HidanScytheItem
                || player.getOffhandItem().getItem() instanceof HidanScytheItem;
    }

    /**
     * The contract broken by putting the scythe away: the loans are taken back and the caster pays
     * half of what is left of their health.
     *
     * <p>The slots the contract borrowed are handed back rather than emptied: a potion or another
     * mode that was covered when the scythe was taken up comes back with the time it had left, and
     * an effect that has been overwritten since is left alone.</p>
     *
     * <p>The price is dealt through the rite's own damage type, which bypasses armour, resistance,
     * absorption and protection, so the punishment cannot be softened by the very resistance the
     * contract was handing out. It is also dealt past the invulnerability frames: a caster who was
     * just hit must still pay.</p>
     */
    private static void breakContract(Player player) {
        player.getPersistentData().putBoolean(CONTRACT_TAG, false);
        for (Loan loan : LOANS) {
            SuppressedEffects.release(player, EFFECT_SOURCE, loan.instance());
        }
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) {
            return;
        }
        float damage = player.getHealth() * CONTRACT_BREAK_SHARE;
        if (damage <= 0.0f) {
            return;
        }
        player.invulnerableTime = 0;
        player.hurt(NarutoDamageTypes.getDamageSource(player.level(), NarutoDamageTypes.JASHIN_RITE),
                damage);
        player.displayClientMessage(Component.translatable("narutoaddon.hidan.contract_broken")
                .withStyle(ChatFormatting.DARK_RED), true);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        // Dying is not putting the scythe away: the contract ends with the body, and the respawned
        // caster must not be charged for a break they never made.
        if (event.getEntity() instanceof Player victim) {
            victim.getPersistentData().putBoolean(CONTRACT_TAG, false);
        }
        if (!(event.getSource().getEntity() instanceof Player killer)) {
            return;
        }
        if (HidanScytheItem.kenjutsuCount(killer) < HidanScytheItem.MIN_KENJUTSU_FOR_KILLS) {
            return;
        }
        ItemStack held = killer.getMainHandItem();
        if (!(held.getItem() instanceof HidanScytheItem)) {
            held = killer.getOffhandItem();
            if (!(held.getItem() instanceof HidanScytheItem)) {
                return;
            }
        }
        HidanScytheItem.addKill(held);
    }
}