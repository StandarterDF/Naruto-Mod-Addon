# AGENTS.md — Naruto Mod Addon (Minecraft 1.20.1 / Forge)

Аддон `narutoaddon` переносит контент форка `StandarterDF/Naruto-Mod` 1.11.0 поверх официальной
базы `NarutoMod-1.20-1.8.1` (jar + `sekclib-forge:1.0.2-SNAPSHOT`), код Sekwah не копируется.
Подробности — по темам в `notes/README.md`.

## Команды

```powershell
# JDK 17 обязателен: Gradle 8.1.1 не работает на системной Java 25
$env:JAVA_HOME = '<путь к JDK 17>'
.\gradlew.bat compileJava --offline    # быстрая проверка компиляции
.\gradlew.bat build --offline          # полная сборка (компиляция + reobf)
$env:IS_RELEASE = 'true'; .\gradlew.bat build --offline   # релизный jar без -SNAPSHOT
.\run-dev-client.bat                   # дев-клиент (сам находит JDK 17)
.\run-dev-client-online.bat            # один онлайн-запуск после смены зависимостей
.\run-dev-server.bat                   # дев-сервер
.\build_and_install.bat                # собрать и установить jar в модпак Beyond Depth
.\release.bat [версия] [-DryRun] [-SkipPush]   # выкладка готового jar без Gradle
.\.venv\Scripts\python.exe .opencode/skills/verify-naruto-change/scripts/verify_all.py
```

- **Gradle — только отдельный терминал, не из shell агента.** Иначе остаются zombie-демоны,
  блокирующие `~/.gradle/caches/journal-1/journal-1.lock`. Агент просит владельца запустить сборку;
  запуск из агента — только с явного разрешения, foreground, без параллельных сборок.
- **Режим Gradle не менять:** `gradle.properties` уже настроен (`daemon=false`, `-Xmx3G`); не
  добавлять `--no-daemon`, `GRADLE_OPTS`, `-g`, не менять `org.gradle.jvmargs`/`daemon`.
- `--offline` работает за счёт пинов и локального Maven-репозитория в `build.gradle`. Java не
  читает прокси из окружения: при необходимости передавай `-Dhttp(s).proxyHost/Port` в JVM.
- **Тесты в игре делает пользователь.** Агент доводит до компиляции/статических проверок; dev-клиент,
  сервер и игровые сценарии не запускает.
- `release.bat` берёт готовый jar из `build\libs` (Gradle не запускает); забыть `IS_RELEASE` = собрать
  `-SNAPSHOT`, а релизный jar останется старым. Подробности — `notes/build.md`.

## Жёсткие границы

- **Нельзя:** править/собирать `docs/` (исключение — явная задача «обновить сайт» по скилу
  `update-site`); копировать код/ресурсы из jar 1.11.0 и классов базы (только
  поведение как ориентир; классы базы — через алиас/вызов); запускать Gradle из shell агента; запускать
  игру; коммитить/печатать секреты; ставить пакеты глобально; писать тест-артефакты в системный temp.
- **Спросить владельца:** неочевидные параметры баланса техники (цена, КД, активация, гейт, урон, отключаемость);
  удаление файлов/заметок; пуш и релиз — только по прямой просьбе.
- **Можно без спроса:** читать и искать, править по брифу, запускать `compileJava --offline` (в отдельном
  терминале) и статические проверки вроде `verify_all.py`.
- **Готово, когда:** `verify_all.py` вернул 0, затронутый Java компилируется, в отчёте есть команда и результат;
  поведение в игре проверяет владелец.

## Сначала прочитай

