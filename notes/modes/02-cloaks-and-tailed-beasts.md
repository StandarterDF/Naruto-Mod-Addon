# 02. Чакра-плащи и хвостатые звери

Каталог режимов ветки «чакра-плащи / хвостатые звери» аддона Naruto (Minecraft 1.20.1 / Forge).
Источник истины — текущий код `src/main/java/...`; значения ниже сверены с классами, а не со
старыми заметками. Пути реестра — `narutoaddon:<path>` (ключ ability в `NarutoAbilities`); в
классах константы `ID` исторически написаны под `narutomod:`, но реестр и lang используют
`narutoaddon:`.

## 0. Общая карта ветки

| Режим | Тип | Комбо (ComboLayout) | Разблокировка (AbilityUnlocks) | Зависимость во время игры |
| --- | --- | --- | --- | --- |
| Плащ чакры `chakra_cloak` | toggle | `2121` | `ability:chakra_charge` | — (база ветки) |
| Печать Восьми Триграмм `seal_vessel` | instant (ритуал) | `2122` | `ability:perfect_cloak` | нужен сосуд для всех форм ниже |
| Разделённый плащ `divided_cloak` | toggle | `2131` | `ability:tailed_cloak` | сосуд (целостность > 0); носится с Совершенным |
| Разрыв печати `seal_break` | instant | `2132` | не в AbilityUnlocks (по TechniqueDependencies `seal_vessel` weight 0.40) | сосуд (целостность > 0) |
| Совершенный плащ `perfect_cloak` | toggle | `2133` | `ability:tailed_cloak` | сосуд (целостность ≥ 40) |
| Шар хвостатого зверя `tailed_ball` | channeled | `3213` | `ability:perfect_cloak` | beast chakra в теле (см. §7) |
| Хвостатый плащ `tailed_cloak` | toggle | `3231` | `ability:chakra_cloak` | активный Плащ чакры |
| Переноска зверя `beast_carry` | toggle | `13` (удержание) | независимая (`independent`) | — |

Техники освоения (TechniqueDependencies): `chakra_cloak` требует `chakra_charge`; `tailed_cloak`
вес 0.30 от `chakra_cloak`; `perfect_cloak` вес 0.25 от `chakra_cloak` + 0.25 от `tailed_cloak`;
`divided_cloak` вес 0.20 от `chakra_cloak` + 0.20 от `tailed_cloak`; `seal_break` вес 0.40 от
`seal_vessel`; `seal_vessel` и `tailed_ball` требуют `perfect_cloak`. Для всех плащей (кроме
`chakra_cloak`) `TechniqueDependencies` добавляет prerequisite `chakra_cloak` (строки 396–397).

Общие правила ветки:

- Все плащи имеют `sageModeCostMultiplier() = 0.5f` и начисляют `MASTERY_CREDIT_PER_TICK`
  (`1/(15*20)` mastery/тик) каждый активный тик.
- Все плащи — `noiseRadius() = 0`, кроме Печати (16), Разрыва (24), Шара (48).
- Режимы-плащи входят в `ModeBus.MAJOR_MODES` и подчиняются правилу «одно тело — один режим»
  (§9). Глаза в этот список не входят.
- `ChakraCloakAbility.leavesRoomFor(...)` — единый гейт «оставляет ли плащ место для другой
  техники» (§9.2). Список конкретных техник, которые плащ всё же пускает, задаёт
  `abilities/ModeSynergyRules.java:245` (§10.6).
- **Ношение плаща — растущая кривая, а не плоская плата.** `abilities/ModeResourceCurve.java:63–71`
  задаёт строки `B` (старт) и `K` (наклон) в процентах пула в секунду; расход делится на 20 для
  тика и умножается на `пул/100`. Formula: `drain(t) = B + K·(strain + t/(1+mastery))`.
- **Скорость атаки и копания плащей больше не выдаются эффектами/своими модификаторами** — их
  суммирует `abilities/ModeHasteRules.java` (§10.5).

## 1. Печать Восьми Триграмм — сосуд `seal_vessel`

**Класс:** `SealVesselAbility`. **Тип:** `INSTANT` (но на деле ритуал на 5 секунд).

Ритуал:

- Стоимость: `BASE_COST 100 + COST_PER_TAIL 30 * TAILS 3 = 190` чакры до освоения, с множителем
  Мудреца 0.5.
- Требования к старту: не в ритуале, нет активного сосуда, игрок на земле (`onGround()`).
- После каста ставится `RITUAL_UNTIL_TAG = now + RITUAL_TICKS (100)` и якорь
  `RITUAL_ANCHOR_TAG`.
