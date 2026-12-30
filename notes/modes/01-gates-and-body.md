# Восемь Врат и временные боевые формы тела

Источник истины — исходники текущего проекта (рабочий код). Числа перепроверены по Java; `notes/*.md` и `lang/*.json` использованы только как указатели и могут расходиться с кодом (расхождения — §9).

## 0. Общие механизмы временных форм

- **Тогглы** (стойки/режимы) живут в `AddonNinjaData.getToggleAbilityData()` (набор id). Включаются через `handleCost`/`performServer`, выключаются через `handleAbilityEnded` (или `ToggleState.deactivate`).
- **`ModeBus`** — правило «одно тело — один большой режим»: при открытии одного из `MAJOR_MODES` закрываются все остальные, кроме прямых предпосылок (`tailed_cloak` ← `chakra_cloak`, `curse_seal_two` ← `curse_seal_one`, `divided_cloak` ↔ `perfect_cloak`). Список major: `chakra_cloak`, `tailed_cloak`, `divided_cloak`, `perfect_cloak`, `curse_seal_one`, `curse_seal_two`, `six_paths_mode`, `lightning_mode`. **Врата не входят** (это счётчик, а не тоггл).
- **`CloakEntry`**: при открытии плаща чакры/хвостатого (стадии 1–2) рассеиваются все клоны владельца и закрываются режимы из `MODES` (в т.ч. все додзюцу, Susanoo, Six Paths, Lightning, проклятые печати, Outer Path Armor, Otsutsuki Will), а также счётчик врат (`EightGatesAbility.close`). Совершенный плащ (стадия 3) клоны не рассеивает.
- **Освоение**: `Mastery.level(ninjaData, id)` ∈ [0,1]. Кредит за время: `MASTERY_CREDIT_PER_TICK = 1/(15·20) = 1/300` за тик, но общий темп `Mastery#PACE = 0.5` делит начисления вдвое → **30 с удержания = 1 «каст»** (было 15 с).
- **`masteryCost(ninjaData, base)`** — цена с учётом освоения.
- **Step assist** (`ModeStepAssist`): врата ≥4, Six Paths, Perfect Cloak, Susanoo → шаг 2 блока; врата 3 → 1.5 блока; врата 1–2 и прочие режимы → 1 блок.

---

## 1. Восемь Внутренних Врат (Eight Gates)

Класс `EightGatesAbility`, комбо `2323`, `ActivationType.CHANNELED`. `MAX_GATES = 8`.

### 1.1 Ввод

- **Тап** (удержание < 10 тиков, `RELEASE_HOLD_TICKS`) → открыть следующие врата (если лимит не достигнут).
- **Удержание** ≥ 10 тиков → **запечатать** все открытые врата (кроме 8-х — они не запечатываются).
- При открытии 1-х врат закрываются все додзюцу (Sharingan, Byakugan, Rinnegan, Senrigan).
- Открытие 2-х (Gate of Healing): +25% отсутствующей стамины.
- При открытии: частицы `FLAME` 10+6·gates, звук `RAVAGER_ROAR` pitch 0.6+0.05·gates.

### 1.2 Лимит по освоению и прогрессии

`ProgressionRules.maxGates(data)` — минимум трёх капов, не просто формула освоения:

| Кап | Формула | Диапазон |
|---|---|---|
| Освоение (`masteryCap`) | `clamp(1 + round(Mastery.rawLevel · 7), 1, 8)` — **собственное** освоение, без cross-mastery | 1 без освоения, 8 при полном |
| Ветка (`trainingCap`) | купленные узлы TAIJUTSU: 3→3, 6→4, 8→5, 10→6, 13→7, 16→8; меньше трёх → 2 | 2..8 |
| Боссы (`bossCap`) | `wither` → 6, `wither + ender_dragon` → 7, `wither + ender_dragon + warden` → 8, иначе 5 | 5..8 |

Поведение по конфигу/миграции: при `hardProgressionEnabled = false` действует только `masteryCap`;
для legacy-персонажа — `min(8, max(masteryCap, legacyGateCap))` (старый кап — **пол**, а не потолок, иначе мигрировавший ниже 92.86 % навсегда застревал на 7); иначе — `min(masteryCap, trainingCap, bossCap)`.
Таким образом, полное освоение **не гарантирует** 8 врат при жёсткой прогрессии: нужны ещё узлы ветки и боссы.

Процент в строке меню — **эффективное** освоение (своё + `chakra_fist` + среднее ветки GATES), поэтому при полностью прокачанных Вратах и нетронутой ветке он может стоять около 87 %, хотя `rawLevel` уже 100 %. Для лимита врат теперь читается собственное освоение: тултип строки показывает `Own Eight Gates practice` и `Gate cap`, а `/naruto debug state` — строку `gates: open=… own=…% effective=…% caps(...)`.

