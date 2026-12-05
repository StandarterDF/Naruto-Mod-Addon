# Текущая система достижений (advancements) аддона Naruto

Исследование без изменений кода/ресурсов. Источники: `src/main/resources/data/narutoaddon/advancements/**`, `src/main/java/com/sekwah/narutoaddon/triggers/*`, `ranks/*`, `item/JutsuScrollItem.java`, `abilities/Ability.java`, `config/NarutoConfig.java`, `commands/*`, локализация `en_us`/`ru_ru`.

## 1. Общая картина

- Все достижения аддона лежат в `data/narutoaddon/advancements/`.
- Всего файлов: **22** — 12 в `advancements/ninja/` и 10 в `advancements/recipes/weapons/`.
- Собственная вкладка/ветка: `narutoaddon:ninja` (корень `narutoaddon:ninja/root`). Рецептные достижения привязаны к `minecraft:recipes/root` и не имеют блока `display`, поэтому в интерфейсе достижений не показываются — служат только для разблокировки рецептов.
- Пользовательский триггерный слой: `triggers/NarutoTriggers.java` регистрирует 5 триггеров (`jutsu_cast`, `scroll_found`, `mastery`, `ninja_awakened`, `ninja_rank`); обёртка вызовов — `triggers/NarutoAdvancements.java`.
- Регистрация триггеров происходит в `NarutoAddonMod` до чтения датапаков (иначе JSON с неизвестным триггером не загрузится).
- Все достижения имеют `show_toast: true`, `announce_to_chat: true`, `hidden: false`. XP/функции/команды в наградах отсутствуют; награды только `recipes`.
- Конфиг: `NarutoConfig.ninjaRanksEnabled` (по умолчанию `true`) полностью отключает лестницу рангов и, как следствие, достижения `chunin`/`jonin`/`s_rank` (триггер `ninja_rank` не срабатывает).
- Использование в коде: достижения не читаются из GUI/HUD/записок. `client/` не обращается к `AdvancementProgress`. Прогресс влияет на игру только через ранги (`ranks/NinjaRanks.java` тикает раз в секунду и повышает ранг по числу открытых узлов дерева + boss milestones; `events/RankChatEvents.java` ставит префикс ранга в чат). Свитки вызывают `NarutoAdvancements.onScrollRead` при чтении (`item/JutsuScrollItem.java`). Касты техник вызывают `NarutoAdvancements.onTechniqueCast` из `Ability.recordMastery` (`abilities/Ability.java`), то есть только после успешного каста, прошедшего `CastResult.counted`.
- Ванильные достижения базового мода/игры не дублируются аддоном; собственных достижений у базовых техник нет (кроме общего `first_jutsu`).

## 2. Пользовательские триггеры (`narutoaddon:*`)

| ID триггера | Java-класс | Параметры в JSON | Когда срабатывает |
| --- | --- | --- | --- |
| `narutoaddon:jutsu_cast` | `triggers/JutsuCastTrigger.java` | `ability` (необяз., ResourceLocation техники) — без него засчитывается любой каст | `NarutoAdvancements.onTechniqueCast(player, ninjaData, ability)` → `NarutoTriggers.JUTSU_CAST.trigger(serverPlayer, id)`; id = `Mastery.idOf(ability)`. Не срабатывает в креативе и на клиенте; не срабатывает, если `Mastery.idOf` вернул null. |
| `narutoaddon:scroll_found` | `triggers/ScrollFoundTrigger.java` | `scroll` (необяз., id техники свитка) — без него любой свиток | `NarutoAdvancements.onScrollRead(serverPlayer, knowledge)` → `SCROLL_FOUND.trigger(player, knowledge)`. Вызывается при первом чтении свитка и при раскрытии техники из пула дубликата (`JutsuScrollItem`). Не зависит от того, научилась ли техника (срабатывает и на дубликат). |
| `narutoaddon:mastery` | `triggers/MasteryTrigger.java` | `ability` (необяз.), `level` (0–100, процент; матч по `actualLevel >= level`), `while_mode` (необяз., режим/«восьмые врата», который должен быть активен в момент каста) | Тот же `onTechniqueCast`: после каста вычисляется `Math.round(Mastery.rawLevel(ninjaData, ability) * 100f)`; триггер шлётся только если `level > 0`. Срабатывает при каждом касте, как только порог пройден ( advancement засчитывается один раз). `while_mode` добавлен, чтобы достижения вида «95 % на пути Восьми врат» не открывались чужим кастом: без него критерий ловил любую технику. |
| `narutoaddon:ninja_awakened` | `triggers/NinjaAwakenedTrigger.java` | нет | `NarutoTriggers.NINJA_AWAKENED.trigger(player)` из `NinjaRanks.onAwakened`, вызываемого `ServerToggleNinjaPacket` при первом включении режима ниндзя (если не был ниндзя и handbook не выдан). |
| `narutoaddon:ninja_rank` | `triggers/NinjaRankTrigger.java` | `rank` (строка: `genin`, `chunin`, `jonin`, `s_rank`; пустая строка матчит любой) | `NinjaRanks`: при пробуждении — `genin`; при тике — каждый ранг, который игрок «перепрыгнул» (от текущего до целевого), чтобы открыть всю цепочку. Ранг считается по `skillNodes` (число открытых узлов дерева) и `bossMilestones` (claimed boss milestones). |

