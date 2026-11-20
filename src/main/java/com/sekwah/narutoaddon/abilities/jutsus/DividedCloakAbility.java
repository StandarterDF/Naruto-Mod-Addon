package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.friends.Friends;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * The vessel's chakra pulled out thin and shared: a cloak that covers the caster's side rather than
 * the caster alone.
 *
 * <p>It does very little for one body - a couple of points of armour, a point of force, a little
 * speed and a slow mend - and that is the point. What it is for is a squad: everybody standing close
 * enough to be under the caster's shadow is under the same cloak, and the chakra of a sealed beast
 * is enough to keep a line of ninja standing. An ally is not merely hardened by it, the way the canon
 * shared cloak worked: their wounds close, their blows land harder while the caster is learned
 * enough to give more, and, above all, the caster's own chakra is poured into them so an exhausted
 * ninja can keep fighting. The threads are visible from the caster's hand to each body they reach,
 * so it is always clear who is being carried and who has walked out of reach.</p>
 *
 * <p>It is the cheapest form of the branch: nothing in it spends the vessel beyond the wear that time
 * puts on any vessel, so it is the one form a caster can keep up through a long fight. It is worn
 * alongside the settled cloak rather than instead of it - one body carries the beast's strength, the
 * cloak divides what is left over the line - and neither closes the other (see
 * {@code abilities/ModeBus}).</p>
 */