### 1.3 Бафы по числу врат (`maintain`, каждый тик)

| № | Название | Speed (амп.) | Jump (амп.) | Resistance (амп.) | ATTACK_DAMAGE бонус |
|---|---|---|---|---|---|
| 1 | Opening | I (0) | — | — | +15%·(0.55+0.45m) |
| 2 | Healing | II (1) | I (0) | — | +25%·(0.55+0.45m) |
| 3 | Life | III (2) | II (1) | I (0) | +40%·(0.55+0.45m) |
| 4 | Pain | IV (3) | III (2) | II (1) | +55%·(0.55+0.45m) |
| 5 | Limit | V (амп. 4) | IV (cap 3) | III (cap 3) | +75%·(0.55+0.45m) |
| 6 | View | VI (амп. 5) | IV (cap 3) | IV (cap 3) | +100%·(0.55+0.45m) |
| 7 | Wonder | VII (амп. 6) | IV (cap 3) | IV (cap 3) | +140%·(0.55+0.45m) |
| 8 | Death | VIII (амп. 7) | IV (cap 3) | IV (cap 3) | +180%·(0.55+0.45m) |

Speed: `MOVEMENT_SPEED` амп. `gates-1`; Jump: `min(gates-1,3)`; Resistance: `min(3,gates-1)`. ATTACK_DAMAGE — транзиентный модификатор UUID `3a7c1e2f-…`, имя `narutomod:eight_gates`, `MULTIPLY_TOTAL` (доля от текущего урона, а не плоская прибавка). Также: стамина +2.0 каждые 20 тиков; пыль каждые 40 тиков (с 3-х); heartbeat `WARDEN_HEARTBEAT` на 7+.

### 1.4 Защита от входящего урона

`extraDamageFactor(gates)` дополнительно к vanilla `DAMAGE_RESISTANCE`:

| Врата | factor | суммарное снижение |
|---|---|---|
| 1–5 | 1.0 | 20/40/60/80% (эффектом) |
| 6 | 0.5 | 90% |
| 7 | 0.4 | 92% |
| 8 | 0.25 | 95% |

Итоговый incoming mult / effective HP (20 HP базы): 1 → 0.8 / 25; 2 → 0.6 / 33.3; 3 → 0.4 / 50; 4 → 0.2 / 100; 5 → 0.2 / 100; 6 → 0.1 / 200; 7 → 0.08 / 250; 8 → 0.05 / 400 (Resistance уже есть с 1-х врат).

Применяется в `PlayerEvents.onGatesHurt` (игрок) и `CloneModes.mitigateBlow` (клоны, gates≥6).

### 1.5 Дрен здоровья (backlash)

Кривая P1 начисляется каждый тик (`currentDamagePerSecond`), а не по плоской таблице за 20 тиков:

```
u = min(1, m / 0.95)
divisor = 1 / (1 - u)   (врата 1-3, ∞ при u = 1 — не жгут)
        = 1 + 5u²       (врата 4-7)
        = 1 + 3u²       (8 врата)
окно = 18 * ramp * divisor
x = effectiveElapsed / (divisor * ramp)
DPS = growth * expm1(x) / divisor
total = growth * ramp * (expm1(x) - x)
```

`m` — освоение Врат; `effectiveElapsed` — время платного удержания плюс напряжение, доставшееся от
прошлых входов. С 13.12.2026 делитель свой у каждой ступени, а врата 1-3 на 95 % бесплатны: пока
открыты только они, часы и напряжение не растут. Параметры кривой
(`EightGatesAbility.GATE_RAMP_SECONDS` / `GATE_GROWTH`, индекс = врата − 1):

| Врата | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| ramp, с | 33.33 | 23.02 | 15.90 | 10.98 | 7.59 | 5.24 | 3.62 | 2.5 |
| growth | 8.6811e−9 | 1.2568e−8 | 1.8196e−8 | 2.6345e−8 | 3.8141e−8 | 5.5221e−8 | 7.9948e−8 | 1.1575e−7 |

Цели до safety на 1 HP без регена: на 0 % — 10:00 / 6:54 / 4:46 / 3:18 / 2:17 / 1:34 / 1:05 /
**0:45** для врат 1–8; на 95 % — ∞ / ∞ / ∞ / 19:46 / 13:39 / 9:26 / 6:31 / **3:00**. Окна строго
убывают: старшие Врата всегда опаснее. Первое целое HP на 1-х вратах на 0 % — ≈8:22.
На 8-х при `m = 1`: ≈0.95 HP и ≈0.095 HP/с на 150 с, 19 HP и ≈1.9 HP/с на 180 с — полоска
стоит до ≈150 с, но анимация/звук/частицы идут с первого тика. При регене 2 HP/с окно
растёт до ≈211.5 с. Источник чисел — каноническая формула и `tools/gate_forecast.py --check`.