| Тема | Где смотреть |
| --- | --- |
| Карта заметок и модулей | `notes/README.md` |
| Архитектура, мост в базу, механики, конвенции | `notes/architecture.md` |
| Сборка, окружение, dev-моды, Curios, исходники | `notes/build.md` |
| Грабли и шпаргалка | `notes/pitfalls.md` |
| Kanban MCP: поиск, брифы, роли, субагенты | скил `kanban-workflow` |
| Новая техника / предмет / узел дерева / lang | скилы `add-jutsu`, `add-item`, `edit-skill-tree`, `naruto-lang` |
| Сверка/доводка модели по референсу | скил `model-reference-match` |
| Финальная проверка контента | скил `verify-naruto-change` |
| Обновление сайта-вики (`docs/`) по коду | скил `update-site` |
| Баг клона / системная ошибка / баланс / dev-мод | скилы `analyze-clone-ai`, `error-cookbook`, `check-balance`, `add-dev-mod` |
| История решений, очередь, дефекты, вики | `notes/journal/`, `notes/TODO.md`, `notes/ERRORs.md`, `notes/WEBChanges.md` |
| Аудит `AGENTS.md` | глобальный скил `agents-md-review` |

## Скилы — обязательны

- Перед задачей сверься с таблицей выше и `description` доступных скилов. Если задача совпадает
  с описанием скила — **сначала загрузи его** (`skill(id)`) и действуй по нему, а не по памяти.
- Оркестратор в каждом брифе субагенту указывает нужный скил (например, `add-jutsu`,
  `naruto-lang`, `verify-naruto-change`); субагент обязан его загрузить и назвать в отчёте,
  каким скилом пользовался.
- Связки: `add-jutsu`/`add-item`/`edit-skill-tree`/`naruto-lang`, проверка — `verify-naruto-change`,
  сверка модели с референсом — `model-reference-match`, баг клона — `analyze-clone-ai`, ошибка — `error-cookbook`, баланс — `check-balance`,
  dev-мод — `add-dev-mod`, Kanban — `kanban-workflow`.
- Если подходящего скила нет — действуй по `AGENTS.md` и `notes/`; если скил противоречит
  брифу или `AGENTS.md` — остановись и спроси владельца.

## Поиск и Kanban

1. **Сначала Kanban, потом grep.** Вопрос «где / как / почему» начинается с
   `kanban_notes(action="list", query=...)` → `kanban_code(action="find"|...)` → `read` только названных
   диапазонов строк → `kanban_list_tasks(q=...)`/`kanban_get_task` — только за историей и решениями.
2. `grep`/`glob` — фолбэк для ресурсов (`src/main/resources/**`), `build.gradle`, логов `run/logs/`,
   артефактов `tmp/` и внешних `_naruto_sources/`. `grep` — проверка гипотезы, а не поиск.
3. Перед записью — `kanban_agents(action="list")` и переиспользовать существующий `agent_id`.
   Перед правкой — карточка/бриф: `kanban_start_task(task_id)`; сдача — `kanban_finish_task` с evidence.
4. Полный порядок работы, справочник 18 инструментов, роли и типовые сценарии — скил `kanban-workflow`.

## Правила изменений

- **Java 17.** Комментарии и javadoc — на английском. Строки игроку — только через `lang/*.json`
  (`en_us` + `ru_ru`, наборы ключей одинаковые), хардкода в Java нет.
- **Новая техника:** класс (наследник `Ability`) → `NarutoAbilities` → уникальное комбо в `ComboLayout` →
  ключ `ability:<path>` в `AbilityUnlocks` → узел дерева → оба lang-файла → `NarutoConfig`, если отключаемая.
  Подробно — скил `add-jutsu`.
- **Новый предмет/оружие/броня/свиток:** алиас базы или свой класс → `NarutoItems` → вкладка → текстура/модель →
  рецепты/лут → Curios/описание → lang. Подробно — скил `add-item`.
- **Новая «плюшка» клона:** гол в `entity/ai/`, регистрация в `ShadowCloneEntity#registerGoals`, копирование
  предмета в `copyEquipment`/`copyAmmo`, поза рук в `ShadowCloneRenderer`; если занимает руки — условие
  в `ShadowCloneEntity#wantsToShoot`. Подробности — `notes/clones.md`.
