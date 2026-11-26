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
- **Лимит врат:** `1 + round(mastery*7)` → 1..8.
- **Апкип:** не чакра, а HP — `backlash` снимает целые очки здоровья каждые 20 тиков
  (`DRAIN_INTERVAL`, `drainPerSecond`), остаток в `gateBacklashCarry`. Броня, сопротивление,
  поглощение и creative не спасают.
- **Эффекты:** Speed (амп. `gates-1`, без капа), Jump (`min(gates-1,3)`), Resistance (`min(3,gates-1)`),
  ATTACK_DAMAGE `2..32 * (0.55+0.45*mastery)`; на 6–8 вратах `extraDamageFactor` 0.5/0.4/0.25.
- **Дополнительно:** стамина +2/20 тиков, пыль каждые 40 тиков (с 3-х), звук на 7+,
  ударная волна при приземлении с 5 врат (`landingShockwave`).
- **Закрытие:** `EightGatesAbility#close`.
- **Освоение:** кредит `MASTERY_CREDIT_PER_TICK` только пока тело движется/бьёт (`inUse`).

### `narutoaddon:body_adaptation` — `BodyAdaptationAbility.java` — toggle

- **Вход:** `312`.
- **Эффект:** тело адаптируется к среде (вода/воздух).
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
- **Апкип:** 0.6/тик (Сусаноо, открытие 60), 0.4/тик (Кагуцути, открытие 25).
- **Эффект:** рёбра бога; второй этап — чёрное пламя.
- **Зависимость:** Шаринган.

## 2. Плащи и хвостатый зверь

### Плащи (`ModeBus`, §1 каталога)

- `narutoaddon:chakra_cloak` (`2121`, 0.5/тик, открытие 25): броня +8, урон +4, эффекты.
- `narutoaddon:tailed_cloak` (`3231`, 0.6/тик, открытие 40): утолщённый плащ, сметает близких;
  держит чакра-плащ.
- `narutoaddon:divided_cloak` (`2131`, 0.2/тик, открытие 20) и `narutoaddon:perfect_cloak`
  (`2133`, 1.0/тик, открытие 80): пара, держат друг друга.
- `narutoaddon:curse_seal_one` (`3223`, 0.25/тик, открытие 30) и `narutoaddon:curse_seal_two`
  (retoggle, 0.5/тик): второй — перерождение тела, держит первый.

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
- **Цена входа:** ≥50 (или 35) сенина; расход `0.02..0.24` сенина/тик.
- **Эффект:** режим Мудреца, скидка 20% на чакру, бафы, очищение, восприятие.
- **Замечание:** флаг не пишется в `serializeNBT` (только `serializeSyncNBT`).

### `narutoaddon:senjutsu_charging` — `SenjutsuChargingAbility.java` — channel

- **Вход:** `131`.
- **Эффект:** сбор природной энергии 0.10..0.35/тик.

### `narutoaddon:six_paths_mode` — `SixPathsModeAbility.java` — toggle (major)

- **Вход:** `3312`.
- **Требования:** активный Риннеган, 100 сенина, кулдаун. Режим включается сразу после проверки и живёт на upkeep; `UNTIL_TAG` 1200 тиков — окно esoteric arts.
- **Апкип:** 1.0 чакры/тик; при открытии −100 сенина, +100 чакры, орбы 0→до 8.
- **Закрытие:** по апкипу или вручную.

### Допустимые пересечения

- Сага + Шесть Путей допустимо по коду (Сага не major).
- Шесть Путей требует Риннеган.
- Шесть Путей + плащи: текущий код закрывает плащи (нет в `PREREQUISITES`).
- Сага + чакра/хвостатый плащ допустимо (`leavesRoomFor`).

## 4. Шаринган и Риннеган

### `narutoaddon:sharingan` — `SharinganAbility.java` — toggle (глаз)

- **Вход:** `122`.
- **Апкип:** 0.35/тик.
- **Эффект:** предвидение, напряжение, Мангекё-техники.

### `narutoaddon:rinnegan` — `RinneganAbility.java` — toggle (глаз)

