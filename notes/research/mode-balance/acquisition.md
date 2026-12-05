# Карта получения режимов и глаз (актуальное состояние кода)

Дата фиксации: 27.11.2026. Актуализировано по принятым изменениям прогрессии; источник — текущий рабочий код и ресурсы аддона (`src/main/...`).

## 0. Общие правила, одинаковые для всех режимов/глаз

- **Ниндзя-режим обязателен.** Чтение свитков (`JutsuScrollItem`), boss-майлстоуны (`BossMilestoneEvents`), ранги (`NinjaRanks`) и большинство техник работают только при `INinjaData.isNinjaModeEnabled() == true`.
- **Два независимых гейта.** Большинство «глубоких» техник — и узел дерева скилов, и свиток. Узел покупается за очки скилов и должен быть в `SkillTree` unlocked-set; свиток пишет знание в scroll-set. `AbilityUnlocks.isUnlocked` требует оба (для `six_paths_mode` явно проверяются и узел, и свиток; для остальных свиток нужен, чтобы купить узел — `Skill.requiresScroll()`).
- **Дополнительные зависимости.** `AbilityUnlocks` добавляет обязательные базы: Риннеган требует Шаринган + хотя бы одну Мангэкё-технику (Цукуёми/Сусаноо/Изанаги/Изанами); Тенсейган требует Бьякуган; Шесть Путей требуют Риннеган **или** Тенсейган. OR-гейт Шести Путей живёт в `AbilityUnlocks.firstMissingBase`/`isUnlocked`; в `TechniqueDependencies` режим помечен `independent`, потому что граф зависимостей умеет только AND и прежний вес `rinnegan 0.30` удалён. Аматерасу требует огненное дыхание + Шаринган; Курай/Суггестия требуют гендзюцу; Курама-плащи требуют предыдущие плащи и т.д.
- **Конфиги.** Глаза/режимы можно отключить в `NarutoConfig`: `sharinganEnabled`, `byakuganEnabled`, `rinneganEnabled`, `tenseiganEnabled`, `senriganEnabled`, `dharmaEyeEnabled`, `sageModeEnabled`. Если выключено — активация не проходит (сообщение `jutsu.fail.*.disabled`), но узлы/свитки у игрока остаются.
- **Обход гейтов.** Обычный путь: очки + узел + свиток + базы + включённый конфиг. Операторский обход: `/naruto debug` (permission level 2): `points all`, `unlock all` (все узлы + все свитки), `scrolls` (все свитки), `mastery ... max`, `refill`, `cooldowns`, `untoggle`. `/give` может выдать свиток, но чтение всё равно проверяет `base` и `firstMissingBase`.
- **Старые персонажи.** Узлы и свитки хранятся в NBT (`narutomod:<path>` id узлов, scroll-set). Старые сохранения их сохраняют. Новые зависимости могут «заблокировать» уже купленную технику, если базы нет (Риннеган, Тенсейган, Шесть Путей). Для Шести Путей теперь достаточно любого из двух глаз: персонаж с Тенсейганом не обязан дополнительно получать Риннеган, а знание свитка/узла сохраняется, даже если оба глаза пока закрыты. Boss-майлстоуны одноразовые и привязаны к id босса в сохранении; если босс убит до установки аддона/до становления ниндзя/с выключенным ниндзя-режимом — флаг не выдаётся и повторно не выдастся; знание Шести Путей появляется отдельно, когда оба нужных флага уже есть. Ранги: пустой `ninjaRank` у старого сохранения переводится в `genin` при первом тике после становления ниндзя. Новой миграции данных нет; поля вроде `seninMana` клампятся (без техники сбора природной энергии пул = 0).

## 1. Boss-майлстоуны (одноразово на ниндзя)

`BossMilestoneEvents.onLivingDeath`: участник-ниндзя с долей ≥15% фактического урона получает
персональный флаг в `claimedBossMilestones`. Сам майлстоун предмет не выдаёт; лут-модификаторы
работают отдельно.

