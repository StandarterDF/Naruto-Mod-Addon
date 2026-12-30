package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChakraOrbEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * The minimal slice of a target's maximum health every addon technique takes.
 *
 * <p>A flat hit of forty is a finisher on a vanilla body and a scratch on a modpack boss with a
 * five-digit bar. A handful of late techniques already solve that by scaling from the target's
 * maximum health (see {@link ScalingDamage}), but the rest were left behind: their numbers were
 * tuned against twenty-point bodies and simply stop mattering. This class puts a floor under every
 * technique instead of rewriting every technique: a hit never lands for less than a small share of
 * the victim's maximum health.</p>
 *
 * <p>The share is per hit and can be overridden per technique in {@link #TABLE}, keyed by the
 * registry path - so a strong technique can be made genuinely strong without touching its class.
 * Entries that already exist there mirror the numbers the technique computes on its own, so the
  * floor never quietly raises an art that was already balanced against maximum health. The heavy
  * single-hit arts - the Gudodama launch, Kirin and the Tailed Beast Ball - now carry
  * their own entries here instead of riding on the default floor. Everything
 * without an entry uses {@link #DEFAULT}: half a percent of the target's maximum health per hit,
 * paid in full up to the ceiling every percentage hit shares, {@link ScalingDamage#PERCENT_CAP}.</p>
 *
 * <p>Attribution has two roads. A technique that computes its damage synchronously inside
 * {@code performServer} runs inside {@link #run}, which leaves the technique's path on a thread-local
 * stack for the duration of the call. A technique whose damage lands later (a thrown projectile, a
 * burning body) is attributed from its damage type, see {@link #pathForDamageSource}. The same
 * {@link #floor} call serves both, so the two roads can never disagree.</p>
 */
public final class TechniqueDamage {

    /**
     * One technique's floor: the share at zero and at full mastery. The percentage part of a hit is
     * bounded by {@link ScalingDamage#PERCENT_CAP}, see that constant for why the ceiling exists.
     */
    public record Profile(float shareBase, float shareMax) {
    }

    /**
     * Half a percent of the target's maximum health per hit. Small enough that a fist fight does not
     * become a percentage duel, large enough that a late technique still draws blood from a boss.
     */
    public static final Profile DEFAULT = new Profile(0.005f, 0.005f);

    /**
     * Per-technique overrides, keyed by the ability's registry path.
     *
     * <p>The entries below mirror the numbers the technique already computes through
     * {@link ScalingDamage}. They are not a balance change: they make the floor agree with the art
     * instead of quietly raising it. {@code golden_wheel}, for example, is a per-tick beam with a
     * 0.25% share; without its entry the 0.5% default would double it.</p>
     */
    private static final Map<String, Profile> TABLE = new HashMap<>(Map.ofEntries(
            // The collapse deals only its armour-scaled hit, so it has no percentage floor of its own.
            Map.entry("armor_collapse", new Profile(0.0f, 0.0f)),
            Map.entry("cube_summon", new Profile(0.07f, 0.10f)),
            Map.entry("flesh_rupture", new Profile(0.12f, 0.20f)),
            Map.entry("gravity_press", new Profile(0.025f, 0.04f)),
            Map.entry("gravity_well", new Profile(0.05f, 0.075f)),
            Map.entry("golden_wheel", new Profile(0.0025f, 0.004f)),
            // Damage-over-time arts land every few ticks; a full floor per pulse would out-damage
            // their own nuke. They keep a tenth of a percent.
            Map.entry("amaterasu", new Profile(0.002f, 0.003f)),
            Map.entry("chakra_grip", new Profile(0.001f, 0.001f)),
            Map.entry("universal_force", new Profile(0.001f, 0.001f)),
            Map.entry("sixty_four_palms", new Profile(0.002f, 0.002f)),
            // The gates scale their share by gate count (0.65x at one gate), so the floor uses the
            // lowest value that art can take: it may never raise the gates' own number.
            Map.entry("gate_tiger", new Profile(0.0325f, 0.0325f)),
            Map.entry("gate_elephant", new Profile(0.04875f, 0.04875f)),
            // Shares agreed with the owner on 07.12.2026 for the heavy single-hit arts that used to
            // ride on DEFAULT. floor() scales each by mastery, and the repeat gate lets it raise a
            // given target-and-ability pair only once per REPEAT_TICKS, so these cannot stack into
            // a percentage duel even against a boss.
            Map.entry("asura_missiles", new Profile(0.02f, 0.03f)),
            Map.entry("black_rod_throw", new Profile(0.01f, 0.015f)),
            Map.entry("fire_breath", new Profile(0.003f, 0.0045f)),
            Map.entry("fireball", new Profile(0.02f, 0.03f)),
            Map.entry("gudodama_launch", new Profile(0.04f, 0.06f)),
            Map.entry("kirin", new Profile(0.08f, 0.12f)),
            Map.entry("limbo", new Profile(0.03f, 0.05f)),
            Map.entry("orb_shot", new Profile(0.03f, 0.05f)),
            Map.entry("tailed_ball", new Profile(0.05f, 0.08f)),
            Map.entry("water_bullet", new Profile(0.02f, 0.03f))
    ));

    /** How often one technique may raise a hit on the same body, in game ticks. */
    private static final int REPEAT_TICKS = 10;

    /** Entries older than this are dropped from the repeat map, so it cannot grow for a session. */
    private static final long REPEAT_FORGET_TICKS = 200L;

    /** The technique whose body is running on this thread, innermost last. */
    private static final ThreadLocal<Deque<Frame>> ACTIVE =
            ThreadLocal.withInitial(ArrayDeque::new);

    /** One running technique body: who is casting it and which technique it is. */
    private record Frame(Player caster, String path) {
    }

    /** Last tick a floor was applied to a given (caster, victim, technique) triple. */
    private static final Map<Long, Long> LAST_APPLIED = new HashMap<>();

    /**
     * Damage sources deliberately tagged with the technique that produced them, for hits whose
     * damage type cannot name the art and which land outside their owner's {@code performServer}
     * body (the blast of a thrown orb, for example).
     */
    private static final Map<DamageSource, String> TAGGED = new java.util.IdentityHashMap<>();

    private TechniqueDamage() {
    }

    /** @return the profile for a technique path, or {@link #DEFAULT} when it has no override. */
    public static Profile profileOf(@Nullable String path) {
        Profile override = path == null ? null : TABLE.get(path);
        return override == null ? DEFAULT : override;
    }

    /**
     * Runs one technique body with its path on the attribution stack.
     *
     * <p>Always paired in a {@code finally}: a technique that throws must not leave its path behind
     * for the next cast to claim.</p>
     */
    public static void run(Player caster, Ability ability, Runnable body) {
        String path = pathOf(ability);
        if (path == null) {
            body.run();
            return;
        }
        Deque<Frame> active = ACTIVE.get();
        active.push(new Frame(caster, path));
        try {
            body.run();
            if (caster != null && !caster.level().isClientSide) {
                MobCopyArts.onPlayerCast(caster, ability);
            }
        } finally {
            active.pop();
        }
    }

    /** @return the technique currently running on this thread, or null. */
    @Nullable
    public static String currentPath() {
        Deque<Frame> active = ACTIVE.get();
        return active.isEmpty() ? null : active.peek().path();
    }

    /** @return the caster whose technique is running on this thread, or null. */
    @Nullable
    public static Player currentCaster() {
        Deque<Frame> active = ACTIVE.get();
        return active.isEmpty() ? null : active.peek().caster();
    }

    /** @return the registry path of an ability, or null when it is not registered. */
    @Nullable
    public static String pathOf(@Nullable Ability ability) {
        ResourceLocation id = NarutoAbilities.idOf(ability);
        return id == null ? null : id.getPath();
    }

    /**
     * The technique a delayed hit belongs to, read from its damage type or its projectile.
     *
     * @return the technique path, or null when the source is not one of ours
     */
    @Nullable
    public static String pathForDamageSource(@Nullable DamageSource source) {
        if (source == null) {
            return null;
        }
        String tagged = TAGGED.get(source);
        if (tagged != null) {
            return tagged;
        }
        if (source.getDirectEntity() instanceof ChakraOrbEntity orb) {
            // Style 0 is the black Truth-Seeking Orb, style 1 the turquoise Tenseigan sphere.
            return orb.getStyle() == 1 ? "orb_shot" : "gudodama_launch";
        }
        ResourceLocation type = source.typeHolder().unwrapKey()
                .map(key -> key.location())
                .orElse(null);
        if (type == null || !"narutoaddon".equals(type.getNamespace())) {
            return null;
        }
        return switch (type.getPath()) {
            case "fireball" -> "fireball";
            case "water_bullet" -> "water_bullet";
            case "wind_release" -> "rasenshuriken";
            case "fire_breath" -> "fire_breath";
            case "chibaku_tensei" -> "chibaku_tensei";
            case "amaterasu" -> "amaterasu";
            case "tailed_ball" -> "tailed_ball";
            case "kirin" -> "kirin";
            case "golden_wheel" -> "golden_wheel";
            // Senjutsu and the Jashin rite are already percentage or self-inflicted arts; a floor
            // on top of them would either double-count or hurt the caster twice.
            default -> null;
        };
    }

    /**
     * Raises one hit to the technique's floor.
     *
     * @param target  the body being hit
     * @param path    the technique, or null for a hit that cannot be attributed
     * @param data    the caster's data, used only for the mastery-scaled profile
     * @param current the damage the technique would deal on its own
     * @return the larger of {@code current} and the share of the target's maximum health
     */
    public static float floor(LivingEntity target, @Nullable String path,
                              @Nullable INinjaData data, float current) {
        if (target == null || current <= 0.0f) {
            return current;
        }
        Profile profile = profileOf(path);
        float share = profile.shareBase();
        if (data != null && path != null && TABLE.containsKey(path)
                && profile.shareMax() > profile.shareBase()) {
            share = Mastery.scaled(data, new ResourceLocation("narutoaddon", path),
                    profile.shareBase(), profile.shareMax());
        }
        return Math.max(current, ScalingDamage.shareDamage(target, share));
    }

    /**
     * Whether this technique may raise a hit on this body right now.
     *
     * <p>A per-tick beam or a burning body would otherwise be lifted to the full share every tick
     * and turn a small floor into the strongest art in the mod.</p>
     */
    public static boolean mayApply(Player caster, LivingEntity target, String path, long now) {
        if (caster == null || target == null) {
            return false;
        }
        long key = key(caster, target, path == null ? "" : path);
        Long last = LAST_APPLIED.get(key);
        if (last != null) {
            // The world clock can move backwards (/time set, a new world on the same server). A
            // negative delta would otherwise look like "applied a moment ago" forever and quietly
            // switch the floor off.
            if (now < last) {
                LAST_APPLIED.remove(key);
            } else if (now - last < REPEAT_TICKS) {
                return false;
            }
        }
        LAST_APPLIED.put(key, now);
        if (LAST_APPLIED.size() > 512) {
            LAST_APPLIED.entrySet().removeIf(entry -> now - entry.getValue() > REPEAT_FORGET_TICKS);
        }
        return true;
    }

    /**
     * Deals one hit already attributed to a technique, for damage whose type cannot name the art.
     *
     * <p>Used by projectiles that finish their damage in their own tick rather than inside the
     * caster's {@code performServer} body. The tag is dropped in a {@code finally} so a canceled or
     * throwing hit cannot label a later blow.</p>
     */
    public static boolean hurtAs(LivingEntity target, DamageSource source, float amount, String path) {
        TAGGED.put(source, path);
        try {
            return target.hurt(source, amount);
        } finally {
            TAGGED.remove(source);
        }
    }

    private static long key(Player caster, LivingEntity target, String path) {
        long a = caster.getUUID().getMostSignificantBits() ^ caster.getUUID().getLeastSignificantBits();
        long b = target.getId();
        return (a * 31L + b) * 31L + path.hashCode();
    }
}
