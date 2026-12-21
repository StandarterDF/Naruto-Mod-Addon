# Архитектура, карта проекта и конвенции



> Перенесено из корневого `AGENTS.md` (2026-12-20). Индекс заметок — `notes/README.md`.



## Карта репозитория

Базовый пакет аддона — `src/main/java/com/sekwah/narutoaddon/`.

| Путь | Что внутри |
| --- | --- |
| `abilities/` | `Ability` (база: цена, КД, каст, освоение), `NarutoAbilities` (реестр + `COMBO_MAP`), `AbilityUnlocks` (гейт дерева — единая точка правды), `JutsuEffects` |
| `abilities/jutsus/` | По классу на технику: клоны, стихии, дыхания, додзюцу, Камуи, Расенган, земляные техники… Плюс общие предки `AbstractBreathAbility`, `AbstractDojutsuAbility`, `BreathCone` |
| `abilities/utility/` | Простые стойки/утилиты: заряд чакры, рывок, кулак, двойной прыжок, прыжок, ходьба по воде |
| `abilities/mastery/` | `Mastery` — кривая освоения, скидки, КД; смерти отнимают немного освоения со всех техник, кроме `keepInventory` |
| `capabilities/` | `INinjaData`/`NinjaData` (чакра, стамина, сенин, NBT, `@Sync`), `NinjaCapabilityHandler`, `AddonNinjaData` (адаптер к базовой капабилити); вложенные данные — `skills/`, `mastery/`, `absorption/`, `disabledabilitydata/`, `toggleabilitydata/`, `lingerabilitydata/` |
| `entity/` | `ShadowCloneEntity`, `ChakraMarkerEntity`, `SmokeCloudEntity`, `SubstitutionLogEntity`, `WorkerJob`, `NarutoEntities` (регистрация и атрибуты) |
| `entity/ai/` | Голы клонов (`Clone*Goal`) и рабочих (`Worker*Goal`) |
| `entity/jutsuprojectile/` | Снаряды и временные сущности техник: Расенсюрикен, Чибаку, земляная стена, огненный шар… |
| `entity/item/`, `entity/projectile/` | Предметы-сущности и обычные снаряды (кунай, сюрикен, бумажная бомба) |
| `events/` | Forge-обработчики: клоны, взрывы, щит, врата, Камуи, друзья, броня, скиллы… |
| `network/c2s/` | Пакеты клиент → сервер: каст, канал, скиллы, друзья, сундук, отключение техник |
| `network/s2c/` | Пакеты сервер → клиент: сенсорика, руда, друзья, содержимое сундука |
| `client/` | `gui/` (JutsuScreen, SkillTreeScreen, HUD-полоски), `keybinds/`, `renderer/`, `model/`, `events/` |
| `skills/` | `Skill` (таблица узлов), `SkillTree`, `SkillPoints`, `SkillBranch`, `SkillSection`, `SkillEffect` |
| `menu/` | Походный сундук: `SupplyChestContainer`, `SupplyChestMenu`, `SupplyChestWindow` |
| `item/` | Предметы, `armor/`, `weapons/` (великие мечи); `NarutoItems` — 33 своих + 22 алиаса на базу |
| `world/` | `KamuiChunkGenerator`, `EarthWallSavedData`, структуры/данжи, `NarutoWorldGen` |
| `mixin/common/`, `mixin/client/` | Миксины: аксессоры, подавление звука, бумажная бомба на нити, `KeyHandlerMixin` |
| `config/NarutoConfig` | Все опции мода (Forge config, `config/narutomod-*.toml`) |
| `commands/` | `/naruto`, `/naruto debug`, `/jutsu`, `menuclick` |
| `damagetypes/` | `NarutoDamageTypes` — ключи своих типов урона |
| `trackers/` | Синк-трекеры sekclib для полей `NinjaData` |
| `friends/`, `sounds/`, `registries/`, `loot/`, `ranks/`, `clans/`, `gameevents/`, `triggers/`, `anims/` | Друзья (SavedData), звуки, реестры, лут, ранги, кланы, игровые события, триггеры, анимации |
| `util/` | `Targeting` (лучи/цели), `GuiUtils`, `ExperienceUtils`, `ColorUtil`, `StateUtils` |
| `datagen/` | Код датагена есть, но **при сборке не запускается** — ресурсы лежат руками |
| `bridge/` | `AbilityProxy`, `NarutoAddonAbilities` — мост в базовый мод (см. раздел «Мост в базовый мод») |

