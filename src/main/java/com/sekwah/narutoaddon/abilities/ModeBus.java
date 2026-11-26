package com.sekwah.narutoaddon.abilities;

import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The one-at-a-time rule for the body modes: a cloak, a seal, the six paths, the lightning charge
 * and the Kamui phase body.
 *
 * <p>These are not techniques that happen to be stances, they are different shapes a body can be
 * forced into, and a body has room for one of them. The eyes are deliberately not part of this: an
 * eye is a stance on the sight rather than on the body, it already keeps itself to one open at a
 * time (see {@code AbstractDojutsuAbility#eyes()}), and a dojutsu is meant to burn alongside a cloak
 * rather than instead of it. Nothing here reads, adds or removes an eye id.</p>
 *
 * <p>Some of the modes are layered by design and have to survive the switch: the tailed cloak is the
 * chakra cloak drawn out into a tail, the second curse seal is the first one let off its leash, and
 * the divided cloak is worn over the settled cloak - one body carries the beast's strength, the
 * cloak divides what is left over the line. A mode is therefore closed unless it is the one being
 * opened or one of its own prerequisites, which is what {@link #PREREQUISITES} is for. The
 * dependency is written both ways for the divided and the settled cloak so either one may be opened
 * first without closing the other.</p>
 *
 * <p>Nothing is charged, disabled or announced here. This helper only decides which other stances
 * have to be let go, and it lets them go the ordinary way - through their own ability's end handler -
 * so their marks, attribute modifiers and particles all come off in the same step.</p>
 */
public final class ModeBus {

    /**
     * Every stance that takes the whole body. Declaration order is the order they are closed in, which
     * only matters if a caster somehow has more than one up, and that cannot happen once this rule is
     * wired in.
     */
    private static final List<ResourceLocation> MAJOR_MODES = List.of(
            mode("chakra_cloak"),
            mode("tailed_cloak"),
            mode("divided_cloak"),
            mode("perfect_cloak"),
            mode("curse_seal_one"),
            mode("curse_seal_two"),
            mode("six_paths_mode"),
            mode("lightning_mode"),
            // The phase body is a stance on the whole body as well: it may not be worn over a
            // cloak or the six paths, and opening one of those closes it again.
            mode("kamui_phasing"));

    /**
     * The modes that may stay up under another one because the second is built on the first, or is
     * meant to be worn beside it. Removing these instead of closing them would leave the caster
     * wearing a tail with nothing under it.
     */
    private static final Map<ResourceLocation, Set<ResourceLocation>> PREREQUISITES = Map.of(
            mode("tailed_cloak"), Set.of(mode("chakra_cloak")),
            mode("curse_seal_two"), Set.of(mode("curse_seal_one")),
            // The divided cloak and the settled cloak are a pair: the beast's own body and the sip of
            // its chakra handed to the line. Either may be opened first, and neither closes the other.
            mode("divided_cloak"), Set.of(mode("perfect_cloak")),
            mode("perfect_cloak"), Set.of(mode("divided_cloak")));

    /**
     * The registry id of a body mode.
     *
     * <p>Mastery and the toggle set are keyed by the ability registry, which lives in
     * {@code narutoaddon}. The classes' own {@code ID} constants still say {@code narutomod}, and
     * building this list from them made every comparison against the active set fail: no mode was
     * recognised as major, so opening a cloak stopped closing the seal, the six paths or the
     * lightning charge.</p>
     */
    private static ResourceLocation mode(String path) {
        return new ResourceLocation("narutoaddon", path);
    }

    private ModeBus() {
    }

    /** @return every body mode, in the order they are closed in. */
    public static List<ResourceLocation> majorModes() {
        return MAJOR_MODES;
    }

    /** @return whether this id is one of the body modes this helper arbitrates, eyes excluded. */
    public static boolean isMajor(ResourceLocation abilityId) {
        return MAJOR_MODES.contains(abilityId);
    }

    /** @return whether any body mode is currently up on this caster, in either toggle set. */
    public static boolean hasMajor(INinjaData ninjaData) {
        // A cloak opened from the jutsu menu lives in the addon set, one opened with its combo in the
        // base set. Reading only the first one reported "no major mode" for half of the casters.
        Set<ResourceLocation> active = ToggleState.activeToggles(ninjaData);
        for (ResourceLocation modeId : MAJOR_MODES) {
            if (active.contains(modeId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Closes every body mode the caster has up except the one being opened and whatever that one is
     * built on.
     *
     * <p>Call this with the id of the stance that was just switched on, before it is added to the
     * toggle set, so the caster never pays two upkeeps for a single body. If the id is not a body
     * mode - an eye, a weapon stance, a utility toggle - nothing is closed: those have their own
     * rules and this one has no business in them.</p>
     *
     * @param keep the mode that is being opened and must be left alone
     */
    public static void closeOthers(Player player, INinjaData ninjaData, ResourceLocation keep) {
        if (!isMajor(keep)) {
            return;
        }
        Set<ResourceLocation> prerequisites = PREREQUISITES.getOrDefault(keep, Set.of());
        Set<ResourceLocation> active = ToggleState.activeToggles(ninjaData);
        for (ResourceLocation modeId : MAJOR_MODES) {
            if (modeId.equals(keep) || prerequisites.contains(modeId) || !active.contains(modeId)) {
                continue;
            }
            Ability mode = NarutoAbilities.byId(modeId);
            if (mode != null) {
                // End once, through the shared path: it takes the stance out of whichever set holds it
                // and runs handleAbilityEnded there and only there. Calling the addon set's removal
                // directly missed a combo-opened stance and could end the same one twice.
                ToggleState.deactivate(player, ninjaData, mode);
            }
        }
    }

    /**
     * Ends every body mode the caster is wearing, whatever stance is being opened. Used by stances
     * that are not themselves major but cannot share a body with one - the Senrigan freecam, whose
     * body stays behind as a sitting target, is the first of them.
     */
    public static void closeAll(Player player, INinjaData ninjaData) {
        Set<ResourceLocation> active = ToggleState.activeToggles(ninjaData);
        for (ResourceLocation modeId : MAJOR_MODES) {
            if (!active.contains(modeId)) {
                continue;
            }
            Ability mode = NarutoAbilities.byId(modeId);
            if (mode != null) {
                ToggleState.deactivate(player, ninjaData, mode);
            }
        }
    }
}