- **Новый тип урона:** JSON в `data/narutoaddon/damage_type/` + ключ в `NarutoDamageTypes` (без JSON сервер падает).
- **Новое измерение:** JSON в `data/narutoaddon/dimension(_type)/`; битый файл даёт `getLevel == null` — проверять.
- **Рецепты, лут, теги, worldgen** — руками в `data/`, датаген не запускается. **Текстуры** — в легаси-папки
  `textures/items|blocks` (атлас задаёт базовый jar); `textures/gui` в атлас не входит.
- **Дерево скилов** — только через `tools/skilltree_preview.py` (`--check` → `--apply`); скил `edit-skill-tree`.
- **Сервер — источник правды:** проверка цены/условий в `handleCost`, эффект в `performServer`; клиент только
  просит пакетом (`network/c2s`). Данные игрока: `@Sync` в `NinjaData` (+ трекер) + NBT `serializeNBT`/`deserializeNBT`.
- **Цена и КД:** через `masteryCost(...)` и `Ability.Cooldown#registerCooldown`; учёт кастов — `recordMastery`
  в трёх путях пакетов, каналы — `recordMasteryCredit`. Баланс и прогрессия — не плоские, подробно в `notes/architecture.md`.
- **«Процентный урон» = доля от МАКС. ХП цели**, а не текущего; потолок процентной части одного попадания —
  250 (`ScalingDamage.PERCENT_CAP`). Детали и формулировки для ответа — `notes/architecture.md`.
- **Доки:** только `notes/` (планы `notes/research/`, временные `notes/temporary/`, очередь вики `notes/WEBChanges.md`).
  Если правка меняет описание на сайте — пункт в `notes/WEBChanges.md`.
- **Отчёт:** подробный — таблицы «текущее → предлагаемое», числовой пример, расшифровка терминов
  (`ModePower`, `DPS`, `EHP`, `upkeep`), без жаргонной подачи.

## Карта репозитория

`src/main/java/com/sekwah/narutoaddon/`:

| Путь | Что внутри |
| --- | --- |
| `abilities/` | `Ability`, `NarutoAbilities` (реестр), `AbilityUnlocks` (гейт), `ComboLayout`, `jutsus/`, `utility/`, `mastery/` |
| `capabilities/` | `INinjaData`/`NinjaData` (чакра, стамина, NBT, `@Sync`), `AddonNinjaData`, вложенные данные |
| `entity/` | `ShadowCloneEntity`, рабочие, маркеры, `NarutoEntities`; `ai/` — голы; `jutsuprojectile/`, `item/`, `projectile/` |
| `events/`, `network/` | Forge-обработчики; пакеты `c2s/` и `s2c/` |
| `client/` | `gui/`, `keybinds/`, `renderer/`, `model/`, `events/` |
| `skills/`, `menu/`, `item/` | дерево скилов; походный сундук; предметы, `armor/`, `weapons/` |
| `world/`, `mixin/`, `config/` | измерения/структуры/генерация; миксины `common/` и `client/`; `NarutoConfig` |
| `commands/`, `damagetypes/`, `trackers/`, `friends/`, `loot/`, `bridge/` | отладка, типы урона, синк-трекеры, друзья, лут, мост в базу |

Ресурсы `src/main/resources/`: `assets/narutoaddon/lang/`, `textures/items|blocks/`, `sounds/`;
`data/narutoaddon/damage_type|dimension|dimension_type|recipes|loot_modifiers|loot_tables|tags|worldgen|advancements/`.
Корень: `tools/` — утилиты, `docs/` — вики (не править), `notes/` — справочник, `run/` — дев-мир, `tmp/` — временное.

## Границы проекта

Сверка поведения — по официальному `NarutoMod-1.20-1.8.1-universal.jar`; `1.11.0-deobf.jar` — форк
StandarterDF (не релиз), его контент переписывается в `narutoaddon`, а не копируется.

Last reviewed: 2026-12-20