- Дрен идёт напрямую на HP (`setHealth`), **не через damage pipeline**: игнорирует броню, resistance, absorption, chakra shield, creative. При достижении `GATE_SAFETY_HP = 1` HP врата закрываются автоматически (P0 safety); смерти от backlash нет. Внешний урон не клампится и может убить.
- Carry-остаток в `NinjaData.gateBacklashCarry` копит дробный DPS до целого HP; визуальный отклик начинается раньше движения полоски.
- **Дренаж списывается один раз в секунду, целыми HP.** Настоящая причина тряски — не звук, а сам убыток здоровья: клиентский `LocalPlayer#hurtTo` запускает hurt-анимацию (наклон камеры) на **каждое** снижение HP. Раньше `backlash` платил по одному HP столько раз в секунду, сколько было должно, и камера дёргалась несколько раз в секунду. Теперь `maintain` копит целые HP в теге `narutomod:gate_backlash_bank` и платит их одним шагом на тике `tickCount % 20 == 0`. Суммарный убыток за секунду не меняется — меняется только шаг полоски.
- **Анимация отклика не чаще раза в секунду** (`showHurtFeedback`, тег `narutomod:gate_hurt_feedback`): звук `PLAYER_HURT` и частицы `DAMAGE_INDICATOR` идут на том же секундном бите.
- **Сердцебиение на 7+ вратах** — `SoundEvents.WARDEN_HEARTBEAT` (0.25 громкость, pitch 0.85), а не `UI_BUTTON_CLICK`, который звучал как переключатель рычага.
- Лечение разрешено на всех вратах 1–8 (`PlayerEvents.livingHeal` теперь не трогает Врата). Полный запрет остаётся только у критического истощения (красная пилюля, `CRITICAL_EXHAUSTION`). Блокировка восстановления чакры/стамины, пока Врата открыты, сохранена.
- Пока открыто **платное** врата, `gateStrain += dt` (реальные секунды удержания, без деления на `1 + m`: освоение уже растягивает кривую своим `divisor`, и дополнительное уменьшение остатка делало усталость мастера почти незаметной); при первом платном тике удержания `gateStrainBaseline` фиксирует доставшийся (уже остывший) остаток, и кривая стартует с `effectiveElapsed = gateStrainBaseline + elapsed`. После закрытия остаток гаснет по `exp(-rest / gateTau)`, где `gateTau = 60 / 120 / 180 с` для тиров 1–3 / 4–5 / 6–8 (тир определяет самая глубокая достигнутая врата). С 13.12.2026 на 95 % освоения врата 1-3 бесплатны: пока открыты только они, часы и strain стоят, а strain остывает как при закрытых вратах. Естественное утреннее пробуждение обнуляет `gateStrain`. Опции: `gateStrainEnabled = true`, `gateStrainTauScale = 1.0` (множитель всех tau; `0.5` вдвое ускоряет остывание). Выключение напряжений не останавливает саму кривую.
- Часы (`gateStartedAt`, `gateElapsedSeconds`), `gateCount`, `gateDPS` и напряжение session-only: синхронизируются клиенту через `serializeSyncNBT()`, но **не пишутся в сохранение мира**; после релога Врата стартуют свежо.
- Backlash идёт через `setHealth`, минуя damage pipeline, поэтому щит/броня/сопротивление его не поглощают; тип урона `GATE_BACKLASH` удалён.

### 1.6 Техники Врат

| Техника | Комбо | Треб. врат | Дальность/радиус | Урон | Стамина | КД (тики/с) | Прочее |
|---|---|---|---|---|---|---|---|
| Дневной тигр (`gate_tiger`) | `313` (в Вратах) | ≥4 | снаряд по взгляду до 36 блоков, взрыв радиусом 4.5 | 50·scale или 7.5%·scale maxHP (цель), половина (соседи) | 40 (masteryCost) | 300 / 15 с | не требует цели; отбрасывание 2.8 + подъём; не ломает блоки |
| Утренний павлин (`gate_peacock`) | `122` (в Вратах) | ≥3 | рывок к цели до 18 блоков, соседи в 2 блоках | 8 ударов: 3.0·scale физ + 3.0·scale маг + 4.5%·scale maxHP (цель), 30% (соседи) | 35 (masteryCost) | 240 / 12 с | без цели — рывок вперёд на 8 блоков; без Weakness |
| Вечерний слон (`gate_elephant`) | `321` (в Вратах) | ≥6 | 3 волны: радиус 8, 9, 10 (интервал 5 т) | каждая волна: 24·scale или 4%·scale maxHP | 50 (masteryCost) | 400 / 20 с | отбрасывание 2.0 + подъём 0.8; HP −12%..−5% maxHP (mastery), не ниже 1; не ломает блоки |

