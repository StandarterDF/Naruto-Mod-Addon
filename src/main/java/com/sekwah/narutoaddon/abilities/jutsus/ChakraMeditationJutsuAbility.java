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
 * with nothing to do but sit where they were spawned. A living pair passively restores a share of the
 * caster's maximum chakra every second wherever it stands, and while the caster stays within range of
 * one of them the pair also runs their own Chakra Charge hold three times faster and brings any jutsu
 * still on cooldown down twice as fast.</p>
 *
 * <p>There are two pairs, raised by tapping the two techniques that own the keys. Tapping Chakra
 * Charge raises the chakra pair, which is the one described above and trains Chakra Charge itself;
 * tapping the Senjutsu Charging keys raises the senin pair, which draws nature energy into the sage
 * pool while the caster sits still and trains that technique instead. Holding the Senjutsu keys only
 * gathers and never raises a pair. Both pairs share this technique's mastery, range, cooldown and
 * seal price - see {@link #summon(Player, INinjaData, MeditationData.Kind)}.</p>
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
 * battery to fall back on rather than something to keep refreshing - though ten minutes of passive
 * recovery, triple Chakra Charge and halved cooldowns is a long time to make use of one.</p>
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
     * The pair is a little longer-lived than ordinary copies: five minutes at the start and ten at
     * full mastery with the clone branch's lifetime node. The floor makes the battery worth the
     * seal; the slightly steeper ceiling rewards practising the meditation itself.
     */
    @Override
    protected float masteryDurationFactor(INinjaData ninjaData) {
        if (!NarutoConfig.masteryEnabled || ninjaData == null) {
            return 1.0f;
        }
        return 1.0f + 0.54f * Mastery.level(ninjaData, this);
    }

    /**
     * Share of the caster's maximum chakra the full living pair restores every second, independent
     * of range: one percent at the start of the technique and three percent once it is mastered.
     * The pair is levelled by the chakra it restores, so a practised caster gets more out of the
     * same two clones.
     */
    private static final float PASSIVE_REFILL_MIN_PER_SECOND = 0.01f;
    private static final float PASSIVE_REFILL_MAX_PER_SECOND = 0.03f;

    /** A full meditation pair. One surviving clone restores half of the pair's share. */
    private static final int PAIR_SIZE = 2;

    /**
     * How much faster the caster's own Chakra Charge hold gathers while the living pair is within
     * range. This is the technique's main payoff: a caster who stands still and charges keeps the
     * clones' recovery on top of a triple-speed hold.
     */
    public static final float CHARGE_ACCELERATION = 3.0f;

    /**
     * How much mastery one unit of restored chakra is worth, as a multiplier on
     * {@code restored / max}. A tick only puts a fraction of a bar back, so counting that fraction
     * straight would leave the curve crawling; this keeps meditation a real way to learn the
     * technique without inventing a different formula for it.
     */
    private static final float MEDITATION_MASTERY_SCALE = 2.5f;

    /**
     * Practice earned by a clone that is actually restoring chakra, per tick. Active work pays the
     * same rate a held stance uses: a live pair that feeds the bar is real practice.
     */
    private static final float CLONE_PAIR_CREDIT_PER_TICK = Ability.MASTERY_CREDIT_PER_TICK;

    /**
     * Practice earned by a meditating clone that has nothing to restore right now, per tick - the
     * bar is full or the caster is out of range. Ten times slower than active work: the pair still
     * slowly teaches the technique while it sits, but full-powered training needs it to actually
     * do something. Shared with the senin pair.
     */
    public static final float IDLE_PAIR_CREDIT_PER_TICK = Ability.MASTERY_CREDIT_PER_TICK / 10.0f;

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
            LinkedClones clones = linkedChakraClones(player, ninjaData);
            // The pair is a battery first: its whole point is the maximum it opens up while it lasts.
            // The battery grows with Chakra Charge and with the meditation itself.
            float pairMastery = pairMastery(ninjaData, NarutoAbilities.CHAKRA_CHARGE.get());
            float capacity = Mth.lerp(pairMastery, CAPACITY_MIN_PER_CLONE, CAPACITY_MAX_PER_CLONE);
            // The pair is a battery, not an infinite bar: even a long-lived, fully mastered pair
            // stops at the configured cap and leaves the rest of the pool to the tree and gear.
            ninjaData.setChakraCapacityBonus(
                    Math.min(NarutoConfig.cloneChakraCapacityCap, capacity * clones.alive()));
            ambience(player, clones.glowing());
            // Passive recovery works wherever the pair stands, like the capacity bonus. Living clones
            // that actually restore chakra do full practice; the rest only sit and practise slowly,
            // including a full bar.
            int active = 0;
            float restoreCredit = 0.0f;
            if (clones.alive() > 0) {
                // Sage mode runs on nature energy, but it cannot be refuelled while it is open - the
                // mode has to run down (see SageModeAbility), so a meditation held under it tops up
                // the ordinary chakra bar instead of feeding a pool that would otherwise never empty.
                float refill = passiveRefillPerTick(clones.alive(), ninjaData.getMaxChakra(), pairMastery)
                        * ninjaData.getEnchantChakraRegenMultiplier();
                float before = ninjaData.getChakra();
                ninjaData.addChakra(refill);
                float restored = ninjaData.getChakra() - before;
                if (restored > 0.0f) {
                    active = clones.alive();
                    restoreCredit = MEDITATION_MASTERY_SCALE * restored
                            / Math.max(1f, ninjaData.getMaxChakra());
                }
            }
            int idle = clones.alive() - active;
            float credit = Math.max(CLONE_PAIR_CREDIT_PER_TICK * active, restoreCredit)
                    + IDLE_PAIR_CREDIT_PER_TICK * idle;
            // The pair is a form of Chakra Charge, so its work trains that technique as well; the
            // meditation's own bar keeps its range and timer growing.
            if (credit > 0.0f) {
                ChakraChargeAbility.creditMeditationMastery(player, ninjaData, credit);
                creditMeditationMastery(player, ninjaData, credit);
            }
            if (clones.linked() > 0) {
                fastForwardCooldowns(ninjaData);
            }
        });
    }

    /**
     * @return chakra per tick the living chakra-meditation pair restores right now, or zero when
     *         none is alive. Range does not matter: the recovery is passive, like the capacity
     *         bonus. The mode timer reads it so a meditating caster sees the extra inflow instead
     *         of a countdown that ignores the pair feeding the bar.
     */
    public static float chakraRefillPerTick(Player player, INinjaData ninjaData) {
        int alive = linkedChakraClones(player, ninjaData).alive();
        return passiveRefillPerTick(alive, ninjaData.getMaxChakra(),
                pairMastery(ninjaData, NarutoAbilities.CHAKRA_CHARGE.get()))
                * ninjaData.getEnchantChakraRegenMultiplier();
    }

    /**
     * The shared passive recovery for an already counted number of living clones, the caster's full
     * pool and a known pair mastery. The pair restores one to three percent of the pool per second;
     * a single surviving clone carries half of the pair's share.
     */
    private static float passiveRefillPerTick(int alive, float maxChakra, float pairMastery) {
        if (alive <= 0) {
            return 0.0f;
        }
        float perSecond = Mth.lerp(pairMastery,
                PASSIVE_REFILL_MIN_PER_SECOND, PASSIVE_REFILL_MAX_PER_SECOND);
        float share = Math.min(alive, PAIR_SIZE) / (float) PAIR_SIZE;
        return perSecond * share * maxChakra / 20.0f;
    }

    /**
     * @return whether the caster's own Chakra Charge hold gathers faster right now, which is true
     *         while the living pair is in reach. Outside the range the pair still restores chakra
     *         passively, but the speed-up and the cooldown acceleration stay within reach.
     */
    public static boolean isChargeAccelerated(Player player, INinjaData ninjaData) {
        return linkedChakraClones(player, ninjaData).linked() > 0;
    }

    /** The standing chakra pair: how many links are alive, how many are in reach, and where. */
    private record LinkedClones(int alive, int linked, List<Vec3> glowing) {
    }

    /**
     * Counts the chakra-meditation clones that are still alive and the ones close enough to feed.
     * Expired links are pruned first, so an unloaded clone can neither feed nor hold capacity.
     */
    private static LinkedClones linkedChakraClones(Player player, INinjaData ninjaData) {
        MeditationData links = ninjaData.getMeditationData();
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
        return new LinkedClones(alive, linked, glowing);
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
