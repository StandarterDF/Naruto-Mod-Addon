# Технический план прогрессии

Статус: **план, не реализация**. Java, ресурсы, конфиги и `docs/` не изменялись.

## 1. Центральный `ProgressionRules`

Создать `com.sekwah.narutoaddon.progression.ProgressionRules` — единственную точку правды для новых
мировых условий поверх `AbilityUnlocks`, `TechniqueDependencies` и `SkillTree`.

Основные методы:

- `bossCap(INinjaData)` — 5/6/7/8 по `wither`, `ender_dragon`, `warden`.
- `taijutsuCap(Set<ResourceLocation> unlocked)` — число Врат, разрешённое купленными узлами
  ветки `SkillBranch.TAIJUTSU`: считает уникальные купленные узлы этой ветки (всего 16),
  включая passive/utility узлы; узлы веток `GATES` и `KENJUTSU` не считаются.
- `trainingCap(INinjaData)` — то же, что `taijutsuCap` для набора разблокированных узлов игрока.
- `maxGates(INinjaData)`:
  - новые персонажи: `min(masteryCap, taijutsuCap, bossCap)`;
  - старые персонажи (legacy): `min(masteryCap, legacyCap)`, где `legacyCap` обходит boss- и
    training-гейты.
- `canActivateChakraCloak(INinjaData)` — `elder_guardian` + `rawLevel(curse_seal_one) >= 0.25`
  или legacy-исключение.
- `canReadScroll(INinjaData, ResourceLocation)` — базовые требования + майлстоун мира.
- `isSixPathsAvailable(INinjaData)` — `six_paths_dragon` + `warden_six_paths` + Риннеган +
  узел + знание свитка.
- `tryGrantSixPaths(ServerPlayer)` — выдаёт знание один раз, когда оба майлстоуна уже есть,
  независимо от порядка убийства боссов.
- `canPurchaseUnlock(Skill skill, INinjaData ninjaData)` — проверяет все статические условия
  покупки до проверки/списания очков. Возвращает результат и машиночитаемую причину.
- `missingRequirement(...)` — машиночитаемая причина для UI и lang-сообщения.

Сервер вызывает эти методы перед тратой ресурсов. Клиент вызывает те же правила на синканном NBT
только для окраски строк и подсказок.

## 2. Участие в убийстве босса

### 2.1 Почему текущей системы недостаточно

`BossMilestoneEvents` сейчас находит killing player через `DamageSource#getEntity()` или
`getKillCredit()`. Это учитывает только последний удар и позволяет убить босса одним участником,
получив награду вместо всей группы.

### 2.2 Где хранить данные

Вариант A — persistent data сущности босса:

- `Map<UUID, Float> playerDamage`;
- `float totalDamage`;
- `long fightStartedGameTime`.

Данные переживают выгрузку чанка вместе с сущностью. На смерти босса карта читается и очищается.

Вариант B — `SavedData` уровня. Нужен, если хочется хранить незавершённые бои и отложенные награды
для офлайн-участников. Для первой реализации достаточно A.

### 2.3 Какое событие использовать

Использовать `LivingDamageEvent`, а не `LivingHurtEvent`:

- `LivingHurtEvent` срабатывает до брони, Resistance и absorption;
- `LivingDamageEvent` получает фактический урон после этих снижений;
- учитывать только `!event.isCanceled()` и `event.getAmount() > 0`.

Подписаться с высоким приоритетом и документировать, что очень поздние изменения другими модами
могут не попасть в статистику.

### 2.4 Атрибуция урона

Порядок определения владельца:

1. `event.getSource().getEntity()` — игрок;
2. `ShadowCloneEntity#getOwner()`;
3. снаряд/сущность с владельцем;
4. моб под гендзюцу — `GenjutsuEvents.getCaster(...)`;
5. анонимный урон с `KillCredit.credit(...)` — pending credit владельца.

Для анонимных авто-ударов плащей и подобных эффектов расширить `KillCredit`: помимо установки
`lastHurtByPlayer`, писать временную pending-метку «следующий урон принадлежит UUID». Это предотвращает
засчитывание старого kill credit случайному последующему урону.

### 2.5 Формула участия

