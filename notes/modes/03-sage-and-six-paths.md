# Режим Мудреца и Режим Шести Путей

> Числа взяты из исходников (`SageModeAbility`, `SenjutsuChargingAbility`, `SixPathsModeAbility`,
> `SixPathsEvents`, `YinYangHealingAbility`, `Gudodama*Ability`, `LimboAbility`, `Ability`,
> `NinjaData`, `AbilityUnlocks`, `Skill`, `TechniqueDependencies`, `ModePower`, `ModeBus`,
> `ModeStepAssist`, `ModeResourceCurve`, `ModeHasteRules`, `CloneModes`, `PlayerEvents`,
> `NarutoConfig`). `notes/*.md` — только подсказка. Upkeep долгих стоек считается по
> `abilities/ModeResourceCurve.java`, скорость атаки/копания — по `abilities/ModeHasteRules.java`.

Оба режима строятся на **природной энергии (сенин-мане)**: её сначала собирают, потом тратят.
Без выученного узла `ability:senjutsu_charging` (`AbilityUnlocks.hasSenjutsu`) максимальная природная
энергия равна нулю — нет бара и нет режимов, которые на нём держатся.

---

## 1. Общая основа: природная энергия (сенин-мана)

### 1.1. Максимум пула

`NinjaData.getMaxSeninMana()`:

```
maxSenin = NarutoConfig.maxSeninMana (100.0)
          + eyeSeninBonus            // Rinnegan: +30
          + SkillTree.bonus(SENIN_MANA)  // узлы
          + enchantSeninBonus
          + seninCapacityBonus       // живые сенин-клоны: 25..100 за клон
```

Узлы `SkillEffect.SENIN_MANA`: `sage_core` +25, `sage_mana` +50, `six_paths_gate` +50,
`eye_senin` (Rinnegan) +25. То есть один только Rinnegan добавляет 30 + 25 = 55 поверх базовых 100.

Пул сохраняется в NBT (`seninMana`, `seninCapacityBonus`), переживает перезаход. Пока открыт Режим
Мудреца, `addSeninMana` игнорирует положительные прибавки — дозаправка во время боя запрещена.

### 1.2. Пассивная регенерация

`PlayerEvents.onEntityUpdate`, если включён ниндзя-режим, есть `hasSenjutsu` и **не** открыт Режим
Мудреца:

- `PASSIVE_SENIN_MIN = 0.002` .. `PASSIVE_SENIN_MAX = 0.01` за тик, линейно по мастерству
  `SenjutsuCharging`.
- Узел `sage_flow` (`SkillEffect.SENIN_REGEN`, +0.5) и зачарование `senin_regen` умножают этот
  пассивный приток (как и множитель зачарования у обычной чакры/стамины).
- Шарф Тонери утраивает: `×3`.

### 1.3. Активный сбор — `SenjutsuChargingAbility`

- Комбо `131`, активация `CHANNELED`.
- Канал: `0.10` .. `0.35` за тик (по мастерству), умножается на
  `(1 + SkillTree.bonus(SENIN_MANA_REGEN))`, на `WorldEnvironment.senjutsuMultiplier` (в Энде — 0)
  и на `2.0` рядом со священным деревом (радиус 75 блоков).
- Сбор идёт только если игрок стоит на земле и горизонтальная скорость `< 0.0016` кв. блоков/тик.
  При движении — сообщение `jutsu.senin.moving`, природная энергия не прибавляется, уже собранная
  сохраняется.
- В Режиме Мудреца сбор запрещён (`jutsu.fail.senin.inmode`).
- При полном пуле — `jutsu.senin.full`.

### 1.4. Сенин-клоны (пара)

Тап комбо (канал ≤ 4 тиков) вызывает `ChakraMeditationJutsuAbility.summon(..., SENIN)`. Пара клонов:

- Каждый живой клон добавляет `25..100` к максимуму пула (по `pairMastery`).
- Каждый связанный клон (в пределах радиуса медитации) собирает `0.02..0.12` за тик (по
  `pairMastery`), умножается на бонус `SENIN_MANA_REGEN`, среду и священное дерево, на число связанных
  клонов.
- Клоны собирают только пока кастер стоит на месте и не в Режиме Мудреца.
- **Живая пара сама по себе кредитует `senjutsu_charging` и `chakra_meditation`** по
  `Ability.MASTERY_CREDIT_PER_TICK` за клона за тик (как любая удерживаемая стойка), даже если пул
  полон и энергия не тратится. Это важно для кастеров, чей сенин-пул держат броня/шарф: иначе
  техника сбора не качалась бы вообще. Реальный сбор ниже даёт кредит только на разницу сверх
  этого, поэтому одно и то же не считается дважды.
- Амбиент-частицы каждые 80 тиков (если `meditationAmbienceEnabled`).

### 1.5. Зависимости

- `senjutsu_charging` зависит от `chakra_charge` (TechniqueDependencies `require`).
- `sage_mode` зависит от `senjutsu_charging`.
- `six_paths_mode` доступен через `rinnegan` **или** `tenseigan`: покупка узла и активация имеют разные гейты (см. § 3.12).

---

## 2. Режим Мудреца (Sage Mode)

### 2.1. Константы

