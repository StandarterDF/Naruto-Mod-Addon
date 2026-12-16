# Аудит баланса режимов (исторический снимок)

> **Исторический снимок 25.11.2026.** Числа ниже фиксируют состояние аудита на эту дату и не являются
> текущим справочником. Актуальные значения режимов — в `notes/modes/` и `notes/mode-comparison.md`.

Дата: 25.11.2026. Объект: все режимы, стойки, трансформации и устойчивые боевые формы аддона Naruto (Minecraft 1.20.1 / Forge). Источники: `notes/mode-comparison.md`, `notes/modes/01..08`, перепроверка по Java-коду (`src/main/java/com/sekwah/narutoaddon/`). Изменения Java/ресурсов **не вносились** — только диагноз. Актуализация 27.11.2026: гейт Шести Путей теперь допускает Риннеган или Тенсейган; остальные числа ниже — снимок аудита 25.11.2026.

## 1. Метод и база

- Числа из `notes/modes/08-mode-metrics.md` перепроверены по классам `EightGatesAbility`, `ChakraCloakAbility`, `TailedCloakAbility`, `PerfectCloakAbility`, `DividedCloakAbility`, `SageModeAbility`, `SixPathsModeAbility`, `LightningModeAbility`, `SharinganAbility`, `RinneganAbility`, `ByakuganAbility`, `DharmaEyeAbility`, `TenseiganAbility`, `SenriganAbility`, `KamuiPhaseAbility`, `GudodamaFormAbility`, `ModePower`, `ModeBus`, `ToggleState`, `SixPathsEvents`, `TailedBeastEvents`, `AbilityUnlocks`, `Skill`.
- База: 20 HP, 0 брони, 4.0 взмаха/с, m = 1.0, цель-манекен 20/100 HP. См. `08 §1–2`.
- Выводы ниже — диагноз, **не** финальные числа правок.

## 2. Сильные и слабые режимы по ролям

### 2.1 Single-target sustained DPS (`08 §3.1`, `mode-comparison §4.1`)

| Роль | Лидеры | Аутсайдеры |
|---|---|---|
| S (≥80) | Гудодама-форма 205.2 (орб-лимит), Врата 8 132, Врата 7 100 | — |
| A (50–79) | Совершенный плащ 79.0, Шесть Путей 70.2, Хвостатый 71.0, Врата 6 60, Плащ чакры 54.4 | — |
| B (30–49) | Врата 5 44, Режим Мудреца 32.2 | — |
| C (15–29) | Печать II 28, Самехада 16, Печать I 16, Тенсейган 16 | — |
| D (<15) | Разделённый 8.8–13.2, Молния 8.4, Бьякуган 4–8, Дхарма 4–36 (по размеру), Шаринган/Риннеган/Сенриган/Камуи-фаза/Сусаноо/Внешняя броня 4, Пьяный кулак 3.4 | — |

Классы: `EightGatesAbility#meleeBonus` (урон врат), `PerfectCloakAbility` (+10 damage), `SixPathsModeAbility` (+6..+12), `GudodamaFormAbility` (+6 damage, +4 attack speed).

### 2.2 Выживаемость (`08 §22`, `mode-comparison §4.4`)

- S (∞/очень высокая): Камуи-фаза (∞, иммунитет), Врата 8 (400 eff. HP), Врата 7 (250), Шесть Путей (иммунитеты + реген 15/с + totem).
- A: Врата 6 (200), Совершенный (50 + реген 0.8), Внешняя броня (40 + отражение), Тенсейган (28.6), Сенриган (судьба 1/30 мин).
- B/C: большинство глаз и плащей 20–26.7 eff. HP.

### 2.3 Утилита/контроль (`mode-comparison §4.5/4.7`)

- S утилита: Сенриган (Looting III, Fortune III, скидка, Freecam, World Dominion, Deathstep и т.д.).
- S контроль: Риннеган (цепи amp 6, тюрьма, Чибаку), Дхарма (banish, armor collapse, pin 30 с, sewing lock).
- Режимы без бонусного DPS (Шаринган, Риннеган, Сенриган, Бьякуган, Дхарма базовый, Камуи-фаза, Сусаноо, Внешняя броня) держатся на контроле/выживании, а не на уроне.

