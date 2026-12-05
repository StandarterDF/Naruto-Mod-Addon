# 07 — Прочие режимы и трансформации

Подробный разбор режимов, не вынесенных в отдельные тематические файлы. Источник истины — код.
Каталог и классификация — `notes/modes/README.md`. Подробные разборы по темам:
[01](01-gates-and-body.md), [02](02-cloaks-and-tailed-beasts.md), [03](03-sage-and-six-paths.md),
[04](04-sharingan-and-rinnegan.md), [05](05-byakugan-dharma-tenseigan.md),
[06](06-senrigan-and-space.md).

Типы (не смешивать):
- **toggle** — устойчивая стойка, пункт меню, платит апкип.
- **флаг** — состояние в `NinjaData`, не toggle-пункт (Сага, Врата-счётчик, Хенге).
- **channel** — держится, пока платится/держится клавиша.
- **instant** — мгновенный каст, даже если меняет состояние на время.

## 1. Врата и тело

### `narutoaddon:eight_gates` (Врата) — `EightGatesAbility.java` — флаг-счётчик

- **Тип:** channel (hold), управляется счётчиком `INinjaData#getGateCount()`.
- **Вход:** комбо `2323` (tap открывает следующие врата, hold ≥10 тиков запечатывает).
- **Лимит врат:** `ProgressionRules.maxGates` = `min(masteryCap, trainingCap, bossCap)` при жёсткой
  прогрессии; `masteryCap = clamp(1 + round(mastery·7), 1, 8)`. Без hard-прогрессии — только
  `masteryCap`, для legacy — `min(masteryCap, legacyGateCap)`.
- **Апкип:** не чакра, а HP — экспоненциальная кривая `currentDamagePerSecond` начисляется
  **каждый тик**; дробный остаток копится в `gateBacklashCarry` до целого HP. Броня, сопротивление,
  поглощение, щит и creative backlash не поглощают. При `GATE_SAFETY_HP = 1` врата закрываются
  сами (смерти от backlash нет); лечение 1–8 разрешено, запрет остался только у `CRITICAL_EXHAUSTION`.
  8-е врата на m=1 доходят до 1 HP за **180 с** (`tools/gate_forecast.py --check`).
- **Эффекты:** Speed (амп. `gates-1`, без капа), Jump (`min(gates-1,3)`), Resistance (`min(3,gates-1)`),
  ATTACK_DAMAGE `2..32 * (0.55+0.45*mastery)`; на 6–8 вратах `extraDamageFactor` 0.5/0.4/0.25.
- **Дополнительно:** стамина +2/20 тиков, пыль каждые 40 тиков (с 3-х), звук на 7+,
  ударная волна при приземлении с 5 врат (`landingShockwave`).
- **Закрытие:** `EightGatesAbility#close`.
- **Освоение:** кредит `MASTERY_CREDIT_PER_TICK` только пока тело движется/бьёт (`inUse`).

### `narutoaddon:body_adaptation` — `BodyAdaptationAbility.java` — toggle

- **Вход:** `312`.
- **Эффект:** тело адаптируется к среде (вода/воздух); колючие ягоды не наносят урон
  (`BodyAdaptationEvents`, источник `sweet_berry_bush`), хотя куст всё ещё замедляет.
- **Апкип:** по действию (см. `handleCost`).

### `narutoaddon:size_expansion` — `SizeExpansionAbility.java` — toggle

- **Вход:** `3131`.
- **Апкип:** 0.35 чакры/тик.
- **Эффект:** частичное увеличение размера тела (reach +2, скорость −35%).

### `narutoaddon:size_shift` — `SizeShiftAbility.java` — channel

- **Вход:** `3321` (click).
- **Апкип:** 0.15/тик при удержании; сброс (tap) бесплатно.
- **Эффект:** изменение размера тела 0.5–5× колесом мыши.

### `narutoaddon:henge` — `HengeJutsuAbility.java` — instant