| Параметр | Значение |
|---|---|
| Комбо | `2332` |
| Внутренний ID (Ability.ID) | `narutomod:sage_mode` |
| Реестровый ID | `narutoaddon:sage_mode` |
| Минимум природной энергии для входа | `MIN_SENIN = 50.0` (с узлом `sage_entry` снижается на 30 % → 35.0) |
| Базовый расход | кривая `SAGE` в `ModeResourceCurve`: `0.04 %` базы, `0.00007111 %/с²` рампа, tau 120 с |
| Множитель расхода новичка | `SAGE_BEGINNER_MULT = 120.0` при m=0, падает по `(1−m)^5` до 1.0 при m=1 |
| Окно удержания (пул 100) | ~20.8 с при m=0, ~240 с (4:01) при m=0.4, ~1500 с (25:01) при m=1 |
| Чакра за тик | `0.15` .. `0.5` (по мастерству) |
| Стамина | `+2.0` каждые 20 тиков (1/сек) |
| Длительность эффектов | `EFFECT_DURATION = 200` тиков, обновление каждые `EFFECT_REFRESH = 10` тиков |
| Регенерация HP | `0.4` каждые `REGENERATION_INTERVAL = 4` тика (при мастерстве ≥ 0.5) |
| Очищение | 1 эффект каждые `CLEANSE_INTERVAL = 40` тиков |
| Восприятие | радиус `15.0` (не растёт с мастерством), каждые 20 тиков, свечение 40 тиков |
| Досягаемость | `+1.0` блок (если `sageKataEnabled`) |
| Лягушачьих превращений до возможности выхода | `FROG_TRANSFORMATIONS = 3` |
| Длительность лягушачьего состояния | `20 * 60 = 1200` тиков (60 сек) |
| Блокировка повторного входа после осушения пула | `180 с → 30 с` (по мастерству) |
| Блокировка после добровольного выхода | `15 с` (плоско) |

### 2.2. Вход

`handleCost`:

1. Если `sageModeEnabled == false` — отказ.
2. Если уже в Режиме Мудреца — проверка на возможность выхода (см. ниже).
3. Если `reentryWaitTicks(player) > 0` — отказ с сообщением `jutsu.fail.sage.reentry` и числом секунд.
4. Если `seninMana < entryThreshold(ninjaData)` — отказ `jutsu.fail.senin.notenough`.

`performServer`: если не в режиме — `setSageMode(true)`, звук `CONDUIT_ACTIVATE`. Если в режиме —
попытка выхода (см. ниже).

Вход требует минимум 50 (или 35) природной энергии; сама техника не расходует природную энергию при
открытии — она начинает гореть по тику.

### 2.3. Выход

- **Добровольный** (повторный каст, если `frogCount >= 3`): `lockReentryAfterRelease` (15 с),
  `end()` — снимает флаг и все бафы. До трёх лягушачьих превращений выход по руке запрещён
  (`jutsu.fail.sage.cannot_exit`).
- **По осушению пула** (в `maintain`): при `seninMana <= 0`:
  - Если `frogCount < 3`: `frogCount++`, `stripAllModes` (закрывает все тогглы через
    `HandleEnded`), `chakra = 0`, `seninMana = 0`, `henge` в `minecraft:frog` на 60 сек
    (`HengeTicks = 1200`).
  - `lockReentryAfterDryPool` (180 с → 30 с по мастерству).
  - `end()` — снимает Режим Мудреца.

### 2.4. Лягушачье состояние

- Состояние фиксируется `FrogState.isFrog` (HengeTicks > 0 и entityType == `minecraft:frog`).
- В этом состоянии `CastGate.allows` отказывает во всех техниках, кроме `LeapAbility`.
- Двойной прыжок блокируется (`DoubleJumpAbility`).
- Стамина-множитель и прочее не применяются (проверка `isFrog` в `NinjaData`).
- Освоение не отнимается отдельно; смерть отнимает немного освоения со всех техник (кроме
  `keepInventory`), включая Режим Мудреца.

### 2.5. Upkeep (сгорание природной энергии)

`ModeResourceCurve` (строка `sage`: `B = 0.04`, `K = 0.00007111` процента пула в секунду, `tau = 120 с`).
База умножается на `120·(1−m)^5 + 1`, так что старт остался прежним (~21 с на пуле 100), а mastery
даёт основную прибавку уже к середине шкалы. Поверх базы идёт растущий наклон `K·(strain + t/(1+mastery))`:
длинная практика всё равно опустошит пул. Списание идёт прямо в сенин-пул (`addSeninMana(-drain)`),
без задержки регенерации чакры; под Шестью Путями расход сенина дополнительно уменьшается
множителем синергии.

| Мастерство | Расход/тик в начале (пул 50) | Время жизни 50 ед. |
|---|---|---|
| 0.0 | 0.12 | ~20.8 с |
| 0.2 | 0.04 | ~62.4 с |
| 0.4 | 0.010 | ~240.2 с (4:01) |
| 0.6 | 0.0023 | ~916.5 с (15:17) |
| 0.8 | 0.0010 | ~1432.3 с (23:53) |
| 0.95 (FULL) | 0.0010 | ~1495 с (24:55) |
| 1.0 | 0.0010 | ~1500.0 с (25:01) |

Полный пул 100 ед. даёт те же окна (расход пропорционален пулу): ~20.8 с при m=0 и ~1500 с при m=1.

Каждый тик: `addSeninMana(-drain)` (запрещено пополнять при открытом режиме). При
`seninMana <= 0` — осушение (см. 2.3).

### 2.6. Чакра и стамина

- Чакра: `+lerp(mastery, 0.15, 0.5)` за тик.
- Стамина: `+2.0` каждые 20 тиков (если `sageBuffsEnabled`).
- `staminaCostMultiplier *= 0.5` (если `sageBuffsEnabled`).
- Броня не штрафует регенерацию стамины (если `sageBuffsEnabled`).
- `Ability.masteryCost`: если `isSageMode()` — `cost *= sageModeCostMultiplier()` = `0.8` (скидка 20 %)
  для всех техник, у которых не переопределён множитель.
