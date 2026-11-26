# Достижения (Advancements) — реализация для аддона Naruto

Документ — предложение архитектуры и план. **Код, ресурсы и существующие файлы не меняются** этим документом; он фиксирует, как дальше развивать систему достижений поверх уже существующих `NarutoTriggers`, `NarutoAdvancements`, `BossMilestoneEvents`, `NinjaRanks`, `Mastery`, `SkillTree` и режимов.

## 1. Базовые принципы Forge 1.20.1

- **Достижения data-driven**: логика и отображение живут в JSON (`data/<namespace>/advancements/...`). Java только вызывает триггеры и (при необходимости) выдаёт награды.
- **Триггеры** — серверная сторона. Ванильные (`minecraft:*`) использовать в первую очередь; кастомные `SimpleCriterionTrigger` — только для состояний, которых ванила не знает (освоение, режимы, глаза, скиллы, майлстоуны боссов).
- **Критерии в одном объекте `criteria` складываются по И (AND).** Поле `requirements` — массив групп: **внешний массив = AND** (все группы должны быть выполнены), **внутренний список = OR** (достаточно любого критерия). Например: `[["a","b"],["c"]]` = (a ИЛИ b) И c. AND двух критериев: `[["a"],["b"]]`. OR: `[["a","b"]]`.
- **Родитель (`parent`)** должен существовать, иначе всё достижение не загрузится (ошибка в логе). Корневой узел задаёт `background`-текстуру; дочерние — нет.
- **Скрытые/технические узлы**: `display.hidden = true` (не показывается во вкладке, но тост может быть) или полное отсутствие `display` (технический узел, без иконки/текста, удобен как якорь/прогресс).
- **Награды** (`rewards`): `recipes`, `experience`, `loot` (таблица лута), `function` (функция датапака). Выдаются сервером при получении.
- **Оповещение в чат** управляется геймрулом `announceAdvancements` и полем `announce_to_chat`; тост — `show_toast`.
- **Синхронизация** клиенту делает ванила (`AdvancementUpdatePacket`); код мода не должен слать пакеты для достижений.
- **NeoForged 1.21 API не подходит** для 1.20.1 без адаптации (другие имена/пакеты, `AdvancementHolder` и т.п.). Всё ниже — под 1.20.1 (`net.minecraft.advancements.*`, `CriteriaTriggers.register`).

## 2. Что уже есть в коде

### 2.1. Триггеры (`triggers/`)

| Триггер | ID | Параметры | Где вызывается |
|---|---|---|---|
| `NinjaAwakenedTrigger` | `narutoaddon:ninja_awakened` | нет | `NarutoAdvancements`? (фактически `NinjaRanks.onAwakened`) |
| `JutsuCastTrigger` | `narutoaddon:jutsu_cast` | `ability` (опц.) | `Ability.performServer`-путь через `NarutoAdvancements.onTechniqueCast` |
| `MasteryTrigger` | `narutoaddon:mastery` | `ability` (опц.), `level` (0–100, «не ниже») | там же, после каста |
| `ScrollFoundTrigger` | `narutoaddon:scroll_found` | `scroll` (опц., ability id) | `JutsuScrollItem` через `NarutoAdvancements.onScrollRead` |
| `NinjaRankTrigger` | `narutoaddon:ninja_rank` | `rank` (строка) | `NinjaRanks` |

Все они `SimpleCriterionTrigger`, зарегистрированы в `NarutoTriggers.register()` до чтения датапаков — это обязательное условие.

### 2.2. Call sites / состояние