- **Вход:** `212`.
- **Длительность:** `20*60` тиков × `Mastery.durationFactor`.
- **Эффект:** облик существа; флаг `isHenged` на время. Не режим тела.

### `narutoaddon:susanoo` / `narutoaddon:susanoo_kagutsuchi` — toggle (retoggle)

- **Вход:** `3321` (click) — Сусаноо; retoggle при поднятых рёбрах — Кагуцути.
- **Апкип:** кривая `ModeResourceCurve` `susanoo` (0.18 % / 0.008 %, tau 120 с; открытие 60)
  вместо 0.6/тик; Кагуцути остаётся плоской ценой 0.4/тик (открытие 25).
- **Эффект:** рёбра бога; второй этап — чёрное пламя.
- **Зависимость:** Шаринган.

## 2. Плащи и хвостатый зверь

### Плащи (`ModeBus`, §1 каталога)

У всех плащей и печатей удержание оплачивается растущей кривой `ModeResourceCurve`
(`drain(t) = B + K·(strain + t/(1+m))` в % максимума чакры/с); плоские значения ниже — только
разовая плата открытия:

| Режим | Открытие | Кривая (база % / рампа %, tau с) | Было |
|---|---:|---|---|
| `chakra_cloak` (`2121`) | 25 | 0.15 / 0.006, 90 | 0.5/тик |
| `tailed_cloak` (`3231`) | 40 | 0.20 / 0.008, 120 | 0.6/тик |
| `divided_cloak` (`2131`) | 20 | 0.02 / 0.0004, 30 | 0.2/тик |
| `perfect_cloak` (`2133`) | 80 | 0.28 / 0.028, 180 | 1.0/тик + 1 сосуд/5 с |
| `curse_seal_one` (`3223`) | 30 + 4 HP | 0.08 / 0.003, 60 | 0.25/тик |
| `curse_seal_two` (retoggle) | требует I | 0.10 / 0.004, 90 | 0.5/тик |

Эффекты плащей прежние: +8/+16 брони, +4 урона, Speed/Resist/Regen; Perfect требует сосуд ≥40,
Divided — сосуд >0; чужие режимы закрываются по ModeBus/`CloakEntry`.

### `narutoaddon:tailed_ball` — `TailedBallAbility.java` — channel

- **Вход:** `3213`.
- **Апкип:** 0.5/тик (открытие 80).
- **Эффект:** шар хвостатого зверя.

### `narutoaddon:seal_vessel` — `SealVesselAbility.java` — instant (ритуал)

- **Вход:** `2122`.
- **Цена:** 190 чакры (до освоения).
- **Эффект:** печать-сосуд; целостность — ресурс, не режим.

### `narutoaddon:seal_break` — `SealBreakAbility.java` — instant

- **Вход:** `2132`.
- **Эффект:** разрыв печати, свип каждые 20 тиков, дружественный огонь.

### `narutoaddon:beast_carry` — `BeastCarryAbility.java` — toggle

- **Вход:** `23112`.
- **Апкип:** 0.15/тик × (1 + вес).
- **Эффект:** переноска существа в руках.

### Допустимые пересечения

- Плащи взаимно исключают друг друга, кроме пар.
- Врата не в `ModeBus`, могут гореть с плащом.
- Сага может гореть с чакра/хвостатым плащом (`leavesRoomFor`).

## 3. Мудрец и Шесть Путей

### `narutoaddon:sage_mode` — `SageModeAbility.java` — флаг `isSageMode`

- **Вход:** `2332`.
- **Цена входа:** ≥50 (или 35) сенина; расход — кривая `ModeResourceCurve` `sage`
  (база `0.40 %` сенина/с × (12−11m) на старте, рампа `0.010 %`/с, tau 120 с) вместо плоских
  `0.02..0.24`/тик. Полный пул 100 при m=1 и регене 0 → ≈135.4 с по `mode_forecast.py --check`.
