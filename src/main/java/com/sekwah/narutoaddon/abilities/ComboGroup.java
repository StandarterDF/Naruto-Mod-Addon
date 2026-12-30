package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The combo groups of the three eyes and the paired hand techniques.
 *
 * <p>An eye has four base combos, not one combo per technique. The same four keys mean three
 * different things: a plain press casts the click technique, the same press with shift held casts
 * the shift technique, and holding the last key down casts the held technique. The water and flame
 * pairs use the same carrier for two arms: tap sends a wave, hold wears the stance, and shift is
 * unused. The base mod's key handler only knows combos that map to a single ability, so every group
 * is registered there as a channeled <em>carrier</em>; the addon's client mixin intercepts the cast
 * and picks the variant.</p>
 *
 * <p>A slot may be empty: the jutsu menu lists only the click technique of a group and describes the
 * other two in its tooltip, so a branch does not have to invent a third technique just to fill a
 * row. A technique that is one idea rather than a group of three keeps its own combo instead: the
 * Byakugan eye sits in its group's click slot, and the Dharma size dial owns {@code 3321} alone.</p>
 */
public final class ComboGroup {

    /** How the base combo was pressed. */
    public enum Modifier {
        CLICK,
        SHIFT,
        HOLD
    }

    /** One base combo and the techniques behind it; any slot but the click one may be null. */
    public record Group(long combo, ResourceLocation click, ResourceLocation shift, ResourceLocation hold) {
        /** @return whether the technique is one of this group's arms, in either namespace. */
        public boolean contains(@Nullable ResourceLocation abilityId) {
            return sameId(click, abilityId) || sameId(shift, abilityId) || sameId(hold, abilityId);
        }
    }

    /**
     * The carrier the base mod sees for every group. It has to be channeled: that is what makes the
     * base handler wait for a hold and report the release, instead of casting on a timer.
     */
    public static final ResourceLocation CARRIER = id("byakugan_farsight");

    /** VBVV: Kamui under Sharingan, mass genjutsu under Rinnegan, repair with neither eye open. */
    public static final long CONTEXT_VBVV = 2322L;

    private static final List<Group> GROUPS = new ArrayList<>();
    private static final Map<Long, List<Group>> BY_COMBO = new HashMap<>();
    private static final Map<ResourceLocation, Group> BY_MEMBER = new HashMap<>();
    private static final Map<ResourceLocation, ResourceLocation> REQUIRED = new HashMap<>();
    /** Contextual techniques that fall back to their base arm while the contextual art is not learned. */
    private static final Map<ResourceLocation, ResourceLocation> FALLBACK = new HashMap<>();