- `BossMilestoneEvents.onLivingDeath`: первый убийца-ниндзя, убивший Ender Dragon / Wither / Elder Guardian / Warden, получает свиток и записывает id в `claimedBossMilestones` (`NinjaData`). **Сейчас достижения не выдаются.**
- `NinjaRanks.tick`: раз в 40 тиков пересчитывает ранг по числу узлов и босс-майлстоунов; при повышении стреляет `NINJA_RANK` для каждого пройденного ранга. Пустой ранг → `onAwakened` → `NINJA_AWAKENED` + genin.
- `Mastery`: `rawLevel` (0..1) и `level` (с учётом зависимостей). Каст → `onTechniqueCast` стреляет `JUTSU_CAST` и `MASTERY` с `round(rawLevel*100)`.
- `AbilityUnlocks` / `SkillTree`: узлы, `ability:<path>`-ключи, scroll-gating (Kirin, Six Paths Sage Mode), зависимости (Sharingan → Mangekyo → Rinnegan и т.д.).
- Режимы: `ToggleState.isActive(ninjaData, id)` для stance-ов; `isSageMode()`; `getGateCount()`. Сервер знает всё.
- Глаза/додзюцу: узлы `sharingan_eye`, `byakugan_eye`, `ability:rinnegan`, `ability:tenseigan`, `ability:senrigan`, `ability:dharma_eye`; конфиг-флаги `dojutsu.*Enabled`.
- Камуи: измерение `narutoaddon:kamui` (тип `narutoaddon:kamui`).
- Клоны: `ShadowCloneEntity`, `CloneModes`, счётчики клонов.

## 3. Классификация достижений

### 3.1. Можно сделать только JSON (ванильные триггеры)

| Идея | Триггер | Условия |
|---|---|---|
| Войти в Камуи | `minecraft:changed_dimension` | `to: "narutoaddon:kamui"` |
| Съесть военную таблетку | `minecraft:consume_item` | `item: "narutoaddon:military_pills"` |
| Скрафтить/получить кунаи | `minecraft:inventory_changed` | `items: [{item:"narutoaddon:kunai"}]` |
| Поставить бумажную бомбу | `minecraft:placed_block` | блок мода |
| Убить босса (грубо) | `minecraft:player_killed_entity` | `entity.type: "minecraft:ender_dragon"` и т.п. |
| Попасть молнией (Kirin) | `minecraft:channeled_lightning` | — |
| Спать/путешествие | `minecraft:slept_in_bed`, `minecraft:nether_travel` | — |
| Собрать сет брони | `minecraft:inventory_changed` | несколько предметов |

Ограничение: ванильные триггеры не знают о ниндзя-режиме, освоении, скиллах. Такие достижения будут засчитываться и не-ниндзя (если вообще возможно). Для мод-специфичных «первых шагов» лучше привязывать к `narutoaddon:ninja_awakened` как родителю и/или добавлять кастомный триггер.

### 3.2. JSON + существующие кастомные триггеры

Уже реализовано в `data/narutoaddon/advancements/ninja/*`:
- root (`ninja_awakened`), first_jutsu (`jutsu_cast` любой), first_clone (`jutsu_cast` ability shadow_clone), fireball, earth_wall, kirin;
- first_scroll (`scroll_found`);
- mastery_25 / mastery_80 (`mastery` level);
- chunin/jonin/s_rank (`ninja_rank`).

Их можно расширять новыми JSON без кода: новые `jutsu_cast` с `ability`, новые `mastery` с `ability` и `level`, новые `scroll_found` с `scroll`, новые `ninja_rank` с rank.

### 3.3. Нужны новые кастомные триггеры (предложение, без реализации сейчас)

| Триггер (предлагаемый) | Зачем | Источник события |
|---|---|---|
| `narutoaddon:boss_milestone` | первый босс-майлстоун (уже есть `claimedBossMilestones`) | `BossMilestoneEvents.onLivingDeath` → `NarutoAdvancements.onBossMilestone(player, id)` |
| `narutoaddon:mode_activated` | открытие режима/стойки (Chakra Cloak, Sage Mode, Eight Gates, Six Paths и т.д.) | `ToggleState`/`isSageMode`/`getGateCount` при активации |
| `narutoaddon:eye_awakened` | пробуждение глаза (Sharingan/Byakugan/Rinnegan/Tenseigan/Senrigan/Dharma) | `AbilityUnlocks`/skill node unlock или каст глаза |
| `narutoaddon:skill_unlocked` | изучение узла дерева (для достижений по веткам) | `ServerUnlockSkillPacket` / `SkillPoints` |
| `narutoaddon:clone_count` | N активных клонов | `ShadowCloneEntity` регистрация |
| `narutoaddon:worker_job` | выполнение рабочей смены | `WorkerJob` |
| `narutoaddon:absorption` | поглощение (Samehada/Momoshiki) | `absorption` capability |
| `narutoaddon:sensing` | сенсорика/руда | `ChakraSensing`/`OreSense` |

