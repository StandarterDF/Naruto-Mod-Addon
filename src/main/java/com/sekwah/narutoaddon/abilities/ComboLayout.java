package com.sekwah.narutoaddon.abilities;

import com.mojang.logging.LogUtils;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The one place that decides which keys cast which technique.
 *
 * <p>Every registered ability still has its own {@code defaultCombo()} (the menu and the base mod
 * read that method), but this table is applied on top of it in both combo maps: the addon's map the
 * menu draws from and the base mod's map the key handler casts from. Keeping the whole layout in one
 * block makes the frequency rules auditable: frequent techniques sit on one or two keys, the eye and
 * mode activations sit a little longer because they are also reachable from the jutsu menu, and the
 * rarest utilities carry three to five keys.</p>
 *
 * <p>The last four entries are the only three-key combos allowed to repeat a key ({@code 111},
 * {@code 222}, {@code 333}); every other combo avoids a run of three. Longer combos below them are
 * laid out so that every one- and two- and three-key combo is occupied, and every five-key combo has
 * a mapped four-key prefix. {@link #validate()} checks all of that at startup.</p>
 */
public final class ComboLayout {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String NAMESPACE = "narutoaddon";

    /** The only three-key combos allowed to have three equal keys. */
    private static final Set<Long> TRIPLE_WHITELIST = Set.of(111L, 222L, 333L);

    /**
     * Combo then registry path, one technique per line: {@code "<combo> <path>"}.
     *
     * <p>Ordered by length, then by the combo, so the frequency tiers are easy to see at a glance.
     * The shadow-clone variants and the meditation clone are separate abilities and are listed by
     * their own paths, not by the base {@code shadow_clone} entry.</p>
     */
    private static final String[] LAYOUT = {
            "1 chakra_charge",
            "2 chakra_fist",
            "3 water_walk",
            "11 shadow_clone",
            "12 substitution",
            "13 water_bullet",
            "21 chakra_dash",
            "22 rasengan",
            "31 chakra_feeding",
            "32 kai",
            "33 palm_block",
            "111 silence",
            "112 fireball",
            "113 smoke_screen",
            "121 genjutsu",
            "122 sharingan",
            "123 chakra_shield",
            "131 senjutsu_charging",
            "132 chakra_sensing",
            "133 flame_fist",
            "211 water_hand",
            "212 henge",
            "213 elemental_edge",
            "221 earth_wall",
            "222 chakra_regeneration",
            "223 mind_transfer",
            "231 rasenshuriken",
            "232 kirin",
            "233 chibaku_tensei",
            "311 wide_dig",
            "312 body_adaptation",
            "313 byakugan",
            "321 rinnegan",
            "322 dharma_eye",
            "323 senrigan",
            "331 tenseigan",
            "332 drunken_fist",
            "333 kamae",
            "1121 multi_shadow_clone",
            "1122 blade_rain",
            "1123 chakra_marker",
            "1131 kamui_phasing",
            "1132 shadow_grab",
            "1133 clone_recall",
            "1211 chakra_whetstone",
            "1212 water_breath",
            "1213 chibi_shadow_clone",
            "1221 wind_breath",
            "1223 clone_sacrifice",
            "1231 clone_swap",
            "1232 rinnegan_prison",
            "1233 player_genjutsu",
            "1311 water_clone",
            "1312 mud_clone",
            "1313 clay_clone",
            "1321 face_swap",
            "1322 vacuum_blade",
            "1323 fire_breath",
            "1331 gate_elephant",
            "1332 gate_peacock",
            "2112 inner_strike",
            "2113 gate_tiger",
            "2121 chakra_cloak",
            "2122 seal_vessel",
            "2123 iron_guardian",
            "2131 divided_cloak",
            "2132 seal_break",
            "2133 perfect_cloak",
            "2211 clone_sparring",
            "2212 explosion_silencer",
            "2213 katsuyu_network",
            "2231 lightning_mode",
            "2232 kusa_giri",
            "2233 kesa_giri",
            "2311 ore_excavation",
            "2312 ore_sense",
            "2313 ore_vein_mining",
            "2321 orochimaru_body",
            "2322 kamui",
            "2323 eight_gates",
            "2331 bleeding_blade",
            "2332 sage_mode",
            "3122 gravity_drill",
            "3123 shuriken_shadow",
            "3131 size_expansion",
            "3132 clone_decoy",
            "3133 clone_medic",
            "3211 mokuton_growth",
            "3212 projectile_cut",
            "3213 tailed_ball",
            "3221 yin_yang_heal",
            "3223 curse_seal_one",
            "3231 tailed_cloak",
            "3232 camellia_dance",
            "3233 bone_bullets",
            "3311 bone_tools",
            "3312 six_paths_mode",
            "3313 wood_breath",
            "3322 chakra_meditation",
            "3323 campfire",
            "21231 suiton_watering",
            "23112 beast_carry",
            "23121 storage_chest",
    };

    private static final Map<ResourceLocation, Long> BY_ID = new LinkedHashMap<>();

    static {
        for (String line : LAYOUT) {
            int split = line.indexOf(' ');
            if (split <= 0) {
                throw new IllegalStateException("Malformed combo layout line: " + line);
            }
            long combo = Long.parseLong(line.substring(0, split));
            ResourceLocation id = new ResourceLocation(NAMESPACE, line.substring(split + 1));
            Long previous = BY_ID.put(id, combo);
            if (previous != null) {
                throw new IllegalStateException("Ability " + id + " is listed twice in the combo layout");
            }
        }
    }

    private ComboLayout() {
    }

    /** The whole layout, keyed by ability id. Used to build both combo maps. */
    public static Map<ResourceLocation, Long> entries() {
        return java.util.Collections.unmodifiableMap(BY_ID);
    }

    /**
     * The combo for an ability, or {@code fallback} when the table has no opinion (for example the
     * base mod's own techniques, which this addon does not list).
     */
    public static long comboFor(ResourceLocation id, long fallback) {
        if (id == null) {
            return fallback;
        }
        Long combo = BY_ID.get(id);
        if (combo == null && !NAMESPACE.equals(id.getNamespace())) {
            // Constants in the ability classes use the legacy narutomod namespace while the
            // registry stores narutoaddon; the table itself is always narutoaddon-keyed.
            combo = BY_ID.get(new ResourceLocation(NAMESPACE, id.getPath()));
        }
        return combo == null ? fallback : combo;
    }

    /** Logs every way the layout can be wrong without taking the game down over a stale entry. */
    public static void validate() {
        Map<Long, String> byCombo = new HashMap<>();
        int maxLength = 0;
        for (Map.Entry<ResourceLocation, Long> entry : BY_ID.entrySet()) {
            String previous = byCombo.put(entry.getValue(), entry.getKey().getPath());
            if (previous != null) {
                LOGGER.error("Combo layout: {} is used by both {} and {}",
                        entry.getValue(), previous, entry.getKey());
            }
            maxLength = Math.max(maxLength, Long.toString(entry.getValue()).length());
        }
        java.util.Set<Long> groupBases = new java.util.HashSet<>();
        for (ComboGroup.Group group : ComboGroup.groups()) {
            if (!groupBases.add(group.combo())) {
                continue;
            }
            String previous = byCombo.put(group.combo(), "<group base>");
            if (previous != null) {
                LOGGER.error("Combo layout: group base {} collides with {}", group.combo(), previous);
            }
            maxLength = Math.max(maxLength, Long.toString(group.combo()).length());
        }

        if (NarutoRegistries.ABILITIES != null) {
            for (ResourceLocation id : BY_ID.keySet()) {
                if (!NarutoRegistries.ABILITIES.containsKey(id)) {
                    LOGGER.error("Combo layout lists an ability that is not registered: {}", id);
                }
            }
            NarutoRegistries.ABILITIES.getEntries().forEach(entry -> {
                ResourceLocation id = entry.getKey().location();
                if (!NAMESPACE.equals(id.getNamespace()) || ComboGroup.isMember(id)) {
                    return;
                }
                Ability ability = entry.getValue();
                if (ability != null && ability.defaultCombo() > 0 && !BY_ID.containsKey(id)) {
                    LOGGER.error("Ability {} has combo {} but no entry in the combo layout",
                            id, ability.defaultCombo());
                }
            });
        }

        for (Map.Entry<Long, String> entry : byCombo.entrySet()) {
            if (hasTriple(Long.toString(entry.getKey())) && !TRIPLE_WHITELIST.contains(entry.getKey())) {
                LOGGER.error("Combo layout: {} ({}) has three equal keys in a row",
                        entry.getKey(), entry.getValue());
            }
        }

        for (int length = 1; length <= 3; length++) {
            for (String combo : combinations(length)) {
                if (!byCombo.containsKey(Long.parseLong(combo))) {
                    LOGGER.error("Combo layout: short combo {} is not assigned", combo);
                }
            }
        }

        for (Long combo : byCombo.keySet()) {
            if (Long.toString(combo).length() == 5 && !byCombo.containsKey(combo / 10)) {
                LOGGER.error("Combo layout: five-key combo {} has no four-key prefix", combo);
            }
        }

        LOGGER.info("Combo layout: {} techniques, {} including group bases, longest {} keys",
                BY_ID.size(), byCombo.size(), maxLength);
    }

    private static boolean hasTriple(String combo) {
        return combo.contains("111") || combo.contains("222") || combo.contains("333");
    }

    /** Every combo of the given length over the three keys, in ascending order. */
    private static Iterable<String> combinations(int length) {
        java.util.List<String> out = new java.util.ArrayList<>();
        int total = (int) Math.pow(3, length);
        for (int n = 0; n < total; n++) {
            StringBuilder digits = new StringBuilder(length);
            int value = n;
            for (int i = 0; i < length; i++) {
                digits.insert(0, "123".charAt(value % 3));
                value /= 3;
            }
            out.add(digits.toString());
        }
        return out;
    }
}
