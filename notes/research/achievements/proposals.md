# Достижения (Advancements) — консолидированный план

Дата: 25.11.2026. Документ — **только план/дизайн**. Код, ресурсы, конфиги и существующие файлы **не
изменялись**. Основан на `current-system.md`, `design.md`, `implementation.md` и текущем коде.

Цель: согласовать объём и структуру расширения достижений аддона до **~80–100 достижений** в
**6 вкладках** вместо 12, с мастерством и скиллами как подветками «Ninja Path» / «Techniques»,
с фазированным внедрением и безопасными наградами.

---

## 0. Решение по структуре: 6 вкладок вместо 12

Исходный `design.md` предлагал 12 корневых вкладок. Это слишком много: экран достижений становится
перегруженным, а большинство веток (стихии, клоны, базовые техники) естественно входят в «техники».
Консолидируем:

| # | Вкладка (root) | Тема | Что входит |
|---|---|---|---|
| 1 | `narutoaddon:ninja` (существующая) | Путь ниндзя | пробуждение, ранги, мастерство, скиллы, статы, выживание |
| 2 | `narutoaddon:techniques` | Техники | базовые утилиты, Расенган, стихии, клоны |
| 3 | `narutoaddon:dojutsu` | Додзюцу | 6 глаз, Мангэкё, Камуи, Сусаноо, Цукуёми, Аматерасу, Изанаги/Изанами, Чибаку |
| 4 | `narutoaddon:modes` | Режимы | Врата, печати, молния, плащи, хвостатые, Мудрец, Шесть Путей, прочие |
| 5 | `narutoaddon:world` | Мир | боссы/майлстоуны, оружие (великие мечи и др.), утилиты, измерения/структуры |
| 6 | `narutoaddon:secrets` (скрытая) | Секреты | скрытые вершины, косметика, титулы |

Мастерство и скиллы **не отдельные вкладки**: `mastery/*` и `skills/*` — подветки внутри `ninja`
(родитель `ninja/root` или `ninja/first_jutsu`). Это сохраняет единую «лестницу» ниндзя и не плодит
корневых узлов.

Итог: 6 корней вместо 12; ~80–100 достижений суммарно.

---

## 1. Распределение достижений по вкладкам

### 1.1 Ninja Path (`ninja`) — ~16

| ID | Родитель | Триггер | Награда |
|---|---|---|---|
| `ninja/root` | — (root) | `narutoaddon:ninja_awakened` | 25 XP + 4 очка (через ledger) |
| `ninja/first_jutsu` | `ninja/root` | `narutoaddon:jutsu_cast` (любая) | 10 XP |
| `ninja/first_clone` | `ninja/first_jutsu` | `jutsu_cast` `shadow_clone` | 10 XP + рецепт `chakra_seal` |
| `ninja/first_scroll` | `ninja/root` | `narutoaddon:scroll_found` (любой) | рецепт `chakra_crystal` |
| `ninja/chunin` | `ninja/root` | `ninja_rank` `chunin` | 50 XP + рецепт `chakra_battery` |
| `ninja/jonin` | `ninja/chunin` | `ninja_rank` `jonin` | 100 XP + рецепты `samehada`, `katana` |
| `ninja/s_rank` | `ninja/jonin` | `ninja_rank` `s_rank` | 250 XP + рецепт `kubikiribocho` |
| `ninja/mastery_25` | `ninja/first_jutsu` | `mastery` level 25 | 25 XP |
| `ninja/mastery_50` | `ninja/mastery_25` | `mastery` level 50 | 50 XP + 2 очка |
| `ninja/mastery_80` | `ninja/mastery_50` | `mastery` level 80 | 100 XP + 5 очков |
| `ninja/mastery_95` | `ninja/mastery_80` | `mastery` level 95 | 250 XP + 8 очков |
| `ninja/skills_first_node` | `ninja/root` | `skill_unlocked` any | 5 XP |
| `ninja/skills_all_branches` | `ninja/skills_first_node` | `skill_unlocked` ≥1 в каждой ветке | 50 XP + 5 очков |
| `ninja/skills_half_tree` | `ninja/skills_all_branches` | `skill_unlocked` ≥ 50 узлов | 100 XP + 10 очков |
| `ninja/stat_chakra_100` | `ninja/root` | `stat_reached` chakra ≥ 100 | 10 XP |
| `ninja/stat_stamina_100` | `ninja/root` | `stat_reached` stamina ≥ 100 | 10 XP |