Каждый — `SimpleCriterionTrigger` с `TriggerInstance`, параметры как у существующих (ability/id/level/count). Регистрация в `NarutoTriggers` до чтения датапаков; вызов через `NarutoAdvancements` (единая точка).

## 4. Награды

- **Рецепты** (`rewards.recipes`): идемпотентны, безопасны. Уже используются (chunin/jonin/s_rank/first_scroll).
- **Опыт** (`rewards.experience`): выдаётся один раз при получении; при revoke/re-grant может дублироваться. Для важных наград лучше не использовать напрямую.
- **Лут** (`rewards.loot`): таблица лута; тоже один раз. Риск дублей при revoke.
- **Функция** (`rewards.function`): датапак-функция; можно сделать проверку флага.

**Рекомендация**: ценные предметы/XP выдавать **не** через `rewards`, а через код, гейтнутый одноразовым флагом в `NinjaData`/`claimedBossMilestones`-подобным множеством (как босс-майлстоуны). Достижение тогда даёт тост/запись + рецепт, а предмет — код. Это избегает дублей при revoke/re-grant и при миграции.

## 5. Синхронизация и дубли

- Все триггеры вызываются **только на сервере** (проверка `!level.isClientSide`, `ServerPlayer`). Ванила сама синхронизирует прогресс и тосты.
- `NarutoAdvancements.onTechniqueCast` уже отбрасывает creative и null-id.
- Идемпотентность критериев: повторный `trigger` для уже выполненного критерия ничего не делает.
- Идемпотентность босс-майлстоунов: `hasClaimedBossMilestone` проверяется до выдачи.
- Ранги: односторонние (не понижаются), поэтому ранговые достижения не «мигают».
- Освоение: триггер стреляет текущим уровнем; достижение «≥25%» срабатывает, когда уровень впервые достигает порога и остаётся выполненным.
- Hidden-узлы: можно использовать как технические счётчики без спама тостами (`show_toast: false`).

## 6. Тестирование

- Команды: `/advancements grant <player> everything|only <namespace> <advancement>`, `/advancements revoke ...`, `/reload` (перезагрузка датапаков).
- Проверять лог на `Couldn't load advancement` / `Unknown parent` / `Unknown trigger`.
- Тест-мир: создать нового ниндзя, пройти цепочку; проверить тосты, рецепты, чат (геймрул).
- Миграция: загрузить старый сейв, проверить, что новые достижения появляются (ранги — через тик; остальные — через backfill, см. §7).
- `verify_all.py` (статический гейт) — для JSON-валидности и ключей lang.

## 7. Миграция старых миров

Проблема: новые advancement JSON сами по себе не даются за уже совершённые события; критерий сработает только при следующем событии. Для «разовых» событий (первый каст, первый свиток, босс) старый сейв может никогда не получить достижение.

Предлагаемый backfill (без изменения кода сейчас — план):
- При входе игрока / первом тике после обновления, на сервере:
  - Если ранг пустой → `NinjaRanks.onAwakened` уже стреляет `ninja_awakened` и genin.
  - Если `claimedBossMilestones` содержит id → стрелять `boss_milestone` для каждого (через `NarutoAdvancements`).
  - Если `MasteryData` имеет касты → для каждой техники с rawLevel ≥ 0.25/0.80 стрелять `mastery`.
  - Если `NinjaData.getSkillData().getScrolls()` (Set<ResourceLocation>) содержит свитки → стрелять `scroll_found` для каждого.
  - Если есть касты техник → стрелять `jutsu_cast` для «первой» (или для каждой уникальной).
- Гард: версия backfill в NBT игрока (`advancementBackfillVersion`), чтобы не повторять.
- Альтернатива: скрытый технический advancement-маркер `narutoaddon:migration/vX`, который выдаётся после backfill; его наличие проверяется.

## 8. План реализации (фазы)