```text
contribution(player) = playerDamage(player) / totalDamage(boss)
```

`totalDamage` — сумма всего фактического урона по боссу за бой, включая урон без игрока.
Пример: Варден получил 120/180/200 урона от трёх игроков, всего 500. Доли — 24%/36%/40%, все три
получают майлстоун. Игрок с 60 урона получает 12% и не проходит порог.

Порог хранить в конфиге, default `0.15`.

### 2.6 Выдача награды

На `LivingDeathEvent`:

- вычислить доли;
- каждому онлайн-ниндзя с долей ≥ порога и без уже claimed id выставить соответствующий майлстоун;
- вызвать `tryGrantSixPaths(player)`: если есть `six_paths_dragon` и `warden_six_paths`, выдать знание
  `scroll_six_paths_mode` один раз;
- остальные фиксированные знания выдать напрямую;
- отправить `AddonDataSync` и сообщение;
- повторное убийство не даёт вторую награду.

**Не делать fallback на last-hit**, если tracker пуст: это снова открывает kill-steal. Пустая карта
означает отсутствие квалифицированного урона. Старые майлстоуны сохраняются как есть.

Для офлайн-участников можно добавить очередь pending claims в `SavedData` уровня и зачислить её при
логине. Это P1, но не влияет на базовую механику.

## 3. NBT и миграция

### 3.1 Новые данные

В `NinjaData`:

- `claimedBossMilestones` — существующее множество; новые id:
  - `six_paths_dragon`;
  - `warden_six_paths`;
  - `wither_sword_unlock` — личный гейт мечей (Визер ≥33%, см. §3.4).
- `int legacyGateCap` — какой потолок Врат был доступен старому персонажу до обновления.
- `Set<ResourceLocation> legacyModeExceptions` — уже купленные режимы, которые не должны заблокироваться
  новым гейтом.
- `int progressionVersion` — отсутствие тега означает «старое сохранение».

Отдельные `gate_vi_unlocked`/`gate_vii_unlocked`/`gate_viii_unlocked` не нужны: используются
существующие `wither`/`ender_dragon`/`warden`.

### 3.2 Миграция при первом входе

Если `progressionVersion == 0`:

1. Запомнить уже купленные режимы в `legacyModeExceptions`.
2. Вычислить `legacyGateCap` по `rawLevel(eight_gates)`:
   - ≥0.9286 → 8;
   - ≥0.7857 → 7;
   - ≥0.6429 → 6;
   - иначе 5.
3. Если claimed `ender_dragon` → добавить `six_paths_dragon`.
4. Если известно `scroll_six_paths_mode` или куплен `ability:six_paths_mode` →
   добавить `six_paths_dragon` и `warden_six_paths`.
5. Сохранить `progressionVersion = 1`.
6. Вызвать `tryGrantSixPaths(player)`, чтобы игрок, убивший Вардена раньше дракона, получил знание
   сразу после миграции/логина.

Новые персонажи получают `legacyGateCap = 8` и пустой `legacyModeExceptions`: их ограничивают только
мастерство, боссы и число купленных узлов Тайдзюцу (`taijutsuCap`).

Для старого персонажа применяется **legacy-формула**, которая обходит boss- и training-гейты:
`maxGates = min(masteryCap, legacyCap)`. Такой игрок не теряет ступень из-за отсутствия
боссов/узлов Тайдзюцу. Новые персонажи используют строгую формулу
`min(masteryCap, taijutsuCap, bossCap)`.

### 3.3 Что синхронизировать

`claimedBossMilestones`, `legacyGateCap`, `legacyModeExceptions` и mastery уже входят в NBT-снимок
через `serializeNBT`/`serializeSyncNBT`. Отдельный `@Sync` не требуется: провайдер — `AddonNinjaData`,
а `@Sync` на вложенном `NinjaData` не работает.

### 3.4. Персональный гейт для мечей Тумана

- Майлстоун `wither_sword_unlock` хранится в NBT игрока (`claimedBossMilestones`);
  старый мировой `NarutoWorldFlags`/`witherDefeated` больше не используется.
- `BossMilestoneEvents` выдаёт майлстоун при смерти `WitherBoss` только участникам
  с долей ≥33% фактического урона (атрибуция клонов/снарядов как в §2).
