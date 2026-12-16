package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.network.BeastCarryBroadcast;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Beast carry: a small creature is taken into the caster's arms and held there.
 *
 * <p>The technique is a grip, not a throw. A ninja who has it can pick up a dog, a goat, a chicken or
 * a wounded ally's summon and simply keep it - the creature is held in the caster's arms for as long
 * as the chakra holds out, unable to run, unable to bite, and slowed to whatever the caster can carry.
 * It is how a beast is taken alive, or kept out of a fight it would lose.</p>
 *
 * <p>The body itself is not left standing in the caster's arms. Like Carry On does for the things
 * a player picks up, the creature is saved to NBT and removed from the world while it is held
 * ({@link #CARRIED_KEY}); only a client-side copy is drawn in the carrier's arms. That is what makes the
 * grip safe: the beast cannot be hit, cannot burn, cannot pick a fight, does not tick hunger or
 * despawning, and keeps its health, inventory, trades and name for the moment it is set down again.
 * The copy is sent to everyone who can see the carrier by {@link BeastCarryBroadcast}.</p>
 *
 * <p>Only something that can reasonably be lifted answers the grip: a monster or a boss is refused,
 * as is a pet that belongs to somebody else, and size is capped at the Carry On limits. The price per
 * tick and the slow on the carrier both grow with the creature's size and health, so a chicken is
 * almost free and a horse is a real burden.</p>
 */
public class BeastCarryAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "beast_carry");

    @Override
    protected float sageModeCostMultiplier() {
        return 0.5f;
    }

    /** Full entity NBT of the creature in the caster's arms, in the caster's persistent data. */
    public static final String CARRIED_KEY = "narutomod:carried_beast";

    /** The old shape of {@link #CARRIED_KEY}: a bare UUID left by the first version of the technique. */
    private static final String LEGACY_CARRIED_KEY = "narutomod:carried_entity";

    /** Display name captured with the body, so a drop can name it without rebuilding the entity. */
    private static final String NAME_KEY = "narutomod:carried_beast_name";

    /** Size-and-health weight of the body, used for the upkeep price and the carrier's slowdown. */
    private static final String WEIGHT_KEY = "narutomod:carried_beast_weight";

    /** Game time the grip has been paid up to; a lease, so a lost stance stops pinning at once. */
    public static final String CARRY_UNTIL_KEY = "narutomod:carry_until";

    /** Close enough to grab: a little beyond arm's reach, no further. */
    private static final double RANGE = 4.0d;

    /** Ticks the post-spend regeneration pause waits after paying for the grip. */
    private static final int CHAKRA_REGEN_DELAY = 10;

    /** How much the weight of the body multiplies the upkeep. */
    private static final float COST_WEIGHT_FACTOR = 1.0f;

    /** Anything tougher than this is not a beast to be carried - it is a boss. */
    private static final float BEAST_MAX_HEALTH = 50.0f;

    /** Carry On's survival limits: a creature wider or taller than this is not lifted. */
    private static final float MAX_WIDTH = 1.5f;
    private static final float MAX_HEIGHT = 2.2f;

    /** Speed penalty range, as a share of the carrier's movement speed. */
    private static final float MIN_SLOW = 0.10f;
    private static final float MAX_SLOW = 0.42f;
    private static final float SLOW_PER_WEIGHT = 0.20f;

    /** Mastery only softens the load, it never removes it. */
    private static final float MASTERY_SLOW_RELIEF = 0.35f;

    /** Stable id of the movement modifier, so it can be replaced as the load changes. */
    private static final UUID SLOW_ID = UUID.fromString("5f1f3a52-7f0a-4d6c-9c6b-2a2f0d1b6e41");
    private static final String SLOW_NAME = "narutoaddon:beast_carry_load";

    /**
     * How long the grip stays valid after the last paid tick. It only has to outlast a tick or two of
     * lag; keeping it short means a caster who dies or logs out does not leave a beast parked in NBT
     * by a stance nobody is refreshing.
     */
    private static final int LEASE_TICKS = 40;

    private static final String NOTARGET = "jutsu.fail.beast_carry.notarget";
    private static final String TOO_BIG = "jutsu.fail.beast_carry.toobig";
    private static final String UNWILLING = "jutsu.fail.beast_carry.unwilling";

    /** NBT keys that describe where a body was, not what it is: never carry those to a new spot. */
    private static final String[] STRIP_ON_PICKUP = {
            "Pos", "Motion", "FallDistance", "PortalCooldown", "HurtTime", "HurtByTimestamp", "Fire",
            "Passengers"
    };

    @Override
    public int noiseRadius() {
        return 0;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // Refused rather than paid for when there is nothing to lift or the target refuses the grip:
        // a stance that costs chakra without holding the requested creature is not what the caster asked for.
        LivingEntity beast = null;
        if (!isCarrying(player)) {
            Target target = lookForTarget(player);
            if (target.beast() == null || !target.refusal().isEmpty()) {
                refuse(player, ninjaData, target);
                return false;
            }
            beast = target.beast();
        }

        float weight = beast != null ? weightOf(beast) : weight(player);
        // The grip drains on the shared curve (mastery is already inside it), multiplied by the
        // weight of the body so a horse costs far more than a chicken.
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData)
                * (1.0f + weight * COST_WEIGHT_FACTOR);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        CompoundTag tag = player.getPersistentData();
        if (!isCarrying(player)) {
            Target target = lookForTarget(player);
            if (target.beast() != null && target.refusal().isEmpty()) {
                capture(player, target.beast());
            }
        }
        tag.putLong(CARRY_UNTIL_KEY, player.level().getGameTime() + LEASE_TICKS);
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
    }

    /** @return whether a body is currently stored in this caster's arms. */
    public static boolean isCarrying(Player player) {
        return player.getPersistentData().contains(CARRIED_KEY, Tag.TAG_COMPOUND);
    }

    /** A copy of the stored body NBT, or null when the arms are empty. */
    @Nullable
    public static CompoundTag storedTag(Player player) {
        CompoundTag persistent = player.getPersistentData();
        return persistent.contains(CARRIED_KEY, Tag.TAG_COMPOUND)
                ? persistent.getCompound(CARRIED_KEY).copy()
                : null;
    }

    /** The weight of the stored body, or zero when nothing is held. */
    public static float weight(Player player) {
        return isCarrying(player) ? player.getPersistentData().getFloat(WEIGHT_KEY) : 0.0f;
    }

    /** Size and health of a body as one number; the upkeep and the slow are both built on it. */
    public static float weightOf(LivingEntity beast) {
        float size = beast.getBbWidth() * beast.getBbHeight();
        return Mth.clamp(size * 0.6f + beast.getMaxHealth() * 0.02f, 0.15f, 2.0f);
    }

    /** Pushes the lease forward; a body that is still held after a relog is not dropped at once. */
    public static void refreshLease(Player player) {
        if (isCarrying(player)) {
            player.getPersistentData().putLong(CARRY_UNTIL_KEY, player.level().getGameTime() + LEASE_TICKS);
        }
    }

    /**
     * Per-tick server upkeep that does not depend on the technique being paid for: the load on the
     * carrier, and the safety net for a stored body whose stance has gone away without a proper end.
     */
    public static void serverTick(Player player, INinjaData ninjaData) {
        if (!isCarrying(player)) {
            clearCarrySlow(player);
            // Old saves may still hold the UUID shape; it no longer means anything.
            player.getPersistentData().remove(LEGACY_CARRIED_KEY);
            return;
        }
        applyCarrySlow(player, ninjaData);
        if (ToggleState.isActive(ninjaData, ID)) {
            return;
        }
        long lease = player.getPersistentData().getLong(CARRY_UNTIL_KEY);
        if (player.level().getGameTime() > lease) {
            release(player, true);
            ToggleState.clear(ninjaData, ID);
        }
    }

    /** Death takes the body out of the caster's hands and ends the stance for the new one. */
    public static void dropOnDeath(Player player, INinjaData ninjaData) {
        if (isCarrying(player)) {
            release(player, false);
        }
        ToggleState.clear(ninjaData, ID);
        clearCarrySlow(player);
    }

    /**
     * Sets the stored body down in front of the caster and clears the grip. The body is rebuilt from
     * NBT, so it comes back with its health, inventory, trades, name and taming intact.
     */
    public static void release(Player player, boolean announce) {
        CompoundTag persistent = player.getPersistentData();
        boolean held = persistent.contains(CARRIED_KEY, Tag.TAG_COMPOUND);
        CompoundTag body = held ? persistent.getCompound(CARRIED_KEY).copy() : null;
        String name = persistent.getString(NAME_KEY);
        clearStored(player);
        clearCarrySlow(player);

        if (held && body != null && player.level() instanceof ServerLevel level) {
            EntityType.create(body, level).ifPresentOrElse(beast -> {
                place(level, player, beast);
                level.addFreshEntity(beast);
                if (beast instanceof Mob mob) {
                    mob.playAmbientSound();
                }
            }, () -> org.slf4j.LoggerFactory.getLogger("narutoaddon")
                    .warn("Could not restore carried beast for {}: {}", player.getName().getString(), body));
        }

        if (announce && held && !name.isEmpty()) {
            player.displayClientMessage(Component.translatable("jutsu.beast_carry.setdown",
                    Component.literal(name)).withStyle(ChatFormatting.GREEN), true);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            BeastCarryBroadcast.broadcast(serverPlayer);
        }
    }

    /** Clears the stored body without changing the stance; used by whitelist/login cleanup. */
    public static void clearStored(Player player) {
        CompoundTag persistent = player.getPersistentData();
        persistent.remove(CARRIED_KEY);
        persistent.remove(NAME_KEY);
        persistent.remove(WEIGHT_KEY);
        persistent.remove(CARRY_UNTIL_KEY);
        persistent.remove(LEGACY_CARRIED_KEY);
    }

    /** The creature the caster is looking at that is small enough to carry, or the reason why not. */
    private static Target lookForTarget(Player player) {
        Entity looked = Targeting.lookedAtEntity(player, RANGE);
        if (!(looked instanceof LivingEntity beast)
                || beast == player
                || !beast.isAlive()
                || beast.isSpectator()) {
            return new Target(null, NOTARGET);
        }
        // People are not beasts, and neither is a copy wearing somebody's face.
        if (beast instanceof Player || beast instanceof ShadowCloneEntity) {
            return new Target(beast, UNWILLING);
        }
        if (beast.getMaxHealth() > BEAST_MAX_HEALTH
                || beast.getBbWidth() > MAX_WIDTH
                || beast.getBbHeight() > MAX_HEIGHT) {
            return new Target(beast, TOO_BIG);
        }
        if (beast.getType().getCategory() == MobCategory.MONSTER || beast instanceof Enemy) {
            return new Target(beast, UNWILLING);
        }
        if (beast instanceof OwnableEntity owned) {
            UUID owner = owned.getOwnerUUID();
            if (owner != null && !owner.equals(player.getUUID())) {
                return new Target(beast, UNWILLING);
            }
        }
        // Do not yank a rider off its mount; anything else riding the beast is ejected on pickup.
        if (beast.getPassengers().stream().anyMatch(passenger -> passenger instanceof Player)) {
            return new Target(beast, UNWILLING);
        }
        return new Target(beast, "");
    }

    /** Saves the body to the caster and takes it out of the world. */
    private static void capture(Player player, LivingEntity beast) {
        beast.ejectPassengers();
        if (beast.isPassenger()) {
            beast.stopRiding();
        }
        if (beast instanceof Mob mob) {
            mob.dropLeash(true, true);
        }

        CompoundTag body = new CompoundTag();
        beast.saveWithoutId(body);
        body.putString("id", EntityType.getKey(beast.getType()).toString());
        for (String key : STRIP_ON_PICKUP) {
            body.remove(key);
        }

        CompoundTag persistent = player.getPersistentData();
        persistent.put(CARRIED_KEY, body);
        persistent.putString(NAME_KEY, beast.getDisplayName().getString());
        persistent.putFloat(WEIGHT_KEY, weightOf(beast));
        persistent.remove(LEGACY_CARRIED_KEY);

        beast.discard();
        player.displayClientMessage(Component.translatable("jutsu.beast_carry.lifted",
                beast.getDisplayName()).withStyle(ChatFormatting.GREEN), true);
        if (player instanceof ServerPlayer serverPlayer) {
            BeastCarryBroadcast.broadcast(serverPlayer);
        }
    }

    /** Puts a rebuilt body on solid ground in front of the caster, or at their feet as a fallback. */
    private static void place(ServerLevel level, Player player, Entity beast) {
        Direction facing = player.getDirection();
        int fx = facing.getStepX();
        int fz = facing.getStepZ();
        int[][] candidates = {{2, 0}, {1, 1}, {0, 2}, {-1, 1}, {-2, 0}, {-1, -1}, {0, -2}, {1, -1}, {0, 0}};
        for (int[] offset : candidates) {
            double x = player.getX() + fx * offset[0] - fz * offset[1];
            double z = player.getZ() + fz * offset[0] + fx * offset[1];
            beast.setPos(x, player.getY(), z);
            beast.setDeltaMovement(Vec3.ZERO);
            if (level.noCollision(beast)) {
                beast.setOldPosAndRot();
                return;
            }
        }
        beast.setPos(player.getX(), player.getY(), player.getZ());
        beast.setDeltaMovement(Vec3.ZERO);
        beast.setOldPosAndRot();
    }

    /** Applies the load of the body to the carrier's movement speed. */
    private static void applyCarrySlow(Player player, INinjaData ninjaData) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        float weight = Math.max(0.15f, weight(player));
        float mastery = Mastery.level(ninjaData, NarutoAbilities.BEAST_CARRY.get());
        float penalty = Math.min(MAX_SLOW, MIN_SLOW + SLOW_PER_WEIGHT * weight)
                * (1.0f - MASTERY_SLOW_RELIEF * mastery);

        AttributeModifier existing = speed.getModifier(SLOW_ID);
        if (existing != null && Math.abs(existing.getAmount() + penalty) < 0.005d) {
            return;
        }
        if (existing != null) {
            speed.removeModifier(existing);
        }
        speed.addTransientModifier(new AttributeModifier(SLOW_ID, SLOW_NAME, -penalty,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** Gives the carrier their speed back; safe to call when nothing is held. */
    public static void clearCarrySlow(Player player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeModifier existing = speed == null ? null : speed.getModifier(SLOW_ID);
        if (existing != null) {
            speed.removeModifier(existing);
        }
    }

    private void refuse(Player player, INinjaData ninjaData, Target target) {
        Component technique = Component.translatable(this.getTranslationKey(ninjaData))
                .withStyle(ChatFormatting.YELLOW);
        Component message;
        if (TOO_BIG.equals(target.refusal())) {
            message = Component.translatable(TOO_BIG, target.beast().getDisplayName(), technique);
        } else if (UNWILLING.equals(target.refusal())) {
            message = Component.translatable(UNWILLING, target.beast().getDisplayName());
        } else {
            message = Component.translatable(NOTARGET, technique);
        }
        player.displayClientMessage(message.copy().withStyle(ChatFormatting.RED), true);
    }

    /**
     * A stance is mastered by the time it is up, so the credit is paid per active tick from
     * {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The creature is drawn from the server's copy; the client holds no state of its own.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        release(player, true);
    }

    /** One look at a candidate: the body to lift, or the line explaining why it cannot be lifted. */
    private record Target(@Nullable LivingEntity beast, String refusal) {
    }
}