- Ритуал прерывается: смерть, приседание, сход с точки (`RITUAL_DRIFT 1.0` блок) или потеря
  контакта с землёй. Чакра не возвращается.
- По завершении (`complete`): `INTEGRITY_TAG = MAX_INTEGRITY (100)`, `TAILS_TAG = 3`,
  `UNTIL_TAG = now + 30000 * Mastery.durationFactor`, кредит освоения 1.0, частицы/звук.
- КД: `COOLDOWN 6000` тиков (5 минут). Длительность сосуда: `DURATION 30000` тиков
  (25:00 без освоения, 37:30 на полном — ×5 к прежним 5:00 → 7:30).

Износ сосуда (`TailedBeastEvents.wearVessel`):

- 1 очко целостности каждые `SEAL_DECAY_INTERVAL 300` тиков (раз в 15 секунд; на полном освоении
  интервал ×1.5 = 22.5 с). 100 очков за 30000 тиков — часы и целостность кончаются вместе.
- **Освоение идёт за удержание сосуда:** `HELD_CREDIT_INTERVAL = 20` тиков, за интервал
  `Ability.MASTERY_CREDIT_PER_TICK * 20` в `seal_vessel`; плюс 1.0 за сам завершённый ритуал.
  Раньше каст давал ровно 1.0 за 5 минут (КД = длительности), то есть до полного освоения было
  около 15 часов; теперь сосуд оплачивается как стойка, которую в нём носят.
- При `now >= UNTIL_TAG` или `integrity <= 0` сосуд закрывается (`close`), сообщение
  `jutsu.seal_vessel.spent`.
- `spendIntegrity(player, amount)` — ручной расход формами (Совершенный −1/100 тиков, Разрыв −20,
  КД-таймер не сбрасывает).

Поля капабилити: `INinjaData.setSealVesselIntegrity(...)` синкается на клиент каждый тик
(значение 0, если сосуда нет).

Сосуд — ресурс: целостность тратится формами, которые берут силу зверя.

## 2. Плащ чакры `chakra_cloak`

**Класс:** `ChakraCloakAbility`. **Тип:** `TOGGLE`. **Комбо:** `2121`.

Цена:

- Открытие: `OPEN_COST 25` чакры (до освоения). Ношение — кривая `chakra_cloak` в
  `ModeResourceCurve` (`B = 0.15`, `K = 0.006`, `tau = 90 с`): `0.15 + 0.006·(strain + t/(1+m))`
  процента пула в секунду, то есть от 0.0075 чакры/тик при пуле 100 на старте и дальше вверх.
- Задержка регена чакры `CHAKRA_REGEN_DELAY 10` тиков ставится **только на открытии**;
  тиковый upkeep её не вызывает (`useChakra(cost, opening ? 10 : 0)`).
- `UNTIL_TAG` держится `MARK_GRACE 10` тиков вперёд.

Эффекты (обновляются каждые `EFFECT_REFRESH 10` тиков, длительность `EFFECT_DURATION 400`):

- `MobEffects.DAMAGE_BOOST` amp 1 (Сила II), `MOVEMENT_SPEED` amp 1 (Скорость II),
  `DAMAGE_RESISTANCE` amp 0, `REGENERATION` amp 0.
- Атрибуты (транзиентные, переприменяются каждый тик): `+ARMOUR_BONUS 8.0` брони,
  `+DAMAGE_BONUS 4.0` к урону атаки.
- Скорость атаки/копания плащ больше не пишет: она складывается в `ModeHasteRules` (§10.5).
  Старого капа `UNARMED_ATTACK_SPEED 1.5` и отдельного модификатора скорости у плаща нет.
- Снимает `MobEffects.GLOWING`.

Скрытые механики:

- `UNTIL_TAG` — контракт с родителем: пока в будущем, другие техники (кроме разрешённых) не
  стартуют.
- Открытие (`opening`): `CloakEntry.opened(stage=STAGE_CHAKRA=1)` → на следующем тике
  рассеивает все клоны владельца и выключает режимы из `MODES` (см. §9).
- `removeEffect(GLOWING)` каждый тик.
- Шаг: `ModeStepAssist` даёт +1.0 (шаг через блок).
- `ModePower`: +10% к ручному урону.
- Шар хвостатого (§7) не требует именно этого плаща напрямую, но «хвост» из него работает.

Автоматические удары:

- `TailedBeastEvents.keepChakraCloakTail`: каждые 20 тиков, если активен Плащ чакры, бьёт
  ближайшего агрессора в радиусе `2.5 + 1.5*mastery` (mastered 4.0) на `3.0 + 3.0*mastery`
  урона. Это «хвост» даже у базового плаща (самый слабый из трёх).