- Флаг «кто-то убил Визера» недостаточен: environmental-смерть без участия игрока
  ничего не открывает.
- `GreatSwordDrops` проверяет майлстоун убийцы до броска 10%.
- Старого grandfather нет; оператор ставит майлстоун конкретному игроку debug-командой.
- Крафт и торговля мечами не затрагиваются.

## 4. Серверные проверки

### 4.1 Врата

- `EightGatesAbility.maxGates(...)` заменить на `ProgressionRules.maxGates(...)`.
- `maxGates` использует `masteryCap`, `taijutsuCap` (trainingCap) и `bossCap` для новых
  персонажей; для legacy — `min(masteryCap, legacyCap)`, который обходит boss/training.
- Проверять новый потолок до открытия следующей ступени, включая `trainingCap` соответствующей
  ступени (3/6/8/10/13/16 узлов TAIJUTSU).
- `ServerUnlockSkillPacket` для `gate_peacock`/`gate_tiger`/`gate_elephant` и ступеней Врат
  также проверяет `trainingCap` (число купленных узлов TAIJUTSU) для соответствующей ступени.
- При понижении доступного потолка аккуратно закрыть лишние ступени. 8 Врата нельзя закрыть
  вручную, но они автоматически закрываются на `0.5` сердца; принудительное закрытие возможно
  только как системная операция/debug.
- В `GateCounterOverlay` показывать следующую заблокированную ступень и требование:
  `VI — нужно 10 узлов Тайдзюцу + Визер`,
  `VII — нужно 13 узлов Тайдзюцу + Визер + дракон`,
  `VIII — нужно 16 узлов Тайдзюцу + Визер + дракон + Варден`.
  Если Врата пока закрыты, вывести следующий порог отдельной строкой в HUD/меню: текущий
  `GateCounterOverlay` рисуется только при `gateCount > 0`.

### 4.2 Плащ чакры

- `ChakraCloakAbility.canStartToggle/handleCost` вызывают `ProgressionRules.canActivateChakraCloak`.
- Закрытие уже активного плаща всегда разрешено, даже если условие перестало выполняться.
- Старые владельцы пропускаются через `legacyModeExceptions`.

### 4.3 Свитки

- `JutsuScrollItem.use` перед списанием вызывает `canReadScroll`.
- `revealFromPool` фильтрует кандидатов тем же правилом.
- Сообщение объясняет, какого босса не хватает; свиток остаётся в руке.

### 4.4 Шесть Путей

- `AbilityUnlocks.isUnlocked` для `six_paths_mode` добавляет `six_paths_dragon` + `warden_six_paths`.
- `SixPathsModeAbility.canStartToggle` перепроверяет Риннеган, 100 сенина и майлстоуны.
- Операторский `/naruto debug` сохраняет обход для тестов.

### 4.5 Покупка узла (`canPurchaseUnlock`)

`ServerUnlockSkillPacket` должен проверять `ProgressionRules.canPurchaseUnlock(...)` **до**
проверки очков и до `spendPoints`:

```text
handle(ServerUnlockSkillPacket, ServerPlayer):
  1. resolve skillId + ninjaData
  2. if !canPurchaseUnlock(skill, ninjaData):
        send refusal message with missingRequirement(...)
        return (очки не тратятся, узел остаётся заблокированным)
  3. проверка очков (SkillPoints / SkillTree)
  4. spendPoints(...)
  5. записать узел как купленный; sync
```

Grandfather: уже купленные узлы не отбираются, но новые покупки идут по строгим правилам.
`hardProgressionEnabled=false` отключает мировые гейты для легаси-серверов и тестов.

### 4.6 Статические условия покупки по семействам

- **Плащи:** `chakra_cloak` — Древний страж + `rawLevel(curse_seal_one) ≥ 0.25`;
  `tailed_cloak` — майлстоун `wither` + изученный Плащ чакры;
  `divided_cloak` — майлстоун `ender_dragon` + Хвостатый плащ + изученный Печать-сосуд;
  `perfect_cloak` — майлстоун `warden` + Хвостатый плащ + изученный Печать-сосуд;
  `seal_vessel` — майлстоун `ender_dragon` + Хвостатый плащ;
  `seal_break` — майлстоун `warden` + изученный Печать-сосуд;
  `tailed_ball` — майлстоун `warden` + изученный Совершенный плащ.
