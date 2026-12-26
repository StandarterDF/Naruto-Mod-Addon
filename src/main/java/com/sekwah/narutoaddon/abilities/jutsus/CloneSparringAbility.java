package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sparring with a copy of yourself: a shadow clone is taken aside and both bodies train against each
 * other.
 *
 * <p>The spar is a stance, not a hold: switching it on picks one of the caster's own copies, makes it
 * unkillable and sends it at the caster, and switching it off ends the bout and turns the copy
 * friendly again. Both halves of the pair learn from the exchange, the copy's blows are pulled (see
 * {@code SummonMedicineEvents}) so a training bout cannot turn into a funeral, and the caster's own
 * blows on the copy pay a little experience - more of it as the technique is mastered.</p>
 *
 * <p>The partner is caught once, when the stance is opened, and kept for as long as it is up - a
 * caster cannot swap partners mid-exchange to farm credit from a whole squad. It has to be one of the
 * caster's own clones: training against somebody else's copy is not training your technique.</p>
 */
public class CloneSparringAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "clone_sparring");

    /**
     * Marks a clone as sparring, with the game time it stops being a spar. The damage hook in
     * {@code SummonMedicineEvents} reads this, so the name is shared rather than private.
     */
    public static final String SPARRING_UNTIL_KEY = "narutomod:sparring_until";

    /** How far a partner can be picked up from. */
    private static final double RANGE = 8.0d;

    /**
     * How far the partner may drift before the spar is broken off. Wider than the pick-up range so a
     * clone that steps back from a blow does not end the session.
     */
    private static final double LEASH = 12.0d;

    /** Ticks before the caster's own regeneration resumes after paying for the spar. */
    private static final int CHAKRA_REGEN_DELAY = 0;

    /**
     * How long the mark lasts past the last tick of the stance. Long enough to cover the gap between
     * two server ticks, short enough that the copy stops being a training dummy the moment the stance
     * is switched off.
     */
    private static final int MARK_HOLD_TICKS = 40;

    /** Ticks between the two mastery payments of a spar. */
    private static final int MASTERY_INTERVAL = 20;

    /** A spar is quiet work, not a battle cry. */
    private static final int NOISE_RADIUS = 8;

    /**
     * The partner of every caster currently sparring. The ability is a registry singleton, so this is
     * the one place that state lives; it is dropped when the stance ends.
     */
    private final Map<UUID, UUID> partners = new HashMap<>();

    @Override
    public int noiseRadius() {
        return NOISE_RADIUS;
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }


    /**
     * The partner is caught before the stance joins the toggle set, so a caster with no copy gets the
     * refusal instead of a stance that switches on and immediately off. Switching the spar off never
     * reaches this check - the press is a switch-off, not a new spar.
     */
    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (this.partners.containsKey(player.getUUID())) {
            return true;
        }
        ShadowCloneEntity partner = this.findPartner(player);
        if (partner == null) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sparring.noclone",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        this.partners.put(player.getUUID(), partner.getUUID());
        return true;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        // The stance is switched on by the packet without a cost check, so the first upkeep tick is
        // where the partner is actually chosen: an empty partner map means this is the opening tick.
        boolean opening = !this.partners.containsKey(player.getUUID());
        if (opening) {
            ShadowCloneEntity partner = this.findPartner(player);
            if (partner == null) {
                player.displayClientMessage(Component.translatable("jutsu.fail.sparring.noclone",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
                return false;
            }
            this.partners.put(player.getUUID(), partner.getUUID());
        } else if (this.partner(player) == null) {
            // The copy popped or wandered off: end the stance quietly rather than charging for a
            // partner that is no longer there. Returning false is how either tick loop ends it
            // without touching the set it is walking.
            return false;
        }

        // The spar drains on the shared curve (mastery is already inside it).
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            if (opening) {
                player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            }
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        ShadowCloneEntity partner = this.partner(player);
        if (partner == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }

        // The mark is refreshed rather than written once, so the spar ends by itself when the stance
        // does instead of leaving a copy stuck in a training stance it was never released from.
        partner.getPersistentData().putLong(SPARRING_UNTIL_KEY, level.getGameTime()
                + Math.round(MARK_HOLD_TICKS * Mastery.durationFactor(ninjaData, this)));

        // A spar is a fight, not a pose: the copy is told to come at the caster, and the order is
        // repeated so a copied goal that lost the target does not leave the pair standing still.
        if (player.tickCount % 10 == 0) {
            partner.setTarget(player);
        }

        if (player.tickCount % MASTERY_INTERVAL == 0) {
            this.credit(player, ninjaData);
            // A spar is two bodies learning. The copy has no pool of its own, so its half is paid
            // into the caster's mastery - which is exactly who benefits from a better trained copy.
            Player owner = partner.getOwner();
            if (owner != null) {
                owner.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                        .ifPresent(ownerData -> this.credit(owner, ownerData));
            }
        }

        if (player.tickCount % 4 == 0) {
            level.sendParticles(ParticleTypes.CRIT, partner.getX(),
                    partner.getY() + partner.getBbHeight() * 0.6d, partner.getZ(),
                    6, 0.35d, 0.45d, 0.35d, 0.05d);
            level.sendParticles(ParticleTypes.CRIT, player.getX(),
                    player.getY() + player.getBbHeight() * 0.6d, player.getZ(),
                    4, 0.3d, 0.4d, 0.3d, 0.05d);
        }
    }

    /**
     * One half of a spar's mastery: a fifteenth of a cast, paid every {@link #MASTERY_INTERVAL}
     * ticks. Called by this class for both bodies and by the damage hook when the copy lands a blow,
     * which is why it is public and not the raw credit method.
     */
    public void credit(Player player, INinjaData ninjaData) {
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK * MASTERY_INTERVAL);
    }

    /** A spar is mastered by the time spent in it, not by the act of starting it. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The spar itself is server-side; the client only draws the synced stance.
    }

    /**
     * How much experience one training blow is worth to the caster: one point at no mastery, up to
     * five on a mastered technique. The copy is a better sparring partner the better the caster knows
     * the seal.
     */
    public static int experienceFor(INinjaData ninjaData) {
        if (ninjaData == null) {
            return 1;
        }
        return 1 + Math.round(Mastery.level(ninjaData, ID) * 4.0f);
    }

    /** Switching the spar off turns the copy loose: the mark goes and it stops hunting its caster. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ShadowCloneEntity partner = this.partner(player);
        this.partners.remove(player.getUUID());
        if (partner == null) {
            return;
        }
        partner.getPersistentData().remove(SPARRING_UNTIL_KEY);
        partner.setTarget(null);
        partner.setLastHurtByMob(null);
        if (player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD, partner.getX(),
                    partner.getY() + partner.getBbHeight() * 0.6d, partner.getZ(),
                    10, 0.35d, 0.45d, 0.35d, 0.02d);
        }
    }

    /**
     * The partner the caster is already sparring with, or null once it has popped, changed hands or
     * been left too far behind. The search is by id rather than by distance so the pair never swaps
     * to whichever copy happens to be closest.
     */
    private ShadowCloneEntity partner(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return null;
        }
        UUID partnerId = this.partners.get(player.getUUID());
        if (partnerId == null) {
            return null;
        }
        List<ShadowCloneEntity> found = level.getEntitiesOfClass(ShadowCloneEntity.class,
                player.getBoundingBox().inflate(LEASH),
                clone -> clone.getUUID().equals(partnerId) && clone.isAlive() && clone.isOwnedBy(player));
        if (found.isEmpty()) {
            this.partners.remove(player.getUUID());
            return null;
        }
        return found.get(0);
    }

    /**
     * Picks the partner for a fresh spar: the copy under the crosshair if it is one of the caster's,
     * otherwise the closest of their own copies in reach.
     */
    private ShadowCloneEntity findPartner(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return null;
        }
        if (Targeting.lookedAtEntity(player, RANGE) instanceof ShadowCloneEntity aimed
                && isTrainable(player, aimed)) {
            return aimed;
        }
        List<ShadowCloneEntity> own = level.getEntitiesOfClass(ShadowCloneEntity.class,
                player.getBoundingBox().inflate(RANGE), clone -> isTrainable(player, clone));
        return own.stream()
                .min(Comparator.comparingDouble(clone -> clone.distanceToSqr(player)))
                .orElse(null);
    }

    /** A sparring partner has to be the caster's own fighting copy, not a worker or a meditation. */
    private static boolean isTrainable(Player caster, ShadowCloneEntity clone) {
        return clone.isAlive() && clone.isOwnedBy(caster) && !clone.isMeditating()
                && !com.sekwah.narutoaddon.events.ImpureResurrectionEvents.isSummon(clone);
    }

    /**
     * @return whether the copy is currently held in a spar right now. Shared because the damage rules
     *     have to know: a sparring copy is immortal, its blows are pulled, and its caster's blows are
     *     practice rather than a real wound.
     */
    public static boolean isSparring(ShadowCloneEntity clone) {
        if (clone == null) {
            return false;
        }
        return clone.getPersistentData().getLong(SPARRING_UNTIL_KEY) > clone.level().getGameTime();
    }
}