Подитог: **16**. Ранговые работают только при `NarutoConfig.ninjaRanksEnabled`.

### 1.2 Techniques (`techniques`) — ~20

| ID | Родитель | Триггер | Награда |
|---|---|---|---|
| `techniques/root` | — (root) | `jutsu_cast` any | 10 XP |
| `techniques/leap` … (базовые) | `techniques/root` | `jutsu_cast` `leap`/`chakra_dash`/`water_walk`/`henge`/`chakra_fist`/`storage_chest`/`chakra_sensing`/`ore_sense`/`clone_recall`/`kai` | 5–10 XP |
| `techniques/all_basic` | `techniques/root` | `jutsu_cast` ≥ 10 разных базовых | 50 XP + 2 очка |
| `techniques/rasengan` | `techniques/root` | `jutsu_cast` `rasengan` | 50 XP + 2 очка |
| `techniques/rasenshuriken` | `techniques/rasengan` | `jutsu_cast` `rasenshuriken` | 100 XP + 5 очков + рецепт |
| `techniques/elements_all_five` | `techniques/root` | `jutsu_cast` ≥ 5 стихий | 50 XP + 5 очков |
| `techniques/kirin` | `techniques/root` | `jutsu_cast` `kirin` | 50 XP |
| `techniques/amaterasu` | `techniques/root` | `jutsu_cast` `amaterasu` (гейт: Sharingan + огненное дыхание) | 100 XP + 5 очков |
| `techniques/clones_multi` | `techniques/root` | `jutsu_cast` `multi_shadow_clone` | 25 XP |
| `techniques/clones_worker` | `techniques/root` | `clone_event` `worker_completed` | 50 XP + рецепт |
| `techniques/clones_ten_alive` | `techniques/root` | `clone_event` ≥ 10 клонов | 50 XP |
| `techniques/clones_sparring` | `techniques/root` | `mode_activated` `clone_sparring` | 25 XP |
| `techniques/clones_sacrifice` | `techniques/root` | `mode_activated` `clone_sacrifice` | 25 XP |

Подитог: **~20** (10 базовых + 10 специализированных).

### 1.3 Dojutsu (`dojutsu`) — ~14

| ID | Родитель | Триггер | Награда |
|---|---|---|---|
| `dojutsu/root` | — (root) | `dojutsu_opened` any | 10 XP |
| `dojutsu/sharingan` | `dojutsu/root` | `dojutsu_opened` `sharingan` | 25 XP + 2 очка |
| `dojutsu/byakugan` | `dojutsu/root` | `dojutsu_opened` `byakugan` | 25 XP + 2 очка |
| `dojutsu/rinnegan` | `dojutsu/sharingan` | `dojutsu_opened` `rinnegan` (гейт: Шаринган + Мангэкё) | 100 XP + 10 очков |
| `dojutsu/senrigan` | `dojutsu/root` | `dojutsu_opened` `senrigan` | 50 XP + 5 очков |
| `dojutsu/dharma` | `dojutsu/root` | `dojutsu_opened` `dharma_eye` | 50 XP + 5 очков |
| `dojutsu/tenseigan` | `dojutsu/byakugan` | `dojutsu_opened` `tenseigan` | 100 XP + 10 очков |
| `dojutsu/mangekyo` | `dojutsu/sharingan` | `skill_unlocked` Мангэкё-техника | 100 XP + 5 очков |
| `dojutsu/kamui_step` | `dojutsu/mangekyo` | `jutsu_cast` `kamui` | 50 XP |
| `dojutsu/tsukuyomi` | `dojutsu/mangekyo` | `jutsu_cast` `tsukuyomi` | 50 XP |
| `dojutsu/susanoo` | `dojutsu/mangekyo` | `mode_activated` `susanoo` | 50 XP |
| `dojutsu/amaterasu_cast` | `dojutsu/mangekyo` | `jutsu_cast` `amaterasu` | 50 XP |
| `dojutsu/chibaku` | `dojutsu/rinnegan` | `jutsu_cast` `chibaku_tensei` | 100 XP |
| `dojutsu/all_six` 🔒 | `dojutsu/root` | `dojutsu_opened` все 6 глаз | 500 XP + 20 очков + косметика |

