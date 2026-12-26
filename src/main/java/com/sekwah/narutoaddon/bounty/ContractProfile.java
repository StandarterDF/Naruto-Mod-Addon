package com.sekwah.narutoaddon.bounty;

import com.sekwah.narutoaddon.entity.ai.MobStyleGenerator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;

/**
 * The deterministic build of one bounty target: body, weapon, fighting style, eyes, gates and
 * the few facts a note can leak about it.
 *
 * <p>Kept free of Minecraft types, like {@link MobStyleGenerator}. The same seed and body always
 * produce the same profile, so the note written at the cartographer's restock and the mob spawned
 * at the marked coordinates agree without storing the whole technique list anywhere.</p>
 */
public final class ContractProfile {

    public static final int EYE_NONE = 0;
    public static final int EYE_SHARINGAN = 1;
    public static final int EYE_BYAKUGAN = 2;
    public static final int EYE_MANGEKYO = 3;

    /** One fragment of intel printed on the note: a language key suffix plus an optional argument. */
    public record Hint(String id, String arg) {
    }

    private static final String[] NAMED_WEAPONS = {
            "narutoaddon:samehada", "narutoaddon:kubikiribocho", "narutoaddon:hidan_scythe",
            "narutoaddon:hiramekarei", "narutoaddon:shibuki", "narutoaddon:kiba",
            "narutoaddon:nuibari", "narutoaddon:kabutowari"
    };

    private static final String[] NATURES = {"fire", "water", "wind", "earth", "wood"};

    public final int tier;
    public final String bodyId;
    public final String weaponId;
    public final boolean ranged;
    public final int archetype;
    public final int eye;
    public final int gates;
    public final int cloneCount;
    public final int nature;
    public final int hengeKind;
    public final int kamaeStance;
    public final List<String> moves;
    public final List<Hint> hints;

    private ContractProfile(int tier, String bodyId, String weaponId, boolean ranged, int archetype,
                            int eye, int gates, int cloneCount, int nature, int hengeKind,
                            int kamaeStance, List<String> moves, List<Hint> hints) {
        this.tier = tier;
        this.bodyId = bodyId;
        this.weaponId = weaponId;
        this.ranged = ranged;
        this.archetype = archetype;
        this.eye = eye;
        this.gates = gates;
        this.cloneCount = cloneCount;
        this.nature = nature;
        this.hengeKind = hengeKind;
        this.kamaeStance = kamaeStance;
        this.moves = moves;
        this.hints = hints;
    }