| Босс | id майлстоуна | Что даёт майлстоун |
|---|---|---|
| Эндер-дракон | `ender_dragon`, `six_paths_dragon` | гейты соответствующих узлов; первая половина цепочки Шести Путей |
| Визер | `wither` | гейт Хвостатого плаща; при доле ≥33% ещё `wither_sword_unlock` |
| Древний страж | `elder_guardian` | гейты Камуи/Камуи-фазы |
| Варден | `warden`, `warden_six_paths` | гейты Мудреца/Совершенного плаща; вторая половина цепочки Шести Путей |

Когда оба флага Шести Путей уже стоят, `ProgressionRules.tryGrantSixPaths` один раз выдаёт знание
`scroll_six_paths_mode`. Дополнительно:
- Варден с шансом 10% (`GreatSwordDrops.DROP_CHANCE`) роняет один из 7 великих мечей Тумана (Samehada, Kubikiribocho, Nuibari, Kiba, Kabutowari, Hiramekarei, Shibuki).
- Варден loot-модификатор (chance 1.0) имеет пустой `entries`: свитков он не выдаёт.
- Дракон loot-модификатор (chance 1.0) также имеет пустой `entries`: свитков он не выдаёт.
- Визер loot-модификатор (chance 1.0): `scroll_gate_tiger` (1), `scroll_gate_elephant` (1), `scroll_susanoo` (2), `scroll_tsukuyomi` (2), `scroll_amaterasu` (2), `toneri_scarf` (1). Итого вес 9.
- Древний страж loot-модификатор (chance 1.0): `scroll_kamui_phasing` (2), `scroll_gate_peacock` (1), `technique_scroll` (3). Итого вес 6.
- Сундуки Нижнего мира (bastion/fortress/ruined portal, `scrolls_nether`, chance 0.5): `amaterasu` 3, `kagutsuchi` 3, `susanoo` 3, `tsukuyomi` 3, `kotoamatsukami` 3, `izanagi` 3, `izanami` 3, `kamui` 3, `kamui_phasing` 2. Итого вес 26.
  `scroll_kamui` до этого не лежал ни в одной таблице: у Древнего стража был только `kamui_phasing` (плюс торговля библиотекаря L5 и странствующего торговца, 64 изумруда).
- Патрульный капитан (`RaidEvents#pickCaptainScroll`, только `PatrolLeader`): 16 % Расенган, 16 % Восемь Врат, 16 % Шаринган, 16 % Бьякуган, 27 % на девять искусств Шарингана по 3 % (`amaterasu`, `kagutsuchi`, `susanoo`, `tsukuyomi`, `kotoamatsukami`, `izanagi`, `izanami`, `kamui`, `kamui_phasing`), 5 % Кирин, 4 % Расенсюрикен. Победа в рейде один раз за рейд: 25 % на `rasenshuriken` / `eight_gates` / `kamui` / `sage_mode`.

## 2. Источники свитков по типам контейнеров