Ресурсы: `src/main/resources/`

| Путь | Что внутри |
| --- | --- |
| `assets/narutoaddon/lang/` | `en_us.json`, `ru_ru.json` (+ другие языки); все сообщения игроку — отсюда |
| `assets/narutoaddon/textures/items/`, `blocks/` | Легаси-папки (множественное число) + `assets/minecraft/atlases/blocks.json` — без него текстуры фиолетовые |
| `assets/narutoaddon/sounds.json`, `sounds/` | Звуки (`clone_poof.ogg` и др.) |
| `data/narutoaddon/damage_type/` | JSON своих типов урона — обязательны, иначе сервер падает |
| `data/narutoaddon/dimension/`, `dimension_type/` | Камуи и типы измерений — руками |
| `data/narutoaddon/recipes/`, `loot_modifiers/`, `loot_tables/`, `tags/`, `worldgen/`, `advancements/` | Рецепты, лут, теги, генерация — руками |

Корень: `tools/` — python-скрипты (редактор/линтер дерева скилов, сборка вики), `docs/` — вики,
`notes/research/` — дизайн-доки и постановки задач, `run/` — дев-мир, `tmp/` — временные артефакты (в git не
входит, чистится), `notes/` — справочник по механике, `notes/WEBChanges.md` — очередь правок вики.


## Мост в базовый мод

База (`com.sekwah.narutomod.*`) владеет общими вещами (22 предмета, 7 базовых техник, чакра, стамина, режим
ниндзя, сеть, реестры). Аддон подключается к базе через тонкий слой-мост в `bridge/`:

* `bridge/AbilityProxy.java` — оборачивает наш `Ability` и отдаёт базовому конвейеру; реализует все 4
  вложенных интерфейса базы (`Toggled`, `Channeled`, `Cooldown`, `HandleEnded`), мапит `ActivationType`
  и адаптирует `INinjaData`.
* `bridge/NarutoAddonAbilities.java` — `DeferredRegister` в реестре базы
  (`NarutoRegistries.ABILITY_REGISTRY_LOC`) под namespace `narutoaddon`.
* `capabilities/AddonNinjaData.java` — адаптер: общие поля (чакра, стамина, кулдауны, тогглы) делегируются
  в базовую капабилити, наши поля (мастерство, скиллы, сенин, поглощение, отключённые техники, сундук)
  живут в аддоне.
* `NarutoAddonMod.commonSetup` перекрывает комбо в базовой `NarutoAbilities.COMBO_MAP` и пишет в лог
  «Registered addon combos: N added, M overridden» (в логе последнего запуска: 153 added, 5 overridden).
* Клиент: `mixin/client/KeyHandlerMixin.java` перевешивает клавишу J на наш `client/gui/JutsuScreen`.

Правило namespace: общее с базой — алиас на `com.sekwah.narutomod.*` (в `item/NarutoItems.java` 22 таких
поля, например `KUNAI = com.sekwah.narutomod.item.NarutoItems.KUNAI`); новое — регистрация под
`narutoaddon:`. Блоки `paper_bomb` и `bonsai_tree` пока регистрируются аддоном и это считается дефектом
(задача 168).

Правило: **аддон не копирует классы базового мода**. Если класс есть в jar базы — использовать
`com.sekwah.narutomod.*` (через алиас или прямой вызов), а не дублировать.


## Где искать механику