## 3. Каталог достижений

### 3.1 Вкладка `narutoaddon:ninja` (12 шт.)

| ID | Вкладка/ветка | Название (en / ru) | Иконка | Тип рамки | Родитель | Условие | Тип триггера | Награда |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `narutoaddon:ninja/root` | корень вкладки | Genin / Генин | `narutomod:headband_blue` | task | — (корень) | Игрок стал ниндзя | `narutoaddon:ninja_awakened` (без условий) | нет |
| `narutoaddon:ninja/first_jutsu` | ninja | Hand Seals / Печати | `narutoaddon:chakra_seal` | task | `narutoaddon:ninja/root` | Любой успешный каст техники | `narutoaddon:jutsu_cast` (без `ability`) | нет |
| `narutoaddon:ninja/first_clone` | ninja | One More Of Me / Ещё один я | `narutoaddon:chakra_seal` | task | `narutoaddon:ninja/first_jutsu` | Каст `narutoaddon:shadow_clone` | `narutoaddon:jutsu_cast`, `ability: narutoaddon:shadow_clone` | нет |
| `narutoaddon:ninja/fireball` | ninja | Fire Style / Стихия Огня | `narutoaddon:military_pills` | task | `narutoaddon:ninja/first_jutsu` | Каст `narutoaddon:fireball` | `narutoaddon:jutsu_cast`, `ability: narutoaddon:fireball` | нет |
| `narutoaddon:ninja/earth_wall` | ninja | Raised Ground / Поднятая земля | `minecraft:dirt` | task | `narutoaddon:ninja/first_jutsu` | Каст `narutoaddon:earth_wall` | `narutoaddon:jutsu_cast`, `ability: narutoaddon:earth_wall` | нет |
| `narutoaddon:ninja/kirin` | ninja | Sky Fall / Небесный удар | `narutoaddon:scroll_kirin` | task | `narutoaddon:ninja/first_jutsu` | Каст `narutoaddon:kirin` | `narutoaddon:jutsu_cast`, `ability: narutoaddon:kirin` | нет |
| `narutoaddon:ninja/first_scroll` | ninja | Found Knowledge / Найденное знание | `narutoaddon:scroll_rasengan` | task | `narutoaddon:ninja/root` | Прочитан любой свиток (включая раскрытие из пула) | `narutoaddon:scroll_found` (без `scroll`) | рецепты: `narutoaddon:chakra_crystal` |
| `narutoaddon:ninja/mastery_25` | ninja | Practice / Практика | `narutoaddon:chakra_battery` | task | `narutoaddon:ninja/first_jutsu` | Любая техника достигла ≥25% освоения | `narutoaddon:mastery`, `level: 25` (без `ability`) | нет |
| `narutoaddon:ninja/mastery_80` | ninja | Second Nature / Вторая натура | `narutoaddon:chakra_crystal` | challenge | `narutoaddon:ninja/mastery_25` | Любая техника достигла ≥80% освоения | `narutoaddon:mastery`, `level: 80` (без `ability`) | нет |
| `narutoaddon:ninja/chunin` | ninja | Chunin / Чунин | `narutomod:flak_jacket` | goal | `narutoaddon:ninja/root` | Ранг `chunin` (12 открытых узлов дерева) | `narutoaddon:ninja_rank`, `rank: chunin` | рецепты: `narutoaddon:chakra_battery` |
| `narutoaddon:ninja/jonin` | ninja | Jonin / Джонин | `narutomod:anbu_armor` | goal | `narutoaddon:ninja/chunin` | Ранг `jonin` (30 узлов + 1 boss milestone) | `narutoaddon:ninja_rank`, `rank: jonin` | рецепты: `narutoaddon:samehada`, `narutomod:katana` |
| `narutoaddon:ninja/s_rank` | ninja | S-rank / S-ранг | `narutomod:akatsuki_cloak` | challenge | `narutoaddon:ninja/jonin` | Ранг `s_rank` (60 узлов + 3 boss milestones) | `narutoaddon:ninja_rank`, `rank: s_rank` | рецепты: `narutoaddon:kubikiribocho` |