- **Скидка на удержание (07.12.2026).** `NarutoConfig.sageModeUpkeepMultiplier` (default `0.8`)
  умножает upkeep и скорость накопления strain у всех **не-сенин** curve-строк: плащи, глаза,
  Сусаноо, Камуи, `six_paths_sage_extra`. То есть под Сенином стойка жжёт на 20 % меньше и устаёт
  на 20 % медленнее; при прочих равных это примерно +25 % к окну удержания (дольше — за счёт того,
  что и рампа ниже). Собственный расход сенина (`ModeSynergyRules.seninDrainMultiplier`), flat-строки
  (`water_walk`, `chakra_fist`) и разовые цены входа не меняются. HUD-прогноз (`updateModeForecast`)
  читает тот же множитель через `currentDrainPerSecond`/`forecastQuadratic`, поэтому таймер совпадает
  с сервером. Гейт `tools/check_mode_ceiling.py` по-прежнему считает **базовые** кривые без Сенина:
  под открытым Сенином 30-минутный потолок намеренно может быть превышен.
- `ModePower`: `+0.15` к урону (кап общего бонуса режимов +250 %, множитель до ×3.5).
- **Восемь врат не закрывают Режим Мудреца (15.12.2026).** `ModeSynergyRules.closeAllForGates`
  больше не вызывает `SageModeAbility.endForGates` (метод удалён), а `gatesAllowToggle` пропускает
  `sage_mode`. Оба состояния сосуществуют: врата по-прежнему снимают телесные/глазные/вспомогательные
  стойки, но Сенин остаётся и продолжает жечь сенин-пул.

### 2.7. Бафы (эффекты)

`applyPerks` (каждые 10 тиков, длительность 200 тиков):

| Эффект | Порог мастерства | Амплитуда |
|---|---|---|
| Speed | всегда | I (ампл. 0), II (ампл. 1) при ≥ 0.6 |
| Strength | ≥ 0.15 | I, II при ≥ 0.6 |
| Resistance | ≥ 0.35 | I |
| Jump Boost | ≥ 0.5 | I |
| Регенерация HP | ≥ 0.5 | 0.4 HP каждые 4 тика |

### 2.8. Тело (если `sageBuffsEnabled`)

- `saturation = 0`, `exhaustion = 0` каждую секунду (голод не тратится).
- Очищение: каждые 40 тиков снимается один из эффектов:
  `POISON, WITHER, BLINDNESS, CONFUSION, MOVEMENT_SLOWDOWN, WEAKNESS`.
- Восприятие: каждые 20 тиков hostile-монстры (`MobCategory.MONSTER`) в радиусе 15 блоков получают
  `GLOWING` на 40 тиков.
- `trackStillness`: считает тики неподвижности (порог движения 0.0225 кв. блоков/тик), кап 72000.

### 2.9. Досягаемость и шаг

- Если `sageKataEnabled`: `ENTITY_REACH +1.0` (transient modifier, UUID `7a3f...`), обновляется каждый тик.
- `ModeStepAssist`: Режим Мудреца даёт шаг 1.0 блок (как обычный режим).

### 2.10. Техники ветки Саге

- `katsuyu_network` (`ability:katsuyu_network`): узел `medical_katsuyu` покупается без свитка;
  для использования требуется Режим Мудреца (проверка `ninjaData.isSageMode()`). Чакра-стоимость,
  поле лечения союзников в радиусе 8 блоков, урон врагам
  `2.0 + 4.0*mastery` каждые 20 тиков, лечение кастера = 25 % + 25 %*mastery от нанесённого урона
  (или `shareHeal` при отсутствии врагов). Тап — направленный выброс в одного союзника.
- `iron_guardian` (`ability:iron_guardian`): требует Режим Мудреца. Стоимость 80 чакры, КД 4800 тиков
  (4 мин), железный голем 60 HP, время жизни 1200 тиков (1 мин) × `Mastery.durationFactor`.

Обе техники зависят от `sage_mode` (вес 0.50 в `TechniqueDependencies`).

### 2.11. Освоение

- `recordMastery` пустой: режим не осваивается одним кастом.
- `recordMasteryCredit(MASTERY_CREDIT_PER_TICK = 1/(15*20) = 1/300 ≈ 0.00333)` за каждый тик
  удержания режима, но общий `Mastery#PACE = 0.5` делит начисление вдвое — то есть 1 каст ≈ 600
  тиков удержания (**30 секунд**) при скорости 1.0.
- Смерть отнимает немного освоения со всех техник (кроме `keepInventory`).

### 2.12. Зависимости и узлы дерева

- `ability:senjutsu_charging` → `ability:chakra_charge`.
- `ability:sage_mode` → `ability:senjutsu_charging`: узел `body_sage_mode` покупается без свитка
  (при hard progression также нужен майлстоун Ender Dragon — дракон считается легче вардена, а
  Совершенный плащ по-прежнему ждёт вардена). `scroll_sage_mode` необязателен и служит
  источником знания/пула, а не гейтом покупки или активации.
- Узлы: `sage_core` (SENIN_MANA +25, стоимость 10), `body_senjutsu` (unlock senjutsu_charging, 24),
  `sage_mana` (SENIN_MANA +50, 9), `sage_gather` (SENIN_MANA_REGEN +0.4, 8),
  `sage_entry` (SAGE_ENTRY +0.3, 10), `body_enlighten` (MAX_CHAKRA +20, 11),
  `sage_flow` (SENIN_REGEN +0.5, 16, требует `sage_gather`), `body_sage_mode` (unlock sage_mode, 30).

---

## 3. Режим Шести Путей (Six Paths Mode)