## 3. Перекосы доступности и силы

### 3.1 Дешёвая защита vs дорогая атака

- Камуи-фаза: upkeep 0.75→0.15 чакры/тик, полный иммунитет к обычному урону, noPhysics, полёт. Требует только Шаринган (`KamuiPhaseAbility#canStartToggle` → `SharinganAbility.isActive`). Цена входа — только Шаринган; нет урона, но защита дешевле любой атаки. `08 §17`.
- Совершенный плащ: 96 AoE на 4 цели + 79 sustained + 50 eff. HP + реген 0.8, но требует сосуд ≥40 (`PerfectCloakAbility#canStartToggle`, `MIN_INTEGRITY = 40`) и upkeep 1.0 + 1 сосуд/5 с. Поздний доступ.
- Шесть Путей: 70.2 DPS + 15 HP/с + иммунитеты + totem, но вход 100 сенина + Риннеган или Тенсейган + scroll + узел 120 очков (`Skill` line 806, `AbilityUnlocks` lines 271–276). Поздний, но совмещает танк и DPS.

### 3.2 Ранняя игра vs поздняя

- Ранние: Плащ чакры (25 чакры, 0.5/тик), Печать I (30+4 HP), Молния, Врата 1–2 (бесплатный бафф скорости/урона без дрена). `mode-comparison §13`.
- Поздние: Шесть Путей, Совершенный, Гудодама-форма, Риннеган, Тенсейган, Дхарма, Сенриган. Стоимость веток: Шесть Путей ≈ 40+46+52+64+60+120 = 382 очка (`Skill` lines 793–817) + ветка Риннегана или Тенсейгана; Дхарма ≈ 24+48 + 6×(24–28) ≈ 200+; Тенсейган ≈ 24+48 + 8×24 ≈ 260+; Сенриган ≈ 24+26+48 + 7×(26–34) ≈ 300+.

### 3.3 Неравномерная стоимость глаз

- Все глаза стоят 48 очков за узел (`Skill` lines 644, 690, 826, 910), но upkeep разный: Шаринган 0.35, Бьякуган 0.4→0.1, Риннеган 0.5, Сенриган 0.3, Дхарма 0.4, Тенсейган 0.8 (`08 §11/13/15/16`). Тенсейган — самый дорогой глаз по upkeep при сопоставимой/меньшей силе.

## 4. Дхарма и Тенсейган — явно слабые/недооценённые ветки

### 4.1 Дхарма (`DharmaEyeAbility`, `SizeShiftAbility`, `SizeExpansionAbility`)

- Sustained DPS: 4..36/с в зависимости от размера (scale 1..5): `ATTACK_DAMAGE = (scale-1)*2` → при scale 5 +8 урона → 9/удар × 4 = 36/с (`08 §14`). Upkeep 0.4/тик.
- Нет base resistance: входящее ×1.0, адаптация к типу урона ×0.5 только при повторном ударе того же типа в течение 10 с (`DharmaWheel`, `08 §14`). Eff. HP 20 (40 после адаптации).
- Мобильность: скорость `sqrt(scale)` (scale 5 → +124%), reach +2 (Size Expansion), но Size Expansion снижает скорость на 35% (`08 §23`).
- Утилита высокая (Sewing Pocket, Space Drill, banish, armor collapse, pin, cube summon), но боевой DPS уступает даже Тенсейгану (16/с) на базовом размере и требует рискованного scale 5 с огромным хитбоксом.
- Классы: `DharmaEyeAbility`, `SizeShiftAbility`, `capabilities/size/EntitySize`.

### 4.2 Тенсейган (`TenseiganAbility`, `OrbShotAbility`, `FleshRuptureAbility`)

