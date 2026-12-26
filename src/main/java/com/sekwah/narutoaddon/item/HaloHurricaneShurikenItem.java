package com.sekwah.narutoaddon.item;

import com.sekwah.narutoaddon.abilities.jutsus.HaloHurricaneAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.jutsuprojectile.RasenshurikenJutsuEntity;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * The shuriken forged by Scorch Release: Halo Hurricane Jet Black Arrow Style Zero.
 *
 * <p>It is a blade for as long as it is held and a disc when it is thrown. Every blow sets the body
 * it lands on alight with Amaterasu, and the throw is the Rasenshuriken itself - the disc carries its
 * catch into the air and comes apart over it - with the black flame added to everything it touches.</p>
 *
 * <p>Eight baseline uses, growing to twelve with mastery, not eight swings and not eight throws: every
 * blow and every throw spends one, and the weapon is gone when they run out. Only one may exist in a
 * caster's inventory, so the technique cannot be stockpiled - it forges the weapon, not a supply of
 * them.</p>
 */
public class HaloHurricaneShurikenItem extends SwordItem {

    /** How many blows and throws the forged weapon is worth before mastery. */
    public static final int USES = 8;

    /** Per-stack durability so old stacks without the tag retain their original eight uses. */
    private static final String MAX_USES_TAG = "narutoaddon:halo_hurricane_max_uses";

    /** The throw is one full-power disc, not a charge-and-release. */
    private static final double THROW_SPEED = 0.95d;

    /**
     * The black disc is a forged step above the plain Rasenshuriken: its flat damage is doubled on
     * top of the ordinary mastery growth, so a full throw is worth the limited-use weapon it spends.
     */
    private static final float THROW_DAMAGE_MULTIPLIER = 2.0f;

    /** A moment between throws so a double right-click does not spend two uses at once. */
    private static final int THROW_COOLDOWN = 10;

    /**
     * A tier that supplies the baseline eight uses and a modest edge. It has no mining level and
     * repairs with nothing: the weapon is chakra, not metal. A forged stack overrides that baseline
     * through {@link #getMaxDamage(ItemStack)}.
     */
    private static final Tier TIER = new Tier() {
        @Override
        public int getUses() {
            return USES;
        }

        @Override
        public float getSpeed() {
            return 6.0f;
        }

        @Override
        public float getAttackDamageBonus() {
            return 2.0f;
        }

        @Override
        public int getLevel() {
            return 0;
        }

        @Override
        public int getEnchantmentValue() {
            return 10;
        }

        @Override
        public Ingredient getRepairIngredient() {
            return Ingredient.EMPTY;
        }
    };

    public HaloHurricaneShurikenItem(Properties properties) {
        // Twenty-seven plus the tier's two and the body's own point: the forged blade hits for
        // thirty before any enchantment, twice the old fifteen, which is what a limited-use weapon
        // made of Amaterasu and a Rasenshuriken should be worth.
        super(TIER, 27, -2.0f, properties.stacksTo(1));
    }

    /** @return the uses baked into this stack when it was forged, or the legacy baseline. */
    private static int maxUses(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(MAX_USES_TAG)
                ? Math.max(1, tag.getInt(MAX_USES_TAG)) : USES;
    }

    /** Makes both the durability bar and the remaining-use count use the forged stack's mastery. */
    @Override
    public int getMaxDamage(ItemStack stack) {
        return maxUses(stack);
    }

