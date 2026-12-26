package com.sekwah.narutoaddon.client.renderer;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * The look of one body aura: a tint, how opaque it is, how much the shell swells and how it breathes.
 *
 * <p>Every stance that wraps the caster in chakra is the same picture with different numbers, so the
 * numbers live here and the drawing lives in {@link ModeAuraLayer}. Adding an aura to a new stance is
 * one line in {@link #resolve}; the layer does not know any stance by name and does not change.</p>
 *
 * @param red     red part of the shell tint
 * @param green   green part
 * @param blue    blue part
 * @param alpha   base opacity of the shell
 * @param scale   how much the shell is swollen over the body
 * @param emissive whether the shell lights itself instead of taking the world's light
 * @param pulse   how much the opacity breathes, as a fraction of {@code alpha}
 * @param speed   how fast that breath is, in radians per tick
 */
public record ModeAura(float red, float green, float blue, float alpha, float scale,
                       boolean emissive, float pulse, float speed) {

    /**
     * The strongest aura the caster is wearing right now, or {@code null} for none.
     *
     * <p>Ordered from the loudest shell to the quietest: two modes can be up at once (the eight gates
     * over a cloak, sage mode under the six paths), and the body should show the one that is doing
     * the most, not a blend of both. The gate count is synced for exactly this reason - the aura of
     * the eighth gate is not the aura of the first.</p>
     */
    public static ModeAura resolve(INinjaData ninjaData) {
        return fromCode(codeOf(ninjaData));
    }

    /**
     * The aura a body is wearing, as a small number instead of the record itself.
     *
     * <p>This exists for bodies whose stance is not on the viewer's side: a shadow clone is an entity,
     * not a player, and the addon state of its caster (gate count, open stances) is only ever synced
     * to the caster's own client, so a viewer cannot work out a clone's aura on its own. The server
     * therefore stamps the code on the clone ({@code ShadowCloneEntity#getAuraCode}) and every client
     * draws the same shell from it. {@link #resolve} is this method and {@link #fromCode} together,
     * so the table stays in one place.</p>
     *
     * <p>A stance that rides on a held item - the Samehada's cloak, which lives in the blade's own
     * NBT - cannot be seen from here, because the capability knows nothing about the hand. It is
     * stamped outside this method, in {@code AuraBroadcast#codeOf} and
     * {@code ModeAuraLayer#resolveFor}, with {@link #SAMEHADA_CLOAK}.</p>
     *
     * @return {@link #NONE} for a plain body, otherwise a code {@link #fromCode} understands
     */
    public static int codeOf(INinjaData ninjaData) {
        if (ninjaData == null) {
            return NONE;
        }
        int gates = ninjaData.getGateCount();
        if (gates > 0) {
            return GATES_FIRST + Mth.clamp(gates, 1, 8) - 1;
        }
        // The Susanoo is a whole shell of its own, and its second stage is the same shell in black.
        if (ToggleState.isActive(ninjaData, SusanooKagutsuchiAbility.ID)) {
            return SUSANOO_KAGUTSUCHI;
        }
        if (ToggleState.isActive(ninjaData, SusanooAbility.ID)) {
            return SUSANOO;
        }
        if (ToggleState.isActive(ninjaData, PerfectCloakAbility.ID)) {
            return PERFECT_CLOAK;
        }
        if (ToggleState.isActive(ninjaData, TailedCloakAbility.ID)) {
            return TAILED_CLOAK;
        }
        if (ToggleState.isActive(ninjaData, SixPathsModeAbility.ID)) {
            return SIX_PATHS;
        }
        if (ToggleState.isActive(ninjaData, DividedCloakAbility.ID)) {
            return DIVIDED_CLOAK;
        }
        if (ToggleState.isActive(ninjaData, LightningModeAbility.ID)) {
            return LIGHTNING;
        }
        if (ToggleState.isActive(ninjaData, CurseSealTwoAbility.ID)) {
            return CURSE_SEAL_TWO;
        }
        if (ToggleState.isActive(ninjaData, CurseSealOneAbility.ID)) {
            return CURSE_SEAL_ONE;
        }
        if (ToggleState.isActive(ninjaData, ChakraCloakAbility.ID)) {
            return CHAKRA_CLOAK;
        }
        if (ninjaData.isSageMode()) {
            return SAGE;
        }
        if (ToggleState.isActive(ninjaData, TenseiganAbility.ID)) {
            return TENSEIGAN;
        }
        return NONE;
    }

    /** @return the aura for a code, or {@code null} when the body wears none. */
    public static ModeAura fromCode(int code) {
        if (code >= GATES_FIRST && code <= GATES_LAST) {
            return gates(code - GATES_FIRST + 1);
        }
        return switch (code) {
            case PERFECT_CLOAK -> new ModeAura(1.00f, 0.78f, 0.15f, 0.34f, 1.040f, true, 0.06f, 0.10f);
            case TAILED_CLOAK -> new ModeAura(0.72f, 0.06f, 0.04f, 0.32f, 1.038f, false, 0.05f, 0.12f);
            case SIX_PATHS -> new ModeAura(1.00f, 0.96f, 0.72f, 0.34f, 1.045f, true, 0.10f, 0.09f);
            case DIVIDED_CLOAK -> new ModeAura(1.00f, 0.72f, 0.30f, 0.22f, 1.035f, false, 0.04f, 0.12f);
            case LIGHTNING -> new ModeAura(0.42f, 0.72f, 1.00f, 0.30f, 1.040f, true, 0.16f, 0.35f);
            case CURSE_SEAL_TWO -> new ModeAura(0.52f, 0.16f, 0.62f, 0.32f, 1.042f, true, 0.07f, 0.10f);
            case CURSE_SEAL_ONE -> new ModeAura(0.58f, 0.28f, 0.48f, 0.22f, 1.035f, false, 0.05f, 0.10f);
            case CHAKRA_CLOAK -> new ModeAura(1.00f, 0.32f, 0.08f, 0.30f, 1.035f, false, 0.05f, 0.12f);
            case SAGE -> new ModeAura(0.95f, 0.82f, 0.35f, 0.25f, 1.036f, true, 0.05f, 0.08f);
            case TENSEIGAN -> new ModeAura(0.36f, 1.00f, 0.92f, 0.22f, 1.040f, true, 0.08f, 0.10f);
            case SUSANOO -> new ModeAura(0.30f, 0.55f, 1.00f, 0.30f, 1.045f, true, 0.06f, 0.10f);
            // Not emissive: black light is not light. A near-black shell with a cold violet edge is
            // what makes the second stage read as the same body wrapped in something darker.
            case SUSANOO_KAGUTSUCHI -> new ModeAura(0.02f, 0.02f, 0.03f, 0.55f, 1.048f, false, 0.04f, 0.09f);
            // Samehada's shroud: the deep slate blue-grey of the living blade, matte rather than
            // glowing, because it is skin and chakra rather than a light.
            case SAMEHADA_CLOAK -> new ModeAura(0.30f, 0.29f, 0.42f, 0.32f, 1.040f, false, 0.06f, 0.12f);
            default -> null;
        };
    }

    /** A plain body: no shell. */
    public static final int NONE = 0;
    /** Codes 1..8 are the eight gates, one per open gate, in order. */
    public static final int GATES_FIRST = 1;
    public static final int GATES_LAST = 8;
    public static final int PERFECT_CLOAK = 9;
    public static final int TAILED_CLOAK = 10;
    public static final int SIX_PATHS = 11;
    public static final int DIVIDED_CLOAK = 12;
    public static final int LIGHTNING = 13;
    public static final int CURSE_SEAL_TWO = 14;
    public static final int CURSE_SEAL_ONE = 15;
    public static final int CHAKRA_CLOAK = 16;
    public static final int SAGE = 17;
    public static final int TENSEIGAN = 18;
    public static final int SUSANOO = 19;
    public static final int SUSANOO_KAGUTSUCHI = 20;
    public static final int SAMEHADA_CLOAK = 21;

    /** Command names, indexed by code, so a new stance names itself in the same edit as its colour. */
    private static final String[] NAMES = {
            "none",
            "gates1", "gates2", "gates3", "gates4", "gates5", "gates6", "gates7", "gates8",
            "perfect_cloak", "tailed_cloak", "six_paths", "divided_cloak", "lightning",
            "curse_seal_two", "curse_seal_one", "chakra_cloak", "sage", "tenseigan",
            "susanoo", "susanoo_kagutsuchi", "samehada_cloak"
    };

    /** @return the command name for a code, or {@code "none"} for codes that wear no shell. */
    public static String nameOf(int code) {
        return code >= 0 && code < NAMES.length ? NAMES[code] : "none";
    }

    /** @return the code for a command name, numeric code or alias, or {@code -1} when unknown. */
    public static int codeOfName(String input) {
        if (input == null) {
            return -1;
        }
        String name = input.trim().toLowerCase(Locale.ROOT);
        for (int code = 0; code < NAMES.length; code++) {
            if (NAMES[code].equals(name)) {
                return code;
            }
        }
        if (name.equals("off") || name.equals("clear")) {
            return NONE;
        }
        try {
            int numeric = Integer.parseInt(name);
            return numeric >= 0 && numeric < NAMES.length ? numeric : -1;
        } catch (NumberFormatException notNumeric) {
            return -1;
        }
    }

    /** Names for command suggestions, including {@code none} to clear a body. */
    public static String[] names() {
        return NAMES.clone();
    }

    /**
     * The eight gates, one colour each, matching the canon reading of the aura: the first gate opens
     * green, then blue, yellow, orange and red as the body heats up, and the last three run through
     * violet and magenta into the blood-red shroud of the eighth, which cannot be sealed. Opacity,
     * shell thickness and pulse amplitude still grow monotonically, so the colour never makes a
     * lower gate look stronger than a higher one.
     */
    private static ModeAura gates(int gates) {
        int open = Mth.clamp(gates, 1, 8);
        return switch (open) {
            // I  — Opening: green.
            case 1 -> new ModeAura(0.22f, 0.95f, 0.38f, 0.24f, 1.032f, true, 0.04f, 0.09f);
            // II — Healing: blue.
            case 2 -> new ModeAura(0.24f, 0.58f, 1.00f, 0.26f, 1.034f, true, 0.05f, 0.10f);
            // III — Life: yellow.
            case 3 -> new ModeAura(1.00f, 0.92f, 0.22f, 0.28f, 1.036f, true, 0.06f, 0.11f);
            // IV — Pain: orange.
            case 4 -> new ModeAura(1.00f, 0.60f, 0.12f, 0.30f, 1.038f, true, 0.07f, 0.12f);
            // V — Closing: red-orange.
            case 5 -> new ModeAura(1.00f, 0.30f, 0.10f, 0.32f, 1.040f, true, 0.08f, 0.13f);
            // VI — Joy: violet.
            case 6 -> new ModeAura(0.70f, 0.22f, 0.98f, 0.34f, 1.042f, true, 0.09f, 0.14f);
            // VII — Wonder: magenta.
            case 7 -> new ModeAura(0.96f, 0.14f, 0.66f, 0.38f, 1.046f, true, 0.11f, 0.16f);
            // VIII — Death: blood red.
            default -> new ModeAura(0.90f, 0.03f, 0.10f, 0.42f, 1.050f, true, 0.13f, 0.18f);
        };
    }

    /** @return the opacity for this frame, after the aura's own breath. */
    public float alphaAt(float ageInTicks) {
        return Mth.clamp(this.alpha * (1.0f + this.pulse * Mth.sin(ageInTicks * this.speed)), 0.0f, 1.0f);
    }
}