- **Врата-техники:** `gate_peacock` — `elder_guardian` + raw mastery ≥21.43% (3 Врат);
  `gate_tiger` — `wither` + raw mastery ≥35.71% (4 Врат);
  `gate_elephant` — `wither` + raw mastery ≥64.29% (6 Врат).
  6/7/8 Врат дополнительно ограничены `bossCap`.
- **Камуи:** `kamui`/`kamui_phasing` — `elder_guardian` + изученный Шаринган.
- **Мангэкё:** Аматэрасу/Кагуцути/Цукуёми/Сусаноо — `wither` + изученный Шаринган
  и соответствующие свитки; Изанаги/Изанами/Котоамацуками — `ender_dragon` + Шаринган.
- **Риннеган:** майлстоун `ender_dragon` + изученный Шаринган + ≥1 изучённая Мангэкё-техника.
- **Тенсейган:** изученный Бьякуган + `scroll_tenseigan` (библиотекарь L5 — 80 изумрудов, странствующий торговец rare — 96, End/Tier3); майлстоун дракона не нужен.
- **Дхарма:** `chakra_charge` + `scroll_dharma_eye` (библиотекарь L5 — 80 изумрудов, странствующий торговец rare — 96, End/Tier3); майлстоун Вардена не нужен.
- **Мудрец:** майлстоун `warden` + изученный `senjutsu_charging`.
- **Шесть Пути:** `six_paths_dragon` + `warden_six_paths` + изученный Риннеган или Тенсейган + узел/свиток.
  100 сенина нужны при активации, не при покупке; выбранный глаз должен быть открыт.
- **Гудодама:** покупка `gudodama_form` требует изученных Шести Путей + raw mastery ≥50%;
  полная форма — ≥95%; `gudodama_guard`/`gudodama_launch` требуют изученных Шести Путей.

### 4.7 Разделение покупки и активации

- **Покупка** проверяет только статические условия (раздел 4.6) и очки.
- **Активация** (`canStartToggle`/`handleCost`) дополнительно проверяет временные ресурсы:
  чакра, сенин, КД, активный сосуд/целостность, наличие предмета в руке/инвентаре.
- Уже активированный режим можно выключить всегда, даже если условие перестало выполняться.
- Великие мечи: покупка `ken_*_art` требует `ken_great_blades` **и соответствующий меч в инвентаре**;
  техники Кендзюцу требуют любой меч в инвентаре. Использование искусства тоже требует меч.
  `bone_tools`/`camellia_dance` предмет не требуют: они сами создают костяной инструмент/клинок.
  Узел остаётся изучённым, если предмет позже потерян. Это целевое правило плана, не текущий факт кода.

## 5. Клиент и UI

- `JutsuScreen` показывает не только «закрыто», но и причину:
  - нужен Визер/дракон/Варден;
  - недостающее освоение;
  - нужен Древний страж;
  - Печать I <25%.
- `SkillTreeScreen` затемняет узел, если `canPurchaseUnlock` ложен, но оставляет его видимым;
  показывает lock reason; клиент не отправляет покупку для заблокированного узла. Использует тот же
  расчёт `taijutsuCap`/`maxGates`, что и сервер (на синканном NBT).
- `JutsuScreen` для техники показывает причину блокировки (нужен босс/мастерство/свиток/узлы
  Тайдзюцу). Использует тот же расчёт.
- `GateCounterOverlay` показывает `VI — нужно 10 узлов Тайдзюцу + Визер`,
  `VII — нужно 13 узлов Тайдзюцу + Визер + дракон`,
  `VIII — нужно 16 узлов Тайдзюцу + Визер + дракон + Варден`.
- `ModeHudOverlay` может показывать прогресс Печати I до eligibility плаща.
- `ChakraAndStaminaGUI`/`ModeHudOverlay`: бар чакры показывает `пул + свои батареи`
  (Curios + инвентарь), прогноз `мм:сс` — по суммарному запасу.