    /** @return whether this caster already carries the forged weapon, wherever it sits. */
    public static boolean hasShuriken(Player player) {
        ItemStack forged = new ItemStack(NarutoItems.HALO_HURRICANE_SHURIKEN.get());
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && stack.is(forged.getItem())) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (!stack.isEmpty() && stack.is(forged.getItem())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Puts one freshly forged shuriken into the caster's hand. Refuses when one is already carried;
     * a full inventory drops it at the caster's feet rather than eating the technique. The stack keeps
     * the use count earned by the caster's mastery so durability and tooltips agree on every side.
     *
     * @return whether the weapon was forged.
     */
    public static boolean grant(Player player) {
        if (hasShuriken(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.halo_hurricane.have",
                    Component.translatable("narutoaddon:izanami").withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        ItemStack forged = new ItemStack(NarutoItems.HALO_HURRICANE_SHURIKEN.get());
        forged.getOrCreateTag().putInt(MAX_USES_TAG, HaloHurricaneAbility.shurikenUses(ninjaData));
        if (player.getMainHandItem().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, forged);
        } else if (!player.getInventory().add(forged)) {
            player.drop(forged, false);
        }
        player.displayClientMessage(Component.translatable("jutsu.halo_hurricane.forged")
                .withStyle(ChatFormatting.DARK_PURPLE), true);
        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.7f, 1.4f);
        }
        return true;
    }

    /**
     * Takes the forged weapon back the moment the eye that shaped it shuts. The shuriken is chakra
     * and Amaterasu held in the shape of a blade by the Sharingan itself, not a thing that can be
     * put in a chest and kept for later: with the eye closed there is nothing holding it together,
     * so every copy the caster carries comes apart where it stands.
     *
     * @return whether anything was dissolved.
     */
    public static boolean dissolve(Player player) {
        boolean removed = false;
        List<ItemStack> slots = new ArrayList<>(player.getInventory().items);
        slots.addAll(player.getInventory().offhand);
        for (ItemStack stack : slots) {
            if (!stack.isEmpty() && stack.is(NarutoItems.HALO_HURRICANE_SHURIKEN.get())) {
                stack.setCount(0);
                removed = true;
            }
        }
        if (!removed) {
            return false;
        }
        // The stacks were emptied in place, which both the hotbar and the offhand read from.
        player.getInventory().setChanged();
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SMOKE,
                    player.getX(), player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    20, 0.35d, 0.45d, 0.35d, 0.02d);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.7f, 1.35f);
        }
        player.displayClientMessage(Component.translatable("jutsu.halo_hurricane.dissolved")
                .withStyle(ChatFormatting.DARK_PURPLE), true);
        return true;
    }

    /**
     * A blow with the black shuriken sets the struck body alight. The durability is spent by
     * {@link SwordItem#hurtEnemy} itself, so a weapon that reaches zero simply breaks.
     */
    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker instanceof Player player
                && attacker.level() instanceof ServerLevel level
                && !AmaterasuEvents.isBurning(target)) {
            AmaterasuEvents.ignite(level, target, player);
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    /**
     * Throws the weapon as the Rasenshuriken. One use is spent whether or not the disc finds a body,
     * the same way the item itself is spent: the forged blade is not a reusable launcher.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResultHolder.pass(stack);
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        // The throw grows with both halves of the technique: the Rasenshuriken it is built on and
        // this passive's own practice, so either road makes the black disc hit harder.
        float mastery = HaloHurricaneAbility.combinedMastery(ninjaData);
        RasenshurikenJutsuEntity disc = new RasenshurikenJutsuEntity(player, THROW_SPEED);
        disc.setPower(1.0f);
        disc.setMasteryDamageMultiplier(THROW_DAMAGE_MULTIPLIER * (1.0f + 0.5f * mastery));
        // The shares of the victim's maximum health scale with mastery too. Without this the black
        // disc kept the shares of a freshly learned throw while its flat damage grew - the two halves
        // of the same number would grow at different rates.
        disc.setMastery(mastery);
        disc.setBlackFlame(true);
        serverLevel.addFreshEntity(disc);

        serverLevel.playSound(null, player, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.0f, 0.8f);
        stack.hurtAndBreak(1, player, broken -> broken.broadcastBreakEvent(hand));
        player.getCooldowns().addCooldown(this, THROW_COOLDOWN);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.narutoaddon.halo_hurricane_shuriken.blade")
                .withStyle(ChatFormatting.DARK_PURPLE));
        tooltip.add(Component.translatable("item.narutoaddon.halo_hurricane_shuriken.throw")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.halo_hurricane_shuriken.uses", maxUses(stack))
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.halo_hurricane_shuriken.bound")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