| Источник (loot table id / условие) | chance | luck | min/max | Свитки/предметы (веса) |
|---|---:|---:|---:|---|
| `minecraft:chests/end_city_treasure` (scrolls_end) | 0.6 | 0.10 | 1/1 | `chibaku_tensei` 3, `seal_vessel` 2, `divided_cloak` 2, `tenseigan` 1, 11 свитков гравитации Тенсейгана по 2, `amaterasu`/`kagutsuchi`/`susanoo`/`tsukuyomi` по 2, `izanagi` 1, `izanami` 1, `kotoamatsukami` 2, `kirin` 2. Сумма 44 |
| Ancient city / ice box (scrolls_tier3) | 0.3 | 0.08 | 1/1 | `dharma_eye` 1, 9 свитков техник Дхармы по 2, `tailed_ball` 1, `seal_break` 1, `izanagi` 1, `izanami` 1, `kotoamatsukami` 2. Сумма 25 |
| Stronghold corridor/crossing/library, shipwreck treasure, village weaponsmith (scrolls_tier2) | 0.18 | 0.06 | 1/1 | `eight_gates` 3, `senrigan` 2, 9 отдельных свитков Сенригана по 2, `curse_seal_two` 2, `rasengan` 4, `sharingan` 2, `byakugan` 2, `multi_shadow_clone` 3. Сумма 36 |
| Любые `chests/*` кроме `narutoaddon:` (dungeons) | 0.4 | 0.03 | 1/2 | явных свитков режимов/глаз нет; `technique_scroll` 8, стат-свитки и снаряжение |
| Рыбалка (fishing + aquaculture) | 0.02 | 0.02 | 1/1 | `multi_shadow_clone` 6, `technique_scroll` 5, `rasengan` 4, `sharingan` 3, `byakugan` 3. Сумма 21 |
| Археология common (trail ruins common / desert pyramid / desert well / ocean ruins) | 0.18 | 0.04 | 1/1 | `byakugan` 2, `chakra_crystal` 5, `military_pills` 6. Сумма 13 |
| Археология rare (trail ruins rare / buried treasure / shipwreck treasure / mansion) | 0.2 | 0.05 | 1/1 | `rasengan` 2, `byakugan` 3, `chakra_crystal` 4. Сумма 9 |
| Trial rewards (vault/spawner, кроме блоков и `narutoaddon:`) | 0.5 | 0.05 | 1/1 | `technique_scroll` 12, `rasengan` 4, `multi_shadow_clone` 4, `sharingan` 2, `byakugan` 2, плюс статы/снаряжение |
| Boss warden | 1.0 | 0.05 | 1/1 | `entries` пуст: свитков нет |
| Boss dragon | 1.0 | 0.05 | 1/1 | `entries` пуст: свитков нет |
| Boss wither | 1.0 | 0.05 | 1/1 | `gate_tiger` 1, `gate_elephant` 1, `susanoo` 2, `tsukuyomi` 2, `amaterasu` 2, `toneri_scarf` 1. Сумма 9 |
| Boss guardian | 1.0 | 0.05 | 1/1 | `kamui_phasing` 2, `gate_peacock` 1, `technique_scroll` 3. Сумма 6 |
| Nether chests: bastion/fortress/ruined portal (scrolls_nether) | 0.5 | 0.04 | 1/1 | `amaterasu` 3, `kagutsuchi` 3, `susanoo` 3, `tsukuyomi` 3, `kotoamatsukami` 3, `izanagi` 3, `izanami` 3, `kamui` 3, `kamui_phasing` 2. Сумма 26 |
| Патрульный капитан (`RaidEvents`, не таблица) | 1.0 | — | 1/1 | `rasengan` 16, `eight_gates` 16, `sharingan` 16, `byakugan` 16, девять искусств Шарингана по 3 (27), `kirin` 5, `rasenshuriken` 4. Сумма 100 |
| Победа в рейде (один раз за рейд) | 1.0 | — | 1/1 | `rasenshuriken` / `eight_gates` / `kamui` / `sage_mode`, по 25 % |

`AddLootModifier` сначала бросает `chance + luck_bonus × max(0, luck)`, затем выбирает один предмет
по весу и выдаёт `min..max` штук. Поэтому шанс конкретного свитка без Luck равен `chance × weight/total`.
`technique_scroll` — только практика/скидка, а не знание `JutsuScrollItem`.

## 3. Six Paths Mode (`narutomod:six_paths_mode`)