Подитог: **14** (13 открытых + 1 скрытое).

### 1.4 Modes (`modes`) — ~18

| ID | Родитель | Триггер | Награда |
|---|---|---|---|
| `modes/root` | — (root) | `mode_activated` any | 10 XP |
| `modes/gates_first` | `modes/root` | `mode_activated` gate (≥1) | 10 XP |
| `modes/gates_3` | `modes/gates_first` | `mode_activated` ≥3 врат | 25 XP |
| `modes/gates_5` | `modes/gates_3` | `mode_activated` ≥5 врат | 50 XP |
| `modes/gates_8` 🔒 | `modes/gates_5` | `mode_activated` 8 врат | 250 XP + косметика |
| `modes/gate_tiger` | `modes/gates_3` | `jutsu_cast` `gate_tiger` | 50 XP |
| `modes/gate_elephant` | `modes/gates_5` | `jutsu_cast` `gate_elephant` | 100 XP |
| `modes/curse_seal_one` | `modes/root` | `mode_activated` `curse_seal_one` | 25 XP |
| `modes/curse_seal_two` | `modes/curse_seal_one` | `mode_activated` `curse_seal_two` | 50 XP |
| `modes/lightning_mode` | `modes/root` | `mode_activated` `lightning_mode` | 25 XP |
| `modes/chakra_cloak` | `modes/root` | `mode_activated` `chakra_cloak` | 10 XP |
| `modes/tailed_cloak` | `modes/chakra_cloak` | `mode_activated` `tailed_cloak` | 50 XP |
| `modes/perfect_cloak` | `modes/tailed_cloak` | `mode_activated` `perfect_cloak` | 100 XP + 5 очков |
| `modes/sage_mode` | `modes/root` | `mode_activated` `sage_mode` | 50 XP + 5 очков |
| `modes/six_paths` 🔒 | `modes/sage_mode` AND (`dojutsu/rinnegan` OR `dojutsu/tenseigan`) | `mode_activated` `six_paths_mode` | 250 XP + 12 очков |
| `modes/outer_armor` | `modes/root` | `mode_activated` `outer_armor` | 25 XP |
| `modes/otsutsuki_will` | `dojutsu/tenseigan` (cross) | `mode_activated` `otsutsuki_will` | 50 XP |
| `modes/all_major` | `modes/root` | `mode_activated` ≥5 major-режимов | 100 XP + 10 очков |

Подитог: **18**.

### 1.5 World (`world`) — ~18