- Sustained DPS: 16/с (Strength I), upkeep 0.8/тик — самый высокий среди глаз (`08 §15`).
- Выживаемость: входящее ×0.7 → 28.6 eff. HP, реген сфер 1/100 т (до 6). Сферы блокируют атаки сзади.
- Burst: Gravity Well 4+12, Gravity Press 6 + Slowness V, Flesh Rupture 10%→75% текущего HP (очень сильный против HP-танков), Orb Shot (10+15·m)×power.
- Требует изученный Бьякуган (`AbilityUnlocks` line 82: `require("ability:tenseigan", "ability:byakugan")`).
- Диагноз: высокая цена (0.8/тик) при сопоставимой с Sharingan (0.35/тик, 22.2–26.7 eff. HP) защите; sustained DPS 16/с уступает Шести Путям (70.2) и Совершенному (79). Ценность — в burst/гравитации/полёте, а не в sustained.

## 5. Возможные аутлайеры

### 5.1 Шесть Путей (`SixPathsModeAbility`, `SixPathsEvents`)

- DPS 70.2/с + реген 15 HP/с + иммунитеты (лава, утопление, падение, удушье) + технический урон ×0.5 + защита от смерти за 1 орб (`08 §10`, `SixPathsEvents` lines 441–449).
- ModePower +0.35 (кап +250 %, множитель до ×3.5) → масштабирует и melee, и техники (`ModePower` lines 36, 59–60).
- Совмещает танкование и DPS; требует активный Риннеган или Тенсейган (закрытие выбранного глаза закрывает режим на следующем тике).
- Доступность: поздняя (100 сенина, scroll, узел 120 очков).

### 5.2 Гудодама-форма (`GudodamaFormAbility`, `SixPathsEvents`)

- DPS 140.4..205.2/с (с Шестью Путями): +6 урона, +4 attack speed (swing 4→8), +2 knockback, ModePower +0.35 (`08 §18`, `GudodamaFormAbility` lines 52–58).
- Входящее: ×0.8 (форма) на melee; на технический урон дополнительно ×0.5 от Шести Путей (`SixPathsEvents` lines 451–455).
- Стоимость: 1 орб/5 с при регене 1 орб/10 с → нетто-дрен; при активной форме max орбов снижается на 2 (`SixPathsEvents` lines 143–145).
- Burst: взрыв 4.0 при ударе радиус 2 (`08 §24`).

### 5.3 Камуи-фаза (`KamuiPhaseAbility`)

- Полный иммунитет к обычному урону, noPhysics, проход сквозь блоки, полёт speed 0.04. Upkeep 0.75→0.15 (`08 §17`).
- Не является major-режимом (`ModeBus` не включает `kamui_phasing`) → стакается с body-mode (например, Совершенный плащ: 79 DPS + 96 AoE + иммунитет).
- Требует Шаринган (`KamuiPhaseAbility#canStartToggle`).

### 5.4 Совершенный плащ (`PerfectCloakAbility`, `TailedBeastEvents`)

- 79 sustained + 96 AoE на 4 цели + 50 eff. HP + реген 0.8 + wall-bonus 50% HP цели (`08 §8`).
- Auto-arms 12..24 урона каждые 20 т, до 4 целей (`PerfectCloakAbility#armDamage`, `TailedBeastEvents#strikeWithArms`).
- Требует сосуд ≥40, upkeep 1.0 + 1 сосуд/5 с.

### 5.5 Врата (`EightGatesAbility`)

- DPS 132 (gate 8) при дрене 0.9 HP/20 т → автозакрытие на 1 HP за ≈21.1 с (`08 §3.2`); лечение запрещено при 6–8 (`08 §3.5`).
- Gate 8 доступен только при m ≥ ~0.93 (лимит `1 + round(m·7)` = 8) (`08 §9`).
- Gate 3 на мастере не жжёт HP (0), но на m=0 жжёт 0.05/20 т.
- ModePower не включает Врата (они масштабируют свои удары сами), но `TailedBeastEvents#onLivingHurt` добавляет +1 урона при gate ≥7 к любому урону (`08`/код line 344).