- **Узел:** `six_paths_mode` (id `narutomod:six_paths_mode`) в ветке `SIX_PATHS`, стоимость 120, требует `six_paths_gate` (стоимость 60, требует `six_paths_base` costing 40). Полная ветка: 40+46+52+64+60+120 ≈ 382 очка + ветка Риннегана или Тенсейгана.
- **AbilityUnlocks:** требуется `rinnegan` **или** `tenseigan` unlocked; узел + свиток. OR-проверка находится в `AbilityUnlocks.firstMissingBase`.
- **Свиток:** `scroll_six_paths_mode` больше не имеет единственного base `rinnegan`; знание `narutomod:six_paths_mode`, без пула. При чтении `firstMissingBase` всё равно требует любой из двух глаз, поэтому `/give` без Риннегана и Тенсейгана свиток не прочитает.
- **Источники свитка:** странствующий торговец (rare) — 96 изумрудов; автоматическое знание после майлстоунов `six_paths_dragon` + `warden_six_paths`. В End/Tier3/fishing/босс-луте явного свитка нет.
- **Runtime-требования:** открыт Риннеган или Тенсейган, включён конфиг выбранного глаза, 100 сенина на открытие (75 при открытом Мудреце), КД 6000 тиков, растущий upkeep `0.28 / 0.0555`, tau 180 с. Закрытие активного глаза завершает режим.
- **Обход:** op `unlock all`/`scrolls`; выключенный конфиг выбранного глаза или отсутствие подходящего одного из двух глаз блокирует старт.
- **Старые персонажи:** узел и знание свитка сохраняются; без подходящего одного из двух глаз техника заперта, но Тенсейган полностью заменяет Риннеган. Закрытие выбранного глаза завершает уже активный режим.

## 4. Rinnegan (`narutomod:rinnegan`)

- **Узел:** `eye_rinnegan` (id `narutomod:eye_rinnegan`) в ветке `RINNEGAN`, стоимость 64, требует `eye_focus` (18, требует `eye_rinn` 24). Ветка также даёт +20/+25/+30 чакры/сенина.
- **AbilityUnlocks:** требуется узел Шарингана (`sharingan_eye`) + хотя бы одна Мангэкё-техника (`tsukuyomi`/`susanoo`/`izanagi`/`izanami`); TechniqueDependencies добавляет `sharingan` как base.
- **Свиток:** `scroll_rinnegan`, base `sharingan`, знание `narutomod:rinnegan`, без пула.
- **Источники:** библиотекарь 5-го уровня — 80 изумрудов; странствующий торговец (rare) — 96 изумрудов. В End/Tier3/fishing/босс-луте явного свитка нет.
- **Runtime:** растущий upkeep `ModeResourceCurve` `0.12 / 0.004`, tau 90 с (не плоские 0.5 чакры/тик), бонус +60 чакры/+30 сенина; `NarutoConfig.rinneganEnabled`.
- **Старые персонажи:** узел сохраняется; если нет Шарингана/Мангэкё — техника заперта, хотя узел может быть куплен. Свиток проверяется при покупке узла, но `AbilityUnlocks` для самого Риннегана scroll-state явно не проверяет (в отличие от Шести Путей).

## 5. Tenseigan (`narutomod:tenseigan`)

- **Узел:** `tenseigan_eye` (id `narutomod:tenseigan_eye`) в ветке `TENSEIGAN`, стоимость 48, требует `tenseigan_base` (24).
- **AbilityUnlocks:** требуется `byakugan` (AbilityUnlocks + TechniqueDependencies).
- **Свиток:** `scroll_tenseigan`, base `byakugan`, знание `narutomod:tenseigan`, без пула.
- **Источники:** библиотекарь 5-го уровня — 80 изумрудов; странствующий торговец (rare) — 96 изумрудов; End City — вес 1/44, chance 0.6, luck 0.10 (≈1.36% за сундук без Luck). В Tier3/fishing/босс-луте явного свитка нет. Майлстоун дракона и Мангэкё не требуются.
- **Runtime:** `NarutoConfig.tenseiganEnabled`, растущий upkeep `0.28 / 0.0055`, tau 180 с, mastery floor 0.10 (~10 минут на 1200 чакры к 95 %), техники ветки требуют открытый Тенсейган (`requireOpen`).
- **Старые персонажи:** без Бьякугана техника заперта.

## 6. Dharma Eye (`narutomod:dharma_eye`)

