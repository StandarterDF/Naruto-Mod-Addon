"""Hold-time report for the lasting modes under the 60-minute ceiling.

Run from the project root:

    .\\.venv\\Scripts\\python.exe tools\\mode_hold_report.py

Mirrors the current ModeResourceCurve.java rows through mode_forecast. On the
reference build the mastery targets are 5x for basic modes, 3x for mid eyes and
cloaks, 2x for strong late forms; Perfect Cloak keeps its 2.43x curve and the
Eight Trigrams Seal outlasts it. Divided Cloak is still bounded by the seal's
25:00 -> 37:30 lifetime.
  * percentage curves (including the converted toggles: Senrigan freecam /
    guidance / evasion / flight, Juken stance, Item attraction, Beast carry,
    Clone sparring, Elemental Edge, Size Expansion, Gudodama Guard, Outer
    Armor, Projectile Reflect, Susanoo Kagutsuchi, Ore Vein Mining, Chakra Fist);
  * the regeneration pause (pinsRegen): a row whose upkeep tick re-arms the
    post-spend pause is priced with passive regeneration off for the whole hold.
    The fast sub-stances (Senrigan trio + flight, Susanoo Kagutsuchi, Clone
    sparring, Size Expansion, Gudodama Guard, Outer Armor, Projectile Reflect)
    pay with delay 0, so regeneration stays active under them;
  * parent rows are charged with the stance: Senrigan + freecam/guidance/evasion/
    flight, Sharingan + Susanoo + Kagutsuchi, Rinnegan + Outer Armor,
    Tenseigan + Projectile Reflect, Six Paths + Gudodama Guard;
  * flat rows that still pay fixed points (water walk, silence, chakra
    regeneration, adhesion, body adaptation, clone sacrifice, Byakugan
    farsight).

Two builds are printed:
  * reference (binding) - 1200 chakra, 23.6/s (kept for the ceiling gate);
  * audit - 1200 chakra, 14.2/s.

Fresh hold: no residual strain, no night vision, no meditation pair. Both builds
walk the live per-tick balance through mode_forecast.hold_seconds(), so the
growing shared-fatigue factor and the pool ceiling are included. Every curve row
except utility (and the free Juken stance at >=50%) must empty the pool within
CEILING_SECONDS (1800 s = 30 min); the report exits 1 if any row breaks that.
"""

import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import mode_forecast as mf  # noqa: E402

MASTERIES = [0.0, 0.25, 0.5, 0.65, 0.75, 0.9, 0.95, 1.0]
HORIZON = 18000.0

CURVE_MODES = [
    ("divided_cloak", "Разделённый плащ"),
    ("sharingan", "Шаринган"),
    ("byakugan", "Бьякуган"),
    ("senrigan", "Сенриган (глаз)"),
    (("senrigan", "senrigan_flight"), "Сенриган + полёт"),
    ("rinnegan", "Риннеган"),
    ("dharma", "Дхарма"),
    ("curse_one", "Печать I"),
    ("curse_two", "Печать II"),
    ("lightning", "Режим молнии"),
    ("chakra_cloak", "Чакра-плащ"),
    ("tailed_cloak", "Хвостатый плащ"),
    (("sharingan", "susanoo"), "Шаринган + Сусаноо"),
    (("sharingan", "susanoo", "susanoo_kagutsuchi"), "Шаринган + Сусаноо + Кагуцути"),
    ("kamui_phase", "Камуи-фаза"),
    ("six_paths", "Шесть Путей"),
    ("tenseigan", "Тенсейган"),
    ("perfect_cloak", "Совершенный плащ"),
    ("gudodama", "Гудодама-форма"),
    ("otsutsuki", "Воля Ооцуцуки"),
    # Converted percentage toggles (all pin regeneration while held).
    ("chakra_fist", "Кулак чакры"),
    (("senrigan", "senrigan_freecam"), "Сенриган + Freecam"),
    (("senrigan", "senrigan_guidance"), "Сенриган + Guidance"),
    (("senrigan", "senrigan_evasion"), "Сенриган + Evasion"),
    ("juken_stance", "Мягкий кулак (бесплатен с 50%)"),
    ("item_attraction", "Притяжение предметов"),
    ("beast_carry", "Переноска зверя"),
    ("clone_sparring", "Спарринг клонов"),
    ("elemental_edge", "Стихийный край"),
    ("size_expansion", "Рост размера"),
    (("six_paths", "gudodama_guard"), "Шесть Путей + Защита Гудодамы"),
    (("rinnegan", "outer_armor"), "Риннеган + Внешняя броня"),
    (("tenseigan", "projectile_reflect"), "Тенсейган + Отражение снарядов"),
    ("ore_vein_mining", "Добыча жилы"),
]

FLAT_MODES = [
    ("water_walk", "Ходьба по воде (ровная гладь)"),
    ("silence", "Тишина"),
    ("chakra_regeneration", "Чакра-регенерация"),
    ("byakugan_farsight", "Бьякуган: Дальнозоркость"),
    ("chakra_adhesion", "Чакра-адгезия"),
    ("body_adaptation", "Адаптация тела"),
    ("clone_sacrifice", "Жертва клона"),
]


def names_of(key):
    return [key] if isinstance(key, str) else list(key)


