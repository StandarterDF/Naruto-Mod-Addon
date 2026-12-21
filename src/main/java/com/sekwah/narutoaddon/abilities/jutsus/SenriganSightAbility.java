package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.compat.CuriosCompat;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.menu.SupplyChestContainer;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundSenriganPossessionPacket;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Senrigan's true sight: the caster steps out of their own body and into one of their clones.
 *
 * <p>This used to move only the camera, which read as a spectator trick. Now it is a possession: the
 * caster looks at one of their own shadow clones, the clone is taken and the caster stands where it
 * stood, fighting with their own hands and inventory from the clone's position. The body left behind
 * is remembered in the caster's persistent data; there is no timer, so the possession lasts until it
 * is given up or the borrowed body is destroyed.</p>
 *
 * <p>While possessing, the caster wears the clone's body for real: a transient maximum-health
 * modifier makes the player's maximum health equal to the clone's maximum, and the visible bar shows
 * the health the clone actually had left. Damage that gets through armour, enchantments and
 * absorption drains that bar for real. A blow that would empty it does not kill the caster and does
 * not spend a totem: the blow is cancelled and the caster is sent home instead. Damage that bypasses
 * invulnerability (the void, {@code /kill}) is deliberately not stopped - that is not a body being
 * destroyed, that is the world ending.</p>
 *
 * <p>Coming home removes the modifier, restores the caster's own inventory, effects and absorption,
 * and puts them back at the health they left their body with. Casting the technique again returns the
 * caster home, and that half is free so a caster whose eye has closed or whose chakra has run dry can
 * never be stranded in a clone.</p>
 */
public class SenriganSightAbility extends Ability {

    /** Stepping into a clone's body is situational, so it earns more than a fireball per cast. */
    @Override
    public float masteryGain() {
        return 4.0f;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "senrigan_sight");

    /** How far away a clone can be and still be entered. Loaded chunks only, as always. */
    private static final double RANGE = 128.0d;

    /** What it costs to step into a clone. Coming back is free. */
    private static final float POSSESS_COST = 40.0f;

    /** Where the body that was left behind is remembered. */
    private static final String HOME_TAG = "narutomod:senriganHome";
    private static final String HOME_X = "X";
    private static final String HOME_Y = "Y";
    private static final String HOME_Z = "Z";
    private static final String HOME_DIMENSION = "Dimension";
    private static final String HOME_HEALTH = "Health";
    /**
     * The borrowed body's current health, mirrored into the home tag so a re-login, respawn or
     * dimension change restores the same visible bar the caster left. The bar itself shows the
     * clone's real health for the whole possession; damage drains it directly.
     */
    private static final String HOME_BODY_HEALTH = "BodyHealth";
    /** The borrowed body's maximum health (the clone's maximum), worn as a transient modifier. */
    private static final String HOME_BODY_MAX = "BodyMax";
    /** The caster's personal absorption, put aside while possessing and returned on the way out. */
    private static final String HOME_ABSORPTION = "Absorption";
    private static final String HOME_YAW = "Yaw";
    private static final String HOME_PITCH = "Pitch";
    private static final String HOME_INVENTORY = "Inventory";
    private static final String HOME_SELECTED = "SelectedSlot";
    private static final String HOME_EFFECTS = "Effects";
    private static final String HOME_FIRE = "Fire";
    private static final String HOME_FROZEN = "Frozen";
    private static final String HOME_AIR = "Air";
    /** Where the borrowed clone stood; anything that does not go to the chest falls there. */
    private static final String HOME_CLONE_X = "CloneX";
    private static final String HOME_CLONE_Y = "CloneY";
    private static final String HOME_CLONE_Z = "CloneZ";
    /** Whether the borrowed body's first hotbar slot is locked (totem or clone weapon copy). */
    private static final String HOME_LOCK_MAIN = "LockMainSlot";
    /** Whether the borrowed body's second hotbar slot is locked (kunai copy or clone ammo). */
    private static final String HOME_LOCK_AMMO = "LockAmmoSlot";
    /** Whether the borrowed body was entered carrying a copy of the owner's Totem of Undying. */
    private static final String HOME_TOTEM_AVAILABLE = "TotemAvailable";
    /** How many kunai were copied from the owner's Curios kunai slot into body slot 1. */
    private static final String HOME_KUNAI_START = "KunaiStartCount";

