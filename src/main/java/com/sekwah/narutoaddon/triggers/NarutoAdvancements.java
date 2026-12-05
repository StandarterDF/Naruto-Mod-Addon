package com.sekwah.narutoaddon.triggers;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.jutsus.AbstractDojutsuAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * The places that tell the advancement triggers something happened.
 *
 * <p>Kept in one place so the game code stays readable: callers say what happened in mod terms, and
 * this translates it into trigger calls with the right ids.</p>
 */
public final class NarutoAdvancements {

    private static final Set<String> MODE_IDS = Set.of(
            "six_paths_mode", "chakra_cloak", "tailed_cloak", "divided_cloak", "perfect_cloak",
            "sage_mode", "lightning_mode", "kamui_phasing", "eight_gates", "curse_seal_one",
            "curse_seal_two", "outer_armor", "otsutsuki_will", "susanoo", "susanoo_kagutsuchi",
            "clone_sparring", "clone_sacrifice");

    private static final Set<String> UTILITY_IDS = Set.of(
            "leap", "chakra_dash", "water_walk", "chakra_charge", "double_jump", "chakra_fist",
            "substitution", "storage_chest", "chakra_sensing", "ore_sense", "clone_recall", "kai",
            "henge", "ore_excavation", "ore_vein_mining", "wide_dig", "chakra_adhesion",
            "body_adaptation", "size_shift", "telekinesis_loot", "senrigan_pulse",
            "senrigan_freecam", "senrigan_world", "dimension_step", "sewing_pocket",
            "senjutsu_charging");

    private NarutoAdvancements() {
    }

    /** Fires one named event; a null value in the advancement instance means any value. */
    public static void fireEvent(@Nullable ServerPlayer player, String event, @Nullable String value) {
        if (player == null) {
            return;
        }
        AddonEventTrigger.INSTANCE.trigger(player, instance -> instance.matches(event, value));
    }

    /** A technique was cast for real: the trigger plus wherever its mastery now stands. */
    public static void onTechniqueCast(Player player, INinjaData ninjaData, Ability ability) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.isCreative()) {
            return;
        }
        ResourceLocation id = Mastery.idOf(ability);
        if (id == null) {
            return;
        }
        NarutoTriggers.JUTSU_CAST.trigger(serverPlayer, id);
        int level = Math.round(Mastery.rawLevel(ninjaData, ability) * 100f);
        if (level > 0) {
            NarutoTriggers.MASTERY.trigger(serverPlayer, id, level);
        }
        // Toggles report their use when they start, channels when they finish. Only instant casts
        // are left here, so the same utility cannot be counted twice through two input paths.
        if (ability.activationType() == Ability.ActivationType.INSTANT) {
            fireUtility(serverPlayer, id);
        }
    }

    /** Reports a toggle after both the menu and combo-key paths have accepted its start. */
    public static void onToggleActivated(ServerPlayer player, Ability ability,
                                         @Nullable ResourceLocation abilityId) {
        if (player == null || player.isCreative() || abilityId == null
                || !"narutoaddon".equals(abilityId.getNamespace())) {
            return;
        }
        if (ability instanceof AbstractDojutsuAbility) {
            String eye = eyeEventValue(abilityId);
            if (eye != null) {
                fireEvent(player, "dojutsu_opened", eye);
            }
        }
        String mode = modeEventValue(abilityId);
        if (mode != null) {
            onModeActivated(player, mode);
        }
        fireUtility(player, abilityId);
    }

    /** Reports a completed channel without changing its mastery-credit rules. */
    public static void onChanneledCast(Player player, Ability ability) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.isCreative()
                || ability.activationType() != Ability.ActivationType.CHANNELED) {
            return;
        }
        ResourceLocation id = Mastery.idOf(ability);
        if (id != null) {
            fireUtility(serverPlayer, id);
        }
    }

    /** Reports a mode whose successful activation is outside the ordinary toggle packet. */
    public static void onModeActivated(@Nullable ServerPlayer player, String mode) {
        if (player != null && !player.isCreative()) {
            fireEvent(player, "mode_activated", mode);
        }
    }

    private static void fireUtility(ServerPlayer player, ResourceLocation abilityId) {
        if (UTILITY_IDS.contains(abilityId.getPath())) {
            fireEvent(player, "utility_used", abilityId.getPath());
        }
    }

    private static String eyeEventValue(ResourceLocation abilityId) {
        return switch (abilityId.getPath()) {
            case "sharingan", "byakugan", "rinnegan", "tenseigan", "senrigan" -> abilityId.getPath();
            case "dharma_eye" -> "dharma";
            default -> null;
        };
    }

    @Nullable
    private static String modeEventValue(ResourceLocation abilityId) {
        String path = abilityId.getPath();
        if (!MODE_IDS.contains(path)) {
            return null;
        }
        return "six_paths_mode".equals(path) ? "six_paths" : path;
    }

    /** A scroll was read, first time or not. */
    public static void onScrollRead(ServerPlayer player, ResourceLocation knowledge) {
        if (knowledge == null) {
            return;
        }
        NarutoTriggers.SCROLL_FOUND.trigger(player, knowledge);
    }
}