    public static ContractProfile roll(long seed, int tier, String bodyId) {
        BountyTier rules = BountyTier.byId(tier);
        String path = MobStyleGenerator.normalizePath(bodyId);
        boolean ranged = MobStyleGenerator.isRangedMob(path, false);
        Random rng = new Random(seed ^ 0x5DEECE66DL);

        String weaponId;
        if (ranged) {
            weaponId = "pillager".equals(path) ? "minecraft:crossbow" : "minecraft:bow";
        } else if (rng.nextFloat() < rules.namedWeaponChance()) {
            weaponId = NAMED_WEAPONS[rng.nextInt(NAMED_WEAPONS.length)];
        } else {
            weaponId = "narutomod:katana";
        }

        MobStyleGenerator.Style style = MobStyleGenerator.generate(seed, 120.0f, !ranged,
                bodyId, ranged, true);
        LinkedHashSet<String> moves = new LinkedHashSet<>(style.moves);
        // The generator rolls its own gates from the body's path. A bounty has its own ladder,
        // so drop those gate moves and re-add exactly the ones the contract tier allows.
        moves.remove(MobStyleGenerator.EIGHT_GATES);
        moves.remove(MobStyleGenerator.PEACOCK);
        moves.remove(MobStyleGenerator.TIGER);
        moves.remove(MobStyleGenerator.GATE_ELEPHANT);

        int gates = rules.gatesMin();
        if (rules.gatesMax() > rules.gatesMin()) {
            gates += rng.nextInt(rules.gatesMax() - rules.gatesMin() + 1);
        }
        if (gates >= 1) {
            moves.add(MobStyleGenerator.EIGHT_GATES);
        }
        if (gates >= 4) {
            moves.add(MobStyleGenerator.PEACOCK);
        }
        if (gates >= 5) {
            moves.add(MobStyleGenerator.TIGER);
        }
        if (gates >= 6) {
            moves.add(MobStyleGenerator.GATE_ELEPHANT);
        }

        int eye = EYE_NONE;
        if (rng.nextFloat() < rules.eyeChance()) {
            eye = rng.nextBoolean() ? EYE_SHARINGAN : EYE_BYAKUGAN;
            if (eye == EYE_SHARINGAN && rng.nextFloat() < rules.mangekyoChance()) {
                eye = EYE_MANGEKYO;
            }
        }
        if (eye == EYE_SHARINGAN) {
            moves.addAll(MobStyleGenerator.SHARINGAN_MOVES);
        } else if (eye == EYE_BYAKUGAN) {
            moves.addAll(MobStyleGenerator.BYAKUGAN_MOVES);
        } else if (eye == EYE_MANGEKYO) {
            moves.addAll(MobStyleGenerator.SHARINGAN_MOVES);
            moves.addAll(MobStyleGenerator.MANGEKYO_MOVES);
        }
        if (moves.contains(MobStyleGenerator.GENJUTSU)) {
            moves.add(MobStyleGenerator.PLAYER_GENJUTSU);
        }
        if (moves.contains(MobStyleGenerator.CURSE_SEAL_ONE)) {
            moves.add(MobStyleGenerator.CURSE_SEAL_TWO);
        }
        if (moves.contains(MobStyleGenerator.ELEMENTAL_EDGE)
                || moves.contains(MobStyleGenerator.FLAME_FIST)
                || moves.contains(MobStyleGenerator.WATER_HAND)) {
            moves.add(MobStyleGenerator.ELEMENTAL_BLAST);
        }
        // Every contract target is a trained shinobi: Kai is always on the list, even when the
        // style roll would not have picked it.
        moves.add(MobStyleGenerator.KAI);

        int cloneCount = 0;
        if (moves.contains(MobStyleGenerator.SHADOW_CLONE)) {
            cloneCount = (style.cloneCount > 1 || (tier >= 4 && rng.nextFloat() < 0.35f)) ? 2 : 1;
        }

        List<Hint> candidates = new ArrayList<>();
        if (moves.contains(MobStyleGenerator.GENJUTSU)) {
            candidates.add(new Hint("genjutsu", ""));
        }
        if (eye == EYE_MANGEKYO) {
            candidates.add(new Hint("eye_mangekyo", ""));
        } else if (eye == EYE_SHARINGAN) {
            candidates.add(new Hint("eye_sharingan", ""));
        } else if (eye == EYE_BYAKUGAN) {
            candidates.add(new Hint("eye_byakugan", ""));
        }
        if (gates > 0) {
            candidates.add(new Hint("gates", Integer.toString(gates)));
        }
        if (moves.contains(MobStyleGenerator.SHADOW_CLONE)) {
            candidates.add(new Hint("clones", ""));
        }
        if (moves.contains(MobStyleGenerator.CURSE_SEAL_ONE)) {
            candidates.add(new Hint("curse_seal", ""));
        }
        if (!ranged && !"narutomod:katana".equals(weaponId)) {
            candidates.add(new Hint("weapon", weaponId));
        }
        if (ranged) {
            candidates.add(new Hint("ranged", weaponId));
        }
        candidates.add(new Hint("nature", NATURES[Math.floorMod(style.nature, NATURES.length)]));
        Collections.shuffle(candidates, rng);
        int want = Math.min(rules.hintCount(), candidates.size());
        List<Hint> hints = List.copyOf(candidates.subList(0, want));

        return new ContractProfile(tier, bodyId, weaponId, ranged, style.archetype, eye, gates,
                cloneCount, style.nature, style.hengeKind, style.kamaeStance,
                List.copyOf(moves), hints);
    }
}