    /**
     * Fixed UUID of the transient maximum-health modifier worn while possessing a clone. Transient,
     * so it is never written to NBT and cannot leak into a save; it is lost on re-login and
     * re-applied by {@link #resyncPossession}.
     */
    private static final UUID BODY_HEALTH_MODIFIER_ID =
            UUID.fromString("3f9c2a1e-7b4d-4e5a-9c8b-1d2e3f4a5b6c");

    /**
     * Marks every item that was copied from the clone as borrowed gear. Those stacks are discarded
     * when the possession ends (the caster's real gear comes back from {@link #HOME_INVENTORY}), so
     * they can never be mistaken for loot or duplicated through the supply chest.
     */
    private static final String BORROWED_COPY_TAG = "narutomod:senriganBorrowed";

    /** The technique that makes the caster's supply chest reachable from a clone. */
    private static final ResourceLocation STORAGE_CHEST_ID =
            new ResourceLocation("narutoaddon", "storage_chest");

    /**
     * The borrowed body's gear goes into the same slots it occupies on a player: the hotbar's first
     * slot (selected while possessing), armour, and the off hand. Anything picked up while wearing
     * the body is sorted out by the borrowed-copy mark, not by the slot it happened to land in.
     */
    private static final int BODY_MAIN_SLOT = 0;
    private static final int BODY_AMMO_SLOT = 1;

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // Coming home is always possible: the eye may have closed, the chakra may have run dry or
        // the server may have disabled the option while the caster was away, and being trapped in a
        // clone would be the worst possible bug.
        if (isPossessing(player)) {
            return true;
        }
        if (!NarutoConfig.senriganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SenriganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (lookedAtClone(player) == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.senrigan.noclone",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        float cost = this.masteryCost(ninjaData, POSSESS_COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 10);
        // Stepping into a clone is a real spend on the eye: mid share to Senrigan (40). The free
        // "come home" path returns earlier and pays nothing.
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "senrigan"), 2.0f);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (isPossessing(serverPlayer)) {
            endPossession(serverPlayer);
            // Returning to your own body is not a second cast: only stepping into a clone counts.
            com.sekwah.narutoaddon.bridge.CastResult.failed(serverPlayer, this);
            return;
        }
        ShadowCloneEntity clone = lookedAtClone(serverPlayer);
        if (clone == null) {
            com.sekwah.narutoaddon.bridge.CastResult.failed(serverPlayer, this);
            return;
        }
        beginPossession(serverPlayer, clone);
    }

    /** Steps the caster into the clone's place, wearing the clone's body and taking the clone away. */
    private static void beginPossession(ServerPlayer player, ShadowCloneEntity clone) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag home = new CompoundTag();
        home.putDouble(HOME_X, player.getX());
        home.putDouble(HOME_Y, player.getY());
        home.putDouble(HOME_Z, player.getZ());
        home.putString(HOME_DIMENSION, level.dimension().location().toString());
        home.putFloat(HOME_HEALTH, player.getHealth());
        home.putFloat(HOME_BODY_HEALTH, Math.max(1.0f, clone.getHealth()));
        home.putFloat(HOME_BODY_MAX, clone.getMaxHealth());
        home.putFloat(HOME_YAW, player.getYRot());
        home.putFloat(HOME_PITCH, player.getXRot());
        home.putDouble(HOME_CLONE_X, clone.getX());
        home.putDouble(HOME_CLONE_Y, clone.getY());
        home.putDouble(HOME_CLONE_Z, clone.getZ());
        boolean hasTotem = player.getMainHandItem().is(Items.TOTEM_OF_UNDYING)
                || CuriosCompat.has(player, Items.TOTEM_OF_UNDYING);
        int kunaiCopyCount = Math.min(64, CuriosCompat.countInSlot(player, "kunai",
                NarutoItems.KUNAI.get()));
        home.putBoolean(HOME_LOCK_MAIN,
                hasTotem || !clone.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty());
        home.putBoolean(HOME_TOTEM_AVAILABLE, hasTotem);
        home.putInt(HOME_KUNAI_START, kunaiCopyCount);
        home.put(HOME_INVENTORY, player.getInventory().save(new ListTag()));
        home.putInt(HOME_SELECTED, player.getInventory().selected);
        ListTag effects = new ListTag();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            effects.add(effect.save(new CompoundTag()));
        }
        home.put(HOME_EFFECTS, effects);
        // Burning, freezing and held breath are not {@code MobEffectInstance}s, so they would stay on
        // the player entity through a swap unless they are moved by hand. A body is taken whole: the
        // caster's own fire and frost are left behind with the body and the clone's are worn instead.
        home.putInt(HOME_FIRE, player.getRemainingFireTicks());
        home.putInt(HOME_FROZEN, player.getTicksFrozen());
        home.putInt(HOME_AIR, player.getAirSupply());
        // Absorption is part of the body too: the caster's personal absorption is put aside here
        // and the clone's own (usually none) is worn instead; it comes back on the way out.
        home.putFloat(HOME_ABSORPTION, player.getAbsorptionAmount());

        // The point of a possession is that the caster wears the clone, not that they stand where it
        // stood: the borrowed body brings its own gear, its own wounds and its own effects. What the
        // caster's body was carrying is put aside in the tag above and comes back on the way out.
        // The tag goes on only after takeBody so the first-hotbar-slot lock does not block our own
        // write of the clone's weapon into slot 0.
        takeBody(player, clone, hasTotem, kunaiCopyCount);
        home.putBoolean(HOME_LOCK_AMMO, !player.getInventory().getItem(BODY_AMMO_SLOT).isEmpty());
        player.getPersistentData().put(HOME_TAG, home);

        Vec3 spot = clone.position();
        player.teleportTo(level, spot.x, spot.y, spot.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        clone.dispel();

        level.sendParticles(ParticleTypes.PORTAL, spot.x, spot.y + 1.0d, spot.z,
                30, 0.5d, 0.8d, 0.5d, 0.15d);
        level.playSound(null, spot.x, spot.y, spot.z,
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0f, 0.7f);
        player.displayClientMessage(Component.translatable("jutsu.senrigan.possess")
                .withStyle(ChatFormatting.GREEN), true);
        sendPossessionState(player, true);
    }

    /** Dresses the caster in the clone's gear and sets the borrowed body's health and effects. */
    private static void takeBody(ServerPlayer player, ShadowCloneEntity clone, boolean hasTotem,
                                 int kunaiCopyCount) {
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        inventory.selected = BODY_MAIN_SLOT;

        if (hasTotem) {
            // A Totem of Undying in the owner's hand or Curios is copied into the borrowed body's
            // first slot: it buys the caster a second life before the body is destroyed.
            inventory.setItem(BODY_MAIN_SLOT, borrowedCopy(new ItemStack(Items.TOTEM_OF_UNDYING)));
        } else {
            copyTo(player, clone, EquipmentSlot.MAINHAND, BODY_MAIN_SLOT);
        }
        // The off hand has a fixed player slot, so the clone's off hand goes there rather than into a
        // hotbar slot; the ammo sits in the second hotbar slot instead.
        player.setItemSlot(EquipmentSlot.OFFHAND,
                borrowedCopy(clone.getItemBySlot(EquipmentSlot.OFFHAND)));
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack armor = borrowedCopy(clone.getItemBySlot(slot));
            if (!armor.isEmpty()) {
                // The clone's armour is a disposable copy of the caster's gear. Binding it to the
                // borrowed body keeps it from being taken off (and kept) while possessing, which
                // otherwise duplicates the caster's real armour back home.
                armor.enchant(Enchantments.BINDING_CURSE, 1);
            }
            player.setItemSlot(slot, armor);
        }
        if (kunaiCopyCount > 0) {
            // The owner's Curios kunai slot is copied with the same count; throwing them shrinks
            // this locked stack and the originals are deducted when the possession ends.
            inventory.setItem(BODY_AMMO_SLOT,
                    borrowedCopy(new ItemStack(NarutoItems.KUNAI.get(), kunaiCopyCount)));
        } else {
            ItemStack ammo = clone.getAmmo();
            if (!ammo.isEmpty()) {
                inventory.setItem(BODY_AMMO_SLOT, borrowedCopy(ammo));
            }
        }

        player.removeAllEffects();
        for (MobEffectInstance effect : clone.getActiveEffects()) {
            player.addEffect(new MobEffectInstance(effect));
        }
        // The caster wears the clone's body for real: its maximum health becomes the player's
        // maximum for the duration of the possession (transient modifier, never saved), and the
        // visible bar shows the health the clone actually had left. Damage drains it for real.
        applyBodyHealthModifier(player, clone.getMaxHealth());
        player.setHealth(Math.max(1.0f, clone.getHealth()));
        // The borrowed body is a chakra construct and does not heal on its own, so the clone's
        // wounds stay open: a possession is a risk, not a free refill at full health.
        player.setRemainingFireTicks(clone.getRemainingFireTicks());
        player.setTicksFrozen(clone.getTicksFrozen());
        player.setAirSupply(clone.getAirSupply());
        player.setAbsorptionAmount(clone.getAbsorptionAmount());
        player.inventoryMenu.broadcastChanges();
    }

    private static void copyTo(ServerPlayer player, ShadowCloneEntity clone, EquipmentSlot slot,
                               int inventorySlot) {
        ItemStack stack = clone.getItemBySlot(slot);
        if (!stack.isEmpty()) {
            player.getInventory().setItem(inventorySlot, borrowedCopy(stack));
        }
    }

    /** Copies borrowed gear with the mark that separates it from real loot when the body is left. */
    private static ItemStack borrowedCopy(ItemStack stack) {
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = stack.copy();
        copy.getOrCreateTag().putBoolean(BORROWED_COPY_TAG, true);
        return copy;
    }

    /** @return whether {@code stack} is one of the disposable copies taken from the clone's body. */
    public static boolean isBorrowedCopy(ItemStack stack) {
        return !stack.isEmpty() && stack.hasTag()
                && stack.getTag().getBoolean(BORROWED_COPY_TAG);
    }

    /**
     * Puts the caster back in the body they left, at the health it had, with the inventory and
     * effects it was carrying. Safe to call when nothing is being possessed.
     */
    public static void endPossession(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(HOME_TAG)) {
            return;
        }
        CompoundTag home = data.getCompound(HOME_TAG);
        data.remove(HOME_TAG);
        // The borrowed body's maximum health goes first: the caster's own maximum is what the
        // restored health below is clamped against, and the modifier must be gone before the
        // respawn path in clear() ever sees it.
        removeBodyHealthModifier(player);

        ServerLevel target = resolveHomeLevel(player, home);
        if (target == null) {
            // A dimension that no longer exists is not worth a crash: the caster keeps their feet
            // and simply comes back where they are.
            target = player.serverLevel();
        }
        List<ItemStack> loot = restoreBody(player, home);
        player.teleportTo(target, home.getDouble(HOME_X), home.getDouble(HOME_Y), home.getDouble(HOME_Z),
                home.getFloat(HOME_YAW), home.getFloat(HOME_PITCH));
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (home.contains(HOME_HEALTH)) {
            float health = Mth.clamp(home.getFloat(HOME_HEALTH), 1.0f, player.getMaxHealth());
            player.setHealth(health);
        }
        if (home.contains(HOME_ABSORPTION)) {
            player.setAbsorptionAmount(home.getFloat(HOME_ABSORPTION));
        }
        deliverLoot(player, home, loot, target);

        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    24, 0.4d, 0.6d, 0.4d, 0.1d);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0f, 1.2f);
        }
        player.displayClientMessage(Component.translatable("jutsu.senrigan.return")
                .withStyle(ChatFormatting.GREEN), true);
        sendPossessionState(player, false);
    }

    /** The dimension the caster's own body was left in, falling back to where they stand now. */
    private static ServerLevel resolveHomeLevel(Player player, CompoundTag home) {
        ResourceLocation dimension = ResourceLocation.tryParse(home.getString(HOME_DIMENSION));
        MinecraftServer server = player.getServer();
        ServerLevel target = server == null || dimension == null ? null
                : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (target != null) {
            return target;
        }
        return player.level() instanceof ServerLevel level ? level : null;
    }

    /**
     * Gives the caster their own inventory and effects back.
     *
     * <p>Everything picked up while wearing the borrowed body is collected as loot by its missing
     * borrowed-copy mark, regardless of which slot it landed in, and is returned to the caller for
     * routing (supply chest or ground at the clone's spot); the clone's own gear is discarded,
     * because it was a copy to begin with. Also called on death, before vanilla drops the inventory,
     * so the real items are the ones that fall - never a pile of clone copies while the original is
     * stuck in a tag.</p>
     */
    private static List<ItemStack> restoreBody(Player player, CompoundTag home) {
        List<ItemStack> loot = new ArrayList<>();
        deductThrownKunai(player, home);
        if (home.contains(HOME_INVENTORY, Tag.TAG_LIST)) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (!stack.isEmpty() && !isBorrowedCopy(stack)) {
                    loot.add(stack.copy());
                }
            }
            for (ItemStack stack : inventory.offhand) {
                if (!stack.isEmpty() && !isBorrowedCopy(stack)) {
                    loot.add(stack.copy());
                }
            }
            for (ItemStack stack : inventory.armor) {
                if (!stack.isEmpty() && !isBorrowedCopy(stack)) {
                    loot.add(stack.copy());
                }
            }
            inventory.clearContent();
            inventory.load(home.getList(HOME_INVENTORY, Tag.TAG_COMPOUND));
            inventory.selected = Mth.clamp(home.getInt(HOME_SELECTED), 0, 8);
            player.inventoryMenu.broadcastChanges();
        }
        if (home.contains(HOME_EFFECTS, Tag.TAG_LIST)) {
            player.removeAllEffects();
            ListTag effects = home.getList(HOME_EFFECTS, Tag.TAG_COMPOUND);
            for (int i = 0; i < effects.size(); i++) {
                MobEffectInstance effect = MobEffectInstance.load(effects.getCompound(i));
                if (effect != null) {
                    player.addEffect(effect);
                }
            }
        }
        // Fire, frost and breath belong to the body that lived through them, so they come back with
        // it: burning while wearing a clone does not carry home, and the caster's own fire was put
        // aside when they left.
        player.setRemainingFireTicks(home.getInt(HOME_FIRE));
        player.setTicksFrozen(home.getInt(HOME_FROZEN));
        player.setAirSupply(home.getInt(HOME_AIR));
        return loot;
    }

    /**
     * Sends what the borrowed body collected to its destination: the supply chest when the caster has
     * learned it, otherwise (and for anything the chest refuses) the ground where the clone stood.
     */
    private static void deliverLoot(Player player, CompoundTag home, List<ItemStack> loot,
                                    ServerLevel dropLevel) {
        if (loot.isEmpty()) {
            return;
        }
        SupplyChestContainer chest = null;
        if (player instanceof ServerPlayer serverPlayer) {
            INinjaData ninjaData = serverPlayer.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
            if (ninjaData != null && AbilityUnlocks.isUnlocked(ninjaData, STORAGE_CHEST_ID)) {
                chest = ninjaData.getSupplyChest();
            }
        }
        double x = home.contains(HOME_CLONE_X) ? home.getDouble(HOME_CLONE_X) : home.getDouble(HOME_X);
        double y = home.contains(HOME_CLONE_Y) ? home.getDouble(HOME_CLONE_Y) : home.getDouble(HOME_Y);
        double z = home.contains(HOME_CLONE_Z) ? home.getDouble(HOME_CLONE_Z) : home.getDouble(HOME_Z);
        for (ItemStack stack : loot) {
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack leftover = chest == null ? stack : chest.insert(stack);
            if (!leftover.isEmpty() && dropLevel != null) {
                Block.popResource(dropLevel,
                        new BlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z)), leftover);
            }
        }
    }

    /** Drops the remembered body, restoring what it carried, for a caster who died while away. */
    public static void clear(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(HOME_TAG)) {
            return;
        }
        CompoundTag home = data.getCompound(HOME_TAG);
        data.remove(HOME_TAG);
        // Death while possessing: drop the borrowed body's maximum health before the respawn, or
        // the new player would inherit a maximum of 1/40.
        removeBodyHealthModifier(player);
        List<ItemStack> loot = restoreBody(player, home);
        deliverLoot(player, home, loot, resolveHomeLevel(player, home));
        if (player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            sendPossessionState(serverPlayer, false);
        }
    }

    /** Tells the client whether possession is active and which of the two hotbar slots are locked. */
    public static void sendPossessionState(ServerPlayer player, boolean possessing) {
        PacketHandler.sendToPlayer(new ClientboundSenriganPossessionPacket(
                possessing, possessing && isMainSlotLocked(player),
                possessing && isAmmoSlotLocked(player)), player);
    }

    /**
     * Deducts the kunai actually thrown from the borrowed stack (the starting count minus what is
     * left in body slot 1) from the caster's real inventory, falling back to the source Curios
     * kunai slot when the saved inventory has none.
     */
    private static void deductThrownKunai(Player player, CompoundTag home) {
        int start = home.getInt(HOME_KUNAI_START);
        if (start <= 0) {
            return;
        }
        int remaining = 0;
        ItemStack slot = player.getInventory().getItem(BODY_AMMO_SLOT);
        if (!slot.isEmpty() && isBorrowedCopy(slot) && slot.is(NarutoItems.KUNAI.get())) {
            remaining = slot.getCount();
        }
        int spent = Math.max(0, start - remaining);
        if (spent > 0) {
            deductOriginalItem(player, home, NarutoItems.KUNAI.get(), "kunai", spent);
        }
    }

    /**
     * Removes {@code amount} of an item from the saved real inventory list, then from Curios if
     * the saved inventory did not cover it. Used so a borrowed totem or thrown kunai can never be
     * consumed in the clone while the original stays behind.
     */
    private static void deductOriginalItem(Player player, CompoundTag home, Item item,
                                           @Nullable String curiosSlot, int amount) {
        int remaining = amount;
        if (home.contains(HOME_INVENTORY, Tag.TAG_LIST)) {
            ListTag list = home.getList(HOME_INVENTORY, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && remaining > 0; i++) {
                CompoundTag entry = list.getCompound(i);
                ItemStack stack = ItemStack.of(entry);
                if (stack.isEmpty() || !stack.is(item)) {
                    continue;
                }
                int take = Math.min(remaining, stack.getCount());
                int left = stack.getCount() - take;
                remaining -= take;
                if (left <= 0) {
                    list.remove(i);
                    i--;
                } else {
                    entry.putByte("Count", (byte) left);
                    list.set(i, entry);
                }
            }
        }
        if (remaining > 0) {
            if (curiosSlot != null) {
                remaining -= CuriosCompat.consumeInSlot(player, curiosSlot, item, remaining);
            } else {
                while (remaining > 0 && CuriosCompat.consumeOne(player, item)) {
                    remaining--;
                }
            }
        }
    }

    /** @return whether the borrowed body still holds an unspent copy of the owner's totem. */
    public static boolean hasBorrowedTotem(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(HOME_TAG)) {
            return false;
        }
        CompoundTag home = data.getCompound(HOME_TAG);
        if (!home.getBoolean(HOME_TOTEM_AVAILABLE)) {
            return false;
        }
        ItemStack slot = player.getInventory().getItem(BODY_MAIN_SLOT);
        return !slot.isEmpty() && slot.is(Items.TOTEM_OF_UNDYING) && isBorrowedCopy(slot);
    }

    /**
     * Spends the borrowed totem instead of being sent home by a lethal blow: applies the vanilla
     * totem effects, keeps the caster in the clone at one health, updates the body-health mirror and
     * deducts the original totem from the saved inventory or Curios.
     *
     * @return true when a totem was spent and the caster stays in the clone
     */
    public static boolean consumeBorrowedTotem(ServerPlayer player) {
        if (!hasBorrowedTotem(player)) {
            return false;
        }
        CompoundTag data = player.getPersistentData();
        CompoundTag home = data.getCompound(HOME_TAG);
        home.putBoolean(HOME_TOTEM_AVAILABLE, false);
        home.putFloat(HOME_BODY_HEALTH, 1.0f);
        deductOriginalItem(player, home, Items.TOTEM_OF_UNDYING, null, 1);
        data.put(HOME_TAG, home);
        // The spent copy leaves slot 0; the slot stays locked while the possession runs, matching
        // the server/client lock the body was entered with.
        player.getInventory().setItem(BODY_MAIN_SLOT, ItemStack.EMPTY);
        player.setHealth(1.0f);
        player.removeAllEffects();
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 900, 1));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
        player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0));
        player.level().broadcastEntityEvent(player, (byte) 35);
        player.inventoryMenu.broadcastChanges();
        sendPossessionState(player, true);
        return true;
    }

    /**
     * Mirrors a blow that got through into the home tag's body-health pool.
     *
     * <p>The visible bar now shows the borrowed body's real health, so vanilla damage drains it
     * directly; this only keeps {@link #HOME_BODY_HEALTH} in step so a re-login, respawn or
     * dimension change restores the same bar the caster left. Called after vanilla armour,
     * enchantment and absorption reductions, so a blow the armour stopped costs nothing.</p>
     */
    public static void recordBodyDamage(ServerPlayer player, float amount) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(HOME_TAG) || amount <= 0.0f) {
            return;
        }
        CompoundTag home = data.getCompound(HOME_TAG);
        float bodyHealth = home.contains(HOME_BODY_HEALTH)
                ? Math.max(0.0f, home.getFloat(HOME_BODY_HEALTH)) : player.getHealth();
        home.putFloat(HOME_BODY_HEALTH, Math.max(0.0f, bodyHealth - amount));
    }

    /**
     * Makes the player's maximum health equal to {@code targetMax} for as long as the transient
     * modifier is worn. Transient, so it is never written to NBT and cannot leak into a save; it
     * is lost on re-login and re-applied by {@link #resyncPossession}.
     */
    private static void applyBodyHealthModifier(Player player, float targetMax) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) {
            return;
        }
        maxHealth.removeModifier(BODY_HEALTH_MODIFIER_ID);
        double amount = targetMax - maxHealth.getValue();
        if (amount != 0.0d) {
            maxHealth.addTransientModifier(new AttributeModifier(BODY_HEALTH_MODIFIER_ID,
                    "senrigan borrowed body", amount, AttributeModifier.Operation.ADDITION));
        }
    }

    /** Drops the borrowed body's maximum health, restoring the player's own maximum. */
    private static void removeBodyHealthModifier(Player player) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.removeModifier(BODY_HEALTH_MODIFIER_ID);
        }
    }

    /**
     * Re-establishes the borrowed body after a login, respawn or dimension change, where the
     * transient maximum-health modifier is gone but the home tag survives. A caster still
     * possessing wears the clone's maximum and current health again; one who is not gets no
     * modifier at all. A save written before the body maximum existed falls back to the player's
     * own maximum and current health, so old saves never break the entry.
     */
    public static void resyncPossession(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(HOME_TAG)) {
            removeBodyHealthModifier(player);
            return;
        }
        CompoundTag home = data.getCompound(HOME_TAG);
        float bodyMax = home.contains(HOME_BODY_MAX) ? home.getFloat(HOME_BODY_MAX) : player.getMaxHealth();
        applyBodyHealthModifier(player, bodyMax);
        float bodyHealth = home.contains(HOME_BODY_HEALTH) ? home.getFloat(HOME_BODY_HEALTH) : player.getHealth();
        player.setHealth(Mth.clamp(bodyHealth, 0.05f, player.getMaxHealth()));
    }

    /** @return whether this caster is currently standing in a borrowed body. */
    public static boolean isPossessing(Player player) {
        return player.getPersistentData().contains(HOME_TAG);
    }

    /**
     * @return whether the borrowed body's first hotbar slot is locked. A clone summoned with an
     *         empty main hand has no weapon copy to protect, so the slot is not locked.
     */
    public static boolean isMainSlotLocked(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(HOME_TAG)) {
            return false;
        }
        return data.getCompound(HOME_TAG).getBoolean(HOME_LOCK_MAIN);
    }

    /** @return whether the borrowed body's second hotbar slot (kunai copy or clone ammo) is locked. */
    public static boolean isAmmoSlotLocked(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(HOME_TAG)) {
            return false;
        }
        return data.getCompound(HOME_TAG).getBoolean(HOME_LOCK_AMMO);
    }

    /** The caster's own shadow clone under the crosshair, or null when they are not looking at one. */
    private static ShadowCloneEntity lookedAtClone(Player player) {
        if (!(Targeting.lookedAtEntity(player, RANGE) instanceof ShadowCloneEntity clone)) {
            return null;
        }
        if (!clone.isOwnedBy(player) || !clone.isAlive()) {
            return null;
        }
        return clone;
    }
}