| ID | Родитель | Триггер | Награда |
|---|---|---|---|
| `world/root` | — (root) | `jutsu_cast` any utility ИЛИ `inventory_changed` оружие | 10 XP |
| Боссы | | | |
| `world/boss_wither` | `world/root` | `boss_milestone` `wither` | 100 XP + 2 очка |
| `world/boss_elder_guardian` | `world/root` | `boss_milestone` `elder_guardian` | 100 XP + 2 очка |
| `world/boss_warden` | `world/root` | `boss_milestone` `warden` | 250 XP + 10 очков |
| `world/boss_ender_dragon` | `world/root` | `boss_milestone` `ender_dragon` | 250 XP + 10 очков |
| Оружие | | | |
| `world/weapon_kunai` | `world/root` | `inventory_changed` `kunai` | 5 XP |
| `world/weapon_shuriken` | `world/root` | `inventory_changed` `shuriken` | 5 XP |
| `world/weapon_katana` | `world/root` | `inventory_changed` `katana` | 10 XP |
| `world/weapon_great_sword` | `world/root` | `inventory_changed` любой великий меч | 50 XP + 2 очка |
| `world/weapon_samehada` | `world/weapon_great_sword` | `inventory_changed` `samehada` | 50 XP |
| `world/all_great_swords` 🔒 | `world/weapon_great_sword` | коллекция 7 великих мечей | 500 XP + 25 очков + косметика |
| Утилиты/мир | | | |
| `world/supply_chest` | `world/root` | `jutsu_cast` `storage_chest` | 10 XP |
| `world/kamui_dimension` | `world/root` | `world_entered` `narutoaddon:kamui` | 50 XP |
| `world/ore_vein` | `world/root` | `utility_used` `ore_vein_mining` | 10 XP |
| `world/wide_dig` | `world/root` | `utility_used` `wide_dig` | 10 XP |
| `world/all_utility` | `world/root` | `utility_used` ≥ 10 разных | 50 XP + 5 очков |
| `world/chakra_compass` | `world/root` | `minecraft:recipe_crafted` `chakra_compass` | 25 XP |

Подитог: **18**.

### 1.6 Secrets (`secrets`) — ~10 (все скрытые)

| ID | Родитель | Триггер | Награда |
|---|---|---|---|
| `secrets/root` | — (скрытый root) | `secret_discovered` any | 10 XP |
| `secrets/izanagi_survive` | `secrets/root` | `secret_discovered` `izanagi_survive` (`life_saved`) | 100 XP + косметика |
| `secrets/izanami_escape` | `secrets/root` | `secret_discovered` `izanami_escape` | 100 XP + косметика |
| `secrets/kotoamatsukami` | `secrets/root` | `jutsu_cast` `kotoamatsukami` | 100 XP + косметика |
| `secrets/tsukuyomi_survive` | `secrets/root` | `secret_discovered` `tsukuyomi_survive` | 50 XP |
| `secrets/clone_gates_8` | `secrets/root` | `clone_event` клон с 8 Вратами | 100 XP + косметика |
| `secrets/perfect_no_clone_loss` | `secrets/root` | `secret_discovered` | 100 XP + косметика |
| `secrets/six_paths_totem` | `secrets/root` | `life_saved` через totem Шести Путей | 100 XP + косметика |
| `secrets/senrigan_fate_cancel` | `secrets/root` | `secret_discovered` | 100 XP + косметика |
| `secrets/all_secrets` | `secrets/root` | `secret_discovered` ≥5 | 500 XP + титул |

Подитог: **10**.

### 1.7 Итого

| Вкладка | Кол-во |
|---|---:|
| Ninja Path | 16 |
| Techniques | 20 |
| Dojutsu | 14 |
| Modes | 18 |
| World | 17 |
| Secrets | 10 |
| **Итого** | **~95** |

Вписывается в целевой диапазон 80–100.

---

## 2. Новые триггеры (фаза B)

Существующие 5 триггеров покрывают фазу A. Для фаз B–D нужны новые `SimpleCriterionTrigger` (регистрация в
`NarutoTriggers` до чтения датапаков; вызовы через `NarutoAdvancements`):

