package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.abilities.utility.ChakraChargeAbility;
import com.sekwah.narutoaddon.capabilities.CooldownTickEvent;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.mastery.MeditationData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Sits two shadow clones down to meditate, feeding chakra back into their caster.
 *
 * <p>The clones themselves are ordinary {@link com.sekwah.narutoaddon.entity.ShadowCloneEntity clones}
 * built from {@link ShadowCloneJutsuAbility#CHAKRA_MEDITATION_SETTINGS}: unarmed, unable to move and
 * with nothing to do but sit where they were spawned. While the caster stays within range of one of
 * them, they get their chakra back far quicker than they would on their own and any jutsu still on
 * cooldown comes down twice as fast, which is what the technique is really for.</p>
 *
 * <p>There are two pairs, raised by the two techniques that own the keys. Tapping Chakra Charge
 * raises the chakra pair, which is the one described above and trains Chakra Charge itself; holding
 * the Senjutsu Charging keys raises the senin pair, which draws nature energy into the sage pool
 * while the caster sits still and trains that technique instead. Both pairs share this technique's
 * mastery, range, cooldown and seal price - see {@link #summon(Player, INinjaData,
 * MeditationData.Kind)}.</p>
 *
 * <p>That range is not fixed: it grows hard with mastery, from a few steps up to many chunks, so a
 * seasoned ninja can leave their clones behind and still draw on them. Past the passive threshold,
 * every meditating clone keeps feeding a little capacity even when it is out of range entirely.</p>
 *
 * <p>Nothing here scans the world for the clones - at a full radius that would be thousands of
 * chunks per tick. Each clone lists itself with its caster as it ticks, see {@link MeditationData}.</p>
 *
 * <p>The pair lasts five minutes at the start and up to ten once the clone branch and its own
 * mastery are in, then cannot be raised again until the meditation's timer runs out, so it is a
 * battery to fall back on rather than something to keep refreshing - though ten minutes of doubled
 * chakra and halved cooldowns is a long time to make use of one.</p>
 */
public class ChakraMeditationJutsuAbility extends ShadowCloneJutsuAbility {
    /**
     * The menu-only name of the senin pair. Both pairs are casts of the same meditation, but the
     * tooltip still has to say which pool the clones will draw on, so the senin variant carries a
     * name and a description of its own without being a registered ability. See
     * {@code Ability.Forms}.
     */
    public static final ResourceLocation SENIN_FORM_ID =
            new ResourceLocation("narutoaddon", "senin_meditation");

