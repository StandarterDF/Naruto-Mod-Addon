package com.sekwah.narutoaddon.item.weapons;

import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.item.NarutoItems;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillBranch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * How much of a target's maximum health a weapon adds on top of its flat damage, as a share.
 *
 * <p>The blow keeps all of its ordinary damage and the percentage part is added to it: the higher
 * the target's health, the more the percentage contributes. The share itself does not grow with the
 * attacker's build - progression is in the flat damage and in the sharpness of the weapon, while the
 * percentage stays a predictable slice of the target.</p>
 *
 * <p>The scale follows the weapon's role: thrown tools barely scratch a large target, the great
 * blades cut a real slice out of it, and Hidan's scythe, which is meant to take a body apart
 * regardless of how tough it is, carries the highest share.</p>
 */
public final class WeaponHealthDamageTable {

    /** Targets below this maximum health are not worth a percentage hit; the flat blow is enough. */
    public static final float MIN_TARGET_HEALTH = 40.0f;

    /** A percentage hit never finishes the target: this much health is always left standing. */
    public static final float LEAVE_HEALTH = 0.5f;

    /** No PvE ceiling: a large monster takes the full share of its health. */
    public static final float PVE_CAP = 0.0f;

    /** PvP ceiling in health points, so no single hit deletes a player. */
    public static final float PVP_CAP = 4.0f;

    private WeaponHealthDamageTable() {
    }

    /**
     * The share of max health this melee weapon is worth, or {@code 0} for anything not listed.
     *
     * @param wielder the attacker, used only by the Kubikiribocho whose share grows with Kenjutsu
     */
    public static float share(ItemStack weapon, @Nullable Player wielder) {
        if (weapon.isEmpty()) {
            return 0.0f;
        }
        if (weapon.is(NarutoItems.KUNAI.get())) {
            return 0.0025f;
        }
        if (weapon.is(NarutoItems.SENBON.get())) {
            return 0.0015f;
        }
        if (weapon.is(NarutoItems.SHURIKEN.get())) {
            return 0.0020f;
        }
        if (weapon.is(NarutoItems.EXPLOSIVE_KUNAI.get())) {
            return 0.0040f;
        }
        if (weapon.is(NarutoItems.MINATO_KUNAI.get())) {
            return 0.0100f;
        }
        if (weapon.is(NarutoItems.KATANA.get())) {
            return 0.010f;
        }
        if (weapon.is(NarutoItems.BONE_BLADE.get())) {
            return 0.010f;
        }
        if (weapon.is(NarutoItems.NUIBARI.get())) {
            return 0.012f;
        }
        if (weapon.is(NarutoItems.KIBA.get())) {
            return 0.015f;
        }
        if (weapon.is(NarutoItems.HIRAMEKAREI.get())) {
            return 0.015f;
        }
        if (weapon.is(NarutoItems.SHIBUKI.get())) {
            return 0.015f;
        }
        if (weapon.is(NarutoItems.SAMEHADA.get())) {
            return 0.0175f;
        }
        if (weapon.is(NarutoItems.KABUTOWARI.get())) {
            return 0.025f;
        }
        if (weapon.is(NarutoItems.KUBIKIRIBOCHO.get())) {
            return kubikiribochoShare(wielder);
        }
        if (weapon.is(NarutoItems.HIDAN_SCYTHE.get())) {
            return 0.10f;
        }
        if (weapon.is(NarutoItems.BONE_MULTITOOL.get())) {
            return 0.0075f;
        }
        if (weapon.is(NarutoItems.HALO_HURRICANE_SHURIKEN.get())) {
            return 0.005f;
        }
        if (weapon.is(NarutoItems.POISONED_NEEDLES.get())) {
            return 0.0015f;
        }
        return 0.0f;
    }

    /**
     * The share carried by a thrown weapon, keyed by entity path so both the base mod's namespace
     * and the addon's own resolve to the same entry.
     */
    public static float projectileShare(@Nullable ResourceLocation type) {
        if (type == null) {
            return 0.0f;
        }
        return switch (type.getPath()) {
            case "kunai" -> 0.0025f;
            case "senbon" -> 0.0015f;
            case "shuriken" -> 0.0020f;
            case "explosive_kunai" -> 0.0040f;
            case "minato_kunai" -> 0.0100f;
            default -> 0.0f;
        };
    }

    /**
     * The Executioner's Blade cuts deeper the more of the Kenjutsu branch its wielder has learned:
     * 3% with no nodes, up to 7.5% with the whole branch unlocked.
     */
    private static float kubikiribochoShare(@Nullable Player player) {
        if (player == null) {
            return 0.03f;
        }
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (data == null) {
            return 0.03f;
        }
        int total = 0;
        int unlocked = 0;
        for (Skill skill : Skill.all()) {
            if (skill.branch() != SkillBranch.KENJUTSU) {
                continue;
            }
            total++;
            if (data.getSkillData().getUnlocked().contains(skill.id())) {
                unlocked++;
            }
        }
        float ratio = total > 0 ? (float) unlocked / total : 0.0f;
        return 0.03f + (0.075f - 0.03f) * Math.min(1.0f, ratio);
    }
}