### 5.6 Сенриган (`SenriganAbility` + toggle'ы)

- Upkeep 0.3/тик (самый дешёвый глаз), DPS 4, но utility S-тир (`mode-comparison §4.7`).
- Evasion: снаряды проходят сквозь, взрывы поглощаются, рукопашной урон вдвое (`08 §16.1`).
- Freecam: тело неуязвимо (кроме void/kill) за 2.0/тик.
- Отмена судьбы: 1 раз/30 мин (`08 §16`).
- Не major-режим → стакается с body-mode; Evasion halves incoming melee on top of body-mode resistance.

## 6. Ошибки единиц, двойного учёта, неверных гейтов

### 6.1 Несогласованные источники "active" для ModePower

- `ModePower` использует `PerfectCloakAbility.isActive(player)` (persistent `UNTIL_TAG`), `TailedCloakAbility.isActive(player)` (persistent), `ChakraCloakAbility.isActive(player)` (persistent), `DividedCloakAbility.isActive(player)` (persistent), но `SixPathsModeAbility.isActive(caster)` (ToggleState + persistent `UNTIL_TAG`) и `ToggleState.isActive(data, SageModeAbility.ID)` / `SusanooKagutsuchiAbility.isActive(data)` (`ModePower` lines 51–81).
- Плащи отвечают `isActive` только по persistent-метке `UNTIL_TAG > gameTime`, без проверки toggle-set. При рассинхроне (метка жива, стойка снята, или наоборот) ModePower может добавить/не добавить бонус неверно.
- Классы: `PerfectCloakAbility#isActive` (lines 298–301), `ChakraCloakAbility#isActive` (lines 242–244), `ModePower#bonus`.

### 6.2 Авто-руки/хвосты НЕ масштабируются ModePower; инфлятор — помеченные auto-burst

- `TailedBeastEvents#strikeWithArms` и хвост чакра-плаща бьют через `player.damageSources().magic()` (`TailedBeastEvents` lines 233–234, 267). У этого источника нет сущности-аттрибутора, поэтому `CloneModes.casterOf(null)` — null и `ModePowerEvents#onLivingHurt` (lines 31–49) выходит до умножения. Авто-DPS 24 / 6 / 16 уже итоговый до брони; прежние 30.0 / 6.6 / 20.0 были ошибочной оценкой, а не скрытым множителем.
- Реально ModePower умножал три взрыва по площади с атрибутором `playerAttack(player)`: Гудодама (`SixPathsEvents#onGudodamaHit`, line 510), метеорит Тенсейгана (`TenseiganPassiveEvents#strikeMeteor`, line 263), сплэш Дхармы от размера (`SizeCombatEvents#onLivingHurt`, line 63). Теперь они идут через `AutoBurstSources.hurt(...)`: конкретный `DamageSource` помечается на время одного удара, и `ModePowerEvents` пропускает помеченные источники.
- Ручные `playerAttack`/`indirectMagic` техники и плащи без атрибутора не изменены; числа Гудодамы/Шести Путей/Камуи/Сенригана в этой правке не пересматриваются.
- Классы: `AutoBurstSources`, `ModePowerEvents`, `SixPathsEvents`, `TenseiganPassiveEvents`, `SizeCombatEvents`, `TailedBeastEvents`. Пункт 4 §7 с прежней формулировкой считать устаревшим.

### 6.3 Двойное применение множителей входящего урона (Шесть Путей + Гудодама)

- `SixPathsEvents#onLivingHurt`: при `SixPathsModeAbility.isActive` и техническом уроне `amount *= 0.5` (`TECHNIQUE_DAMAGE_FACTOR`, line 452); при `GudodamaFormAbility.isActive` `amount *= 0.8` (`FORM_DAMAGE_FACTOR`, line 455). Это поверх эффекта Resistance III (×0.4, `SixPathsEvents` line 173) и возможного Gudodama ×0.8.
- Итоговый входящий для техники при обоих активных: 0.4 × 0.5 × 0.8 = 0.16, а не 0.4 (как в `08 §10`) или 0.8 (как в `08 §18`). Для melee: 0.4 × 0.8 = 0.32.
- Классы: `SixPathsEvents` lines 441–460, constants lines 93/96.