- **Узел:** `dharma_eye` (id `narutomod:dharma_eye`) в ветке `DHARMA`, стоимость 48, требует `dharma_base` (24).
- **AbilityUnlocks:** база `chakra_charge` (TechniqueDependencies); отдельного глаза не требует.
- **Свиток:** `scroll_dharma_eye`, base null, знание `narutomod:dharma_eye`, пул: `dimension_step`, `sewing_pocket`, `sewing_lock`, `size_shift`, `dimension_banish`, `armor_collapse`, `space_drill`, `black_rod_throw`, `cube_summon`.
- **Источники:** библиотекарь 5-го уровня — 80 изумрудов; странствующий торговец (rare) — 96 изумрудов; Ancient City / ice box (Tier3) — вес 1/25, chance 0.3, luck 0.08 (1.2% за сундук без Luck). В End/fishing/босс-луте явного свитка нет.
- **Runtime:** `NarutoConfig.dharmaEyeEnabled`, растущий upkeep `0.10 / 0.004`, tau 90 с.
- **Старые персонажи:** узел сохраняется; дубликаты свитка раскрывают неизвестные техники пула, если базы выполнены.

## 7. Senrigan (`narutomod:senrigan`)

- **Узел:** `senrigan_eye` (id `narutomod:senrigan_eye`) в ветке `SENRIGAN`, стоимость 48, требует `senrigan_focus` (26, требует `senrigan_base` 24).
- **AbilityUnlocks:** `independent` (TechniqueDependencies), базы не требует.
- **Свиток:** `scroll_senrigan`, base null, знание `narutomod:senrigan`, пул: все `senrigan_*`.
- **Источники:** Tier2 — базовый `scroll_senrigan` вес 2 и девять отдельных свитков техник по весу 2 (chance 0.18). В End/Tier3/fishing/босс-луте явного свитка Сенригана нет.
- **Runtime:** `NarutoConfig.senriganEnabled`, растущий upkeep `0.08 / 0.0026`, tau 60 с.
- **Старые персонажи:** узел сохраняется.

## 8. Sharingan (`narutomod:sharingan`)

- **Узел:** `sharingan_eye` (id `narutomod:sharingan_eye`) в ветке `SHARINGAN`, стоимость 48, требует `sharingan_insight` (32, требует `sharingan_base` 24).
- **AbilityUnlocks:** прямой fallback на узел `narutomod:sharingan_eye`.
- **Свиток:** `scroll_sharingan`, base null, знание `narutomod:sharingan`, пул: `kamui`, `kamui_phasing`, `amaterasu`, `kagutsuchi`, `susanoo`, `tsukuyomi`, `izanagi`, `izanami`, `kirin`.
- **Источники:** Tier1 (1, chance 0.1), Tier2 (2, chance 0.18), Fishing (3, chance 0.02), Trial rewards (2, chance 0.5). В общем `dungeons` и Tier3 явного свитка нет.
- **Runtime:** `NarutoConfig.sharinganEnabled`, растущий upkeep `0.10 / 0.00328`, tau 60 с.
- **Связанные техники:** Аматерасу требует `fire_breath` + Шаринган; Сусаноо-Кагуцучи требует Сусаноо + Аматерасу; Изанами требует Расенсюрикен + Аматерасу; Камуи требует Шаринган; Риннеган требует Шаринган + Мангэкё.

## 9. Byakugan (`narutomod:byakugan`)

- **Узел:** `byakugan_eye` (id `narutomod:byakugan_eye`) в ветке `BYAKUGAN`, стоимость 48, требует `byakugan_base` (24).
- **AbilityUnlocks:** fallback на `narutomod:byakugan_eye` или `ability:byakugan`.
- **Свиток:** `scroll_byakugan`, base null, без пула, знание `narutomod:byakugan`.
- **Источники:** Tier1 (1, chance 0.1), Tier2 (2, chance 0.18), Fishing (3, chance 0.02), Archaeology common (2, chance 0.18), Archaeology rare (3, chance 0.2), Trial rewards (2, chance 0.5). В общем `dungeons` и Tier3 явного свитка нет.
- **Runtime:** `NarutoConfig.byakuganEnabled`, растущий upkeep `0.08 / 0.0026`, tau 60 с; на полном освоении база и рампа умножаются на 0.1.
- **Связанные техники:** Тенсейган требует Бьякуган.