    /**
     * Which pool the clones built by the next summon belong to. Only written for the duration of
     * one synchronous {@link #spawnPair} call, so the server thread never sees a half-stamped pair.
     */
    private MeditationData.Kind pendingKind = MeditationData.Kind.CHAKRA;

    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }

    /**
     * The meditation is no longer cast from its own combo: it is a form of the two techniques whose
     * keys raise it - a tap of Chakra Charge and a hold of Senjutsu Charging - and the long
     * {@code B B V V} seal it used to carry is retired. The ability stays registered because its
     * mastery, radius and cooldown are the meditation's own and every one of them must keep growing
     * exactly where it was.
     */
    @Override
    public long defaultCombo() {
        return 0;
    }

    /**
     * Raises the pair and says why not when it cannot. Shared by the tap of Chakra Charge and the
     * tap of Senjutsu Charging, so one summon answers to one set of rules: the meditation's unlock,
     * its timer and its seal.
     */
    public boolean summon(Player player, INinjaData ninjaData, MeditationData.Kind kind) {
        if (!this.canSummon(player, ninjaData)) {
            return false;
        }
        this.spawnPair(player, ninjaData, kind);
        return true;
    }

    /**
     * The quiet form used while the Senjutsu keys are held: there the pair is a bonus to the
     * gathering rather than the cast itself, so a missing seal or a running timer simply means no
     * clones this time instead of an error message on every hold.
     */
    public void summonQuietly(Player player, INinjaData ninjaData, MeditationData.Kind kind) {
        if (this.canSummonQuietly(player, ninjaData)) {
            this.spawnPair(player, ninjaData, kind);
        }
    }

    /** @return whether the pair can be raised now, telling the caster why when it cannot. */
    public boolean canSummon(Player player, INinjaData ninjaData) {
        ResourceLocation id = NarutoAbilities.idOf(this);
        if (id == null || !AbilityUnlocks.isUnlocked(ninjaData, id)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notunlocked",
                    Component.translatable(this.getTranslationKey(ninjaData))
                            .withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        return this.handleCost(player, ninjaData, -1);
    }

    /**
     * A pair that is still sitting keeps the technique busy: only one pair at a time, whichever
     * pool it draws on. Without this the 60 second timer could expire while the old pair was still
     * alive and a caster could stack three pairs, three batteries and three flows on top of each
     * other. The links are the source of truth - a meditating clone can be hundreds of blocks away
     * and a world scan would miss it, while every clone lists itself.
     */
    @Override
    public boolean checkCooldown(Player player, INinjaData ninjaData, String translationKey) {
        if (hasLivingPair(player, ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.meditation.busy",
                    Component.translatable(translationKey).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return true;
        }
        return super.checkCooldown(player, ninjaData, translationKey);
    }

    /**
     * Whether a meditating pair is still on the field. The links are the source of truth - a
     * meditating clone can be hundreds of blocks away and a world scan would miss it, while every
     * clone lists itself with its caster.
     */
    private static boolean hasLivingPair(Player player, INinjaData ninjaData) {
        MeditationData links = ninjaData.getMeditationData();
        links.prune(player.level().getGameTime());
        return !links.getLinks().isEmpty();
    }

    /**
     * Called by the last clone of a pair as it pops. The rest only starts once both clones are
     * gone, so the pair really lasts its full lifetime and then the technique is quiet for its
     * cooldown, instead of the timer running while the clones still sit.
     */
    public void onCloneGone(Player player, INinjaData ninjaData) {
        MeditationData links = ninjaData.getMeditationData();
        links.prune(player.level().getGameTime());
        if (links.getLinks().isEmpty()) {
            this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
        }
    }

    /** The same question without any messages, for a summon that rides on another technique. */
    private boolean canSummonQuietly(Player player, INinjaData ninjaData) {
        ResourceLocation id = NarutoAbilities.idOf(this);
        if (id == null || !AbilityUnlocks.isUnlocked(ninjaData, id)) {
            return false;
        }
        if (hasLivingPair(player, ninjaData)) {
            return false;
        }
        if (this.getCooldown() > 0
                && ninjaData.getCooldownEvents().containsKey(this.getTranslationKey(ninjaData))) {
            return false;
        }
        // The pair burns a seal until the meditation is mastered, exactly as a spoken cast does.
        return !this.settings().requiresSeal() || Mastery.sealFree(ninjaData, this) || hasSeal(player);
    }

    private void spawnPair(Player player, INinjaData ninjaData, MeditationData.Kind kind) {
        this.pendingKind = kind;
        try {
            this.performServer(player, ninjaData, 0);
        } finally {
            this.pendingKind = MeditationData.Kind.CHAKRA;
        }
    }

    /** Stamps the flavour on every clone of one summon; see {@link #pendingKind}. */
    @Override
    protected ShadowCloneEntity createClone(ServerLevel level, Player player, int lifetime,
                                            boolean chibi) {
        ShadowCloneEntity clone = super.createClone(level, player, lifetime, chibi);
        clone.setSeninMeditating(this.pendingKind == MeditationData.Kind.SENIN);
        return clone;
    }

    /**
     * The pair stretches further than an ordinary copy: five minutes at the start and ten at full
     * mastery with the clone branch's lifetime node. The floor is what makes the battery worth the
     * seal; the ceiling is what makes practising the meditation worth the time.
     */
    @Override
    protected float masteryDurationFactor(INinjaData ninjaData) {
        return 1.0f + 0.54f * Mastery.level(ninjaData, this);
    }

    /**
     * Chakra pushed into the caster every tick, per meditating clone in range: a thin trickle at the
     * start of the technique and a real flow once it is mastered. The pair is levelled by the
     * chakra it restores, so a practised caster gets more out of the same two clones.
     */
    private static final float CHAKRA_MIN_PER_CLONE = 0.2f;
    private static final float CHAKRA_MAX_PER_CLONE = 0.5f;

    /**
     * How much mastery one unit of restored chakra is worth, as a multiplier on
     * {@code restored / max}. A tick only puts a fraction of a bar back, so counting that fraction
     * straight would leave the curve crawling; this keeps meditation a real way to learn the
     * technique without inventing a different formula for it.
     */
    private static final float MEDITATION_MASTERY_SCALE = 2.5f;

    /**
     * Chakra capacity each live meditating clone opens up, on top of the configured maximum:
     * twenty-five at the start of the technique and a hundred once Chakra Charge is mastered. It
     * is paid for every clone of the pair while it is alive, wherever it stands: the pair is a
     * battery first and a refill second, and a battery that only works while its owner stands next
     * to it is not worth the seal.
     */
    private static final float CAPACITY_MIN_PER_CLONE = 25.0f;
    private static final float CAPACITY_MAX_PER_CLONE = 100.0f;

    /** How often (in ticks) a meditating clone hums and sheds a few motes. */
    private static final int AMBIENCE_INTERVAL = 80;

    public ChakraMeditationJutsuAbility() {
        super(CHAKRA_MEDITATION_SETTINGS);
    }

    /**
     * Mastery is earned by the chakra the clones restore, not by the act of casting, so a bare
     * activation does not move it forward.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /**
     * Runs every tick for every server side player, from {@code PlayerEvents#onEntityUpdate}.
     *
     * <p>Doing it here rather than in the clones keeps it in one place: the clones do not need to
     * know who they are feeding, they only have to list themselves with their caster.</p>
     */
    public static void tickAura(Player player) {
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            MeditationData links = ninjaData.getMeditationData();
            // Drop the clones whose time has run out, so a chunk that unloaded cannot feed forever.
            links.prune(player.level().getGameTime());

            Ability meditation = NarutoAbilities.CHAKRA_MEDITATION.get();
            double range = Mastery.meditationRadius(ninjaData, meditation);
            ResourceLocation here = player.level().dimension().location();

            int alive = 0;
            int linked = 0;
            List<Vec3> glowing = new ArrayList<>();
            for (MeditationData.Link link : links.getLinks().values()) {
                // The senin pair has its own aura, see SenjutsuChargingAbility#tickMeditationAura.
                if (link.kind() != MeditationData.Kind.CHAKRA) {
                    continue;
                }
                // The capacity is paid for every clone that is still alive, wherever it stands.
                alive++;
                if (!here.equals(link.dimension())) {
                    continue;
                }
                if (player.position().distanceTo(link.position()) <= range) {
                    linked++;
                    glowing.add(link.position());
                }
            }

            // The pair is a battery first: its whole point is the maximum it opens up while it lasts.
            // The battery grows with Chakra Charge and with the meditation itself.
            float pairMastery = pairMastery(ninjaData, NarutoAbilities.CHAKRA_CHARGE.get());
            float capacity = Mth.lerp(pairMastery, CAPACITY_MIN_PER_CLONE, CAPACITY_MAX_PER_CLONE);
            ninjaData.setChakraCapacityBonus(capacity * alive);
            ambience(player, glowing);
            if (linked <= 0) {
                return;
            }
            // Sage mode runs on nature energy, but it cannot be refuelled while it is open - the
            // mode has to run down (see SageModeAbility), so a meditation held under it tops up the
            // ordinary chakra bar instead of feeding a pool that would otherwise never empty.
            float rate = Mth.lerp(pairMastery, CHAKRA_MIN_PER_CLONE, CHAKRA_MAX_PER_CLONE);
            float refill = rate * linked;
            // Mastery is earned by the chakra the clones actually put back into the bar, so a
            // meditation that keeps feeding counts for more than a single cast.
            float before = ninjaData.getChakra();
            ninjaData.addChakra(refill);
            float restored = ninjaData.getChakra() - before;
            float credit = MEDITATION_MASTERY_SCALE * restored / Math.max(1f, ninjaData.getMaxChakra());
            // The pair is a form of Chakra Charge, so the chakra it restores trains that technique
            // as well; the meditation's own bar keeps its range and timer growing.
            ChakraChargeAbility.creditMeditationMastery(player, ninjaData, credit);
            creditMeditationMastery(player, ninjaData, credit);
            fastForwardCooldowns(ninjaData);
        });
    }

    /**
     * Adds mastery to the meditation itself, whose range and timer are the pair's own. Shared with
     * the senin aura, so both pairs grow the same reach whichever one the caster uses.
     */
    public static void creditMeditationMastery(Player player, INinjaData ninjaData, float credit) {
        ((ChakraMeditationJutsuAbility) NarutoAbilities.CHAKRA_MEDITATION.get())
                .recordMasteryCredit(player, ninjaData, credit);
    }

    /**
     * How practised the pair is, combining the technique that owns it (Chakra Charge or Senjutsu
     * Charging) with the meditation's own mastery. Either road raises the meditating clones: the
     * owner's bar alone gives what it always gave, and a more practised meditation lifts the pair
     * towards the average of the two.
     */
    public static float pairMastery(INinjaData ninjaData, Ability owner) {
        if (ninjaData == null || owner == null) {
            return 0.0f;
        }
        float own = Mastery.level(ninjaData, owner);
        float meditation = Mastery.level(ninjaData, NarutoAbilities.CHAKRA_MEDITATION.get());
        return Math.max(own, (own + meditation) * 0.5f);
    }

    /**
     * The quiet side of meditation: every few seconds a low hum comes off the sitting clones and a
     * few motes of chakra drift up from them, so a camp with clones posted around it looks and
     * sounds alive. Purely cosmetic and switchable - it is the clones that carry it, not the caster.
     */
    private static void ambience(Player player, List<Vec3> positions) {
        if (!NarutoConfig.meditationAmbienceEnabled || positions.isEmpty()
                || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (level.getGameTime() % AMBIENCE_INTERVAL != 0) {
            return;
        }
        for (Vec3 at : positions) {
            level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.BEACON_AMBIENT,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.2f, 1.35f);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT,
                    at.x, at.y + 1.1d, at.z, 4, 0.45d, 0.5d, 0.45d, 0.0d);
        }
    }

    /**
     * Ticks every cooldown a second time, so a jutsu left on a twenty second cooldown is ready again
     * in ten. The vanilla tick loop removes finished cooldowns as it goes, hence the copy of the
     * keys to walk through.
     */
    private static void fastForwardCooldowns(INinjaData ninjaData) {
        HashMap<String, CooldownTickEvent> cooldowns = ninjaData.getCooldownEvents();
        if (cooldowns.isEmpty()) {
            return;
        }
        for (String name : new ArrayList<>(cooldowns.keySet())) {
            CooldownTickEvent cooldown = cooldowns.get(name);
            if (cooldown == null) {
                continue;
            }
            cooldown.tick();
            if (cooldown.isComplete()) {
                cooldowns.remove(name);
            }
        }
    }
}
