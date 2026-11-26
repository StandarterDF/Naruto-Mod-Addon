#!/usr/bin/env python3
"""Numeric and wiring gate for ModeHasteRules.

Replays the contribution table of balance-change-plan.md §3.3 / gates-rework.md §7 so a later
edit cannot quietly raise a cap, drop the mastery scale, or add a second attack-speed modifier.
The static half checks that ChakraCloak, GudodamaForm, SkillTreeEvents, the two heavy cloaks and
SixPathsEvents no longer apply their old speed/haste bonuses, and that the single applier, the
clone inheritance and the debug close path are still wired.

Exits 0 only when every check passes.
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/sekwah/narutoaddon"
RULES = SRC / "abilities/ModeHasteRules.java"

errors = []


def fail(message):
    errors.append("ERROR: " + message)


def read(path):
    try:
        return path.read_text(encoding="utf-8")
    except OSError as exc:
        fail(f"cannot read {path.relative_to(ROOT)}: {exc}")
        return ""


def constant(text, name):
    match = re.search(r"\b" + re.escape(name) + r"\s*=\s*([^;]+);", text)
    if match is None:
        fail(f"ModeHasteRules.java: missing constant {name}")
        return None
    return match.group(1).strip()


def expect_constant(text, name, wanted):
    actual = constant(text, name)
    if actual is not None and actual != wanted:
        fail(f"ModeHasteRules.java: {name} is {actual}, expected {wanted}")


def expect(text, needle, label):
    if needle not in text:
        fail(f"{label}: missing {needle!r}")


def reject(text, needle, label):
    if needle in text:
        fail(f"{label}: old pattern still present ({needle!r})")


rules_text = read(RULES)

# ---------- the constants the balance plan pins ----------
for name, wanted in [
    ("MAX_ATTACK_SPEED", "4.0f"),
    ("MAX_HASTE", "4"),
    ("MAX_DIG", "8.0f"),
    ("MASTERY_FLOOR", "0.55f"),
    ("MASTERY_RANGE", "0.45f"),
    ("FIST_ATTACK", "0.10f"),
    ("EYE_ATTACK", "0.20f"),
    ("EYE_HASTE", "1.0f"),
    ("GATES_ATTACK_PER_STEP", "0.125f"),
    ("AUX_ATTACK", "3.0f"),
    ("AUX_HASTE", "1.0f"),
    ("TAILED_ATTACK", "0.60f"),
    ("TAILED_HASTE", "2.0f"),
    ("LATE_BODY_HASTE", "2.0f"),
    ("LATE_EYE_ATTACK", "0.80f"),
    ("LATE_EYE_HASTE", "2.0f"),
    ("HASTE_DIG_STEP", "0.20f"),
]:
    expect_constant(rules_text, name, wanted)

for needle, label in [
    ("base * (MASTERY_FLOOR + MASTERY_RANGE * mastery)", "mastery scale"),
    ("gates <= 4 ? EYE_HASTE : LATE_BODY_HASTE", "gate haste steps"),
    ("fistMultiplier * (1.0f + HASTE_DIG_STEP * cappedHaste)", "dig formula"),
    ("SkillTreeEvents.attackSpeedBonus(ninjaData)", "tree nodes in the sum"),
    ('Map.entry("sharingan", new float[] {EYE_ATTACK, EYE_HASTE})', "simple eye rows"),
    (
        'Map.entry("tenseigan", new float[] {LATE_EYE_ATTACK, LATE_EYE_HASTE})',
        "late eye row (Tenseigan is an eye)",
    ),
    (
        'Map.entry("dharma_eye", new float[] {LATE_EYE_ATTACK, LATE_EYE_HASTE})',
        "late eye row (Dharma is an eye)",
    ),
    ('private static final String AUX = "gudodama_form"', "auxiliary row"),
    ('private static final String GATES = "eight_gates"', "gates row"),
    ('Map.entry("perfect_cloak", 1.00f)', "settled cloak row"),
    ('Map.entry("six_paths_mode", 0.80f)', "Six Paths row"),
    ("Map.entry(SAGE, 0.80f)", "sage as a body row"),
    ('Map.entry("susanoo", 0.60f)', "Susanoo row"),
    ('Map.entry("chakra_cloak", 0.40f)', "chakra cloak row"),
    ("Map.entry(TAILED, TAILED_ATTACK)", "tailed cloak row"),
    ("Body body = bestBody(ninjaData)", "single body slot"),
    ("attack += body.attack", "body attack added once"),
    ("haste += body.haste", "body haste added once"),
    ("candidate.attack > current.attack", "strongest body wins"),
]:
    expect(rules_text, needle, "ModeHasteRules.java")

for needle in [
    "for (Map.Entry<String, Float> body : INTERMEDIATE.entrySet())",
    "for (Map.Entry<String, Float> body : LATE.entrySet())",
]:
    reject(rules_text, needle, "ModeHasteRules.java")


# ---------- replay of the published examples ----------
def scale(mastery):
    return 0.55 + 0.45 * mastery


def contributed(base, mastery=1.0):
    return base * scale(mastery)


def dig(fist_multiplier, haste_points):
    return round(min(8.0, fist_multiplier * (1.0 + 0.2 * min(4.0, haste_points))), 4)


FIST = contributed(0.10)
EYE_A = contributed(0.20)
EYE_H = contributed(1.0)
LATE_EYE_A = contributed(0.80)
LATE_EYE_H = contributed(2.0)
TAILED_A = contributed(0.60)
TAILED_H = contributed(2.0)
SIX_PATHS_A = contributed(0.80)
AUX_A = contributed(3.0)
AUX_H = contributed(1.0)
PERFECT_A = contributed(1.00)
PERFECT_H = contributed(2.0)
SAGE_A = contributed(0.80)
SAGE_H = contributed(2.0)
CHAKRA_A = contributed(0.40)
CHAKRA_H = contributed(1.0)


def best_body(*candidates):
    """Mirrors ModeHasteRules.bestBody: one body slot, highest attack, haste breaks a tie."""
    return max(candidates, key=lambda c: (c[0], c[1]))


def body_with_fist(*candidates):
    """The winning body plus the fist, which is the only slot that always stacks."""
    attack, haste = best_body(*candidates)
    return FIST + attack, haste


CASES = [
    # name, attack, haste, dig, expected attack, expected haste, expected dig
    ("fist at full mastery", FIST, 0.0, dig(2.5, 0), 0.10, 0.0, 2.5),
    ("fist + simple eye", FIST + EYE_A, EYE_H, dig(2.5, EYE_H), 0.30, 1.0, 3.0),
    (
        "fist + late eye (Tenseigan/Dharma)",
        FIST + LATE_EYE_A,
        LATE_EYE_H,
        dig(2.5, LATE_EYE_H),
        0.90,
        2.0,
        3.5,
    ),
    (
        "late eye + perfect + fist: eye and body are separate slots",
        FIST + LATE_EYE_A + PERFECT_A,
        LATE_EYE_H + PERFECT_H,
        dig(2.5, 4.0),
        1.90,
        4.0,
        4.5,
    ),
    (
        "tailed + eye + fist",
        TAILED_A + EYE_A + FIST,
        TAILED_H + EYE_H,
        dig(2.5, TAILED_H + EYE_H),
        0.90,
        3.0,
        4.0,
    ),
    (
        "perfect + eye + fist",
        PERFECT_A + EYE_A + FIST,
        2.0 + EYE_H,
        dig(2.5, 3.0),
        1.30,
        3.0,
        4.0,
    ),
    # Chained cloaks and a sage under a body mark several toggles at once, but only one body
    # contributes. Summing them would have given 0.40+0.60+1.00+0.80 instead of one winner.
    (
        "chakra + tailed: one body",
        *body_with_fist((CHAKRA_A, CHAKRA_H), (TAILED_A, TAILED_H)),
        dig(2.5, 2.0),
        0.70,
        2.0,
        3.5,
    ),
    (
        "chakra + tailed + perfect: one body",
        *body_with_fist(
            (CHAKRA_A, CHAKRA_H), (TAILED_A, TAILED_H), (PERFECT_A, PERFECT_H)
        ),
        dig(2.5, 2.0),
        1.10,
        2.0,
        3.5,
    ),
    (
        "perfect + sage: one body",
        *body_with_fist((PERFECT_A, PERFECT_H), (SAGE_A, SAGE_H)),
        dig(2.5, 2.0),
        1.10,
        2.0,
        3.5,
    ),
    # Six Paths + Truth-Seeking form + fist + eye: 4.1 raw attack, capped at 4.0.
    (
        "god mode cap",
        SIX_PATHS_A + AUX_A + FIST + EYE_A,
        2.0 + AUX_H + EYE_H,
        dig(2.5, 4.0),
        4.0,
        4.0,
        4.5,
    ),
    (
        "8 gates + fist + eye",
        contributed(0.125 * 8) + FIST + EYE_A,
        2.0 + EYE_H,
        dig(2.5, 3.0),
        1.30,
        3.0,
        4.0,
    ),
    ("5 gates", contributed(0.125 * 5), 2.0, dig(1.0, 2.0), 0.625, 2.0, 1.4),
    ("1 gate", contributed(0.125), 1.0, dig(1.0, 1.0), 0.125, 1.0, 1.2),
    # Ten kenjutsu nodes (0.5) push the god-mode sum further; the cap must still hold.
    (
        "tree nodes under cap",
        SIX_PATHS_A + AUX_A + FIST + EYE_A + 10 * 0.05,
        2.0 + AUX_H + EYE_H,
        dig(2.5, 4.0),
        4.0,
        4.0,
        4.5,
    ),
    # Zero mastery: 0.55 scale on every contribution, fist's code multiplier starts at 1.2.
    (
        "eight gates at zero mastery",
        contributed(0.125 * 8, 0.0),
        contributed(2.0, 0.0),
        dig(1.2, contributed(2.0, 0.0)),
        0.55,
        1.10,
        1.464,
    ),
    # Dig cap itself: a hypothetical ×5 fist × (1 + 0.2*4) would be 9, clamped to ×8.
    ("dig cap", 0.0, 4.0, dig(5.0, 4.0), 0.0, 4.0, 8.0),
]

for name, got_attack, got_haste, got_dig, want_attack, want_haste, want_dig in CASES:
    got_attack = round(min(4.0, got_attack), 4)
    got_haste = round(min(4.0, got_haste), 4)
    ok = (
        abs(got_attack - want_attack) < 1e-4
        and abs(got_haste - want_haste) < 1e-4
        and abs(got_dig - want_dig) < 1e-4
    )
    status = "PASS" if ok else "FAIL"
    print(f"{status} | {name}: attack {got_attack}, haste {got_haste}, dig ×{got_dig}")
    if not ok:
        fail(
            f"{name}: expected attack {want_attack}, haste {want_haste}, dig ×{want_dig}"
        )


# ---------- no double counting, single writer ----------
wiring = [
    (SRC / "events/PlayerEvents.java", "ModeHasteRules.apply(player, ninjaData)", None),
    (SRC / "abilities/jutsus/ChakraCloakAbility.java", None, "ATTACK_SPEED"),
    (SRC / "abilities/jutsus/GudodamaFormAbility.java", None, "ATTACK_SPEED"),
    (
        SRC / "events/SkillTreeEvents.java",
        "attackSpeedBonus(INinjaData ninjaData)",
        "ATTACK_SPEED_ID",
    ),
    (SRC / "abilities/jutsus/TailedCloakAbility.java", None, "MobEffects.DIG_SPEED"),
    (SRC / "abilities/jutsus/PerfectCloakAbility.java", None, "MobEffects.DIG_SPEED"),
    (SRC / "events/SixPathsEvents.java", None, "* 10.0f"),
    (
        SRC / "events/ChakraFistEvents.java",
        "ModeHasteRules.totalDig(ninjaData)",
        "ChakraFistAbility.breakSpeedMultiplier",
    ),
    (
        SRC / "entity/ShadowCloneEntity.java",
        ".add(Attributes.ATTACK_SPEED, 4.0d)",
        None,
    ),
    (
        SRC / "util/CloneModes.java",
        "ModeHasteRules.attackSpeedBonus(data)",
        "Attributes.ATTACK_SPEED, 4.0d",
    ),
    (
        SRC / "commands/NarutoDebugCommand.java",
        "EightGatesAbility.close(player, data)",
        "data.setGateCount(0)",
    ),
]

for path, wanted, unwanted in wiring:
    text = read(path)
    if wanted:
        expect(text, wanted, path.name)
    if unwanted:
        reject(text, unwanted, path.name)

# SixPathsEvents must have handed break speed over, not kept a second listener.
six_paths = read(SRC / "events/SixPathsEvents.java")
reject(six_paths, "public static void onBreakSpeed", "SixPathsEvents.java")

# The single modifier must have one fixed uuid, not one per stance.
modifier = re.search(
    r"ATTACK_SPEED_MODIFIER_ID\s*=\s*UUID\.fromString\(\"([0-9a-f-]+)\"\)", rules_text
)
if modifier is None:
    fail("ModeHasteRules.java: ATTACK_SPEED_MODIFIER_ID is not a fixed UUID")
elif len(modifier.group(1)) != 36:
    fail("ModeHasteRules.java: ATTACK_SPEED_MODIFIER_ID is not a full UUID")

# ---------- result ----------
if errors:
    for error in errors:
        print(error)
    print(f"FAILED: {len(errors)} check(s)")
    sys.exit(1)
print(
    "PASS: ModeHasteRules caps 4.0 / 4 / ×8, single ATTACK_SPEED writer, no old bonuses"
)
sys.exit(0)