| Механика | Файлы |
| --- | --- |
| Тени-клоны | `entity/ShadowCloneEntity`, `entity/ai/Clone*Goal`, `abilities/jutsus/ShadowCloneJutsuAbility`, `client/renderer/entity/ShadowCloneRenderer` |
| Медитация и аура | `abilities/jutsus/ChakraMeditationJutsuAbility`, `capabilities/mastery/MeditationData` |
| Рабочие смены | `entity/WorkerJob`, `entity/ai/Worker*Goal`, `ShadowCloneJutsuAbility#workerJob`, `menu/SupplyChest*` |
| Техники | `abilities/jutsus/<Name>Ability`, регистрация в `NarutoAbilities`, гейт в `AbilityUnlocks` |
| Додзюцу | `AbstractDojutsuAbility`, `SharinganAbility`/`ByakuganAbility`/`JouganAbility`/`Senrigan*`/`RinneganAbility`, `events/*Events` |
| Освоение | `abilities/mastery/Mastery`, `capabilities/mastery/MasteryData`, `trackers/MasteryDataSyncTracker` |
| Дерево скилов | `skills/Skill`, `skills/SkillTree`, `client/gui/SkillTreeScreen`, `network/c2s/ServerUnlockSkillPacket` |
| Чакра, стамина, HUD | `capabilities/NinjaData`, `client/gui/ChakraAndStaminaGUI`, `NinjaCapabilityHandler` |
| Друзья | `friends/Friends`, `friends/FriendsSavedData`, `client/gui/FriendsScreen`, `network/*Friend*` |
| Походный сундук | `abilities/jutsus/StorageChestAbility`, `menu/SupplyChest*`, `network/s2c/ClientboundSupplyChestPacket` |
| Камуи | `abilities/jutsus/KamuiJutsuAbility`, `KamuiPhaseAbility`, `events/KamuiEvents`, `client/gui/KamuiFriendsScreen` (шаг к другу), `world/KamuiChunkGenerator` + JSON измерения |
| Земляная стена | `EarthWallJutsuAbility`, `events/EarthWallEvents`, `world/EarthWallSavedData`, `entity/jutsuprojectile/EarthWallEntity`, `client/renderer/entity/EarthWallBlockRenderer` |
| Чибаку Тенсэй | `abilities/jutsus/ChibakuTenseiAbility`, `entity/jutsuprojectile/ChibakuTenseiEntity`, `client/renderer/entity/ChibakuTenseiRenderer` |
| Режим Мудреца | `SenjutsuChargingAbility`, `SageModeAbility`, `client/gui/SeninGUI`, `events/PlayerEvents#onEntityUpdate` |
| Сенсорика и руда | `ChakraSensingAbility`, `OreSenseAbility`, `network/s2c/Clientbound*Packet`, `client/ClientSensingData`, `client/renderer/*Renderer` |
| Отладка | `commands/NarutoDebugCommand` (`/naruto debug`), `commands/MenuClickCommand` |


## Правила работы

* **Поиск — сначала Kanban, потом grep.** Любой вопрос «где / как / почему» начинается с
  `kanban_notes` (карта), затем `kanban_code` (индекс кода: пути + диапазоны строк), затем
  `kanban_list_tasks`/`kanban_get_task` (решения и прошлые попытки), и только после этого —
  `read` конкретных строк. `grep`/`glob`/`search` — фолбэк для ресурсов (`lang`, `data/`,
  `assets`), `build.gradle`, логов и внешних `_naruto_sources/`. Перед правкой — карточка
  задачи; после — `finish_task` с evidence. Подробности и готовый текст для субагентов —
  раздел «Доска задач и Kanban MCP».
* Java 17. Комментарии и javadoc — **на английском**. Строки игроку — только через `lang/*.json`
  (`en_us` + `ru_ru`), хардкод в коде не оставлять.
* **Новая техника**: класс (наследник `Ability` или общего предка) → регистрация в `NarutoAbilities` →
  уникальное комбо → узел дерева и ключ `ability:<path>` в `AbilityUnlocks` → строки в оба lang-файла →
  опция в `NarutoConfig`, если технику можно выключить.