## 3. Хвостатый плащ `tailed_cloak`

**Класс:** `TailedCloakAbility`. **Тип:** `TOGGLE`. **Комбо:** `3231`.

Вход: `canStartToggle`/`handleCost` требуют активный Плащ чакры; иначе
`jutsu.fail.chakra_cloak.required`.

Цена: открытие `OPEN_COST 40`, ношение — кривая `tailed_cloak` в `ModeResourceCurve` (`B = 0.20`, `K = 0.008`, `tau = 120 с`), реген-задержка 10 только при открытии (само ношение регенерацию не глушит).

Эффекты (обновляются каждые 10 тиков, длительность 400):

- `DAMAGE_BOOST` amp 1, `MOVEMENT_SPEED` amp 1, `JUMP` amp 0. Эффекта `DIG_SPEED` больше нет:
  копание дают +2 очка haste в `ModeHasteRules` (§10.5).
- Атрибут: `+ARMOUR_BONUS 16.0` брони (транзиентный).
- (Плащ чакры остаётся активным как prerequisite в ModeBus, поэтому его +8 брони, +4 урона,
  Speed II и т.д. суммируются.)

Автоматические удары:

- Хвост: каждые `SWEEP_INTERVAL 20` тиков радиус `sweepRadius(mastery) = 3.0 + 2.0*mastery`
  (mastered 5.0), урон `sweepDamage(mastery) = 8.0 + 8.0*mastery` (mastered 16.0).
  Цели — только агрессоры (`Friends.isAggressor`), т.е. те, кто бил владельца. Knockback 0.4.
- Рёв: каждые `ROAR_INTERVAL 100` тиков радиус `ROAR_RADIUS 8.0`; все мобы (не свои) получают
  `GLOWING` на `ROAR_GLOW_TICKS 40`. Звук `RAVAGER_ROAR`.

Открытие: `CloakEntry.opened(STAGE_TAILED=2)` → рассеивает клоны и выключает режимы из `MODES`
(кроме плаща чакры и самого хвостатого).

Прочее: шаг +1.0; `ModePower` +15%; `onHit` (при ручном ударе в плаще) — частицы, звук,
отбрасывание 1.6 и бонусный урон по стене 50% HP цели (min 1).

## 4. Совершенный плащ `perfect_cloak`

**Класс:** `PerfectCloakAbility`. **Тип:** `TOGGLE`. **Комбо:** `2133`.

Вход: `canStartToggle` и открывающий `handleCost` требуют `SealVesselAbility.integrity(player) >=
MIN_INTEGRITY (40)`, иначе `jutsu.fail.seal_vessel.weak`. Уже надетый плащ живёт до нуля целостности
(при 0 снимается с `jutsu.fail.seal_vessel.required`), поэтому порог 40 — только входной.

Цена: открытие `OPEN_COST 80`, ношение — кривая `perfect_cloak` в `ModeResourceCurve` (`B = 0.28`, `K = 0.028`, `tau = 180 с`), реген-задержка 10 только при открытии (само ношение регенерацию не глушит).

Эффекты (каждые 10 тиков, длительность 400):

- `MOVEMENT_SPEED` amp 1 (Скорость II), `DAMAGE_RESISTANCE` amp 2 (Сопротивление III),
  `JUMP` amp 1 (Прыжок II), `REGENERATION` amp 1 (Регенерация II). Вместо эффекта `DIG_SPEED` —
  +2 очка haste в `ModeHasteRules` (§10.5).
- Атрибут: `+DAMAGE_BONUS 10.0` к урону атаки.

Руки зверя (`TailedBeastEvents.keepPerfectCloak` + `strikeWithArms`):

- Каждые `ARM_INTERVAL 20` тиков бьют до `ARMS 4` ближайших врагов (только агрессоры,
  `Friends.isAggressor`), отсортированных по дистанции, в радиусе
  `armRadius(mastery) = 3.0 + 2.0*mastery` (mastered 5.0).
- Урон руки: `armDamage(target, mastery) = 12.0 + 12.0*mastery` (mastered 24.0); для обычных
  монстров (`Enemy`, max HP ≤ `ORDINARY_MOB_HEALTH 40`) урон поднимается до `maxHealth + 1`,
  т.е. добивание.
- Knockback `KNOCKBACK 1.6`, доп. урон по стене `WALL_DAMAGE 0.5` от текущего HP (min 1).

