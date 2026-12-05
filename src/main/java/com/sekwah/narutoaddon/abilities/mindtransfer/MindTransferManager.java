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
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    /** How long the hold lasts against a body of no great strength, before mastery and resistance. */
    private static final int BASE_TICKS = 400;

    /** Even the sturdiest body gives way eventually, so no hold drags on forever. */
    private static final int MIN_TICKS = 60;

    /** Health at which a body is considered fully resistant to being worn. */
    private static final float RESIST_HEALTH = 100.0f;

    /** How much of the duration a fully resistant body can take away. */
    private static final float RESIST_FACTOR = 0.75f;

    /** The cooldown a miss leaves behind, before mastery takes its share off. */
    public static final int MISS_COOLDOWN = 200;

    /** A player is 1.8 blocks tall; the mob's height is read against that for the hitbox. */
    private static final float PLAYER_HEIGHT = 1.8f;

    /** At the smallest, a morph is a large bird; at the largest, a ghast. */
    private static final float MIN_SCALE = 0.4f;
    private static final float MAX_SCALE = 4.0f;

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
                           List<Borrowed> borrowedGear) {
    }

    /**
     * A copy of the worn body's own equipment, put into one of the caster's slots for the duration of
     * the hold. The stack is kept by identity on purpose: the exit has to tell this very stack apart
     * from loot, even if it was moved to another slot or damaged in the meantime.
     */
    private record Borrowed(ItemStack stack, int count) {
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
        int duration = controlTicks(target, ninjaData);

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
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            net.minecraft.world.item.ItemStack stack = target.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                net.minecraft.world.item.ItemStack copy = stack.copy();
                caster.setItemSlot(slot, copy);
                borrowedGear.add(new Borrowed(copy, copy.getCount()));
            }
        }

        boolean grantedFlight = MindBodyAbilities.flies(target);
        boolean grantedWater = MindBodyAbilities.breathesWater(target);
        boolean grantedFire = MindBodyAbilities.isFireProof(target);
        Session session = new Session(caster.getUUID(), victimTag, morphType, morphName,
                target.getMobType(), target.getMaxHealth(), ability, scale,
                dummy.getUUID(), level.dimension(), caster.position(), level.dimension(),
                level.getGameTime() + duration, duration, inventory, selectedSlot, caster.getHealth(),
                caster.getAbilities().mayfly, caster.getAbilities().flying,
                grantedFlight, grantedWater, grantedFire, borrowedGear);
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

    /** How long this body can be worn: the sturdier it is, the sooner it pushes the mind out. */
    private static int controlTicks(LivingEntity target, INinjaData ninjaData) {
        float resistance = Math.min(1.0f, target.getMaxHealth() / RESIST_HEALTH);
        int baseTicks = Math.max(MIN_TICKS,
                Math.round(BASE_TICKS * (1.0f - RESIST_FACTOR * resistance)));
        return MindTransferAbility.scaledControlTicks(ninjaData, baseTicks);
    }

    /** Puts the worn body on the caster: its size, its strength, its speed and its element. */
    private static void applyMorph(Player caster, LivingEntity body, Session session) {
        // Base values, not current ones: the body's gear was just copied onto the caster, and the
        // item modifiers only land on the next tick. Comparing current values here would add the
        // body's bonus now and the same bonus again with the gear a tick later.
        applyDifference(caster, Attributes.MAX_HEALTH, MORPH_HEALTH, "mind_health",
                base(body, Attributes.MAX_HEALTH), AttributeModifier.Operation.ADDITION);
        applyDifference(caster, Attributes.ARMOR, MORPH_ARMOR, "mind_armor",
                base(body, Attributes.ARMOR), AttributeModifier.Operation.ADDITION);
        applyDifference(caster, Attributes.ARMOR_TOUGHNESS, MORPH_TOUGHNESS, "mind_toughness",
                base(body, Attributes.ARMOR_TOUGHNESS), AttributeModifier.Operation.ADDITION);
        applyDifference(caster, Attributes.KNOCKBACK_RESISTANCE, MORPH_KNOCKBACK, "mind_knockback",
                base(body, Attributes.KNOCKBACK_RESISTANCE), AttributeModifier.Operation.ADDITION);
        // Step height is not granted by gear, so its current value is the honest one here.
        applyDifference(caster, ForgeMod.STEP_HEIGHT_ADDITION.get(), MORPH_STEP, "mind_step",
                body.getStepHeight(), AttributeModifier.Operation.ADDITION);

        AttributeInstance damage = caster.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            damage.removeModifier(MORPH_DAMAGE);
            double bonus = base(body, Attributes.ATTACK_DAMAGE) - damage.getBaseValue();
            if (Math.abs(bonus) > 1.0E-6) {
                damage.addTransientModifier(new AttributeModifier(MORPH_DAMAGE, "mind_damage",
                        bonus, AttributeModifier.Operation.ADDITION));
            }
        }

        AttributeInstance speed = caster.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(MORPH_SPEED);
            // Half to double the caster's pace: a ghast's raw speed attribute would make a walking
            // body uncontrollable, and a slime's would make it crawl.
            double factor = Mth.clamp(
                    base(body, Attributes.MOVEMENT_SPEED) / Math.max(1.0E-4, speed.getBaseValue()) - 1.0d,
                    -0.5d, 1.0d);
            if (Math.abs(factor) > 1.0E-6) {
                speed.addTransientModifier(new AttributeModifier(MORPH_SPEED, "mind_speed",
                        factor, AttributeModifier.Operation.MULTIPLY_TOTAL));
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
        caster.setHealth(Math.max(1.0f, Math.min(caster.getMaxHealth(), body.getHealth())));
    }

    /** Adds the body's value over the caster's as one modifier, never stacking on a stale one. */
    private static void applyDifference(Player caster, Attribute attribute, UUID id,
                                        String name, double bodyValue, AttributeModifier.Operation operation) {
        AttributeInstance instance = caster.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(id);
        double difference = bodyValue - instance.getBaseValue();
        if (Math.abs(difference) > 1.0E-6) {
            instance.addTransientModifier(new AttributeModifier(id, name, difference, operation));
        }
    }

    /** The attribute's own value, without gear, potions or other modifiers. */
    private static double base(LivingEntity entity, Attribute attribute) {
        AttributeInstance instance = entity.getAttribute(attribute);
        return instance == null ? 0.0d : instance.getBaseValue();
    }

    /** Takes the worn body off the caster and puts their own attributes and flight back. */
    private static void clearMorph(Player caster, Session session) {
        removeModifier(caster, Attributes.MAX_HEALTH, MORPH_HEALTH);
        removeModifier(caster, Attributes.ATTACK_DAMAGE, MORPH_DAMAGE);
        removeModifier(caster, Attributes.ARMOR, MORPH_ARMOR);
        removeModifier(caster, Attributes.ARMOR_TOUGHNESS, MORPH_TOUGHNESS);
        removeModifier(caster, Attributes.KNOCKBACK_RESISTANCE, MORPH_KNOCKBACK);
        removeModifier(caster, Attributes.MOVEMENT_SPEED, MORPH_SPEED);
        removeModifier(caster, ForgeMod.STEP_HEIGHT_ADDITION.get(), MORPH_STEP);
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

    private static void removeModifier(Player caster, Attribute attribute, UUID id) {
        AttributeInstance instance = caster.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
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
        MindBodyAbilities.onMeleeHit(player, victim, session.morphType);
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

    /** The right mouse button in a worn body: that body's own trick. */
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
        MindBodyAbilities.use(player, session.ability, session.morphType);
    }

    /**
     * The creeper's body blows itself up: the blast breaks blocks and damages everything around,
     * the caster is thrown home alive, and the body itself is gone for good.
     */
    public static void detonateBody(LivingEntity user) {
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
        player.level().explode(player, x, y, z, 3.0f, Level.ExplosionInteraction.BLOCK);
        PENDING_EJECT.add(player.getUUID());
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

    /** Pays mastery for the time spent inside another body. */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (!BY_CASTER.containsKey(player.getUUID())) {
            return;
        }
        if (player.level().getGameTime() % 20 == 0) {
            player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data ->
                    Mastery.recordCredit(player, data, NarutoAbilities.MIND_TRANSFER.get(), 20.0f / 300.0f));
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
