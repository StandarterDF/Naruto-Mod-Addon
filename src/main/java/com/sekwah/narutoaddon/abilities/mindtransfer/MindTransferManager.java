package com.sekwah.narutoaddon.abilities.mindtransfer;

import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.jutsus.MindTransferAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.size.EntitySize;
import com.sekwah.narutoaddon.entity.MindBodyDummyEntity;
import com.sekwah.narutoaddon.entity.NarutoEntities;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.menu.SupplyChestContainer;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundMindTimerPacket;
import com.sekwah.narutoaddon.network.s2c.ClientboundMorphPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The running holds of the Yamanaka transfer.
 *
 * <p>A successful transfer does not drive another entity from a distance: the caster <b>becomes</b>
 * the body. The mob is taken out of the world, the player's own body is left behind as a mannequin
 * holding nothing, and for the length of the hold the player is drawn as that mob, moves and feels
 * with its attributes, and borrows its trick. This is the identity-mod approach, and it is the
 * reason control is not an issue any more: the player's own entity is doing the walking, so every
 * vanilla behaviour - camera, sprinting, jumping, swimming, inventory, combat, animations - comes
 * for free instead of being re-implemented over a mob's AI.</p>
 *
 * <p>Everything is kept in memory. The state is short-lived (seconds), and every way it can be lost
 * - a crash included - is cleaned up when the player comes back, see {@link #abort(Player)}. The
 * caster's belongings and the victim's body are held in the session and put back when the hold
 * ends.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MindTransferManager {

    /** Why a hold ended; only a slain mannequin hurts the caster. */
    public enum EndReason {
        RELEASED,
        EXPIRED,
        CASTER_GONE,
        VICTIM_GONE,
        DUMMY_DIED,
        RESTART,
        /** A blow that would have killed the worn body: the caster is thrown back home alive. */
        EJECTED
    }

    /** The cooldown a miss leaves behind, before mastery takes its share off. */
    public static final int MISS_COOLDOWN = 200;

    /** A player is 1.8 blocks tall; the mob's height is read against that for the hitbox. */
    private static final float PLAYER_HEIGHT = 1.8f;

    /**
     * At the smallest, a silverfish (0.3 blocks tall, 0.3/1.8 of the player); at the largest, a
     * giant (12 blocks tall, 12/1.8 of the player). The clamp only bounds the hitbox scale; the
     * size technique's own dial has its separate range in {@code EntitySize}.
     */
    private static final float MIN_SCALE = 0.15f;
    private static final float MAX_SCALE = 7.0f;

    /** Stashed belongings live in the player's own NBT too, so a crash cannot eat them. */
    private static final String INVENTORY_TAG = "narutoaddon:mind_inventory";
    private static final String SELECTED_TAG = "narutoaddon:mind_selected";

    /** The body's trick is on a short leash: a spamming client must not fire a creeper every tick. */
    private static final int ABILITY_COOLDOWN = 20;

    /** Attribute modifiers worn for the length of a hold; removed by id when it ends. */
    private static final UUID MORPH_HEALTH = UUID.fromString("9f4a1c00-0001-4a00-8000-000000000001");
    private static final UUID MORPH_DAMAGE = UUID.fromString("9f4a1c00-0002-4a00-8000-000000000002");
    private static final UUID MORPH_ARMOR = UUID.fromString("9f4a1c00-0003-4a00-8000-000000000003");
    private static final UUID MORPH_TOUGHNESS = UUID.fromString("9f4a1c00-0004-4a00-8000-000000000004");
    private static final UUID MORPH_KNOCKBACK = UUID.fromString("9f4a1c00-0005-4a00-8000-000000000005");
    private static final UUID MORPH_SPEED = UUID.fromString("9f4a1c00-0006-4a00-8000-000000000006");
    private static final UUID MORPH_STEP = UUID.fromString("9f4a1c00-0007-4a00-8000-000000000007");
    private static final UUID MORPH_ATTACK_KNOCKBACK = UUID.fromString("9f4a1c00-0008-4a00-8000-000000000008");

    /**
     * One hold. The victim is gone from the world and lives here as its saved tag; the caster's
     * belongings live here too until the body is given back.
     */
    private record Session(UUID caster,
                           CompoundTag victimTag,
                           String morphType,
                           String morphName,
                           net.minecraft.world.entity.MobType mobType,
                           float morphHealth,
                           MindBodyAbilities.BodyAbility ability,
                           float scale,
                           UUID dummy,
                           ResourceKey<Level> dimension,
                           Vec3 home,
                           ResourceKey<Level> homeDimension,
                           long until,
                           int totalTicks,
                           ListTag inventory,
                           int selectedSlot,
                           float savedHealth,
                           boolean savedMayfly,
                           boolean savedFlying,
                           boolean grantedFlight,
                           boolean grantedWater,
                           boolean grantedFire,
                           boolean waterSensitive,
                           boolean sunSensitive,
                           List<Borrowed> borrowedGear,
                           Set<UUID> gearModifierIds,
                           Map<Attribute, List<AttributeModifier>> savedModifiers) {
    }

    /**
     * A copy of the worn body's own equipment, put into one of the caster's slots for the duration of
     * the hold. The stack is kept by identity on purpose: the exit has to tell this very stack apart
     * from loot, even if it was moved to another slot or damaged in the meantime.
     */
    private record Borrowed(ItemStack stack, int count, EquipmentSlot slot) {
    }

    /** One attribute the worn body owns while the hold runs, with the modifier id used for it. */
    private record MorphAttribute(Attribute attribute, UUID id, String name) {
    }

    /** Built lazily: Forge attributes are only registered after the mod's own class load. */
    private static final class MorphAttributes {
        private static final List<MorphAttribute> ALL = List.of(
                new MorphAttribute(Attributes.MAX_HEALTH, MORPH_HEALTH, "mind_health"),
                new MorphAttribute(Attributes.ARMOR, MORPH_ARMOR, "mind_armor"),
                new MorphAttribute(Attributes.ARMOR_TOUGHNESS, MORPH_TOUGHNESS, "mind_toughness"),
                new MorphAttribute(Attributes.KNOCKBACK_RESISTANCE, MORPH_KNOCKBACK, "mind_knockback"),
                new MorphAttribute(Attributes.ATTACK_DAMAGE, MORPH_DAMAGE, "mind_damage"),
                new MorphAttribute(Attributes.ATTACK_KNOCKBACK, MORPH_ATTACK_KNOCKBACK, "mind_attack_knockback"),
                new MorphAttribute(Attributes.MOVEMENT_SPEED, MORPH_SPEED, "mind_speed"),
                new MorphAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get(), MORPH_STEP, "mind_step"));
    }

    private static List<MorphAttribute> morphAttributes() {
        return MorphAttributes.ALL;
    }

    private static final Map<UUID, Session> BY_CASTER = new HashMap<>();
    private static final Map<UUID, UUID> CASTER_OF_DUMMY = new HashMap<>();
    private static final Map<UUID, Long> ABILITY_READY = new HashMap<>();

    /** Marks a body that blew itself up, so there is nothing left to put back on the ground. */
    private static final Map<UUID, Long> BODY_DESTROYED = new HashMap<>();

    /**
     * Casters whose body took a lethal blow and who are to be thrown home on the next server tick.
     * Ejecting inside the damage call would leave the blow's own knockback to play out on the
     * caster's real body after it has already been moved home; one tick of delay keeps the physics
     * where it belongs.
     */
    private static final java.util.Set<UUID> PENDING_EJECT = new java.util.HashSet<>();

    /**
     * Per-wearer clocks for the bodies that suffocate on their own schedule. The player's air
     * supply belongs to the player's own tick (and refills out of water, unlike these bodies'),
     * so each body keeps its counter here instead: the axolotl's air (6000, its vanilla maximum),
     * the dolphin's moisture (2400) and the bee's underwater ticks.
     */
    private static final Map<UUID, Integer> AXOLOTL_AIR = new HashMap<>();
    private static final Map<UUID, Integer> DOLPHIN_MOISTNESS = new HashMap<>();
    private static final Map<UUID, Integer> BEE_WATER_TICKS = new HashMap<>();

    /** Pufferfish body state: {@code {inflateCounter, deflateTimer, puffState}}. */
    private static final Map<UUID, int[]> PUFFERFISH_STATE = new HashMap<>();

    /**
     * Stray shots in flight: the caster and the tick a loose arrow was fired on, so the frost the
     * stray's own arrow carries ({@code Stray#getArrow}: {@code MOVEMENT_SLOWDOWN}, 600 ticks, no
     * source) can be put onto the player's arrow when it joins the level. Cleaned on exit.
     */
    private static final Map<UUID, Long> STRAY_SHOTS = new HashMap<>();

    /** A lit creeper fuse: the ticks burned and the spot it was lit on. Cleaned on exit. */
    private record Fuse(int ticks, Vec3 origin) {
    }

    private static final Map<UUID, Fuse> CREEPER_FUSE = new HashMap<>();

    private MindTransferManager() {
    }

    /** @return whether this player's mind is currently in another body. */
    public static boolean isControlling(@Nullable Player player) {
        return player != null && BY_CASTER.containsKey(player.getUUID());
    }

    /** @return the hitbox scale of a morphed player, or 1 when they are themselves. */
    public static float scaleOf(Player player) {
        Session session = BY_CASTER.get(player.getUUID());
        return session == null ? 1.0f : session.scale;
    }

    /**
     * @return whether this player is wearing a body that climbs walls. The body's kind decides it,
     *         not an attribute: vanilla climbing lives in {@code Spider#onClimbable}, a method of
     *         the mob class the player never becomes, so the trait has to be granted explicitly.
     *         The client half of the same question is answered from its morph view, see
     *         {@code mixin/client/SpiderClimbClientMixin}.
     */
    public static boolean wearsWallClimber(@Nullable Player player) {
        Session session = player == null ? null : BY_CASTER.get(player.getUUID());
        return session != null && MindBodyAbilities.climbsWalls(session.morphType);
    }

    /** @return whether this player is wearing a body that takes no fall damage (the vanilla tag). */
    public static boolean wearsFallSafeBody(@Nullable Player player) {
        Session session = player == null ? null : BY_CASTER.get(player.getUUID());
        return session != null && MindBodyAbilities.fallsSafely(session.morphType);
    }

    /** @return whether this player is wearing a body that walks on lava, as a strider does. */
    public static boolean wearsLavaWalker(@Nullable Player player) {
        Session session = player == null ? null : BY_CASTER.get(player.getUUID());
        return session != null && MindBodyAbilities.walksOnLava(session.morphType);
    }

    /** @return whether this player is wearing a goat body, whose falls hurt 10 less. */
    public static boolean wearsGoatBody(@Nullable Player player) {
        Session session = player == null ? null : BY_CASTER.get(player.getUUID());
        return session != null && MindBodyAbilities.goatBody(session.morphType);
    }

    /**
     * @return the body's {@code MobType}, or {@link net.minecraft.world.entity.MobType#UNDEFINED}
     *         when the player is themselves. This is what makes the rest of vanilla see the worn
     *         body: smite and bane of arthropods pick their bonus from it, an undead body is immune
     *         to poison and regeneration and is hurt by healing, an illager body answers an
     *         evoker's wololo, and so on.
     */
    public static net.minecraft.world.entity.MobType mobTypeOf(@Nullable Player player) {
        Session session = player == null ? null : BY_CASTER.get(player.getUUID());
        return session == null ? net.minecraft.world.entity.MobType.UNDEFINED : session.mobType;
    }

    /** Called by the projectile on impact: either the mind goes in or the shot is wasted. */
    public static void hit(Player caster, LivingEntity target) {
        if (!(caster.level() instanceof ServerLevel level)) {
            return;
        }
        String refusal = refusal(caster, target);
        if (refusal != null) {
            fail(caster, refusal, target);
            miss(caster);
            return;
        }
        begin(level, caster, target);
    }

    /** A shot that hit nothing: the mind snaps back and the caster pays for the wasted reach. */
    public static void miss(Player caster) {
        if (!(caster.level() instanceof ServerLevel level)) {
            return;
        }
        INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        int debuffTicks = MindTransferAbility.missDebuffTicks(ninjaData);
        caster.displayClientMessage(Component.translatable("jutsu.fail.mind_transfer.miss",
                Component.translatable("narutoaddon:mind_transfer").withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.RED), true);
        caster.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, debuffTicks, 0, false, true));
        caster.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, debuffTicks, 1, false, true));
        if (ninjaData != null) {
            MindTransferAbility ability = NarutoAbilities.MIND_TRANSFER.get();
            String key = ability.getTranslationKey(ninjaData);
            ninjaData.getCooldownEvents().put(key, new CooldownTickEvent(
                    Mastery.reduceCooldown(ninjaData, key, MISS_COOLDOWN)));
        }
    }

    /** @return the lang key of the reason this body cannot be worn, or null when it can. */
    @Nullable
    private static String refusal(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || !target.isAlive()) {
            return "jutsu.fail.mind_transfer.dead";
        }
        // Another mind is not a body to be worn yet; taking one apart would strand its owner.
        if (target instanceof Player) {
            return "jutsu.fail.mind_transfer.toostrong";
        }
        // A dragon is a body in parts; it cannot be picked up and put back in one piece.
        if (target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) {
            return "jutsu.fail.mind_transfer.toostrong";
        }
        // An armor stand is furniture, not a body: it has no mind of its own to take over.
        if (target instanceof net.minecraft.world.entity.decoration.ArmorStand) {
            return "jutsu.fail.mind_transfer.toostrong";
        }
        if (Friends.isOwnSide(caster, target)) {
            return "jutsu.fail.mind_transfer.friendly";
        }
        if (target instanceof OwnableEntity ownable && caster.getUUID().equals(ownable.getOwnerUUID())) {
            return "jutsu.fail.mind_transfer.friendly";
        }
        return null;
    }

    private static void begin(ServerLevel level, Player caster, LivingEntity target) {
        end(caster.getUUID(), EndReason.RESTART, caster);

        String morphType = EntityType.getKey(target.getType()).toString();
        String morphName = target.hasCustomName() ? target.getCustomName().getString() : "";
        float scale = Mth.clamp(target.getBbHeight() / PLAYER_HEIGHT, MIN_SCALE, MAX_SCALE);
        MindBodyAbilities.BodyAbility ability = MindBodyAbilities.of(target);
        INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        int duration = controlTicks(caster, target, ninjaData);

        // The body being worn is taken out of the world; its tag is what puts it back.
        CompoundTag victimTag = new CompoundTag();
        target.save(victimTag);

        MindBodyDummyEntity dummy = new MindBodyDummyEntity(NarutoEntities.MIND_BODY_DUMMY.get(), level);
        dummy.moveTo(caster.getX(), caster.getY(), caster.getZ(), caster.getYRot(), caster.getXRot());
        dummy.setOwner(caster.getUUID());
        dummy.setCustomName(caster.getName());
        dummy.setCustomNameVisible(true);
        // The shell lives exactly as long as the hold, plus a short grace; after that it removes
        // itself even if the cleanup could never reach it (chunk unloaded, server restarted).
        dummy.setExpiresAt(level.getGameTime() + duration + 40L);

        // The caster's own attribute bonuses (skill tree, size, modes, scrolls) do not belong to the
        // worn body. Remember the non-equipment ones so they can be put back on exit, and leave
        // equipment to vanilla's slot bookkeeping when the inventories are swapped.
        Set<UUID> originalGearIds = equipmentModifierIds(caster);
        Map<Attribute, List<AttributeModifier>> savedModifiers =
                snapshotForeignModifiers(caster, originalGearIds);

        ListTag inventory = new ListTag();
        caster.getInventory().save(inventory);
        int selectedSlot = caster.getInventory().selected;
        // Kept on the player as well, so items are never lost if the server dies mid-hold.
        caster.getPersistentData().put(INVENTORY_TAG, inventory.copy());
        caster.getPersistentData().putInt(SELECTED_TAG, selectedSlot);
        caster.getInventory().clearContent();

        // The body's gear comes with the body: a zombie's shovel, a pillager's crossbow, armour.
        // Copies go into the caster's own equipment slots, so the player fights with them and the
        // stand-in model draws them; the originals stay in the victim's saved tag. The copies are
        // remembered - by identity, and with the amount they were placed with - so the exit does not
        // mistake them for loot the body picked up.
        List<Borrowed> borrowedGear = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = target.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                ItemStack copy = stack.copy();
                caster.setItemSlot(slot, copy);
                borrowedGear.add(new Borrowed(copy, copy.getCount(), slot));
            }
        }
        // An archer body shoots with the player's own right-click and the vanilla weapon, so the
        // bow, crossbow or trident is handed over when the body's own hand is empty of it, and one
        // piece of ammunition goes into the inventory; the code refills it while the hold runs
        // (see refillAmmo), so no enchantment is needed and none is spent.
        Item weapon = archerWeapon(morphType);
        if (weapon != null) {
            ItemStack current = caster.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!current.is(weapon)) {
                ItemStack stack = new ItemStack(weapon);
                caster.setItemSlot(EquipmentSlot.MAINHAND, stack);
                borrowedGear.add(new Borrowed(stack, stack.getCount(), EquipmentSlot.MAINHAND));
            }
        }
        Item ammo = archerAmmo(morphType);
        if (ammo != null && !hasItem(caster.getInventory(), ammo)) {
            giveAmmo(caster, ammo, borrowedGear);
        }
        Set<UUID> gearModifierIds = equipmentModifierIds(target);

        boolean grantedFlight = MindBodyAbilities.flies(target);
        boolean grantedWater = MindBodyAbilities.breathesWater(target);
        boolean grantedFire = MindBodyAbilities.isFireProof(target);
        boolean waterSensitive = MindBodyAbilities.isWaterSensitive(target);
        boolean sunSensitive = MindBodyAbilities.burnsInSunlight(target);
        Session session = new Session(caster.getUUID(), victimTag, morphType, morphName,
                target.getMobType(), target.getMaxHealth(), ability, scale,
                dummy.getUUID(), level.dimension(), caster.position(), level.dimension(),
                level.getGameTime() + duration, duration, inventory, selectedSlot, caster.getHealth(),
                caster.getAbilities().mayfly, caster.getAbilities().flying,
                grantedFlight, grantedWater, grantedFire, waterSensitive, sunSensitive, borrowedGear,
                gearModifierIds, savedModifiers);
        BY_CASTER.put(caster.getUUID(), session);
        CASTER_OF_DUMMY.put(dummy.getUUID(), caster.getUUID());
        // Only now that the shell is bound to the session is it put into the world; its own tick
        // drops any shell it cannot find a hold for.
        level.addFreshEntity(dummy);

        // Step into the body: the player is now the mob.
        applyMorph(caster, target, session);

        if (caster instanceof ServerPlayer serverPlayer) {
            serverPlayer.teleportTo(level, target.getX(), target.getY(), target.getZ(),
                    target.getYRot(), target.getXRot());
            ClientboundMorphPacket morph = new ClientboundMorphPacket(
                    serverPlayer.getId(), morphType, morphName, target.getMaxHealth());
            // Directly to the caster as well: the tracker's "self" entry is tied to the entity being
            // tracked, and a teleport is exactly when that list is rebuilt.
            PacketHandler.sendToPlayer(morph, serverPlayer);
            PacketHandler.sentToTracking(morph, serverPlayer);
            PacketHandler.sendToPlayer(
                    new ClientboundMindTimerPacket(duration, duration), serverPlayer);
            // One combined scale through the ordinary size packet, to the caster and to everyone
            // watching: their clients rebuild hitbox, eye height and third-person distance exactly
            // as they do for the size technique.
            EntitySize.sync(serverPlayer);
        } else {
            caster.moveTo(target.getX(), target.getY(), target.getZ(), target.getYRot(), target.getXRot());
        }
        target.discard();

        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,
                caster.getX(), caster.getY() + caster.getBbHeight() * 0.5d, caster.getZ(),
                24, 0.4d, 0.6d, 0.4d, 0.02d);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                net.minecraft.sounds.SoundEvents.ILLUSIONER_CAST_SPELL,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.8f);

        caster.displayClientMessage(Component.translatable("jutsu.mind_transfer.start",
                Component.translatable(target.getType().getDescriptionId()).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.GREEN), true);

        if (ninjaData != null) {
            MindTransferAbility ability0 = NarutoAbilities.MIND_TRANSFER.get();
            ability0.registerCooldown(caster, ninjaData, ability0.getTranslationKey(ninjaData));
            ability0.recordMastery(caster, ninjaData);
        }
    }

    /** How long this body can be worn; see {@link MindTransferAbility#controlTicks}. */
    private static int controlTicks(Player caster, LivingEntity target, INinjaData ninjaData) {
        return MindTransferAbility.controlTicks(ninjaData, target.getMaxHealth(), caster.getMaxHealth());
    }

    /** Puts the worn body on the caster: its size, its strength, its speed and its element. */
    private static void applyMorph(Player caster, LivingEntity body, Session session) {
        for (MorphAttribute morph : morphAttributes()) {
            AttributeInstance instance = caster.getAttribute(morph.attribute());
            if (instance == null) {
                continue;
            }
            // Drop the caster's own bonuses and any equipment leftovers; the borrowed gear is
            // applied by the slot update itself and counted in the expected value below.
            instance.removeModifiers();
            // Not every mob registers every attribute (a llama has no attack damage at all);
            // asking AttributeMap#getValue for a missing one throws. A body without the attribute
            // keeps the caster's base value instead of crashing the transfer.
            AttributeInstance bodyInstance = body.getAttribute(morph.attribute());
            double desired = bodyInstance == null ? instance.getBaseValue() : bodyInstance.getValue();
            if (morph.attribute() == Attributes.MOVEMENT_SPEED) {
                // Half to double the caster's pace: a ghast's raw speed attribute would make a
                // walking body uncontrollable, and a slime's would make it crawl.
                double casterBase = Math.max(1.0E-4, instance.getBaseValue());
                desired = Mth.clamp(desired, casterBase * 0.5d, casterBase * 2.0d);
            }
            List<AttributeModifier> gear = equipmentModifiers(body, morph.attribute());
            double amount = additionFor(instance.getBaseValue(), gear, desired);
            if (Math.abs(amount) > 1.0E-6) {
                instance.addTransientModifier(new AttributeModifier(morph.id(), morph.name(),
                        amount, AttributeModifier.Operation.ADDITION));
            }
        }

        int duration = (int) Math.max(1L, session.until - caster.level().getGameTime());
        if (session.grantedFlight) {
            caster.getAbilities().mayfly = true;
            caster.getAbilities().flying = false;
            caster.onUpdateAbilities();
        }
        if (session.grantedWater) {
            caster.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, duration, 0, true, false, false));
        }
        if (session.grantedFire) {
            caster.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, duration, 0, true, false, false));
        }

        caster.refreshDimensions();
        caster.setHealth(Math.max(1.0f, Math.min(session.morphHealth, body.getHealth())));
    }

    /** IDs of the attribute modifiers the entity's equipment contributes. */
    private static Set<UUID> equipmentModifierIds(LivingEntity entity) {
        Set<UUID> ids = new HashSet<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            for (AttributeModifier modifier : stack.getAttributeModifiers(slot).values()) {
                ids.add(modifier.getId());
            }
        }
        return ids;
    }

    /** Remembers the caster's non-equipment modifiers so they can be restored when the hold ends. */
    private static Map<Attribute, List<AttributeModifier>> snapshotForeignModifiers(
            Player player, Set<UUID> equipmentIds) {
        Map<Attribute, List<AttributeModifier>> saved = new HashMap<>();
        for (MorphAttribute morph : morphAttributes()) {
            AttributeInstance instance = player.getAttribute(morph.attribute());
            if (instance == null) {
                continue;
            }
            List<AttributeModifier> kept = new ArrayList<>();
            for (AttributeModifier modifier : instance.getModifiers()) {
                if (!equipmentIds.contains(modifier.getId()) && !modifier.getId().equals(morph.id())) {
                    kept.add(modifier);
                }
            }
            saved.put(morph.attribute(), kept);
        }
        return saved;
    }

    /** Modifiers the body's own equipment would add for this attribute once copied over. */
    private static List<AttributeModifier> equipmentModifiers(LivingEntity entity, Attribute attribute) {
        List<AttributeModifier> result = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            for (Map.Entry<Attribute, AttributeModifier> entry : stack.getAttributeModifiers(slot).entries()) {
                if (entry.getKey().equals(attribute)) {
                    result.add(entry.getValue());
                }
            }
        }
        return result;
    }

    /** Addition amount that makes the attribute equal to {@code desired} once those modifiers apply. */
    private static double additionFor(double baseValue, List<AttributeModifier> modifiers, double desired) {
        double addition = 0.0d;
        double multiplyBase = 1.0d;
        double multiplyTotal = 1.0d;
        for (AttributeModifier modifier : modifiers) {
            switch (modifier.getOperation()) {
                case ADDITION -> addition += modifier.getAmount();
                case MULTIPLY_BASE -> multiplyBase += modifier.getAmount();
                case MULTIPLY_TOTAL -> multiplyTotal += modifier.getAmount();
                default -> {
                }
            }
        }
        double factor = multiplyBase * multiplyTotal;
        if (Math.abs(factor) < 1.0E-6) {
            return desired - (baseValue + addition);
        }
        return desired / factor - baseValue - addition;
    }

    /** Keeps the worn body the only owner of its attributes while the hold runs. */
    private static void enforceBodyAttributes(Player player, Session session) {
        for (MorphAttribute morph : morphAttributes()) {
            AttributeInstance instance = player.getAttribute(morph.attribute());
            if (instance == null) {
                continue;
            }
            for (AttributeModifier modifier : new ArrayList<>(instance.getModifiers())) {
                UUID id = modifier.getId();
                if (id.equals(morph.id()) || session.gearModifierIds.contains(id)) {
                    continue;
                }
                instance.removeModifier(id);
            }
        }
    }

    /** Takes the worn body off the caster and puts their own attributes and flight back. */
    private static void clearMorph(Player caster, Session session) {
        for (MorphAttribute morph : morphAttributes()) {
            AttributeInstance instance = caster.getAttribute(morph.attribute());
            if (instance != null) {
                // Drops the morph modifier, any borrowed gear left in the slots and anything a
                // tick handler re-applied while the hold ran; the inventory reload below puts the
                // caster's own gear and the saved non-equipment bonuses back.
                instance.removeModifiers();
            }
        }
        for (Map.Entry<Attribute, List<AttributeModifier>> entry : session.savedModifiers.entrySet()) {
            AttributeInstance instance = caster.getAttribute(entry.getKey());
            if (instance == null) {
                continue;
            }
            for (AttributeModifier modifier : entry.getValue()) {
                if (instance.getModifier(modifier.getId()) == null) {
                    instance.addTransientModifier(modifier);
                }
            }
        }
        if (session.grantedFlight) {
            caster.getAbilities().mayfly = session.savedMayfly;
            caster.getAbilities().flying = session.savedFlying;
            caster.onUpdateAbilities();
        }
        if (session.grantedWater) {
            caster.removeEffect(MobEffects.WATER_BREATHING);
        }
        if (session.grantedFire) {
            caster.removeEffect(MobEffects.FIRE_RESISTANCE);
        }
        caster.refreshDimensions();
    }

    /**
     * Everything in the caster's inventory right now that the worn body actually gathered.
     *
     * <p>While the mind is out, the inventory holds two quite different things: loot picked up by the
     * body, and copies of the body's own gear (see {@code begin}). Only the first belongs to the
     * caster - the copies are discarded with the body and would otherwise be duplicated into the
     * supply chest. Each borrowed copy is recognised by identity, so a damaged or moved weapon is
     * still excluded, and only the amount that was put in is taken back: a second crossbow the body
     * picked up stays in the harvest.</p>
     */
    private static List<ItemStack> takeGathered(Player caster, Session session) {
        List<ItemStack> gathered = new ArrayList<>();
        for (int slot = 0; slot < caster.getInventory().getContainerSize(); slot++) {
            ItemStack stack = caster.getInventory().getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack copy = stack.copy();
            int borrowed = borrowedAmount(session, stack);
            if (borrowed > 0) {
                copy.shrink(Math.min(borrowed, copy.getCount()));
            }
            if (!copy.isEmpty()) {
                gathered.add(copy);
            }
        }
        return gathered;
    }

    private static int borrowedAmount(Session session, ItemStack stack) {
        for (Borrowed gear : session.borrowedGear) {
            if (gear.stack() == stack) {
                return gear.count();
            }
        }
        return 0;
    }

    /**
     * The vanilla ranged weapon this body kind shoots with, or null when it is not an archer.
     * A wither skeleton is deliberately absent: it is a sword body (see {@code MindBodyAbilities.of}).
     */
    @Nullable
    private static Item archerWeapon(String morphType) {
        return switch (morphType) {
            case "minecraft:skeleton", "minecraft:stray", "minecraft:illusioner" -> Items.BOW;
            case "minecraft:pillager", "minecraft:piglin" -> Items.CROSSBOW;
            case "minecraft:drowned" -> Items.TRIDENT;
            default -> null;
        };
    }

    /** The ammunition an archer body needs: one arrow, or one trident for a drowned. */
    @Nullable
    private static Item archerAmmo(String morphType) {
        return switch (morphType) {
            case "minecraft:skeleton", "minecraft:stray", "minecraft:illusioner",
                 "minecraft:pillager", "minecraft:piglin" -> Items.ARROW;
            case "minecraft:drowned" -> Items.TRIDENT;
            default -> null;
        };
    }

    /** @return whether the inventory (hotbar, main storage, armour and offhand) holds this item. */
    private static boolean hasItem(Inventory inventory, Item item) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(item)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Puts one piece of ammunition into a free inventory slot and remembers it as borrowed by
     * identity, so the exit does not mistake it for loot. The slot is null: the stack is not tied
     * to an equipment slot, and {@code Borrowed#slot} is never read.
     */
    private static void giveAmmo(Player caster, Item ammo, List<Borrowed> borrowedGear) {
        int free = caster.getInventory().getFreeSlot();
        if (free < 0) {
            return;
        }
        ItemStack stack = new ItemStack(ammo);
        caster.getInventory().setItem(free, stack);
        borrowedGear.add(new Borrowed(stack, stack.getCount(), null));
    }

    /**
     * Keeps an archer body's quiver and a drowned body's trident stocked by code, so the vanilla
     * shot never runs dry: the bow and crossbow take their arrow from the inventory
     * ({@code Player#getProjectile}), and a thrown trident leaves the inventory entirely
     * ({@code TridentItem#releaseUsing} removes it). Arrows sitting in a loaded crossbow's NBT do
     * not count; only inventory stacks do.
     */
    private static void refillAmmo(Player player, Session session) {
        Item ammo = archerAmmo(session.morphType);
        if (ammo != null && !hasItem(player.getInventory(), ammo)) {
            giveAmmo(player, ammo, session.borrowedGear);
        }
    }

    /**
     * Hands the harvest over: the supply chest if it is learned, the ground where the mind left the
     * body otherwise. A chestful item still falls, so nothing is ever swallowed by a full chest.
     */
    private static void deliverGathered(Player caster, List<ItemStack> gathered, Vec3 spot) {
        if (gathered.isEmpty()) {
            return;
        }
        INinjaData ninjaData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        SupplyChestContainer chest = ninjaData != null
                && AbilityUnlocks.isUnlocked(ninjaData, NarutoAbilities.STORAGE_CHEST.getId())
                ? ninjaData.getSupplyChest() : null;
        Level level = caster.level();
        int stored = 0;
        for (ItemStack stack : gathered) {
            int amount = stack.getCount();
            ItemStack leftover = chest == null ? stack : chest.insert(stack);
            if (leftover.isEmpty()) {
                stored += amount;
                continue;
            }
            ItemEntity drop = new ItemEntity(level, spot.x, spot.y + 0.4d, spot.z, leftover.copy());
            drop.setDefaultPickUpDelay();
            level.addFreshEntity(drop);
        }
        if (stored > 0) {
            caster.displayClientMessage(Component.translatable("jutsu.mind_transfer.gathered",
                    stored).withStyle(ChatFormatting.GRAY), true);
        }
    }

    /** Ends a hold and puts everything back: the belongings home, the victim's body on the ground. */
    public static void end(UUID casterId) {
        end(casterId, EndReason.RELEASED, null);
    }

    public static void end(UUID casterId, EndReason reason) {
        end(casterId, reason, null);
    }

    /**
     * @param fallback used when the caster is no longer in the player list (logout, death): the
     *                 inventory and the body still have to be put back through that instance.
     */
    public static void end(UUID casterId, EndReason reason, @Nullable Player fallback) {
        Session session = BY_CASTER.remove(casterId);
        if (session == null) {
            return;
        }
        CASTER_OF_DUMMY.remove(session.dummy);
        PENDING_EJECT.remove(casterId);
        CREEPER_FUSE.remove(casterId);

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        long now = server == null ? 0L : server.overworld().getGameTime();
        Long destroyedUntil = BODY_DESTROYED.remove(casterId);
        // The body was the blast; there is nothing left of it to put back on the ground.
        boolean blewUp = destroyedUntil != null && now <= destroyedUntil;
        ServerLevel home = server == null ? null : server.getLevel(session.homeDimension);
        if (home != null) {
            Entity dummy = home.getEntity(session.dummy);
            if (dummy != null) {
                dummy.discard();
            }
        }

        Player caster = fallback != null ? fallback
                : server == null ? null : server.getPlayerList().getPlayer(casterId);
        if (caster != null) {
            boolean dying = reason != EndReason.EJECTED
                    && (!caster.isAlive() || caster.isDeadOrDying());
            clearMorph(caster, session);
            // The worn body's harvest is in the inventory right now and is about to be overwritten
            // by the caster's own belongings. Take it out first, then hand it over after the gear is
            // back: into the supply chest when it is learned, on the ground otherwise.
            List<ItemStack> gathered = takeGathered(caster, session);
            Vec3 lootSpot = caster.position();
            caster.getInventory().load(session.inventory);
            caster.getInventory().selected = Mth.clamp(session.selectedSlot, 0, 8);
            caster.getPersistentData().remove(INVENTORY_TAG);
            caster.getPersistentData().remove(SELECTED_TAG);
            ABILITY_READY.remove(casterId);
            AXOLOTL_AIR.remove(casterId);
            DOLPHIN_MOISTNESS.remove(casterId);
            BEE_WATER_TICKS.remove(casterId);
            PUFFERFISH_STATE.remove(casterId);
            STRAY_SHOTS.remove(casterId);
            deliverGathered(caster, gathered, lootSpot);
            // The body is left where the mind was, before the player is sent back to their own.
            // It is not put back at all when the body itself was the explosion.
            if (!blewUp) {
                restoreVictim(session, caster, reason == EndReason.EJECTED);
            }
            if (!dying) {
                caster.setHealth(Math.min(session.savedHealth, caster.getMaxHealth()));
                // A dimension change runs through here too; do not drag the player back into the
                // world they just left.
                if (caster.level().dimension().equals(session.homeDimension)) {
                    goHome(caster, session);
                }
                // A blow or a blast may have been queued behind the ejection; the real body starts
                // still, not flying.
                caster.setDeltaMovement(Vec3.ZERO);
                caster.fallDistance = 0.0f;
            }
            if (caster instanceof ServerPlayer serverPlayer) {
                ClientboundMorphPacket clear = new ClientboundMorphPacket(serverPlayer.getId(), "", "", 0.0f);
                PacketHandler.sendToPlayer(clear, serverPlayer);
                PacketHandler.sentToTracking(clear, serverPlayer);
                // Give the real size back through the same channel the morph borrowed, to the caster
                // and to every watcher: this rebuilds the client hitbox and drops the camera from
                // the body's eye height.
                EntitySize.sync(serverPlayer);
            }
            caster.displayClientMessage(Component.translatable(reason == EndReason.EJECTED
                            ? "jutsu.mind_transfer.ejected"
                            : "jutsu.mind_transfer.end")
                    .withStyle(ChatFormatting.YELLOW), true);
        } else if (!blewUp) {
            restoreVictim(session, null, reason == EndReason.EJECTED);
        }

        // The body left behind is what pays for a mannequin that was cut down.
        if (reason == EndReason.DUMMY_DIED && caster != null && caster.isAlive()) {
            caster.hurt(caster.damageSources().magic(), Float.MAX_VALUE);
        }
    }

    /** Puts the victim's body back where the mind leaves it, dead if the body was the one killed. */
    private static void restoreVictim(Session session, @Nullable Player caster, boolean killBody) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel level = server == null ? null : server.getLevel(session.dimension);
        if (level == null) {
            return;
        }
        Entity restored = EntityType.loadEntityRecursive(session.victimTag, level, entity -> entity);
        if (restored == null) {
            return;
        }
        // The tag carries the body's own health; set it explicitly so no load-time clamp can leave
        // the restored body at a sliver of health.
        if (restored instanceof LivingEntity living) {
            float saved = session.victimTag.getFloat("Health");
            if (saved > 0.0f) {
                living.setHealth(Math.min(saved, living.getMaxHealth()));
            }
        }
        Vec3 spot = caster != null ? caster.position() : session.home;
        float yaw = caster != null ? caster.getYRot() : 0.0f;
        restored.moveTo(spot.x, spot.y, spot.z, yaw, 0.0f);
        level.addFreshEntity(restored);
        if (killBody && restored instanceof LivingEntity living) {
            // The wearer took a killing blow; the body is what pays for it.
            living.hurt(living.damageSources().genericKill(), Float.MAX_VALUE);
        }
    }

    /** Cleans up unconditionally: used by logout, login and dimension changes. */
    public static void abort(Player player) {
        boolean hadSession = BY_CASTER.containsKey(player.getUUID());
        PENDING_EJECT.remove(player.getUUID());
        end(player.getUUID(), EndReason.CASTER_GONE, player);
        ABILITY_READY.remove(player.getUUID());
        if (!hadSession) {
            // A crash can leave the belongings stashed on the player with no live session to put
            // them back; the login hook runs right here and hands them over.
            recoverStashedInventory(player);
        }
    }

    /** Puts back belongings left on a player by a crashed hold. */
    private static void recoverStashedInventory(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(INVENTORY_TAG, net.minecraft.nbt.Tag.TAG_LIST)) {
            return;
        }
        player.getInventory().load(data.getList(INVENTORY_TAG, net.minecraft.nbt.Tag.TAG_COMPOUND));
        player.getInventory().selected = Mth.clamp(data.getInt(SELECTED_TAG), 0, 8);
        data.remove(INVENTORY_TAG);
        data.remove(SELECTED_TAG);
        player.displayClientMessage(Component.translatable("jutsu.mind_transfer.end")
                .withStyle(ChatFormatting.YELLOW), true);
    }

    /** Called from the death hook for every living body: caster, victim or mannequin. */
    public static void onDeath(LivingEntity dead) {
        if (dead instanceof Player player) {
            abort(player);
        }
        UUID casterOfDummy = CASTER_OF_DUMMY.get(dead.getUUID());
        if (casterOfDummy != null) {
            end(casterOfDummy, EndReason.DUMMY_DIED, null);
        }
    }

    /**
     * The body's own mark on a melee hit: cave spider and bee poison, husk hunger, wither skeleton
     * wither. The damage itself is the player's, with the body's attack attribute; only the effect
     * has to be borrowed, because vanilla applies it inside the mob's {@code doHurtTarget}, which a
     * player never calls.
     */
    @SubscribeEvent
    public static void onMorphedMelee(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        DamageSource source = event.getSource();
        if (!(source.getDirectEntity() instanceof Player player) || source.getEntity() != player) {
            return;
        }
        Session session = BY_CASTER.get(player.getUUID());
        if (session == null || victim == player) {
            return;
        }
        // Mobs whose own doHurtTarget deals a fixed amount instead of the attack attribute: the
        // player's pipeline would otherwise hit with the copied attribute (or the player's own
        // base), so the vanilla number is written back onto the event.
        switch (session.morphType) {
            // The creeper's blow lands without damage at all (Creeper#doHurtTarget).
            case "minecraft:creeper" -> event.setAmount(0.0f);
            // Rabbits bite for 3, the evil one for 8; the variant lives in the saved body tag.
            case "minecraft:rabbit" -> event.setAmount(
                    session.victimTag.getInt("RabbitType") == 99 ? 8.0f : 3.0f);
            case "minecraft:parrot" -> event.setAmount(3.0f);
            // The golem's blow is its attribute halved plus a random share of it (IronGolem#doHurtTarget).
            case "minecraft:iron_golem" -> {
                float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
                event.setAmount((int) damage > 0
                        ? damage / 2.0f + player.getRandom().nextInt((int) damage)
                        : damage);
            }
            default -> {
            }
        }
        MindBodyAbilities.onMeleeHit(player, victim, session.morphType);
    }

    /**
     * The worn body taking a blow: the witch's magic resistance and the guardian's thorns, both
     * living in the mob's own {@code hurt} override that a player entity never runs.
     */
    @SubscribeEvent
    public static void onMorphedVictim(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        Session session = BY_CASTER.get(player.getUUID());
        if (session == null) {
            return;
        }
        DamageSource source = event.getSource();
        // The witch takes only a fraction of damage from the types it resists (Witch#hurt).
        if ("minecraft:witch".equals(session.morphType)
                && source.is(net.minecraft.tags.DamageTypeTags.WITCH_RESISTANT_TO)) {
            event.setAmount(event.getAmount() * 0.15f);
        }
        // A stationary guardian stings its attacker back (Guardian#hurt); elder guardians count too.
        // Guardian's own "moving" flag is an AI flag the player never sets, so the worn body's
        // movement stands in for it: thorns only while the body stands still.
        if (("minecraft:guardian".equals(session.morphType) || "minecraft:elder_guardian".equals(session.morphType))
                && player.getDeltaMovement().lengthSqr() <= 1.0E-5
                && !source.is(net.minecraft.tags.DamageTypeTags.AVOIDS_GUARDIAN_THORNS)
                && !source.is(net.minecraft.world.damagesource.DamageTypes.THORNS)
                && source.getDirectEntity() instanceof LivingEntity attacker) {
            attacker.hurt(player.damageSources().thorns(player), 2.0f);
        }
    }

    /**
     * The wither body refuses every effect, exactly as {@code WitherBoss#addEffect} does; the
     * wither skeleton body refuses wither alone, exactly as {@code WitherSkeleton#canBeAffected} does.
     */
    @SubscribeEvent
    public static void onMorphedEffectApplicable(net.minecraftforge.event.entity.living.MobEffectEvent.Applicable event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Session session = BY_CASTER.get(player.getUUID());
        if (session == null) {
            return;
        }
        if ("minecraft:wither".equals(session.morphType)) {
            event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
        } else if ("minecraft:wither_skeleton".equals(session.morphType)
                && event.getEffectInstance().getEffect() == MobEffects.WITHER) {
            // The wither skeleton body is immune to wither, as WitherSkeleton#canBeAffected is.
            event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
        }
    }

    /** The stray's arrow carries its frost: remember who let it fly and on which tick. */
    @SubscribeEvent
    public static void onArrowLoose(ArrowLooseEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        Session session = BY_CASTER.get(player.getUUID());
        if (session != null && "minecraft:stray".equals(session.morphType)) {
            STRAY_SHOTS.put(player.getUUID(), player.level().getGameTime());
        }
    }

    /**
     * The frost the stray's own arrow carries ({@code Stray#getArrow}: {@code MOVEMENT_SLOWDOWN},
     * 600 ticks, no source, no chance) is put onto the player's arrow as it joins the level, the
     * same tick the shot was let fly.
     */
    @SubscribeEvent
    public static void onArrowJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow) || arrow.level().isClientSide) {
            return;
        }
        if (!(arrow.getOwner() instanceof Player owner)) {
            return;
        }
        Long looseTick = STRAY_SHOTS.get(owner.getUUID());
        if (looseTick == null || looseTick != arrow.level().getGameTime()) {
            return;
        }
        STRAY_SHOTS.remove(owner.getUUID());
        if (arrow instanceof Arrow tippedArrow) {
            tippedArrow.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600));
        }
    }

    /** @return whether a shell still belongs to a running hold; orphan shells dissolve on their own. */
    public static boolean isDummyBound(MindBodyDummyEntity dummy) {
        return CASTER_OF_DUMMY.containsKey(dummy.getUUID());
    }

    /** The mannequin was struck: the mind is thrown back into its own body at once. */
    public static boolean damageDummy(MindBodyDummyEntity dummy, DamageSource source, float amount) {
        UUID casterId = CASTER_OF_DUMMY.get(dummy.getUUID());
        if (casterId == null) {
            return false;
        }
        Player caster = playerOf(casterId);
        end(casterId, EndReason.RELEASED, caster);
        if (caster != null && caster.isAlive()) {
            caster.hurt(source, amount);
        }
        return false;
    }

    /** The right mouse button in a worn body: that body's own trick. Shift splits the two spells. */
    public static void useBodyAbility(Player player) {
        Session session = BY_CASTER.get(player.getUUID());
        if (session == null) {
            return;
        }
        long now = player.level().getGameTime();
        Long ready = ABILITY_READY.get(player.getUUID());
        if (ready != null && now < ready) {
            return;
        }
        ABILITY_READY.put(player.getUUID(), now + ABILITY_COOLDOWN);
        MindBodyAbilities.use(player, session.ability, session.morphType, player.isShiftKeyDown());
    }

    /**
     * The creeper's body blows itself up: the blast breaks blocks and damages everything around,
     * the caster is thrown home alive, and the body itself is gone for good.
     */
    public static void detonateBody(LivingEntity user) {
        detonateBody(user, 3.0f);
    }

    /**
     * The blast with the body's own radius: a charged creeper doubles it
     * ({@code Creeper#explodeCreeper}: {@code explosionRadius * (powered ? 2 : 1)}, radius 3).
     */
    public static void detonateBody(LivingEntity user, float radius) {
        if (!(user instanceof Player player) || !isControlling(player)) {
            return;
        }
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        BODY_DESTROYED.put(player.getUUID(), player.level().getGameTime() + 5L);
        // The caster is the source, so the blast skips them: the body explodes, not the mind. The
        // ejection is queued for the next tick, which also keeps the blast's knockback away from
        // the real body after it is moved home.
        player.level().explode(player, x, y, z, radius, Level.ExplosionInteraction.BLOCK);
        PENDING_EJECT.add(player.getUUID());
    }

    /**
     * Lights the creeper's fuse ({@code Creeper#ignite}, the flint-and-steel press): the primed
     * sound plays once, and the body blows after the vanilla 30 ticks unless the caster walks
     * away from the spot it was lit on (see {@link #creeperFuseStep}).
     */
    public static void primeCreeperFuse(LivingEntity user) {
        if (!(user instanceof Player player) || !isControlling(player)
                || CREEPER_FUSE.containsKey(player.getUUID())) {
            return;
        }
        CREEPER_FUSE.put(player.getUUID(), new Fuse(0, player.position()));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, 1.0f, 0.5f);
        player.gameEvent(GameEvent.PRIME_FUSE);
    }

    /**
     * One tick of the creeper fuse, {@code Creeper#tick}: the swell burns up one a tick and the
     * body blows at 30. Walking more than seven blocks from the spot it was lit on douses it -
     * the same 49-square threshold {@code SwellGoal#tick} uses for its target.
     */
    private static void creeperFuseStep(Player player, Session session) {
        Fuse fuse = CREEPER_FUSE.get(player.getUUID());
        if (fuse == null) {
            return;
        }
        if (player.position().distanceTo(fuse.origin()) > 7.0d) {
            CREEPER_FUSE.remove(player.getUUID());
            return;
        }
        if (fuse.ticks() + 1 >= 30) {
            CREEPER_FUSE.remove(player.getUUID());
            detonateBody(player, session.victimTag.getBoolean("powered") ? 6.0f : 3.0f);
        } else {
            CREEPER_FUSE.put(player.getUUID(), new Fuse(fuse.ticks() + 1, fuse.origin()));
        }
    }

    /**
     * The evoker's wololo, {@code Evoker.EvokerWololoSpellGoal}: right-clicking a blue sheep in
     * an evoker body turns it red. The vanilla goal picks from sheep within sixteen blocks of the
     * caster; the event is cancelled so the sheep is not also brushed by the vanilla interaction.
     * The cast shares the 20-tick ability leash with the right-click spells.
     */
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        Session session = BY_CASTER.get(player.getUUID());
        if (session == null || !"minecraft:evoker".equals(session.morphType)
                || !(event.getTarget() instanceof Sheep sheep) || sheep.getColor() != DyeColor.BLUE) {
            return;
        }
        if (!player.getBoundingBox().inflate(16.0d, 4.0d, 16.0d)
                .contains(sheep.getX(), sheep.getY(), sheep.getZ())) {
            return;
        }
        long now = player.level().getGameTime();
        Long ready = ABILITY_READY.get(player.getUUID());
        if (ready != null && now < ready) {
            return;
        }
        ABILITY_READY.put(player.getUUID(), now + ABILITY_COOLDOWN);
        event.setCanceled(true);
        sheep.setColor(DyeColor.RED);
        Level level = player.level();
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.EVOKER_PREPARE_WOLOLO, SoundSource.HOSTILE, 1.0f, 1.0f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1.0f, 1.0f);
        // The vanilla casting particles, compressed into one burst at the sheep.
        for (int i = 0; i < 10; i++) {
            level.addParticle(ParticleTypes.ENTITY_EFFECT,
                    sheep.getX() + (player.getRandom().nextDouble() - 0.5d) * 0.6d,
                    sheep.getY() + 0.5d + player.getRandom().nextDouble() * 0.5d,
                    sheep.getZ() + (player.getRandom().nextDouble() - 0.5d) * 0.6d,
                    0.7d, 0.5d, 0.2d);
        }
    }

    /**
     * No experience while the mind is elsewhere: the body does the killing, and the caster should not
     * turn a borrowed body into a free level. Progress already on the player is untouched and comes
     * back with them.
     */
    @SubscribeEvent
    public static void onXpChange(PlayerXpEvent.XpChange event) {
        if (isControlling(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** The same rule for direct level changes, which some sources use instead of points. */
    @SubscribeEvent
    public static void onLevelChange(PlayerXpEvent.LevelChange event) {
        if (isControlling(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /**
     * A lethal blow on a worn body throws the mind home instead of killing the caster.
     *
     * <p>The body is borrowed, not the caster's life: when a hit would take the last of its health,
     * the hit is dropped and the transfer ends - the caster reappears at their own body with the
     * health they had before the transfer. This is the same rule as a blow on the mannequin, just
     * arriving from the other side.</p>
     */
    @SubscribeEvent
    public static void onLethalDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isControlling(player)) {
            return;
        }
        if (event.getAmount() < player.getHealth()) {
            return;
        }
        // Keep the caster in the body for the rest of this damage call: the blow's knockback is
        // applied after the event and would otherwise hit the real body at home. The ejection runs
        // on the next server tick (see onServerTick).
        event.setCanceled(true);
        PENDING_EJECT.add(player.getUUID());
    }

    /**
     * A death that bypassed the damage hook (a command, another mod writing health directly) still
     * must not kill the caster while they are wearing a body.
     *
     * @return true when the death was cancelled and turned into an ejection, so the caller skips its
     *     own cleanup.
     */
    public static boolean ejectOnDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isControlling(player)) {
            return false;
        }
        event.setCanceled(true);
        end(player.getUUID(), EndReason.EJECTED, player);
        return true;
    }

    /** Tells a player who starts tracking a morphed one what they are looking at. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ServerPlayer target)
                || !(event.getEntity() instanceof ServerPlayer watcher)) {
            return;
        }
        Session session = BY_CASTER.get(target.getUUID());
        if (session != null) {
            PacketHandler.sendToPlayer(
                    new ClientboundMorphPacket(target.getId(), session.morphType, session.morphName, session.morphHealth), watcher);
        }
    }

    @Nullable
    private static Player playerOf(UUID id) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.getPlayerList().getPlayer(id);
    }

    /** Keeps the body's attribute ownership intact and pays mastery for time spent in it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        Session session = BY_CASTER.get(player.getUUID());
        if (session == null) {
            return;
        }
        enforceBodyAttributes(player, session);
        // An archer body never runs dry: the vanilla shot spends the inventory's arrow (or the
        // thrown trident), and this puts the next one back by code.
        refillAmmo(player, session);
        // A body that is hurt by water in vanilla (enderman, blaze, snow golem, strider) keeps
        // that weakness while worn: the caster is a player entity, so its own aiStep would never
        // call isSensitiveToWater. The hurt call still goes through the normal damage pipeline,
        // including the lethal-hit ejection.
        if (session.waterSensitive && player.isInWaterRainOrBubble()) {
            player.hurt(player.damageSources().drown(), 1.0f);
        }
        // Undead and phantom bodies burn in daylight as their own mob would, helmet or not.
        if (session.sunSensitive && MindBodyAbilities.isSunBurnTick(player)) {
            player.setSecondsOnFire(8);
        }
        // The iron golem never runs out of air (IronGolem#decreaseAirSupply keeps the value).
        if ("minecraft:iron_golem".equals(session.morphType)) {
            player.setAirSupply(player.getMaxAirSupply());
        }
        // The body's own tick rules that a player entity never runs, one switch per body kind.
        switch (session.morphType) {
            case "minecraft:snow_golem" -> {
                // SnowGolem#aiStep: in a biome where the golem melts it takes 1 fire damage a tick.
                if (player.level().getBiome(player.blockPosition()).is(BiomeTags.SNOW_GOLEM_MELTS)) {
                    player.hurt(player.damageSources().onFire(), 1.0f);
                }
            }
            case "minecraft:axolotl" -> axolotlDryOut(player);
            case "minecraft:dolphin" -> dolphinDryOut(player);
            case "minecraft:bee" -> beeDrown(player);
            case "minecraft:chicken" -> {
                // Chicken#aiStep: a falling chicken flaps and slows its descent to 0.6 of it.
                Vec3 delta = player.getDeltaMovement();
                if (!player.onGround() && delta.y < 0.0d) {
                    player.setDeltaMovement(delta.multiply(1.0d, 0.6d, 1.0d));
                }
            }
            case "minecraft:pufferfish" -> pufferfishStep(player);
            case "minecraft:blaze" -> blazeFlightCeiling(player, session);
            case "minecraft:creeper" -> creeperFuseStep(player, session);
            default -> {
            }
        }
        if (player.level().getGameTime() % 20 == 0) {
            player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data ->
                    Mastery.recordCredit(player, data, NarutoAbilities.MIND_TRANSFER.get(), 20.0f / 300.0f));
        }
    }

    /**
     * Axolotl#handleAirSupply: out of water the axolotl's air runs down one a tick; once it is
     * gone the counter reaches -20 twenty ticks later, which deals 2 dry-out damage and resets
     * the air to 0, and the cycle repeats. Water refills the air to the axolotl's maximum. The
     * player's own air supply cannot carry this (it refills out of water), so the counter lives
     * here with the axolotl's vanilla numbers.
     */
    private static void axolotlDryOut(Player player) {
        if (player.isInWaterRainOrBubble()) {
            AXOLOTL_AIR.remove(player.getUUID());
            return;
        }
        int air = AXOLOTL_AIR.getOrDefault(player.getUUID(), 6000) - 1;
        AXOLOTL_AIR.put(player.getUUID(), air);
        if (air == -20) {
            AXOLOTL_AIR.put(player.getUUID(), 0);
            player.hurt(player.damageSources().dryOut(), 2.0f);
        }
    }

    /**
     * Dolphin#tick: out of water the moisture runs down one a tick from its 2400 start; at 0 and
     * below the dolphin takes 1 dry-out damage every tick until it is wet again, which refills
     * the moisture. The on-ground hop of the same method is AI movement and stays with the mob.
     */
    private static void dolphinDryOut(Player player) {
        if (player.isInWaterRainOrBubble()) {
            DOLPHIN_MOISTNESS.put(player.getUUID(), 2400);
            return;
        }
        int moistness = DOLPHIN_MOISTNESS.getOrDefault(player.getUUID(), 2400) - 1;
        DOLPHIN_MOISTNESS.put(player.getUUID(), moistness);
        if (moistness <= 0) {
            player.hurt(player.damageSources().dryOut(), 1.0f);
        }
    }

    /**
     * Bee#customServerAiStep: underwater for more than 20 ticks the bee drowns, 1 damage a tick
     * from then on; leaving the water resets the counter.
     */
    private static void beeDrown(Player player) {
        if (player.isInWaterOrBubble()) {
            int ticks = BEE_WATER_TICKS.merge(player.getUUID(), 1, Integer::sum);
            if (ticks > 20) {
                player.hurt(player.damageSources().drown(), 1.0f);
            }
        } else {
            BEE_WATER_TICKS.remove(player.getUUID());
        }
    }

    /**
     * The pufferfish body, in the vanilla order of one tick: the inflate/deflate clock
     * (Pufferfish#tick), then the puff goal that keeps the fish inflated while a scary mob is
     * within 2 blocks (PufferfishPuffGoal), then the touch of everything inside the hitbox
     * (Pufferfish#aiStep and #playerTouch): 1 + puff state damage and 60 * puff state ticks of
     * poison. Creative players are not scary (Pufferfish.SCARY_MOB); allies and the caster's
     * own pets are left alone, as everywhere else in the transfer.
     */
    private static void pufferfishStep(Player player) {
        int[] state = PUFFERFISH_STATE.computeIfAbsent(player.getUUID(), key -> new int[3]);
        // Pufferfish#tick: the inflate/deflate clock runs before the goals.
        if (state[0] > 0) {
            if (state[2] == 0) {
                state[2] = 1;
            } else if (state[0] > 40 && state[2] == 1) {
                state[2] = 2;
            }
            state[0]++;
        } else if (state[2] != 0) {
            if (state[1] > 60 && state[2] == 2) {
                state[2] = 1;
            } else if (state[1] > 100 && state[2] == 1) {
                state[2] = 0;
            }
            state[1]++;
        }
        // PufferfishPuffGoal: canUse looks for a scary mob within 2 blocks; start inflates,
        // stop deflates.
        boolean watched = false;
        for (LivingEntity candidate : player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(2.0d))) {
            // The body itself is never its own scare: vanilla's fish is a water mob and its own
            // selector skips it; a player body would answer "scary" by mob type, so it is
            // excluded here.
            if (candidate != player && isScaryToPufferfish(candidate)) {
                watched = true;
                break;
            }
        }
        if (watched) {
            if (state[0] == 0) {
                state[0] = 1;
                state[1] = 0;
            }
        } else {
            state[0] = 0;
        }
        // The touch itself, only while inflated.
        if (state[2] > 0 && player.isAlive()) {
            for (Mob candidate : player.level().getEntitiesOfClass(Mob.class,
                    player.getBoundingBox().inflate(0.3d))) {
                if (candidate.isAlive() && isScaryToPufferfish(candidate)
                        && !isFriendlyTo(player, candidate)) {
                    pufferfishTouch(player, candidate, state[2]);
                }
            }
            for (Player candidate : player.level().getEntitiesOfClass(Player.class,
                    player.getBoundingBox().inflate(0.3d))) {
                if (candidate instanceof ServerPlayer other && other != player
                        && !isFriendlyTo(player, other)) {
                    if (other.hurt(player.damageSources().mobAttack(player), 1 + state[2])) {
                        other.addEffect(new MobEffectInstance(MobEffects.POISON, 60 * state[2], 0), player);
                        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                SoundEvents.PUFFER_FISH_STING, SoundSource.NEUTRAL, 1.0f, 1.0f);
                    }
                }
            }
        }
    }

    /** Pufferfish#touch: the sting of one contact, damage first, poison only if it landed. */
    private static void pufferfishTouch(Player player, Mob target, int puffState) {
        if (target.hurt(player.damageSources().mobAttack(player), 1 + puffState)) {
            target.addEffect(new MobEffectInstance(MobEffects.POISON, 60 * puffState, 0), player);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PUFFER_FISH_STING, SoundSource.NEUTRAL, 1.0f, 1.0f);
        }
    }

    /** Pufferfish.SCARY_MOB: a creative player is not scary; an axolotl and every non-water mob is. */
    private static boolean isScaryToPufferfish(LivingEntity candidate) {
        if (candidate instanceof Player player && player.isCreative()) {
            return false;
        }
        return candidate.getType() == EntityType.AXOLOTL
                || candidate.getMobType() != net.minecraft.world.entity.MobType.WATER;
    }

    /** The caster and their friends are never stung by the body they wear. */
    private static boolean isFriendlyTo(Player self, LivingEntity candidate) {
        if (candidate == self) {
            return true;
        }
        if (Friends.isOwnSide(self, candidate)) {
            return true;
        }
        return candidate instanceof OwnableEntity ownable && self.getUUID().equals(ownable.getOwnerUUID());
    }

    /**
     * The blaze body keeps its flight but not its sky: the owner's rule is that the body may not
     * rise more than 6 blocks above the ground. Above that the flight is switched off and the
     * climb stopped; back at or below the ceiling the granted flight returns. The exit restores
     * the caster's own flight through {@link #clearMorph}, so nothing here is saved.
     */
    private static void blazeFlightCeiling(Player player, Session session) {
        if (!session.grantedFlight) {
            return;
        }
        int groundY = player.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(player.getX()), Mth.floor(player.getZ()));
        if (player.getY() - groundY > 6.0d) {
            if (player.getAbilities().mayfly) {
                player.getAbilities().mayfly = false;
                player.onUpdateAbilities();
            }
            Vec3 delta = player.getDeltaMovement();
            if (delta.y > 0.0d) {
                player.setDeltaMovement(delta.x, 0.0d, delta.z);
            }
        } else if (!player.getAbilities().mayfly) {
            player.getAbilities().mayfly = true;
            player.onUpdateAbilities();
        }
    }

    /** Drives the session forward: deadlines, deaths and bodies that walked out of the world. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        // Blows that would have killed a worn body are settled here, a tick after the damage call.
        if (!PENDING_EJECT.isEmpty()) {
            for (UUID casterId : new ArrayList<>(PENDING_EJECT)) {
                PENDING_EJECT.remove(casterId);
                if (BY_CASTER.containsKey(casterId)) {
                    end(casterId, EndReason.EJECTED, null);
                }
            }
        }
        if (BY_CASTER.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        boolean beat = now % 10 == 0;
        List<UUID> finished = new ArrayList<>();
        for (Session session : BY_CASTER.values()) {
            Player caster = server.getPlayerList().getPlayer(session.caster);
            if (caster == null || !caster.isAlive()) {
                finished.add(session.caster);
                continue;
            }
            if (now >= session.until) {
                finished.add(session.caster);
                continue;
            }
            if (beat && caster instanceof ServerPlayer serverPlayer) {
                PacketHandler.sendToPlayer(new ClientboundMindTimerPacket(
                        (int) Math.max(0L, session.until - now), session.totalTicks), serverPlayer);
            }
        }
        for (UUID casterId : finished) {
            end(casterId, EndReason.EXPIRED, null);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        for (Session session : new ArrayList<>(BY_CASTER.values())) {
            end(session.caster, EndReason.CASTER_GONE, null);
        }
        BY_CASTER.clear();
        CASTER_OF_DUMMY.clear();
        ABILITY_READY.clear();
        BODY_DESTROYED.clear();
        PENDING_EJECT.clear();
        AXOLOTL_AIR.clear();
        DOLPHIN_MOISTNESS.clear();
        BEE_WATER_TICKS.clear();
        PUFFERFISH_STATE.clear();
        STRAY_SHOTS.clear();
        CREEPER_FUSE.clear();
    }

    private static void goHome(Player caster, Session session) {
        ServerLevel destination = serverLevelOf(caster, session.homeDimension);
        if (destination == null) {
            return;
        }
        Vec3 homeSpot = session.home;
        if (destination == caster.level()) {
            caster.teleportTo(homeSpot.x, homeSpot.y, homeSpot.z);
        } else if (caster instanceof ServerPlayer serverPlayer) {
            serverPlayer.teleportTo(destination, homeSpot.x, homeSpot.y, homeSpot.z,
                    serverPlayer.getYRot(), serverPlayer.getXRot());
        }
    }

    @Nullable
    private static ServerLevel serverLevelOf(Entity entity, ResourceKey<Level> key) {
        MinecraftServer server = entity.getServer();
        if (server == null) {
            return null;
        }
        ResourceLocation id = key.location();
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    private static void fail(Player caster, String key, LivingEntity target) {
        caster.displayClientMessage(Component.translatable(key,
                Component.translatable(target.getType().getDescriptionId()).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.RED), true);
    }
}
