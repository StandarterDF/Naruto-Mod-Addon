package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.mastery.MeditationData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.skills.SkillEffect;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.world.NarutoWorldGen;
import com.sekwah.narutoaddon.world.WorldEnvironment;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Standing still to let nature energy gather in the body, which is what sage mode runs on.
 *
 * <p>The technique is a channelled one, and the channelling is the technique: the caster has to hold
 * the keys and has to be genuinely still. Moving does not break the cast or waste anything, it simply
 * gathers nothing until they stop again, and the pool they have already gathered is kept - so a
 * half charged sage who has to run away has not lost the work, they just have to come back to it.</p>
 *
 * <p>The pool is written into the player's saved data, so logging out with a full set of nature
 * energy does not throw it away. Spending it is {@link SageModeAbility}'s business.</p>
 *
 * <p>The keys have two forms. Held, they gather as described above. Tapped, they raise the pair of
 * senin-meditating clones once and do no gathering - the hold itself never summons anything, so a
 * caster gathering for a long time is not surprised by a pair appearing beside them.</p>
 */
public class SenjutsuChargingAbility extends Ability implements Ability.Channeled, Ability.Forms {
    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }


    public static final ResourceLocation ID =
            new ResourceLocation("narutoaddon", "senjutsu_charging");

    /** Nature energy gathered per tick of perfect stillness at no mastery, and at full mastery. */
    private static final float CHARGE_MIN_PER_TICK = 0.10f;
    private static final float CHARGE_MAX_PER_TICK = 0.35f;

    /**
     * How long a press may last and still count as a tap. The base key handler reports a tap in two
     * ways - a below-minimum channel (-1) or a very short hold (0..4 ticks) - so both raise the
     * pair, exactly like the tap of Chakra Charge does.
     */
    private static final int TAP_TICKS = 4;

    /** A sacred tree is a well of natural energy: gathering near one is twice as fast. */
    private static final float SACRED_TREE_BONUS = 2.0f;

    /**
     * How close to a sacred tree the flow doubles, in blocks, measured horizontally to the structure's
     * bounding box. Wide enough to cover the clearing around the trunk and a little of the approach,
     * narrow enough that a caster still has to travel to the tree: the tree grid is 24 chunks (384
     * blocks), so a radius in the hundreds would put every caster in the world permanently inside it.
     */
    private static final int SACRED_TREE_RADIUS = 75;

    /** How long a proximity answer is trusted before the chunks are looked at again, in ticks. */
    private static final int TREE_CHECK_INTERVAL = 20;

    /** How far the caster may wander before the cached answer has to be recomputed, in blocks. */
    private static final int TREE_CHECK_MOVE = 8;

    /** Last answer per caster, so a channel does not walk the chunk map on every tick. */
    private static final Map<UUID, TreeProximity> TREE_PROXIMITY = new HashMap<>();

    private static final int PROXIMITY_CACHE_LIMIT = 32;
    private static final long PROXIMITY_CACHE_STALE = 200L;

    /** One caster's cached answer: which dimension, where, when, and whether a tree was in reach. */
    private record TreeProximity(ResourceKey<Level> dimension, BlockPos origin, long checkedAt, boolean near) {
    }

    /**
     * How much drift still counts as standing still, as a squared horizontal speed. Vanilla players
     * always keep a sliver of momentum, so this is a tolerance rather than a strict zero.
     */
    private static final double STILLNESS_TOLERANCE = 0.0016d;

    /** How often the caster is told where the pool is, in ticks. */
    private static final int PROGRESS_INTERVAL = 10;

    /**
     * Nature energy each senin-meditating clone draws in every tick: a thin thread at first, a
     * steady flow once the technique is mastered. Two clones are worth a little less than the
     * caster's own gathering, so the pair is a second source rather than a replacement for the
     * stillness the technique is built on.
     */
    private static final float CLONE_GATHER_MIN = 0.02f;
    private static final float CLONE_GATHER_MAX = 0.12f;

    /**
     * Nature energy capacity each live senin clone adds to the sage pool, on top of the configured
     * maximum: twenty-five at the start of the technique and a hundred once Senjutsu Charging is
     * mastered. Paid for every clone of the pair while it is alive, wherever it stands: a pair that
     * only widens the pool while its owner is next to it would be pointless.
     */
    private static final float SENIN_CAPACITY_MIN_PER_CLONE = 25.0f;
    private static final float SENIN_CAPACITY_MAX_PER_CLONE = 100.0f;

    /** How often (in ticks) a senin clone sheds a few motes of nature energy. */
    private static final int CLONE_AMBIENCE_INTERVAL = 80;

    /**
     * Practice earned just by a senin pair being alive, per tick.
     *
     * <p>Without this the technique only learned from the energy that actually landed in the pool,
     * so a caster whose pool is kept full by armour, a scarf or another regeneration source could
     * never train the gathering at all - the pair sat there, did nothing measurable and taught
     * nothing. A live pair is still a body practising the technique, so it credits at the same
     * rate a held stance uses: {@link Ability#MASTERY_CREDIT_PER_TICK}. Actual gathering below may
     * replace this with a larger credit, but the pair never earns both at once.</p>
     */
    private static final float CLONE_PAIR_CREDIT_PER_TICK = Ability.MASTERY_CREDIT_PER_TICK;

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }


    /**
     * The menu shows the other half of the keys: tapping this combo raises the pair that draws
     * nature energy, and that pair is levelled by this technique rather than by Chakra Charge.
     */
    @Override
    public List<Ability.Form> forms() {
        return List.of(new Ability.Form("naruto.gui.jutsu.form.tap",
                ChakraMeditationJutsuAbility.SENIN_FORM_ID));
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.sageModeEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sage.disabled",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // A tap is the summon, not a one-tick gather: the real checks belong to the meditation, so a
        // missing unlock, a busy pair or its cooldown refuses the tap before the action bar claims a
        // cast happened. Holding the keys is free - the price of gathering is the time spent still.
        if (chargeAmount == -1) {
            return NarutoAbilities.CHAKRA_MEDITATION.get().canSummon(player, ninjaData);
        }
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!isStill(player)) {
            if (ticksChanneled % PROGRESS_INTERVAL == 0) {
                player.displayClientMessage(Component.translatable("jutsu.senin.moving")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        // There is nothing to draw from in the End: no life, no nature energy. The message is paced
        // like the other channel messages so holding the keys does not flood the chat.
        float environment = WorldEnvironment.senjutsuMultiplier(player);
        if (environment <= 0.0f) {
            if (ticksChanneled % PROGRESS_INTERVAL == 0) {
                player.displayClientMessage(Component.translatable("jutsu.senin.nonature")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        // The open mode is already burning the pool and cannot be refuelled while it burns: holding
        // it up was the whole exploit, and the branch is built on gathering first and fighting after.
        if (ninjaData.isSageMode()) {
            if (ticksChanneled % PROGRESS_INTERVAL == 0) {
                player.displayClientMessage(Component.translatable("jutsu.fail.senin.inmode")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        if (ninjaData.getSeninMana() >= ninjaData.getMaxSeninMana()) {
            if (ticksChanneled % PROGRESS_INTERVAL == 0) {
                player.displayClientMessage(Component.translatable("jutsu.senin.full")
                        .withStyle(ChatFormatting.GREEN), true);
            }
            return;
        }
        // Mastery is earned by the nature energy that actually landed in the pool, one full pool to
        // a cast, so a tap gathers nothing worth counting and a long sit is real practice.
        boolean sacred = isNearSacredTree(player);
        // Gathering is a skill: a beginner pulls in a thin thread of nature energy and a master a
        // steady stream, so the pool fills many times faster once the technique has been practised.
        float rate = Mth.lerp(Mastery.level(ninjaData, this), CHARGE_MIN_PER_TICK, CHARGE_MAX_PER_TICK);
        float before = ninjaData.getSeninMana();
        float gather = rate * (1.0f + SkillTree.bonus(ninjaData.getSkillData().getUnlocked(),
                SkillEffect.SENIN_MANA_REGEN)) * environment * (sacred ? SACRED_TREE_BONUS : 1.0f);
        ninjaData.addSeninMana(gather);
        float gathered = ninjaData.getSeninMana() - before;
        this.recordMasteryCredit(player, ninjaData, gathered / Math.max(1f, ninjaData.getMaxSeninMana()));

        if (player.level() instanceof ServerLevel level) {
            // Nature energy crawling into the caster, so it is obvious the technique is working.
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(),
                    player.getY() + 1.0d, player.getZ(), 4, 0.4d, 0.7d, 0.4d, 0.02d);
        }

        if (ticksChanneled % PROGRESS_INTERVAL == 0) {
            String key = sacred ? "jutsu.senin.sacred" : "jutsu.senin.progress";
            player.displayClientMessage(Component.translatable(key,
                            (int) ninjaData.getSeninMana(), (int) ninjaData.getMaxSeninMana())
                    .withStyle(ChatFormatting.GREEN), true);
        }
    }

    /**
     * @return whether a generated sacred tree stands within {@link #SACRED_TREE_RADIUS} blocks of the
     *     caster, measured horizontally to the structure's bounding box.
     *
     * <p>The answer is cached for a second and for eight blocks of movement: the check walks every
     * loaded chunk around the caster (a six chunk radius), which is fine once but not sixty times a
     * second, and a caster who is gathering is standing still anyway.</p>
     *
     * <p>Only loaded chunks are looked at ({@code getChunkNow}), so the check never forces world
     * generation. A tree within 75 blocks is necessarily inside those loaded chunks, since the
     * caster is standing next to it.</p>
     */
    public static boolean isNearSacredTree(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        BlockPos origin = player.blockPosition();
        long now = level.getGameTime();
        TreeProximity cached = TREE_PROXIMITY.get(player.getUUID());
        if (cached != null
                && cached.dimension().equals(level.dimension())
                && now - cached.checkedAt() < TREE_CHECK_INTERVAL
                && cached.origin().distSqr(origin) <= (long) TREE_CHECK_MOVE * TREE_CHECK_MOVE) {
            return cached.near();
        }
        boolean near = hasSacredTreeWithin(level, origin);
        if (TREE_PROXIMITY.size() > PROXIMITY_CACHE_LIMIT) {
            TREE_PROXIMITY.entrySet().removeIf(entry -> now - entry.getValue().checkedAt() > PROXIMITY_CACHE_STALE);
        }
        TREE_PROXIMITY.put(player.getUUID(), new TreeProximity(level.dimension(), origin, now, near));
        return near;
    }

    /** Walks the loaded chunks around the caster looking for a sacred tree start in reach. */
    private static boolean hasSacredTreeWithin(ServerLevel level, BlockPos origin) {
        Structure tree = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .get(NarutoWorldGen.SACRED_TREE_KEY);
        if (tree == null) {
            return false;
        }
        int centreX = SectionPos.blockToSectionCoord(origin.getX());
        int centreZ = SectionPos.blockToSectionCoord(origin.getZ());
        // A structure start sits in its own chunk, but the building may reach a chunk further out.
        int chunkRadius = SACRED_TREE_RADIUS / 16 + 2;
        int radiusSqr = SACRED_TREE_RADIUS * SACRED_TREE_RADIUS;
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(centreX + dx, centreZ + dz);
                if (chunk == null) {
                    continue;
                }
                StructureStart start = chunk.getAllStarts().get(tree);
                if (start == null || !start.isValid()) {
                    continue;
                }
                if (horizontalDistanceSqr(start.getBoundingBox(), origin) <= radiusSqr) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Squared horizontal distance from a point to a structure's bounding box, zero when inside. */
    private static long horizontalDistanceSqr(BoundingBox box, BlockPos pos) {
        int dx = Math.max(Math.max(box.minX() - pos.getX(), pos.getX() - box.maxX()), 0);
        int dz = Math.max(Math.max(box.minZ() - pos.getZ(), pos.getZ() - box.maxZ()), 0);
        return (long) dx * dx + (long) dz * dz;
    }

    /**
     * A tap raises the pair: either the below-minimum channel (-1) or a hold short enough to never
     * reach the gathering (0..4 ticks), the same two shapes the Chakra Charge tap accepts. A real
     * hold has already gathered by the tick and has nothing to summon here.
     */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!NarutoConfig.sageModeEnabled) {
            return;
        }
        if (ticksActive == -1 || ticksActive <= TAP_TICKS) {
            this.summonClones(player, ninjaData);
        }
    }

    /** Raises the senin pair and says why it cannot. */
    private void summonClones(Player player, INinjaData ninjaData) {
        NarutoAbilities.CHAKRA_MEDITATION.get().summon(player, ninjaData, MeditationData.Kind.SENIN);
    }

    /**
     * Runs every tick for every server side player, from {@code PlayerEvents#onEntityUpdate}.
     *
     * <p>The mirror of {@code ChakraMeditationJutsuAbility#tickAura}: the senin pair feeds the
     * nature energy pool instead of the chakra bar. It only draws while the caster is genuinely
     * still, which is the price the technique already asks of the caster - a pair left to work
     * while its owner runs around would hand out sage mode for free.</p>
     */
    public static void tickMeditationAura(Player player) {
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            MeditationData links = ninjaData.getMeditationData();
            links.prune(player.level().getGameTime());

            Ability meditation = NarutoAbilities.CHAKRA_MEDITATION.get();
            double range = Mastery.meditationRadius(ninjaData, meditation);
            ResourceLocation here = player.level().dimension().location();

            int alive = 0;
            int linked = 0;
            List<Vec3> glowing = new ArrayList<>();
            for (MeditationData.Link link : links.getLinks().values()) {
                if (link.kind() != MeditationData.Kind.SENIN) {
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
            // The pair is a battery first: its whole point is the sage pool it opens up while it lasts.
            // The battery grows with Senjutsu Charging and with the meditation itself.
            float pairMastery = ChakraMeditationJutsuAbility.pairMastery(ninjaData,
                    NarutoAbilities.SENJUTSU_CHARGING.get());
            float capacity = Mth.lerp(pairMastery,
                    SENIN_CAPACITY_MIN_PER_CLONE, SENIN_CAPACITY_MAX_PER_CLONE);
            ninjaData.setSeninCapacityBonus(capacity * alive);
            ambience(player, glowing);

            // A live pair is practice in itself. This is the credit that matters when the caster
            // does not need the pool at all: armour, a scarf or another regeneration source keeps
            // the bar full, so gathering never happens and the technique could never be trained.
            float pairCredit = alive > 0 ? CLONE_PAIR_CREDIT_PER_TICK * alive : 0.0f;
            if (pairCredit > 0.0f) {
                ((SenjutsuChargingAbility) NarutoAbilities.SENJUTSU_CHARGING.get())
                        .recordMasteryCredit(player, ninjaData, pairCredit);
                ChakraMeditationJutsuAbility.creditMeditationMastery(player, ninjaData, pairCredit);
            }
            // Same conditions as the caster's own gathering: still, not already in sage mode, and
            // somewhere nature energy exists at all.
            if (linked <= 0 || !isStill(player) || ninjaData.isSageMode()) {
                return;
            }
            float environment = WorldEnvironment.senjutsuMultiplier(player);
            if (environment <= 0.0f || ninjaData.getSeninMana() >= ninjaData.getMaxSeninMana()) {
                return;
            }
            boolean sacred = isNearSacredTree(player);
            float mastery = ChakraMeditationJutsuAbility.pairMastery(ninjaData,
                    NarutoAbilities.SENJUTSU_CHARGING.get());
            float gather = Mth.lerp(mastery, CLONE_GATHER_MIN, CLONE_GATHER_MAX);
            gather *= 1.0f + SkillTree.bonus(ninjaData.getSkillData().getUnlocked(),
                    SkillEffect.SENIN_MANA_REGEN);
            gather *= environment * (sacred ? SACRED_TREE_BONUS : 1.0f) * linked;
            float before = ninjaData.getSeninMana();
            ninjaData.addSeninMana(gather);
            float gathered = ninjaData.getSeninMana() - before;
            float credit = gathered / Math.max(1f, ninjaData.getMaxSeninMana());
            // Only what this actually added, on top of the pair's own practice: a full pool earns
            // nothing extra, so the two sources never double-count the same second.
            if (credit > pairCredit) {
                float extra = credit - pairCredit;
                ((SenjutsuChargingAbility) NarutoAbilities.SENJUTSU_CHARGING.get())
                        .recordMasteryCredit(player, ninjaData, extra);
                ChakraMeditationJutsuAbility.creditMeditationMastery(player, ninjaData, extra);
            }
        });
    }

    /** A few motes of nature energy drift up from a sitting senin clone, purely for the look. */
    private static void ambience(Player player, List<Vec3> positions) {
        if (!NarutoConfig.meditationAmbienceEnabled || positions.isEmpty()
                || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (level.getGameTime() % CLONE_AMBIENCE_INTERVAL != 0) {
            return;
        }
        for (Vec3 at : positions) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    at.x, at.y + 1.1d, at.z, 3, 0.4d, 0.5d, 0.4d, 0.0d);
        }
    }

    /**
     * A channelled gathering technique is not mastered by how often it is cast but by the nature
     * energy it gathered, which {@link #handleChannelling} already paid in - so the end-of-cast
     * credit every other technique gets is deliberately left empty here.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    /** The progress read out is the message, the channel start/stop lines would just be noise. */
    @Override
    public boolean hideChannelMessages() {
        return true;
    }

    /** @return whether the caster is standing on the ground without walking or being pushed. */
    public static boolean isStill(Player player) {
        return player.onGround() && player.getDeltaMovement().horizontalDistanceSqr() < STILLNESS_TOLERANCE;
    }
}