### 6.4 Несогласованность namespace ID (глаза и режимы)

- `DharmaEyeAbility.ID = "narutoaddon:dharma_eye"` (`DharmaEyeAbility` line 32), тогда как все остальные глаза используют `"narutomod:..."` (`SharinganAbility` line 36, `RinneganAbility` line 37, `ByakuganAbility` line 39, `SenriganAbility` line 38, `TenseiganAbility` line 27).
- `SixPathsModeAbility.ID = "narutomod:six_paths_mode"` (line 59), но зарегистрирован как `"narutoaddon:six_paths_mode"` (`NarutoAbilities` line 1009); `ModeBus` major id — `"narutoaddon:six_paths_mode"` (line 55). `Mastery.canonical` и `ToggleState` канонизируют `narutomod→narutoaddon`, поэтому работает, но рассинхрон источников остаётся.
- `KamuiPhaseAbility.ID = "narutomod:kamui_phasing"` (line 54), зарегистрирован как `"narutoaddon:kamui_phasing"` (`NarutoAbilities` line 336).
- `GudodamaFormAbility.ID = "narutoaddon:gudodama_form"` (line 45) — уже `narutoaddon`, в отличие от других глаз.
- Классы: `DharmaEyeAbility`, `SixPathsModeAbility`, `KamuiPhaseAbility`, `GudodamaFormAbility`, `Mastery#canonical`, `ToggleState#canonicalize`.

### 6.5 Gudodama-форма снижает max орбов на 2

- `SixPathsEvents` lines 143–145: при активной Gudodama-форме `maxOrbs = Math.max(0, maxOrbs - 2)`. Это ограничение не отражено в `08 §18`/`mode-comparison` (там только "1 орб/5 с"). Фактически форма стоит 2 орба "в залог" + 1/5 с.
- Класс: `SixPathsEvents` lines 142–148.

### 6.6 Врата: дрен фиксирован на gate 8

- `EightGatesAbility#drainPerSecond` (lines 333–352): gate 8 всегда 0.9 (не зависит от m), тогда как gate 3–7 зависят от mastery. Gate 3 на m=1 = 0, на m=0 = 0.05. Это делает gate 8 неосвоенным-эквивалентным даже для мастера.
- `08 §3.2` это отражает, но стоит отметить как асимметрию: единственный gate без mastery-скидки на дрен.
- Класс: `EightGatesAbility` lines 333–352.

### 6.7 Неверные/неполные гейты (доступность)

- `AbilityUnlocks#isUnlocked0`: Rinnegan требует узел Шарингана + хотя бы один Мангекё (`tsukuyomi`/`susanoo`/`izanagi`/`izanami`) (lines 280–293). Но `rinnegan` ID сам по себе не проверяет активный Шаринган — только узел. Это позволяет (в теории) иметь Риннеган без открытого Шарингана, хотя `RinneganAbility` требует глаз?
- `kamui`/`kamui_phasing` требуют узел Шарингана (lines 295–301), но `KamuiPhaseAbility#canStartToggle` дополнительно требует активный Шаринган. Двойная проверка (узел + активный глаз) — корректно, но `kamui` (мгновенный каст) не проверяет активный Шаринган в `AbilityUnlocks` (только узел). Возможная несогласованность.
- `six_paths_mode` требует изученный Риннеган или Тенсейган + scroll + узел. `AbilityUnlocks.firstMissingBase` проверяет оба допустимых глаза, а `SixPathsModeAbility#canStartToggle` дополнительно требует активный один из них. Это разделение «изучен»/«открыт», а не два разных обязательных глаза.
- `tenseigan` требует узел Бьякугана (line 82), но не проверяет, что Бьякуган изучен как глаз? `AbilityUnlocks` для `byakugan` проверяет узел `byakugan_eye` (lines 311–315). Ок.
- `DharmaEyeAbility` не требует другого глаза (независим), но его ID в namespace `narutoaddon`. В `AbilityUnlocks` нет спец-правила для `dharma_eye` — обычный путь через `SkillTree.hasUnlock`. Ок.
- `PerfectCloakAbility` требует сосуд ≥40 при активации, но `SealVesselAbility` требует узел `perfect_cloak` (`AbilityUnlocks` line 127). Порядок: сначала купить узел `perfect_cloak` (без активации), затем `seal_vessel`, затем активировать `perfect_cloak`. Это рабочая, но неочевидная цепочка; риск "зависания" без сосуда.
- Классы: `AbilityUnlocks` lines 271–315, `SixPathsModeAbility#checkRitual`, `KamuiPhaseAbility#canStartToggle`, `PerfectCloakAbility#canStartToggle`, `SealVesselAbility`.

