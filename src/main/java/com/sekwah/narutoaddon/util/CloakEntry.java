package com.sekwah.narutoaddon.util;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ChakraCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealOneAbility;
import com.sekwah.narutoaddon.abilities.jutsus.CurseSealTwoAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DharmaEyeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.DividedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.abilities.jutsus.LightningModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.OuterPathArmorAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PerfectCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.RinneganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SixPathsModeAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TailedCloakAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * What pulling a cloak over the body costs the caster.
 *
 * <p>The chakra cloak and the tail raised out of it are a full-body shell: there is no room in them
 * to shape a copy of the body, so putting either on dismisses every clone the caster already has
 * standing and shuts down the other modes the shell leaves no room for. The settled cloak (stage 3)
 * is the agreement rather than the cage: it neither dismisses clones nor closes eyes, auxiliary
 * stances or other modes. Incompatible body modes are still handled by {@code ModeBus}, which is
 * the general one-body-one-major-mode rule, not a cloak-entry restriction.
 *
 * <p>The work is deferred by one tick on purpose. The opening tick runs inside the ability's own
 * upkeep, which walks the toggle set; ending a stance from there would edit the set the loop is
 * reading. The ability only writes a mark, and {@link #enforce} - called from the ordinary player
 * tick - does the dismissing and switching off a moment later.</p>
 */
public final class CloakEntry {

    /** Persistent mark: which cloak was just pulled on, 1 chakra, 2 tailed, 3 settled. */
    public static final String ENTRY_TAG = "narutoaddon:cloak_entry_stage";

    public static final int STAGE_CHAKRA = 1;
    public static final int STAGE_TAILED = 2;
    public static final int STAGE_PERFECT = 3;

    /**
     * The stances a shell leaves no room for. The cloak itself, the tail raised out of it and sage
     * mode are the exceptions; everything here is switched off when a cloak goes on.
     */
    private static final List<ResourceLocation> MODES = List.of(
            SharinganAbility.ID,
            ByakuganAbility.ID,
            RinneganAbility.ID,
            TenseiganAbility.ID,
            SenriganAbility.ID,
            DharmaEyeAbility.ID,
            SusanooAbility.ID,
            SusanooKagutsuchiAbility.ID,
            PerfectCloakAbility.ID,
            DividedCloakAbility.ID,
            SixPathsModeAbility.ID,
            LightningModeAbility.ID,
            CurseSealOneAbility.ID,
            CurseSealTwoAbility.ID,
            OuterPathArmorAbility.ID,
            OtsutsukiWillAbility.ID);

    /** The chakra cloaks: the eighth gate cannot share the body with any of them. */
    private static final List<ResourceLocation> CHAKRA_CLOAKS = List.of(
            ChakraCloakAbility.ID,
            TailedCloakAbility.ID,
            DividedCloakAbility.ID,
            PerfectCloakAbility.ID);

    private CloakEntry() {
    }

    /** @return whether this ability is one of the four chakra cloaks. */
    public static boolean isChakraCloak(Ability ability) {
        return ability instanceof ChakraCloakAbility
                || ability instanceof TailedCloakAbility
                || ability instanceof DividedCloakAbility
                || ability instanceof PerfectCloakAbility;
    }

    /**
     * The eighth gate is an irreversible burn of the body's own chakra: a chakra cloak cannot be
     * pulled over it. Asked where a cloak <em>starts</em>; closing an already running one is always
     * allowed so nobody is trapped.
     *
     * @return false after telling the player why, when no cloak may start now
     */
    public static boolean gateAllowsCloak(Player player, INinjaData data, Ability ability) {
        if (!isChakraCloak(ability) || data == null) {
            return true;
        }
        if (data.getGateCount() < EightGatesAbility.MAX_GATES) {
            return true;
        }
        ResourceLocation id = NarutoAbilities.idOf(ability);
        if (id != null && ToggleState.isActive(data, id)) {
            return true;
        }
        if (player != null) {
            player.displayClientMessage(net.minecraft.network.chat.Component
                    .translatable("jutsu.fail.chakra_cloak.eight_gates")
                    .withStyle(net.minecraft.ChatFormatting.RED), true);
        }
        return false;
    }

    /**
     * The eighth gate opens and every chakra cloak is torn off the body: the gate burns the same
     * chakra the shell is made of, and the canon eighth gate is a last resort that leaves no room
     * for a beast's shroud.
     */
    public static void closeForEighthGate(Player player, INinjaData data) {
        if (player == null || data == null) {
            return;
        }
        for (ResourceLocation id : CHAKRA_CLOAKS) {
            if (!ToggleState.isActive(data, id)) {
                continue;
            }
            Ability cloak = NarutoAbilities.byId(id);
            if (cloak != null) {
                ToggleState.deactivate(player, data, cloak);
            }
        }
    }

    /** Called by a cloak on the tick it is pulled on. */
    public static void opened(Player player, int stage) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        player.getPersistentData().putInt(ENTRY_TAG, stage);
    }

    /**
     * Server side, once per player tick: applies a pending cloak entry. Does nothing at all unless a
     * cloak was opened on the previous tick.
     */
    public static void enforce(Player player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        CompoundTag tag = player.getPersistentData();
        int stage = tag.getInt(ENTRY_TAG);
        if (stage <= 0) {
            return;
        }
        tag.remove(ENTRY_TAG);

        // The settled cloak does not carry the restrictions of the two shells below it: clones stay
        // and the eyes, auxiliary stances and other modes the caster already had stay open too.
        if (stage == STAGE_PERFECT) {
            return;
        }
        if (stage <= STAGE_TAILED) {
            dispelOwnClones(player);
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }
        closeModes(player, data, stage);
    }

    /** Every copy the caster has standing, wherever it was left, pops at once. */
    private static void dispelOwnClones(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        List<ShadowCloneEntity> clones = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof ShadowCloneEntity clone && clone.isOwnedBy(player)) {
                clones.add(clone);
            }
        }
        for (ShadowCloneEntity clone : clones) {
            clone.dispel();
        }
    }

    /**
     * Switches off every mode the shell leaves no room for. The cloak that was just opened, the tail
     * it grew out of and sage mode stay; the eight gates are not a toggle and are not closed
     * indirectly by a cloak - a cloak never shuts the eighth gate, it only closes gates 1-7.
     * The settled cloak never reaches this method: {@link #enforce} returns before it.
     */
    private static void closeModes(Player player, INinjaData data, int stage) {
        for (ResourceLocation id : MODES) {
            if (keeps(stage, id)) {
                continue;
            }
            if (!ToggleState.isActive(data, id)) {
                continue;
            }
            Ability ability = NarutoAbilities.byId(id);
            if (ability != null) {
                ToggleState.deactivate(player, data, ability);
            } else {
                ToggleState.clear(data, id);
            }
        }
        if (data.getGateCount() > 0 && data.getGateCount() < EightGatesAbility.MAX_GATES) {
            EightGatesAbility.close(player, data);
        }
    }

    /** Which stance the freshly opened cloak does not switch off. */
    private static boolean keeps(int stage, ResourceLocation id) {
        if (stage == STAGE_CHAKRA) {
            return matches(id, ChakraCloakAbility.ID);
        }
        if (stage == STAGE_TAILED) {
            return matches(id, ChakraCloakAbility.ID) || matches(id, TailedCloakAbility.ID);
        }
        return matches(id, PerfectCloakAbility.ID) || matches(id, DividedCloakAbility.ID);
    }

    private static boolean matches(ResourceLocation first, ResourceLocation second) {
        return first.getPath().equals(second.getPath());
    }
}