- **Эффект:** режим Мудреца, скидка 20% на чакру, бафы, очищение, восприятие.
- **Замечание:** флаг не пишется в `serializeNBT` (только `serializeSyncNBT`).

### `narutoaddon:senjutsu_charging` — `SenjutsuChargingAbility.java` — channel

- **Вход:** `131`.
- **Эффект:** сбор природной энергии 0.10..0.35/тик.

### `narutoaddon:six_paths_mode` — `SixPathsModeAbility.java` — toggle (major)

- **Вход:** `3312`.
- **Требования:** активный Риннеган или Тенсейган, 100 сенина (75 при открытом Мудреце), кулдаун. Режим включается сразу после проверки и живёт на upkeep; `UNTIL_TAG` 1200 тиков — окно esoteric arts.
- **Апкип:** кривая `ModeResourceCurve` `six_paths` (0.28 % / 0.0555 %, tau 180 с; с Мудрецом
  `six_paths_sage_extra` 0.02 % / 0.008 %) вместо 1.0/тик; при открытии −100 сенина (−75 при открытом Мудреце), +100 чакры,
  орбы 0→до 8. P2: Resistance II всегда, технический урон ×0.7, форма Гудодамы ×0.85 (порог
  `DR_FLOOR = 0.35` до брони), реген 0.625 HP/с, тело +5..+10, `ModePower` +0.20.
- **Закрытие:** по апкипу или вручную.

### Допустимые пересечения

- Сага + Шесть Путей допустимо по коду (Сага не major).
- Шесть Путей требуют открытый Риннеган **или** Тенсейган; закрытие выбранного глаза завершает режим.
- Шесть Путей + плащи: текущий код закрывает плащи (нет в `PREREQUISITES`).
- Сага + чакра/хвостатый плащ допустимо (`leavesRoomFor`).

## 4. Шаринган и Риннеган

### `narutoaddon:sharingan` — `SharinganAbility.java` — toggle (глаз)

- **Вход:** `122`.
- **Апкип:** кривая `ModeResourceCurve` 0.10 % / 0.00328 %, tau 60 с (было 0.35/тик).
- **Эффект:** предвидение, напряжение, Мангекё-техники.

### `narutoaddon:rinnegan` — `RinneganAbility.java` — toggle (глаз)

- **Вход:** `321`.
- **Апкип:** кривая `ModeResourceCurve` 0.12 % / 0.004 %, tau 90 с (было 0.5/тик).
- **Эффект:** притяжение/отталкивание, чёрные стержни, внешний путь.

### Связанные toggle-состояния (требуют открытый глаз)

- `narutoaddon:susanoo` (`3321` click, кривая 0.18 % / 0.008 %, tau 120 с) и
  `narutoaddon:susanoo_kagutsuchi` (retoggle, 0.4/тик — плоская цена, строки в кривой нет).
- `narutoaddon:kamui_phasing` (`1131`, кривая 0.25 % / 0.016 %, tau 120 с) — фазирование,
  **major**, макс. фаза 120 с + 1 с материализации.
- `narutoaddon:outer_armor` (`3121` click, 0.4/тик) — внешняя броня.
- `narutoaddon:projectile_reflect` (`3121` click, 0.4/тик) — отражение снарядов.
- `narutoaddon:otsutsuki_will` (`3321` click, кривая 0.015 % / 0.008 %, tau 180 с) — воля Оцуцуки.

### Допустимые пересечения

- Один глаз за раз.
- Глаз + любой major-режим тела допустим.

## 5. Бьякуган, Дхарма и Тенсейган

### `narutoaddon:byakugan` — `ByakuganAbility.java` — toggle (глаз)

- **Вход:** `313`.
- **Апкип:** кривая `ModeResourceCurve` 0.08 % / 0.00260 %, tau 60 с (было 0.4→0.1/тик).
- **Эффект:** рентген, Мягкий кулак.

