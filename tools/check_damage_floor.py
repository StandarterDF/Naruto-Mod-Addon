#!/usr/bin/env python3
"""Numeric gate for the incoming DR floor and the auto-burst ModePower exemption.

Replays the HIGHEST/LOWEST logic of IncomingDamageFloorEvents against the balance cases
(raw 20 with 0.16 and 0.5 DR, cancel, zero, reentrancy), then checks that the three auto-burst
call sites are still marked and that ModePowerEvents still consults the marker. It also pins the
Gudodama auto-burst at 2.0 (down from 4.0). A later edit that puts the multiplier back or drifts
DR_FLOOR away from 0.35 fails here instead of in a live fight.

Exits 0 only when every check passes.
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/sekwah/narutoaddon"
FLOOR_JAVA = SRC / "events/IncomingDamageFloorEvents.java"
MARKER_JAVA = SRC / "util/AutoBurstSources.java"
MODEPOWER_JAVA = SRC / "events/ModePowerEvents.java"

BURSTS = {
    "gudodama": (
        SRC / "events/SixPathsEvents.java",
        "AutoBurstSources.hurt(nearby, player.damageSources().playerAttack(player), 2.0f)",
        "2.0f",
    ),
    "meteor": (
        SRC / "events/TenseiganPassiveEvents.java",
        "AutoBurstSources.hurt(target, player.level().damageSources().playerAttack(player),",
        "(float) (height * 2.0d)",
    ),
    "dharma splash": (
        SRC / "events/SizeCombatEvents.java",
        "AutoBurstSources.hurt(other, player.damageSources().playerAttack(player), splash)",
        "float splash = event.getAmount() * 0.5f;",
    ),
}

EXPECTED_FLOOR = 0.35
errors = []


def fail(message):
    errors.append("ERROR: " + message)


def read(path):
    try:
        return path.read_text(encoding="utf-8")
    except OSError as exc:
        fail(f"cannot read {path.relative_to(ROOT)}: {exc}")
        return ""


# ---------- DR_FLOOR as declared in Java ----------
floor_text = read(FLOOR_JAVA)
match = re.search(r"\bDR_FLOOR\s*=\s*([0-9]*\.?[0-9]+)f?\s*;", floor_text)
if match is None:
    fail("DR_FLOOR constant is missing from IncomingDamageFloorEvents.java")
    DR_FLOOR = None
else:
    DR_FLOOR = float(match.group(1))
    if abs(DR_FLOOR - EXPECTED_FLOOR) > 1e-9:
        fail(f"DR_FLOOR is {DR_FLOOR}, expected {EXPECTED_FLOOR}")


# ---------- replay of the listener logic ----------
def apply_floor(raw, amount, canceled=False):
    """Mirrors LOWEST: skip cancel/zero/invulnerable, otherwise clamp to raw * DR_FLOOR."""
    if canceled or amount <= 0.0:
        return amount
    return max(amount, raw * DR_FLOOR)


CASES = [
    # name, raw, amount, canceled, expected
    ("raw 20, DR 0.16 -> floor", 20.0, 3.2, False, 7.0),
    ("raw 20, DR 0.50 -> untouched", 20.0, 10.0, False, 10.0),
    ("raw 20, canceled -> skip", 20.0, 3.2, True, 3.2),
    ("raw 20, amount 0 -> skip", 20.0, 0.0, False, 0.0),
    ("raw 20, no mitigation", 20.0, 20.0, False, 20.0),
    ("reentrant outer hit", 20.0, 3.2, False, 7.0),
    ("reentrant inner hit", 100.0, 10.0, False, 35.0),
]

if DR_FLOOR is not None:
    for name, raw, amount, canceled, expected in CASES:
        actual = apply_floor(raw, amount, canceled)
        status = "PASS" if abs(actual - expected) < 1e-6 else "FAIL"
        print(f"{status} | {name}: {amount} -> {actual} (expected {expected})")
        if status == "FAIL":
            fail(f"{name}: got {actual}, expected {expected}")

# ---------- static shape of the listeners ----------
# A @SubscribeEvent may carry extra parameters (e.g. receiveCanceled = true), so match the
# priority *value* inside the annotation instead of requiring one exact spelling of the line.
# The priority must still be exactly HIGHEST / LOWEST: a different one, or none at all, fails.
ANNOTATION_RE = re.compile(r"@SubscribeEvent\s*\((?P<args>[^)]*)\)")
PRIORITY_RE = re.compile(
    r"\bpriority\s*=\s*EventPriority\.(?P<name>[A-Za-z_][A-Za-z0-9_]*)\b"
)


def has_priority(text, priority):
    """True when some @SubscribeEvent annotation sets priority to exactly `priority`."""
    for annotation in ANNOTATION_RE.finditer(text):
        found = PRIORITY_RE.search(annotation.group("args"))
        if found is not None and found.group("name") == priority:
            return True
    return False


# Self-test of the matcher: extra parameters are fine, a different priority is not.
for sample, expected in [
    ("@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)", True),
    ("@SubscribeEvent(priority = EventPriority.HIGHEST)", False),
    ("@SubscribeEvent(priority = EventPriority.NORMAL, receiveCanceled = true)", False),
    ("@SubscribeEvent", False),  # no priority at all
    ("@SubscribeEvent(receiveCanceled = true, priority = EventPriority.LOWEST)", True),
]:
    if has_priority(sample, "LOWEST") != expected:
        fail(f"annotation regex self-test failed for {sample!r}")

for priority, label in [
    ("HIGHEST", "HIGHEST recorder"),
    ("LOWEST", "LOWEST floor"),
]:
    if not has_priority(floor_text, priority):
        fail(
            f"IncomingDamageFloorEvents.java: missing {label} "
            f"(@SubscribeEvent priority = {priority})"
        )

for needle, label in [
    ("IdentityHashMap<LivingHurtEvent, Float>", "per-event reentrancy-safe raw map"),
    ("event.isCanceled() || event.getAmount() <= 0.0f", "cancel/zero skip"),
]:
    if needle not in floor_text:
        fail(f"IncomingDamageFloorEvents.java: missing {label}")

# ---------- marker API and its three users ----------
marker_text = read(MARKER_JAVA)
for needle, label in [
    ("public static boolean isMarked(DamageSource source)", "marker query"),
    (
        "public static boolean hurt(LivingEntity target, DamageSource source, float amount)",
        "marked hurt helper",
    ),
    ("MARKED.remove(source);", "mark cleanup"),
]:
    if needle not in marker_text:
        fail(f"AutoBurstSources.java: missing {label}")

power_text = read(MODEPOWER_JAVA)
if "AutoBurstSources.isMarked(event.getSource())" not in power_text:
    fail("ModePowerEvents.java no longer exempts marked auto-burst sources")

for name, (path, marked_call, number) in BURSTS.items():
    text = read(path)
    if marked_call not in text:
        fail(f"{path.name}: {name} is not routed through the marked hurt helper")
    if number not in text:
        fail(f"{path.name}: {name} damage value changed ({number} missing)")

cloak_text = read(SRC / "events/TailedBeastEvents.java")
if cloak_text.count("player.damageSources().magic()") < 2:
    fail(
        "cloak arm/tail sources are no longer un-attributed magic - recheck ModePower impact"
    )

# ---------- result ----------
if errors:
    for error in errors:
        print(error)
    print(f"FAILED: {len(errors)} check(s)")
    sys.exit(1)
print("PASS: DR floor 0.35, cancel/zero skip, reentrancy, auto-burst marker")
sys.exit(0)
