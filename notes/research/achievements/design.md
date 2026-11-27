# Дизайн расширенной системы достижений Naruto Mod Addon

Дата: 25.11.2026. Документ — **только дизайн**. Код, ресурсы, конфиги и существующие файлы **не изменялись**.
Создаётся новый файл `notes/research/achievements/design.md`. Реализация — отдельная задача после утверждения владельцем.

Основан на:
- текущем состоянии advancement-пака `src/main/resources/data/narutoaddon/advancements/`,
- триггерах `com.sekwah.narutoaddon.triggers.*`,
- прогрессии из `notes/modes/`, `notes/mode-comparison.md`,
- балансе и гейтах из `notes/research/mode-balance/`,
- системах чакры/стамины/сенина, освоения, дерева скилов, рангов, босс-майлстоунов.

---

## 0. Цель

Сделать систему достижений, которая:
1. Отражает **реальную прогрессию** мода (становление ниндзя → базовые техники → освоение → дерево навыков → стихии → клоны → додзюцу → режимы → боссы/лут → оружие → мир/утилита → секреты), а не набор «сделай X раз».
2. Даёт **горизонтальную прогрессию** (несколько путей развития, выбор веток, синергии), а не линейный гринд.
3. Использует **one-shot milestones** (боссы, ранги, пороги освоения, прочтение свитка, покупка узла) вместо повторяемого фарма.
4. Не поощряет **токсичное поведение** (PvP-убийства, гриф, троллинг, «умри N раз») и не использует микро-критерии без смысла.
5. Остаётся **JSON-first и data-driven**: новые достижения добавляются JSON-файлами и существующими триггерами, без изменения Java-кода там, где это возможно.
6. Сохраняет совместимость со старыми мирами и существующими достижениями.

---

## 1. Принципы дизайна

### 1.1 Без микроагрессии

Под «критериями без микроагрессии» в этом документе понимается:

- **Никакого PvP-фарма.** Критерии не требуют «убей N игроков», «убей союзника», «укради предмет», «сломай чужую постройку», «оставь игрока без дропа». Допускаются только PvE-цели: враждебные мобы, боссы, манекены, тренировка.
- **Никаких негативных критериев.** Не использовать «умри N раз», «потрать всё здоровье», «получи урон от союзника». Если смерть — часть механики (Изанаги), критерий формулируется как «выжить благодаря технике», а не «умереть».
- **Никаких микро-критериев.** Первые шаги («кастуй технику впервые») допустимы только как onboarding-ветка; дальше критерии опираются на пороги (ранг, % освоения, количество различных техник, босс, коллекция), а не на «сделай 1 раз» в середине/конце игры.
- **Никакого grind-счётчика.** Не использовать «кастуй технику 1000 раз», «собери 10 000 блоков». Если нужен счётчик, он должен быть **одноразовым порогом** («открой 5 разных глаз», «используй 10 разных утилит»), а не повторяемым фармом.
- **Позитивная формулировка.** Название и описание описывают достижение/мастерство, а не наказание. Пример: «Пережить смертельный удар благодаря Изанаги», а не «Умереть и возродиться».

### 1.2 Сервер — источник правды

- Все критерии, которые зависят от состояния игрока (ранг, освоение, открытые узлы, майлстоуны боссов, активные режимы), проверяются на сервере. Клиент только отображает.
- Новые критерии, требующие серверного состояния, должны иметь серверный триггер (см. §3.2) или использовать существующие (`narutoaddon:jutsu_cast`, `narutoaddon:mastery`, `narutoaddon:ninja_rank`, `narutoaddon:scroll_found`, `narutoaddon:ninja_awakened`).
- Достижения не должны давать «бесплатный обход» гейтов: награда за достижение не открывает технику без узла/свитка/базы (см. `AbilityUnlocks`, `TechniqueDependencies`).

### 1.3 JSON-first, data-driven