## 10. Sage Mode (`narutomod:sage_mode`)

- **Узел:** `body_sage_mode` (id `narutomod:body_sage_mode`) в ветке `SAGE`, стоимость 30, требует `body_enlighten` (11 → `sage_entry` 10 → `sage_gather` 8 → `body_senjutsu` 24 → `sage_core` 10). `senjutsu_charging` (`body_senjutsu`) требует `chakra_charge`.
- **AbilityUnlocks:** требуется `senjutsu_charging` unlocked (`hasSenjutsu`); scroll-gated.
- **Свиток:** `scroll_sage_mode`, base `senjutsu_charging`, знание `narutomod:sage_mode`, пул: `curse_seal_two`, `seal_vessel`, `perfect_cloak`, `tailed_cloak`, `tailed_ball`, `divided_cloak`, `seal_break`.
- **Источники свитка:** библиотекарь 3-го уровня — 40 изумрудов; странствующий торговец (rare) — 48 изумрудов. Майлстоун Вардена — только флаг; в loot-модификаторах явного свитка нет.
- **Runtime:** `NarutoConfig.sageModeEnabled` (отключает и сбор природной энергии), требует природную энергию для открытия; ритуал Шести Путей стоит 100 сенина, или 75 при открытом Мудреце.
- **Старые персонажи:** узел сохраняется; без свитка техника заперта; пул свитка может открыть плащи/печати, если базы выполнены.

## 11. Eight Gates (`narutomod:eight_gates`)

- **Узлы:** `body_eight_gates` (стоимость 104, требует `gates_core` 25); `taijutsu_gate_peacock` (44), `taijutsu_gate_tiger` (52), `taijutsu_gate_elephant` (60) требуют `body_eight_gates`.
- **AbilityUnlocks:** `eight_gates` scroll-gated; `gate_peacock`/`gate_tiger`/`gate_elephant` scroll-gated; TechniqueDependencies требует `chakra_fist`.
- **Свитки:** `scroll_eight_gates` (base null, пул gate_peacock/tiger/elephant); `scroll_gate_peacock`/`tiger`/`elephant` (base `eight_gates`).
- **Источники:** библиотекарь 4-го уровня — 48 изумрудов; странствующий торговец (rare) — 48 изумрудов; Tier2 — вес 3/36, chance 0.18. Майлстоун Визера предмет не выдаёт; в End/fishing/босс-луте базового свитка нет.
- **Runtime:** нет конфига; upkeep по вратам (врата 8 — 400 eff. HP и т.д.).
- **Старые персонажи:** узлы сохраняются; без свитка техника заперта.

## 12. Плащи и проклятые печати (cloaks / curse seals)

### Chakra Cloak (`narutomod:chakra_cloak`)
- Узел `sage_chakra_cloak` (20, требует `sage_core`).
- Не scroll-gated; AbilityUnlocks требует `chakra_charge`.
- Свитка нет.

### Tailed Cloak (`narutomod:tailed_cloak`)
- Узел `sage_tailed_cloak` (26, требует `sage_chakra_cloak`).
- Scroll-gated; свиток `scroll_tailed_cloak`, base `chakra_cloak`, пул `tailed_ball`, `divided_cloak`.

### Perfect Cloak (`narutomod:perfect_cloak`)
- Узел `sage_perfect_cloak` (30, требует `sage_tailed_cloak`).
- Scroll-gated; свиток `scroll_perfect_cloak`, base `tailed_cloak`.
- Runtime требует сосуд целостности ≥ 40 (`MIN_INTEGRITY = 40`).

### Divided Cloak (`narutomod:divided_cloak`)
- Узел `sage_divided_cloak` (22, требует `sage_tailed_cloak`).
- Scroll-gated; свиток `scroll_divided_cloak`, base `tailed_cloak`.

### Curse Seal One (`narutomod:curse_seal_one`)
- Узел `sage_curse_seal_one` (12, требует `sage_core`).
- Не scroll-gated.