| Триггер id | Параметры | Источник события | Где вызывать |
|---|---|---|---|
| `narutoaddon:boss_milestone` | `milestone` (опц.) | `claimedBossMilestones` | `BossMilestoneEvents.onLivingDeath` → `NarutoAdvancements.onBossMilestone(player, id)` |
| `narutoaddon:dojutsu_opened` | `eye` (опц.) | открытие глаза | `AbilityUnlocks`/skill unlock / каст глаза → `NarutoAdvancements.onDojutsuOpened(player, eye)` |
| `narutoaddon:mode_activated` | `mode` (опц.) | активация режима/стойки | `ToggleState`/`isSageMode`/`getGateCount` при активации → `NarutoAdvancements.onModeActivated(player, mode)` |
| `narutoaddon:skill_unlocked` | `node` (опц.) | покупка узла | `ServerUnlockSkillPacket` → `NarutoAdvancements.onSkillUnlocked(player, node)` |
| `narutoaddon:clone_event` | `event` (summoned/recalled/worker_completed/sparring/gates_clone) | события клонов | `ShadowCloneEntity`, `WorkerJob`, `CloneModes` |
| `narutoaddon:life_saved` | `source` (izanagi/six_paths_totem/etc.) | выживание благодаря технике | точки спасения жизни |
| `narutoaddon:stat_reached` | `stat` (chakra/stamina/senin/max_chakra), `value` | порог статов | `NinjaData` sync / tick |

Дополнительно (по необходимости): `narutoaddon:utility_used` (`utility`), `narutoaddon:world_entered`
(`dimension`), `narutoaddon:secret_discovered` (`secret`).

Часть критериев можно выразить ванильными триггерами (`minecraft:inventory_changed`,
`minecraft:recipe_unlocked`, `minecraft:player_killed_entity`, `minecraft:changed_dimension`) без кода.

---

## 3. Фазы внедрения

### Фаза A — JSON-only на существующих триггерах
- Новые узлы в `data/narutoaddon/advancements/` на существующих триггерах
  (`jutsu_cast`, `scroll_found`, `mastery`, `ninja_awakened`, `ninja_rank`).
- Только `experience` и `recipes` в наградах.
- Lang-ключи в `en_us`/`ru_ru`.
- Проверка: parent существует, trigger id зарегистрирован, JSON валиден.
- **Результат**: расширение покрытия без изменения Java.

### Фаза B — новые триггеры
- Реализовать 7 новых триггеров (таблица §2) + вызовы в коде + `NarutoAdvancements`-обёртки.
- Регистрация до чтения датапаков.
- JSON-достижения на новых триггерах (боссы, глаза, режимы, скиллы, клоны, статы).
- Backfill-хук (см. §6).

### Фаза C — награды и backfill
- Подключить кодовый ledger для прямых очков скилов и предметов (см. §4).
- Backfill старых миров (§6).
- Проверка бюджета наград (§4.3).

### Фаза D — секреты и косметика
- Скрытые достижения (`hidden: true`, `announce_to_chat: false`).
- Косметические награды (титулы, частицы, варианты повязок) через ledger/loot.
- Тесты на отсутствие спойлеров и дублей.

---

## 4. Награды

### 4.1 Допустимые типы
- `experience` — XP (конвертируется игроком в очки скилов по обмену 10 XP = 1 очко).
- `recipes` — разблокировка рецептов (как сейчас).
- `loot` — выдача через loot table (умеренные предметы, косметика).
- `function` — функция датапака, но **только** как точка входа в кодовый ledger (не логика в .mcfunction).

Прямые очки скилов и ценные предметы **не** выдаются через `rewards` напрямую — только через код с
одноразовым флагом (ledger), чтобы избежать дублей при revoke/re-grant и миграции.

### 4.2 Кодовый ledger (одноразовые награды)
- Новое множество в `NinjaData` (по аналогии с `claimedBossMilestones`): `claimedAchievementRewards: Set<String>`
  (или единый `claimedRewardIds`).
- При получении достижения сервер вызывает `NarutoAdvancements.onReward(player, rewardId)` → проверка
  `hasClaimedReward` → выдача → запись флага → синк/NBT.