`techniqueScale = (0.65+0.35m)·(1+0.10·(gates-1))`.

### 1.7 Удары в ближнем бою под вратами

`EightGatesAbility.onHit(striker, caster, target, source)` только для **прямого удара телом** (gates>0):
- `isHandBlow`: `source.getDirectEntity() == source.getEntity() == striker` и тип `PLAYER_ATTACK`/`MOB_ATTACK`/`MOB_ATTACK_NO_AGGRO`. Шипы (`THORNS`), огонь, стрелы, ауры, отражения и прочий урон «с зачётом кастеру» не считаются ударом руки: ни толчка, ни burst, ни стамины.
- Стамина `1.0 + 0.5·gates`. Если не хватает — burst этого удара отменяется, врата остаются открытыми (сообщения `out_of_stamina` нет). Для клонов — `useCloneStamina`, при отказе удар отменяется.
- Отбрасывание `knockbackFor(gates)` + подъём `liftFor(gates)` — на каждом ударе рукой.
- Частицы CRIT/FLAME и звук (EXPLODE при gates≥4, RAVAGER_ROAR при 8) — не чаще раза в секунду (тег `narutomod:gate_hit_feedback`); сам урон/толчок это не отменяет.
- `extraDamageOnWall`: если цель после толчка упрётся в стену within `wallCheckFor(gates)` блоков → урон `min(wallBonusFor(gates), wallCapFor(gates)·maxHP)` (min 1), тип magic, через KillCredit.

`landingShockwave(player, gates)` при gates≥5: радиус 1.5+0.5·(gates-4) (5→2.0, 8→3.5), урон 3+2·(gates-4) (5→5, 8→11) всем вокруг (кроме союзников/себя), отбрасывание 0.6·(gates-3), подъём 0.45.

### 1.8 Освоение

- `recordMastery` пустой (тап не засчитывается).
- Кредит в `maintain()`: `recordMasteryCredit(EIGHT_GATES, MASTERY_CREDIT_PER_TICK)` только если `inUse(player)` (движение/прыжок/плавание/замах). Стояние на месте не учится.

### 1.9 Взаимодействия/ограничения

- Врата **не дают бонуса к урону техник** (`ModeDamageEvents`: «Eight Gates: no technique damage boost (taijutsu only)»). Только melee ATTACK_DAMAGE.
- **Открытые врата занимают всё тело.** На тике открытия любой врата `ModeSynergyRules.closeAllForGates` снимает все мажорные тела (`ModeBus`), глаза (`AbstractDojutsuAbility.eyes()`), aux-линии (Гудодама/Сусаноо/Кагуцути) и `GATE_RIVALS`; **Режим Мудреца не снимается** (с 15.12.2026: `endForGates` удалён, `gatesAllowToggle` пропускает `sage_mode`, оба состояния сосуществуют). Пока `gateCount > 0`, `ModeSynergyRules.gatesAllowToggle` отказывает в старте телесных/глазных/aux-стоек (сообщение `jutsu.fail.gates.body`); закрытие врат возвращает доступ. Техники врат — касты, а не стойки, поэтому правило их не касается.
- `LeapAbility`: при gates≥6 прыжок разрешён не с земли; при gates>0 прыжок бесплатный.
- `ModeStepAssist`: gates≥4 → шаг 2 блока, gates 3 → 1.5 блока, gates 1–2 → 1 блок.
- Клоны наследуют gates (guard растёт на `gates·(2.5+1.5m)`; удары клонов получают meleeBonus; stamina тратится из пула клона).
- Death очищает врата (`PlayerEvents`: `EightGatesAbility.close` при смерти).

---

## 2. Проклятая печать (Curse Seal) 1/2

`CurseSealOneAbility` (комбо `3223`), `ActivationType.TOGGLE`, `Ability.Retoggle`. `CurseSealTwoAbility` (комбо `-1`, открывается повторным нажатием первой, если разблокирована вторая).

### 2.1 Печать I

