package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Lasting aftermath of Dharma: Armor Collapse.
 *
 * <p>The player's cast breaks every worn piece without dropping it and collapses the target's
 * armour attributes to zero, including natural armour that does not come from equipment. A clone's
 * cast is weaker: it keeps the equipment and only breaks a fraction of the target's armour
 * (ten percent per cast). A permanent {@code MULTIPLY_TOTAL} modifier does the reduction: the
 * final armour value is multiplied by the remaining share. The marker in persistent data lets the
 * server restore that modifier after a reload and tells {@link LivingHurtEvent} that the caster's
 * blows must pass through any armour the target might still have.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ArmorCollapseEvents {

    /** Owner of the collapse on a marked target; also the flag that the collapse is active. */
    public static final String OWNER_TAG = "narutoaddon:armor_collapse_owner";

    /** Remaining share of armour after all collapses; an absent tag means a full collapse. */
    private static final String REMAINING_ARMOR_TAG = "narutoaddon:armor_collapse_remaining";

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static final UUID ARMOR_BREAK_ID =
            UUID.fromString("41b0a7d2-5e6c-4f3b-9a5e-9a1c2d3e4f50");
    private static final UUID TOUGHNESS_BREAK_ID =
            UUID.fromString("41b0a7d2-5e6c-4f3b-9a5e-9a1c2d3e4f51");
    private static final String ARMOR_BREAK_NAME = "narutoaddon:armor_collapse_armor";
    private static final String TOUGHNESS_BREAK_NAME = "narutoaddon:armor_collapse_toughness";

    /** Every point of armour the target had before the player's collapse turns into this damage. */
    public static final float DAMAGE_PER_ARMOR = 5.0f;

    /** Clones are much weaker: half the damage multiplier and only a tenth of the armour broken. */
    public static final float CLONE_DAMAGE_PER_ARMOR = 2.0f;
    public static final float CLONE_ARMOR_BREAK_FRACTION = 0.10f;

    private ArmorCollapseEvents() {
    }

    /**
     * The player's full collapse: breaks every worn armour piece and zeroes the target's armour
     * attributes.
     *
     * @return the target's armour value before anything was broken
     */
    public static int collapseArmor(LivingEntity target, Player owner) {
        int armorBefore = Math.max(0, target.getArmorValue());
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = target.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                target.broadcastBreakEvent(slot);
                target.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        setRemainingArmor(target, owner, 0.0f);
        return armorBefore;
    }

    /**
     * A clone's partial collapse: keeps the equipment and reduces the target's armour by
     * {@link #CLONE_ARMOR_BREAK_FRACTION} of its current value.
     *
     * @return the target's armour value before the cast
     */
    public static int collapseArmorPartially(LivingEntity target, Player owner) {
        int armorBefore = Math.max(0, target.getArmorValue());
        float remaining = remainingArmor(target);
        float reduced = Math.max(0.0f, remaining * (1.0f - CLONE_ARMOR_BREAK_FRACTION));
        setRemainingArmor(target, owner, reduced);
        return armorBefore;
    }

    /** @return the collapse's damage for a target that had {@code armorBefore} armour points. */
    public static float damageForArmor(int armorBefore) {
        return Math.max(0, armorBefore) * DAMAGE_PER_ARMOR;
    }

    /** @return the clone's collapse damage for a target with {@code armorBefore} armour points. */
    public static float cloneDamageForArmor(int armorBefore) {
        return Math.max(0, armorBefore) * CLONE_DAMAGE_PER_ARMOR;
    }

    private static void setRemainingArmor(LivingEntity target, Player owner, float remaining) {
        remaining = Math.max(0.0f, Math.min(1.0f, remaining));
        target.getPersistentData().putFloat(REMAINING_ARMOR_TAG, remaining);
        target.getPersistentData().putUUID(OWNER_TAG, owner.getUUID());
        applyArmorBreak(target, remaining);
    }

    private static float remainingArmor(LivingEntity target) {
        CompoundTag tag = target.getPersistentData();
        if (!tag.contains(REMAINING_ARMOR_TAG)) {
            return 1.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, tag.getFloat(REMAINING_ARMOR_TAG)));
    }

    private static void applyArmorBreak(LivingEntity target, float remaining) {
        double factor = remaining - 1.0d;
        collapseAttribute(target.getAttribute(Attributes.ARMOR), ARMOR_BREAK_ID,
                ARMOR_BREAK_NAME, factor);
        collapseAttribute(target.getAttribute(Attributes.ARMOR_TOUGHNESS), TOUGHNESS_BREAK_ID,
                TOUGHNESS_BREAK_NAME, factor);
    }

    private static void collapseAttribute(AttributeInstance attribute, UUID id, String name,
                                          double factor) {
        if (attribute == null) {
            return;
        }
        AttributeModifier existing = attribute.getModifier(id);
        if (Math.abs(factor) < 1.0e-6d) {
            if (existing != null) {
                attribute.removeModifier(id);
            }
            return;
        }
        if (existing != null
                && existing.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL
                && Math.abs(existing.getAmount() - factor) < 1.0e-6d) {
            return;
        }
        if (existing != null) {
            attribute.removeModifier(id);
        }
        attribute.addPermanentModifier(new AttributeModifier(id, name, factor,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !entity.getPersistentData().hasUUID(OWNER_TAG)) {
            return;
        }
        // Re-assert the broken attributes every tick: it survives NBT reloads and any mod that
        // rebuilds an attribute map or strips our permanent modifier.
        applyArmorBreak(entity, remainingArmor(entity));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0f) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        CompoundTag tag = victim.getPersistentData();
        if (!tag.hasUUID(OWNER_TAG) || !isOwnedBy(event.getSource(), tag.getUUID(OWNER_TAG))) {
            return;
        }
        event.setAmount(KabutowariEvents.piercedAmount(event.getAmount(), victim,
                event.getSource(), 1.0f));
    }

    private static boolean isOwnedBy(DamageSource source, UUID owner) {
        Entity attacker = source.getEntity();
        if (attacker instanceof Player player) {
            return owner.equals(player.getUUID());
        }
        if (attacker instanceof OwnableEntity ownable && ownable.getOwner() != null) {
            return owner.equals(ownable.getOwner().getUUID());
        }
        return false;
    }
}