- Идемпотентно: повторный вызов ничего не делает.
- Переживает перезаход (NBT в `serializeNBT`/`deserializeNBT`).
- Бюджет: **~150–200 прямых очков скилов** суммарно по всем достижениям (через ledger), чтобы не ломать
  экономику дерева (≈ 5 000 очков полная стоимость).

### 4.3 Примерный бюджет наград

| Рамка | XP | Очки (ledger) | Предметы/рецепты | Косметика |
|---|---:|---:|---|---|
| task (ранняя) | 5–25 | 0–1 | редко рецепт | нет |
| task (средняя) | 10–25 | 0–2 | рецепт/предмет | нет |
| goal | 50–100 | 2–10 | предмет/рецепт | иногда |
| challenge | 250–500 | 10–25 | редкий предмет | да |
| secret | 50–100 | 0 | нет | да |

При ~96 достижениях:
- XP суммарно: ~6 000–8 000 (эквивалент 600–800 очков при обмене, но большая часть — XP, не прямые очки).
- Прямые очки: сумма по таблицам §1 = 200 (ledger) — ~4% от полной стоимости дерева. Значения
  подобраны так, чтобы сумма не превышала 200; при добавлении новых достижений с очками
  компенсировать уменьшением других.
- Предметы: рецепты и умеренные предметы (батареи, кристаллы, свитки-практики). Без выдачи готовых
  топ-предметов (великие мечи, топ-броня) — только через прогрессию/боссов.

### 4.4 Вариация наград
- Чередовать: XP → рецепт → предмет → очки → косметика → «без награды» (onboarding-шаги).
- Высокие ветки (додзюцу, режимы, боссы) дают больше очков и косметики.
- Секреты дают косметику, а не силу.

---

## 5. Защита от фарма

1. **One-shot по игроку.** Ванильные достижения не повторяются — базовая защита.
2. **Майлстоуны боссов.** Босс-достижения привязаны к `claimedBossMilestones` (одноразовые,
   персонаж-привязанные), а не к факту убийства.
3. **Пороги освоения.** `mastery`-достижения срабатывают при достижении % и не откатываются при
   падении освоения.
4. **Ранги.** Односторонние (не понижаются).
5. **Свитки.** `scroll_found` при прочтении; повторное прочтение не даёт повторной награды.
6. **Узлы дерева.** `skill_unlocked` при покупке; повторная покупка невозможна.
7. **Режимы/глаза.** Одноразовое состояние.
8. **Коллекции.** «Все 6 глаз», «все 7 мечей» — пороговые, достигаются один раз.
9. **Нет счётчиков-фарма.** Не использовать «кастуй N раз», «собери N блоков». Только одноразовые
   пороги («используй 10 разных утилит»).
10. **Ограничение ценности ранних наград.** Ранние — XP/рецепты, не готовые сильные предметы.
11. **Серверная проверка.** Все состояния проверяются на сервере; клиент не может «нарисовать» достижение.
12. **Ledger-флаг.** Прямые награды выдаются один раз на игрока (флаг в NBT).

---

## 6. Миграция старых миров

- Существующие достижения (`ninja/root`, `first_jutsu`, `first_clone`, `first_scroll`, `fireball`,
  `earth_wall`, `kirin`, `mastery_25`, `mastery_80`, `chunin`, `jonin`, `s_rank`, рецепты) **остаются**
  и не переименовываются.
- Новые id добавляются новыми файлами; старые игроки получают их при выполнении условий или через backfill.
- Backfill при входе/первом тике после обновления (сервер):
  - ранг пустой → `NinjaRanks.onAwakened` (уже стреляет `ninja_awakened` + genin);
  - `claimedBossMilestones` содержит id → стрелять `boss_milestone` для каждого;
  - `MasteryData` имеет касты → для техник с rawLevel ≥ 0.25/0.50/0.80/0.95 стрелять `mastery`;
  - `NinjaData.getSkillData().getScrolls()` (Set<ResourceLocation>) содержит свитки → стрелять `scroll_found` для каждого;
  - касты техник → стрелять `jutsu_cast` для каждой уникальной;
  - открытые глаза/режимы → стрелять `dojutsu_opened`/`mode_activated`;
  - купленные узлы → стрелять `skill_unlocked`.