- **Открытие**: 30 чакры (masteryCost) + 4 HP (magic damage, броня/absorb могут смягчить; цена HP падает 4→2 по освоению). Дальше — кривая `ModeResourceCurve`: база `0.09 %` + рампа `0.009 %/с²` максимума чакры (было `0.08` / `0.003` до 13.12.2026). Окно на 0 освоения при пуле 500 и регене 10/с — **≈7:50** (`mode_forecast.py --modes curse_one --mastery 0 --max 500 --regen 10`), при 836/10 — ≈5:20; раньше было ≈17:40. `CHAKRA_REGEN_DELAY = 10`.
- **Бафы** (амп. 0, длительность 400, каждые 20 тиков): `DAMAGE_BOOST`, `MOVEMENT_SPEED`, `DAMAGE_RESISTANCE`.
- **Лечение**: factor 0.5 → 0.75 по освоению (`ModeSealEvents.onLivingHeal`, `CurseSealOneAbility#healingFactor`).
- **Маркер** `UNTIL_TAG = "narutomod:curse_seal_one_until"`, grace 10 тиков.
- **Освоение**: кредит `MASTERY_CREDIT_PER_TICK` в `performServer` (ношение).
- **Retoggle**: повторное нажатие (без shift) при разблокированной второй стадии → включает `CURSE_SEAL_TWO`.
- **Закрытие**: снимает маркер и бафы. **Shift + нажатие закрывает печать сразу, обе стадии**
  (`Ability.ShiftCloses`): стадия II остаётся без стадии I и снимается своим тиком. Модификатор
  идёт в пакете нажатия (`Retoggle#onRetoggle(..., shift)`), потому что комбо `3223` одиночное и
  базовый пакет его не несёт; клиентский `ComboModifierMixin` отправляет Shift-нажатие
  аддон-пакетом с `shift=true`. Серверный `player.isShiftKeyDown()` — только резерв базового пути.

### 2.2 Печать II ( поверх I)

- Требует активную печать I (`UNTIL_TAG > now`), иначе отказ `jutsu.fail.curse_seal.one.required`.
- Upkeep по кривой `ModeResourceCurve` (0.10 %/с + 0.004 %/с·s, tau 90) + истощение голода 0.05/тик, к мастерству 0.025 (`CurseSealTwoAbility#hungerPerTick`).
- **Бафы** (амп. 1): `DAMAGE_BOOST`, `MOVEMENT_SPEED`, `JUMP`.
- **Полёт**: creative flight (mayfly) пока не shift; shift → спуск (releaseFlight). Сохраняет/восстанавливает предыдущий mayfly/flying.
- **Лечение**: factor 0.25 → 0.5 по освоению.
- **Освоение**: кредит `MASTERY_CREDIT_PER_TICK`.

### 2.3 Взаимодействия

- ModeBus: `curse_seal_two` зависит от `curse_seal_one` (оба могут быть активны).
- При открытии плаща чакры (CloakEntry) печати закрываются.
- ModeDamageEvents: печать I или II даёт множитель урона техник ×1.75.
- ModeStepAssist: печать I/II → шаг 1 блок.
- CloneModes: guard печати I = 4+4m, II = 8+8m; healingFactor для клонов 0.5/0.25.

---

## 3. Режим молнии (Lightning Mode)

`LightningModeAbility`, комбо `2231`, `ActivationType.TOGGLE`.

- **Upkeep**: базовая 0.07 чакры/тик; ×3 если не гроза (`level.isThundering()`). Ранний множитель `2.0` при m=0, снижается до 1.0 к m=0.25 (`UPKEEP_SETTLES_AT`). После — только скорость растёт.
- Формула: `cost = base·(1 + 1·(1 - min(1, m/0.25)))`.
- **Speed**: `MOVEMENT_SPEED` MULTIPLY_TOTAL, бонус 0.5 + 1.5·m (x1.5→x3), квантование 0.05.
- **Маркер** `UNTIL_TAG = "narutomod:lightning_mode_until"`, grace 10.
- **Ответный разряд** (`ModeSealEvents.onLivingHurt`): если по кастеру бьют в melee (direct entity == attacker, дистанция ≤4) — разряд 4.0 magic damage, КД 20 тиков (`ZAP_READY_TAG`). Засчитывается через KillCredit.
- **Вода гасит**: `isInWaterOrRain` или `ElementalStates.isWet` → режим снимается, сообщение `jutsu.lightning_mode.wet`.
- **Освоение**: кредит `MASTERY_CREDIT_PER_TICK`.
- ModeDamageEvents: Lightning Mode не даёт множителя урона техник (нет в списке).
- CloneModes: guard 5+5m; speed-модификатор клона 0.5+1.5m; ответный разряд у клона 4.0.

---

## 4. Пьяный кулак (Drunken Fist)

`DrunkenFistAbility`, комбо `332`, `ActivationType.TOGGLE`.