Примечания:
- `root` имеет `background: minecraft:textures/block/dirt.png`.
- Все 12 имеют `show_toast/announce_to_chat: true`, `hidden: false`.
- Ранговые достижения работают только если `NarutoConfig.ninjaRanksEnabled == true`.

### 3.2 Рецептные достижения `narutoaddon:recipes/weapons/*` (10 шт.)

Все имеют родителя `minecraft:recipes/root`, два критерия (`has_nether_star` или `has_copper_ingot` + `has_the_recipe`), `requirements` как конъюнкция, награду `recipes: [свой рецепт]`, `sends_telemetry_event: false`, без блока `display` (скрыты из вкладки, только автозазблокировка рецепта при наличии материала и рецепта).

| ID | Триггер-критерий 1 | Триггер-критерий 2 | Награда (рецепт) |
| --- | --- | --- | --- |
| `narutoaddon:recipes/weapons/hiramekarei` | `minecraft:inventory_changed` (nether_star) | `minecraft:recipe_unlocked` (`narutoaddon:hiramekarei`) | `narutoaddon:hiramekarei` |
| `narutoaddon:recipes/weapons/kabutowari` | то же | `narutoaddon:kabutowari` | `narutoaddon:kabutowari` |
| `narutoaddon:recipes/weapons/kiba` | то же | `narutoaddon:kiba` | `narutoaddon:kiba` |
| `narutoaddon:recipes/weapons/kubikiribocho` | то же | `narutoaddon:kubikiribocho` | `narutoaddon:kubikiribocho` |
| `narutoaddon:recipes/weapons/nuibari` | то же | `narutoaddon:nuibari` | `narutoaddon:nuibari` |
| `narutoaddon:recipes/weapons/samehada` | то же | `narutoaddon:samehada` | `narutoaddon:samehada` |
| `narutoaddon:recipes/weapons/shibuki` | то же | `narutoaddon:shibuki` | `narutoaddon:shibuki` |
| `narutoaddon:recipes/weapons/kunai_copper` | `minecraft:inventory_changed` (copper_ingot) | `minecraft:recipe_unlocked` (`narutomod:kunai_copper`) | `narutomod:kunai_copper` |
| `narutoaddon:recipes/weapons/senbon_copper` | то же | `narutomod:senbon_copper` | `narutomod:senbon_copper` |
| `narutoaddon:recipes/weapons/shuriken_copper` | то же | `narutomod:shuriken_copper` | `narutomod:shuriken_copper` |

## 4. События и точки вызова (сводка)

- `abilities/Ability.recordMastery` → `NarutoAdvancements.onTechniqueCast` для всех техник, включая базовые utility (`DoubleJumpAbility`, `LeapAbility`) и все jutsu, у которых вызывается `recordMastery`. Техники, использующие только `recordMasteryCredit` (каналы/стойки), не вызывают `onTechniqueCast` напрямую, но их отдельные успешные касты могут вызывать при наличии `recordMastery`.
- `item/JutsuScrollItem.use` → `NarutoAdvancements.onScrollRead` для основного свитка и для техники, раскрытой из пула дубликата.
- `network/c2s/ServerToggleNinjaPacket` → `NinjaRanks.onAwakened` → `ninja_awakened` + `ninja_rank(genin)` (только при первом пробуждении).
- `NinjaRanks.tick` (раз в 40 тиков, только ниндзя и при `ninjaRanksEnabled`) → `ninja_rank` для каждого пройденного ранга.
- `events/BossMilestoneEvents.onLivingDeath` → записывает boss milestones (`ender_dragon`, `wither`, `elder_guardian`, `warden`) и выдаёт свиток, но **не вызывает триггеры достижений**; влияет на ранги только опосредованно через `NinjaRanks.tick`.

## 5. Команды

- Ванильная `/advancement` работает со всеми id выше.
- Собственные команды (`/naruto debug ...`) не грантят/не отзывают достижения напрямую; `unlock all/one` открывает узлы дерева скилов, но не advancement. Нет команды «выдать достижение».
- `/naruto debug ninja` включает/выключает режим ниндзя; при первом включении открывает `ninja/root`.