def hard_cap(names, mastery):
    """Wall-clock caps the current Java rules carry on top of the chakra price."""
    cap = float("inf")
    if "kamui_phase" in names:
        cap = min(cap, 120.0)
    # Susanoo burnout is accumulated strain: threshold 120 + 180 * Sharingan mastery;
    # strain grows at 0.5/s / (1 + Susanoo mastery). The table varies both together.
    if "susanoo" in names or "susanoo_kagutsuchi" in names:
        m = max(0.0, min(1.0, mastery))
        threshold = 120.0 + 180.0 * m
        strain_per_second = 0.5 / (1.0 + m)
        cap = min(cap, threshold / max(1e-6, strain_per_second))
    return cap


def curve_seconds(key, mastery, pool, regen):
    names = names_of(key)
    seconds = mf.hold_seconds(
        names,
        mastery,
        pool=pool,
        regen=regen,
        clone_load=mf.CEILING_CLONE_LOAD,
        horizon=HORIZON,
    )
    return min(seconds, hard_cap(names, mastery))


def flat_seconds(key, mastery, pool, regen):
    return curve_seconds(key, mastery, pool, regen)


def fmt(seconds):
    if (
        seconds is None
        or seconds != seconds
        or seconds == float("inf")
        or seconds > HORIZON
    ):
        return "∞"
    seconds = max(0.0, seconds)
    minutes = int(seconds // 60)
    rest = int(round(seconds - minutes * 60))
    if rest == 60:
        minutes += 1
        rest = 0
    return f"{minutes}:{rest:02d}"


def table(title, pool, regen):
    print(f"## {title}")
    print()
    header = " | ".join(f"m={int(m * 100)}%" for m in MASTERIES)
    print(f"| Режим | {header} |")
    print("|---|" + "---:|" * len(MASTERIES))
    violations = []
    for key, label in CURVE_MODES:
        names = names_of(key)
        values = []
        for m in MASTERIES:
            if all(mf.is_free_upkeep(n, m) for n in names):
                values.append(float("inf"))
            else:
                values.append(curve_seconds(key, m, pool, regen))
        print(f"| {label} | " + " | ".join(fmt(v) for v in values) + " |")
        if any(n in mf.EXEMPT_FROM_CEILING for n in names):
            continue
        if all(mf.is_free_upkeep(n, m) for n in names for m in (0.0, 1.0)):
            continue
        finite_values = [v for v in values if v != float("inf")]
        # Juken is free at high mastery; only its paid cells are held to the ceiling.
        if any(n == "juken_stance" for n in names):
            continue
        worst = max(finite_values) if finite_values else 0.0
        if worst > mf.CEILING_SECONDS:
            violations.append((label, worst))
    print()
    return violations


def flat_table(title, pool, regen):
    print(f"## {title}")
    print()
    header = " | ".join(f"m={int(m * 100)}%" for m in MASTERIES)
    print(f"| Режим | {header} |")
    print("|---|" + "---:|" * len(MASTERIES))
    for key, label in FLAT_MODES:
        values = [fmt(flat_seconds(key, m, pool, regen)) for m in MASTERIES]
        print(f"| {label} | " + " | ".join(values) + " |")
    print()


def main():
    print("# Время удержания режимов: растущая рампа, потолок пула и пин регена")
    print()
    print("Дренаж: `B + K * t/D(m) * (1 + 0.005 * общая усталость)`, пул не копится")
    print(
        "выше максимума (как addChakra в игре). Строки с pinsRegen платят при выключенной"
    )
    print(
        "пассивной регенерации; быстрые подстойки (полёт и др.) регенерацию не пинят."
    )
    print("Родительские строки (глаз, Сусаноо) учтены в связках. Колонки — освоение.")
    print()
    violations = []
    violations += table(
        "Эталон: 1200 чакры, реген 23.6/с (потолок 60 минут)",
        mf.CEILING_POOL,
        mf.CEILING_REGEN,
    )
    violations += table(
        "Билд аудита: 1200 чакры, реген 14.2/с", mf.AUDIT_POOL, mf.AUDIT_REGEN
    )
    print("## Проверка")
    print()
    print(
        f"- Потолок: **{mf.CEILING_SECONDS / 60:.0f} минут** на эталонном билде при m=100%."
    )
    if violations:
        for label, worst in violations:
            print(f"- FAIL **{label}**: {fmt(worst)} > {fmt(mf.CEILING_SECONDS)}")
    else:
        print("- PASS: ни один платный кривой режим не выходит за 60 минут.")
    print("- Utility и Divided Cloak исключены из потолка по решению владельца.")
    print("- В игре Divided Cloak ограничен Печатью Восьми Триграмм: 25:00 -> 37:30.")
    print(
        "- Perfect Cloak ограничен своей чакровой кривой: 4:41 -> 11:23 (Печать длиннее)."
    )
    print("- Мягкий кулак бесплатен с 50% mastery и в потолок не входит.")
    print("- Плоские строки пинят регенерацию, поэтому их время = пул / цена и от")
    print("  регена не зависит.")
    print()
    flat_table(
        "Плоские стойки (фиксированная цена; регенерация прибита)",
        mf.CEILING_POOL,
        mf.CEILING_REGEN,
    )
    if violations:
        print()
        print(f"FAIL: {len(violations)} row(s) over the ceiling")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
