package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.events.SharinganAdvancedEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/**
 * Orochimaru's body replacement: the wounded body is torn off like a shed skin and a fresh one
 * stands where it fell.
 *
 * <p>Unlike a substitution this is a real renewal. The old body takes everything it was carrying
 * with it - fire, the black flame, poison, wither, the stiffness of a slowed limb - and the new one
 * comes out whole: health is restored to the maximum, and a shell of hardened chakra turns the next
 * few seconds of the fight aside. It is the one technique that undoes a losing exchange rather than
 * escaping it.</p>
 *
 * <p>It also rests everything that had been wearing the body down: the residual strain of held
 * modes and open gates, the shared fatigue they leave behind, and the Sharingan's strain ledger are
 * all relieved. The relief scales with mastery - a twentieth of the current load at first, a fifth
 * at full - and repeated replacements compound, so the technique reads as a decision to
 * start over rather than as a free reset. That is what the long cooldown is for - three minutes,
 * halved by mastery and cut to a fifth while the Six Paths mode is worn.</p>
 *
 * <p>The price is paid out of what is left: half of whatever chakra remains, and the technique
 * refuses to start unless the pool still holds a tenth of its maximum. It is therefore always
 * affordable when it matters and never free when the caster is full. The gathered nature energy does
 * not survive the swap either - the new body starts with an empty senin pool - but senin is never a
 * condition of the cast, so the technique stays usable without it.</p>
 */
public class OrochimaruBodyAbility extends Ability implements Ability.Cooldown {

    /** Shedding a body is loud, wet work; it carries as far as a shout. */
    @Override
    public int noiseRadius() {
        return 8;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "orochimaru_body");

    /**
     * The mark that says the fresh shell is still on. It is the seam the parent reads if anything
     * else needs to know the caster just shed a body.
     */
    public static final String SHELL_UNTIL_TAG = "narutomod:orochimaru_shell_until";

    /** A tenth of the maximum pool is the price of admission; below it the body is too empty. */
    private static final float MIN_CHAKRA_SHARE = 0.10f;

    /** Half of whatever is still in the pool, before mastery and skill discounts. */
    private static final float CHAKRA_FRACTION = 0.5f;

    /** Share of the body's fatigue the shed skin carries off: a twentieth first, a fifth mastered. */
    private static final float STRAIN_RELIEF_BASE = 0.05f;
    private static final float STRAIN_RELIEF_MAX = 0.20f;

    /** How long the shell of hardened chakra holds: five seconds at first, thirty when mastered. */
    private static final int SHELL_MIN_TICKS = 5 * 20;
    private static final int SHELL_MAX_TICKS = 30 * 20;

    /** Resistance V: the highest the shell goes, so the renewal is worth its cooldown. */
    private static final int SHELL_AMPLIFIER = 4;

    /** Three minutes, and mastery takes exactly half of that away. */
    private static final int COOLDOWN = 180 * 20;
    private static final float MASTERY_COOLDOWN_SHARE = 0.5f;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        float required = ninjaData.getMaxChakra() * MIN_CHAKRA_SHARE;
        if (ninjaData.getChakra() < required) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        float cost = this.masteryCost(ninjaData, ninjaData.getChakra() * CHAKRA_FRACTION);
        ninjaData.useChakra(cost, 20);
        // Shedding the body feeds the Six Paths mode once (the price is a share of the current pool).
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "six_paths_mode"), 2.0f);
        return true;
    }

    /**
     * The cooldown is deliberately not the generic mastery reduction: this technique is defined as
     * three minutes that become ninety seconds, so mastery is given a flat half rather than the
     * shared forty per cent. Skill-tree control nodes still stack on top, as they do everywhere.
     */
    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        float mastery = Mth.clamp(Mastery.level(ninjaData, this), 0.0f, 1.0f);
        int cooldown = Math.round(COOLDOWN * (1.0f - MASTERY_COOLDOWN_SHARE * mastery));
        cooldown = Mastery.applySkillCooldown(ninjaData, cooldown);
        if (SixPathsModeAbility.isActive(player)) {
            cooldown = Math.max(1, cooldown / 5);
        }
        if (cooldown > 0) {
            ninjaData.getCooldownEvents().put(translationKey, new CooldownTickEvent(cooldown));
        }
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        // Everything the old body was carrying is left behind with it.
        player.clearFire();
        player.setRemainingFireTicks(0);
        // Shedding the skin also casts off the black flame.
        com.sekwah.narutoaddon.events.AmaterasuEvents.extinguish(player);
        player.removeEffect(MobEffects.POISON);
        player.removeEffect(MobEffects.WITHER);
        player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);

        // The fresh body comes out whole rather than merely patched up.
        player.setHealth(player.getMaxHealth());

        // Nature energy belongs to the body that gathered it: the new skin starts with an empty
        // senin pool. This is a cost, not a gate - handleCost never asks for senin, so a caster with
        // no nature energy at all can still shed the body. An open Sage Mode is closed cleanly on
        // the way, otherwise the pool reaching zero would read as running dry and turn them into a
        // frog.
        SageModeAbility.shedForNewBody(player, ninjaData);

        float mastery = Mth.clamp(Mastery.level(ninjaData, this), 0.0f, 1.0f);
        int shellTicks = Math.round(Mth.lerp(mastery, (float) SHELL_MIN_TICKS, (float) SHELL_MAX_TICKS));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,
                shellTicks, SHELL_AMPLIFIER, true, false));
        player.getPersistentData().putLong(SHELL_UNTIL_TAG, level.getGameTime() + shellTicks);

        // A new body starts with lighter books rather than empty ones: the shed skin carries off a
        // twentieth of every lingering strain at no mastery and a fifth at full, and repeated
        // replacements compound multiplicatively. Mode and hold baselines, shared fatigue and the
        // gates' afterglow are all relieved by NinjaData#relieveStrainFraction; the eye's own
        // ledger is scaled by the same share. The relief was three quarters at full mastery, which
        // turned one shed body into a full reset button; it is a nudge off the fatigue curve now.
        float relief = Mth.lerp(mastery, STRAIN_RELIEF_BASE, STRAIN_RELIEF_MAX);
        ninjaData.relieveStrainFraction(relief);
        SharinganAdvancedEvents.relieveStrain(player, relief);

        level.sendParticles(ParticleTypes.CLOUD, player.getX(),
                player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                40, 0.6d, 0.9d, 0.6d, 0.05d);
        level.playSound(null, player, SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.9f, 0.8f);
        player.displayClientMessage(Component.translatable("jutsu.orochimaru_body.shed")
                .withStyle(ChatFormatting.DARK_GREEN), true);
    }
}