- Слот Curios `chakra_battery`: `slots/chakra_battery.json`, тег `curios:chakra_battery`,
  запись в `entities/player.json`; иконка `items/empty_battery_slot`.
- `PlayerWakeUpEvent`: естественное утреннее пробуждение обнуляет `strain` всех режимов
  и `gateStrain`, даёт `restedTimer` 30 с (реген чакры ×3.0, proposal); побудка уроном/ночью
  ничего не даёт, как сейчас.
- Книга-путеводитель (`NinjaHandbook` + `GuidebookData` в NBT игрока): журнал подсказок,
  главы из записок, привязка `Owner`/`OwnerName`, перекрафт с восстановлением изученного.
  Причина «нужен Визер ≥33% для мечей» показывается и в книге, и в `JutsuScreen`/HUD дропа.
- Все строки — через `en_us.json` и `ru_ru.json`, без хардкода.

## 6. Loot и fixed rewards

- JSON-изменения — по `loot-plan.md`.
- `BossMilestoneEvents` не выдаёт свиток-предмет: майлстоун пишется в `claimedBossMilestones`,
  а покупка узла открывается через `ProgressionRules.canPurchaseUnlock` (флаг + tier + базы + очки).
  Терять/сжигать нечего; книга-путеводитель показывает новую доступную ветку.
- Ранний `scroll_eight_gates` перестаёт быть фиксированной наградой Визера.
- Случайные таблицы Dragon/Warden можно убрать: их награды полностью определяет код.

## 7. Конфиг

Предлагаемые значения:

| Опция | Default | Смысл |
|---|---:|---|
| `hardProgressionEnabled` | true | Включает мировые гейты |
| `bossParticipationThreshold` | 0.15 | Доля урона для майлстоуна |
| `witherSwordParticipation` | 0.33 | Доля урона по Визеру для `wither_sword_unlock` |
| `chakraCloakCurseSealMastery` | 0.25 | Собственное освоение Печати I |
| `sixPathsDragonMilestoneRequired` | true | Требовать дракона перед Варденом |
| `grandfatherExistingProgress` | true | Сохранять доступ старых персонажей |
| `curseSealTwoPityChests` | 0 | 0 — без pity; N — гарантия после N подходящих сундуков |

`hardProgressionEnabled=false` возвращает старое поведение для легаси-серверов и тестов.

## 8. Этапы внедрения

### P0 — базовые гейты и миграция

1. `ProgressionRules` + NBT-поля + миграция.
2. Damage participation tracker на `LivingDamageEvent`.
3. Врата 6–8 через Визера/дракона/Вардена.
4. Плащ чакры через Древнего стража + Печать I 25%.
5. Удалить Шесть Путей из случайного лута; цепочка дракон → Варден.
6. Fixed rewards боссов и очистка поздних случайных пулов.
7. Безопасные сообщения об отказе.

### P1 — видимость и защита обходов

1. UI lock reasons и индикатор Врат.
2. Проверка майлстоуна при чтении поздних свитков.
3. Очистка pool Sharingan/Sage/Tailed Cloak/Seal Vessel.
4. Очередь наград для офлайн-участников.
5. Достижения за боссов, Врата и плащи.

### P2 — балансировка и качество

1. Pity для Печати II.
2. Перестановка ветки сосуда/Совершенного плаща через редактор дерева.
3. Синхронизация рангов с новой лестницей.
4. Плейтест chance/weights и порогов.
5. Расширение `verify_all.py` проверками позднего лута.

## 9. Тестовые сценарии

1. **Fresh world:** 20 End City/Ancient City сундуков и рыбалка — Шесть Путей не выпадают.
2. **Врата без боссов:** 95% mastery + 3 узла Тайдзюцу → максимум 3; +8 узлов → максимум 5.
3. **Визер:** 70% mastery + 15% урона + 10 узлов Тайдзюцу → 6 Врат; с 9 узлами → максимум 5;
   при 10% урона майлстоун не выдаётся.