## 6. Режимы/системы, для которых достижений нет

Текущие достижения покрывают только: пробуждение ниндзя, первый каст, три конкретные техники (`shadow_clone`, `fireball`, `earth_wall`, `kirin`), первое чтение свитка, общий порог освоения (25%/80%), ранги и разблокировку 10 рецептов оружия. Всё остальное — без выделенных достижений, в том числе:

- **Додзюцу и их ветки**: Sharingan, Byakugan, Rinnegan, Senrigan, Tenseigan, Dharma Eye, Mangekyo-техники (Amaterasu, Kagutsuchi, Susanoo, Tsukuyomi, Izanagi/Izanami, Kamui), Gentle Fist и производные.
- **Крупные режимы тела**: Chakra Cloak, Tailed Cloak, Divided/Perfect Cloak, Curse Seal I/II, Six Paths Mode, Lightning Mode, Eight Gates.
- **Трансформации**: Henge, Size Expansion, Kamui Phasing, Gudodama Form, Susanoo/Kagutsuchi, Body Adaptation, Sage Mode, Tailed Ball, Seal Vessel/Break, Beast Carry.
- **Боевые стойки**: Kamae, Chakra Fist, Juken, Elemental Edge, Drunken Fist, Palm Block, Water Hand, Bleeding Blade, Outer Armor, Projectile Reflect, Otsutsuki Will, Gudodama Guard и др.
- **Вспомогательные стойки/механики**: Water Walk, Chakra Adhesion, Chakra Regeneration, Silence, Item Attraction, Ore Vein Mining, Wide Dig, Clone Sacrifice/Sparring, Senrigan-способности.
- **Клоны и рабочие**: Shadow Clone (только каст), Multi/Chibi clones, Decoy/Clay/Illusory clones, Clone Swap/Recall/Sacrifice, рабочие смены, походный сундук (`storage_chest`), supply chest.
- **Камуи и пространственные техники**: Kamui step, Kamui phasing, Dimension Step/Banish, Chibaku Tensei.
- **Элементальные дыхания и стихии**: Fire/Water/Earth/Wind/Lightning breaths, Rasengan/Rasenshuriken, Kirin (есть достижение только на каст), Earth Wall (есть).
- **Ресурсы и прогрессия**: чакра, стамина, сенин, медитация, освоение (есть только общие 25/80%, нет per-technique и нет 99%), очки навыков, дерево скилов (ранги агрегируют 12/30/60 узлов, но нет per-branch/per-node), boss milestones (4 босса) — только влияют на ранг, без отдельных достижений.
- **Предметы и крафт**: большинство предметов/брони/оружия (кроме 10 recipe-advancements), свитки, чакра-батареи/кристаллы, утяжелители, печати, ниндзя-записки, handbook.
- **Мир и генерация**: структуры (sacred tree, anbu camp, dojo и др.), измерения (Kamui, Dharma cube), worldgen, лут-таблицы/модификаторы.
- **Социальные системы**: друзья/союзники, ранг в чате (ранг есть, но не отдельное достижение на социальное действие).
- **Curios-слоты**: necklace, charm, belt, chakra_seal.
- **Конфигурация**: `ninjaRanksEnabled` может полностью отключить ранговую ветку; другие достижения от конфига не зависят.

## 7. Замечания по проверке

- `tools/check_advancements.py` (входит в `verify_all.py`) проверяет: зарегистрирован ли `trigger`, существуют ли `ability`/`while_mode`/`parent`, и что `mastery`-критерий внутри `modes/` сужен через `ability` или `while_mode`. Без сужения любой каст техники закрывал достижение режима — так «Тренировка врат» и «За пределом» выдавались без Восьми врат.
- `verify_all.py` / `check_data_refs.ps1` проверяют, что trigger ids в JSON зарегистрированы; несоответствие сломает загрузку всего advancement.
- Достижения `mastery` срабатывают только при `level > 0`; при `Mastery.rawLevel == 0` (например, после смерти/сброса) каст не продвигает mastery-achievement.
- Ранговые достижения открываются «пачкой» при пропуске рангов, поэтому grinded/cheat-повышение может открыть несколько toast подряд.
- Рецептные достижения зависят от наличия ингредиента в инвентаре и разблокировки рецепта; при удалении ингредиента рецепт остаётся разблокированным (стандартное поведение ванили).
- Нет клиентского кода, который бы показывал прогресс достижений в HUD/GUI; прогресс виден только во ванильном экране достижений и через toast.