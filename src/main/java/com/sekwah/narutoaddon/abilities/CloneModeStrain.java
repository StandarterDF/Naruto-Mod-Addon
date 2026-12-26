package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * What the caster's standing copies add to the rising fatigue of their modes.
 *
 * <p>A clone is a copy of the body, and {@code CloneModes} already lends it the caster's stances:
 * the same cloak, the same open eye, the same guard. Holding a mode on twelve bodies is not the same
 * work as holding it on one, so every living copy slightly steepens the ramp its caster's modes
 * climb. The price is deliberately <em>not</em> linear - twenty copies must not mean a twentyfold
 * fatigue - and it fades with practice:</p>
 *
 * <pre>
 * per clone:  w = W * (1 - RELIEF * mastery) * (chibi ? 0.5 : 1)
 * total:      load = CAP * sum(w) / (CAP + sum(w))
 * ramp:       ramp *= 1 + load
 * </pre>
 *
 * <p>The rational form is the diminishing-returns part. Twenty fresh combat clones sum to
 * {@code 0.6} and add {@code ~22%} to the ramp instead of 60%; one clone adds {@code ~3%}. A
 * fully mastered multi clone (ten copies, {@code 0.0075} each) adds under {@code 8%}, so a veteran
 * who has practised the technique pays almost nothing for the same squad, and a squad of mastered
 * moderate copies is cheaper than the same count of raw ones. The load never exceeds
 * {@link NarutoConfig#cloneModeStrainMaxPercent}, so it cannot make a mode unaffordable on its own.</p>
 *
 * <p>Only the ramp is scaled, never the flat base price, so short holds stay exactly as cheap as
 * they were and the change only shows up as a faster end to a long one - the same shape the shared
 * fatigue already has. Flat-rate rows are untouched. Meditating copies are excluded on purpose: the
 * pair that sits down to feed the caster chakra is a battery, not a body wearing a stance.</p>
 *
 * <p>The same number is also read by {@code Ability#recordMasteryCredit}: a caster practising a
 * stance on twenty bodies learns it as much faster as the stance tires faster. The two halves are
 * one fraction on purpose - the extra fatigue is paid for with extra practice, and a mastered squad
 * is cheap on both sides.</p>
 */
public final class CloneModeStrain {

    /**
     * How far from the caster a copy still counts. Fighters follow their caster, so this only has to
     * cover a scuffle; a worker posted at a distant worksite stops counting, which keeps the scan
     * cheap instead of walking a 128-block box around every player every tick.
     */
    private static final double SCAN_RADIUS = 64.0d;

    /** Ramp share one fresh combat clone adds before the diminishing-returns curve. */
    private static final float WEIGHT_PER_CLONE = 0.03f;

    /** A chibi copy is half a body, so it is half the work. */
    private static final float CHIBI_WEIGHT_SCALE = 0.5f;

    /** At full mastery a copy's share falls to this fraction of the fresh value. */
    private static final float MASTERED_WEIGHT_FRACTION = 0.25f;

    private CloneModeStrain() {
    }

    /**
     * The extra ramp share the caster's living copies add right now, {@code 0} when there are none
     * or the rule is switched off.
     *
     * @param player    the caster, server side
     * @param ninjaData the caster's data, read only for each copy's technique mastery
     */
    public static float load(Player player, INinjaData ninjaData) {
        if (player == null || ninjaData == null || !NarutoConfig.cloneModeStrainEnabled) {
            return 0.0f;
        }
        double cap = Math.max(0.0f, NarutoConfig.cloneModeStrainMaxPercent) / 100.0f;
        if (cap <= 0.0d) {
            return 0.0f;
        }
        float sum = 0.0f;
        for (ShadowCloneEntity clone : player.level().getEntitiesOfClass(ShadowCloneEntity.class,
                player.getBoundingBox().inflate(SCAN_RADIUS),
                clone -> clone.isAlive() && clone.isOwnedBy(player) && !clone.isMeditating()
                        && !com.sekwah.narutoaddon.events.ImpureResurrectionEvents.isSummon(clone))) {
            float weight = WEIGHT_PER_CLONE;
            ResourceLocation source = clone.getSourceAbility();
            if (source != null) {
                // Each copy answers for the technique that made it: a mastered ki, tapped left over
                // from a forgotten combo, still carries that technique's practice.
                float mastery = Math.max(0.0f, Math.min(1.0f, Mastery.level(ninjaData, source)));
                weight *= 1.0f - (1.0f - MASTERED_WEIGHT_FRACTION) * mastery;
            }
            if (clone.isChibi()) {
                weight *= CHIBI_WEIGHT_SCALE;
            }
            sum += weight;
        }
        if (sum <= 0.0f) {
            return 0.0f;
        }
        // Saturating: the first copy is felt most, the twentieth is worth almost nothing more.
        return (float) (cap * sum / (cap + sum));
    }
}