- **Вход**: требует «пьянство» (`SakeItem.DRUNK_TAG > now`) и эффект `CONFUSION`. Проверяется в `canStartToggle` и `handleCost`.
- **Upkeep**: 0.15 стамины/тик (masteryCost).
- **Speed**: +0.05 `MOVEMENT_SPEED` ADDITION.
- **Nausea**: `CONFUSION` длительность 200, обновляется каждые 10 тиков.
- **Маркер** `UNTIL_TAG = "narutomod:drunken_fist_until"`, grace 5.
- **Уклонение/промах** (`TechniqueMarkEvents.onLivingHurt`): входящий урон по кастеру отменяется с шансом 25% (0.25); собственная атака кастера отменяется с шансом 15% (0.15).
- **Освоение**: кредит `MASTERY_CREDIT_PER_TICK`.
- Lang говорит «один из семи» (1/7 ≈ 14.3%), код 15% — небольшое расхождение.

---

## 5. Покров Самехады (Samehada cloak)

`SamehadaItem`, поднимается sneak+ПКМ (требует unlock `mechanic:samehada_art`). Не техника, а предмет.

- **Топливо**: `chakra_eaten` на стаке (макс 2500). Урон меча растёт до +15 при полном запасе, но **в покрове урон от запаса = 0**.
- **Поднятие**: требует >0 запаса и отсутствие lockout (5 мин = 6000 тиков после снятия).
- **Upkeep**: 50 чакры/сек (2.5/тик), под водой 25/сек (1.25/тик). При ≤ perTick запаса — покров гаснет.
- **Регенерация владельца**: +50 чакры/сек + 1 природной энергии/тик.
- **Эффекты** (амп. 0, 400 т, обновление каждые 10 т): `DAMAGE_BOOST`, `MOVEMENT_SPEED`, `REGENERATION`, `WATER_BREATHING`, `DOLPHINS_GRACE`.
- **Сытость в покрове**: каждые 100 тиков (5 с) вешается `MobEffects.SATURATION` на 1 тик — ванильный эффект мгновенный и даёт +1 голода/+2 насыщения. Еда идёт из того же «съеденного» запаса, отдельного топлива не требует.
- **Эффекты восстанавливаются** при снятии (SuppressedEffects).
- **Кормление** (удар по любой жертве; мирные — Animal/WaterAnimal/AmbientCreature/AbstractVillager — получают полный шанс, враждебные 35 % от него): шанс 20 % + 80 %·mastery; +2 голода +0.6 saturation (при mastery≥0.95 — saturation = foodLevel). Кредит 0.5 за кормление. Mastery `samehada_feeding` (осваивается вдвое медленнее).
- **Bite**: 25–100 чакры за удар (25 + 0.15·maxHealth жертвы), владелец получает 30%.
- **Lockout**: 5 минут после снятия.

Расхождение lang: «Лечит 0.5 HP за удар, 1.0 HP при цепочке 10» — в коде лечения нет (только голод/насыщение).

---

## 6. Пилюли Акимичи (Akimichi Pills)

`AkimichiPillItem`, три типа. Общее: кулдаун 60 с (1200 тиков) на все пилюли.

| Тип | Эффект | Длительность | Побочный эффект |
|---|---|---|---|
| Spinach (зелёная) | `DAMAGE_BOOST` амп. 1 | 60 с | через 60 с — `CONFUSION` 10 с (200 тиков) |
| Curry (жёлтая) | `DAMAGE_BOOST` амп. 3 | 30 с | HP ×0.5 |
| Chili (красная) | `DAMAGE_BOOST` амп. 9 + полёт | 10 с | после окна: HP=1, `CRITICAL_EXHAUSTION` 30 с (скорость −35%, урон −50%) |

- Красная пилюля сохраняет/восстанавливает mayfly/flying; пока активна — mayfly=true, flying=true.
- `CRITICAL_EXHAUSTION` запрещает всю регенерацию (`PlayerEvents.livingHeal` amount=0).
- Lang: tooltip говорит +100%/+300%/+1000% урона — код использует vanilla Strength амплитуды (амп. 1/3/9), множители vanilla отличаются от процентов в lang.

---

## 7. Другие временные боевые формы (краткие карточки)

### 7.1 Режим Мудреца (Sage Mode)

`SageModeAbility`, комбо `2332`. Instant, `isMenuControllable=true`. Требует `NarutoConfig.sageModeEnabled`.