    static {
        // Eight Gates over the eye-openers. While the gates are open the eyes are closed and cannot
        // be opened, so their three-key combos are free: they cast the gate finishing arts instead.
        // Outside the gates the gate groups are not running and the same keys open the eyes again.
        group(122L, "gate_peacock", null, null);
        group(313L, "gate_tiger", null, null);
        group(321L, "gate_elephant", null, null);
        group(122L, "sharingan", null, null);
        group(313L, "byakugan", null, null);
        group(321L, "rinnegan", null, null);

        // Branch 1 - Byakugan. The eye keeps at most two abilities per combo: the channels stay on
        // hold, and its purges moved to the contextual donors at the bottom of this block.
        group(3112L, "juken_stance", null, "sixty_four_palms");
        group(3113L, "rotation", "circular_block", "rotation");
        group(3121L, "air_palm", null, "chakra_grip");
        group(3321L, "palm_lance", "byakugan_sonar", null);

        // Branch 2 - Dharma.
        // The drill owns both the shift and the hold slot of this combo: a tap with shift is its
        // mode switch, a held press cuts. The plain tap stays the armour collapse.
        group(3112L, "armor_collapse", "space_drill", "space_drill");
        group(3113L, "black_rod_throw", null, null);
        group(3121L, "sewing_pocket", null, "sewing_lock");
        group(3321L, "size_shift", "cube_summon", "size_shift");

        // Branch 3 - Tenseigan.
        // The orb form is a Six Paths toggle now and keeps its own combo first, so it wins while the
        // mode is up; the throw moved to the shared 333 combo at the bottom of this block. Tap throws
        // one orb, holding gathers the whole ring and throws it, shift wraps up in the cocoon.
        group(3113L, "gudodama_form", null, null);
        group(3112L, "flesh_rupture", null, "zero_gravity");
        group(3113L, "orb_shot", "orb_cocoon", "orb_shot");
        group(3121L, "projectile_reflect", null, "telekinesis_loot");
        group(3321L, "otsutsuki_will", null, "golden_wheel");
        // The well and the drill are two halves of one grip: a tap drops the well, holding the key
        // grinds the tunnel.
        group(3122L, "gravity_well", null, "gravity_drill");

        // Branch 4 - Sharingan. The single-target genjutsu and the ocular purges no longer crowd the
        // eye's base combos: they are contextual donors below, cast on a tap only while the eye is
        // open and no stronger technique claims the combo.
        group(3112L, "kurai", null, "chakra_trail");
        // The old BCCB hold was Amaterasu; that art moved to CBVB, so the same keys now carry the
        // gentler eye: Kotoamatsukami on the tap and Kagutsuchi on shift. Amaterasu keeps its two
        // readings (a tap fixes the black flame, a hold breathes it) on its own combo below.
        group(3113L, "kotoamatsukami", "kagutsuchi", null);
        group(3121L, "illusory_double", "izanagi", null);
        group(3321L, "susanoo", null, null);

        // Branch 5 - Rinnegan. Two channeled techniques keep their own combos: the grid has only
        // four hold slots and the branch has six channels; the taps moved to the contextual donors.
        group(3112L, "black_rod", null, "outer_chains");
        group(3113L, "asura_missiles", null, "universal_force");
        group(3121L, "outer_armor", null, "momoshiki_absorption");
        group(3321L, "limbo", null, "chakra_transfer");

        // Branch 6 - Senrigan. Every toggle sits on the click arm of its own combo; the sight and
        // world overlays take the shift arm beside them, and the pulse moved to the contextual
        // donors.
        group(3112L, "senrigan_deathmark", null, "senrigan_deathstep");
        group(3113L, "senrigan_freecam", "senrigan_sight", null);
        group(3121L, "senrigan_evasion", "senrigan_world", null);
        group(3321L, "senrigan_flight", null, null);
        // The chakra thread is no longer the hold arm of the adhesion combo: it has its own
        // keybind (press starts the line, release lets it go), so the old two-key combo keeps only
        // the stance and is a plain entry in the layout.

        // VBVV is one key layout with three mutually exclusive techniques. Kamui keeps the tap and
        // the hold arm, and Shift+VBVV opens the travel rift (enter or leave the eightfold stone
        // world). The Rinnegan and no-eye forms are taps only, so holding with either of them open
        // does not accidentally start Kamui.
        group(2322L, "kamui", "kamui_travel", "kamui");
        group(2322L, "mass_genjutsu", null, null);
        group(2322L, "field_repair", null, null);
        // The Dharma eye's own VBVV form: the gate on a tap and the way back out of the cube on
        // shift. VBVV is exclusive per eye, so a caster without the Dharma eye gets none of these
        // arms - and the no-eye repair form steps aside for it.
        group(2322L, "dimension_step", "dimension_expel", null);

        // CCBC - the Sharingan phase and the Senrigan guidance share one combo: both are taps, one
        // per eye, and only the running eye's arm is offered.
        group(1131L, "kamui_phasing", null, null);
        group(1131L, "senrigan_guidance", null, null);

        // Contextual donors. These combos also carry a mode technique above; the donor is always the
        // last group of its combo, so it only answers while no mode group claims the press. With the
        // matching eye closed the donor is what casts and what the menu offers.
        group(2312L, "suggestion", null, null);
        group(2312L, "item_attraction", null, null);
        group(2312L, "dimension_banish", null, null);
        group(2312L, "senrigan_pulse", null, null);
        group(2312L, "ore_sense", null, null);
        group(221L, "tsukuyomi", null, null);
        group(221L, "naraka_path", null, null);
        group(221L, "juken_purge", null, null);
        group(221L, "earth_wall", null, "earth_wall");
        group(2232L, "eight_trigrams_collapse", null, null);
        group(2232L, "kusa_giri", null, "kusa_giri");
        // The Six Paths orb throw shares the guard's old combo: the launch takes the tap and the
        // hold, and the guard itself is the tap-only donor that answers with the mode closed.
        group(333L, "gudodama_launch", null, "gudodama_launch");
        group(333L, "kamae", null, null);
        group(3131L, "gravity_press", null, null);
        group(3131L, "size_expansion", null, null);

        // Elemental techniques that are one idea worked two ways: a tap does the small, instant
        // form and holding the last key does the sustained one. They used to be two combos each,
        // which made the menu read as duplicates and left the breath to be discovered by chance.
        //
        // CBVB is Amaterasu while the Sharingan is open and the fire breath otherwise. The eye's
        // group is registered first, so an open eye claims the combo for both its readings: a tap
        // fixes the black flame on a target, a hold breathes it. The donor below is the plain fire
        // breath that used to own these keys, and only answers with the eye shut.
        group(1323L, "amaterasu", null, "amaterasu");
        group(1323L, "fire_breath", null, "fire_breath");
        // With the Sharingan open but Amaterasu not learned, CBVB keeps its base reading (fire
        // breath) instead of refusing with "learn Amaterasu".
        fallback("amaterasu", "fire_breath");
        // Water Breath moved to its own combo (1212); the hold arm of the Water Bullet pair now carries
        // the beast carry stance.
        group(13L, "water_bullet", null, "beast_carry");
        group(3211L, "mokuton_growth", null, "wood_breath");
        // Earth Breath is scroll-only and has no tree node or tap partner: the same keys cast the
        // single short puff on a press and hold the full breath down.
        group(3313L, "earth_breath", null, "earth_breath");
        // The hand pairs are the same split: a tap sends a wave, holding wears the stance.
        group(133L, "flame_wave", null, "flame_fist");
        group(211L, "water_wave", null, "water_hand");
        // Mining is the same split: a cast at the seam, and a stance that follows the pickaxe.
        group(2311L, "ore_excavation", null, "ore_vein_mining");

        require("juken_stance", "byakugan");
        require("juken_purge", "byakugan");
        require("sixty_four_palms", "byakugan");
        require("rotation", "byakugan");
        require("circular_block", "byakugan");
        require("air_palm", "byakugan");
        require("eight_trigrams_collapse", "byakugan");
        require("chakra_grip", "byakugan");
        require("palm_lance", "byakugan");
        require("byakugan_sonar", "byakugan");
        require("flesh_rupture", "tenseigan");
        require("zero_gravity", "tenseigan");
        require("orb_shot", "tenseigan");
        require("orb_cocoon", "tenseigan");
        require("projectile_reflect", "tenseigan");
        require("gravity_press", "tenseigan");
        require("telekinesis_loot", "tenseigan");
        require("otsutsuki_will", "tenseigan");
        require("gravity_well", "tenseigan");
        require("golden_wheel", "tenseigan");
        require("gravity_drill", "tenseigan");
        require("gudodama_launch", "six_paths_mode");
        require("gudodama_guard", "six_paths_mode");
        require("gudodama_form", "six_paths_mode");
        // The seal of Yin-Yang belongs to the same block as the orbs: it is refused without the
        // Six Paths mode, so the menu must not offer it either. It was missing here and stayed on
        // the list with the mode closed - the one row of that block that never hid.
        require("yin_yang_heal", "six_paths_mode");
        // The Tailed Beast Bomb is gathered only while the Perfect Cloak is settled, so it obeys
        // the same rule as the rest: no perfect cloak, no row.
        require("tailed_ball", "perfect_cloak");
        require("kurai", "sharingan");
        require("suggestion", "sharingan");
        require("chakra_trail", "sharingan");
        require("kagutsuchi", "sharingan");
        require("amaterasu", "sharingan");
        require("illusory_double", "sharingan");
        require("izanagi", "sharingan");
        require("kotoamatsukami", "sharingan");
        require("susanoo", "sharingan");
        require("tsukuyomi", "sharingan");
        require("black_rod", "rinnegan");
        require("naraka_path", "rinnegan");
        require("outer_chains", "rinnegan");
        require("asura_missiles", "rinnegan");
        require("universal_force", "rinnegan");
        require("outer_armor", "rinnegan");
        require("item_attraction", "rinnegan");
        require("momoshiki_absorption", "rinnegan");
        require("limbo", "rinnegan");
        require("chakra_transfer", "rinnegan");
        require("chibaku_tensei", "rinnegan");
        require("rinnegan_prison", "rinnegan");
        // Eye-bound techniques that keep a combo of their own. Kamui and its phase are Sharingan
        // arts only; the other two VBVV groups have their own exclusive requirements below.
        require("kamui", "sharingan");
        require("kamui_travel", "sharingan");
        require("kamui_phasing", "sharingan");
        require("mass_genjutsu", "rinnegan");
        require("field_repair", "no_eye");
        require("six_paths_mode", "six_paths_eye");
        require("armor_collapse", "dharma_eye");
        require("space_drill", "dharma_eye");
        require("black_rod_throw", "dharma_eye");
        require("dimension_banish", "dharma_eye");
        require("dimension_expel", "dharma_eye");
        require("sewing_pocket", "dharma_eye");
        require("dimension_step", "dharma_eye");
        require("sewing_lock", "dharma_eye");
        require("size_shift", "dharma_eye");
        require("cube_summon", "dharma_eye");
        require("senrigan_pulse", "senrigan");
        require("senrigan_deathmark", "senrigan");
        require("senrigan_deathstep", "senrigan");
        require("senrigan_sight", "senrigan");
        require("senrigan_freecam", "senrigan");
        require("senrigan_evasion", "senrigan");
        require("senrigan_flight", "senrigan");
        require("senrigan_world", "senrigan");
        require("senrigan_guidance", "senrigan");
        // The two sage summons are of the mode itself: Katsuyu's network can only be held in sage
        // mode and the iron guardian can only be raised in it, so the menu lists them when the mode
        // is open and hides them otherwise - the same rule the eyes follow for their own arts.
        require("katsuyu_network", "sage_mode");
        require("iron_guardian", "sage_mode");
        require("impure_resurrection", "sage_mode");
        // The gate techniques shape a body that is already burning its gates: with the count at
        // zero they are refused and hidden, the same way an eye keeps its arts to itself.
        require("gate_elephant", "eight_gates");
        require("gate_peacock", "eight_gates");
        require("gate_tiger", "eight_gates");
        // The two techniques without a combo of their own are still Sharingan arts: the menu lists
        // them only while the eye is open, and a stale client cannot start them with the eye shut.
        require("izanami", "sharingan");
        require("susanoo_kagutsuchi", "susanoo");
    }

