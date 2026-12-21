package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.jutsus.AbstractDojutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.GudodamaFormAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OuterPathArmorAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RasenganJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RasenshurikenJutsuAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SageModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which part of a ninja a stance occupies, so the four independent slots can be reasoned about in one
 * place: one body, one eye, one auxiliary and the states that are not stances at all.
 *
 * <p>The body table is owned by {@link ModeBus} and the eye table by
 * {@link AbstractDojutsuAbility#eyes()}; this class only points at them instead of copying the ids, so
 * adding a major mode or an eye cannot make the two tables disagree. The auxiliary and state tables are
 * declared here. Sage and the gates are states - a flag or a counter paid per tick, not a toggle on the
 * body - so they never take a body slot and are never closed by {@link ModeBus#closeOthers}. When a
 * gate opens it owns the body while it burns and {@link #closeAllForGates} tears off body, eye,
 * auxiliary and rival stances, but Sage is another non-body state and stays alongside the gates:
 * {@link #gatesAllowToggle} also lets Sage through while the gates are open.</p>
 *
 * <p>Only one auxiliary line may stand at a time. The Truth-Seeking form is its own line and can be
 * worn over any body mode (it is paid out of that body's orbs), but it cannot stand beside Susanoo.
 * Susanoo and its Kagutsuchi stage are the other line: they are one construct in two steps, so the
 * second stage may stay over the first. That is why arbitration keeps a prerequisite here exactly as
 * {@code ModeBus} keeps a prerequisite body mode.</p>
 */
public final class ModeSynergyRules {

    /** Nature energy the ritual takes from a ninja who has not opened Sage Mode. */
    public static final float RITUAL_SENIN = 100.0f;

    /** The same ritual when Sage is already open: the gathered energy carries part of the price. */
    public static final float SAGE_RITUAL_SENIN = 75.0f;

    /** Sage's nature-energy burn while the Six Paths hold the body together. */
    public static final float SIX_PATHS_SAGE_SENIN_FACTOR = 0.2f;

    /** Empowerment bits carried by a thrown Rasenshuriken and read on both sides of the network. */
    public static final int EMPOWER_SAGE = 1;
    public static final int EMPOWER_SIX_PATHS = 2;
    /** Coating bits shared by the Rasengan and the thrown Rasenshuriken. */
    public static final int EMPOWER_FIRE = 4;
    public static final int EMPOWER_WATER = 8;
    public static final int EMPOWER_AMATERASU = 16;
    public static final int EMPOWER_TAILED = 32;

    /** The independent parts of a caster that a stance can occupy. */
    public enum Slot {
        BODY, EYE, AUX, STATE, NONE
    }

    /** The Truth-Seeking form on one side, Susanoo and its flame stage on the other. */
    private static final List<ResourceLocation> AUXILIARY = List.of(
            GudodamaFormAbility.ID,
            SusanooAbility.ID,
            SusanooKagutsuchiAbility.ID);

    /**
     * Whole-body stances that are not part of {@link ModeBus}: the outer-path shell and the Otsutsuki
     * god form are worn over the body without taking the body-mode slot. The open gates cannot share
     * the body with them either, so the gate rule arbitrates them on its own.
     */
    private static final List<ResourceLocation> GATE_RIVALS = List.of(
            OuterPathArmorAbility.ID,
            OtsutsukiWillAbility.ID);

    /** States are flags/counters, not toggle entries: Sage and the eight gates. */
    private static final ResourceLocation EIGHT_GATES = new ResourceLocation("narutoaddon", "eight_gates");

    private static final List<ResourceLocation> STATES = List.of(
            SageModeAbility.ID,
            EIGHT_GATES);

    /**
     * The flame stage is the ribs themselves set alight, so opening it must leave the bare ribs up.
     * Every other auxiliary is a rival line and has to give way.
     */
    private static final Map<ResourceLocation, Set<ResourceLocation>> AUX_PREREQUISITES = Map.of(
            SusanooKagutsuchiAbility.ID, Set.of(SusanooAbility.ID));

    private ModeSynergyRules() {
    }

    /** @return the slot this ability occupies, or {@link Slot#NONE} for a utility stance. */
    public static Slot slotOf(ResourceLocation abilityId) {
        if (abilityId == null) {
            return Slot.NONE;
        }
        // The same stance can arrive under the legacy narutomod id or the narutoaddon registry id.
        if (containsId(ModeBus.majorModes(), abilityId)) {
            return Slot.BODY;
        }
        if (containsId(AbstractDojutsuAbility.eyes(), abilityId)) {
            return Slot.EYE;
        }
        if (containsId(AUXILIARY, abilityId)) {
            return Slot.AUX;
        }
        if (containsId(STATES, abilityId)) {
            return Slot.STATE;
        }
        return Slot.NONE;
    }

    private static boolean containsId(List<ResourceLocation> ids, ResourceLocation id) {
        for (ResourceLocation candidate : ids) {
            if (ComboGroup.sameId(candidate, id)) {
                return true;
            }
        }
        return false;
    }

    /** @return whether this id is one of the nine body modes, eyes and Sage excluded. */
    public static boolean isBody(ResourceLocation abilityId) {
        return slotOf(abilityId) == Slot.BODY;
    }

    /** @return whether this id is one of the six eyes. */
    public static boolean isEye(ResourceLocation abilityId) {
        return slotOf(abilityId) == Slot.EYE;
    }

    /** @return whether this id occupies the auxiliary slot. */
    public static boolean isAuxiliary(ResourceLocation abilityId) {
        return slotOf(abilityId) == Slot.AUX;
    }

    /**
     * @return whether this id is a state rather than a stance. Sage is a state, never a body mode, so
     *         opening a cloak never closes it.
     */
    public static boolean isState(ResourceLocation abilityId) {
        return slotOf(abilityId) == Slot.STATE;
    }

    /** @return every auxiliary id, in the order they are arbitrated. */
    public static List<ResourceLocation> auxiliaryModes() {
        return AUXILIARY;
    }

    /** @return every state id; these do not occupy a body, eye or auxiliary slot. */
    public static List<ResourceLocation> stateModes() {
        return STATES;
    }

    /**
     * Whether the open gates leave room for a stance. The gates are a counter rather than a toggle,
     * so {@link ModeBus} never arbitrates between them and the body modes: without this check a
     * caster can open a gate first and then lay a cloak, a seal or an eye on top of it. The gates
     * own the whole body and the sight while they burn, so only stances outside every slot (plain
     * utility toggles) and the other non-body state, Sage, are allowed through.
     *
     * @return false when the open gates leave no room for this stance
     */
    public static boolean gatesAllowToggle(INinjaData ninjaData, ResourceLocation abilityId) {
        if (ninjaData == null || abilityId == null || ninjaData.getGateCount() <= 0) {
            return true;
        }
        if (ComboGroup.sameId(SageModeAbility.ID, abilityId)) {
            return true;
        }
        return slotOf(abilityId) == Slot.NONE && !containsId(GATE_RIVALS, abilityId);
    }

    /**
     * Tears off every stance the open gates leave no room for: body modes, eyes, auxiliary lines and
     * rival whole-body stances. Called on the tick a gate opens, so a body that was already wearing a
     * shell cannot burn it from the inside. The ending goes through {@link ToggleState#deactivate}
     * so each stance hands back what it borrowed, exactly as it would when switched off by hand.
     * Sage is a non-body state like the gates themselves and is deliberately left alone.
     */
    public static void closeAllForGates(Player player, INinjaData ninjaData) {
        if (player == null || ninjaData == null || ninjaData.getGateCount() <= 0) {
            return;
        }
        closeStancesForGates(player, ninjaData, ModeBus.majorModes());
        closeStancesForGates(player, ninjaData, AbstractDojutsuAbility.eyes());
        closeStancesForGates(player, ninjaData, AUXILIARY);
        closeStancesForGates(player, ninjaData, GATE_RIVALS);
    }

    private static void closeStancesForGates(Player player, INinjaData ninjaData,
                                             List<ResourceLocation> ids) {
        for (ResourceLocation id : ids) {
            if (!ToggleState.isActive(ninjaData, id)) {
                continue;
            }
            Ability ability = NarutoAbilities.byId(id);
            if (ability != null) {
                ToggleState.deactivate(player, ninjaData, ability);
            } else {
                ToggleState.clear(ninjaData, id);
            }
        }
    }

    /**
     * Closes every auxiliary line but the one being opened, before the new stance is added to the set.
     *
     * <p>Called from both switch-on roads (the jutsu menu packet and the combo-key gate). Re-pressing
     * a running stance is handled before this point by {@link Ability.Retoggle}, so a stage change such
     * as Susanoo into Kagutsuchi never reaches here as a close and reopen: the retoggle opens the
     * second stage directly and this method keeps the first as its prerequisite.</p>
     *
     * @param keep the auxiliary stance being opened
     */
    public static void closeConflictingAux(Player player, INinjaData ninjaData, ResourceLocation keep) {
        if (!isAuxiliary(keep)) {
            return;
        }
        Set<ResourceLocation> prerequisites = AUX_PREREQUISITES.getOrDefault(keep, Set.of());
        // Both toggle sets, and both namespace spellings, so a form opened with its keys is seen.
        Set<ResourceLocation> active = ToggleState.activeToggles(ninjaData);
        for (ResourceLocation auxId : AUXILIARY) {
            if (ComboGroup.sameId(auxId, keep) || prerequisites.contains(auxId) || !active.contains(auxId)) {
                continue;
            }
            Ability aux = NarutoAbilities.byId(auxId);
            if (aux != null) {
                // One end per stance, whichever set holds it: same path ModeBus uses for body modes.
                ToggleState.deactivate(player, ninjaData, aux);
            }
        }
    }

    /**
     * Nature energy the Six Paths ritual asks for. A sage who has already opened Sage Mode has spent
     * the long stand still, so the ritual takes 75 instead of 100 and can be paid at a full pool
     * without the mode snuffing itself out on the very tick it opens.
     */
    public static float sixPathsRitualCost(INinjaData ninjaData) {
        return ninjaData != null && ninjaData.isSageMode() ? SAGE_RITUAL_SENIN : RITUAL_SENIN;
    }

    /** @return whether the Six Paths body is up, read from both toggle sets. */
    private static boolean sixPathsActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, SixPathsModeAbility.ID);
    }

    /**
     * How fast a sage burns nature energy. Under the Six Paths the body runs on the mode's chakra as
     * well, so Sage's own burn is cut to a fifth; the HUD reads the same multiplier as the server.
     */
    public static float seninDrainMultiplier(INinjaData ninjaData) {
        return sixPathsActive(ninjaData) ? SIX_PATHS_SAGE_SENIN_FACTOR : 1.0f;
    }

    /**
     * What a sage pays for holding every other lasting stance. This is a discount on the
     * <em>hold</em>, not on the entry price: the jutsu menu's own
     * {@link Ability#masteryCost} reduction only makes opening a mode cheaper, which is why a sage
     * used to keep a cloak for exactly as long as anyone else. The same value also slows the rate a
     * stance's residual strain builds, so a mode is cheaper to keep up and leaves less fatigue
     * behind. Sage's own nature-energy burn is priced by {@link #seninDrainMultiplier}(INinjaData)
     * above and is deliberately not touched; flat-rate utility toggles keep their fixed point cost.
     *
     * @return the upkeep and strain multiplier for non-senin stances, 1.0 when Sage is closed
     */
    public static float sageUpkeepMultiplier(INinjaData ninjaData) {
        if (ninjaData == null || !ninjaData.isSageMode()) {
            return 1.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, NarutoConfig.sageModeUpkeepMultiplier));
    }

    /**
     * Which empowered forms a Rasenshuriken thrown right now carries. Sage contributes the nature
     * field, the Six Paths the black orbs; a Six Paths Sage gets both from one throw. Only the flag
     * travels with the projectile - radius, pull and slowness are worked out on the server.
     */
    public static int rasenshurikenFlags(INinjaData ninjaData) {
        int flags = 0;
        if (ninjaData != null && ninjaData.isSageMode()) {
            flags |= EMPOWER_SAGE;
        }
        if (sixPathsActive(ninjaData)) {
            flags |= EMPOWER_SIX_PATHS;
        }
        flags |= RasenganCoatings.coatingFlags(ninjaData);
        return flags;
    }

    /**
     * Which cloak a caster is wearing, from the body modes {@link ModeBus} already owns: 1 for the
     * chakra cloak (and its divided form), 2 for the tailed cloak, 3 for the settled cloak, 0 for no
     * cloak. Reading the toggle sets rather than one ability's own mark matters because the settled
     * cloak closes the chakra cloak it grew out of.
     */
    public static int cloakStage(INinjaData ninjaData) {
        if (ninjaData == null) {
            return 0;
        }
        Set<ResourceLocation> active = ToggleState.activeToggles(ninjaData);
        if (hasPath(active, "perfect_cloak")) {
            return 3;
        }
        if (hasPath(active, "tailed_cloak")) {
            return 2;
        }
        if (hasPath(active, "chakra_cloak") || hasPath(active, "divided_cloak")) {
            return 1;
        }
        return 0;
    }

    private static boolean hasPath(Set<ResourceLocation> ids, String path) {
        for (ResourceLocation id : ids) {
            if (path.equals(id.getPath())) {
                return true;
            }
        }
        return false;
    }

    /**
     * The cloak's narrow allow-list: the chakra cloak can hold a Rasengan, the heavier cloaks can
     * hold a Rasengan or a Rasenshuriken, and everything else is still refused. Elements, Kamui and
     * eye arts stay out on purpose - the shell is a close-range body, not a free casting platform.
     */
    public static boolean cloakAllowsTechnique(INinjaData ninjaData, Ability ability) {
        int stage = cloakStage(ninjaData);
        if (stage == 0 || ability == null) {
            return false;
        }
        if (ability instanceof RasenganJutsuAbility) {
            return true;
        }
        return stage >= 2 && ability instanceof RasenshurikenJutsuAbility;
    }
}