- Вход: ≥50 природной энергии (уменьшается узлом `SAGE_ENTRY`); re-entry lockout 3 мин (beginner) → 30 с (master) после dry-pool; 15 с после добровольного выхода.
- Расход: кривая `SAGE` `0.04 %` базы / `0.00007111 %/с²` рампа с множителем новичка `120·(1−m)^5 + 1`. 100 энергии ≈ 20.8 с (beginner), ≈240 с при m=0.4, ≈1500 с (25:01) (master).
- Реген: чакра +0.15..+0.5/тик, стамина +2.0/сек (если `sageBuffsEnabled`).
- Перки по mastery: speed (0.6), strength (0.15/0.6), resistance (0.35), jump (0.5), регенерация (0.5, 0.4 HP каждые 4 тика).
- Тело: exhaustion=0, saturation=0; очищение негативных эффектов каждые 40 тиков (по одному); senjutsu perception 15 блоков (монстры светятся) каждые 20 тиков.
- Reach +1.0 (ForgeMod.ENTITY_REACH) если `sageKataEnabled`.
- Первые 3 раза при опустошении пула — превращение в лягушку на 60 с, обнуление всех пулов и снятие всех стойк.
- Освоение: кредит `MASTERY_CREDIT_PER_TICK` в `maintain()`.

### 7.2 Режим Шести Путей (Six Paths Mode)

`SixPathsModeAbility`, комбо `3312`, `ActivationType.TOGGLE`, КД 6000 т (5 мин). Требует активный `RinneganAbility` **или** `TenseiganAbility` (и включённый конфиг выбранного глаза).

- Вход: 100 природной энергии (75 при открытом Мудреце, разовый расход), +100 чакры (`BONUS_CHAKRA`), stamp `UNTIL_TAG` +1200 т (1 мин).
- Upkeep: растущая кривая `ModeResourceCurve` `0.28 / 0.0555`, tau 180 с (плоских 1.0 чакры/тик больше нет).
- Орбы Истины: 0..8 (2 base + mastery), восстанавливаются по 1 каждые `orbRegenIntervalTicks` (10 с → 3 с по освоению режима; вне этого файла — `SixPathsEvents`).
- Эффекты/иммунитеты/броня/урон/скорость/сопротивление/вес — в `SixPathsEvents` (не в этом классе). Lang: «броня, урон, скорость, сопротивление и неподъёмный вес, полёт, заживление, очищение и иммунитет к падению, лаве, утоплению и застреванию».
- ModeDamageEvents: множитель урона техник ×4 (максимальный).
- Закрытие: КД 5 мин только если режим реально открылся (`hasStarted`).

### 7.3 Плащи (Chakra/Tailed/Divided/Perfect)

| Плащ | Комбо | Открытие | Upkeep (чакра/тик) | Бафы/модификаторы |
|---|---|---|---|---|
| Chakra Cloak | `2121` | 25 | 0.5 | +8 брони, +4 урона, unarmed attack speed cap 1.5, Speed I, Resistance I, Regen I, Damage Boost I, невидимость (снимает GLOWING); не оставляет места другим техникам |
| Tailed Cloak | `3231` | 40 (поверх chakra) | 0.6 | +16 брони, Damage/Speed/Jump/Dig Speed I, хвост-замах (8–16 урона, радиус 3–5) каждые 20 т, рёв каждые 100 т (GLOWING врагам 8 бл) |
| Divided Cloak | `2131` | 20 (требует vessel) | 0.2 | +2..+4 брони, +1..+2 урона, +0.05..+0.10 speed (MULTIPLY_TOTAL), Regen I; делится с союзниками в 15–30 бл: resistance/strength/speed/regen, +100 max chakra, ускоренное восстановление чакры |
| Perfect Cloak | `2133` | 80 (vessel ≥40) | 1.0 + 1 vessel/5 с | +10 урона, Speed II, Resistance III, Jump II, Haste II, Regen II; две руки чакры каждую секунду (12–24 урона, радиус 3–5), добивание обычных монстров (≤40 HP), wall-bonus |

- ModeBus: tailed зависит от chakra; divided ↔ perfect (оба могут быть активны).
- CloakEntry: chakra/tailed рассеивают клоны и закрывают режимы; perfect — не рассеивает клоны.
- ModeDamageEvents множители: perfect ×3, divided ×2.5, tailed ×2.0, chakra ×2.0.

### 7.4 Тело Орочимару (Orochimaru Body)

`OrochimaruBodyAbility`, комбо `2321`, instant.

- Стоимость: половина текущей чакры (после скидок освоения и дерева); нужен запас не меньше 10 % максимума.
- Эффект: снимает огонь, Amaterasu, poison, wither, замедление; **полное лечение**; `DAMAGE_RESISTANCE`
  амп. 4 на 5–30 с по освоению. Маркер `SHELL_UNTIL_TAG`.
- Сбрасывает напряжение режимов, врат, общее и Шарингана **частично**: освоение снимает 10 % текущего
  напряжения на старте и 75 % на полном освоении, повторные применения перемножаются
  (`NinjaData#relieveStrainFraction` + `SharinganAdvancedEvents#relieveStrain`). **Обнуляет сенин-ману**
  и закрывает Режим Мудреца без штрафа жабы (`SageModeAbility#shedForNewBody`). Сенин для активации
  не требуется.