### Curse Seal Two (`narutomod:curse_seal_two`)
- Узел `sage_curse_seal_two` (17, требует `sage_curse_seal_one`).
- Scroll-gated; свиток `scroll_curse_seal_two`, base `curse_seal_one`.
- Источники свитка: Tier1 (вес 2/8, chance 0.1), Tier2 (вес 2/36, chance 0.18); также может раскрываться из `scroll_sage_mode` (пул), если база выполнена.

### Seal Vessel / Seal Break (`narutomod:seal_vessel`, `narutomod:seal_break`)
- Узлы `sage_seal_vessel` (26, требует `sage_perfect_cloak`), `sage_seal_break` (24, требует `sage_seal_vessel`).
- Scroll-gated: `scroll_seal_vessel` (base `perfect_cloak`, пул `seal_break`), `scroll_seal_break` (base `seal_vessel`).
- Источники: `scroll_seal_vessel` — End City (вес 2/44, chance 0.6); `scroll_seal_break` — Tier3 (вес 1/25, chance 0.3) и пул `scroll_seal_vessel`. Прямого дропа с Древнего стража нет.

### Tailed Ball (`narutomod:tailed_ball`)
- Узел `sage_tailed_ball` (32, требует `sage_perfect_cloak`).
- Scroll-gated; свиток `scroll_tailed_ball`, base `tailed_cloak`.
- Источники: Tier3 (вес 1/25, chance 0.3); также пулы `scroll_tailed_cloak` и `scroll_sage_mode`. В Wither/End City явного свитка нет.

**Источники плащей/печатей в целом:** узлы покупаются за очки в ветке SAGE; scroll-gated узлы дополнительно требуют свиток. `scroll_tailed_cloak` и `scroll_perfect_cloak` не имеют явного торгового/лутового источника и раскрываются только из пула `scroll_sage_mode`; `scroll_divided_cloak` дополнительно падает в End City. Конфигов для плащей нет.

## 13. Краткая сводка «можно ли обойти»

- **Нормальный прогресс:** очки → узел (с учётом prerequisites) → свиток (если scroll-gated) → базы (AbilityUnlocks/TechniqueDependencies) → включённый конфиг → runtime-условия (открытый глаз, сенин, cooldown).
- **Операторский обход:** `/naruto debug unlock all` открывает все узлы и учит все свитки; `scrolls` — только свитки; `points all` — очки; `mastery ... max` — мастерство. Требует permission 2.
- **Частичный обход свитком:** `/give` свитка не обходит `base`/`firstMissingBase`; свиток не тратится, если база не изучена.
- **Не обходится свитком/очками:** отключённый конфиг блокирует активацию; закрытый глаз блокирует техники ветки; Шесть Путей требуют открытый Риннеган или Тенсейган и 100 сенина (75 при открытом Мудреце); Совершенный плащ требует сосуд ≥ 40; Камуи-фаза требует открытый Шаринган.

## 14. Старые персонажи — итог

- Узлы/свитки/мастерство сохраняются в NBT; переустановка/обновление не стирает их.
- Новые зависимости могут сделать уже купленную технику недоступной до покупки базы (Риннеган, Тенсейган, Шесть Путей, Аматерасу и др.). Для Шести Путей действует ИЛИ: достаточно изученного и активного Риннегана или Тенсейгана; закрытие обоих глаз блокирует и вход, и продолжение режима.
- Boss-майлстоуны одноразовые: старый персонаж, убивший босса до появления аддона/до становления ниндзя, не получит флаг повторно. Если оба флага Шести Путей уже присутствуют, `tryGrantSixPaths` выдаёт знание один раз.
- Отключённый конфиг после разблокировки оставляет узлы/свитки, но блокирует активацию.
- Ранги: пустой rank у старого сохранения → `genin` при первом тике после становления ниндзя; boss milestones засчитываются, если записаны.
- Нет автоматической миграции; `seninMana` клампится к 0 без техники сбора природной энергии.