### 3.1. Константы

| Параметр | Значение |
|---|---|
| Комбо | `3312` |
| Внутренний ID (Ability.ID) | `narutomod:six_paths_mode` |
| Реестровый ID | `narutoaddon:six_paths_mode` |
| Требуемая природная энергия | `RITUAL_SENIN = 100.0`; при открытом Мудреце `SAGE_RITUAL_SENIN = 75.0` (разовый расход) |
| Чакра upkeep | растущая кривая `ModeResourceCurve` (`six_paths_mode`: 0.28 %/с + наклон 0.0555 %/с², `tau = 180 с`); плоских 1.0/тик больше нет |
| Задержка регена чакры после траты | `CHAKRA_REGEN_DELAY = 10` тиков |
| Ритуальная метка | `DURATION = 1200` тиков (1 мин) — `UNTIL_TAG`; с 10.12.2026 это только признак «ритуал уже вылит» (`hasStarted`), гейтом он не служит: режим живёт на upkeep, а esoteric-техники читают `SixPathsModeAbility.isActive` |
| КД | `COOLDOWN = 6000` тиков (5 мин) |
| Бонус чакры | `BONUS_CHAKRA = 100.0` |
| Базовые орбы | `BASE_ORBS = 2` |
| Макс. орбы | `MAX_ORBS = 8` |
| Шум | `noiseRadius = 24` |
| Реген орбов | +1 каждые `orbRegenIntervalTicks` = 200 тиков (10 с) при m=0 … 60 тиков (3 с) при m=1, если `orbs < maxOrbs` и не активен `orb_totem_until` |
| Блок регена после смерти-защиты | 30 с (`orb_totem_until`) |

### 3.2. Вход (ритуал)

`canStartToggle` → `hasStarted` или `checkRitual`:

1. Если не активен ни `RinneganAbility`, ни `TenseiganAbility` — отказ `jutsu.fail.six_paths.eye_required`.
2. Если выбранный глаз выключен конфигом (`rinneganEnabled` или `tenseiganEnabled`) — отказ соответствующим `jutsu.fail.*.disabled`.
3. КД: `checkCooldown`.
4. `ritual = ModeSynergyRules.sixPathsRitualCost(ninjaData)`: 100, или 75 при открытом Мудреце.
   Если `seninMana < ritual` — отказ `jutsu.fail.senin.notenough` с фактической ценой.

`performServer` (первый тик): `open()`:

- `UNTIL_TAG = now + 1200`, `STARTED_TAG = now`, `ORBS_TAG = 0`.
- `seninMana -= ModeSynergyRules.sixPathsRitualCost(ninjaData)` (100 или 75 при открытом Мудреце).
- `eyeChakraBonus = max(eyeChakraBonus, 100)`.
- Частицы `END_ROD` (80) + `SQUID_INK` (24), звук `BEACON_ACTIVATE`.

Режим требует открытого Риннегана или Тенсейгана; при закрытии выбранного глаза режим закрывается на следующем тике.

### 3.3. Upkeep

`handleCost` (каждый тик, пока режим открыт):

- Если не открыт — `checkRitual`.
- `cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData)` для строки `six_paths_mode`
  (`B = 0.28`, `K = 0.0555`, `tau = 180 с`; `ModeResourceCurve.java:68–69`) плюс отдельная строка
  `six_paths_sage_extra` (`B = 0.02`, `K = 0.008`) для сочетания с Саге. Итого старт ~0.30 % пула/с вместо
  плоских 1.0 чакры/тик, и расход растёт с временем; mastery замедляет рост, но не делает режим
  бесплатным.
- Если чакры меньше стоимости — отказ `jutsu.fail.notenoughchakra`.
- `useChakra(cost, 10)` — задержка регена ставится и при ношении (в отличие от плащей).
- Плата глаза поверх режима: Риннеган не платит второй upkeep, Тенсейган сохраняет свою кривую
  (`AbstractDojutsuAbility.upkeepCost` отменяет её только для `rinnegan`).

`SixPathsEvents.onPlayerTick`: если `!stillRunning || chakra <= 0` — `end()` + `release()`.
То есть режим живёт, пока платится upkeep; при нехватке чакры закрывается.

`performServer` (каждый тик): `recordMasteryCredit(MASTERY_CREDIT_PER_TICK)` и
`eyeChakraBonus = max(eyeChakraBonus, 100)`.

### 3.4. Буфы и атрибуты (SixPathsEvents)

Применяются каждый тик, растут с мастерством (`mastery = Mastery.level(ninjaData, SIX_PATHS_MODE)`):

| Атрибут/эффект | Формула | Диапазон |
|---|---|---|
| Броня (ARMOR) | `6 + 6*mastery` | 6 .. 12 |
| Урон (ATTACK_DAMAGE) | `5 + 5*mastery` | 5 .. 10 |
| Скорость (MOVEMENT_SPEED) | `0.3 + 0.2*mastery` (MULTIPLY_TOTAL) | +30 % .. +50 % |
| Сопротивление отбрасыванию (KNOCKBACK_RESISTANCE) | `0.3 + 0.3*mastery` | 0.3 .. 0.6 |
| Resistance | **II (ампл. 1) всё время**, без ступеней по mastery; 40 тиков, обновление каждые 20 тиков | — |
| Saturation III | каждые 100 тиков, на 120 тиков | — |
| Стамина | +4.0 каждые 20 тиков | — |
| Воздух (AirSupply) | max каждые 20 тиков (не тонет) | — |
| Регенерация HP | **5.0 каждые 160 тиков** (`REGEN_INTERVAL = 160`, `REGEN_PER_BEAT = 5`) — 0.625 HP/с вместо прежних 15 HP/с | — |
| Очищение | каждые 20 тиков: poison, wither, slow, blindness, darkness, fire, chill (ElementalStates) | — |
| Шаг | 2.0 блока (STEP_GREAT_MODE) | — |
| ModePower | **+0.20** к урону (`util/ModePower.java`, кап +250 %) | — |
| Тело в `ModeHasteRules` | +0.80 к скорости атаки и **+2 haste** (`LATE`, `LATE_BODY_HASTE`) | — |