Износ сосуда: `CLOAK_DRAIN_INTERVAL 100` — 1 очко целостности каждые 5 секунд на 0% освоения,
интервал растёт как `100 · (1 + 3·mastery)` до 400 тиков (20 секунд) на 100%. Печать длится
25:00 → 37:30, поэтому Совершенный плащ теперь ограничен своей чакровой кривой: 4:41 → 11:23.

Открытие: `CloakEntry.opened(STAGE_PERFECT=3)` — клоны **не** рассеиваются (плотность чакры
держит копии), но режимы из `MODES` выключаются (кроме самого совершенного).

Прочее: шаг +2.0 (великий режим); `ModePower` +25%; `onHit` (ручной удар) — частицы души,
звук, отбрасывание 1.6 и бонусный урон по стене 50% HP.

## 5. Разделённый плащ `divided_cloak`

**Класс:** `DividedCloakAbility`. **Тип:** `TOGGLE`. **Комбо:** `2131`.

Вход: `canStartToggle`/`handleCost` требуют `SealVesselAbility.integrity(player) > 0`,
иначе `jutsu.fail.seal_vessel.required`.

Цена: открытие `OPEN_COST 20`, ношение по отдельной строке `divided_cloak` в `ModeResourceCurve`
(`B = 0.02`, `K = 0.0004`, `tau = 30 с`, 5x по освоению на эталоне: 58:25 → 292:05 по чакре) — самый
дешёвый режим, реген-задержка 10 только при открытии (само ношение регенерацию не глушит). В игре
окно всё равно ограничено Печатью Восьми Триграмм: 25:00 → 37:30.

Эффекты кастера (атрибуты зависят от освоения, обновляются каждый тик):

- Броня: `ARMOUR_MIN 2.0 + (ARMOUR_MAX 4.0-2.0)*mastery` → 2…4.
- Урон атаки: `DAMAGE_MIN 1.0 + (DAMAGE_MAX 2.0-1.0)*mastery` → 1…2.
- Скорость движения: `SPEED_MIN 0.05 + (SPEED_MAX 0.10-0.05)*mastery` → +5…+10%
  (`MULTIPLY_TOTAL`).
- `REGENERATION` amp 0 (длительность 100, обновление каждые 10 тиков).

Раздача союзникам (`share`, каждые тики):

- Радиус: `SHARE_RANGE_MIN 15.0 + (SHARE_RANGE_MAX 30.0-15.0)*mastery` → 15…30 блоков.
- Цели: живые, не спектаторы, на стороне владельца (`Friends.isOwnSide`), кроме самого
  владельца. Свои клоны тоже пьют чакру.
- Каждые `EFFECT_REFRESH 10` тиков союзникам (длительность `EFFECT_DURATION 100`):
  `DAMAGE_RESISTANCE` amp 0/1 (при mastery ≥ 0.5), `DAMAGE_BOOST` amp 0/1 (при mastery ≥ 0.75),
  `MOVEMENT_SPEED` amp 0, `REGENERATION` amp 0.
- Игрокам-союзникам: маркер `SHARED_AURA_TAG` на `ALLY_GRACE 40` тиков (клиент рисует на них
  оболочку владельца); `applySharedChakraRegen(regen, 40)` и `applySharedChakraCapacity(100, 40)`,
  где `regen = REGEN_SHARE_MIN 15 + (REGEN_SHARE_MAX 45-15)*mastery` → 15…45 чакры/сек
  восстановления.
- Каждые `CHAKRA_INTERVAL 20` тиков: перелив чакры `CHAKRA_SHARE_MIN 1.0 + (CHAKRA_SHARE_MAX 3.0-1.0)*mastery`
  → 1…3 чакры/сек из пула владельца в пул союзника (ограничено свободным местом и запасом).
- Каждые `THREAD_INTERVAL 4` тиков: визуальные нити (`SOUL`-частицы) от руки владельца к каждому
  союзнику, до `MAX_THREAD_POINTS 8`.

Ограничения: сосуд нужен только для старта; ношение не тратит целостность. Носится вместе с
Совершенным плащом (ModeBus: взаимные prerequisite), а не вместо него. С хвостатым и обычным
чакра-плащом несовместим.

Прочее: `ModePower` +10%; шаг не меняется (не в `ModeStepAssist`); клоны не рассеиваются
(не вызывает `CloakEntry`).

## 6. Разрыв печати `seal_break`

**Класс:** `SealBreakAbility`. **Тип:** `INSTANT`. **Комбо:** `2132`.

Вход: `handleCost` требует `SealVesselAbility.integrity(player) > 0` (сосуд существует), иначе
`jutsu.fail.seal_vessel.required`. Иначе бесплатно.

Эффект: `UNTIL_TAG = now + DURATION (160)` (8 секунд), плюс эффекты:

- `MOVEMENT_SPEED` amp 1 (Скорость II), `DAMAGE_BOOST` amp 1 (Сила II),
  `DAMAGE_RESISTANCE` amp 0 (Сопротивление I), длительность 160, ambient.

Автоматика (`TailedBeastEvents.keepSealBreak`):

- Каждые `SWEEP_INTERVAL 20` тиков: удар по площади радиус `SWEEP_RADIUS 2.0`, урон
  `SWEEP_DAMAGE 8.0 * (1 + 0.5*mastery)` всем живым в радиусе (кроме креатива и самого
  владельца) — включая союзников, питомцев и клонов владельца.
- Каждые 4 тика: частицы огня.
- При истечении: `endSealBreak` — снимает метку, `SealVesselAbility.spendIntegrity(20)`,
  сообщение `jutsu.seal_break.end`, урон владельцу `BACKLASH 6.0` (magic).

Побочный эффект на дружественный огонь: пока печать разорвана, `TailedBeastEvents.onLivingHurt`
снимает отмену урона между союзниками (`event.setCanceled(false)`), если источник — этот
владелец (или его клон). То есть удары владельца в этот период бьют всех.

КД: `COOLDOWN 1200` тиков (60 секунд). Звук `RAVAGER_ROAR`, noise 24.

Прочее: не режим `ModeBus` (мгновенная техника, не toggle), не тратит чакру, ModePower не
добавляет отдельно (но если параллельно открыт плащ, его бонус остаётся).

## 7. Шар хвостатого зверя `tailed_ball`

**Класс:** `TailedBallAbility`. **Тип:** `CHANNELED`. **Комбо:** `3213`.

Вход: `handleCost` требует `hasBeastChakra(player)`:

- `PerfectCloakAbility.isActive(player)` или `SealBreakAbility.isActive(player)` — достаточно;
- либо активный toggle `tailed_cloak` или `divided_cloak` (через `ToggleState`).
- Иначе `jutsu.fail.tailed_ball.required`.

Канал:

- `CHARGE_TICKS 60` (3 сек) до полного заряда; `MIN_CHARGE 20` (1 сек) — короче физзл.
- `OPEN_COST 80` при старте, `UPKEEP 0.5`/тик, реген-задержка 20.
- `canActivateBelowMinCharge() = false` — тап не даёт ничего.
- Визуал: чёрная сфера (`SQUID_INK` + `SOUL_FIRE_FLAME`) перед грудью, растёт от 0.2 до 1.0.
- На 60-м тике бросает сама; раньше — при отпускании клавиш (если ≥20 тиков).
- `MASTERY_CREDIT_PER_TICK` каждый тик канала.

Снаряд `TailedBallEntity`:

- Прямой урон: `MIN_DIRECT 20.0 … MAX_DIRECT 60.0` (по заряду).
- Взрыв: радиус `MIN_BLAST 4.0 … MAX_BLAST 8.0`; урон ванильный blast всем, кроме своих
  (см. `ExplosionEvents`).
- Срок жизни: `MAX_LIFE 60` тиков, потом взрыв на месте.
- Скорость полёта: ускорение `MULTIPLIER 0.12`/тик, терминал ~2 блока/тик.
- Блоки ломаются только если `NarutoConfig.tailedBallBlockDamage` (по умолчанию `false`);
  переключается `/naruto debug bomb`.
- Неуязвим для урона (`hurt` → false).

## 8. Переноска зверя `beast_carry`

**Класс:** `BeastCarryAbility`. **Тип:** `TOGGLE`. **Комбо:** `13` (удержание).

Вход (при пустых руках): цель — сущность в `RANGE 4.0` блоках:

- Не игрок, не клон, не спектатор, жива.
- Не монстр (`MobCategory.MONSTER` или `Enemy`).
- Не чужой приручённый (`OwnableEntity` с другим owner).
- Не слишком большая: `maxHealth <= BEAST_MAX_HEALTH (50)`,
  `bbWidth ≤ MAX_WIDTH (1.5)`, `bbHeight ≤ MAX_HEIGHT (2.2)`. Код отклоняет цель при `maxHealth > 50`,
  поэтому существо ровно с 50 HP проходит.
- Не с пассажиром-игроком.

Цена: `COST_PER_TICK 0.15 * (1 + weight * COST_WEIGHT_FACTOR 1.0)` чакры/тик, где
`weight = clamp(size*0.6 + maxHealth*0.02, 0.15, 2.0)`. Реген-задержка 10.

Механика:

- При захвате сущность сохраняется в NBT (`CARRIED_KEY`) и удаляется из мира; клиентская копия
  рисуется в руках (`BeastCarryBroadcast`).