    private ComboGroup() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("narutoaddon", path);
    }

    /**
     * Compares two ability ids the way the registry resolves them: the same path under
     * {@code narutomod} and {@code narutoaddon} is one technique.
     *
     * <p>Ability constants are written in both namespaces (the base 1.8.1 names its own under
     * {@code narutomod}, the addon registers everything under {@code narutoaddon}), so an exact
     * {@link ResourceLocation#equals} misses half of them.</p>
     */
    public static boolean sameId(@Nullable ResourceLocation a, @Nullable ResourceLocation b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        if (!a.getPath().equals(b.getPath())) {
            return false;
        }
        String first = a.getNamespace();
        String second = b.getNamespace();
        return ("narutomod".equals(first) && "narutoaddon".equals(second))
                || ("narutoaddon".equals(first) && "narutomod".equals(second));
    }

    /** @return the same path under the other addon/base namespace, or null for a foreign namespace. */
    @Nullable
    private static ResourceLocation siblingNamespace(@Nullable ResourceLocation abilityId) {
        if (abilityId == null) {
            return null;
        }
        if ("narutoaddon".equals(abilityId.getNamespace())) {
            return new ResourceLocation("narutomod", abilityId.getPath());
        }
        if ("narutomod".equals(abilityId.getNamespace())) {
            return new ResourceLocation("narutoaddon", abilityId.getPath());
        }
        return null;
    }

    private static void group(long combo, String click, String shift, String hold) {
        Group group = new Group(combo, id(click),
                shift == null ? null : id(shift),
                hold == null ? null : id(hold));
        GROUPS.add(group);
        BY_COMBO.computeIfAbsent(combo, key -> new ArrayList<>()).add(group);
        index(group, group.click());
        index(group, group.shift());
        index(group, group.hold());
    }

    private static void index(Group group, ResourceLocation member) {
        if (member != null) {
            BY_MEMBER.put(member, group);
        }
    }

    public static List<Group> groups() {
        return List.copyOf(GROUPS);
    }

    public static Group byCombo(long combo) {
        List<Group> list = BY_COMBO.get(combo);
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    /** Every group bound to one base combo, in registration order (first match wins). */
    public static List<Group> groupsFor(long combo) {
        List<Group> list = BY_COMBO.get(combo);
        return list == null ? List.of() : List.copyOf(list);
    }

    /** Marks a technique as usable only while the given stance or eye is running. */
    private static void require(String ability, String toggle) {
        REQUIRED.put(id(ability), id(toggle));
    }

    /** Names the base technique of a contextual combo to use while the overriding art is unlearned. */
    private static void fallback(String contextual, String base) {
        FALLBACK.put(id(contextual), id(base));
    }

    /**
     * The requirement that stands for sage mode. Unlike every other entry in {@link #REQUIRED} it is
     * not a stance in the toggle sets: sage mode is a flag on the caster ({@code INinjaData#isSageMode}),
     * opened by the charging technique and lost when the pool runs dry, so it needs its own answer.
     */
    public static final ResourceLocation SAGE_MODE = id("sage_mode");

    /**
     * The requirement that stands for the eight gates. Like sage mode it is not a toggle in either
     * set: the gates are a number on the caster that the channelled opening counts up and the body
     * spends, so "is the mode up?" is the same question as "has the count left zero?".
     */
    public static final ResourceLocation EIGHT_GATES = id("eight_gates");

    /**
     * The VBVV repair form is available only when no eye with its own VBVV arms is open: neither
     * Sharingan, Rinnegan nor the Dharma eye.
     */
    public static final ResourceLocation NO_EYE = id("no_eye");

    /** Six Paths accepts either late eye: Rinnegan or Tenseigan. */
    public static final ResourceLocation SIX_PATHS_EYE = id("six_paths_eye");

    /** @return the stance or eye a technique needs, or null when it needs none. */
    public static ResourceLocation requiredFor(ResourceLocation abilityId) {
        return abilityId == null ? null : REQUIRED.get(abilityId);
    }

    /**
     * @return whether the eye, stance or mode a technique needs is running right now. {@code null}
     *     (a technique that needs nothing) is always satisfied.
     */
    public static boolean isRunning(@Nullable ResourceLocation required, @Nullable INinjaData data) {
        if (required == null) {
            return true;
        }
        if (SAGE_MODE.equals(required)) {
            return data != null && data.isSageMode();
        }
        if (EIGHT_GATES.equals(required)) {
            return data != null && data.getGateCount() > 0;
        }
        if (SIX_PATHS_EYE.equals(required)) {
            return data != null
                    && (RinneganAbility.isActive(data) || TenseiganAbility.isActive(data));
        }
        if (NO_EYE.equals(required)) {
            return data != null
                    && !SharinganAbility.isActive(data)
                    && !RinneganAbility.isActive(data)
                    && !ToggleState.isActive(data, SixPathsModeAbility.ID)
                    // The Dharma eye has its own VBVV arms now, so the repair form is not the
                    // "no eye" answer for it either.
                    && !ToggleState.isActive(data, id("dharma_eye"));
        }
        return ToggleState.isActive(data, required);
    }

    public static ResourceLocation resolve(long combo, Modifier modifier) {
        return resolve(combo, modifier, null);
    }

    /**
     * Picks the technique of a shared combo whose eye or mode is running right now. Groups are
     * tried in registration order. A running mode claims the combo even when its slot for this
     * press is empty: an empty arm returns {@code null} and the contextual donor is not reached.
     * The donor is only considered when no mode group claims the combo.
     */
    public static ResourceLocation resolve(long combo, Modifier modifier, @Nullable INinjaData data) {
        for (Group group : groupsFor(combo)) {
            if (!isRunning(requiredFor(group.click()), data)) {
                continue;
            }
            ResourceLocation member = armOf(group, modifier);
            if (member == null) {
                // A running mode owns the combo; an empty arm stays empty, the donor must not fill it.
                return null;
            }
            if (!isRunning(requiredFor(member), data)) {
                continue;
            }
            return member;
        }
        return null;
    }

    /**
     * Picks the technique a key press should ask the server for, with the eye rules bent just enough
     * to answer the player.
     *
     * <p>{@link #resolve} only returns an arm whose eye or mode is running. That is right for
     * casting, but wrong for feedback: with every eye closed, or with a slot the running eye leaves
     * empty, the press used to do nothing and say nothing.</p>
     *
     * <p>Order: a running mode claims the combo. Its arm wins even when it is not learned yet, so
     * the server can name the exact technique to unlock; if the running mode has no arm for this
     * press, {@code null} is returned and the caller says the slot does not use it - the contextual
     * donor is never reached while a mode claims the combo. The one exception is a declared
     * fallback pair (Sharingan Amaterasu on CBVB falling back to fire breath while not learned):
     * the base arm is cast if it is learned and its requirement holds. Only with no mode running
     * does a learned arm get preferred (the server then asks for its eye), then any arm. VBVV is
     * exclusive and has no such fallback: an unsupported eye state leaves the combo empty instead
     * of selecting Kamui.</p>
     */
    public static ResourceLocation resolveForCast(long combo, Modifier modifier, @Nullable INinjaData data) {
        List<Group> groups = groupsFor(combo);
        boolean runningGroup = false;
        for (Group group : groups) {
            if (!isRunning(requiredFor(group.click()), data)) {
                continue;
            }
            runningGroup = true;
            ResourceLocation member = armOf(group, modifier);
            if (member == null) {
                // A running mode claims the combo; an empty arm returns null, the donor must not fill it.
                return null;
            }
            if (AbilityUnlocks.isUnlocked(data, member)) {
                return member;
            }
            ResourceLocation fallback = FALLBACK.get(member);
            if (fallback != null && isRunning(requiredFor(fallback), data)
                    && AbilityUnlocks.isUnlocked(data, fallback)) {
                return fallback;
            }
            return member;
        }
        // VBVV has no generic fallback: under Six Paths or any unsupported eye state it must stay
        // empty rather than pretending to be Kamui and asking the server to activate it.
        if (combo == CONTEXT_VBVV && data != null && !runningGroup) {
            return null;
        }
        ResourceLocation learned = null;
        ResourceLocation any = null;
        for (Group group : groups) {
            ResourceLocation member = armOf(group, modifier);
            if (member == null) {
                continue;
            }
            if (any == null) {
                any = member;
            }
            if (learned == null && AbilityUnlocks.isUnlocked(data, member)) {
                learned = member;
            }
        }
        return learned != null ? learned : any;
    }

    private static ResourceLocation armOf(Group group, Modifier modifier) {
        return switch (modifier) {
            case CLICK -> group.click();
            case SHIFT -> group.shift();
            case HOLD -> group.hold();
        };
    }

    /** @return the base combo a technique belongs to, or 0 when it is a plain combo of its own. */
    public static long comboOf(ResourceLocation abilityId) {
        Group group = abilityId == null ? null : BY_MEMBER.get(abilityId);
        return group == null ? 0L : group.combo();
    }

    /** Whether the technique is cast through a group (and must not claim a combo of its own). */
    public static boolean isMember(ResourceLocation abilityId) {
        return abilityId != null && BY_MEMBER.containsKey(abilityId);
    }

    /** @return the group a technique belongs to, or null when it is a plain combo of its own. */
    public static Group groupOf(ResourceLocation abilityId) {
        if (abilityId == null) {
            return null;
        }
        Group exact = BY_MEMBER.get(abilityId);
        if (exact != null) {
            return exact;
        }
        // Ability constants mix the two namespaces, so a group member asked for by its alias
        // (narutomod:<path> instead of the registered narutoaddon:<path>) still has to resolve.
        ResourceLocation sibling = siblingNamespace(abilityId);
        return sibling == null ? null : BY_MEMBER.get(sibling);
    }

    /** @return whether the id is the shared channeled carrier the base key handler sees for every group. */
    public static boolean isCarrier(@Nullable ResourceLocation abilityId) {
        return sameId(CARRIER, abilityId);
    }

    /**
     * The group of one base combo whose eye or mode is up right now.
     *
     * <p>Groups of a combo are tried in registration order, exactly like {@link #resolve}, so this
     * is the group a hold would have picked. Used to tell which group a bare carrier channel
     * belongs to: the base sees only {@link #CARRIER} for all of them.</p>
     *
     * @return the running group, or null when no group of that combo has its mode up.
     */
    @Nullable
    public static Group runningGroupFor(long combo, @Nullable INinjaData data) {
        for (Group group : groupsFor(combo)) {
            if (isRunning(requiredFor(group.click()), data)) {
                return group;
            }
        }
        return null;
    }

    /** @return the modifier a technique answers to inside its group, or null. */
    public static Modifier modifierOf(ResourceLocation abilityId) {
        Group group = groupOf(abilityId);
        if (group == null) {
            return null;
        }
        if (sameId(group.click(), abilityId)) {
            return Modifier.CLICK;
        }
        if (sameId(group.shift(), abilityId)) {
            return Modifier.SHIFT;
        }
        return sameId(group.hold(), abilityId) ? Modifier.HOLD : null;
    }
}