### 6.8 Двойной учёт ModePower на melee с атрибутами

- Режимы добавляют и атрибуты (Chakra +4 damage, Perfect +10, Gudodama +6, Six Paths +6..+12, Gates meleeBonus), и ModePower множитель. Это задумано (`ModePower` javadoc), но для melee получается двойной рост: например, Chakra Cloak melee = (1+4+6)*4*1.10 = 48.4, где +4 — атрибут, +6 — Strength II, ×1.10 — ModePower. Это не баг, но создаёт "power creep" относительно базового melee 4/с.
- Классы: `ChakraCloakAbility` (Strength II, +4 damage), `ModePower`.

### 6.9 Senrigan Freecam + body-mode = неуязвимость при уроне

- Freecam делает тело неуязвимым (кроме void/kill) за 2.0/тик (`08 §16.1`), при этом не является major-режимом и стакается с body-mode. В сочетании с Совершенным плащом (79 DPS) или Шестью Путями (70 DPS) игрок получает неуязвимость + высокий DPS.
- Класс: `SenriganFreecamAbility`, `ModeBus` (Freecam не в major list).

## 7. Итоговый диагноз (без предложений чисел)

1. **Аутлайеры по силе:** Гудодама-форма (205.2/с, орб-лимит), Врата 8 (132/с, автозакрытие на 1 HP за ≈21.1 с), Камуи-фаза (∞ защита за 0.15/тик), Совершенный плащ (96 AoE + 79 sustained), Шесть Путей (70.2 DPS + 15 HP/с + totem), Сенриган (utility S + Evasion/Freecam).
2. **Слабые/недооценённые:** Дхарма (4..36 DPS, нет base resistance, upkeep 0.4), Тенсейган (16 DPS, upkeep 0.8 — самый дорогой глаз), Разделённый плащ (8.8..13.2 DPS), Молния (8.4 DPS, ситуативная), Пьяный кулак (3.4 DPS), Самехада (16 DPS, 0.32 урона/чакра).
3. **Доступность:** Ранние режимы (Плащ чакры, Печать I, Врата 1–2) дешевы; поздние (Шесть Путей, Совершенный, Гудодама, Риннеган, Тенсейган, Дхарма, Сенриган) требуют сотен очков и/или scroll. Камуи-фаза — дешёвая защита (только Шаринган).
4. **Ошибки/несогласованности:** ModePower использует persistent-метки для плащей vs ToggleState для других; авто-удары плащей масштабируются ModePower, но метрики это не отражают; Six Paths + Gudodama множители входящего урона стакаются сильнее, чем указано в notes; namespace ID глаз/режимов несогласованы; Gudodama снижает max орбов на 2; gate 8 не имеет mastery-скидки на дрен; некоторые гейты двойные (узел + активный глаз).

Источники кода: `abilities/ModeBus.java`, `abilities/ToggleState.java`, `util/ModePower.java`, `events/ModePowerEvents.java`, `events/SixPathsEvents.java`, `events/TailedBeastEvents.java`, `abilities/AbilityUnlocks.java`, `skills/Skill.java`, `abilities/jutsus/*`. Java и ресурсы не изменялись.