Дополнительно:
- Все негативные эффекты снимаются каждый тик (`getActiveEffects().filter(!isBeneficial)`).
- Immunity: отмена урона от `LAVA`, `IN_WALL`, `DROWN`, `FALL`.
- Технический урон (projectile/magic/explosion/indirect и т.д., кроме прямых ударов телом) ×
  `TECHNIQUE_DAMAGE_FACTOR = 0.7` (было 0.5).
- Если активен `GudodamaForm`: входящий урон × `FORM_DAMAGE_FACTOR = 0.85` (было 0.8), снятие
  2.0 чакры при попадании. Вместе с Resistance II и броней это держит множитель входящего урона
  около 0.36, но не ниже жёсткого порога.
- Blindness/Darkness не накладываются (`MobEffectEvent.Applicable` → DENY).
- Слом блоков: если `GudodamaForm` активен — `canHarvest = true`, расход 1 чакры за блок;
  скорость копания идёт через `ModeHasteRules` (общий кап ×8), отдельного множителя ×10 нет.

### 3.5. Полёт

- `grantFlight`: сохраняет `mayfly`/`flying` в `FLIGHT_TAG`, ставит `mayfly = true`.
- При зажатом Shift — `releaseFlight` (возврат исходного состояния).
- Иначе крылья включены; клиент включает полёт двойным прыжком.

### 3.6. Орбы Истины (Truth-Seeking Orbs)

- Счётчик `ORBS_TAG` (0..maxOrbs), синхронизируется в `NinjaData.sixPathsOrbs`.
- `maxOrbs = max(2, 2 + round(mastery * 6))` → от 2 до 8.
- При активном `GudodamaForm` эффективный максимум уменьшается на 2.
- Ритуал открывает режим с 0 орбов.
- Регенерация: `SixPathsModeAbility.orbRegenIntervalTicks` — 200 тиков (10 с) при m=0 … 60 тиков
  (3 с) при m=1, если `orbs < maxOrbs` и не активен `orb_totem_until`. Отсчёт идёт по своему тегу
  `narutomod:six_paths_next_orb` (game time), а не по `tickCount % N`, поэтому смена темпа сразу
  меняет интервал; полный гало сбрасывает тег, пауза после спасения тоже не «копится».
- Орбы тратятся двумя формами (бросок и форма, см. 3.7) и спасением стойки-защиты от смерти (см. 3.8).

### 3.7. Сферы Истины — три формы

**a) `gudodama_launch` (бросок)** — комбо `3113` (click/hold-рука группы), `CHANNELED`, КД 20 тиков.

- Требует открытый Режим Шести Путей и ≥ 1 орба.
- Стоимость: `masteryCost(ninjaData, 40.0)` чакры за каждый вытянутый орб (включая первый).
- Тап (канал ≤ 0): бросает 1 орб.
- Удержание: каждые 10 тиков (ORB_INTERVAL) вытягивается ещё один орб (до max 8 или пока есть в пуле).
  Каждый вытянутый орб снимается из общего пула сразу.
- Отпускание: бросает все вытянутые орбы веером (угол 2° между орбами). Урон одного орба:
  `50 + 200 * mastery²`. Радиус взрыва 4 блока, урон всем в радиусе (союзники исключены).
- При убийстве: опыт × (2 + floor(mastery*3)) = 2..5.

**b) `gudodama_guard` (защита)** — комбо `2313`, `TOGGLE`, upkeep 0.2 чакры/тик.

- Требует открытый Режим Шести Путей.
- Броня: `ARMOR +4` (m=0) … `+8` (m=1) транзиентным модификатором (`GudodamaGuardAbility`),
  модификатор снимается при завершении стойки.
- Спасение от смерти держится **только этой стойкой** (см. 3.8); поглощения снарядов у неё больше нет.
- Пустой пул не выключает стойку — она держится на чакре, но спасать нечем.
- Upkeep 0.2 чакры/тик (masteryCost).

**c) `gudodama_form` (форма)** — комбо `3113` (shift-рука группы), `TOGGLE`. Ношение идёт по
строке `gudodama_form` в `ModeResourceCurve` (`B = 0.02`, `K = 0.01`, `tau = 180 с`,
`ModeResourceCurve.java:72–73`), а не по плоским 0.2/тик.

- Требует открытый Режим Шести Путей и ≥ 1 орба.
- Бонусы: `ATTACK_KNOCKBACK +3` → `+4.5` (transient, `GudodamaFormAbility`); урон — режимная
  надбавка `ModePower` (+120 % по конфигу, `modeDamageGudodama`). Скорость атаки больше не
  отдельный модификатор: форма — это **слой поверх тела** (`ModeHasteRules`), дающий +3.00
  к скорости атаки и +1 haste поверх лучшего тела.
- Входящий урон ×0.85 → ×0.70 (`incomingDamageFactor`, 15–30 %), снятие 2.0 чакры при попадании.
- Один орб расходуется раз в `orbIntervalTicks(mastery)` тиков удержания: **160 (8 с)** без
  освоения → **400 (20 с)** при 100% (`ORB_INTERVAL_BASE`/`ORB_INTERVAL_MAX`), срок хранится
  на кастере (`NEXT_ORB_TAG`), поэтому выключение/повторный вход не дают орб «ранее срока».
  Эффективный запас 6 орбов: ~48 с без освоения → ~120 с при полном.