public class DividedCloakAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** A cloak makes no more noise than a coat. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    /** C C B B A B - the seal, then one more key for the sharing. */
    public static final long COMBO = 21131L;

    public static final ResourceLocation ID = new ResourceLocation("narutomod", "divided_cloak");

    @Override
    protected float sageModeCostMultiplier() {
        return 0.5f;
    }

    /** The mark that says the cloak is up, refreshed every active tick. */
    public static final String UNTIL_TAG = "narutomod:divided_cloak_until";

    /** Stable ids, so the modifiers are updated rather than stacked. */
    private static final UUID ARMOUR_MODIFIER_ID = UUID.fromString("6b1d3e52-0a94-4c77-b2f8-51ce9d0a7f33");
    private static final UUID DAMAGE_MODIFIER_ID = UUID.fromString("a09c7f14-2e58-4b31-9d06-3f7b81c25e10");
    private static final UUID SPEED_MODIFIER_ID = UUID.fromString("2f5c81a4-6d17-4a0e-9c3b-8e4d7a13b5c2");

    /**
     * What the cloak gives the caster, at no mastery and at full mastery. The armour and the force
     * grow with the technique; the speed is a fraction of the body's own pace rather than a flat
     * bonus, so it never fights with boots or another stance.
     */
    private static final double ARMOUR_MIN = 2.0d;
    private static final double ARMOUR_MAX = 4.0d;
    private static final double DAMAGE_MIN = 1.0d;
    private static final double DAMAGE_MAX = 2.0d;
    private static final double SPEED_MIN = 0.05d;
    private static final double SPEED_MAX = 0.10d;

    /** How far the cloak reaches: close enough to be a fighting line, not a field. */
    private static final double SHARE_RANGE_MIN = 6.0d;
    private static final double SHARE_RANGE_MAX = 8.0d;

    /** How much of the caster's chakra is poured into one ally, per share tick. */
    private static final float CHAKRA_SHARE_MIN = 1.0f;
    private static final float CHAKRA_SHARE_MAX = 3.0f;

    /** How often the chakra is shared: once a second, so it reads as a flow and not a teleport. */
    private static final int CHAKRA_INTERVAL = 20;

    /** How long a share lasts. Renewed every half second, so this is only how long it lingers. */
    private static final int EFFECT_DURATION = 100;

    /** How often the worn effects are refreshed: every half second, not every tick. */
    private static final int EFFECT_REFRESH = 10;

    /** Chakra paid to pull the cloak open, before mastery, and every tick it is worn. */
    private static final float OPEN_COST = 20.0f;
    private static final float UPKEEP = 0.2f;

    private static final int CHAKRA_REGEN_DELAY = 10;

    /** How far ahead the mark is kept while the cloak is worn. */
    private static final int MARK_GRACE = 10;

    /** How often the threads are redrawn, and how finely each one is dotted. */
    private static final int THREAD_INTERVAL = 4;
    private static final int MAX_THREAD_POINTS = 8;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public long defaultCombo() {
        return COMBO;
    }

    /**
     * Refuses the switch-on before the stance joins the set when there is no vessel to share.
     * Without this the cloak flicks on and straight back off on the next upkeep tick.
     */
    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (SealVesselAbility.integrity(player) <= 0) {
            player.displayClientMessage(Component.translatable("jutsu.fail.seal_vessel.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (SealVesselAbility.integrity(player) <= 0) {
            player.displayClientMessage(Component.translatable("jutsu.fail.seal_vessel.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= player.level().getGameTime();
        float cost = this.masteryCost(ninjaData, opening ? OPEN_COST : UPKEEP);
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
        // A stance is mastered by the time it is worn, not by switching it on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        float mastery = Mastery.level(ninjaData, ID);
        long now = player.level().getGameTime();
        boolean opening = player.getPersistentData().getLong(UNTIL_TAG) <= now;
        applyModifiers(player, mastery);
        if (opening || player.tickCount % EFFECT_REFRESH == 0) {
            // Visible and not ambient, refreshed every half second: a short ambient effect re-sent
            // every tick froze the HUD timer and made the icons flicker. The caster's own speed,
            // armour and force are attribute modifiers instead, so ending the cloak can take back
            // exactly what it handed out and never strip a potion in the process.
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, EFFECT_DURATION, 0, false, false, true));
        }
        player.getPersistentData().putLong(UNTIL_TAG, now + MARK_GRACE);

        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (opening) {
            level.sendParticles(ParticleTypes.SOUL, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    30, 0.6d, 0.7d, 0.6d, 0.02d);
            level.playSound(null, player, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.8f, 1.2f);
        } else if (player.tickCount % 5 == 0) {
            level.sendParticles(ParticleTypes.SOUL, player.getX(),
                    player.getY() + player.getBbHeight() * 0.8d, player.getZ(),
                    2, 0.35d, 0.5d, 0.35d, 0.005d);
        }
        share(level, player, ninjaData, mastery);
    }

    /**
     * Hands the cloak to everybody on the caster's side within reach. The gifts are given as short
     * effects rather than attribute modifiers: an effect expires on its own, so an ally who walks out
     * of range or a caster who dies does not leave a body carrying somebody else's chakra for ever.
     * The chakra itself is the exception - it is moved once a second from the caster's pool into an
     * ally's, which is what makes the cloak a support form rather than a small pile of buffs.
     */
    private static void share(ServerLevel level, Player caster, INinjaData casterData, float mastery) {
        double range = SHARE_RANGE_MIN + (SHARE_RANGE_MAX - SHARE_RANGE_MIN) * mastery;
        List<LivingEntity> allies = level.getEntitiesOfClass(LivingEntity.class,
                caster.getBoundingBox().inflate(range),
                target -> target != caster && target.isAlive() && !target.isSpectator()
                        && Friends.isOwnSide(caster, target));
        boolean drawThreads = caster.tickCount % THREAD_INTERVAL == 0;
        boolean refresh = caster.tickCount % EFFECT_REFRESH == 0;
        boolean feed = caster.tickCount % CHAKRA_INTERVAL == 0;
        // A learned caster gives a heavier cloak: harder skin, heavier hands.
        int resistance = mastery >= 0.5f ? 1 : 0;
        int strength = mastery >= 0.75f ? 1 : 0;
        float chakra = CHAKRA_SHARE_MIN + (CHAKRA_SHARE_MAX - CHAKRA_SHARE_MIN) * mastery;
        for (LivingEntity ally : allies) {
            if (refresh) {
                ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, EFFECT_DURATION, resistance, false, false, true));
                ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, EFFECT_DURATION, strength, false, false, true));
                ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, EFFECT_DURATION, 0, false, false, true));
                ally.addEffect(new MobEffectInstance(MobEffects.REGENERATION, EFFECT_DURATION, 0, false, false, true));
            }
            if (drawThreads) {
                drawThread(level, caster, ally);
            }
            if (feed && ally instanceof Player player) {
                feedChakra(casterData, player, chakra);
            }
        }
    }

    /**
     * Moves a sip of the caster's chakra into an ally's pool. A share is capped by what the caster
     * still has and by the room in the ally's bar, so a full or empty body simply does not drink.
     */
    private static void feedChakra(INinjaData casterData, Player ally, float amount) {
        INinjaData allyData = ally.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (allyData == null || ally.isSpectator()) {
            return;
        }
        float room = allyData.getMaxChakra() - allyData.getChakra();
        float available = casterData.getChakra();
        float moved = Math.min(Math.min(amount, room), available);
        if (moved <= 0.01f) {
            return;
        }
        casterData.addChakra(-moved);
        allyData.addChakra(moved);
    }

    /** A thin thread of soul-motes from the caster's hand to the body it is carrying. */
    private static void drawThread(ServerLevel level, Player caster, LivingEntity ally) {
        Vec3 hand = JutsuEffects.handPosition(caster);
        Vec3 target = ally.position().add(0.0d, ally.getBbHeight() * 0.5d, 0.0d);
        Vec3 span = target.subtract(hand);
        int points = Math.max(2, Math.min(MAX_THREAD_POINTS, (int) (span.length() * 1.5d)));
        for (int i = 1; i <= points; i++) {
            Vec3 at = hand.add(span.scale(i / (double) (points + 1)));
            level.sendParticles(ParticleTypes.SOUL, at.x, at.y, at.z, 1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
    }

    /** Re-applied every tick so a lost modifier comes back and a growing one keeps up with mastery. */
    private static void applyModifiers(Player player, float mastery) {
        double armour = ARMOUR_MIN + (ARMOUR_MAX - ARMOUR_MIN) * mastery;
        double damage = DAMAGE_MIN + (DAMAGE_MAX - DAMAGE_MIN) * mastery;
        double speed = SPEED_MIN + (SPEED_MAX - SPEED_MIN) * mastery;
        setModifier(player.getAttribute(Attributes.ARMOR), ARMOUR_MODIFIER_ID, "narutomod:divided_cloak",
                armour, AttributeModifier.Operation.ADDITION);
        setModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE_MODIFIER_ID,
                "narutomod:divided_cloak_damage", damage, AttributeModifier.Operation.ADDITION);
        setModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), SPEED_MODIFIER_ID,
                "narutomod:divided_cloak_speed", speed, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    /** Replaces a modifier whose amount has changed, so mastery growth is not frozen at the first tick. */
    private static void setModifier(AttributeInstance attribute, UUID id, String name,
                                    double amount, AttributeModifier.Operation operation) {
        if (attribute == null) {
            return;
        }
        AttributeModifier existing = attribute.getModifier(id);
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1.0E-6d) {
            return;
        }
        if (existing != null) {
            attribute.removeModifier(id);
        }
        attribute.addTransientModifier(new AttributeModifier(id, name, amount, operation));
    }

    /**
     * Takes the cloak off the caster's attributes and drops its mark. The effects it handed out -
     * the caster's own mend and the allies' shares - are never stripped here: they are short-lived
     * and expire by themselves, and removing them by effect id would take a potion or another
     * stance's boon with them.
     */
    public static void clear(Player player) {
        player.getPersistentData().remove(UNTIL_TAG);
        AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
        if (armour != null) {
            armour.removeModifier(ARMOUR_MODIFIER_ID);
        }
        AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            damage.removeModifier(DAMAGE_MODIFIER_ID);
        }
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SPEED_MODIFIER_ID);
        }
    }

    /** @return whether the cloak is currently worn, asked by anything that leans on the stance. */
    public static boolean isActive(Player player) {
        return player.getPersistentData().getLong(UNTIL_TAG) > player.level().getGameTime();
    }

    /** A stance is mastered by the time it is up, so the credit is paid per tick above. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The effects and attributes are synced from the server, so there is nothing to do here.
    }

    /** Dropping the cloak takes its mark and its gifts with it; the allies' shares expire on their own. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        clear(player);
    }
}