### `narutoaddon:dharma_eye` — `DharmaEyeAbility.java` — toggle (глаз)

- **Вход:** `322`.
- **Апкип:** кривая `ModeResourceCurve` 0.10 % / 0.004 %, tau 90 с (было 0.4/тик).
- **Эффект:** Дхарма-глаз, пространство/размер.

### `narutoaddon:tenseigan` — `TenseiganAbility.java` — toggle (глаз)

- **Вход:** `331`.
- **Апкип:** кривая `ModeResourceCurve` 0.28 % / 0.0555 %, tau 180 с (было 0.8/тик).
- **Эффект:** Тенсейган, полёт, гравитация; Strength II, входящий ×0.75, 9 сфер с регеном 1/75 т,
  Orb Shot `(15+20m)×power` и радиус `(3.5+2.5m)(1+0.15(power−1))`.

### Связанные toggle-состояния

- `narutoaddon:juken_stance` (`3112` click, 0.03/тик) — стойка мягкого кулака.
- `narutoaddon:projectile_reflect` (`3121` click, 0.4/тик) — отражение снарядов.

### Допустимые пересечения

- Один глаз за раз.
- Глаз + major-режим тела допустим.

## 6. Сенриган и пространство

### `narutoaddon:senrigan` — `SenriganAbility.java` — toggle (глаз)

- **Вход:** `323`.
- **Апкип:** кривая `ModeResourceCurve` 0.08 % / 0.00260 %, tau 60 с (было 0.3/тик).
- **Эффект:** пространственное зрение; включает семейство toggle-состояний:
  - `narutoaddon:senrigan_deathmark` (`3112` shift, 0) — метка смерти.
  - `narutoaddon:senrigan_evasion` (`3121` click, 0.5/тик + 5/удар) — уклонение.
  - `narutoaddon:senrigan_world` (`3121` shift) — меню власти над миром.
  - `narutoaddon:senrigan_flight` (`3321` click, 0.3/тик) — левитация.
  - `narutoaddon:senrigan_freecam` (`3113` shift, 2.0/тик) — свободная камера; **тело уязвимо**,
    неуязвимость убрана (P2), major-режимы при включении закрываются.
  - `narutoaddon:senrigan_guidance` (`3321` shift, 0.4/тик) — наведение атак.

### Пространственные трансформации

- `narutoaddon:kamui_phasing` (`1131`, кривая 0.25 % / 0.016 %, tau 120 с) — фазирование, major,
  макс. фаза 120 с (не КД).
- `narutoaddon:dimension_step` (`3121` shift, instant) - портал.
- `narutoaddon:dimension_banish` (`3113` shift, instant) — изгнание.
- `narutoaddon:space_drill` (`3112` hold, channel) — бур.
- `narutoaddon:size_shift` (`3321` click, channel) — размер.
- `narutoaddon:size_expansion` (`3131`, toggle) — увеличение.

### Допустимые пересечения

- Сенриган-toggle'ы требуют открытый Сенриган и могут гореть с major-режимом тела.
- Камуи-фаза — major-режим: не стакается с плащами/печатями/Шестью Путями, макс. 120 с непрерывно.

## 7. Итог по пересечениям

- **ModeBus** (`abilities/ModeBus.java`): один major-режим тела за раз, кроме пар-предпосылок.
- **Глаза**: один за раз, но горят поверх любого body-mode.
- **Сага**: не major, может гореть с чакра/хвостатым плащом; Шесть Путей требуют открытый Риннеган или Тенсейган.
- **Врата**: не в `ModeBus`, могут гореть с плащом; урон по HP не сочится.
- **Сенриган-toggle'ы**: требуют открытый Сенриган; поверх body-mode.
- **Каналы/временные**: могут пересекаться с режимами, если не запрещено в коде.
- Проверка «включено ли» — только `ToggleState.isActive`, не прямой `contains`.