- `LEASE_TICKS 40`: метка `CARRY_UNTIL_KEY` продлевается каждый оплаченный тик.
- `serverTick`: если стойка выключена, но тело ещё хранится, по истечении лиза тело
  ставится на землю (`release`), иначе держится.
- Замедление владельца: `MIN_SLOW 0.10 … MAX_SLOW 0.42` от скорости движения, умноженное на
  `(1 - 0.35*mastery)`. Применяется атрибутом `MOVEMENT_SPEED` (модификатор
  `narutoaddon:beast_carry_load`, `MULTIPLY_TOTAL`).
- Смерть владельца: тело ставится на землю (`dropOnDeath`), стойка снимается.
- Релог/возрождение: `BeastCarryEvents` синкает копию и продлевает лиз.
- Выключение стойки (`handleAbilityEnded`): `release(player, true)` — тело восстанавливается из NBT
  со здоровьем, инвентарём, торговлей, именем, приручением.

Ограничения: независимая техника (не требует сосуда/плаща). Mastery credit per tick.

## 9. Ограничения одновременности

### 9.1 ModeBus (тело)

`MAJOR_MODES`: `chakra_cloak`, `tailed_cloak`, `divided_cloak`, `perfect_cloak`,
`curse_seal_one`, `curse_seal_two`, `six_paths_mode`, `lightning_mode`.

`PREREQUISITES` (не закрываются при открытии):

- `tailed_cloak` → `chakra_cloak`.
- `curse_seal_two` → `curse_seal_one`.
- `divided_cloak` ↔ `perfect_cloak` (взаимно).

При открытии любого major-режима `closeOthers` закрывает все остальные major-режимы, кроме
самого открываемого и его prerequisite. Глаза (dojutsu) в список не входят — они горят
параллельно с плащами.

### 9.2 Плащ чакры как гейт (`ChakraCloakAbility.leavesRoomFor`)

Пока активен чакра-плащ или хвостатый плащ (стадии 1–2), разрешены только:

- сам `chakra_cloak`, `tailed_cloak`, `tailed_ball`,
- `sage_mode`, `senjutsu_charging`,
- `kai`,
- всё из пакета `com.sekwah.narutoaddon.abilities.utility`.

Всё остальное (включая другие плащи/режимы) отклоняется с
`jutsu.fail.chakra_cloak.locked`. **Совершенный плащ (стадия 3, `cloakStage == 3`) не ограничивает
касты:** `leavesRoomFor` возвращает `true`, поэтому в нём можно открывать Риннеган и кастовать
любые техники.

### 9.3 CloakEntry — рассеивание клонов и выключение режимов

При открытии плаща ставится `ENTRY_TAG` (1/2/3); на следующем тике `enforce`:

- stage ≤ 2 (chakra/tailed): рассеивает все клоны владельца, выключает режимы из `MODES`
  (Sharingan, Byakugan, Rinnegan, Tenseigan, Senrigan, DharmaEye, Susanoo, SusanooKagutsuchi,
  DividedCloak, SixPaths, LightningMode, CurseSealOne/Two, OuterPathArmor, OtsutsukiWill), кроме
  «сохраняемых» для стадии, и закрывает врата (`EightGatesAbility.close`), если они открыты.
- stage 3 (perfect): только снимает метку — клоны, глаза, вспомогательные стойки и `divided_cloak`
  остаются; несовместимые major-режимы тела закрывает общий `ModeBus` при открытии плаща.

### 9.4 Совместимость плащей между собой

- `tailed_cloak` требует активный `chakra_cloak` (и не закрывает его — prerequisite).
- `perfect_cloak` требует сосуд ≥ 40; в ModeBus взаимно не закрывается с `divided_cloak`.
- `divided_cloak` требует сосуд > 0; носится с `perfect_cloak`.
- `chakra_cloak` и `tailed_cloak` несовместимы с `divided_cloak`/`perfect_cloak` по ModeBus
  (открытие одного закрывает другие, кроме prerequisite).

### 9.5 Разрыв печати и дружественный огонь

Пока `seal_break` активен, удары владельца (и его клонов) не отменяются системой дружбы —
бьют союзников. Плюс разрыв не является режимом ModeBus и может накладываться на открытый плащ.

## 10. Урон, защита, шаг и ModePower

### 10.1 Атрибуты/броня (суммарно, если несколько плащей активны)