- **Вход:** `321`.
- **Апкип:** 0.5/тик.
- **Эффект:** притяжение/отталкивание, чёрные стержни, внешний путь.

### Связанные toggle-состояния (требуют открытый глаз)

- `narutoaddon:susanoo` (`3321` click, 0.6/тик) и `narutoaddon:susanoo_kagutsuchi`
  (retoggle, 0.4/тик).
- `narutoaddon:kamui_phasing` (`1131`, 0.75/тик) — фазирование.
- `narutoaddon:outer_armor` (`3121` click, 0.4/тик) — внешняя броня.
- `narutoaddon:projectile_reflect` (`3121` click, 0.4/тик) — отражение снарядов.
- `narutoaddon:otsutsuki_will` (`3321` click, 1.0/тик) — воля Оцуцуки.

### Допустимые пересечения

- Один глаз за раз.
- Глаз + любой major-режим тела допустим.

## 5. Бьякуган, Дхарма и Тенсейган

### `narutoaddon:byakugan` — `ByakuganAbility.java` — toggle (глаз)

- **Вход:** `313`.
- **Апкип:** 0.4 → 0.1/тик.
- **Эффект:** рентген, Мягкий кулак.

### `narutoaddon:dharma_eye` — `DharmaEyeAbility.java` — toggle (глаз)

- **Вход:** `322`.
- **Апкип:** 0.4/тик.
- **Эффект:** Дхарма-глаз, пространство/размер.

### `narutoaddon:tenseigan` — `TenseiganAbility.java` — toggle (глаз)

- **Вход:** `331`.
- **Апкип:** 0.8/тик.
- **Эффект:** Тенсейган, полёт, гравитация.

### Связанные toggle-состояния

- `narutoaddon:juken_stance` (`3112` click, 0.03/тик) — стойка мягкого кулака.
- `narutoaddon:projectile_reflect` (`3121` click, 0.4/тик) — отражение снарядов.

### Допустимые пересечения

- Один глаз за раз.
- Глаз + major-режим тела допустим.

## 6. Сенриган и пространство

### `narutoaddon:senrigan` — `SenriganAbility.java` — toggle (глаз)

- **Вход:** `323`.
- **Апкип:** 0.3/тик.
- **Эффект:** пространственное зрение; включает семейство toggle-состояний:
  - `narutoaddon:senrigan_deathmark` (`3112` shift, 0) — метка смерти.
  - `narutoaddon:senrigan_evasion` (`3121` click, 0.5/тик + 5/удар) — уклонение.
  - `narutoaddon:senrigan_flight` (`3121` shift, 0.3/тик) — левитация.
  - `narutoaddon:senrigan_freecam` (`3113` shift, 2.0/тик) — свободная камера.
  - `narutoaddon:senrigan_guidance` (`3321` shift, 0.4/тик) — наведение атак.

### Пространственные трансформации

- `narutoaddon:kamui_phasing` (`1131`, 0.75/тик) — фазирование.
- `narutoaddon:dimension_step` (`3121` shift, instant) - портал.
- `narutoaddon:dimension_banish` (`3113` shift, instant) — изгнание.
- `narutoaddon:space_drill` (`3112` hold, channel) — бур.
- `narutoaddon:size_shift` (`3321` click, channel) — размер.
- `narutoaddon:size_expansion` (`3131`, toggle) — увеличение.

### Допустимые пересечения

- Сенриган-toggle'ы требуют открытый Сенриган и могут гореть с major-режимом тела.
- Камуи-фаза — отдельный toggle, не major.

## 7. Итог по пересечениям

- **ModeBus** (`abilities/ModeBus.java`): один major-режим тела за раз, кроме пар-предпосылок.
- **Глаза**: один за раз, но горят поверх любого body-mode.
- **Сага**: не major, может гореть с чакра/хвостатым плащом; Шесть Путей требует Риннеган.
- **Врата**: не в `ModeBus`, могут гореть с плащом; урон по HP не сочится.
- **Сенриган-toggle'ы**: требуют открытый Сенриган; поверх body-mode.
- **Каналы/временные**: могут пересекаться с режимами, если не запрещено в коде.
- Проверка «включено ли» — только `ToggleState.isActive`, не прямой `contains`.