* **Новая «плюшка» клона**: гол в `entity/ai/`, регистрация в `ShadowCloneEntity#registerGoals`,
  копирование предмета в `copyEquipment`/`copyAmmo`, поза рук в `ShadowCloneRenderer`. Если плюшка
  занимает руки — её условие идёт в `ShadowCloneEntity#wantsToShoot`.
* **Сервер — источник правды**: проверка цены/условий в `handleCost`, эффект в `performServer`;
  клиент только просит пакетом (`network/c2s`), сервер перепроверяет.
* **Данные игрока**: клиенту видно — `@Sync` в `NinjaData` (+ трекер, если нужно `minTicks`);
  переживает перезаход — NBT в `serializeNBT`/`deserializeNBT`. Server-only поля не синкать.
* **Цена и КД** — через `masteryCost(...)` и `Ability.Cooldown#registerCooldown`, иначе освоение не даёт
  скидку. Учёт кастов — `recordMastery` в трёх путях пакетов; каналы с накоплением — `recordMasteryCredit`.
* **Новый тип урона** — сразу JSON в `data/narutoaddon/damage_type/` + ключ в `NarutoDamageTypes`. Без JSON
  сервер падает при первом попадании.
* **Новое измерение** — JSON в `data/narutoaddon/dimension(_type)/`. Если файл битый, `getLevel` вернёт
  `null` (без падения) — проверяй и показывай игроку сообщение.
* **Рецепты, лут, теги, worldgen** — руками в `data/`, датаген не гоняется.
* **Текстуры** — в легаси-папки `textures/items|blocks`. Атлас для них задаёт **базовый jar**
  (`assets/minecraft/atlases/blocks.json` в `NarutoMod-*.jar` объявляет `directory`-источники `items` и
  `blocks`, а `DirectoryLister` обходит эти папки во **всех** namespace), поэтому спрайт
  `narutoaddon:items/<file>` = `assets/narutoaddon/textures/items/<file>.png` — этим же путём Curios
  берёт иконку слота (`icon` в `data/<ns>/curios/slots/*.json`). Свою `assets/minecraft/atlases/blocks.json`
  заводить не нужно; папка `textures/gui` в атлас не попадает и даёт фиолетовый «missing texture».
* **Дерево скилов** — правится через `tools/skilltree_preview.py`: правки в браузере → `--check` →
  `--apply` → `build`. Линтер ловит дубли, межветковые связи, технику на технике и пустые ключи.
* **Кейбинды**: при смене набора кейбиндов удалять `run/options.txt` (Forge пересоздаст дефолты; задвоенные
  `key_naruto.keys.*` ломают раннее окно).
* **Доки**: `docs/` не трогать и не собирать. Все `.md` пишутся только в `notes/`
  (планы — `notes/research/`, очередь вики — `notes/WEBChanges.md`, список работ — `notes/TODO.md`).
  Временные `.md` — только в `notes/temporary/` (в git не входит, кроме README).
  Если правка меняет описанное на сайте — пункт в
  `notes/WEBChanges.md` (страницы, секции, что поправить).
* **Локальные правила**: Python — только venv проекта; тестовые артефакты — в `tmp/`/`run/`, не в
  системном temp; глобальные npm/pip/winget не ставить.
* **Объяснения изменений — подробные, без сокращённой жаргонной подачи.** Для каждой правки указывать:
  что система делает сейчас, что предлагается изменить, зачем, числовой пример и ожидаемый эффект/риск.
  Термины вроде `ModePower`, `DR floor`, `EHP`, `upkeep`, `DPS` расшифровывать простыми словами.
  В отчётах предпочитать таблицы «текущее → предлагаемое» и примеры расчёта, а не формулировки
  «убрать двойной множитель», «зажать защиту» без объяснения механики.