- Гард: версия backfill в NBT (`advancementBackfillVersion`), чтобы не повторять.
- Альтернатива: скрытый технический маркер `narutoaddon:migration/vX`.
- Миграция не ломает старые сохранения: отсутствие новых триггеров не приводит к ошибкам.

---

## 7. Тесты

- `/advancements grant <player> everything|only <ns> <advancement>`, `/advancements revoke`, `/reload`.
- Проверять лог на `Couldn't load advancement` / `Unknown parent` / `Unknown trigger`.
- Тест-мир: новый ниндзя → пройти цепочку; проверить тосты, рецепты, чат (геймрул).
- Миграция: загрузить старый сейв, проверить получение новых достижений.
- `verify_all.py` (статический гейт) — JSON-валидность и ключи lang.
- Проверка бюджета: сумма прямых очков ≤ 200.
- Проверка anti-farm: повторное убийство босса не даёт повторной награды.

---

## 8. Риски

1. Триггер должен быть зарегистрирован до парсинга датапаков — иначе достижение не загрузится.
2. `parent` обязателен и должен существовать; циклы недопустимы.
3. Ванильные триггеры не различают ниндзя/не-ниндзя — для мод-логики нужны кастомные.
4. NeoForged 1.21 примеры (`AdvancementHolder`, `DeferredRegister`) не переносить без адаптации.
5. Backfill старых миров — отдельная задача; без него часть достижений не выдастся ретроактивно.
6. Награды-предметы через `rewards` рискуют дублироваться при revoke/re-grant; предпочитать ledger.
7. Скрытые достижения для старых игроков могут «выпасть» задним числом при первом входе.
8. Config `ninjaRanksEnabled=false` отключает ранговую ветку — учесть в тестах.
9. Несоответствие семантики `requirements` между документами (см. решения владельцу).

---

## 9. Решения владельцу (требуется утверждение)

1. **Количество вкладок**: 6 вместо 12 (Ninja Path / Techniques / Dojutsu / Modes / World / Secrets).
   Согласны?
2. **Мастерство и скиллы** как подветки `ninja`, а не отдельные вкладки.
3. **Бюджет прямых очков**: ~150–200 через ledger. ОК?
4. **Косметика только для секретов/challenge** (титулы, частицы) — без силы.
5. **Семантика `requirements`**: официальная Minecraft Wiki подтвердила: внешний массив = AND,
   каждый внутренний список = OR; `[[a,b],[c]] = (a OR b) AND c`. Эта формулировка зафиксирована в
   `design.md` §2.3 и используется в примерах. `implementation.md` §1 и §9.2 содержит противоположную
   (устаревшую) трактовку — его следует привести в соответствие при следующей правке
   (вне рамок этой задачи; Java/ресурсы не менялись).
6. **Новые триггеры**: подтвердить список (boss_milestone, dojutsu_opened, mode_activated,
   skill_unlocked, clone_event, life_saved, stat_reached) и их приоритет (фаза B).
7. **Backfill**: нужен ли автоматический backfill старых миров или достаточно «при следующем событии»?
8. **Скрытые достижения**: подтвердить набор скрытых (all_six, gates_8, six_paths, all_great_swords,
   izanagi_survive и все secrets).

---

## 10. Источники

- `notes/research/achievements/current-system.md`
- `notes/research/achievements/design.md`
- `notes/research/achievements/implementation.md`
- `AGENTS.md`, `notes/*`
- Minecraft Wiki: Advancement definition
- Forge docs 1.20.1: Advancements