- Удар по врагу: дополнительный взрыв (`EXPLOSION_EMITTER`) и урон **2.0** в радиусе 2 блоков
  (кроме кастера, жертвы, союзников).
- Эффективный максимум орбов уменьшается на **2**, пока форма надета (штраф оставлен).
- Копание блоков: отдельного «×10, но не ниже 8» больше нет — форма даёт одно haste-очко в
  `ModeHasteRules`, чей общий множитель копания ограничен ×8 (§3.4); `canHarvest = true`
  (`SixPathsEvents#onHarvestCheck`), расход 1 чакры за блок.

### 3.8. Смерть и возрождение (защита орбами)

`SixPathsEvents.onLethalDamage` (`LivingDamageEvent`, приоритет `LOWEST`): ловит удар **после** брони, зачарований и поглощения, когда финальный урон `>= текущего HP`, и `SixPathsEvents.onLivingDeath` остаётся запасным путём для смертей без урона-удара. Если игрок в Режиме Шести Путей, держит стойку `gudodama_guard` и `orbs > 0`:

- Однократное списание: оба хука делят `narutomod:orb_save_tick`, поэтому один удар не может стоить две сферы.
- Уже отменённая другим обработчиком смерть не трогается (иначе сфера списалась бы второй раз).
- Урон с `DamageTypeTags.BYPASSES_INVULNERABILITY` (пустота, `/kill`) не спасается — как у ванильного тотема и `SenriganFateEvents`.
- Урон отменяется (`event.setCanceled(true)` для `LivingDamageEvent` / `LivingDeathEvent`).
- В actionbar приходит `jutsu.six_paths.orb_saved` с остатком сфер; при летальном ударе с нулём сфер — `jutsu.six_paths.orb_empty`.
- HP = max, снимаются все эффекты.
- Чакра +20.
- Орбы −1.
- `orb_totem_until = now + 600` (30 с) — блокирует регенерацию орбов.
- Частицы `TOTEM_OF_UNDYING`.

Защиты нет, пока пул орбов пуст или стойка `gudodama_guard` не поднята: режим сам по себе смертельный удар больше не отводит. Режим открывается с `ORBS_TAG = 0`, первый орб появляется только через `orbRegenIntervalTicks` (10 с без освоения, 3 с на полном), поэтому сразу после входа в режим смертельный удар спасти не может — это следствие кривой регена, а не сломанный обработчик. `GudodamaForm` дополнительно уменьшает эффективный максимум на 2, так что на низком освоении форма может оставить ноль доступных орбов.

Отдельно от этого запаса живёт пассивка **Воли Оотсутсуки** (`TruthOrbEvents.onWillGuard`, `LivingDamageEvent`, `LOWEST`): удар на ≥25 % максимального HP тратит одну сферу Тенсейгана из гало за спиной и гасит половину урона (`×0.5`), не чаще раза в 10 тиков. Хранится в теге `narutomod:orb_will_guard_tick`. Это быстрый запас (сфера за 2,5–3,75 с), поэтому он и принимает тяжёлые удары, а не медленные орбы Шести Путей.

### 3.9. Yin-Yang исцеление (`yin_yang_heal`)

- Комбо `3221`, `CHANNELED`.
- Требует открытый Режим Шести Путей (`SixPathsEsotericEvents.isSixPathsActive` → `SixPathsModeAbility.isActive`: метка + стойка, без 60-секундного окна; до 10.12.2026 гейт читал `UNTIL_TAG` и ложно отказывал после первой минуты).
- Стоимость: 40 чакры на открытие, 0.5/тик удержания.
- Радиус прицеливания 4 блока.
- **Тап по союзнику**: лечение `max(15, maxHP*0.35)`, снятие эффектов (poison, wither, blindness,
  confusion, slow, dig slow), Regeneration II на 10 с; кастер получает `max(15, maxHP*0.35)*0.5`.
- **Тап по себе (Shift или нет цели)**: Regeneration IV на 30 с + Saturation 255 на 30 с.
- **Удержание**: каждые 10 тиков — пациенту `max(5, maxHP*0.08)`, кастеру `×0.5` (если пациент ≠ кастер).
  Снятие эффектов каждый тик.
- **Поле** (каждые 20 тиков, радиус 8): враги получают `2 + 4*mastery` магического урона
  (с 6 эффектами на 3 с), союзники лечатся на `max(2, maxHP*(0.04 + 0.03*mastery))` и очищаются.
  Кастер лечится на `drained * (0.25 + 0.25*mastery)` (или `shareHeal` при отсутствии врагов).

### 3.10. Limbo (`limbo`)

- Комбо `3321` (click-рука группы), `INSTANT`, КД 160 тиков, стоимость 60 чакры.
- Требует открытый Риннеган.
- Создаёт `ShadowCloneEntity` без снаряжения, невидимый, немой, 1 HP, бессмертный
  (`SixPathsEsotericEvents` отменяет урон и смерть), живёт 3 мин × `Mastery.durationFactor`.
- Бьёт ближайшего врага (радиус 2) каждые 20 тиков на 6.0 магического урона.
- Виден только через додзюцу (Byakugan/Sharingan/Rinnegan) в радиусе 48 блоков; свечение 30 тиков,
  обновление каждые 10 тиков.
- Исчезает при смерти/выходе владельца или по истечении времени.

### 3.11. Освоение