* **«Процентный урон» = доля от МАКС. ХП цели.** Когда владелец спрашивает «есть ли %-ный урон»,
  «сколько процентов снимает техника», «почему техника не пробивает босса на 5000 HP» — речь всегда о доле
  от `LivingEntity#getMaxHealth()` (от максимума, а не от текущего HP, не о шансе и не о скидке).
  Точки правды в коде: `util/ScalingDamage.shareDamage(target, share)` = `min(PERCENT_CAP, maxHP * share)`,
  где `PERCENT_CAP = 250` — **потолок процентной части одного попадания** (указание владельца 09.12.2026:
  без него техника с долей убивала любого босса с любым запасом); `percentOrFlat(target, flat, share)` =
  `max(flat, shareDamage(...))` — техника считает процент сама (Разрыв плоти, Куб Дхармы, гравитационный
  колодец/пресс, снос брони, Золотое колесо, Дневной тигр, Вечерний слон, Расенсюрикен) и flat никогда не
  режется капом; `percentPlusFlat` = `flat + shareDamage(...)` для многоударных техник (Расенсюрикен).
  `util/TechniqueDamage` вместе с `events/TechniqueDamageEvents` — общий пол на попадание для всех остальных
  техник (`DEFAULT` 0.5 % max HP, переопределения в `TABLE` по пути техники, тот же кап 250, на одну и ту же
  цель не чаще раза в `REPEAT_TICKS` = 10 тиков, союзников пропускает `Friends.isOwnSide`). Проценты Восьми
  врат, оружия, Чакра-плаща и ритуала Дзяшина идут через `ScalingDamage.shareDamage` и тоже упираются в 250.
  Лечение, чакра-вампиризм и защитные капы входящего урона под этот потолок не попадают.
  Отвечая на такой вопрос, всегда называй: flat-пол, долю
  от 0 % к 100 % освоения, есть ли запись в `TABLE` и работает ли атрибуция урона (тип урона `narutoaddon:*`,
  `TechniqueDamage.hurtAs` или стек каста `TechniqueDamage.run`).

* **Баланс и геймдизайн техники**: неочевидные параметры (цена, КД, тип активации, гейт, урон,
  отключаемость) **уточнять у владельца до реализации**, а не подбирать «по соседним техникам».
  Техника не должна ощущаться медленной: огромный КД — исключение с обоснованием. Цена должна
  расти вместе с эффектом — антипаттерн: у Чибаку Тенсэй не было КД и почти не было стоимости,
  из-за чего её кастовали непрерывно. Прогрессия **не плоская**: итоговая сила зависит от
  освоения самой техники и связанных систем (Sharingan-искусства — от глаза, Аматерасу — от глаза
  и огненного дыхания, техника режима — от режима). Считай касты до 90/99%, время освоения и
  частоту использования по кривой `Mastery`.


## Скилы агента для контента

В `.opencode/skills/` лежат скилы-инструкции (загружаются инструментом `skill` по id).
Правила выше — краткая карта; подробные чек-листы и связи — внутри скилов.

| Скил | Когда вызывать |
| --- | --- |
| `add-jutsu` | Новая техника: класс `Ability`, `NarutoAbilities`, комбо в `ComboLayout`, гейт, узел дерева, mastery/КД, урон, пакеты, рендер. Включает раздел про баланс и плоскую прогрессию. |
| `add-item` | Новый предмет/оружие/броня/свиток: алиас или свой класс, `NarutoItems`, вкладка, текстуры, рецепты, Curios, описание. |
| `edit-skill-tree` | Меню прокачки: узлы в `skills/Skill.java`, `ability:<path>`, свитки, правка только через `tools/skilltree_preview.py`. |
| `naruto-lang` | Названия и описания техник/предметов/узлов, сообщения игроку, ключи `narutoaddon:<path>`, `naruto.skill.<path>.*`, `item.narutoaddon.*` в `en_us` + `ru_ru`. |
| `verify-naruto-change` | Финальный гейт: один `verify_all.py` (статические проверки) плюс то, что не видно без игры — жизненный цикл, бой, меню прокачки, описания, лог. |
| `add-dev-mod` | Сторонний мод только в dev-сборку (существующий скил). |
| `error-cookbook` | Поиск рецепта по сигнатуре ошибки/краша и обобщение новых системных граблей в `notes/cookbook/`. При любой системной ошибке Forge/Mixin/синка/ассетов — сначала сюда. |
| `check-balance` | Аудит доступности и силы: индекс всех источников лута с шансами, торговля/рейд/вехи, расчёт DPS/EHP/uptime режима и оценка 40/20/15/15/10. Триггер-фраза «покажи мне таблицу баланса» собирает сводную таблицу по направлениям. Использовать перед любой правкой цен, шансов и гейтов. |
| `analyze-clone-ai` | Быстрый разбор ИИ клонов по `[CloneTrace]` и `trace=`: анализатор логов, таймлайн состояний/техник, типовые сигнатуры багов (завис, не бьёт, нет техники, умер, рабочий не работает) и привязка события к коду `WorkerTrace`/`CloneCombatAI`/голов. Использовать до чтения кода при любом баге клона. |