- Достижения — обычные JSON-файлы в `data/narutoaddon/advancements/`. Это позволяет редактировать их без перекомпиляции, как рекомендует Forge/Minecraft (JSON advancements).
- Логика остаётся в Java только там, где нужен новый триггер или новая награда (очки скилов, чакра, косметика). Всё остальное — данные.
- Ссылки: [Forge docs: Advancements](https://docs.minecraftforge.net/en/latest/resources/server/advancements), [Minecraft Wiki: Advancement definition](https://minecraft.wiki/w/Advancement_definition), [skylinerw/guides: advancements](https://github.com/skylinerw/guides/blob/master/java/advancements.md).

### 1.4 Горизонтальная прогрессия

Вдохновение: SevTech Ages, Enigmatica 2 Expert, ProgressiveStages, Ninshu — прогрессия через «открытия/этапы», а не через одну линейную лестницу. В нашем моде это означает:

- Несколько **параллельных веток** (стихии, клоны, додзюцу, режимы, оружие, мир/утилита), которые можно развивать в любом порядке после становления ниндзя.
- **Перекрёстные требования** (AND/OR) между ветками: например, «открыть Риннеган» требует и Шаринган, и Мангэкё-технику; «Шесть Путей» требуют **(Риннеган ИЛИ Тенсейган) + узел + свиток**.
- **Нет единого «финального» достижения**, которое требует всё. Вместо этого — несколько независимых вершин (Совершенный плащ, Шесть Путей, 8 Врат, все 6 глаз, коллекция великих мечей), каждая со своей наградой.

### 1.5 One-shot milestones вместо grind

- Предпочтительные критерии: убийство босса (одноразовый майлстоун), повышение ранга, порог освоения, прочтение свитка, покупка узла, открытие режима/глаза, коллекция предметов.
- Избегать критериев, которые можно «накрутить» повторяемым действием ради награды. Если критерий повторяемый по природе (каст техники), он должен быть **первым разом** или **порогом освоения**, а не счётчиком.
- Босс-майлстоуны (`claimedBossMilestones`) уже одноразовые и привязаны к персонажу — использовать их как основу для late-game достижений.

---

## 2. Архитектура advancement-пака

### 2.1 Табы (корневые достижения)

Каждая ветка — отдельный **root**-advancement (без `parent`), который создаёт свою вкладку. Root появляется после становления ниндзя (критерий `narutoaddon:ninja_awakened`), кроме ветки секретов (появляется после первого секрета).

| Вкладка | Root id | Критерий root | Тема |
|---|---|---|---|
| Становление ниндзя | `narutoaddon:ninja/root` | `narutoaddon:ninja_awakened` | путь ниндзя, ранги, база |
| Базовые техники | `narutoaddon:basic/root` | `narutoaddon:ninja_awakened` | утилиты, Расенган |
| Освоение | `narutoaddon:mastery/root` | `narutoaddon:mastery` level≥25 (любая техника) | кривая мастерства |
| Дерево навыков | `narutoaddon:skills/root` | `narutoaddon:skill_unlocked` any | узлы и ветки |
| Стихии | `narutoaddon:elements/root` | `narutoaddon:jutsu_cast` ability any elemental | стихийные техники |
| Клоны | `narutoaddon:clones/root` | `narutoaddon:jutsu_cast` ability `narutoaddon:shadow_clone` | теневые клоны |
| Додзюцу | `narutoaddon:dojutsu/root` | `narutoaddon:dojutsu_opened` any | 6 глаз |
| Режимы | `narutoaddon:modes/root` | `narutoaddon:mode_activated` any | Врата, печати, плащи, хвостатые, Мудрец, Шесть Путей |
| Боссы и лут | `narutoaddon:bosses/root` | `minecraft:player_killed_entity` (босс) или `narutoaddon:boss_milestone` | боссы, майлстоуны, коллекции |
| Оружие | `narutoaddon:weapons/root` | `minecraft:inventory_changed` (оружие) | клинки и инструменты |
| Мир и утилита | `narutoaddon:world/root` | `narutoaddon:jutsu_cast` ability any utility | измерения, утилиты, структуры |
| Секреты | `narutoaddon:secrets/root` | `narutoaddon:secret_discovered` any | скрытые достижения |

### 2.2 Parent-ветвление

- Внутри вкладки — **дерево** parent→child. Один parent может иметь несколько children (ветвление).
- Глубина не больше 4–5, чтобы дерево не превращалось в длинную линию.
- «Перекрёстные» достижения могут ссылаться на parent из другой ветки через `parent` (Minecraft позволяет), но тогда они визуально в чужой вкладке. Лучше держать parent внутри своей вкладки, а межветковые связи выражать через `requirements`.
- Пример ветвления: `ninja/root` → `ninja/first_jutsu` → {`ninja/first_clone`, `ninja/first_scroll`, `ninja/first_rasengan`}.

### 2.3 `requirements` для AND/OR

Minecraft advancement `requirements` — массив групп: внешний массив трактуется как **AND** (все группы
должны быть выполнены), внутренний массив — как **OR** (достаточно любого критерия в группе). То есть
`[[a,b],[c]]` означает **(a OR b) AND c**. Используем это для:

- **AND**: «освоить Шаринган и прочитать свиток Камуи» → `requirements: [["master_sharingan"],["read_kamui_scroll"]]`.
- **OR**: «победить Визера или Древнего стража» → `requirements: [["kill_wither","kill_elder_guardian"]]`.
- **Сложные гейты**: «Риннеган: (Шаринган unlocked) AND (хотя бы одна Мангэкё-техника)» → `requirements: [["sharingan_unlocked"],["mangekyo_unlocked"]]`.

Это позволяет выражать реальные зависимости мода без новых триггеров.

### 2.4 `hidden: true` и скрытые ветки

- `hidden: true` скрывает достижение (и его ветку) до момента получения. Используем для:
  - секретных достижений (§5),
  - late-game вершин (Шесть Путей, 8 Врат, все 6 глаз) — чтобы не спойлерить прогрессию,
  - достижений, раскрывающих механики (Изанаги, Изанами, Котоамацуками).
- Скрытые достижения не анонсируются в чат (`announce_to_chat: false`), чтобы не спойлерить другим игрокам. Toast показывается владельцу (`show_toast: true`).

### 2.5 Display-less узлы для телеметрии/внутренних состояний

Advancement без блока `display` (только `criteria` + `parent`/`requirements`) не показывается в UI, но:
- отслеживается сервером,
- может быть parent для других достижений,
- может давать rewards (function/loot),
- может использоваться как «внутренний флаг» (например, «игрок вошёл в измерение Камуи впервые»).

Используем для:
- внутренних счётчиков («прочитано 5 разных свитков»),
- одноразовых флагов («первый раз открыл глаз»),
- промежуточных состояний («собрано 3 из 7 великих мечей»),
- телеметрии для отладки (без спама в UI).

### 2.6 Рамки и toast/chat

| Рамка (`frame`) | Когда использовать | `show_toast` | `announce_to_chat` |
|---|---|---|---|
| `task` | onboarding, первые шаги, утилиты | true | false |
| `goal` | значимые вехи (ранг, порог освоения, коллекция) | true | true |
| `challenge` | late-game вершины, секреты, сложные задачи | true | false (для секретов) / true (для открытых) |

- `announce_to_chat: true` только для `goal`/`challenge`, которые не спойлерят механику и которых игрок хочет показать.
- Секретные — `announce_to_chat: false`.

### 2.7 Награды

Поддерживаемые типы (Minecraft/Forge advancements):
- `experience` — опыт (число). Конвертируется игроком в очки скилов через существующий обмен (10 XP = 1 очко), поэтому XP-награды косвенно дают очки.
- `recipes` — разблокировка рецептов (как сейчас в `chunin`, `jonin`, `s_rank`, `first_scroll`).
- `loot` — выдача предметов через loot table (новые предметы, косметика, свитки, батареи чакры).
- `function` — запуск функции (для очков скилов, чакры/стамины, косметических флагов, если нужен прямой эффект).

Рекомендация по наградам:
- **Не выдавать одинаковую награду каждому узлу.** Чередовать: XP → рецепт → предмет → косметика → очки скилов → ничего (для секретов/онбординга).
- **Ранние** достижения: XP (10–25) + иногда рецепт.
- **Средние**: XP (50–100) + очки скилов (2–5) + предмет/рецепт.
- **Late-game**: XP (250–500) + очки скилов (10–25) + косметика/редкий предмет.
- **Секретные**: косметика/титул + умеренный XP, без skill points (чтобы не стимулировать поиск спойлеров).

### 2.8 Защита от фарма (общие правила)

- Advancement срабатывает **один раз** на игрока (ванильное поведение). Это базовая защита.
- Критерии строятся на **одноразовых** событиях (босс-майлстоун, ранг, порог освоения, прочтение свитка, покупка узла, открытие глаза/режима) или на **коллекциях** («все 6 глаз», «все 7 великих мечей»).
- Повторяемые по природе события (каст техники) используются только как «впервые» или «порог освоения X%», не как счётчик.
- Босс-достижения привязаны к майлстоунам (`claimedBossMilestones`), а не к факту убийства, чтобы нельзя было фармить одного босса ради награды (хотя advancement и так один раз, майлстоун дополнительно гарантирует «первый раз»).
- Награды не должны быть **слишком ценными** для ранней игры, чтобы не стимулировать создание новых миров ради фарма достижений (ограничить skill points в ранних ветках, выдавать предметы через рецепты, а не готовые сильные предметы).

---

## 3. Триггеры

### 3.1 Существующие (используем как есть)

| Триггер id | Файл | Назначение |
|---|---|---|
| `narutoaddon:jutsu_cast` | `JutsuCastTrigger` | каст техники (с `ability` или без) |
| `narutoaddon:scroll_found` | `ScrollFoundTrigger` | прочтение свитка (с `scroll` или без) |
| `narutoaddon:mastery` | `MasteryTrigger` | порог освоения (`level`, `ability`) |
| `narutoaddon:ninja_awakened` | `NinjaAwakenedTrigger` | становление ниндзя |
| `narutoaddon:ninja_rank` | `NinjaRankTrigger` | повышение ранга (`rank`) |

### 3.2 Новые триггеры (предлагаемые)

Для веток, которые нельзя выразить существующими триггерами, предлагается добавить (в отдельной задаче реализации):

| Триггер id | Параметры | Назначение |
|---|---|---|
| `narutoaddon:skill_unlocked` | `node` (id узла, опционально) | покупка узла дерева скилов |
| `narutoaddon:dojutsu_opened` | `eye` (id глаза, опционально) | открытие додзюцу |
| `narutoaddon:mode_activated` | `mode` (id режима, опционально) | активация режима/стойки |
| `narutoaddon:boss_milestone` | `milestone` (id майлстоуна, опционально) | получение босс-майлстоуна |
| `narutoaddon:secret_discovered` | `secret` (id секрета, опционально) | открытие секрета |
| `narutoaddon:clone_event` | `event` (summoned/recalled/worker_completed/sparring) | события клонов |
| `narutoaddon:utility_used` | `utility` (id утилиты, опционально) | использование утилиты (широкая копка, жила руды и т.п.) |
| `narutoaddon:world_entered` | `dimension` (id измерения) | вход в измерение (Камуи) |
| `narutoaddon:stat_reached` | `stat` (chakra/stamina/senin/max_chakra), `value` | достижение порога статов |

Часть критериев можно выразить через ванильные триггеры (`minecraft:inventory_changed`, `minecraft:recipe_unlocked`, `minecraft:player_killed_entity`, `minecraft:location`) без нового кода. Новые триггеры нужны только для мод-специфичных состояний.

---

## 4. Ветки и цепочки

Ниже: предлагаемые достижения. Формат: `id` — родитель → критерий → рамка → награда (кратко). Скрытые помечены 🔒.

### 4.1 Становление ниндзя (`ninja`)

- `ninja/root` — (root) — каст `narutoaddon:ninja_awakened` — task — 25 XP + 5 очков скилов.
- `ninja/first_jutsu` — `ninja/root` — каст любой техники — task — 10 XP.
- `ninja/first_clone` — `ninja/first_jutsu` — каст `shadow_clone` — task — 10 XP + рецепт `chakra_seal`.
- `ninja/first_scroll` — `ninja/root` — прочтение любого свитка — task — рецепт `chakra_crystal`.
- `ninja/first_chakra_charge` — `ninja/first_jutsu` — каст `chakra_charge` — task — 10 XP.
- `ninja/first_substitution` — `ninja/first_jutsu` — каст `substitution` — task — 10 XP.
- `ninja/first_rasengan` — `ninja/first_jutsu` — каст `rasengan` — goal — 50 XP + 2 очка.
- `ninja/first_rasenshuriken` — `ninja/first_rasengan` — каст `rasenshuriken` — challenge — 100 XP + 5 очков + рецепт.
- `ninja/chunin` — `ninja/root` — ранг `chunin` — goal — 50 XP + рецепт `chakra_battery`.
- `ninja/jonin` — `ninja/chunin` — ранг `jonin` — goal — 100 XP + рецепты `samehada`, `katana`.
- `ninja/s_rank` — `ninja/jonin` — ранг `s_rank` — challenge — 250 XP + рецепт `kubikiribocho`.
- `ninja/survive_lethal` 🔒 — `ninja/s_rank` — выжить благодаря Изанаги/Шесть Путей totem/Сенриган судьба — challenge — 250 XP + косметика.
- `ninja/max_chakra_100` — `ninja/root` — стат `chakra` ≥ 100 — task — 10 XP.
- `ninja/max_stamina_100` — `ninja/root` — стат `stamina` ≥ 100 — task — 10 XP.

### 4.2 Базовые техники (`basic`)

Root: `basic/root` — каст любой базовой техники — task — 10 XP.

- `basic/leap` — `basic/root` — каст `leap` — task — 5 XP.
- `basic/chakra_dash` — `basic/root` — каст `chakra_dash` — task — 5 XP.
- `basic/water_walk` — `basic/root` — каст `water_walk` — task — 5 XP.
- `basic/henge` — `basic/root` — каст `henge` — task — 5 XP.
- `basic/chakra_fist` — `basic/root` — каст `chakra_fist` — task — 10 XP.
- `basic/storage_chest` — `basic/root` — каст `storage_chest` — task — 10 XP.
- `basic/chakra_sensing` — `basic/root` — каст `chakra_sensing` — task — 10 XP.
- `basic/ore_sense` — `basic/root` — каст `ore_sense` — task — 10 XP.
- `basic/clone_recall` — `basic/root` — каст `clone_recall` — task — 10 XP.
- `basic/kai` — `basic/root` — каст `kai` — task — 10 XP.
- `basic/all_basic` — `basic/root` — каст ≥ 10 разных базовых техник — goal — 50 XP + 2 очка.
- `basic/rasengan_mastery_50` — `ninja/first_rasengan` — освоение `rasengan` ≥ 50% — goal — 50 XP + 5 очков.

### 4.3 Освоение (`mastery`)

Root: `mastery/root` — освоение любой техники ≥ 25% — task — 10 XP.

- `mastery/first_25` — `mastery/root` — освоение любой техники ≥ 25% — task — 25 XP (существующий `mastery_25`).
- `mastery/first_50` — `mastery/first_25` — освоение любой техники ≥ 50% — goal — 50 XP + 2 очка.
- `mastery/first_80` — `mastery/first_50` — освоение любой техники ≥ 80% — challenge — 100 XP + 5 очков (существующий `mastery_80`).
- `mastery/first_95` — `mastery/first_80` — освоение любой техники ≥ 95% — challenge — 250 XP + 10 очков.
- `mastery/all_core_50` — `mastery/root` — ≥ 5 разных техник ≥ 50% — goal — 50 XP + 5 очков.
- `mastery/ten_jutsu_80` — `mastery/all_core_50` — ≥ 10 разных техник ≥ 80% — challenge — 250 XP + 15 очков.
- `mastery/meditation` — `mastery/root` — каст `chakra_meditation` — task — 10 XP.
- `mastery/first_mastery_credit` — `mastery/root` — получить mastery-кредит через канал (например, удержание техники) — task — 10 XP.

### 4.4 Дерево навыков (`skills`)

Root: `skills/root` — покупка любого узла — task — 10 XP.

- `skills/first_node` — `skills/root` — `skill_unlocked` any — task — 5 XP.
- `skills/first_branch` — `skills/first_node` — узлы в 2 разных ветках — task — 10 XP.
- `skills/branch_center` — `skills/first_node` — покупка центрального узла ветки — task — 10 XP.
- `skills/first_scroll_gated` — `skills/first_node` — покупка scroll-gated узла — goal — 25 XP + 2 очка.
- `skills/all_branches` — `skills/first_branch` — хотя бы один узел в каждой ветке — goal — 50 XP + 5 очков.
- `skills/half_tree` — `skills/all_branches` — ≥ 50 узлов — goal — 100 XP + 10 очков.
- `skills/full_branch` — `skills/half_tree` — завершить одну ветку полностью — challenge — 250 XP + 25 очков + косметический титул.
- `skills/bank_100` — `skills/root` — накопить 100 очков скилов — task — 10 XP.
- `skills/spend_500` 🔒 — `skills/half_tree` — потратить ≥ 500 очков суммарно — goal — 50 XP.

### 4.5 Стихии (`elements`)

Root: `elements/root` — каст любой стихийной техники — task — 10 XP.

- `elements/fire_first` — `elements/root` — каст `fireball`/`fire_breath` — task — 10 XP.
- `elements/water_first` — `elements/root` — каст `water_bullet`/`water_breath`/`water_hand` — task — 10 XP.
- `elements/wind_first` — `elements/root` — каст `wind_breath`/`vacuum_blade` — task — 10 XP.
- `elements/earth_first` — `elements/root` — каст `earth_wall` — task — 10 XP.
- `elements/lightning_first` — `elements/root` — каст `kirin`/`lightning_mode` — task — 10 XP.
- `elements/wood_first` — `elements/root` — каст `wood_breath` — task — 10 XP.
- `elements/all_five` — `elements/root` — каст ≥ 5 базовых стихий — goal — 50 XP + 5 очков.
- `elements/elemental_edge` — `elements/root` — активировать `elemental_edge` — task — 10 XP.
- `elements/kirin` — `elements/lightning_first` — каст `kirin` — goal — 50 XP.
- `elements/amaterasu` — `elements/fire_first` — каст `amaterasu` (требует Шаринган + огненное дыхание) — challenge — 100 XP + 5 очков.
- `elements/kagutsuchi` — `elements/amaterasu` — каст `kagutsuchi` — challenge — 100 XP.
- `elements/mastery_three` — `elements/all_five` — ≥ 3 техники одной стихии ≥ 50% освоения — goal — 50 XP + 5 очков.

### 4.6 Клоны (`clones`)

Root: `clones/root` — каст `shadow_clone` — task — 10 XP (существующий `first_clone`).

- `clones/multi` — `clones/root` — каст `multi_shadow_clone` — task — 25 XP.
- `clones/chibi` — `clones/root` — каст `chibi_shadow_clone` — task — 10 XP.
- `clones/ten_alive` — `clones/root` — ≥ 10 клонов одновременно — goal — 50 XP.
- `clones/worker_shift` — `clones/root` — клон завершил рабочую смену — goal — 50 XP + рецепт.
- `clones/sparring` — `clones/root` — активировать `clone_sparring` — task — 25 XP.
- `clones/sacrifice` — `clones/root` — активировать `clone_sacrifice` — task — 25 XP.
- `clones/recall_all` — `clones/root` — отозвать всех клонов — task — 10 XP.
- `clones/clone_loot` — `clones/root` — клон подобрал предмет — task — 10 XP.
- `clones/gates_clone` 🔒 — `clones/ten_alive` — клон с 8 Вратами — challenge — 100 XP + косметика.

### 4.7 Додзюцу (`dojutsu`) — 6 глаз

Root: `dojutsu/root` — открыть любой глаз — task — 10 XP.

- `dojutsu/sharingan` — `dojutsu/root` — открыть `sharingan` — goal — 25 XP + 2 очка.
- `dojutsu/byakugan` — `dojutsu/root` — открыть `byakugan` — goal — 25 XP + 2 очка.
- `dojutsu/rinnegan` — `dojutsu/sharingan` — открыть `rinnegan` (требует Шаринган + Мангэкё) — challenge — 100 XP + 10 очков.
- `dojutsu/senrigan` — `dojutsu/root` — открыть `senrigan` — goal — 50 XP + 5 очков.
- `dojutsu/dharma` — `dojutsu/root` — открыть `dharma_eye` — goal — 50 XP + 5 очков.
- `dojutsu/tenseigan` — `dojutsu/byakugan` — открыть `tenseigan` (требует Бьякуган) — challenge — 100 XP + 10 очков.
- `dojutsu/all_six` 🔒 — `dojutsu/root` — открыть все 6 глаз (по очереди) — challenge — 500 XP + 25 очков + косметика.
- `dojutsu/mangekyo` — `dojutsu/sharingan` — разблокировать Мангэкё-технику (Аматерасу/Цукуёми/Сусаноо/Камуи/Изанаги/Изанами) — goal — 100 XP + 5 очков.
- `dojutsu/kamui_step` — `dojutsu/mangekyo` — каст `kamui` — goal — 50 XP.
- `dojutsu/kamui_phasing` — `dojutsu/mangekyo` — активировать `kamui_phasing` — goal — 50 XP.
- `dojutsu/tsukuyomi` — `dojutsu/mangekyo` — каст `tsukuyomi` — goal — 50 XP.
- `dojutsu/susanoo` — `dojutsu/mangekyo` — активировать `susanoo` — goal — 50 XP.
- `dojutsu/amaterasu` — `dojutsu/mangekyo` — каст `amaterasu` — goal — 50 XP.
- `dojutsu/chibaku` — `dojutsu/rinnegan` — каст `chibaku_tensei` — challenge — 100 XP.
- `dojutsu/tenketsu_seal` — `dojutsu/byakugan` — запечатать тенкецу (Мягкий кулак) — goal — 50 XP.
- `dojutsu/rotation_reflect` — `dojutsu/byakugan` — отразить снаряд `rotation` — task — 25 XP.
- `dojutsu/izanagi_survive` 🔒 — `dojutsu/mangekyo` — выжить благодаря Изанаги — challenge — 250 XP + косметика.

### 4.8 Режимы (`modes`)

Root: `modes/root` — активировать любой режим — task — 10 XP.

Врата:
- `modes/gates_first` — `modes/root` — открыть 1 врата — task — 10 XP.
- `modes/gates_3` — `modes/gates_first` — открыть ≥ 3 врат — task — 25 XP.
- `modes/gates_5` — `modes/gates_3` — открыть ≥ 5 врат — goal — 50 XP.
- `modes/gates_8` 🔒 — `modes/gates_5` — открыть 8 врат — challenge — 250 XP + косметика.
- `modes/gate_tiger` — `modes/gates_3` — каст `gate_tiger` — goal — 50 XP.
- `modes/gate_elephant` — `modes/gates_5` — каст `gate_elephant` — challenge — 100 XP.

Печати:
- `modes/curse_seal_one` — `modes/root` — активировать `curse_seal_one` — task — 25 XP.
- `modes/curse_seal_two` — `modes/curse_seal_one` — активировать `curse_seal_two` — goal — 50 XP.

Молния:
- `modes/lightning_mode` — `modes/root` — активировать `lightning_mode` — task — 25 XP.

Плащи:
- `modes/chakra_cloak` — `modes/root` — активировать `chakra_cloak` — task — 10 XP.
- `modes/tailed_cloak` — `modes/chakra_cloak` — активировать `tailed_cloak` — goal — 50 XP.
- `modes/divided_cloak` — `modes/tailed_cloak` — активировать `divided_cloak` — goal — 25 XP.
- `modes/perfect_cloak` — `modes/tailed_cloak` — активировать `perfect_cloak` — challenge — 100 XP + 5 очков.

Хвостатые/сосуд:
- `modes/seal_vessel` — `modes/perfect_cloak` — каст `seal_vessel` — goal — 50 XP.
- `modes/seal_break` — `modes/seal_vessel` — каст `seal_break` — goal — 50 XP.
- `modes/tailed_ball` — `modes/tailed_cloak` — каст `tailed_ball` — goal — 50 XP.

Мудрец:
- `modes/sage_mode` — `modes/root` — активировать `sage_mode` — goal — 50 XP + 5 очков.

Шесть Путей:
- `modes/six_paths` 🔒 — `modes/sage_mode` AND (`dojutsu/rinnegan` OR `dojutsu/tenseigan`) — активировать `six_paths_mode` — challenge — 250 XP + 15 очков.
- `modes/gudodama_form` — `modes/six_paths` — активировать `gudodama_form` — challenge — 100 XP.

Прочие:
- `modes/susanoo_kagutsuchi` — `dojutsu/mangekyo` — активировать `susanoo_kagutsuchi` — challenge — 100 XP.
- `modes/kamui_phasing` — `dojutsu/mangekyo` — активировать `kamui_phasing` — goal — 50 XP.
- `modes/outer_armor` — `modes/root` — активировать `outer_armor` — task — 25 XP.
- `modes/otsutsuki_will` — `dojutsu/tenseigan` — активировать `otsutsuki_will` — goal — 50 XP.
- `modes/all_major` — `modes/root` — активировать ≥ 5 разных major-режимов — goal — 100 XP + 10 очков.
- `modes/sage_plus_cloak` — `modes/sage_mode` — Мудрец и плащ чакры активны одновременно — task — 25 XP.

### 4.9 Боссы и лут (`bosses`)

Root: `bosses/root` — победить любого босса — task — 10 XP.

- `bosses/wither` — `bosses/root` — победить Wither — goal — 100 XP + 2 очка.
- `bosses/elder_guardian` — `bosses/root` — победить Древнего стража — goal — 100 XP + 2 очка.
- `bosses/warden` — `bosses/root` — победить Вардена — challenge — 250 XP + 10 очков.
- `bosses/ender_dragon` — `bosses/root` — победить Эндер-дракона — challenge — 250 XP + 10 очков.
- `bosses/six_paths_dragon` — `bosses/ender_dragon` — получить майлстоун `six_paths_dragon` — goal — 100 XP + 5 очков.
- `bosses/warden_six_paths` — `bosses/warden` — получить майлстоун `warden_six_paths` — goal — 100 XP + 5 очков.
- `bosses/trial_chamber` — `bosses/root` — завершить Trial Chamber — goal — 50 XP.
- `bosses/ancient_city` — `bosses/root` — найти Ancient City — task — 25 XP.
- `bosses/end_city` — `bosses/root` — найти End City — task — 25 XP.
- `bosses/great_sword_drop` — `bosses/warden` — получить великий меч с Вардена — goal — 50 XP.
- `bosses/all_great_swords` 🔒 — `bosses/great_sword_drop` — собрать все 7 великих мечей — challenge — 500 XP + 25 очков + косметика.
- `bosses/toneri_scarf` — `bosses/root` — получить `toneri_scarf` — goal — 100 XP.
- `bosses/legendary_scroll` — `bosses/root` — найти свиток в луте (первый раз) — task — 10 XP.

### 4.10 Оружие (`weapons`)

Root: `weapons/root` — получить любое ниндзя-оружие — task — 10 XP.

- `weapons/kunai` — `weapons/root` — получить kunai — task — 5 XP.
- `weapons/shuriken` — `weapons/root` — получить shuriken — task — 5 XP.
- `weapons/senbon` — `weapons/root` — получить senbon — task — 5 XP.
- `weapons/katana` — `weapons/root` — получить katana — task — 10 XP.
- `weapons/minato_kunai` — `weapons/root` — получить minato_kunai — goal — 25 XP.
- `weapons/great_sword` — `weapons/root` — получить любой великий меч — goal — 50 XP + 2 очка.
- `weapons/samehada` — `weapons/great_sword` — получить samehada — goal — 50 XP.
- `weapons/nuibari` — `weapons/great_sword` — получить nuibari — goal — 50 XP.
- `weapons/kiba` — `weapons/great_sword` — получить kiba — goal — 50 XP.
- `weapons/kubikiribocho` — `weapons/great_sword` — получить kubikiribocho — goal — 50 XP.
- `weapons/hidan_scythe` — `weapons/root` — получить hidan_scythe — goal — 50 XP.
- `weapons/bone_blade` — `weapons/root` — получить bone_blade — task — 10 XP.
- `weapons/bone_multitool` — `weapons/root` — получить bone_multitool — task — 10 XP.
- `weapons/halo_shuriken` — `weapons/root` — получить halo_hurricane_shuriken — goal — 50 XP.
- `weapons/technique_sword` — `weapons/root` — получить hiramekarei или shibuki — goal — 50 XP.
- `weapons/all_great_swords` 🔒 — `weapons/great_sword` — собрать все 7 великих мечей — challenge — 500 XP + 25 очков + косметика.

### 4.11 Мир и утилита (`world`)

Root: `world/root` — использовать первую утилиту — task — 10 XP.

- `world/chakra_compass` — `world/root` — скрафтить chakra_compass — task — 25 XP.
- `world/supply_chest` — `world/root` — открыть supply chest — task — 10 XP.
- `world/kamui_dimension` — `world/root` — войти в измерение Камуи — goal — 50 XP.
- `world/dimension_step` — `world/root` — каст `dimension_step` — task — 25 XP.
- `world/sewing_pocket` — `world/root` — каст `sewing_pocket` — task — 25 XP.
- `world/wide_dig` — `world/root` — использовать `wide_dig` — task — 10 XP.
- `world/ore_vein` — `world/root` — использовать `ore_vein_mining` — task — 10 XP.
- `world/water_walk` — `world/root` — использовать `water_walk` — task — 10 XP.
- `world/chakra_adhesion` — `world/root` — использовать `chakra_adhesion` — task — 10 XP.
- `world/body_adaptation` — `world/root` — использовать `body_adaptation` — task — 10 XP.
- `world/size_shift` — `world/root` — использовать `size_shift` — task — 25 XP.
- `world/telekinesis_loot` — `world/root` — использовать `telekinesis_loot` — task — 25 XP.
- `world/senrigan_pulse` — `world/root` — использовать `senrigan_pulse` — task — 25 XP.
- `world/freecam` — `world/root` — использовать `senrigan_freecam` — task — 25 XP.
- `world/world_dominion` — `world/root` — использовать `senrigan_world` — goal — 50 XP.
- `world/treasure_map` — `world/root` — использовать treasure_map — task — 10 XP.
- `world/all_utility` — `world/root` — использовать ≥ 10 разных утилит — goal — 50 XP + 5 очков.

### 4.12 Секретные (`secrets`) 🔒

Root: `secrets/root` — открыть первый секрет — скрытый root — task — 10 XP.

- `secrets/izanagi_survive` — `secrets/root` — выжить благодаря Изанаги — challenge — 100 XP + косметика.
- `secrets/izanami_escape` — `secrets/root` — выйти из петли Изанами — challenge — 100 XP + косметика.
- `secrets/kotoamatsukami` — `secrets/root` — каст `kotoamatsukami` — challenge — 100 XP + косметика.
- `secrets/tsukuyomi_survive` — `secrets/root` — пережить Цукуёми — goal — 50 XP.
- `secrets/freecam_body_mode` — `secrets/root` — Freecam при активном body-режиме (если разрешено) — goal — 50 XP.
- `secrets/clone_gates_8` — `secrets/root` — клон с 8 Вратами — challenge — 100 XP + косметика.
- `secrets/perfect_no_clone_loss` — `secrets/root` — Совершенный плащ без потери клонов — challenge — 100 XP + косметика.
- `secrets/six_paths_totem` — `secrets/root` — спасти жизнь через totem Шести Путей — challenge — 100 XP + косметика.
- `secrets/senrigan_fate_cancel` — `secrets/root` — отменить судьбу Сенригана — challenge — 100 XP + косметика.
- `secrets/dharma_size_5` 🔒 — `secrets/root` — достичь размера 5 через Size Shift — goal — 50 XP.
- `secrets/all_secrets` — `secrets/root` — открыть ≥ 5 секретов — challenge — 500 XP + титул.

---

## 5. Скрытые достижения (сводка)

Скрытые (🔒) — те, которые раскрывают механики или являются вершинами:

- `ninja/survive_lethal`
- `skills/spend_500`
- `clones/gates_clone`
- `dojutsu/all_six`, `dojutsu/izanagi_survive`
- `modes/gates_8`, `modes/six_paths`
- `bosses/all_great_swords`
- `weapons/all_great_swords`
- все `secrets/*`

Рекомендация: `hidden: true`, `announce_to_chat: false`, `show_toast: true`.

---

## 6. Награды и баланс

### 6.1 Таблица наград по рамкам

| Рамка | XP (опыт) | Очки скилов | Предметы/рецепты | Косметика |
|---|---:|---:|---|---|
| task (ранняя) | 5–25 | 0–1 | редко рецепт | нет |
| task (средняя) | 10–25 | 0–2 | рецепт/предмет | нет |
| goal | 50–100 | 2–10 | предмет/рецепт | иногда |
| challenge | 250–500 | 10–25 | редкий предмет | да (титул/частица/плащ) |
| secret | 50–100 | 0 | нет | да |

### 6.2 Примерный суммарный бюджет наград

При ~120 достижениях:
- XP суммарно: ~6 000–8 000 (эквивалентно 600–800 очков скилов при обмене, но большая часть — XP, а не прямые очки).
- Прямые очки скилов: ~250–350 (через `function` или loot). Это ~5–7% от полной стоимости дерева (≈ 5 000 очков), что не ломает экономику.
- Предметы: рецепты и умеренные предметы (батареи чакры, кристаллы, свитки-практики). Без выдачи готовых топ-предметов (великие мечи, топ-броня) — только через прогрессию/боссов.
- Косметика: титулы в чате, частицы, варианты повязок — только для challenge/secret.

### 6.3 Вариация наград

Чтобы не выдавать одинаковую награду каждому узлу:
- чередовать XP → рецепт → предмет → очки → косметика → «без награды» (для onboarding-шагов).
- Высокие ветки (додзюцу, режимы, боссы) дают больше очков скилов и косметики.
- Секреты дают косметику, а не силу.

---

## 7. Защита от фарма (детально)

1. **One-shot по игроку.** Ванильные достижения не повторяются. Это базовая защита.
2. **Майлстоуны боссов.** Босс-достижения привязаны к `claimedBossMilestones` (одноразовые, персонаж-привязанные), а не к факту убийства. Повторное убийство босса не даст награду повторно (advancement уже earned; майлстоун уже записан).
3. **Пороги освоения.** `mastery`-достижения срабатывают при достижении % и не откатываются при падении освоения (advancement остаётся earned). Это предотвращает «фарм до порога → смерть → фарм снова».
4. **Ранги.** Ранговые достижения одноразовые; ранг не понижается.
5. **Свитки.** `scroll_found` срабатывает при прочтении; повторное прочтение того же свитка не даёт повторной награды (advancement earned). Для «прочитать N разных свитков» использовать display-less счётчик с порогом.
6. **Узлы дерева.** `skill_unlocked` срабатывает при покупке; повторная покупка невозможна.
7. **Режимы/глаза.** Открытие режима/глаза — одноразовое состояние; достижение срабатывает один раз.
8. **Коллекции.** «Все 6 глаз», «все 7 мечей» — пороговые; достигаются один раз.
9. **Нет счётчиков-фарма.** Не использовать «кастуй N раз», «собери N блоков». Если нужен счётчик, он должен быть одноразовым порогом («используй 10 разных утилит»), а не повторяемым.
10. **Ограничение ценности ранних наград.** Ранние достижения дают XP/рецепты, а не готовые сильные предметы, чтобы не стимулировать создание новых миров ради фарма.
11. **Серверная проверка.** Все состояния (ранг, освоение, майлстоуны, узлы) проверяются на сервере; клиент не может «нарисовать» достижение.

---

## 8. Миграция и совместимость

- Существующие достижения (`ninja/root`, `first_jutsu`, `first_clone`, `first_scroll`, `fireball`, `earth_wall`, `kirin`, `mastery_25`, `mastery_80`, `chunin`, `jonin`, `s_rank`, рецепты) **остаются** и не переименовываются.
- Новые достижения добавляются **новыми id**; старые игроки получат их при выполнении условий (например, уже открытый глаз → при следующем открытии/тике? Нужен серверный триггер при загрузке или при следующем событии). Рекомендация: при загрузке `NinjaData`/первом тике сервер может вызывать триггеры для уже выполненных состояний (idempotent), чтобы старые игроки получили новые достижения без повторного действия.
- Новые триггеры должны быть зарегистрированы до чтения datapack'ов (как текущие в `NarutoTriggers.register()`).
- Скрытые достижения для старых игроков могут «выпасть» задним числом при первом входе — это ожидаемо.
- Миграция не должна ломать старые сохранения: отсутствие новых триггеров в старых данных не приводит к ошибкам (advancement просто не засчитывается до события).

---

## 9. Примеры JSON-паттернов

### 9.1 Простая задача (task) с родителем

```json
{
  "parent": "narutoaddon:ninja/first_jutsu",
  "display": {
    "icon": { "item": "narutoaddon:chakra_seal" },
    "title": { "translate": "advancements.narutoaddon.ninja.first_clone.title" },
    "description": { "translate": "advancements.narutoaddon.ninja.first_clone.description" },
    "frame": "task",
    "show_toast": true,
    "announce_to_chat": false,
    "hidden": false
  },
  "criteria": {
    "cast": {
      "trigger": "narutoaddon:jutsu_cast",
      "conditions": { "ability": "narutoaddon:shadow_clone" }
    }
  },
  "rewards": { "experience": 10 }
}
```

### 9.2 AND/OR требования

```json
{
  "parent": "narutoaddon:dojutsu/sharingan",
  "display": { "...": "..." },
  "criteria": {
    "sharingan_unlocked": { "trigger": "narutoaddon:skill_unlocked", "conditions": { "node": "narutomod:sharingan_eye" } },
    "mangekyo_unlocked": { "trigger": "narutoaddon:skill_unlocked", "conditions": { "node": "narutomod:tsukuyomi" } }
  },
  "requirements": [ [ "sharingan_unlocked" ], [ "mangekyo_unlocked" ] ],
  "rewards": { "experience": 100, "function": "narutoaddon:grant_skill_points_5" }
}
```

OR-вариант (победить любого из двух боссов):

```json
"requirements": [ [ "kill_wither", "kill_elder_guardian" ] ]
```

### 9.3 Скрытое достижение (challenge)

```json
{
  "parent": "narutoaddon:secrets/root",
  "display": {
    "icon": { "item": "narutoaddon:scroll_izanagi" },
    "title": { "translate": "advancements.narutoaddon.secrets.izanagi_survive.title" },
    "description": { "translate": "advancements.narutoaddon.secrets.izanagi_survive.description" },
    "frame": "challenge",
    "show_toast": true,
    "announce_to_chat": false,
    "hidden": true
  },
  "criteria": {
    "survived": { "trigger": "narutoaddon:secret_discovered", "conditions": { "secret": "izanagi_survive" } }
  },
  "rewards": {
    "experience": 100,
    "loot": [ "narutoaddon:cosmetic/izanagi_badge" ]
  }
}
```

### 9.4 Display-less узел (внутренняя телеметрия)

```json
{
  "parent": "narutoaddon:world/root",
  "criteria": {
    "entered": {
      "trigger": "narutoaddon:world_entered",
      "conditions": { "dimension": "narutoaddon:kamui" }
    }
  },
  "rewards": {
    "function": "narutoaddon:internal/on_kamui_first_enter"
  }
}
```

(Без блока `display` — не показывается в UI, но отслеживается и может быть parent.)

### 9.5 Награда через function (очки скилов)

```json
"rewards": {
  "experience": 250,
  "function": "narutoaddon:give_skill_points_10"
}
```

(Функция должна быть зарегистрирована на сервере; альтернатива — `loot` с предметом-«очками».)

---

## 10. Источники

- Forge docs: Advancements — https://docs.minecraftforge.net/en/latest/resources/server/advancements
- Minecraft Wiki: Advancement definition — https://minecraft.wiki/w/Advancement_definition
- skylinerw/guides: advancements — https://github.com/skylinerw/guides/blob/master/java/advancements.md
- ProgressiveStages (Modrinth) — https://modrinth.com/mod/progressivestages
- SevTech Ages, Enigmatica 2 Expert — примеры stage-based прогрессии.
- Ninshu (Minecraft мод) — пример «открытия техник» как прогрессии.
- Внутренние: `notes/modes/`, `notes/mode-comparison.md`, `notes/research/mode-balance/`, `src/main/java/com/sekwah/narutoaddon/triggers/`.

---

## 11. Открытые вопросы владельцу

1. **Табы.** Делать 12 отдельных вкладок или сгруппировать (например, «Техники» = базовые + стихии + клоны)? Рекомендация: 12 вкладок для читаемости, но можно объединить стихии/клоны/базовые в «Техники».
2. **Очки скилов как награда.** Выдавать напрямую через `function` или через предмет-«свиток опыта»? Рекомендация: через `function` (серверная выдача), чтобы не было дюпа предметов.
3. **Косметика.** Какие косметические награды реализуемы в текущей базе (частицы, титулы в чате, варианты повязок)? Нужен список доступных косметических систем.
4. **Секреты.** Сколько секретов раскрывать в дизайне (сейчас 11)? Рекомендация: 8–10, чтобы не перегружать.
5. **Старые миры.** Делать backfill достижений при загрузке (вызывать триггеры для уже выполненных состояний) или оставить только новые события? Рекомендация: backfill для рангов/глаз/режимов, но не для секретов.
6. **Баланс наград.** Принять бюджет ~250–350 прямых очков скилов из достижений или уменьшить до ~150? Рекомендация: ~250 (5% дерева).
7. **Микроагрессия.** Подтвердить, что «без микроагрессии» трактуется как отсутствие PvP-фарма и негативных критериев (§1.1), а не как отсутствие любых счётчиков.
8. **Новые триггеры.** Утвердить список §3.2 или сократить (например, обойтись `jutsu_cast` + `skill_unlocked` + `mode_activated` + `dojutsu_opened`).
9. **Скрытые ветки.** Какие late-game достижения скрывать (`hidden: true`): только секреты или также вершины (8 Врат, Шесть Путей, все 6 глаз)?
10. **Интеграция с verify.** Добавить ли проверку advancement-JSON в `verify_all.py` (валидность, parent exists, trigger registered)? Рекомендация: да, в отдельной задаче.

---

Конец документа. Реализация — отдельная задача. Код и существующие файлы не изменялись.