4. **Последовательность:** убит только дракон — 7 Врат закрыты.
5. **Полная цепочка:** Визер + дракон + Варден + 95% mastery + все 16 узлов Тайдзюцу → 8 Врат.
6. **Плащ:** нет Древнего стража — отказ; есть страж, но Печать I 24% — отказ; 25% — активация.
7. **Печать II:** выпадает в Tier1/Overworld Tier2, не выпадает в Nether Tier2/Tier3/End/fishing.
8. **Мультиплеер:** три игрока с долями 24/36/40% все получают майлстоун.
9. **Клон:** урон клона засчитывается владельцу.
10. **Анонимный авто-удар:** `KillCredit` правильно атрибутирует урон плаща.
11. **Старый персонаж:** уже купленный Плащ/Шесть Пути продолжают работать; высокое mastery Врат
    сохраняет прежний потолок.
12. **Свиток Дхармы без Вардена:** читается и расходуется при остальных выполненных условиях; отдельного босс-гейта нет.
13. **Повторный босс:** вторая награда не выдаётся.
14. **Варден раньше дракона:** флаг участия сохраняется; после дракона знание Шести Путей выдаётся без повторного Вардена.
15. **Config false:** мировые гейты выключены, старое поведение возвращается.
16. **Статический гейт:** `verify_all.py` → exit 0; JSON валидны; поздних свитков в ранних пулах нет.

## 10. Основное правило: branch node gating (все 22 ветки)

Утверждённое основное правило (не опциональное). Распространяет механику прогрессии от купленных
узлов ветки на все ветки `SkillBranch`. Полные таблицы — `branch-gating.md`.

### 10.1 Метрики и централизация

`ProgressionRules` (единственная точка правды):

- `branchNodeCount(SkillBranch, Set<ResourceLocation> unlocked)` — число уникальных купленных
  узлов ветки (passive + unlock).
- `branchNodeRatio(SkillBranch, Set<ResourceLocation> unlocked)` — доля 0..1.
- `branchNodeTier(SkillBranch, int count)` — ступень по пороговой таблице ветки
  (0..5, для TAIJUTSU 0..6 по спец. лестнице 3/6/8/10/13/16).
- `requiredBranchTier(Skill)` — рекомендуемый tier unlock-узла (таблица §5 `branch-gating.md`).

Источник списка узлов ветки — `Skill.java` (361 узел). Не хардкодить отдельно; при добавлении
нового узла в `Skill.java` он автоматически попадает в счётчик по `SkillBranch`.

### 10.2 `Skill` — хранение `requiredBranchTier`

Вариант A (предпочтительный): добавить поле `int requiredBranchTier` в `Skill` (default 0) и
заполнять в `Skill.java` при объявлении узла: `unlock("sharingan_susanoo", SkillBranch.SHARINGAN, ...,
requiredBranchTier=4)`. Это делает правило декларативным и проверяемым `verify_all.py`.

Вариант B: таблица в `ProgressionRules` по `ResourceLocation`. Дублирует данные, хуже для
поддержки. Использовать только если A невозможен.

Passive-узлы (`node(...)`) всегда имеют `requiredBranchTier = 0`.

### 10.3 `canPurchaseUnlock` — проверка branch tier

Добавить пункт в порядок проверок (§4.5 `technical-plan.md`/§13.2 `progression-plan.md`):

```
2. branchNodeTier(skill.branch, branchNodeCount(skill.branch, unlocked)) >= skill.requiredBranchTier
```

Проверяется **до** проверки очков и `spendPoints`. При отказе — `missingRequirement("branch_tier",
branch, required, current)` + lang-сообщение.

### 10.4 TAIJUTSU — специальный случай Врат

- `taijutsuCap`/`trainingCap`/`maxGates` используют спец. лестницу 3/6/8/10/13/16 (§5
  `progression-plan.md`). Это **не** заменяется общей формулой.
- Unlock-узлы TAIJUTSU получают `requiredBranchTier` по спец. лестнице (§5.3 `branch-gating.md`):
  `body_fist` tier 1 (≥3), `taijutsu_projectile_cut`/`drunken_fist`/`palm_block` tier 2 (≥6),
  `size_expansion`/`flame_fist`/`water_hand`/`bone_bullets` tier 3 (≥8).
- Узлы веток `GATES` и `KENJUTSU` не считаются в `taijutsuCap`, даже с именами `taijutsu_*`.

### 10.5 Cross-mastery (малая примесь)