| Плащ | Броня | Урон атаки | Скорость атаки/копания | Прочее |
| --- | --- | --- | --- | --- |
| chakra_cloak | +8 | +4 | своего модификатора нет; см. §10.5 | Strength II, Speed II, Resist I, Regen I |
| tailed_cloak | +16 | — (через чакра-плащ +4) | +2 haste-очка в `ModeHasteRules` | Strength II, Speed II, Jump I |
| perfect_cloak | — | +10 | +2 haste-очка в `ModeHasteRules` | Speed II, Resist III, Jump II, Regen II |
| divided_cloak | +2…+4 | +1…+2 | своего модификатора нет | Regen I; союзникам Resist/Strength/Speed/Regen |

### 10.2 Автоматические удары

- Плащ чакры: хвост каждые 20 тиков, радиус 2.5→4.0, урон 3→6.
- Хвостатый плащ: хвост каждые 20 тиков, радиус 3→5, урон 8→16; рёв каждые 100 тиков,
  радиус 8, свечение 40 тиков.
- Совершенный плащ: две руки каждые 20 тиков, до 4 целей, радиус 3→5, урон 12→24
  (обычные монстры ≤40 HP добиваются).
- Разрыв печати: удар по площади каждые 20 тиков, радиус 2, урон 8*(1+0.5*mastery).

### 10.3 ModePower (множитель ручного урона)

Пока открыт, добавляет долю к урону руки владельца (аддитивно, кап +250 %, множитель до ×3.5):

- Плащ чакры +0.10, Хвостатый +0.25 (0.10+0.15), Разделённый +0.10, Совершенный +0.25.
- (Режим Мудреца +0.15, Шесть Путей **+0.20** — `util/ModePower.java:36`, Молния +0.10,
  Чёрное пламя +0.15 — вне ветки.)

Считается и для ударов клонов (владелец за кадром).

### 10.4 Шаг (ModeStepAssist)

- Плащ чакры и Хвостатый: +1.0 блок (шаг через блок).
- Совершенный: +2.0 блока (великий режим).
- Разделённый: не меняет шаг.

### 10.5 Скорость атаки и копание: одна сумма `ModeHasteRules`

`abilities/ModeHasteRules.java:50–77,89–106,224–243` — единственная точка, где складывается
вся скорость удара и копания (для игрока и для клонов). Каждый вклад сначала умножается на
`0.55 + 0.45·mastery`, затем складывается и только после этого ограничивается:

| Источник | Вклад в скорость атаки | Вклад в haste |
| --- | --- | --- |
| Кулак чакры | +0.10 и множитель копания ×1.2…×2.5 | — |
| Простой глаз (Шаринган/Бьякуган/Сенриган) | +0.20 | +1 |
| Тело «середины» (чакра-плащ, разделённый, печати, молния, Сусаноо) | +0.40…+0.60 | +1 |
| Хвостатый плащ | +0.60 | **+2** |
| Позднее тело (совершенный плащ, Шесть Путей, Тенсейган, Дхарма, Саге) | +0.80…+1.00 | **+2** |
| Форма Гудодама — слой поверх тела, а не вместо него | +3.00 | +1 |
| Восемь врат | `0.25·gateCount` | +1 (1–4 врата), +2 (5–8) |
| Узлы дерева | прибавляются к той же сумме | — |

Капы: **скорость атаки 4.0** (`MAX_ATTACK_SPEED`), **haste 4** (`MAX_HASTE`),
**общий множитель копания ×8** (`MAX_DIG`, формула `min(8, fist × (1 + 0.20·haste))`).
**Складывается только одно лучшее тело**: `bestBody()` выбирает максимальный вклад по атаке
(при равенстве — по haste), а не суммирует все метки плащей — раньше пара рук била со скоростью
двух тел сразу. `Modifier narutoaddon:mode_haste` — единственный модификатор скорости атаки,
который мод пишет на игрока; он пересобирается только при изменении суммы.

### 10.6 Какие техники пускает плащ

`abilities/ModeSynergyRules.java:241–245`: стадия плаща (`cloakStage`, 1 — чакра/разделённый,
2 — хвостатый, 3 — совершенный) разрешает **Расенган**, а со стадии 2 — ещё и
**Расенсюрикен**. Стихии, Камуи и техники глаз остаются запрещены намеренно: оболочка — это
ближний бой, а не бесплатная платформа для кастов. Это отдельный список от `leavesRoomFor`
(§9.2): последний решает, какие техники вообще стартуют, а `cloakAllowsTechnique` — какие
из них конкретно разрешены внутри плаща.

## 11. Освоение и перекрёстные зависимости

- Кредит освоения начисляется каждый активный тик (`MASTERY_CREDIT_PER_TICK = 1/(15*20)`),
  кроме Печати (1.0 за завершённый ритуал), Разрыва и Шара (кредит за тик канала) и
  Переноски (per tick).