- КД 180 с → 90 с при полном освоении (своя формула, затем скидка узлов дерева и /5 в Шести Путях).

### 7.5 Чакра-щит (Chakra Shield) — не режим тела, но связан

`ChakraShieldAbility` — пул щита (`shieldPoints`), тратится до HP. Backlash врат не щитится. Toughness +8 при mastery ≥0.8. (Подробности — в `notes/techniques.md`.)

---

## 8. Расхождения lang/описаний с кодом

| # | Источник | Утверждение | Код | Вердикт |
|---|---|---|---|---|
| 1 | ru/en `narutoaddon:eight_gates.desc` | «7 врат на полном освоении дают +24 урона» | `meleeBonus`: 7 врат base 24 · (0.55+0.45·1)=24 | совпадает |
| 2 | en `gate_peacock.desc` | не указан КД | КД 400 т (20 с) | пропущено в lang |
| 3 | ru `gate_peacock.desc` | «2,0 физ + 2,5 маг (×8)» | `PHYSICAL_PER_HIT=2.0`, `MAGIC_PER_HIT=2.5`, `HITS=8`, масштаб `techniqueScale` | совпадает (масштаб не указан) |
| 4 | en `gate_tiger.desc` | «30 damage, half within 4 blocks» | 30·scale / 15·scale, radius 4 | совпадает (масштаб не указан) |
| 5 | ru/en `drunken_fist.desc` | «один из семи ударов мимо» | шанс промаха 0.15 (≈1/6.7) | расхождение (15% vs 1/7) |
| 6 | ru/en `samehada.leech` | «0.5 HP за удар, 1.0 при цепочке 10» | в коде лечения нет | расхождение (ложное утверждение) |
| 7 | ru/en pill tooltips | «+100%/+300%/+1000% урона» | Strength амп. 1/3/9 (vanilla множители другие) | расхождение формулировки |
| 8 | ru `perfect_cloak.desc` | «Скорость II, Сопротивление III, Прыжок II, Спешка II, Регенерация II, +10 урона» | код: Speed II (амп. 1), Resistance III (амп. 2), Jump II (амп. 1), Haste II (амп. 1), Regen II (амп. 1), +10 damage | совпадает (амплитуды 1/2/1/1/1) |
| 9 | ru `chakra_cloak.desc` | «четыре брони и два урона» | +8 armor, +4 damage | совпадает |
| 10 | ru `eight_gates.desc` | «при полном освоении восьмые врата достигают 1 HP примерно за 180 секунд» | `currentDamagePerSecond`: экспонента `growth·expm1(x)/(1+3m)` | совпадает с `gate_forecast.py --check` (180 с при m=1). |
| 11 | en `eight_gates.desc` | «at full mastery the eighth reaches 1 HP in about 180 seconds» | то же | совпадает с `gate_forecast.py --check`. |
| 12 | ru/en `six_paths_mode.desc` | «до 2–8 сфер Истины … по одной за 10 с (3 с на полном)» | `BASE_ORBS=2`, `MAX_ORBS=8`, `orbRegenIntervalTicks` 200→60 | совпадает |

Примечание по #10: дробный DPS начисляется каждый тик и копится в `gateBacklashCarry` до целого HP.
Источник истины — `currentDamagePerSecond`/`totalDamage` и `tools/gate_forecast.py --check`.

---

## 9. Исправления комбо (по ComboLayout.java)

Исправлены неверные комбо/подписи клавиш (источник — `abilities/ComboLayout.java`, а не `defaultCombo()` классов):

- Eight Gates: `1233` → `2323`
- Gate Tiger: `1333` → `2113` → `313` (контекстно при открытых Вратах; вне Врат `313` — Бьякуган)
- Curse Seal I: `11123` → `3223`
- Lightning Mode: `2231` (без изменений), удалена расшифровка `C C B C A B`
- Drunken Fist: `112` → `332`
- Sage Mode: `331` → `2332`
- Six Paths Mode: `21333` → `3312`
- Chakra Cloak: `1212` → `2121`
- Tailed Cloak: `31213` → `3231`
- Divided Cloak: `21131` → `2131`
- Perfect Cloak: `32111` → `2133`
- Orochimaru Body: `2321` (без изменений), удалена расшифровка `C C B C A B`
- Gate Peacock: `1332` → `122` (контекстно при открытых Вратах; вне Врат `122` — Шаринган)
- Gate Elephant: `1331` → `321` (контекстно при открытых Вратах; вне Врат `321` — Риннеган)

Удалены все буквенные расшифровки вида `V B B B`, `C C B` и т.п.

*Файл исправлен только в части комбо/подписей и дрена; Java и конфиги не менялись.*