- `recordMastery` пустой.
- `recordMasteryCredit(MASTERY_CREDIT_PER_TICK)` за каждый тик удержания режима.
- Зависимости: жёсткий гейт `six_paths_mode` — `rinnegan` **или** `tenseigan` в `AbilityUnlocks`.
  В `TechniqueDependencies` режим теперь `independent`: OR нельзя выразить в AND-графе, поэтому прежний
  вес `rinnegan 0.30` удалён. `gudodama_*` и `yin_yang_heal` зависят от `six_paths_mode` (require);
  `yin_yang_heal` вес 0.40 от `six_paths_mode`.

### 3.12. Зависимости и узлы дерева

- `rinnegan` (узел `eye_rinnegan`, 64 очка): покупка без свитка; требует `sharingan` + минимум
  одна Мангекё-техника (tsukuyomi/susanoo/izanagi/izanami) + узел `eye_focus` + майлстоун
  Ender Dragon при hard progression. `scroll_rinnegan` обязателен для покупки узла `eye_rinnegan`.
- Покупка `six_paths_mode` (узел `six_paths_mode`, 120 очков) также не требует свитка: нужны
  изученный `rinnegan` **или** `tenseigan`, узел `six_paths_gate`, **7 узлов ветки** (своя цена
  вместо лестничных 8 — иначе вечный счётчик 7/8, см. `SkillBranchTiers#NODE_COUNT_OVERRIDES`)
  и майлстоуны `six_paths_dragon` + `warden_six_paths` при hard progression.
- Активация `six_paths_mode` требует знание `scroll_six_paths_mode`
  (`AbilityUnlocks.isUnlocked0`), купленный узел, активный один из двух глаз и 100 сенина
  (75 при открытом Мудреце); при hard progression оба майлстоуна уже проверены при покупке узла.
  `ProgressionRules.tryGrantSixPaths` автоматически выдаёт знание
  после обоих майлстоунов; отдельный свиток не обязателен.
- Узлы ветки SIX_PATHS:
  - `six_paths_base` (MAX_CHAKRA +25, 40)
  - `six_paths_flight` (MOVEMENT_SPEED +0.01, 46)
  - `six_paths_regen` (MAX_HEALTH +4, 52)
  - `six_paths_immunity` (ARMOR +2, 64)
  - `six_paths_yin_yang` (unlock yin_yang_heal, 68)
  - `six_paths_gate` (SENIN_MANA +50, 60)
  - `six_paths_mode` (unlock six_paths_mode, 120)
  - `six_paths_void` (COST_REDUCTION +0.04, 52)
  - `six_paths_orbs` (MAX_CHAKRA +20, 48)
  - `six_paths_launch` (unlock gudodama_launch, 64)
  - `six_paths_guard` (unlock gudodama_guard, 60)
  - `six_paths_form` (unlock gudodama_form, 70)

---

## 4. Взаимные блокировки и совместимость

### 4.1. ModeBus (телесные режимы)

`MAJOR_MODES` включает: `chakra_cloak`, `tailed_cloak`, `divided_cloak`, `perfect_cloak`,
`curse_seal_one`, `curse_seal_two`, `six_paths_mode`, `lightning_mode`.

При открытии любого из них закрываются все остальные (кроме prerequisites). `six_paths_mode` имеет
обязательную базу — активный Риннеган или Тенсейган; остальные телесные режимы при его открытии закрываются.

**Режим Мудреца не входит в MAJOR_MODES** — это флаг, а не тоггл, поэтому он не закрывается
автоматически другими режимами и не закрывает их. Но лягушачье превращение (`stripAllModes`) закрывает
все тогглы.

### 4.2. Глаза

- Один глаз одновременно (`AbstractDojutsuAbility`).
- Для Режима Шести Путей требуется активный Риннеган **или** Тенсейган; это две взаимозаменяемые базы.
- Пока Режим Шести Путей активен, техники ключевого глаза — Риннегана или Тенсейгана (того, который
  держит режим) — не могут запускаться (`CastGate.sixPathsAllows`): `jutsu.fail.rinnegan.six_paths`.
  Меню (`JutsuScreen.hiddenUnderSixPaths`) прячет ту же секцию и строки, требующие этот глаз. Сам режим
  исключён (выход), как и строки обоих глаз.
- При открытии режима снимается стойка «Воля Оотсутсуки» (`otsutsuki_will`): тело бога — одна форма,
  а стойка Поверх глаза не может висеть на нём одновременно.
- Закрытие активного Риннегана или Тенсейгана завершает Режим Шести Путей на следующем тике.

### 4.3. ComboGroup (видимость в меню)

- `gudodama_launch`, `gudodama_guard`, `gudodama_form`, `yin_yang_heal` требуют
  `six_paths_mode`.
- `katsuyu_network`, `iron_guardian` требуют `sage_mode`.
- `six_paths_mode` требует активный `rinnegan` **или** `tenseigan`.

### 4.4. Лягушачье состояние

- `FrogState.isFrog` блокирует все техники кроме `LeapAbility` (`CastGate.allows`).

### 4.5. Сбор природной энергии

- Невозможен в Режиме Мудреца (`jutsu.fail.senin.inmode`).
- Невозможен в Энде (`WorldEnvironment.senjutsuMultiplier <= 0`).
- Невозможен без выученного `senjutsu_charging`.

### 4.6. Специальные взаимодействия

- Аматерасу на игроке в Режиме Шести Путей с ≥1 орбом: орб тратится, пламя не накладывается.
- При смерти в Режиме Шести Путей с орбами: смерть отменяется (totem-эффект).
- При осушении пула в Режиме Мудреца первые 3 раза: лягушачье превращение на 60 с, сброс всех
  стойок и пулов.