- `Mastery.level(ninjaData, ability)` используется для масштабирования радиусов/урона/доли
  разделённого плаща.
- `Mastery.durationFactor(ninjaData, this)` — для длительности сосуда.
- Зависимости освоения (веса): см. §0 и `TechniqueDependencies`.
- `SealVesselAbility.integrity` — гейт для Совершенного (≥40) и Разделённого (>0) и Разрыва (>0).

## 12. Расхождения lang/docs с кодом

1. **Плащ чакры — броня/урон.** `en_us`/`ru_ru` описывают «4 брони и 2 урона»
   (`narutoaddon:chakra_cloak.desc`), код даёт `+8` брони и `+4` урона (`ARMOUR_BONUS`,
   `DAMAGE_BONUS`). Lang занижает вдвое (возможно, считает «половинки»).
2. **Хвостатый плащ — броня.** Lang: «двенадцать брони» (`tailed_cloak.desc`), код:
   `+16` (`ARMOUR_BONUS`). Плюс Плащ чакры остаётся активным, так что суммарно +24.
   Lang также не упоминает рёв/свечение и удар хвоста по агрессорам.
3. **Совершенный плащ — руки.** `notes/secrets.md` и часть журналов говорят «восемь ударов
   каждую секунду»; код бьёт `ARMS = 4` цели раз в 20 тиков (раз в секунду) — 4 руки, не 8.
   Lang (`perfect_cloak.desc`) согласуется с кодом («до четырёх»).
4. **Разделённый плащ — освоение союзников.** Lang обещает «+100 к запасу чакры» и
   «заметно ускоренное восстановление» — код: `SHARED_CHAKRA_CAPACITY 100`,
   `REGEN_SHARE 15…45`/сек. Совпадает. Но Lang не упоминает, что союзники получают
   Resistance/Strength только при mastery ≥ 0.5/0.75.
5. **Комбо.** Константы `COMBO` в классах (`chakra_cloak 1212`, `tailed_cloak 31213`,
   `perfect_cloak 32111`, `divided_cloak 21131`, `seal_vessel 31112`, `seal_break 31111`,
   `beast_carry 3323`) не совпадают с `ComboLayout` (`2121`, `3231`, `2133`, `2131`, `2122`,
   `2132`, `23112`). В бою используется `ComboLayout` (он перезаписывает `COMBO_MAP`), поэтому
   фактические комбо — из таблицы §0.
6. **Разрыв печати — урон.** Lang: «шесть здоровья и пятая часть сосуда» — код:
   `BACKLASH 6.0`, `INTEGRITY_COST 20` (= 1/5 от 100). Совпадает. Но Lang не упоминает
   свип каждую секунду по всем (включая союзников).
7. **Шар хвостатого — блоки.** Lang и код согласны: по умолчанию блоки не ломаются; вкл/выкл
   `/naruto debug bomb`.
8. **`docs/`** (вики) агентом не правится; в `notes/WEBChanges.md` есть пункты про разделённый и
   совершенный плащи — их описания могут отставать от текущих значений (например, Regeneration II
   у совершенного плаща добавлена позже; старые страницы могли перечислять только Speed/Resist/
   Jump/Haste). Скорость атаки и копание теперь не эффекты плаща, а сумма в `ModeHasteRules`
   (§10.5), поэтому «Haste I/II» в описании устарело. Перед публикацией сверять с §4–§5 и
   §10.5–§10.6.

## 13. Источники (файлы)

- `abilities/jutsus/ChakraCloakAbility.java`, `TailedCloakAbility.java`, `PerfectCloakAbility.java`,
  `DividedCloakAbility.java`, `SealVesselAbility.java`, `SealBreakAbility.java`,
  `TailedBallAbility.java`, `BeastCarryAbility.java`
- `events/TailedBeastEvents.java`, `events/BeastCarryEvents.java`
- `util/CloakEntry.java`, `util/ModePower.java`, `util/ModeStepAssist.java`
- `abilities/ModeResourceCurve.java` (upkeep), `abilities/ModeHasteRules.java` (скорость атаки и
  копания), `abilities/ModeSynergyRules.java` (список разрешённых техник)
- `abilities/ModeBus.java`, `abilities/ComboLayout.java`, `abilities/AbilityUnlocks.java`,
  `abilities/TechniqueDependencies.java`, `abilities/ComboRequirement.java`, `abilities/ComboGroup.java`
- `entity/jutsuprojectile/TailedBallEntity.java`
- `config/NarutoConfig.java` (tailedBallBlockDamage)
- `assets/narutoaddon/lang/en_us.json`, `ru_ru.json`