У скилов есть статические утилиты (только чтение, отчёты в `tmp/`, запуск через
`.\.venv\Scripts\python.exe`):

| Скрипт | Что считает |
| --- | --- |
| `.opencode/skills/add-jutsu/scripts/combo_report.py` | Все комбо из `ComboLayout`/`ComboGroup`, коллизии, пропущенные префиксы. |
| `.opencode/skills/add-jutsu/scripts/cooldown_report.py` | Таблица цен и КД, флаги `SPAM?`/`SLOW?`. |
| `.opencode/skills/add-jutsu/scripts/mastery_report.py` | Касты и время до 90/99%, частота, цена после mastery; зависимости и «плоская» прогрессия. |
| `.opencode/skills/edit-skill-tree/scripts/tree_report.py` | Узлы по веткам, стоимость цепочек, висячие prerequisites, линтер-проверки. |
| `.opencode/skills/add-item/scripts/describe_items.py` | Все описания предметов (фильтр `--kind sword|armor|scroll`). |
| `.opencode/skills/naruto-lang/scripts/check_lang.py` | Равенство ключей `en_us`/`ru_ru`, пропущенные описания, кандидаты в хардкод. |
| `.opencode/skills/add-jutsu/scripts/efficiency_report.py` | Урон/чакра и DPS/burst, поиск power creep по стихиям. |
| `.opencode/skills/add-jutsu/scripts/scroll_economy.py` | Доступность свитков из `SCROLL_GATED`, лут и примерный шанс дропа. |
| `.opencode/skills/add-jutsu/scripts/combo_ergonomics.py` | Первые клавиши, длина комбо, быстрые техники на длинных комбо. |
| `.opencode/skills/check-balance/scripts/loot_index.py` | Индекс источников: предмет → шанс за одно открытие; `--missing` — зарегистрировано, но не в луте. |
| `.opencode/skills/verify-naruto-change/scripts/verify_all.py` | **Гейт**: все проверки одной командой, exit 1 при любом FAIL. |
| `.opencode/skills/verify-naruto-change/scripts/client_import_scan.py` | Клиентские импорты вне `client/` (краш выделенного сервера). |
| `.opencode/skills/verify-naruto-change/scripts/asset_registry_check.py` | Реестр → модель → текстура → вкладка → lang, JSON-валидность. |
| `tools/check_scroll_sources.py` | Каждый `SCROLL_GATED`-узел имеет свиток, который реально падает; база свитка достижима (цепочка прогрессии не заблокирована). |
| `tools/clone_log_analyzer.py` | Разбор `[CloneTrace]` из `run/logs/latest.log`: сводка по `trace`, `--trace` — таймлайн/техники/WARN, `--owner/--kind/--state/--since/--until/--json`. |
| `.opencode/skills/error-cookbook/scripts/cookbook_tool.py` | `search`/`index`/`validate` для `notes/cookbook/`. |

Уже существующие утилиты в `tools/` (`jutsu_index.py --layout`, `combo_audit.py`,
`skilltree_preview.py`) используются вместе с этими отчётами, а не вместо них.

Правило: при системной ошибке Forge/Mixin/синка/ассетов сначала ищи рецепт через `error-cookbook`;
если найден новый паттерн — обобщи и допиши соответствующую главу, а не создавай файл под частный
баг. `verify_all.py` должен вернуть 0 до сдачи задачи.