---

## 5. Что дают режимы сверх базовых техник

### Режим Мудреца (помимо техник ветки):

- Скидка 20 % на чакру всех техник (`masteryCost × 0.8`).
- Чакра +0.15..0.5/тик.
- Стамина +2.0/сек, стоимость стамины ×0.5, без штрафа брони.
- Урон +15 % (`ModePower`).
- Шаг 1 блок, досягаемость +1 блок (если включено).
- Бафы: Speed I/II, Strength I/II, Resistance I, Jump I, реген 0.4 HP/4 тика.
- Очищение от 6 негативных эффектов (по одному каждые 40 тиков).
- Восприятие монстров в 15 блоках (свечение).
- Голод не тратится (saturation 0, exhaustion 0).
- Клоны получают guard 10..18 HP.

### Режим Шести Путей (помимо техник ветки):

- Броня +6..+12, урон **+5..+10**, скорость +30..+50 %, knockback resistance 0.3..0.6.
- Resistance **II всегда**, Saturation III, +4 стамины/20 тиков, полная регенерация воздуха.
- Регенерация **5 HP каждые 160 тиков (0.625 HP/сек)**, очищение каждые 20 тиков.
- Иммунитет к лаве, удушью в стенах, утоплению, падению.
- Технический урон **×0.7**, в форме Гудодама **×0.85**, blindness/darkness не накладываются.
- Полёт (mayfly), шаг 2 блока; скорость атаки +0.80 и +2 haste через `ModeHasteRules`.
- Урон **+20 %** (`ModePower.java:36`).
- Защита от смерти за 1 орб (totem).
- Аматерасу не прилипает при наличии орба.
- Клоны получают guard 26..52 HP.
- Бонус чакры +100 (даёт сам режим; Риннеган не обязателен).

### Общее:

- Оба режима дают доступ к техникам ветки (Katsuyu/Iron Guardian для Саге; Gudodama и
  Yin-Yang для Шести Путей).
- Оба осваиваются по времени удержания (1/300 mastery за тик).
- Оба требуют предварительного сбора природной энергии: Мудрец — 50, Шесть Путей — 100 (75 при открытом Мудреце).
- Оба блокируют сбор природной энергии во время работы (Саге — напрямую, Шести Путей — через
  пул, который не пополняется в Саге; Шести Путей не блокирует сбор явно, но пул тратится
  ритуалом).

---

## 6. Сводная таблица КД и стоимостей

| Техника | КД (тики) | Стоимость чакры | Требование |
|---|---|---|---|
| senjutsu_charging | — (channel) | 0 (время) | chakra_charge |
| sage_mode | reentry lock | 0 (природная энергия) | senjutsu_charging + узел body_sage_mode + Ender Dragon (hard progression); scroll необязателен |
| katsuyu_network | — (channel) | masteryCost(ENTRY/COST_PER_TICK) | sage_mode + узел medical_katsuyu, без свитка |
| iron_guardian | 4800 | 80 | sage_mode + узел sage_guardian, без свитка |
| rinnegan | — (toggle) | растущая кривая `ModeResourceCurve` (`0.12`/`0.004`) | sharingan + Мангекё + Ender Dragon + узел eye_rinnegan; scroll необязателен |
| six_paths_mode | 6000 | растущая кривая (`0.28`/`0.0555`) + 100 природной (75 при открытом Мудреце) | покупка: rinnegan или tenseigan + узел + оба майлстоуна; активация: знание scroll_six_paths_mode + активный глаз |
| gudodama_launch | 20 | 40/орб | six_paths_mode |
| gudodama_guard | — (toggle) | 0.2/тик (плоская) | six_paths_mode |
| gudodama_form | — (toggle) | растущая кривая (`0.02`/`0.01`) + 1 орб/70→250 тиков (по освоению) | six_paths_mode + ≥1 орб |
| yin_yang_heal | — (channel) | 40 + 0.5/тик | six_paths_mode |
| limbo | 160 | 60 | rinnegan |

---

## 7. Освоение и зависимости (сводка)

```
chakra_charge (basic)
  └─ senjutsu_charging (channel, сбор природной энергии)
       └─ sage_mode (узел body_sage_mode + Ender Dragon; scroll необязателен)
            ├─ katsuyu_network (узел medical_katsuyu, без свитка)
            └─ iron_guardian (узел sage_guardian, КД 4800)

sharingan (scroll + узел)
  └─ (Мангекё: tsukuyomi/susanoo/izanagi/izanami)
       └─ rinnegan (узел eye_rinnegan + Ender Dragon; scroll необязателен)
            ├─ limbo (КД 160)
            └─ (прочие техники Риннегана)

byakugan (scroll + узел)
  └─ tenseigan (scroll + узел tenseigan_eye)

(rinnegan OR tenseigan: нужен один изученный и активный глаз)
  └─ six_paths_mode (узел six_paths_mode + оба майлстоуна;
       знание scroll_six_paths_mode обязательно для активации)
       ├─ gudodama_launch
       ├─ gudodama_guard
       ├─ gudodama_form
       └─ yin_yang_heal
```

Веса мастерства (`TechniqueDependencies`):
- `six_paths_mode` — `independent` в `TechniqueDependencies`; жёсткий OR-гейт `rinnegan`/`tenseigan` проверяет `AbilityUnlocks`
- `sage_mode` ← `senjutsu_charging` (require)
- `gudodama_*` ← `six_paths_mode` (require)
- `yin_yang_heal` ← `six_paths_mode` 0.40
- `katsuyu_network`, `iron_guardian` ← `sage_mode` 0.50

---

*Конец файла.*