`TechniqueDependencies`: `discipline = (1-w)·branchAverage + w·branchNodeRatio`, `w` по умолчанию
0.1. Новое поле конфига `NarutoConfig.branchNodeMasteryWeight` (default 0.1). Старое
`branchMasteryWeight` сохраняется. Для legacy-персонажей `branchNodeRatio` считается по фактически
куплённым узлам (без grandfather-исключения, т.к. это бонус).

### 10.6 Гейты режимов/техник (примеры)

- Плащ чакры — `SAGE` tier ≥3 (и Древний страж + Печать I ≥25%).
- Камуи — изученный Шаринган + Древний страж; узлы `space_kamui`/`space_phasing` без tier-гейта SPACE (tier 0).
- Великие мечи — `KENJUTSU` tier ≥4 + предмет в инвентаре.
- Мангэкё-техники — `SHARINGAN` tier ≥3/4 + Визер.
- Сусаноо/Изанаги/Изанами/Котоамацуками — `SHARINGAN` tier ≥4 + мировые гейты.
- Риннеган — `RINNEGAN` tier ≥1 + изученный Шаринган + ≥1 Мангэкё + дракон.
- Тенсейган — `TENSEIGAN` tier ≥1 + изученный Бьякуган + свиток без драконьего майлстоуна; глубокие техники — tier ≥4.
- Дхарма — `DHARMA` tier ≥4 + `chakra_charge` + свиток без Вардена.
- Мудрец — `SAGE` tier ≥4 + Варден.
- Шесть Путей — `SIX_PATHS` tier ≥3 + изученный Риннеган **или** Тенсейган + оба майлстоуна.
- Совершенный плащ/Разрыв/Шар — `SAGE` tier ≥4 + боссы.
- CLONES глубокие (`clone_storage`, `clone_multi`) — `CLONES` tier ≥3/4.
- SENRIGAN поздние (`freecam`, `deathmark`, `deathstep`, `world`) — `SENRIGAN` tier ≥4.
- TENSEIGAN поздние (`projectile_reflect`, `gravity_press`, `otsutsuki_will` и т.д.) — tier ≥4.
- Врата — `TAIJUTSU` спец. лестница + боссы.

Полный список всех 193 unlock-узлов с tier — `branch-gating.md` §5.

### 10.7 Клиент

- `SkillTreeScreen`: показывать `N/M` узлов ветки, текущий tier, следующий порог, lock reason
  «нужно K узлов ветки X»; затемнять узел при `!canPurchaseUnlock`.
- `JutsuScreen`: lock reason по branch tier («ветка не развита»).
- Клиент использует тот же расчёт на синканном NBT; не отправляет покупку для заблокированного узла.
- Все строки — через lang-файлы.

### 10.8 Конфиг

| Опция | Default | Смысл |
|---|---:|---|
| `branchNodeGatingEnabled` | **true** | Включает branch node gating для всех веток |
| `branchNodeMasteryWeight` | 0.1 | Вес примеси branchNodeRatio в cross-mastery |
| `hardProgressionEnabled` | true | Мировые гейты (уже есть) |

`branchNodeGatingEnabled=false` отключает branch tier-проверки (для легаси/тестов), но
`branchNodeRatio`-примесь в mastery остаётся (это бонус, не гейт).

### 10.9 Миграция

- Метрика считается по фактически купленным узлам. Grandfather для уже купленных узлов
  сохраняется (не отбираются), но новые покупки строгие.
- Для legacy-персонажей `branchNodeRatio` считается по купленным узлам.
- Добавления узлов в будущих версиях: новые узлы просто увеличивают N и могут сдвинуть
  пороги; уже купленные узлы не теряются.

### 10.10 Тесты

- Deadlock-проверка: для каждого gated unlock-узла `passiveCount + lowerTierUnlocks >= threshold[tier]`.
- Tier-расчёт на синтетических наборах (0, threshold-1, threshold, N).
- Legacy: старый персонаж сохраняет доступ, новые покупки строгие.
- `verify_all.py` проверяет: каждый unlock в `Skill.java` имеет `requiredBranchTier` (или default 0
  только для passive), пороги в `ProgressionRules` совпадают с `branch-gating.md`.
- Клиентский импорт-скан и JSON-валидность (уже есть).
