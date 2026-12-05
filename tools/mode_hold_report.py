"""Hold-time report for the lasting modes under the 30-minute ceiling.

Run from the project root:

    .\\.venv\\Scripts\\python.exe tools\\mode_hold_report.py

Two builds are printed:
  * reference (binding) - 1200 chakra, 23.6/s: chakra_regen III on all four armour
    pieces (12/s), the Mist headband (+0.7/s), the Akatsuki cloak (+0.5/s), the
    config passive trickle (1.0/s), the full tree (+6.35/s) and the stat scrolls
    (+3.0/s). 19 combat clones, every summoning technique at full mastery, so each
    copy weighs 0.0075 and the saturated load is +10.14% ramp;
  * audit - the older armour-only build, 1200 chakra and 14.2/s.

Fresh hold: no residual strain, no night vision, no meditation pair.

Both builds walk the live per-tick balance through mode_forecast.hold_seconds(),
so the growing shared-fatigue factor is included. Every curve row except the
utility fallback must empty the pool within CEILING_SECONDS (1800 s = 30 min);
the report exits 1 if any row breaks that, which is what makes it usable as a
gate next to tools/check_mode_ceiling.py.
"""

import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import mode_forecast as mf  # noqa: E402

MASTERIES = [0.0, 0.25, 0.5, 0.65, 0.75, 0.9, 0.95, 1.0]
HORIZON = 3600.0

CURVE_MODES = [
    ("utility", "Utility / divided cloak"),
    ("sharingan", "Шаринган"),
    ("byakugan", "Бьякуган"),
    ("senrigan", "Сенриган"),
    ("rinnegan", "Риннеган"),
    ("dharma", "Дхарма"),
    ("curse_one", "Печать I"),
    ("curse_two", "Печать II"),
    ("lightning", "Режим молнии"),
    ("chakra_cloak", "Чакра-плащ"),
    ("tailed_cloak", "Хвостатый плащ"),
    ("susanoo", "Сусаноо"),
    ("kamui_phase", "Камуи-фаза"),
    ("six_paths", "Шесть Путей"),
    ("tenseigan", "Тенсейган"),
    ("perfect_cloak", "Совершенный плащ"),
    ("gudodama", "Гудодама-форма"),
    ("otsutsuki", "Воля Ооцуцуки"),
]

FLAT_MODES = [
    ("chakra_fist", "Кулак чакры"),
    ("water_walk", "Ходьба по воде (ровная гладь)"),
    ("senrigan_freecam", "Сенриган: Freecam"),
    ("senrigan_guidance", "Сенриган: Guidance"),
    ("senrigan_evasion", "Сенриган: Evasion"),
    ("senrigan_flight", "Сенриган: полёт"),
    ("silence", "Тишина"),
    ("juken_stance", "Мягкий кулак"),
    ("chakra_regeneration", "Чакра-регенерация"),
    ("item_attraction", "Притяжение предметов"),
    ("beast_carry", "Переноска зверя"),
    ("clone_sacrifice", "Жертва клона"),
    ("clone_sparring", "Спарринг клонов"),
    ("chakra_adhesion", "Чакра-адгезия"),
    ("body_adaptation", "Адаптация тела"),
    ("elemental_edge", "Стихийный край"),
    ("size_expansion", "Рост размера"),
    ("gudodama_guard", "Защита Гудодамы"),
    ("outer_armor", "Внешняя броня"),
    ("projectile_reflect", "Отражение снарядов"),
    ("susanoo_kagutsuchi", "Сусаноо: Кагуцути"),
    ("ore_vein_mining", "Добыча жилы"),
]


def hard_cap(name, mastery):
    """Wall-clock caps a mode carries on top of its chakra price."""
    if name == "kamui_phase":
        return 120.0
    if name in ("susanoo", "susanoo_kagutsuchi"):
        # The Sharingan burns out after HOLD_TICKS * (1 + 9*mastery), and a 90% eye holds
        # the ribs for as long as it can pay. Mastery is used as a proxy for the eye here.
        return float("inf") if mastery >= 0.9 else 30.0 * (1.0 + 9.0 * mastery)
    return float("inf")


def curve_seconds(name, mastery, pool, regen):
    seconds = mf.hold_seconds(
        name,
        mastery,
        pool=pool,
        regen=regen,
        clone_load=mf.CEILING_CLONE_LOAD,
        horizon=HORIZON,
    )
    return min(seconds, hard_cap(name, mastery))


def flat_seconds(name, mastery, pool, regen):
    rate = mf.FLAT_RATES[name] * (1.0 - 0.4 * mastery)
    net = rate - regen
    if net <= 0.0:
        return float("inf")
    return pool / net


def fmt(seconds):
    if seconds is None or seconds == float("inf") or seconds > HORIZON:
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
    for name, label in CURVE_MODES:
        values = [curve_seconds(name, m, pool, regen) for m in MASTERIES]
        cells = " | ".join(fmt(v) for v in values)
        print(f"| {label} | {cells} |")
        if name in mf.EXEMPT_FROM_CEILING:
            continue
        worst = max(values)
        if worst > mf.CEILING_SECONDS:
            violations.append((label, worst))
    print()
    return violations


def main():
    print("# Время удержания режимов: рампа без клампа, потолок 30 минут")
    print()
    print(
        "Дренаж растёт как `B + K * t/(1+m) * (1 + 0.005 * общая усталость)`, без верхнего"
    )
    print(
        "предела и без through-the-pool клампа: `K * t` перекрывает любой конечный реген,"
    )
    print(
        "поэтому у каждой строки конечное время удержания. Колонки — освоение режима."
    )
    print()
    violations = []
    violations += table(
        "Эталон (максимальный пассивный реген 23.6/с)",
        mf.CEILING_POOL,
        mf.CEILING_REGEN,
    )
    violations += table(
        "Билд аудита (броня + пассив 14.2/с)", mf.AUDIT_POOL, mf.AUDIT_REGEN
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
        print("- PASS: ни один кривой режим (кроме utility) не выходит за 30 минут.")
    print(
        "- Utility / разделённый плащ по решению владельца оставлен долгим и в потолок не входит."
    )
    print(
        "- Плоские стойки платят постоянную цену и в потолок не входят: при регене выше их"
    )
    print("  ставки они не кончаются.")
    print()
    print("## Плоские стойки на эталонном билде (23.6/с)")
    print()
    header = " | ".join(f"m={int(m * 100)}%" for m in MASTERIES)
    print(f"| Режим | {header} |")
    print("|---|" + "---:|" * len(MASTERIES))
    for name, label in FLAT_MODES:
        values = [
            flat_seconds(name, m, mf.CEILING_POOL, mf.CEILING_REGEN) for m in MASTERIES
        ]
        print(f"| {label} | " + " | ".join(fmt(v) for v in values) + " |")
    print()
    print(
        "Сусаноо дополнительно ограничен выгоранием глаза: 30 с × (1 + 9·m), с m≥90% — без"
    )
    print("лимита. Камуи-фаза закрывается сама через 2 минуты.")
    if violations:
        print()
        print(f"FAIL: {len(violations)} row(s) over the ceiling")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