1. **Только JSON**: расширить `data/narutoaddon/advancements/` новыми узлами на существующих триггерах (по одной технике, по одному свитку, по рангам) + lang-ключи. Проверить parent/lang.
2. **Босс-майлстоуны**: добавить триггер `boss_milestone` + вызов в `BossMilestoneEvents` + JSON-достижения (скрытые/обычные) + backfill.
3. **Режимы/глаза**: триггеры `mode_activated`, `eye_awakened` + вызовы + JSON + lang.
4. **Скиллы**: триггер `skill_unlocked` + JSON по веткам/узлам (можно технические).
5. **Награды**: рецепты в JSON; предметы/XP — через код с флагами.
6. **Миграция**: backfill-хук + тесты.

## 9. Примеры JSON

### 9.1. Обычное достижение на каст техники (AND-критерий)

```json
{
  "display": {
    "icon": {"item": "narutoaddon:scroll_rasengan"},
    "title": {"translate": "advancements.narutoaddon.ninja.rasengan.title"},
    "description": {"translate": "advancements.narutoaddon.ninja.rasengan.description"},
    "frame": "task",
    "show_toast": true,
    "announce_to_chat": true,
    "hidden": false
  },
  "criteria": {
    "cast": {
      "trigger": "narutoaddon:jutsu_cast",
      "conditions": {"ability": "narutoaddon:rasengan"}
    }
  },
  "parent": "narutoaddon:ninja/first_jutsu"
}
```

### 9.2. OR/AND по критериям

OR (любой глаз):

```json
{
  "criteria": {
    "sharingan": {"trigger": "narutoaddon:eye_awakened", "conditions": {"eye": "sharingan"}},
    "byakugan": {"trigger": "narutoaddon:eye_awakened", "conditions": {"eye": "byakugan"}}
  },
  "requirements": [["sharingan", "byakugan"]],
  "parent": "narutoaddon:ninja/first_jutsu"
}
```

OR (победить Wither или Elder Guardian):

```json
"requirements": [["kill_wither", "kill_elder_guardian"]]
```

AND (два критерия):

```json
"requirements": [["a"], ["b"]]
```

### 9.3. Технический (без display) узел-якорь

```json
{
  "criteria": {
    "done": {"trigger": "narutoaddon:boss_milestone", "conditions": {"boss": "ender_dragon"}}
  }
}
```

### 9.4. Корневой узел

```json
{
  "display": {
    "icon": {"item": "narutomod:headband_blue"},
    "title": {"translate": "advancements.narutoaddon.ninja.root.title"},
    "description": {"translate": "advancements.narutoaddon.ninja.root.description"},
    "frame": "task",
    "show_toast": true,
    "announce_to_chat": true,
    "hidden": false,
    "background": "minecraft:textures/block/dirt.png"
  },
  "criteria": {
    "awakened": {"trigger": "narutoaddon:ninja_awakened"}
  }
}
```

### 9.5. Награда-рецепт

```json
"rewards": {
  "recipes": ["narutoaddon:chakra_battery"]
}
```

## 10. Источники

- Forge docs 1.20.1: https://docs.minecraftforge.net/en/latest/resources/server/advancements
- Minecraft Wiki — Advancement definition: https://minecraft.wiki/w/Advancement_definition
- skylinerw guides (advancements): https://github.com/skylinerw/guides/blob/master/java/advancements.md
- jabelar — custom triggers: http://jabelarminecraft.blogspot.com/p/minecraft-modding-custom-triggers-aka.html
- Локальные: `notes/`, `AGENTS.md`, `.opencode/skills/*`.

## 11. Ограничения и риски

- Триггер должен быть зарегистрирован до парсинга датапаков — иначе достижение не загрузится.
- `parent` обязателен и должен существовать; циклы недопустимы.
- Ванильные триггеры не различают ниндзя/не-ниндзя — для мод-логики нужны кастомные.
- NeoForged 1.21 примеры (AdvancementHolder, DeferredRegister для триггеров) **не переносить** без адаптации.
- Backfill старых миров — отдельная задача; без него часть достижений не выдастся ретроактивно.
- Награды-предметы через `rewards` рискуют дублироваться при revoke/re-grant; предпочитать код с флагами.